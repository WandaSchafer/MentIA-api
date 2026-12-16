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

class StageChallengeIntegrationTest extends IntegrationTest {

    private static final String AREA = "ATENCION";

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void enElUltimoNivelDeLaEtapaNoSeSubePorPuntos() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setLevel(user, 10, 75);

        JsonNode result = playSession(user, 1.0);
        JsonNode area = category(result, AREA);
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(10);
        assertThat(area.get("levelProgressAfter").asInt()).isEqualTo(100);
        assertThat(area.get("stageChallenge").isNull()).isTrue();
        assertThat(profileArea(user).get("challengeReady").asBoolean()).isTrue();
    }

    @Test
    void pasarElDesafioCambiaDeEtapaYDaLaInsigniaCuandoPasanTodosLosJuegos() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setLevel(user, 10, 100);
        setGame(user, "ODD_ONE_OUT", 10, 100);
        setGame(user, "STROOP", 11, 40);

        JsonNode session = createGameSession(user, "ODD_ONE_OUT");
        for (JsonNode item : session.get("items")) {
            assertThat(item.get("difficultyLevel").asInt()).isEqualTo(11);
            assertThat(item.at("/params/stageChallenge/stage").asInt()).isEqualTo(1);
            assertThat(item.at("/params/modifier").isMissingNode()).isTrue();
        }
        assertThat(rationaleCodes(session)).contains("STAGE_CHALLENGE");

        JsonNode result = play(user, session, 1.0);
        JsonNode game = game(result, "ODD_ONE_OUT");
        assertThat(game.get("difficultyLevelBefore").asInt()).isEqualTo(10);
        assertThat(game.get("difficultyLevelAfter").asInt()).isEqualTo(11);
        assertThat(game.at("/stageChallenge/passed").asBoolean()).isTrue();
        JsonNode area = category(result, AREA);
        assertThat(area.get("difficultyLevelBefore").asInt()).isEqualTo(10);
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(11);
        assertThat(area.at("/stageChallenge/stage").asInt()).isEqualTo(1);
        assertThat(area.at("/stageChallenge/passed").asBoolean()).isTrue();
        assertThat(result.at("/feedback/kind").asText()).isEqualTo("STAGE_PASSED");

        JsonNode profile = profileArea(user);
        assertThat(profile.get("level").asInt()).isEqualTo(11);
        assertThat(profile.get("stage").asInt()).isEqualTo(2);
        assertThat(profile.get("challengeReady").asBoolean()).isFalse();
        assertThat(profile.get("stageBadges").get(0).asInt()).isEqualTo(1);
    }

    @Test
    void siPasaUnJuegoYElOtroNoElAreaSigueEnLaEtapa() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setLevel(user, 10, 100);
        setGame(user, "ODD_ONE_OUT", 10, 100);
        setGame(user, "STROOP", 10, 60);

        JsonNode result = play(user, createGameSession(user, "ODD_ONE_OUT"), 1.0);
        assertThat(game(result, "ODD_ONE_OUT").get("difficultyLevelAfter").asInt()).isEqualTo(11);
        JsonNode area = category(result, AREA);
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(10);
        assertThat(area.get("levelProgressAfter").asInt()).isEqualTo(60);
        assertThat(profileArea(user).get("stageBadges")).isEmpty();
    }

    @Test
    void siNoLoPasaSigueEnElMismoNivelYLoReintenta() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setLevel(user, 10, 100);
        setGame(user, "ODD_ONE_OUT", 10, 100);
        setGame(user, "STROOP", 10, 100);

        JsonNode result = play(user, createGameSession(user, "ODD_ONE_OUT"), 0.3);
        JsonNode game = game(result, "ODD_ONE_OUT");
        assertThat(game.get("difficultyLevelAfter").asInt()).isEqualTo(10);
        assertThat(game.get("levelProgressAfter").asInt()).isEqualTo(75);
        JsonNode area = category(result, AREA);
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(10);
        assertThat(area.get("levelProgressAfter").asInt()).isEqualTo(75);
        assertThat(area.at("/stageChallenge/passed").asBoolean()).isFalse();
        assertThat(profileArea(user).get("stageBadges")).isEmpty();
    }

    @Test
    void elSupervisadoNoTieneDesafioYSubeComoSiempre() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        setLevel(user, 10, 100);
        jdbc.update("UPDATE users SET role = 'SUPERVISED' WHERE id = ?", user.id());
        ApiClient.User supervised = new ApiClient.User(user.username(), user.id(), api.login(user.username()));

        JsonNode session = createSession(supervised);
        for (JsonNode item : session.get("items")) {
            assertThat(item.get("difficultyLevel").asInt()).isEqualTo(10);
            assertThat(item.at("/params/stageChallenge").isMissingNode()).isTrue();
        }
        JsonNode area = category(play(supervised, session, 1.0), AREA);
        assertThat(area.get("difficultyLevelAfter").asInt()).isEqualTo(11);
        assertThat(area.get("stageChallenge").isNull()).isTrue();
    }

    private void setLevel(ApiClient.User user, int level, int progress) {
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

    private JsonNode createGameSession(ApiClient.User user, String code) throws Exception {
        return api.json(api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 5, \"exerciseCode\": \"" + code + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));
    }

    private JsonNode createSession(ApiClient.User user) throws Exception {
        return api.json(api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 5, \"category\": \"" + AREA + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));
    }

    private JsonNode playSession(ApiClient.User user, double accuracy) throws Exception {
        return play(user, createSession(user), accuracy);
    }

    private JsonNode play(ApiClient.User user, JsonNode session, double accuracy) throws Exception {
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

    private JsonNode profileArea(ApiClient.User user) throws Exception {
        JsonNode profile = api.json(api.perform(user, get("/api/v1/profile/performance"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        return category(profile, AREA);
    }

    private static JsonNode category(JsonNode node, String code) {
        for (JsonNode category : node.get("categories")) {
            if (category.get("category").asText().equals(code)) {
                return category;
            }
        }
        throw new AssertionError("Sin el área " + code);
    }

    private static JsonNode game(JsonNode result, String code) {
        for (JsonNode game : result.get("games")) {
            if (game.get("exerciseCode").asText().equals(code)) {
                return game;
            }
        }
        throw new AssertionError("Sin el juego " + code);
    }

    private static java.util.List<String> rationaleCodes(JsonNode session) {
        java.util.List<String> codes = new java.util.ArrayList<>();
        session.get("rationale").forEach(entry -> codes.add(entry.get("code").asText()));
        return codes;
    }
}
