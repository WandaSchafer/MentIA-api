package com.mentia.performance.domain;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Ritmo de juego de una persona en un área (E2-05). Multiplica los tiempos; no cambia el nivel. */
@Entity
@Table(name = "pace_profiles")
public class PaceProfile {

    @EmbeddedId
    private Key id;

    @Column(name = "multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal multiplier;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaceProfile() {
    }

    public PaceProfile(UUID userId, UUID categoryId, double multiplier, Instant updatedAt) {
        this.id = new Key(userId, categoryId);
        change(multiplier, updatedAt);
    }

    public void change(double multiplier, Instant updatedAt) {
        this.multiplier = BigDecimal.valueOf(multiplier).setScale(2, RoundingMode.HALF_UP);
        this.updatedAt = updatedAt;
    }

    public UUID getCategoryId() {
        return id.categoryId;
    }

    public double getMultiplier() {
        return multiplier.doubleValue();
    }

    @Embeddable
    public static class Key implements Serializable {

        @Column(name = "user_id")
        private UUID userId;

        @Column(name = "category_id")
        private UUID categoryId;

        protected Key() {
        }

        public Key(UUID userId, UUID categoryId) {
            this.userId = userId;
            this.categoryId = categoryId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(categoryId, k.categoryId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, categoryId);
        }
    }
}
