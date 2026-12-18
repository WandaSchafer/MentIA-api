package com.mentia.catalog.domain;

import java.io.Serializable;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * Curva de parámetros de un ejercicio para niveles sin tope (E2-04), una por público (E2-23): {@code GENERAL} o
 * {@code SUPERVISED}.
 */
@Entity
@Table(name = "exercise_level_curves")
@IdClass(ExerciseLevelCurve.Key.class)
public class ExerciseLevelCurve {

    @Id
    @Column(name = "exercise_id")
    private UUID exerciseId;

    @Id
    @Column(name = "audience")
    private String audience;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "curve", nullable = false)
    private Map<String, Object> curve;

    protected ExerciseLevelCurve() {
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    public String getAudience() {
        return audience;
    }

    public Map<String, Object> getCurve() {
        return curve;
    }

    public record Key(UUID exerciseId, String audience) implements Serializable {
        public Key() {
            this(null, null);
        }
    }
}
