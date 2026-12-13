package com.mentia.gamification;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-06: cada área arranca con un juego y suma otro al llegar al nivel de la regla. */
class UnlockIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void arrancaConUnJuegoPorAreaYLaSesionSoloUsaLosDesbloqueados() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());

        JsonNode attention = area(unlocks(user), "ATENCION");
        assertThat(attention.get("level").asInt()).isEqualTo(1);
        JsonNode oddOneOut = game(attention, "ODD_ONE_OUT");
        assertThat(oddOneOut.get("unlocked").asBoolean()).isTrue();
        assertThat(oddOneOut.get("source").asText()).isEqualTo("START");
        JsonNode stroop = game(attention, "STROOP");
        assertThat(stroop.get("unlocked").asBoolean()).isFalse();
        assertThat(stroop.get("unlockLevel").asInt()).isEqualTo(3);
        assertThat(stroop.get("source").isNull()).isTrue();

        assertThat(sessionGames(user, "ATENCION")).containsOnly("ODD_ONE_OUT");
    }

    @Test
    void alLlegarAlNivelSeDesbloqueaYNoSePierdeAlBajar() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setLevel(user, "ATENCION", 3);

        JsonNode stroop = game(area(unlocks(user), "ATENCION"), "STROOP");
        assertThat(stroop.get("unlocked").asBoolean()).isTrue();
        assertThat(stroop.get("source").asText()).isEqualTo("LEVEL");
        assertThat(stroop.get("unlockedAt").isNull()).isFalse();
        assertThat(sessionGames(user, "ATENCION")).contains("STROOP");

        setLevel(user, "ATENCION", 1);
        assertThat(game(area(unlocks(user), "ATENCION"), "STROOP").get("unlocked").asBoolean()).isTrue();
        // El resto de las áreas no cambia.
        assertThat(game(area(unlocks(user), "MEMORIA_TRABAJO"), "N_BACK").get("unlocked").asBoolean()).isFalse();
    }

    private JsonNode unlocks(ApiClient.User user) throws Exception {
        return api.json(api.perform(user, get("/api/v1/unlocks"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
    }

    private Set<String> sessionGames(ApiClient.User user, String category) throws Exception {
        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 15, \"category\": \"" + category + "\"}"))
                .andExpect(status().isCreated()));
        Set<String> games = new HashSet<>();
        session.get("items").forEach(item -> games.add(item.get("exerciseCode").asText()));
        return games;
    }

    private void setLevel(ApiClient.User user, String category, int level) {
        jdbc.update("""
                UPDATE performance_profiles SET level = ? WHERE user_id = ?
                AND category_id = (SELECT id FROM categories WHERE code = ?)""", level, user.id(), category);
    }

    private static JsonNode area(JsonNode unlocks, String code) {
        for (JsonNode area : unlocks.get("categories")) {
            if (area.get("category").asText().equals(code)) {
                return area;
            }
        }
        throw new AssertionError("Falta el área " + code);
    }

    private static JsonNode game(JsonNode area, String code) {
        for (JsonNode game : area.get("games")) {
            if (game.get("exerciseCode").asText().equals(code)) {
                return game;
            }
        }
        throw new AssertionError("Falta el juego " + code);
    }
}
