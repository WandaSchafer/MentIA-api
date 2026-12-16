package com.mentia.session;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.ai.AgentProposalService;
import com.mentia.engine.AgentProposal;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

class AgentSessionIntegrationTest extends IntegrationTest {

    private static final Map<String, Integer> LEVELS = Map.of("ATENCION", 5, "MEMORIA_VISUAL", 5,
            "MEMORIA_TRABAJO", 5);

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AgentProposalService proposals;

    @Test
    void enModoPruebaLaPropuestaSeGuardaPeroArmaElMotor() throws Exception {
        ApiClient.User user = user();
        UUID id = proposals.save(user.id(), AgentProposalService.Profile.COMMON, good(), LEVELS);

        JsonNode session = create(user);
        assertThat(session.at("/rationale/0/code").asText()).isEqualTo("ENGINE");
        assertThat(proposalStatus(id)).isEqualTo("TRIAL");
    }

    @Test
    void pasadoElModoPruebaLaSesionSaleDeLaPropuesta() throws Exception {
        ApiClient.User user = user();
        endTrial(user);
        UUID id = proposals.save(user.id(), AgentProposalService.Profile.COMMON, good(), LEVELS);

        JsonNode session = create(user);
        assertThat(codes(session)).containsExactly("STROOP", "SPATIAL_GRID", "N_BACK");
        assertThat(session.at("/rationale/0/code").asText()).isEqualTo("AGENT");
        assertThat(session.at("/rationale/0/message").asText()).isEqualTo("Hoy sumamos un nivel en atención.");
        JsonNode stroop = session.get("items").get(0);
        assertThat(stroop.get("difficultyLevel").asInt()).isEqualTo(6);
        assertThat(session.get("items").get(1).get("difficultyLevel").asInt()).isEqualTo(5);
        assertThat(proposalStatus(id)).isEqualTo("USED");
        assertThat(jdbc.queryForObject("SELECT session_id FROM agent_proposals WHERE id = ?", UUID.class, id))
                .isEqualTo(UUID.fromString(session.get("id").asText()));
        assertThat(pace(user, "MEMORIA_VISUAL")).isEqualTo(1.1);

        // Al cerrarla, el juego sigue desde el nivel jugado, con el progreso de entrada (E2-22: nivel por juego).
        String sessionId = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", sessionId)).andExpect(status().isOk());
        for (JsonNode item : session.get("items")) {
            api.attempt(user, sessionId, item.get("sessionItemId").asText(), 0.7, 900)
                    .andExpect(status().isCreated());
        }
        JsonNode result = api.json(api.perform(user, post("/api/v1/sessions/{id}/complete", sessionId))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        for (JsonNode game : result.get("games")) {
            if (game.get("exerciseCode").asText().equals("STROOP")) {
                assertThat(game.get("difficultyLevelBefore").asInt()).isEqualTo(6);
                assertThat(game.get("levelProgressBefore").isNull()).isTrue();
                assertThat(game.get("difficultyLevelAfter").asInt()).isEqualTo(6);
                assertThat(game.get("levelProgressAfter").asInt()).isEqualTo(50);
            }
        }
        for (JsonNode category : result.get("categories")) {
            if (category.get("category").asText().equals("ATENCION")) {
                assertThat(category.get("difficultyLevelBefore").asInt()).isEqualTo(5);
                assertThat(category.get("difficultyLevelAfter").asInt()).isEqualTo(6);
            }
        }
    }

    @Test
    void unaPropuestaQueNoPasaLaRevisionLaDescartaYArmaElMotor() throws Exception {
        ApiClient.User user = user();
        endTrial(user);
        UUID id = proposals.save(user.id(), AgentProposalService.Profile.COMMON,
                new AgentProposal(List.of("STROOP"), Map.of("ATENCION", 3), Map.of(), null), LEVELS);

        JsonNode session = create(user);
        assertThat(session.at("/rationale/0/code").asText()).isEqualTo("ENGINE");
        assertThat(proposalStatus(id)).isEqualTo("REJECTED");
        assertThat(note(id)).contains("ATENCION");
    }

    @Test
    void siCambioElNivelDesdeLaPropuestaQuedaVieja() throws Exception {
        ApiClient.User user = user();
        endTrial(user);
        UUID id = proposals.save(user.id(), AgentProposalService.Profile.COMMON, good(),
                Map.of("ATENCION", 4, "MEMORIA_VISUAL", 5, "MEMORIA_TRABAJO", 5));

        create(user);
        assertThat(proposalStatus(id)).isEqualTo("EXPIRED");
    }

    @Test
    void sinPropuestaNoHayMotivoDeAgenteNiDeMotor() throws Exception {
        JsonNode session = create(user());
        for (JsonNode entry : session.get("rationale")) {
            assertThat(entry.get("code").asText()).isNotIn("AGENT", "ENGINE");
        }
    }

    private static AgentProposal good() {
        return new AgentProposal(List.of("STROOP", "SPATIAL_GRID", "N_BACK"), Map.of("ATENCION", 1),
                Map.of("MEMORIA_VISUAL", 1.1), "Hoy sumamos un nivel en atención.");
    }

    private ApiClient.User user() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        jdbc.update("UPDATE performance_profiles SET level = 5 WHERE user_id = ?", user.id());
        return user;
    }

    /** Una propuesta vieja ya decidida: el modo prueba de 1 día terminó. */
    private void endTrial(ApiClient.User user) {
        jdbc.update("""
                INSERT INTO agent_proposals (id, user_id, profile, proposal, based_on_levels, status, created_at)
                VALUES (?, ?, 'COMMON', '{}'::jsonb, '{}'::jsonb, 'TRIAL', now() - interval '2 days')""",
                UUID.randomUUID(), user.id());
    }

    private JsonNode create(ApiClient.User user) throws Exception {
        return api.json(api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 15}"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));
    }

    private static List<String> codes(JsonNode session) {
        List<String> codes = new ArrayList<>();
        session.get("items").forEach(item -> codes.add(item.get("exerciseCode").asText()));
        return codes;
    }

    private String proposalStatus(UUID id) {
        return jdbc.queryForObject("SELECT status FROM agent_proposals WHERE id = ?", String.class, id);
    }

    private String note(UUID id) {
        return jdbc.queryForObject("SELECT decision_note FROM agent_proposals WHERE id = ?", String.class, id);
    }

    private double pace(ApiClient.User user, String area) throws Exception {
        JsonNode profile = api.json(api.perform(user, get("/api/v1/profile/performance")).andExpect(status().isOk()));
        for (JsonNode entry : profile.get("categories")) {
            if (entry.get("category").asText().equals(area)) {
                return entry.get("pace").asDouble();
            }
        }
        throw new AssertionError(area);
    }
}
