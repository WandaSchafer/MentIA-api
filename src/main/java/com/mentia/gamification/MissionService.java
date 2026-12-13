package com.mentia.gamification;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.gamification.dto.WeeklyMissions;
import com.mentia.session.SessionCompletedEvent;
import com.mentia.session.domain.SessionType;

import jakarta.persistence.EntityManager;

/**
 * Misiones semanales con reglas (E2-09). La primera vez que se piden en la semana (o al completar una sesión) se
 * asignan {@code mentia.missions.per-week} misiones del catálogo, que quedan fijas hasta el domingo. El progreso se
 * calcula con la actividad de la semana de la misma persona, nunca con la de otras.
 */
@Service
public class MissionService {

    private static final Logger log = LoggerFactory.getLogger(MissionService.class);

    private final MissionStore store;
    private final ObjectProvider<MissionActivityQuery> activityQuery;
    private final MissionProperties properties;
    private final Clock clock;
    private final EntityManager entityManager;

    public MissionService(MissionStore store, ObjectProvider<MissionActivityQuery> activityQuery,
            MissionProperties properties, Clock clock, EntityManager entityManager) {
        this.store = store;
        this.activityQuery = activityQuery;
        this.properties = properties;
        this.clock = clock;
        this.entityManager = entityManager;
    }

    /** Misiones de la semana actual, con su progreso. Marca como cumplidas las que llegaron al objetivo. */
    @Transactional
    public WeeklyMissions current(UUID userId) {
        MissionActivityQuery query = activityQuery.getIfAvailable();
        if (query == null) {
            LocalDate today = LocalDate.now(clock);
            LocalDate start = weekStart(today);
            return new WeeklyMissions(start, start.plusDays(6), List.of());
        }
        LocalDate start = weekStart(LocalDate.now(clock.withZone(query.zone())));
        LocalDate end = start.plusDays(6);
        Instant now = clock.instant();

        List<MissionStore.Assigned> assigned = store.assigned(userId, start);
        if (assigned.isEmpty()) {
            List<MissionSelector.Candidate> candidates = store.activeTemplates().stream()
                    .filter(t -> MissionRules.isKnown(t.condition()))
                    .map(t -> new MissionSelector.Candidate(t.code(), MissionRules.type(t.condition())))
                    .toList();
            store.assign(userId, start, MissionSelector.pick(candidates, userId, start, properties.perWeek()), now);
            assigned = store.assigned(userId, start);
        }

        Map<String, MissionStore.Template> templates = store.templatesByCode();
        MissionActivityQuery.Activity activity = query.activity(userId, start, end);
        List<WeeklyMissions.Mission> missions = new ArrayList<>();
        for (MissionStore.Assigned mission : assigned) {
            MissionStore.Template template = templates.get(mission.code());
            int target = MissionRules.target(template.condition());
            int progress = Math.min(target, MissionRules.progress(template.condition(), activity,
                    (category, minAccuracy) -> query.categoryItems(userId, start, end, category, minAccuracy)));
            Instant completedAt = mission.completedAt();
            if (completedAt == null && progress >= target) {
                store.complete(userId, start, mission.code(), now);
                completedAt = now;
            }
            missions.add(new WeeklyMissions.Mission(mission.code(), template.title(), template.description(),
                    progress, target, completedAt != null, completedAt));
        }
        return new WeeklyMissions(start, end, missions);
    }

    /** Al completar una sesión se actualiza el progreso, así la misión queda cumplida en el momento. */
    @EventListener
    @Order(GamificationService.XP_LISTENER_ORDER + 2)
    @Transactional
    public void onSessionCompleted(SessionCompletedEvent event) {
        if (event.type() == SessionType.TRIAL) {
            return;
        }
        entityManager.flush(); // la actividad se lee con SQL: antes se baja la sesión recién cerrada
        current(event.userId());
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional(readOnly = true)
    public void warnAboutUnknownConditions() {
        store.activeTemplates().stream()
                .filter(t -> !MissionRules.isKnown(t.condition()))
                .forEach(t -> log.warn("La misión {} tiene un tipo de condición desconocido: {}", t.code(),
                        t.condition().get("type")));
    }

    private static LocalDate weekStart(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
