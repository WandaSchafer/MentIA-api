package com.mentia.engine;

import java.util.List;
import java.util.Map;

/**
 * Lo que propone el agente para la próxima sesión de una persona (E2-07). Solo usa códigos de juego y de área, nunca
 * IDs ni datos de la persona.
 *
 * @param games      códigos de juego en el orden en que se juegan (puede repetir)
 * @param levelSteps por código de área, cuántos niveles sube (positivo) o baja (negativo); las que no están no cambian
 * @param pace       por código de área, el ritmo propuesto; las que no están siguen con el suyo
 * @param reason     motivo en una línea, para el {@code rationale}
 */
public record AgentProposal(List<String> games, Map<String, Integer> levelSteps, Map<String, Double> pace,
        String reason) {

    public AgentProposal {
        games = games == null ? List.of() : List.copyOf(games);
        levelSteps = levelSteps == null ? Map.of() : Map.copyOf(levelSteps);
        pace = pace == null ? Map.of() : Map.copyOf(pace);
    }
}
