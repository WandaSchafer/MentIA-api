package com.mentia.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mentia.common.SafeText;

/**
 * El motor revisa la propuesta del agente antes de usarla (E2-07, regla 3 del CLAUDE.md). Función pura: recibe la
 * propuesta y los datos de ese momento, y devuelve qué se usa.
 * <ul>
 *   <li><b>Juegos</b> (parte importante): todos desbloqueados, activos y permitidos (colores, área pedida), como
 *       mucho {@code max-per-exercise} veces cada uno y {@code max-items} en total. El supervisado trae como mucho
 *       {@code max-new-games} juegos que nunca jugó. Si algo falla, se descarta toda la propuesta.</li>
 *   <li><b>Nivel</b> (parte importante): salto de hasta {@code max-level-step} por área, nunca debajo del mínimo ni
 *       pasando por arriba del último nivel de una etapa (eso es el desafío de etapa). Con el perfil del supervisado,
 *       subir pide {@code level-up-after} sesiones seguidas bien jugadas en el área y bajar,
 *       {@code level-down-after} sesiones flojas seguidas. Si algo falla, se descarta toda la propuesta.</li>
 *   <li><b>Ritmo</b>: dentro del rango de E2-05, con un cambio de hasta {@code max-pace-step} y nunca más rápido que
 *       {@code min-pace}. Si falla, esa área sigue con su ritmo y el resto de la propuesta se usa igual.</li>
 *   <li><b>Motivo</b>: una línea, sin términos clínicos ni comparaciones. Si falla, se usa un texto fijo.</li>
 * </ul>
 */
public class ProposalValidator {

    private static final double EPSILON = 1e-9;

    private final AgentProperties agent;
    private final AdaptationProperties adaptation;
    private final PaceProperties pace;
    private final EngineProperties engine;

    public ProposalValidator(AgentProperties agent, AdaptationProperties adaptation, PaceProperties pace,
            EngineProperties engine) {
        this.agent = agent;
        this.adaptation = adaptation;
        this.pace = pace;
        this.engine = engine;
    }

    /**
     * @param level            nivel actual del área
     * @param pace             ritmo actual del área
     * @param stageGate        el área está en el último nivel de una etapa y solo sube con el desafío
     * @param recentAccuracies precisión del área en sus últimas sesiones, de la más reciente a la más vieja
     */
    public record Area(int level, double pace, boolean stageGate, List<Double> recentAccuracies) {
    }

    /** Un juego que la persona puede jugar hoy. {@code known}: ya lo jugó alguna vez. */
    public record Game(String areaCode, boolean known) {
    }

    /**
     * @param areas  por código de área
     * @param games  solo los juegos permitidos hoy, por código
     */
    public record Context(Map<String, Area> areas, Map<String, Game> games, boolean supervised, int maxPerExercise,
            int maxItems) {
    }

    /**
     * Resultado de la revisión. Si {@code accepted}, la sesión se arma con {@code games}, el nivel de cada área de
     * {@code levels} y los ritmos de {@code pace} (solo las áreas que cambian). {@code reason} es null si el motivo no
     * pasó. {@code notes} cuenta lo que se dejó afuera; {@code rejection}, por qué se descartó todo.
     */
    public record Result(boolean accepted, List<String> games, Map<String, Integer> levels, Map<String, Double> pace,
            String reason, List<String> notes, String rejection) {

        static Result rejected(String why) {
            return new Result(false, List.of(), Map.of(), Map.of(), null, List.of(), why);
        }
    }

    public Result validate(AgentProposal proposal, Context context) {
        AgentProperties.Profile profile = agent.profile(context.supervised());

        // Juegos.
        if (proposal.games().isEmpty()) {
            return Result.rejected("La propuesta no trae juegos.");
        }
        if (proposal.games().size() > context.maxItems()) {
            return Result.rejected("La propuesta trae más juegos que el máximo por sesión.");
        }
        Map<String, Integer> counts = new HashMap<>();
        Set<String> newGames = new LinkedHashSet<>();
        for (String code : proposal.games()) {
            Game game = context.games().get(code);
            if (game == null) {
                return Result.rejected("El juego " + code + " no se puede jugar hoy.");
            }
            if (counts.merge(code, 1, Integer::sum) > context.maxPerExercise()) {
                return Result.rejected("El juego " + code + " se repite más de lo permitido.");
            }
            if (!game.known()) {
                newGames.add(code);
            }
        }
        if (newGames.size() > profile.maxNewGames()) {
            return Result.rejected("La propuesta trae más juegos nuevos que los permitidos.");
        }

        // Nivel.
        Map<String, Integer> levels = new LinkedHashMap<>();
        context.areas().forEach((code, area) -> levels.put(code, area.level()));
        for (Map.Entry<String, Integer> entry : proposal.levelSteps().entrySet()) {
            Area area = context.areas().get(entry.getKey());
            int step = entry.getValue() == null ? 0 : entry.getValue();
            if (area == null) {
                return Result.rejected("El área " + entry.getKey() + " no existe.");
            }
            if (step == 0) {
                continue;
            }
            if (Math.abs(step) > profile.maxLevelStep()) {
                return Result.rejected("El cambio de nivel en " + entry.getKey() + " es más grande que el permitido.");
            }
            if (step > 0 && area.stageGate()) {
                return Result.rejected("El área " + entry.getKey() + " solo sube de etapa con el desafío.");
            }
            if (step > 0 && !streak(area.recentAccuracies(), profile.levelUpAfter(), true)) {
                return Result.rejected("Para subir " + entry.getKey() + " faltan sesiones seguidas bien jugadas.");
            }
            if (step < 0 && !streak(area.recentAccuracies(), profile.levelDownAfter(), false)) {
                return Result.rejected("Para bajar " + entry.getKey() + " faltan sesiones flojas seguidas.");
            }
            int target = area.level() + step;
            if (target < engine.levelMin() || target > engine.levelMax()) {
                return Result.rejected("El nivel propuesto en " + entry.getKey() + " está fuera del rango.");
            }
            levels.put(entry.getKey(), target);
        }

        // Ritmo: se queda con lo que pasa.
        List<String> notes = new ArrayList<>();
        Map<String, Double> paces = new LinkedHashMap<>();
        proposal.pace().forEach((code, value) -> {
            Area area = context.areas().get(code);
            if (area == null || value == null) {
                notes.add("Ritmo de " + code + " ignorado: el área no existe.");
                return;
            }
            boolean inRange = value >= pace.min() - EPSILON && value <= pace.max() + EPSILON;
            boolean smallStep = Math.abs(value - area.pace()) <= profile.maxPaceStep() + EPSILON;
            boolean notTooFast = value >= profile.minPace() - EPSILON || value >= area.pace() - EPSILON;
            if (inRange && smallStep && notTooFast) {
                if (Math.abs(value - area.pace()) > EPSILON) {
                    paces.put(code, value);
                }
            } else {
                notes.add("Ritmo de " + code + " ignorado: fuera de los límites.");
            }
        });

        String reason = proposal.reason() == null ? null : proposal.reason().strip();
        if (reason != null && !SafeText.isSafeLine(reason, agent.maxReasonChars())) {
            notes.add("Motivo reemplazado por un texto fijo.");
            reason = null;
        }
        return new Result(true, proposal.games(), levels, paces, reason, notes, null);
    }

    /** Las últimas {@code needed} sesiones del área bien jugadas (o flojas, si {@code up} es false). */
    private boolean streak(List<Double> recent, int needed, boolean up) {
        if (needed <= 0) {
            return true;
        }
        if (recent.size() < needed) {
            return false;
        }
        return recent.subList(0, needed).stream()
                .allMatch(a -> up ? a >= adaptation.accuracyUp() : a < adaptation.accuracyDown());
    }
}
