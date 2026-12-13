package com.mentia.gamification.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Nivel del área en el que se desbloquea un juego (E2-06). Un juego sin regla está abierto para todos. */
@Entity
@Table(name = "unlock_rules")
public class UnlockRule {

    @Id
    @Column(name = "exercise_id")
    private UUID exerciseId;

    @Column(name = "min_level", nullable = false)
    private int minLevel;

    @Column(name = "choice_group", length = 40)
    private String choiceGroup;

    protected UnlockRule() {
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    public int getMinLevel() {
        return minLevel;
    }

    public String getChoiceGroup() {
        return choiceGroup;
    }
}
