package com.mentia.engine;

import com.mentia.engine.DifficultyEngine.Adjustment;
import com.mentia.engine.DifficultyEngine.Decision;

/**
 * Desafío de etapa (E2-11). El último nivel de cada etapa (10, 20, 30...) es una puerta: el área no sube de ahí por
 * puntos, sino pasando un desafío. Cuando el progreso llega al techo, la próxima sesión trae los juegos de esa área un
 * nivel más arriba (el primero de la etapa siguiente). Si la precisión promedio llega a {@code pass-accuracy}, el área
 * cambia de etapa y gana la insignia de la etapa que cerró; si no, sigue en el mismo nivel con
 * {@code retry-progress} y lo vuelve a intentar cuando llegue otra vez al techo. Funciones puras.
 * <p>
 * Nunca se usa con el usuario supervisado: para esa persona los niveles suben como siempre.
 */
public class StageChallengeRules {

    /** Parámetro del ítem que le dice al front que es parte de un desafío de etapa. */
    public static final String CHALLENGE_PARAM = "stageChallenge";

    private final StageChallengeProperties properties;
    private final EngineProperties engine;
    private final AdaptationProperties adaptation;

    public StageChallengeRules(StageChallengeProperties properties, EngineProperties engine,
            AdaptationProperties adaptation) {
        this.properties = properties;
        this.engine = engine;
        this.adaptation = adaptation;
    }

    public boolean enabled() {
        return properties.enabled();
    }

    /** Si el nivel es el último de su etapa. */
    public boolean atStageEnd(int level) {
        return level >= engine.stageSize() && level % engine.stageSize() == 0 && level < engine.levelMax();
    }

    /** Si la próxima sesión del área tiene que ser el desafío: último nivel de la etapa con el progreso en el techo. */
    public boolean ready(int level, int progress) {
        return properties.enabled() && atStageEnd(level) && progress >= AdaptationProperties.MAX;
    }

    /**
     * Ajuste normal del motor con la puerta: si iba a subir desde el último nivel de una etapa, se queda en ese nivel
     * con el progreso en el techo, esperando el desafío.
     */
    public Decision gate(int levelBefore, Decision decision) {
        if (properties.enabled() && decision.adjustment() == Adjustment.UP && atStageEnd(levelBefore)) {
            return new Decision(levelBefore, AdaptationProperties.MAX, decision.points(), Adjustment.KEEP);
        }
        return decision;
    }

    /**
     * Resultado del desafío.
     *
     * @param level    nivel del área antes del desafío (el último de su etapa)
     * @param accuracy precisión promedio de los ítems del desafío
     * @param points   puntos que sumaron esos ítems según el motor (solo informativo)
     */
    public Result resolve(int level, double accuracy, int points) {
        int stage = engine.stage(level);
        if (accuracy >= properties.passAccuracy()) {
            return new Result(new Decision(level + 1, adaptation.levelProgress().start(), points, Adjustment.UP),
                    stage, true);
        }
        return new Result(new Decision(level, properties.retryProgress(), points, Adjustment.KEEP), stage, false);
    }

    /** {@code stage}: la etapa que se intentó cerrar. */
    public record Result(Decision decision, int stage, boolean passed) {
    }
}
