package com.mentia.profile.dto;

import com.mentia.profile.domain.ColorPalette;

/** Preferencias de colores para armar sesiones (E2-13). */
public record ColorPreferences(ColorPalette palette, boolean hideColorGames) {

    public static final ColorPreferences DEFAULT = new ColorPreferences(ColorPalette.DEFAULT, false);

    /** Para la selección de variantes del catálogo, que no conoce el enum. */
    public String paletteCode() {
        return palette.name();
    }
}
