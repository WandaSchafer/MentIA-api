package com.mentia.catalog;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.catalog.domain.Exercise;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-20: pares, buscar el símbolo e ¿igual al anterior?. */
class NewGamesIntegrationTest extends IntegrationTest {

    private static final List<String> NEW_GAMES = List.of("MEMORY_PAIRS", "SYMBOL_SEARCH", "SPEED_MATCH");

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CatalogService catalogService;

    @Autowired
    ExerciseRepository exercises;

    @AfterEach
    void deactivate() {
        jdbc.update("UPDATE exercises SET active = FALSE WHERE code IN ('MEMORY_PAIRS', 'SYMBOL_SEARCH', 'SPEED_MATCH')");
    }

    @Test
    void quedanCargadosPeroApagadosHastaQueElFrontLosTenga() {
        for (String code : NEW_GAMES) {
            Exercise exercise = exercises.findByCode(code).orElseThrow();
            assertThat(exercise.isActive()).as(code).isFalse();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise_variants WHERE exercise_id = ? AND active",
                    Integer.class, exercise.getId())).as(code).isEqualTo(3);
        }
    }

    @Test
    void susNivelesSalenDeLaCurva() {
        var pairs = catalogService.level(exercises.findByCode("MEMORY_PAIRS").orElseThrow().getId(), 1);
        assertThat(pairs.params()).containsEntry("pairs", 3).containsEntry("flipMs", 1200);
        assertThat(pairs.targetResponseMs()).isNull();
        var pairsHigh = catalogService.level(exercises.findByCode("MEMORY_PAIRS").orElseThrow().getId(), 60);
        assertThat(pairsHigh.params()).containsEntry("pairs", 12).containsEntry("flipMs", 500);

        var search = catalogService.level(exercises.findByCode("SYMBOL_SEARCH").orElseThrow().getId(), 7);
        assertThat(search.params()).containsEntry("gridSize", 6).containsEntry("targets", 9)
                .containsEntry("timeLimitMs", 17000);
        assertThat(search.targetResponseMs()).isEqualTo(10200);

        var match = catalogService.level(exercises.findByCode("SPEED_MATCH").orElseThrow().getId(), 1);
        assertThat(match.params()).containsEntry("trials", 20).containsEntry("stimulusMs", 2000);
        assertThat(match.targetResponseMs()).isEqualTo(1300);
    }

    @Test
    void activadosSeDesbloqueanEnElNivel6YSeJueganDesdeLaBiblioteca() throws Exception {
        jdbc.update("UPDATE exercises SET active = TRUE WHERE code IN ('MEMORY_PAIRS', 'SYMBOL_SEARCH', 'SPEED_MATCH')");
        ApiClient.User user = api.skipAssessment(api.newUser());
        jdbc.update("UPDATE performance_profiles SET level = 5 WHERE user_id = ?", user.id());
        create(user, "SYMBOL_SEARCH").andExpect(status().isConflict());

        jdbc.update("UPDATE performance_profiles SET level = 6 WHERE user_id = ?", user.id());
        JsonNode unlocks = api.json(api.perform(user, get("/api/v1/unlocks"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        int found = 0;
        for (JsonNode area : unlocks.get("categories")) {
            for (JsonNode game : area.get("games")) {
                if (NEW_GAMES.contains(game.get("exerciseCode").asText())) {
                    found++;
                    assertThat(game.get("unlocked").asBoolean()).isTrue();
                    assertThat(game.get("unlockLevel").asInt()).isEqualTo(6);
                }
            }
        }
        assertThat(found).isEqualTo(3);

        JsonNode search = api.json(create(user, "SYMBOL_SEARCH").andExpect(status().isCreated())
                .andExpect(matchesContract()));
        JsonNode item = search.get("items").get(0);
        assertThat(item.get("exerciseType").asText()).isEqualTo("SYMBOL_SEARCH");
        assertThat(item.at("/content/target").isTextual()).isTrue();
        // Nivel 6: base 3 + 5 pasos.
        assertThat(item.at("/params/targets").asInt()).isEqualTo(8);

        JsonNode pairs = api.json(create(user, "MEMORY_PAIRS").andExpect(status().isCreated()));
        assertThat(pairs.at("/items/0/content/symbols").size()).isGreaterThanOrEqualTo(12);
    }

    private org.springframework.test.web.servlet.ResultActions create(ApiClient.User user, String code)
            throws Exception {
        return api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"durationMinutes\": 10, \"exerciseCode\": \"" + code + "\"}"));
    }
}
