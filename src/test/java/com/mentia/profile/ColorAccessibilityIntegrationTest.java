package com.mentia.profile;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-13: paleta de colores y opción de esconder los juegos de colores. */
class ColorAccessibilityIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void lasPreferenciasDeColoresSeGuardanEnElPerfil() throws Exception {
        ApiClient.User user = api.newUser();
        api.perform(user, get("/api/v1/profile"))
                .andExpect(jsonPath("$.colorPalette").value("DEFAULT"))
                .andExpect(jsonPath("$.hideColorGames").value(false))
                .andExpect(matchesContract());

        updateColors(user, "{\"colorPalette\": \"RED_GREEN_SAFE\", \"hideColorGames\": true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.colorPalette").value("RED_GREEN_SAFE"))
                .andExpect(jsonPath("$.hideColorGames").value(true))
                .andExpect(matchesContract());

        updateColors(user, "{\"colorPalette\": \"OTRA\"}").andExpect(status().isBadRequest());
    }

    @Test
    void conLaPaletaElegidaColorYPalabraUsaSoloVariantesAptas() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        updateColors(user, "{\"colorPalette\": \"RED_GREEN_SAFE\"}").andExpect(status().isOk());
        setLevel(user, "ATENCION", 3);

        List<JsonNode> stroop = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"durationMinutes\": 15, \"category\": \"ATENCION\"}"))
                    .andExpect(status().isCreated()));
            session.get("items").forEach(item -> {
                if (item.get("exerciseCode").asText().equals("STROOP")) {
                    stroop.add(item);
                }
            });
            api.perform(user, post("/api/v1/sessions/{id}/abandon", session.get("id").asText()));
        }
        assertThat(stroop).isNotEmpty().allSatisfy(item ->
                assertThat(item.get("variantKey").asText()).isEqualTo("colores-sin-rojo-verde"));
    }

    @Test
    void sinJuegosDeColoresNoAparecenEnEvaluacionDesbloqueosNiPruebas() throws Exception {
        ApiClient.User user = api.newUser();
        updateColors(user, "{\"hideColorGames\": true}").andExpect(status().isOk());

        JsonNode assessment = api.json(api.perform(user, post("/api/v1/assessment/start"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));
        List<String> attention = new ArrayList<>();
        assessment.get("items").forEach(item -> {
            assertThat(item.get("exerciseCode").asText()).isNotEqualTo("STROOP");
            if (item.get("category").asText().equals("ATENCION")) {
                attention.add(item.get("exerciseCode").asText());
            }
        });
        // El área sigue con la misma cantidad de ítems, con los otros juegos (desde E2-20 hay más de uno).
        assertThat(attention).hasSize(2).doesNotContain("STROOP");

        JsonNode unlocks = api.json(api.perform(user, get("/api/v1/unlocks")).andExpect(status().isOk()));
        unlocks.get("categories").forEach(area -> area.get("games").forEach(game ->
                assertThat(game.get("exerciseCode").asText()).isNotEqualTo("STROOP")));
        api.perform(user, post("/api/v1/unlocks/{code}/trial", "STROOP"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GAME_NOT_FOUND"));
    }

    private org.springframework.test.web.servlet.ResultActions updateColors(ApiClient.User user, String body)
            throws Exception {
        return api.perform(user, put("/api/v1/profile").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void setLevel(ApiClient.User user, String category, int level) {
        jdbc.update("""
                UPDATE performance_profiles SET level = ? WHERE user_id = ?
                AND category_id = (SELECT id FROM categories WHERE code = ?)""", level, user.id(), category);
    }
}
