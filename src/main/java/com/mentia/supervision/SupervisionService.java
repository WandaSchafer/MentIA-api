package com.mentia.supervision;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.auth.AuthService;
import com.mentia.common.error.ApiException;
import com.mentia.common.error.ErrorCode;
import com.mentia.gamification.AchievementService;
import com.mentia.progress.ProgressService;
import com.mentia.security.AuthenticatedUser;
import com.mentia.security.Role;
import com.mentia.supervision.domain.SupervisionInvite;
import com.mentia.supervision.domain.SupervisionLink;
import com.mentia.supervision.domain.SupervisionLink.Status;
import com.mentia.supervision.dto.InviteResponse;
import com.mentia.supervision.dto.LinkResponse;
import com.mentia.supervision.dto.SupervisedSummaryResponse;

/**
 * Invitaciones y vínculos. Cada operación vuelve a chequear el perfil del token, además de {@code SecurityConfig}
 * (regla 6 de CLAUDE.md). Un vínculo ajeno se responde como inexistente, para no revelar que existe.
 */
@Service
public class SupervisionService {

    private static final String INVALID_INVITE_DETAIL =
            "El código no es válido o ya venció. Pedile a la persona que genere uno nuevo.";

    private final SupervisionInviteRepository invites;
    private final SupervisionLinkRepository links;
    private final InviteCodeGenerator codeGenerator;
    private final AuthService authService;
    private final ProgressService progressService;
    private final AchievementService achievementService;
    private final SupervisionProperties properties;
    private final Clock clock;

    public SupervisionService(SupervisionInviteRepository invites, SupervisionLinkRepository links,
            InviteCodeGenerator codeGenerator, AuthService authService, ProgressService progressService,
            AchievementService achievementService, SupervisionProperties properties, Clock clock) {
        this.invites = invites;
        this.links = links;
        this.codeGenerator = codeGenerator;
        this.authService = authService;
        this.progressService = progressService;
        this.achievementService = achievementService;
        this.properties = properties;
        this.clock = clock;
    }

    /** El supervisado genera un código nuevo. El anterior, si estaba pendiente, deja de servir. */
    @Transactional
    public InviteResponse createInvite(AuthenticatedUser principal) {
        requireProfile(principal, Role.SUPERVISED);
        Instant now = clock.instant();
        invites.expirePending(principal.userId(), now);
        String code = codeGenerator.generate();
        SupervisionInvite invite = invites.save(new SupervisionInvite(principal.userId(),
                InviteCodeGenerator.hash(code), now, now.plus(properties.inviteTtl())));
        return new InviteResponse(code, invite.getExpiresAt());
    }

    /** El supervisor ingresa el código y queda vinculado. */
    @Transactional
    public LinkResponse acceptInvite(AuthenticatedUser principal, String code) {
        requireProfile(principal, Role.SUPERVISOR);
        Instant now = clock.instant();
        SupervisionInvite invite = invites.findByCodeHash(InviteCodeGenerator.hash(code))
                .filter(i -> i.isUsable(now))
                .orElseThrow(SupervisionService::invalidInvite);
        UUID supervisorId = principal.userId();
        UUID supervisedId = invite.getSupervisedId();

        if (links.existsBySupervisorIdAndSupervisedIdAndStatus(supervisorId, supervisedId, Status.ACTIVE)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.LINK_EXISTS,
                    "Ya acompañás a esta persona.");
        }
        if (links.countBySupervisorIdAndStatus(supervisorId, Status.ACTIVE) >= properties.maxSupervised()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.SUPERVISION_LIMIT,
                    "Llegaste al máximo de " + properties.maxSupervised() + " personas a cargo.");
        }
        // Dos supervisores con el mismo código a la vez: solo uno lo usa.
        if (invites.markUsed(invite.getId(), now) == 0) {
            throw invalidInvite();
        }
        SupervisionLink link;
        try {
            link = links.saveAndFlush(new SupervisionLink(supervisorId, supervisedId, now));
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.LINK_EXISTS, "Ya acompañás a esta persona.");
        }
        return toResponse(link, supervisedId, usernames(Set.of(supervisedId)));
    }

    /** Personas que acompaña el supervisor. */
    @Transactional(readOnly = true)
    public List<LinkResponse> supervised(AuthenticatedUser principal) {
        requireProfile(principal, Role.SUPERVISOR);
        List<SupervisionLink> active = links.findBySupervisorIdAndStatusOrderByCreatedAtAsc(principal.userId(),
                Status.ACTIVE);
        Map<UUID, String> names = usernames(active.stream().map(SupervisionLink::getSupervisedId)
                .collect(Collectors.toSet()));
        return active.stream().map(l -> toResponse(l, l.getSupervisedId(), names)).toList();
    }

    /** Quiénes acompañan al supervisado. */
    @Transactional(readOnly = true)
    public List<LinkResponse> supervisors(AuthenticatedUser principal) {
        requireProfile(principal, Role.SUPERVISED);
        List<SupervisionLink> active = links.findBySupervisedIdAndStatusOrderByCreatedAtAsc(principal.userId(),
                Status.ACTIVE);
        Map<UUID, String> names = usernames(active.stream().map(SupervisionLink::getSupervisorId)
                .collect(Collectors.toSet()));
        return active.stream().map(l -> toResponse(l, l.getSupervisorId(), names)).toList();
    }

    /**
     * Resumen de una persona que acompaña el supervisor: progreso, racha, XP y logros. Solo con un vínculo activo
     * propio; si no, responde como inexistente. No incluye el historial de sesiones ni el detalle por área: eso se
     * define con el detalle por tipo de usuario.
     */
    @Transactional(readOnly = true)
    public SupervisedSummaryResponse supervisedSummary(AuthenticatedUser principal, UUID linkId) {
        requireProfile(principal, Role.SUPERVISOR);
        SupervisionLink link = links.findById(linkId)
                .filter(SupervisionLink::isActive)
                .filter(l -> l.getSupervisorId().equals(principal.userId()))
                .orElseThrow(SupervisionService::linkNotFound);
        UUID supervisedId = link.getSupervisedId();
        return new SupervisedSummaryResponse(link.getId(), usernames(Set.of(supervisedId)).get(supervisedId),
                link.getCreatedAt(), progressService.summary(supervisedId), achievementService.list(supervisedId));
    }

    /** Cualquiera de los dos lados corta el vínculo. Uno ajeno o ya cortado responde como inexistente. */
    @Transactional
    public void revoke(AuthenticatedUser principal, UUID linkId) {
        if (principal.role() != Role.SUPERVISOR && principal.role() != Role.SUPERVISED) {
            throw forbidden();
        }
        SupervisionLink link = links.findById(linkId)
                .filter(SupervisionLink::isActive)
                .filter(l -> principal.role() == Role.SUPERVISOR
                        ? l.getSupervisorId().equals(principal.userId())
                        : l.getSupervisedId().equals(principal.userId()))
                .orElseThrow(SupervisionService::linkNotFound);
        link.revoke(principal.userId(), clock.instant());
    }

    /**
     * Para los módulos que muestran datos de un supervisado: verdadero solo si hay un vínculo activo entre los dos.
     */
    @Transactional(readOnly = true)
    public boolean isActiveSupervisor(UUID supervisorId, UUID supervisedId) {
        return links.existsBySupervisorIdAndSupervisedIdAndStatus(supervisorId, supervisedId, Status.ACTIVE);
    }

    private Map<UUID, String> usernames(Set<UUID> ids) {
        return authService.findUsernames(ids);
    }

    private static LinkResponse toResponse(SupervisionLink link, UUID other, Map<UUID, String> names) {
        return new LinkResponse(link.getId(), names.get(other), link.getCreatedAt());
    }

    private static void requireProfile(AuthenticatedUser principal, Role profile) {
        if (principal.role() != profile) {
            throw forbidden();
        }
    }

    private static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN,
                "No tenés acceso a este recurso con el perfil actual.");
    }

    private static ApiException linkNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.LINK_NOT_FOUND, "No encontramos ese vínculo.");
    }

    private static ApiException invalidInvite() {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_INVITE, INVALID_INVITE_DETAIL);
    }
}
