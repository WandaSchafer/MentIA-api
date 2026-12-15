package com.mentia.gamification.dto;

import java.time.Instant;
import java.util.List;

import com.mentia.catalog.domain.ExerciseType;
import com.mentia.gamification.domain.UnlockSource;

/** Schema {@code Unlocks} del contrato: los juegos de cada área, desbloqueados o no, y en qué nivel se abren. */
public record UnlocksResponse(List<Area> categories) {

    public record Area(String category, int level, List<Game> games) {
    }

    /**
     * @param exerciseType tipo de juego, para el ícono de la biblioteca (E2-21)
     * @param description  consigna corta del juego
     * @param unlockLevel nivel del área en el que se desbloquea, o null si el juego está abierto para todos
     * @param source      por qué lo tiene desbloqueado, o null si no lo tiene
     * @param trialAvailable si todavía puede probarlo una vez (está bloqueado y no completó la prueba)
     */
    public record Game(String exerciseCode, ExerciseType exerciseType, String name, String description,
            boolean unlocked, Integer unlockLevel, UnlockSource source,
            Instant unlockedAt, boolean trialAvailable) {
    }
}
