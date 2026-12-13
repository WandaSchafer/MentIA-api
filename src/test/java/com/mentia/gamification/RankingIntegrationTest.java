package com.mentia.gamification;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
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

class RankingIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void elRankingMundialOrdenaPorXpDeLaSemanaYRespetaQuienSeOculta() throws Exception {
        ApiClient.User first = api.newUser();
        ApiClient.User second = api.newUser();
        ApiClient.User hidden = api.newUser();
        ApiClient.User admin = api.skipAssessment(api.newUser());
        reward(first, 120);
        reward(second, 80);
        reward(hidden, 500);
        reward(admin, 900);

        api.perform(hidden, put("/api/v1/rankings/preferences").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"global\": false, \"leagues\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.global").value(false))
                .andExpect(matchesContract());

        JsonNode ranking = api.json(api.perform(second, get("/api/v1/rankings/global"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        List<String> order = new ArrayList<>();
        ranking.get("entries").forEach(e -> order.add(e.get("username").asText()));
        assertThat(order).doesNotContain(hidden.username(), admin.username());
        assertThat(order.indexOf(first.username())).isLessThan(order.indexOf(second.username()));
        assertThat(ranking.get("participating").asBoolean()).isTrue();
        assertThat(ranking.at("/me/username").asText()).isEqualTo(second.username());
        assertThat(ranking.at("/me/xp").asInt()).isEqualTo(80);
        assertThat(ranking.at("/me/me").asBoolean()).isTrue();

        // Quien se oculta puede ver el ranking, pero no aparece y no tiene posición.
        JsonNode seen = api.json(api.perform(hidden, get("/api/v1/rankings/global")).andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(seen.get("participating").asBoolean()).isFalse();
        assertThat(seen.get("me").isNull()).isTrue();

        api.perform(hidden, get("/api/v1/rankings/preferences"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.global").value(false))
                .andExpect(jsonPath("$.leagues").value(true));
        api.perform(hidden, put("/api/v1/rankings/preferences").contentType(MediaType.APPLICATION_JSON)
                .content("{\"global\": true}")).andExpect(status().isBadRequest());
    }

    @Test
    void elSupervisadoNuncaEntraAlRanking() throws Exception {
        ApiClient.User account = api.newUser();
        jdbc.update("UPDATE users SET role = 'SUPERVISED' WHERE id = ?", account.id());
        ApiClient.User supervised = new ApiClient.User(account.username(), account.id(),
                api.login(account.username()));
        reward(supervised, 1000);

        api.perform(supervised, get("/api/v1/rankings/global")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        api.perform(supervised, get("/api/v1/rankings/preferences")).andExpect(status().isForbidden());
    }

    private void reward(ApiClient.User user, int xp) {
        UUID session = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO training_sessions (id, user_id, type, status, planned_minutes, created_at, started_at,
                                               finished_at)
                VALUES (?, ?, 'TRAINING', 'COMPLETED', 10, ?, ?, ?)""", session, user.id(), now, now, now);
        jdbc.update("""
                INSERT INTO session_rewards (session_id, user_id, xp_earned, xp_total, level, leveled_up, created_at)
                VALUES (?, ?, ?, ?, 1, false, ?)""", session, user.id(), xp, xp, now);
    }
}
