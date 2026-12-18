package com.mentia.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-23: curva y variantes propias del supervisado. */
class AudienceIntegrationTest extends IntegrationTest {

    private static final String GAME = "ODD_ONE_OUT";

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ExerciseRepository exercises;

    private UUID exerciseId;
    private UUID variantId;

    @BeforeEach
    void cargaCurvaYVarianteDelSupervisado() {
        exerciseId = exercises.findByCode(GAME).orElseThrow().getId();
        variantId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO exercise_level_curves (exercise_id, audience, curve) VALUES (?, 'SUPERVISED', '{
                    "params": {"items": {"base": 4, "step": 1, "max": 9},
                               "similarity": {"base": 0.1, "decimals": 2},
                               "timeLimitMs": {"base": 20000}},
                    "estimatedSeconds": {"base": 60}}'::jsonb)""", exerciseId);
        jdbc.update("""
                INSERT INTO exercise_variants (id, exercise_id, variant_key, content, active, audience)
                VALUES (?, ?, 'cotidianos-test', '{"symbols": ["🍎", "🍐"]}'::jsonb, TRUE, 'SUPERVISED')""",
                variantId, exerciseId);
    }

    @AfterEach
    void borraLoCargado() {
        jdbc.update("DELETE FROM session_items WHERE variant_id = ?", variantId);
        jdbc.update("DELETE FROM exercise_variants WHERE id = ?", variantId);
        jdbc.update("DELETE FROM exercise_level_curves WHERE exercise_id = ? AND audience = 'SUPERVISED'", exerciseId);
    }

    @Test
    void lasCurvasQueYaExistianQuedanComoGenerales() {
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM exercise_level_curves WHERE audience = 'GENERAL' AND exercise_id = ?",
                Integer.class, exerciseId)).isEqualTo(1);
    }

    @Test
    void elSupervisadoJuegaConSuCurvaYSusVariantes() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        jdbc.update("UPDATE users SET role = 'SUPERVISED' WHERE id = ?", user.id());
        ApiClient.User supervised = new ApiClient.User(user.username(), user.id(), api.login(user.username()));

        JsonNode session = api.json(api.perform(supervised, post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"exerciseCode\": \"" + GAME + "\"}"))
                .andExpect(status().isCreated()));
        for (JsonNode item : session.get("items")) {
            assertThat(item.at("/params/items").asInt()).isEqualTo(4);
            assertThat(item.get("variantKey").asText()).isEqualTo("cotidianos-test");
        }
    }

    @Test
    void elUsuarioComunSigueConLaCurvaGeneralYSinLasVariantesDelSupervisado() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());

        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"exerciseCode\": \"" + GAME + "\"}"))
                .andExpect(status().isCreated()));
        for (JsonNode item : session.get("items")) {
            assertThat(item.at("/params/items").asInt()).isEqualTo(8);
            assertThat(item.get("variantKey").asText()).isNotEqualTo("cotidianos-test");
        }
    }
}
