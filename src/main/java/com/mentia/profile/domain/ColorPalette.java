package com.mentia.profile.domain;

/**
 * Paleta de colores de los juegos (E2-13). Es una preferencia de juego: no se guarda ni se pide ningún dato de salud.
 */
public enum ColorPalette {
    DEFAULT,
    /** Sin pares rojo y verde. */
    RED_GREEN_SAFE,
    /** Sin pares azul y amarillo. */
    BLUE_YELLOW_SAFE,
    HIGH_CONTRAST
}
