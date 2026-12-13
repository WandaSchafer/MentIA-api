package com.mentia.catalog.domain;

import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Curva de parámetros de un ejercicio para niveles sin tope (E2-04). */
@Entity
@Table(name = "exercise_level_curves")
public class ExerciseLevelCurve {

    @Id
    @Column(name = "exercise_id")
    private UUID exerciseId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "curve", nullable = false)
    private Map<String, Object> curve;

    protected ExerciseLevelCurve() {
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    public Map<String, Object> getCurve() {
        return curve;
    }
}
