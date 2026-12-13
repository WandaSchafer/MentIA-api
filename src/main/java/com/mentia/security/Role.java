package com.mentia.security;

/**
 * Perfil con el que actúa una request (viaja en el JWT).
 * <ul>
 *   <li>{@code USER}: usuario común, entrena.</li>
 *   <li>{@code SUPERVISED}: persona supervisada, entrena con una versión simple.</li>
 *   <li>{@code SUPERVISOR}: perfil que una cuenta {@code USER} o {@code ADMIN} activa para acompañar a supervisados.
 *       No es un tipo de cuenta: la misma persona cambia entre entrenar y supervisar.</li>
 *   <li>{@code ADMIN}: herramientas de administración y debug. Se asigna a mano en la base; ver README.</li>
 * </ul>
 * El tipo de cuenta guardado en {@code users.role} es siempre {@code USER}, {@code ADMIN} o {@code SUPERVISED}.
 */
public enum Role {
    USER,
    ADMIN,
    SUPERVISOR,
    SUPERVISED;

    public String authority() {
        return "ROLE_" + name();
    }

    /** Perfiles con los que se entrena (sesiones, evaluación, progreso, perfil de entrenamiento). */
    public boolean trains() {
        return this != SUPERVISOR;
    }
}
