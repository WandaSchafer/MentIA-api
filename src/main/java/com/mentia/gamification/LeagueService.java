package com.mentia.gamification;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.auth.AuthService;
import com.mentia.gamification.dto.LeagueRanking;
import com.mentia.security.AuthenticatedUser;
import com.mentia.session.SessionCompletedEvent;
import com.mentia.session.domain.SessionType;

/**
 * Ligas semanales (E2-10). Quien participa entra en un grupo de su liga la primera vez que suma XP en la semana o
 * que mira su liga. Al empezar una semana nueva se aplica el resultado de la anterior: sube, baja o se queda. Todo
 * por XP y constancia de la semana, nunca por nivel ni score (regla 5). Solo usuarios comunes que eligieron
 * participar; el supervisado nunca entra.
 */
@Service
public class LeagueService {

    private final LeagueStore store;
    private final RankingService rankingService;
    private final AuthService authService;
    private final LeagueProperties properties;
    private final Clock clock;

    public LeagueService(LeagueStore store, RankingService rankingService, AuthService authService,
            LeagueProperties properties, Clock clock) {
        this.store = store;
        this.rankingService = rankingService;
        this.authService = authService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public LeagueRanking league(AuthenticatedUser user) {
        RankingService.requireCommonUser(user);
        ZoneId zone = rankingService.zone();
        LocalDate start = weekStart(zone);
        Map<Integer, LeagueStore.League> leagues = leagues();
        if (!rankingService.current(user.userId()).leagues()) {
            return new LeagueRanking(start, start.plusDays(6), false, null, null, null, null, List.of(), null);
        }
        LeagueStore.Group group = join(user.userId(), start, leagues.size());
        LeagueStore.UserLeague state = store.userLeague(user.userId()).orElseThrow();

        List<LeagueStandings.Member> members = store.members(group, zone);
        List<LeagueStandings.Standing> standings = LeagueStandings.compute(members, group.tier(), leagues.size(),
                properties.promoteShare(), properties.demoteShare());
        Map<UUID, String> names = authService.findCommonUsernames(members.stream()
                .map(LeagueStandings.Member::userId).toList());

        List<LeagueRanking.Entry> entries = new ArrayList<>();
        LeagueRanking.Entry me = null;
        for (LeagueStandings.Standing standing : standings) {
            boolean isMe = standing.member().userId().equals(user.userId());
            LeagueRanking.Entry entry = new LeagueRanking.Entry(standing.position(),
                    names.getOrDefault(standing.member().userId(), ""), standing.member().xp(),
                    standing.member().activeDays(), isMe, standing.zone().name());
            if (isMe) {
                me = entry;
            }
            entries.add(entry);
        }

        LeagueRanking.LastWeek lastWeek = null;
        if (state.lastFromTier() != null) {
            String change = state.tier() > state.lastFromTier() ? "UP"
                    : state.tier() < state.lastFromTier() ? "DOWN" : "SAME";
            lastWeek = new LeagueRanking.LastWeek(dto(leagues.get(state.lastFromTier())), dto(leagues.get(state.tier())),
                    change);
        }
        int n = members.size();
        return new LeagueRanking(start, start.plusDays(6), true, dto(leagues.get(group.tier())),
                LeagueStandings.promoteCount(n, properties.promoteShare()),
                LeagueStandings.promoteCount(n, properties.demoteShare()), me, entries, lastWeek);
    }

    /** Al sumar XP con una sesión, entra en su grupo de la semana si participa. */
    @EventListener
    @Order(GamificationService.XP_LISTENER_ORDER + 3)
    @Transactional
    public void onSessionCompleted(SessionCompletedEvent event) {
        if (event.type() == SessionType.TRIAL
                || authService.findCommonUsernames(Set.of(event.userId())).isEmpty()
                || !rankingService.current(event.userId()).leagues()) {
            return;
        }
        join(event.userId(), weekStart(rankingService.zone()), leagues().size());
    }

    /** Su grupo de la semana. Si todavía no tiene, aplica el resultado de su última semana y lo suma a un grupo. */
    private LeagueStore.Group join(UUID userId, LocalDate start, int maxTier) {
        var existing = store.membership(userId, start);
        if (existing.isPresent()) {
            return existing.get();
        }
        Instant now = clock.instant();
        LeagueStore.UserLeague state = applyLastWeek(userId, start, maxTier, now);
        LeagueStore.Group group = store.openGroup(start, state.tier(), properties.groupSize())
                .orElseGet(() -> store.createGroup(start, state.tier(), now));
        store.addMember(group, userId, now);
        return group;
    }

    private LeagueStore.UserLeague applyLastWeek(UUID userId, LocalDate start, int maxTier, Instant now) {
        LeagueStore.UserLeague state = store.userLeague(userId).orElse(new LeagueStore.UserLeague(1, null, null));
        var previous = store.lastMembershipBefore(userId, start);
        if (previous.isPresent() && (state.lastWeekApplied() == null
                || state.lastWeekApplied().isBefore(previous.get().weekStart()))) {
            LeagueStore.Group group = previous.get();
            List<LeagueStandings.Standing> standings = LeagueStandings.compute(
                    store.members(group, rankingService.zone()), group.tier(), maxTier, properties.promoteShare(),
                    properties.demoteShare());
            LeagueStandings.Zone zone = standings.stream()
                    .filter(s -> s.member().userId().equals(userId))
                    .map(LeagueStandings.Standing::zone)
                    .findFirst().orElse(LeagueStandings.Zone.STAY);
            int tier = Math.max(1, Math.min(maxTier, LeagueStandings.nextTier(zone, group.tier())));
            state = new LeagueStore.UserLeague(tier, group.weekStart(), group.tier());
        }
        store.saveUserLeague(userId, state, now);
        return state;
    }

    private Map<Integer, LeagueStore.League> leagues() {
        return store.leagues().stream().collect(Collectors.toMap(LeagueStore.League::tier, Function.identity()));
    }

    private LocalDate weekStart(ZoneId zone) {
        return LocalDate.now(clock.withZone(zone)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static LeagueRanking.League dto(LeagueStore.League league) {
        return new LeagueRanking.League(league.tier(), league.name(), league.visualKey());
    }
}
