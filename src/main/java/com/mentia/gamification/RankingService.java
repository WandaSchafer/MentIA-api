package com.mentia.gamification;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.auth.AuthService;
import com.mentia.common.error.ApiException;
import com.mentia.common.error.ErrorCode;
import com.mentia.gamification.dto.GlobalRanking;
import com.mentia.gamification.dto.RankingPreferences;
import com.mentia.security.AuthenticatedUser;
import com.mentia.security.Role;

/**
 * Ranking semanal (E2-10). Mide XP y días con actividad de la semana, nunca nivel ni score (regla 5). El mundial y
 * las ligas son opcionales. Solo entran usuarios comunes: el supervisado nunca se compara con nadie y el admin no
 * compite.
 */
@Service
public class RankingService {

    private final RankingStore store;
    private final AuthService authService;
    private final LeagueProperties properties;
    private final ObjectProvider<MissionActivityQuery> activityQuery;
    private final Clock clock;

    public RankingService(RankingStore store, AuthService authService, LeagueProperties properties,
            ObjectProvider<MissionActivityQuery> activityQuery, Clock clock) {
        this.store = store;
        this.authService = authService;
        this.properties = properties;
        this.activityQuery = activityQuery;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RankingPreferences preferences(AuthenticatedUser user) {
        requireCommonUser(user);
        RankingStore.Preferences current = current(user.userId());
        return new RankingPreferences(current.global(), current.leagues());
    }

    @Transactional
    public RankingPreferences updatePreferences(AuthenticatedUser user, RankingPreferences request) {
        requireCommonUser(user);
        store.save(user.userId(), new RankingStore.Preferences(request.global(), request.leagues()), clock.instant());
        return new RankingPreferences(request.global(), request.leagues());
    }

    /** Ranking mundial de la semana: las primeras {@code mentia.leagues.global-top} posiciones y la propia. */
    @Transactional(readOnly = true)
    public GlobalRanking global(AuthenticatedUser user) {
        requireCommonUser(user);
        ZoneId zone = zone();
        LocalDate start = LocalDate.now(clock.withZone(zone)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(6);
        boolean participating = current(user.userId()).global();

        List<RankingStore.WeeklyXp> rows = store.globalWeeklyXp(start.atStartOfDay(zone).toInstant(),
                start.plusWeeks(1).atStartOfDay(zone).toInstant(), zone, properties.defaultVisible());
        Map<UUID, String> common = authService.findCommonUsernames(rows.stream().map(RankingStore.WeeklyXp::userId)
                .toList());

        List<GlobalRanking.Entry> entries = new ArrayList<>();
        GlobalRanking.Entry me = null;
        int position = 0;
        for (RankingStore.WeeklyXp row : rows) {
            String username = common.get(row.userId());
            if (username == null) {
                continue; // supervisados y admins no entran
            }
            position++;
            boolean isMe = row.userId().equals(user.userId());
            GlobalRanking.Entry entry = new GlobalRanking.Entry(position, username, row.xp(), row.activeDays(), isMe);
            if (isMe) {
                me = entry;
            }
            if (position <= properties.globalTop()) {
                entries.add(entry);
            }
        }
        return new GlobalRanking(start, end, participating, participating ? me : null, entries);
    }

    private RankingStore.Preferences current(UUID userId) {
        return store.preferences(userId).orElse(new RankingStore.Preferences(properties.defaultVisible(),
                properties.defaultVisible()));
    }

    /** Solo el perfil de usuario común usa el ranking (regla 5). */
    private static void requireCommonUser(AuthenticatedUser user) {
        if (user.role() != Role.USER) {
            throw new ApiException(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN,
                    "El ranking es solo para el perfil de usuario común.");
        }
    }

    private ZoneId zone() {
        MissionActivityQuery query = activityQuery.getIfAvailable();
        return query != null ? query.zone() : ZoneOffset.UTC;
    }
}
