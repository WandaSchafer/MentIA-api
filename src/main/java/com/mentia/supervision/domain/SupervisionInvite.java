package com.mentia.supervision.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Invitación de un supervisado. Solo se guarda el hash del código. */
@Entity
@Table(name = "supervision_invites")
public class SupervisionInvite {

    @Id
    private UUID id;

    @Column(name = "supervised_id", nullable = false)
    private UUID supervisedId;

    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    protected SupervisionInvite() {
    }

    public SupervisionInvite(UUID supervisedId, String codeHash, Instant createdAt, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.supervisedId = supervisedId;
        this.codeHash = codeHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSupervisedId() {
        return supervisedId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public boolean isUsable(Instant now) {
        return usedAt == null && now.isBefore(expiresAt);
    }

    @Override
    public String toString() {
        return "SupervisionInvite[id=" + id + ", codeHash=***]";
    }
}
