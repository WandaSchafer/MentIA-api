package com.mentia.session;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-19: en los juegos sin tiempo para responder, el tiempo se compara con el típico de la misma persona. */
@TestPropertySource(properties = "mentia.modifiers.enabled=false")
class UntimedResponseTimeIntegrationTest extends IntegrationTest {

    /** Un juego sin tiempo para responder; desde E2-22 el nivel es de cada juego. */
    private static final String GAME = "VISUAL_RECOGNITION";

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void responderBienPeroMuchoMasLentoQueDeCostumbreSumaMenos() throws Exception {
        ApiClient.User user = prepared();
        JsonNode area = game(play(user, 1.0, 3000));
        int items = area.get("itemsCompleted").asInt();
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(5);
        assertThat(area.get("levelProgressAfter").asInt()).isEqualTo(10 + 10 * items);
    }

    @Test
    void conMargenCuentaComoATiempo() throws Exception {
        ApiClient.User user = prepared();
        JsonNode area = game(play(user, 1.0, 1400));
        int items = area.get("itemsCompleted").asInt();
        assertThat(area.get("levelProgressAfter").asInt()).isEqualTo(Math.min(100, 10 + 25 * items));
    }

    /** Nivel 5 y tres sesiones a precisión media (no mueven el progreso) respondiendo en 1 segundo. */
    private ApiClient.User prepared() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        jdbc.update("UPDATE performance_profiles SET level = 5, level_progress = 10 WHERE user_id = ?", user.id());
        for (int i = 0; i < 3; i++) {
            play(user, 0.7, 1000);
        }
        return user;
    }

    private JsonNode play(ApiClient.User user, double accuracy, int responseTimeMs) throws Exception {
        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 5, \"exerciseCode\": \"" + GAME + "\"}"))
                .andExpect(status().isCreated()));
        String id = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", id)).andExpect(status().isOk());
        for (JsonNode item : session.get("items")) {
            api.attempt(user, id, item.get("sessionItemId").asText(), accuracy, responseTimeMs)
                    .andExpect(status().isCreated());
        }
        return api.json(api.perform(user, post("/api/v1/sessions/{id}/complete", id))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
    }

    private static JsonNode game(JsonNode result) {
        for (JsonNode game : result.get("games")) {
            if (game.get("exerciseCode").asText().equals(GAME)) {
                return game;
            }
        }
        throw new AssertionError(GAME);
    }
}
