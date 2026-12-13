package com.mentia.gamification.domain;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** Un juego que una persona tiene desbloqueado (E2-06). Una vez desbloqueado no se pierde, aunque baje de nivel. */
@Entity
@Table(name = "user_unlocks")
public class UserUnlock {

    @EmbeddedId
    private Key id;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private UnlockSource source;

    @Column(name = "unlocked_at", nullable = false)
    private Instant unlockedAt;

    protected UserUnlock() {
    }

    public UserUnlock(UUID userId, UUID exerciseId, UnlockSource source, Instant unlockedAt) {
        this.id = new Key(userId, exerciseId);
        this.source = source;
        this.unlockedAt = unlockedAt;
    }

    public UUID getExerciseId() {
        return id.exerciseId();
    }

    public UnlockSource getSource() {
        return source;
    }

    public Instant getUnlockedAt() {
        return unlockedAt;
    }

    @Embeddable
    public record Key(
            @Column(name = "user_id") UUID userId,
            @Column(name = "exercise_id") UUID exerciseId) implements Serializable {
    }
}
