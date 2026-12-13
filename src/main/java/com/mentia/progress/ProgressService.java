package com.mentia.progress;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeSet;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.time.temporal.TemporalAdjusters;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.common.error.FieldValidationException;
import com.mentia.gamification.GamificationService;
import com.mentia.gamification.MissionActivityQuery;
import com.mentia.gamification.TrainingRecordQuery;
import com.mentia.progress.dto.CategoryProgress;
import com.mentia.progress.dto.DailyGoalLevel;
import com.mentia.progress.dto.ProgressSummary;
import com.mentia.progress.dto.SessionHistoryPage;
import com.mentia.progress.dto.WeeklySummary;

/**
 * Historial y progreso (BACK-14). Todo compara al usuario consigo mismo: no hay rankings ni promedios de otros.
 */
@Service
public class ProgressService implements TrainingRecordQuery, MissionActivityQuery {

    /** Rango por defecto de la evolución por categoría cuando no se indica {@code from}. */
    static final int DEFAULT_WEEKS = 12;
    static final int DEFAULT_MONTHS = 6;
    static final int STREAK_LOOKBACK_DAYS = 365;

    private final ProgressQueries queries;
    private final GamificationService gamificationService;
    private final ProgressProperties properties;
    private final Clock clock;
    private final StreakCalculator streakCalculator;

    public ProgressService(ProgressQueries queries, GamificationService gamificationService,
            ProgressProperties properties, Clock clock) {
        this.streakCalculator = new StreakCalculator(properties.streak());
        this.queries = queries;
        this.gamificationService = gamificationService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SessionHistoryPage sessions(UUID userId, int page, int size) {
        return new SessionHistoryPage(queries.sessions(userId, page, size), page, size, queries.countSessions(userId));
    }

    @Transactional(readOnly = true)
    public ProgressSummary summary(UUID userId) {
        ZoneId zone = properties.timeZone();
        LocalDate today = LocalDate.now(clock.withZone(zone));
        List<LocalDate> last30 = queries.activeDays(userId, zone, today.minusDays(29));
        Day day = day(userId, today);

        Integer streak = null;
        Integer freezes = null;
        ProgressSummary.StreakRepair repair = null;
        if (properties.streaksEnabled()) {
            streak = day.streak().streakDays();
            freezes = day.streak().freezes();
            if (day.streak().repair() != null) {
                repair = new ProgressSummary.StreakRepair(day.streak().repair().streakDays(),
                        day.streak().repair().sessionsNeeded(), day.completedToday());
            }
        }
        int target = properties.sessionsFor(day.goal());
        ProgressSummary.DailyGoal dailyGoal = new ProgressSummary.DailyGoal(day.goal(), target, day.completedToday(),
                day.completedToday() >= target);

        return new ProgressSummary(queries.countByStatus(userId, "COMPLETED"), queries.countByStatus(userId, "ABANDONED"),
                last30.size(), queries.lastCompletedAt(userId), streak, dailyGoal, gamificationService.state(userId),
                freezes, repair);
    }

    /** Cambia la meta diaria desde hoy. Los días anteriores se siguen contando con la meta que tenían (E2-08). */
    @Transactional
    public ProgressSummary.DailyGoal setDailyGoal(UUID userId, DailyGoalLevel goal) {
        LocalDate today = LocalDate.now(clock.withZone(properties.timeZone()));
        queries.saveDailyGoal(userId, today, goal);
        int completed = queries.completedOn(userId, properties.timeZone(), today);
        int target = properties.sessionsFor(goal);
        return new ProgressSummary.DailyGoal(goal, target, completed, completed >= target);
    }

    /** Zona en la que se cuentan los días de actividad y de racha. */
    public ZoneId timeZone() {
        return properties.timeZone();
    }

    @Override
    public ZoneId zone() {
        return properties.timeZone();
    }

    /** Actividad de la persona en el rango, para las misiones semanales (E2-09). */
    @Override
    @Transactional(readOnly = true)
    public MissionActivityQuery.Activity activity(UUID userId, LocalDate from, LocalDate to) {
        ProgressQueries.WeekTotals totals = queries.weekTotals(userId, properties.timeZone(), from, to);
        return new MissionActivityQuery.Activity(totals.sessions(), totals.activeDays(),
                queries.perfectSessions(userId, properties.timeZone(), from, to));
    }

    @Override
    @Transactional(readOnly = true)
    public int categoryItems(UUID userId, LocalDate from, LocalDate to, String category, double minAccuracy) {
        return queries.categoryItems(userId, properties.timeZone(), from, to, category, minAccuracy);
    }

    /** Racha vigente y si ya cumplió la meta de hoy: alcanza para decidir un recordatorio sin armar todo el resumen. */
    public record StreakStatus(int streak, boolean trainedToday) {
    }

    @Transactional(readOnly = true)
    public StreakStatus streakStatus(UUID userId) {
        LocalDate today = LocalDate.now(clock.withZone(properties.timeZone()));
        Day day = day(userId, today);
        return new StreakStatus(day.streak().streakDays(), day.completedToday() >= properties.sessionsFor(day.goal()));
    }

    /** Racha, días con la meta cumplida y sesiones perfectas, para los logros por escalones (E2-16). */
    @Override
    @Transactional(readOnly = true)
    public TrainingRecordQuery.Record record(UUID userId) {
        ZoneId zone = properties.timeZone();
        LocalDate today = LocalDate.now(clock.withZone(zone));
        Map<LocalDate, Integer> completed = queries.completedPerDay(userId, zone, today.minusDays(STREAK_LOOKBACK_DAYS));
        TreeMap<LocalDate, DailyGoalLevel> goals = queries.dailyGoals(userId);
        int goalDays = 0;
        for (Map.Entry<LocalDate, Integer> entry : completed.entrySet()) {
            if (entry.getValue() >= properties.sessionsFor(goalOn(goals, entry.getKey()))) {
                goalDays++;
            }
        }
        return new TrainingRecordQuery.Record(day(userId, today).streak().streakDays(), goalDays,
                queries.perfectSessions(userId));
    }

    private DailyGoalLevel goalOn(TreeMap<LocalDate, DailyGoalLevel> goals, LocalDate day) {
        Map.Entry<LocalDate, DailyGoalLevel> entry = goals.floorEntry(day);
        return entry != null ? entry.getValue() : properties.defaultDailyGoal();
    }

    /**
     * Hora a la que la persona suele entrenar (E2-14): la mediana de la hora local en que terminó sus sesiones de los
     * últimos {@code lookbackDays} días. Vacío si tiene menos de {@code minSessions} sesiones en ese período.
     */
    @Transactional(readOnly = true)
    public OptionalInt usualTrainingHour(UUID userId, int lookbackDays, int minSessions) {
        LocalDate today = LocalDate.now(clock.withZone(properties.timeZone()));
        List<Integer> hours = queries.completionHours(userId, properties.timeZone(), today.minusDays(lookbackDays));
        if (hours.isEmpty() || hours.size() < minSessions) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(hours.get((hours.size() - 1) / 2));
    }

    /**
     * Resumen de la semana (lunes a domingo, en la zona de actividad) que contiene {@code day}, contra la semana
     * anterior de la misma persona (E2-15). Sin {@code day}, la semana actual. No acepta semanas futuras.
     */
    @Transactional(readOnly = true)
    public WeeklySummary weekly(UUID userId, LocalDate day) {
        ZoneId zone = properties.timeZone();
        LocalDate today = LocalDate.now(clock.withZone(zone));
        LocalDate reference = day != null ? day : today;
        if (reference.isAfter(today)) {
            throw new FieldValidationException("week", "La semana no puede ser futura");
        }
        LocalDate start = reference.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(6);
        LocalDate previousStart = start.minusWeeks(1);
        LocalDate previousEnd = start.minusDays(1);

        Map<LocalDate, Integer> completed = queries.completedPerDay(userId, zone, previousStart);
        TreeMap<LocalDate, DailyGoalLevel> goals = queries.dailyGoals(userId);
        WeeklySummary.Week current = week(queries.weekTotals(userId, zone, start, end),
                goalDaysMet(completed, goals, start, end));
        WeeklySummary.Week previous = week(queries.weekTotals(userId, zone, previousStart, previousEnd),
                goalDaysMet(completed, goals, previousStart, previousEnd));

        Map<String, ProgressQueries.CategoryWeek> now = queries.categoryWeek(userId, zone, start, end);
        Map<String, ProgressQueries.CategoryWeek> before = queries.categoryWeek(userId, zone, previousStart,
                previousEnd);
        TreeSet<String> codes = new TreeSet<>(now.keySet());
        codes.addAll(before.keySet());
        List<WeeklySummary.CategoryWeek> categories = new ArrayList<>();
        for (String code : codes) {
            categories.add(new WeeklySummary.CategoryWeek(code, area(now.get(code)), area(before.get(code))));
        }
        return new WeeklySummary(start, end, current, previous, categories);
    }

    private int goalDaysMet(Map<LocalDate, Integer> completed, TreeMap<LocalDate, DailyGoalLevel> goals,
            LocalDate from, LocalDate to) {
        int met = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (completed.getOrDefault(d, 0) >= properties.sessionsFor(goalOn(goals, d))) {
                met++;
            }
        }
        return met;
    }

    private static WeeklySummary.Week week(ProgressQueries.WeekTotals totals, int goalDaysMet) {
        return new WeeklySummary.Week(totals.sessions(), (int) Math.round(totals.totalMs() / 60_000.0),
                totals.activeDays(), goalDaysMet, totals.accuracy());
    }

    private static WeeklySummary.Area area(ProgressQueries.CategoryWeek row) {
        return row == null ? WeeklySummary.Area.EMPTY
                : new WeeklySummary.Area(row.sessions(), row.accuracy(), row.level());
    }

    /** Racha y meta de hoy, con la meta que regía cada día. Se mira un año hacia atrás como máximo. */
    private Day day(UUID userId, LocalDate today) {
        Map<LocalDate, Integer> completed = queries.completedPerDay(userId, properties.timeZone(),
                today.minusDays(STREAK_LOOKBACK_DAYS));
        TreeMap<LocalDate, DailyGoalLevel> goals = queries.dailyGoals(userId);
        Function<LocalDate, DailyGoalLevel> goalOn = d -> {
            Map.Entry<LocalDate, DailyGoalLevel> entry = goals.floorEntry(d);
            return entry != null ? entry.getValue() : properties.defaultDailyGoal();
        };
        StreakCalculator.Result streak = streakCalculator.evaluate(completed,
                d -> properties.sessionsFor(goalOn.apply(d)), today);
        return new Day(goalOn.apply(today), completed.getOrDefault(today, 0), streak);
    }

    private record Day(DailyGoalLevel goal, int completedToday, StreakCalculator.Result streak) {
    }

    /**
     * Evolución por categoría, agrupada por día, semana o mes. Sin {@code to}, hasta hoy; sin {@code from},
     * las últimas 12 semanas o 6 meses.
     */
    @Transactional(readOnly = true)
    public List<CategoryProgress> categories(UUID userId, String granularity, LocalDate from, LocalDate to) {
        LocalDate end = to != null ? to : LocalDate.now(clock.withZone(properties.timeZone()));
        LocalDate start = from != null ? from
                : "month".equals(granularity) ? end.minusMonths(DEFAULT_MONTHS) : end.minusWeeks(DEFAULT_WEEKS);
        if (start.isAfter(end)) {
            throw new FieldValidationException("from", "La fecha de inicio no puede ser posterior a la de fin");
        }

        Map<String, List<CategoryProgress.Point>> byCategory = new LinkedHashMap<>();
        for (ProgressQueries.CategoryPeriod row : queries.categoryPeriods(userId, properties.timeZone(), granularity,
                start, end)) {
            byCategory.computeIfAbsent(row.category(), c -> new ArrayList<>()).add(new CategoryProgress.Point(
                    row.periodStart(), row.accuracy(), row.avgLevel(), row.sessions()));
        }
        List<CategoryProgress> result = new ArrayList<>();
        byCategory.forEach((category, points) -> result.add(new CategoryProgress(category, points)));
        return result;
    }
}
