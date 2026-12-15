package com.mentia.ai;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.engine.AgentProperties;
import com.mentia.engine.AgentProposal;

/**
 * El agente que propone la próxima sesión (E2-07). Un solo agente con dos perfiles: el del usuario común (desafío y
 * variedad) y el del supervisado (calma, poco cambio y que la sesión salga bien). Solo propone: el motor revisa la
 * propuesta con {@code engine.ProposalValidator} antes de usarla. Si la IA está apagada, falla, tarda o se pasa del
 * tope, no hay propuesta y el motor arma la sesión como siempre.
 */
@Service
public class SessionAgent {

    private static final Logger log = LoggerFactory.getLogger(SessionAgent.class);

    static final String COMMON_PROMPT = """
            Sos el entrenador de una app de juegos de entrenamiento mental. Armás la próxima sesión de una persona a
            partir de cómo le fue en sus últimas sesiones. Buscá desafío y variedad: subí un nivel en un área si le fue
            muy bien y rápido, bajá uno si le está costando, y rotá juegos para que no se aburra. Usá el tipo de error:
            pocas sustituciones es casi bien; muchos errores de todo tipo es que está difícil.""";

    static final String SUPERVISED_PROMPT = """
            Sos el entrenador de una app de juegos de entrenamiento mental para una persona que juega acompañada, por lo
            general un adulto mayor. Priorizá que la sesión salga bien y no frustre: cambiá poco, repetí los juegos que
            ya conoce y traé como mucho un juego nuevo. Subí de nivel solo si le fue muy bien dos sesiones seguidas en
            esa área y bajá solo si le costó dos sesiones seguidas. No le pidas más velocidad.""";

    static final String FORMAT = """

            Reglas: usá solo juegos de la lista, como mucho maxPerExercise veces cada uno y maxItems en total, que
            entren en sessionMinutes. levelSteps va de -maxLevelStep a maxLevelStep por área; no subas un área con
            stageGate en true. pace es un multiplicador del tiempo (más de 1 da más tiempo), cambialo de a poco o no lo
            mandes. reason es una línea corta en español rioplatense, sin términos de salud ni comparaciones con otras
            personas. Respondé solo con un JSON así, sin texto alrededor:
            {"games": ["CODIGO", ...], "levelSteps": {"AREA": 0}, "pace": {"AREA": 1.0}, "reason": "..."}""";

    private final GuardedAiService ai;
    private final AiProperties aiProperties;
    private final AgentProperties agent;
    private final ObjectMapper json;
    private final ObjectMapper lenient;

    public SessionAgent(GuardedAiService ai, AiProperties aiProperties, AgentProperties agent,
            ObjectMapper objectMapper) {
        this.ai = ai;
        this.aiProperties = aiProperties;
        this.agent = agent;
        this.json = objectMapper;
        // La respuesta de la IA puede traer campos de más: se ignoran (la API sigue rechazando propiedades desconocidas).
        this.lenient = objectMapper.copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /** Si tiene sentido pedir propuestas: el agente y la IA prendidos. */
    public boolean active() {
        return agent.enabled() && aiProperties.enabled();
    }

    /**
     * Pide la propuesta. {@code userId} solo se usa para la cuota de la persona; nunca va al proveedor.
     *
     * @return vacío si la IA no está, falla, se pasa del tope o responde algo que no se puede leer
     */
    public Optional<AgentProposal> propose(UUID userId, boolean supervised, AgentSummary summary) {
        if (!active()) {
            return Optional.empty();
        }
        try {
            AiRequest request = new AiRequest((supervised ? SUPERVISED_PROMPT : COMMON_PROMPT) + FORMAT,
                    json.writeValueAsString(summary), agent.aiMaxTokens());
            String text = ai.generate(AiPurpose.SESSION_PROPOSAL, request, userId).text();
            return parse(text);
        } catch (AiUnavailableException e) {
            log.info("Sin propuesta del agente: la IA no está disponible ({})", e.getClass().getSimpleName());
        } catch (RuntimeException | JsonProcessingException e) {
            log.warn("Sin propuesta del agente: {}", e.getClass().getSimpleName());
        }
        return Optional.empty();
    }

    /** Toma el primer objeto JSON de la respuesta. Vacío si no hay o si no trae juegos. */
    Optional<AgentProposal> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return Optional.empty();
        }
        try {
            AgentProposal proposal = lenient.readValue(text.substring(start, end + 1), AgentProposal.class);
            return proposal.games().isEmpty() ? Optional.empty() : Optional.of(proposal);
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }
}
