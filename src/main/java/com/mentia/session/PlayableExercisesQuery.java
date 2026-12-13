package com.mentia.session;

import java.util.Set;
import java.util.UUID;

/**
 * Juegos que una persona puede jugar en una sesión de entrenamiento (E2-06). La implementa gamificación, que antes
 * desbloquea lo que le corresponde por nivel. Si no hay implementación, se pueden jugar todos.
 */
public interface PlayableExercisesQuery {

    Set<UUID> playableExercises(UUID userId);
}
