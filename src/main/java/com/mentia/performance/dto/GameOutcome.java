package com.mentia.performance.dto;

import java.util.UUID;

/** Lo que dejó una sesión en un juego (E2-22): el nivel y el progreso con los que sigue y las rondas que se jugaron. */
public record GameOutcome(UUID categoryId, int newLevel, int newProgress, int rounds) {
}
