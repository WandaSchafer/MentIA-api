package com.mentia.catalog.dto;

/** Schema {@code Stage} del contrato: una etapa con su nombre, su clave visual y los niveles que abarca. */
public record StageResponse(int number, String name, String visualKey, int levelFrom, int levelTo) {
}
