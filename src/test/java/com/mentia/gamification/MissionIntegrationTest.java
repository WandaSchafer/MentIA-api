package com.mentia.gamification;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

class MissionIntegrationTest extends IntegrationTest {

    private static final ZoneId AR = ZoneId.of("America/Argentina/Buenos_Aires");

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void asignaTresMisionesFijasYLasCumpleAlCompletarSesiones() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        LocalDate weekStart = LocalDate.now(AR).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        JsonNode first = api.json(api.perform(user, get("/api/v1/missions"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(first.get("weekStart").asText()).isEqualTo(weekStart.toString());
        assertThat(first.get("missions")).hasSize(3);
        for (JsonNode mission : first.get("missions")) {
            assertThat(mission.get("progress").asInt()).isZero();
            assertThat(mission.get("completed").asBoolean()).isFalse();
        }
        // Pedirlas de nuevo da las mismas.
        JsonNode again = api.json(api.perform(user, get("/api/v1/missions")));
        assertThat(again.get("missions")).isEqualTo(first.get("missions"));

        // Para el test, la semana tiene una misión de 1 sesión sin errores.
        jdbc.update("DELETE FROM user_missions WHERE user_id = ?", user.id());
        jdbc.update("""
                INSERT INTO user_missions (user_id, week_start, mission_code, assigned_at)
                VALUES (?, ?, 'PERFECT_1', now()), (?, ?, 'SESSIONS_3', now())""",
                user.id(), weekStart, user.id(), weekStart);

        completeSession(user, 1.0);

        JsonNode after = api.json(api.perform(user, get("/api/v1/missions"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(after.get("missions")).hasSize(2);
        JsonNode perfect = find(after, "PERFECT_1");
        assertThat(perfect.get("completed").asBoolean()).isTrue();
        assertThat(perfect.get("completedAt").isNull()).isFalse();
        assertThat(perfect.get("progress").asInt()).isEqualTo(1);
        JsonNode sessions = find(after, "SESSIONS_3");
        assertThat(sessions.get("progress").asInt()).isEqualTo(1);
        assertThat(sessions.get("target").asInt()).isEqualTo(3);
        assertThat(sessions.get("completed").asBoolean()).isFalse();
    }

    private static JsonNode find(JsonNode week, String code) {
        for (JsonNode mission : week.get("missions")) {
            if (mission.get("code").asText().equals(code)) {
                return mission;
            }
        }
        throw new AssertionError("Falta la misión " + code);
    }

    private void completeSession(ApiClient.User user, double accuracy) throws Exception {
        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 10}")).andExpect(status().isCreated()));
        String id = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", id)).andExpect(status().isOk());
        for (JsonNode item : session.get("items")) {
            api.attempt(user, id, item.get("sessionItemId").asText(), accuracy, 400).andExpect(status().isCreated());
        }
        api.perform(user, post("/api/v1/sessions/{id}/complete", id)).andExpect(status().isOk());
    }
}
