package com.mentia.supervision;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.mentia.supervision.domain.SupervisionInvite;

interface SupervisionInviteRepository extends JpaRepository<SupervisionInvite, UUID> {

    Optional<SupervisionInvite> findByCodeHash(String codeHash);

    /** Deja sin efecto las invitaciones pendientes del supervisado: tiene una sola vigente por vez. */
    @Modifying
    @Query("update SupervisionInvite i set i.usedAt = :now where i.supervisedId = :supervisedId and i.usedAt is null")
    int expirePending(@Param("supervisedId") UUID supervisedId, @Param("now") Instant now);

    /** Marca la invitación como usada solo si nadie la usó antes. Devuelve 0 si otra request ganó. */
    @Modifying
    @Query("update SupervisionInvite i set i.usedAt = :now where i.id = :id and i.usedAt is null")
    int markUsed(@Param("id") UUID id, @Param("now") Instant now);
}
