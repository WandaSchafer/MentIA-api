package com.mentia.catalog;

/**
 * Público para el que está pensada una curva o una variante (E2-23). El usuario común entrena con la escala
 * {@link #GENERAL}; el supervisado, con la {@link #SUPERVISED} cuando el juego la tiene.
 */
public enum Audience {
    GENERAL,
    SUPERVISED;

    public static Audience of(boolean supervised) {
        return supervised ? SUPERVISED : GENERAL;
    }
}
