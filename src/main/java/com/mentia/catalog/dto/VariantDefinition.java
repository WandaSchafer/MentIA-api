package com.mentia.catalog.dto;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mentia.catalog.domain.ExerciseVariant;

/**
 * @param palettes paletas de colores para las que sirve la variante (E2-13), o null si no depende del color
 */
public record VariantDefinition(UUID id, UUID exerciseId, String variantKey, Map<String, Object> content,
        List<String> palettes) {

    public VariantDefinition(UUID id, UUID exerciseId, String variantKey, Map<String, Object> content) {
        this(id, exerciseId, variantKey, content, null);
    }

    public static VariantDefinition from(ExerciseVariant variant) {
        return new VariantDefinition(variant.getId(), variant.getExerciseId(), variant.getVariantKey(),
                variant.getContent(), variant.getPalettes() == null ? null : List.copyOf(variant.getPalettes()));
    }

    /** Si sirve para esa paleta: las variantes que no dependen del color sirven para todas. */
    public boolean suits(String palette) {
        return palettes == null || palettes.contains(palette);
    }
}
