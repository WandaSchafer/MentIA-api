package com.mentia.session;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-22: nivel real por juego. */
class GameLevelIntegrationTest extends IntegrationTest {

    private static final String AREA = "ATENCION";

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void cadaJuegoSubeConSusRondasYElAreaTomaElMasBajo() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setArea(user, 5, 50);
        setGame(user, "STROOP", 5, 50);

        JsonNode result = playGame(user, "ODD_ONE_OUT", 1.0);
        JsonNode odd = game(result, "ODD_ONE_OUT");
        assertThat(odd.get("difficultyLevelBefore").asInt()).isEqualTo(5);
        assertThat(odd.get("levelProgressBefore").asInt()).isEqualTo(50);
        assertThat(odd.get("difficultyLevelAfter").asInt()).isEqualTo(6);
        // Stroop no se jugó: el área sigue en su nivel.
        JsonNode area = category(result, AREA);
        assertThat(area.get("difficultyLevelBefore").asInt()).isEqualTo(5);
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(5);
        assertThat(area.get("levelProgressAfter").asInt()).isEqualTo(50);

        // La próxima sesión de cada juego viene en su propio nivel.
        assertThat(createGame(user, "ODD_ONE_OUT").at("/items/0/difficultyLevel").asInt()).isEqualTo(6);
        assertThat(createGame(user, "STROOP").at("/items/0/difficultyLevel").asInt()).isEqualTo(5);

        JsonNode unlocks = unlockArea(user);
        assertThat(unlocks.get("level").asInt()).isEqualTo(5);
        JsonNode oddUnlock = unlockGame(unlocks, "ODD_ONE_OUT");
        assertThat(oddUnlock.get("level").asInt()).isEqualTo(6);
        assertThat(oddUnlock.get("plays").asInt()).isEqualTo(odd.get("itemsCompleted").asInt());
        assertThat(unlockGame(unlocks, "STROOP").get("level").asInt()).isEqualTo(5);
    }

    @Test
    void siUnJuegoBajaElAreaBajaConEl() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setArea(user, 5, 10);
        setGame(user, "ODD_ONE_OUT", 7, 50);

        JsonNode result = playGame(user, "STROOP", 0.1);
        assertThat(game(result, "STROOP").get("difficultyLevelAfter").asInt()).isEqualTo(4);
        JsonNode area = category(result, AREA);
        assertThat(area.get("difficultyLevelBefore").asInt()).isEqualTo(5);
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(4);
        assertThat(game(result, "STROOP").get("levelProgressAfter").asInt())
                .isEqualTo(area.get("levelProgressAfter").asInt());

        JsonNode profile = api.json(api.perform(user, get("/api/v1/profile/performance"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(category(profile, AREA).get("level").asInt()).isEqualTo(4);
        assertThat(unlockGame(unlockArea(user), "ODD_ONE_OUT").get("level").asInt()).isEqualTo(7);
    }

    @Test
    void unJuegoQueTodaviaNoSeJugoTieneElNivelDelArea() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setArea(user, 4, 50);

        JsonNode game = unlockGame(unlockArea(user), "STROOP");
        assertThat(game.get("level").asInt()).isEqualTo(4);
        assertThat(game.get("plays").asInt()).isZero();
    }

    private void setArea(ApiClient.User user, int level, int progress) {
        jdbc.update("""
                UPDATE performance_profiles SET level = ?, level_progress = ? WHERE user_id = ?
                AND category_id = (SELECT id FROM categories WHERE code = ?)""", level, progress, user.id(), AREA);
    }

    private void setGame(ApiClient.User user, String code, int level, int progress) {
        jdbc.update("""
                INSERT INTO game_levels (user_id, exercise_id, category_id, level, level_progress, plays, updated_at)
                SELECT ?, id, category_id, ?, ?, 3, now() FROM exercises WHERE code = ?""",
                user.id(), level, progress, code);
    }

    private JsonNode createGame(ApiClient.User user, String code) throws Exception {
        return api.json(api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 5, \"exerciseCode\": \"" + code + "\"}"))
                .andExpect(matchesContract()));
    }

    private JsonNode playGame(ApiClient.User user, String code, double accuracy) throws Exception {
        JsonNode session = createGame(user, code);
        String id = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", id)).andExpect(status().isOk());
        for (JsonNode item : session.get("items")) {
            api.attempt(user, id, item.get("sessionItemId").asText(), accuracy, 500)
                    .andExpect(status().isCreated());
        }
        return api.json(api.perform(user, post("/api/v1/sessions/{id}/complete", id))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
    }

    private JsonNode unlockArea(ApiClient.User user) throws Exception {
        JsonNode unlocks = api.json(api.perform(user, get("/api/v1/unlocks"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        return category(unlocks, AREA);
    }

    private static JsonNode unlockGame(JsonNode area, String code) {
        for (JsonNode game : area.get("games")) {
            if (game.get("exerciseCode").asText().equals(code)) {
                return game;
            }
        }
        throw new AssertionError("Sin el juego " + code);
    }

    private static JsonNode game(JsonNode result, String code) {
        for (JsonNode game : result.get("games")) {
            if (game.get("exerciseCode").asText().equals(code)) {
                return game;
            }
        }
        throw new AssertionError("Sin el juego " + code);
    }

    private static JsonNode category(JsonNode node, String code) {
        for (JsonNode category : node.get("categories")) {
            if (category.get("category").asText().equals(code)) {
                return category;
            }
        }
        throw new AssertionError("Sin el área " + code);
    }
}
