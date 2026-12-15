package com.mentia.ai;

import java.util.List;
import java.util.Map;

/**
 * Lo único que recibe el agente para proponer la próxima sesión (E2-07): datos de juego, sin IDs, username, edad ni
 * nada que identifique a la persona (regla 7 del CLAUDE.md). Las áreas y los juegos van por código.
 *
 * @param sessionMinutes   duración que eligió la persona (no se cambia)
 * @param maxItems         ítems por sesión como máximo
 * @param maxPerExercise   veces que puede repetirse un juego en la sesión
 * @param maxLevelStep     niveles que puede subir o bajar un área por sesión
 * @param areas            nivel, progreso y ritmo de cada área
 * @param games            juegos que se pueden jugar hoy, con cómo le fue en las últimas sesiones
 * @param lastSessionGames juegos de la última sesión, en orden, para variar
 */
public record AgentSummary(int sessionMinutes, int maxItems, int maxPerExercise, int maxLevelStep, List<Area> areas,
        List<Game> games, List<String> lastSessionGames) {

    /**
     * @param stageGate        está en el último nivel de una etapa: no puede subir (se pasa con el desafío)
     * @param recentAccuracies precisión del área en sus últimas sesiones, de la más reciente a la más vieja
     */
    public record Area(String code, int level, int progress, double pace, boolean stageGate,
            List<Double> recentAccuracies) {
    }

    /**
     * @param known          ya lo jugó alguna vez
     * @param attempts       intentos en las últimas sesiones
     * @param avgAccuracy    precisión promedio en esos intentos, o null si no hay
     * @param avgResponseMs  tiempo de respuesta promedio, o null si no hay
     * @param referenceMs    tiempo de referencia: el objetivo del juego (con su ritmo) o, en los juegos sin tiempo, su
     *                       tiempo típico (E2-19); null si no hay
     * @param errors         totales por tipo de error del puntaje parcial (E2-12), solo los que aparecen
     */
    public record Game(String code, String area, boolean known, int attempts, Double avgAccuracy,
            Integer avgResponseMs, Integer referenceMs, Map<String, Integer> errors) {
    }
}
