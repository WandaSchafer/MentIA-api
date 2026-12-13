package com.mentia.gamification;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

class AchievementIntegrationTest extends IntegrationTest {

    private static final ZoneId AR = ZoneId.of("America/Argentina/Buenos_Aires");

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void laPrimeraSesionDesbloqueaLogrosUnaSolaVez() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        assertThat(unlocked(user)).isEmpty();

        JsonNode first = completeSession(user);
        // E2-17: con la IA apagada en los tests, el feedback sale de las reglas.
        assertThat(first.at("/feedback/source").asText()).isEqualTo("RULES");
        assertThat(first.at("/feedback/text").asText()).isNotBlank();
        assertThat(codes(first.get("gamification").get("unlockedAchievements")))
                .containsExactlyInAnyOrder("FIRST_SESSION", "ALL_CATEGORIES");

        // La segunda no repite los logros ya obtenidos (puede sumar escalones de juegos si subió de nivel).
        JsonNode second = completeSession(user);
        assertThat(codes(second.get("gamification").get("unlockedAchievements")))
                .doesNotContain("FIRST_SESSION", "ALL_CATEGORIES");

        JsonNode list = api.json(api.perform(user, get("/api/v1/achievements"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(list).hasSize(17);
        assertThat(unlocked(user)).contains("FIRST_SESSION", "ALL_CATEGORIES")
                .allMatch(code -> !code.equals("FIVE_SESSIONS"));
    }

    @Test
    void losEscalonesSeDesbloqueanPorRachaYSesionPerfecta() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        // Dos días anteriores con la meta cumplida: con la sesión de hoy, la racha llega a 3.
        LocalDate today = LocalDate.now(AR);
        for (int daysAgo = 1; daysAgo <= 2; daysAgo++) {
            Timestamp finished = Timestamp.from(today.minusDays(daysAgo).atTime(12, 0).atZone(AR).toInstant());
            jdbc.update("""
                    INSERT INTO training_sessions (id, user_id, type, status, planned_minutes, created_at, started_at,
                                                   finished_at)
                    VALUES (?, ?, 'TRAINING', 'COMPLETED', 10, ?, ?, ?)""",
                    UUID.randomUUID(), user.id(), finished, finished, finished);
        }

        JsonNode result = completeSession(user, 1.0);
        assertThat(codes(result.get("gamification").get("unlockedAchievements")))
                .contains("STREAK_BRONZE", "PERFECT_BRONZE")
                .doesNotContain("STREAK_SILVER", "PERFECT_SILVER", "GOALS_BRONZE");

        JsonNode list = api.json(api.perform(user, get("/api/v1/achievements"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        JsonNode bronze = null;
        for (JsonNode a : list) {
            if (a.get("code").asText().equals("STREAK_BRONZE")) {
                bronze = a;
            }
        }
        assertThat(bronze).isNotNull();
        assertThat(bronze.get("family").asText()).isEqualTo("STREAK");
        assertThat(bronze.get("tier").asText()).isEqualTo("BRONZE");
        assertThat(bronze.get("unlocked").asBoolean()).isTrue();
        assertThat(list.get(0).get("tier").isNull()).as("los logros sueltos no tienen escalón").isTrue();
    }

    private List<String> unlocked(ApiClient.User user) throws Exception {
        List<String> codes = new ArrayList<>();
        api.json(api.perform(user, get("/api/v1/achievements"))).forEach(a -> {
            if (a.get("unlocked").asBoolean()) {
                codes.add(a.get("code").asText());
            }
        });
        return codes;
    }

    private JsonNode completeSession(ApiClient.User user) throws Exception {
        return completeSession(user, 0.9);
    }

    private JsonNode completeSession(ApiClient.User user, double accuracy) throws Exception {
        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 10}")).andExpect(status().isCreated()));
        String id = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", id)).andExpect(status().isOk());
        for (JsonNode item : session.get("items")) {
            api.attempt(user, id, item.get("sessionItemId").asText(), accuracy, 400).andExpect(status().isCreated());
        }
        return api.json(api.perform(user, post("/api/v1/sessions/{id}/complete", id))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
    }

    private static List<String> codes(JsonNode refs) {
        List<String> codes = new ArrayList<>();
        refs.forEach(r -> codes.add(r.get("code").asText()));
        return codes;
    }
}
