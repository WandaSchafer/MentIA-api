package com.mentia.gamification.domain;

/** Por qué una persona tiene un juego desbloqueado (E2-06). */
public enum UnlockSource {
    /** Juego de arranque del área. */
    START,
    /** Llegó al nivel de la regla. */
    LEVEL,
    /** Lo eligió entre dos (segunda parte de E2-06). */
    CHOICE,
    /** Lo habilitó el supervisor (detalle por tipo de usuario). */
    MANUAL,
    /** Ya lo había jugado antes de que existieran los desbloqueos. */
    HISTORY
}
