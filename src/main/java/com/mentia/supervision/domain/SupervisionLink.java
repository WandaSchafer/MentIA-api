package com.mentia.supervision.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "supervision_links")
public class SupervisionLink {

    public enum Status { ACTIVE, REVOKED }

    @Id
    private UUID id;

    @Column(name = "supervisor_id", nullable = false)
    private UUID supervisorId;

    @Column(name = "supervised_id", nullable = false)
    private UUID supervisedId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by")
    private UUID revokedBy;

    protected SupervisionLink() {
    }

    public SupervisionLink(UUID supervisorId, UUID supervisedId, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.supervisorId = supervisorId;
        this.supervisedId = supervisedId;
        this.status = Status.ACTIVE;
        this.createdAt = createdAt;
    }

    public boolean involves(UUID userId) {
        return supervisorId.equals(userId) || supervisedId.equals(userId);
    }

    public boolean isActive() {
        return status == Status.ACTIVE;
    }

    public void revoke(UUID by, Instant now) {
        status = Status.REVOKED;
        revokedAt = now;
        revokedBy = by;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSupervisorId() {
        return supervisorId;
    }

    public UUID getSupervisedId() {
        return supervisedId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
