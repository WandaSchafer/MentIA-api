package com.mentia.catalog.dto;

import java.util.Map;
import java.util.Set;

/** Modificador de nivel del catálogo (E2-11): desde qué nivel y en qué juegos se puede usar, y sus parámetros. */
public record ModifierDefinition(String code, String name, String description, int minLevel,
        Set<String> exerciseCodes, Map<String, Object> params) {
}
