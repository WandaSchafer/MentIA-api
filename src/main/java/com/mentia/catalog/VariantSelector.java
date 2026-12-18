package com.mentia.catalog;

import java.util.UUID;

import com.mentia.catalog.dto.VariantDefinition;

/**
 * Elige la variante de un ejercicio para un ítem de sesión. La implementación (en el módulo engine) aplica
 * la rotación según el uso reciente del usuario.
 */
public interface VariantSelector {

    /** Paleta de colores de referencia (E2-13). */
    String DEFAULT_PALETTE = "DEFAULT";

    default VariantDefinition pick(UUID userId, UUID exerciseId, int level) {
        return pick(userId, exerciseId, level, DEFAULT_PALETTE, Audience.GENERAL);
    }

    default VariantDefinition pick(UUID userId, UUID exerciseId, int level, String palette) {
        return pick(userId, exerciseId, level, palette, Audience.GENERAL);
    }

    /**
     * Solo entre las variantes que sirven para la paleta de la persona (E2-13) y para su público (E2-23). El público
     * pesa más que la paleta: si ninguna sirve para las dos cosas, se prioriza el público.
     */
    VariantDefinition pick(UUID userId, UUID exerciseId, int level, String palette, Audience audience);
}
