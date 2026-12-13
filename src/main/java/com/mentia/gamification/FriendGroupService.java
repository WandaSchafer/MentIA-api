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
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.auth.AuthService;
import com.mentia.common.error.ApiException;
import com.mentia.common.error.ErrorCode;
import com.mentia.gamification.dto.FriendGroupDtos.CreateGroupRequest;
import com.mentia.gamification.dto.FriendGroupDtos.GroupDetail;
import com.mentia.gamification.dto.FriendGroupDtos.GroupInvite;
import com.mentia.gamification.dto.FriendGroupDtos.GroupSummary;
import com.mentia.gamification.dto.FriendGroupDtos.Member;
import com.mentia.gamification.dto.FriendGroupDtos.WeeklyGoal;
import com.mentia.security.AuthenticatedUser;
import com.mentia.supervision.InviteCodeGenerator;

/**
 * Grupos de amigos con meta común (E2-18). Se entra con un código que genera alguien del grupo. La meta es de
 * sesiones completadas entre todos en la semana y el ranking del grupo (XP y sesiones de la semana, nunca nivel ni
 * score) siempre se ve. Solo usuarios comunes; el supervisado nunca entra. Quien no es del grupo recibe 404, para
 * no revelar que existe.
 */
@Service
public class FriendGroupService {

    private final FriendGroupStore store;
    private final InviteCodeGenerator codeGenerator;
    private final AuthService authService;
    private final RankingService rankingService;
    private final FriendGroupProperties properties;
    private final Clock clock;

    public FriendGroupService(FriendGroupStore store, InviteCodeGenerator codeGenerator, AuthService authService,
            RankingService rankingService, FriendGroupProperties properties, Clock clock) {
        this.store = store;
        this.codeGenerator = codeGenerator;
        this.authService = authService;
        this.rankingService = rankingService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public GroupInvite create(AuthenticatedUser user, CreateGroupRequest request) {
        RankingService.requireCommonUser(user);
        checkGroupLimit(user.userId());
        UUID id = UUID.randomUUID();
        String code = codeGenerator.generate();
        store.create(id, request.name().strip(), request.weeklyGoal(), InviteCodeGenerator.hash(code), user.userId(),
                clock.instant());
        return new GroupInvite(id, code);
    }

    @Transactional
    public GroupDetail join(AuthenticatedUser user, String code) {
        RankingService.requireCommonUser(user);
        FriendGroupStore.Group group = store.findByCodeHash(InviteCodeGenerator.hash(code))
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_INVITE,
                        "El código no es válido. Pedile uno nuevo a alguien del grupo."));
        if (store.membership(group.id(), user.userId()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.ALREADY_IN_GROUP, "Ya estás en este grupo.");
        }
        checkGroupLimit(user.userId());
        if (store.countMembers(group.id()) >= properties.maxMembers()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.GROUP_FULL,
                    "El grupo ya tiene " + properties.maxMembers() + " personas.");
        }
        store.addMember(group.id(), user.userId(), false, clock.instant());
        return detail(user, group.id());
    }

    @Transactional(readOnly = true)
    public List<GroupSummary> mine(AuthenticatedUser user) {
        RankingService.requireCommonUser(user);
        ZoneId zone = rankingService.zone();
        LocalDate start = weekStart(zone);
        List<GroupSummary> groups = new ArrayList<>();
        for (FriendGroupStore.Membership membership : store.memberships(user.userId())) {
            List<FriendGroupStore.MemberWeek> week = store.week(membership.group().id(), start, zone);
            groups.add(new GroupSummary(membership.group().id(), membership.group().name(), week.size(),
                    membership.owner(), goal(membership.group(), week)));
        }
        return groups;
    }

    @Transactional(readOnly = true)
    public GroupDetail detail(AuthenticatedUser user, UUID groupId) {
        RankingService.requireCommonUser(user);
        FriendGroupStore.Membership membership = member(groupId, user.userId());
        ZoneId zone = rankingService.zone();
        LocalDate start = weekStart(zone);
        List<FriendGroupStore.MemberWeek> week = store.week(groupId, start, zone);
        Map<UUID, String> names = authService.findUsernames(week.stream().map(FriendGroupStore.MemberWeek::userId)
                .toList());
        List<Member> ranking = new ArrayList<>();
        int position = 0;
        for (FriendGroupStore.MemberWeek member : week) {
            ranking.add(new Member(++position, names.getOrDefault(member.userId(), ""), member.xp(),
                    member.sessions(), member.userId().equals(user.userId())));
        }
        return new GroupDetail(groupId, membership.group().name(), membership.owner(), start, start.plusDays(6),
                goal(membership.group(), week), ranking);
    }

    /** Código nuevo para invitar. El anterior deja de servir. Lo puede pedir cualquiera del grupo. */
    @Transactional
    public GroupInvite newCode(AuthenticatedUser user, UUID groupId) {
        RankingService.requireCommonUser(user);
        member(groupId, user.userId());
        String code = codeGenerator.generate();
        store.replaceCode(groupId, InviteCodeGenerator.hash(code));
        return new GroupInvite(groupId, code);
    }

    /** Salir del grupo. Si era quien lo creó, el grupo pasa a quien está hace más tiempo; si queda vacío, se borra. */
    @Transactional
    public void leave(AuthenticatedUser user, UUID groupId) {
        RankingService.requireCommonUser(user);
        member(groupId, user.userId());
        store.removeMember(groupId, user.userId());
        store.fixOwnership(groupId);
    }

    private FriendGroupStore.Membership member(UUID groupId, UUID userId) {
        return store.membership(groupId, userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                ErrorCode.GROUP_NOT_FOUND, "No encontramos ese grupo."));
    }

    private void checkGroupLimit(UUID userId) {
        if (store.memberships(userId).size() >= properties.maxGroupsPerUser()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.GROUP_LIMIT,
                    "Podés estar en hasta " + properties.maxGroupsPerUser() + " grupos.");
        }
    }

    private static WeeklyGoal goal(FriendGroupStore.Group group, List<FriendGroupStore.MemberWeek> week) {
        int sessions = week.stream().mapToInt(FriendGroupStore.MemberWeek::sessions).sum();
        return new WeeklyGoal(group.weeklyGoal(), sessions, sessions >= group.weeklyGoal());
    }

    private LocalDate weekStart(ZoneId zone) {
        return LocalDate.now(clock.withZone(zone)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
