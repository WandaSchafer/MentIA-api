package com.mentia.session.domain;

public enum SessionType {
    INITIAL_ASSESSMENT,
    TRAINING,
    /** Probar una vez un juego bloqueado (E2-06): un solo ítem, no mueve nivel, ritmo, XP ni racha. */
    TRIAL
}
