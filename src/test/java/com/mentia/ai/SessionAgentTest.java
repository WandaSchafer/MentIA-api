package com.mentia.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.engine.AgentProperties;
import com.mentia.engine.AgentProposal;

class SessionAgentTest {

    private static final AgentProperties AGENT = new AgentProperties(true, Duration.ofDays(1), Duration.ofHours(24),
            140, 600, new AgentProperties.Profiles(
                    new AgentProperties.Profile(1, 0, 0, 0.2, 0.5, 99),
                    new AgentProperties.Profile(1, 2, 2, 0.1, 1.0, 1)));
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
    private static final UUID USER = UUID.randomUUID();
    private static final AgentSummary SUMMARY = new AgentSummary(10, 12, 3, 1,
            List.of(new AgentSummary.Area("ATENCION", 5, 60, 1.0, false, List.of(0.9, 0.8))),
            List.of(new AgentSummary.Game("STROOP", "ATENCION", true, 4, 0.9, 1200, 1300, Map.of())),
            List.of("STROOP"));

    private final GuardedAiService ai = mock(GuardedAiService.class);

    private SessionAgent agent(boolean aiEnabled) {
        AiProperties properties = mock(AiProperties.class);
        given(properties.enabled()).willReturn(aiEnabled);
        return new SessionAgent(ai, properties, AGENT, JSON);
    }

    @Test
    void leeElJsonAunqueVengaConTextoAlrededorYConCamposDeMas() {
        given(ai.generate(eq(AiPurpose.SESSION_PROPOSAL), any(), eq(USER))).willReturn(new AiResponse("""
                Acá va: {"games": ["STROOP", "STROOP"], "levelSteps": {"ATENCION": 1}, "pace": {"ATENCION": 1.1},
                "reason": "Subimos atención.", "extra": true} listo""", 100, 50));

        AgentProposal proposal = agent(true).propose(USER, false, SUMMARY).orElseThrow();
        assertThat(proposal.games()).containsExactly("STROOP", "STROOP");
        assertThat(proposal.levelSteps()).containsEntry("ATENCION", 1);
        assertThat(proposal.pace()).containsEntry("ATENCION", 1.1);
        assertThat(proposal.reason()).isEqualTo("Subimos atención.");
    }

    @Test
    void alProveedorSoloLeLleganDatosDeJuegoYElPromptDelPerfil() {
        given(ai.generate(any(), any(), any())).willReturn(new AiResponse("{\"games\": [\"STROOP\"]}", 1, 1));
        agent(true).propose(USER, true, SUMMARY);

        ArgumentCaptor<AiRequest> request = ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).generate(eq(AiPurpose.SESSION_PROPOSAL), request.capture(), eq(USER));
        assertThat(request.getValue().userPrompt()).contains("STROOP").doesNotContain(USER.toString());
        assertThat(request.getValue().systemPrompt()).startsWith(SessionAgent.SUPERVISED_PROMPT);
    }

    @Test
    void sinJuegosOSinJsonNoHayPropuesta() {
        SessionAgent agent = agent(true);
        assertThat(agent.parse("no sé")).isEmpty();
        assertThat(agent.parse("{\"games\": []}")).isEmpty();
        assertThat(agent.parse("{\"games\": \"STROOP\"")).isEmpty();
    }

    @Test
    void conLaIaApagadaOCaidaNoHayPropuesta() {
        assertThat(agent(false).propose(USER, false, SUMMARY)).isEmpty();
        verify(ai, never()).generate(any(), any(), any());

        given(ai.generate(any(), any(), any())).willThrow(new AiUnavailableException(AiUnavailableException.Reason.LIMIT_EXCEEDED, "tope"));
        assertThat(agent(true).propose(USER, false, SUMMARY)).isEmpty();
    }
}
