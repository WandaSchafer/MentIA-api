package com.mentia.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.ai.AgentSummary;
import com.mentia.ai.SessionAgent;
import com.mentia.engine.AgentProposal;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-07 parte 2: al cerrar una sesión de entrenamiento se pide la propuesta en segundo plano y queda pendiente. */
class AgentProposalTriggerIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    AgentProposalTrigger trigger;

    @MockitoBean
    SessionAgent agent;

    @Test
    void alCerrarUnaSesionSePideLaPropuestaYQuedaPendiente() throws Exception {
        given(agent.active()).willReturn(true);
        given(agent.propose(any(), anyBoolean(), any())).willReturn(Optional.of(new AgentProposal(
                List.of("ODD_ONE_OUT"), Map.of(), Map.of(), "Seguimos con atención.")));
        ApiClient.User user = api.skipAssessment(api.newUser());

        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"durationMinutes\": 5}")).andExpect(status().isCreated()));
        String id = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", id)).andExpect(status().isOk());
        for (JsonNode item : session.get("items")) {
            api.attempt(user, id, item.get("sessionItemId").asText(), 0.8, 1500).andExpect(status().isCreated());
        }
        api.perform(user, post("/api/v1/sessions/{id}/complete", id)).andExpect(status().isOk());

        ArgumentCaptor<AgentSummary> summary = ArgumentCaptor.forClass(AgentSummary.class);
        verify(agent, timeout(5000)).propose(eq(user.id()), eq(false), summary.capture());
        String sent = objectMapper.writeValueAsString(summary.getValue());
        assertThat(sent).doesNotContain(user.id().toString()).doesNotContain(user.username());
        assertThat(summary.getValue().areas()).extracting(AgentSummary.Area::code).contains("ATENCION");
        assertThat(summary.getValue().lastSessionGames()).hasSize(session.get("items").size());
        assertThat(summary.getValue().games()).allSatisfy(g -> assertThat(g.code()).isNotBlank());

        long deadline = System.currentTimeMillis() + 5000;
        Integer pending = 0;
        while (System.currentTimeMillis() < deadline && pending == 0) {
            pending = jdbc.queryForObject("SELECT count(*) FROM agent_proposals WHERE user_id = ? AND status = 'PENDING'",
                    Integer.class, user.id());
            Thread.sleep(100);
        }
        assertThat(pending).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT profile FROM agent_proposals WHERE user_id = ?", String.class,
                user.id())).isEqualTo("COMMON");
    }

    @Test
    void sinPropuestaDelAgenteNoSeGuardaNada() throws Exception {
        given(agent.active()).willReturn(true);
        given(agent.propose(any(), anyBoolean(), any())).willReturn(Optional.empty());
        ApiClient.User user = api.skipAssessment(api.newUser());

        assertThat(trigger.proposeNow(user.id())).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agent_proposals WHERE user_id = ?", Integer.class,
                user.id())).isZero();
    }
}
