package com.mentia.gamification;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

class LeagueIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void alCerrarLaSemanaElPrimeroDelGrupoSubeDeLiga() throws Exception {
        // Otras pruebas pueden haber dejado gente en grupos de esta semana: arrancamos sin grupos.
        jdbc.update("DELETE FROM league_groups");
        jdbc.update("DELETE FROM user_leagues");
        int[] xp = {100, 50, 40, 30, 0};
        List<ApiClient.User> users = new ArrayList<>();
        for (int points : xp) {
            ApiClient.User user = api.newUser();
            reward(user, points);
            users.add(user);
        }
        JsonNode league = null;
        for (ApiClient.User user : users) {
            league = api.json(api.perform(user, get("/api/v1/rankings/league"))
                    .andExpect(status().isOk())
                    .andExpect(matchesContract()));
        }
        // La última persona en entrar ve el grupo con las cinco, en la primera liga.
        assertThat(league.get("participating").asBoolean()).isTrue();
        assertThat(league.at("/league/tier").asInt()).isEqualTo(1);
        assertThat(league.at("/league/name").asText()).isEqualTo("Caracol");
        assertThat(league.get("entries")).hasSize(5);
        assertThat(league.at("/entries/0/username").asText()).isEqualTo(users.get(0).username());
        assertThat(league.at("/entries/0/zone").asText()).isEqualTo("PROMOTE");
        assertThat(league.at("/me/xp").asInt()).isZero();
        assertThat(league.get("lastWeek").isNull()).isTrue();

        // Pasa una semana: el grupo y el XP quedan en la semana anterior.
        UUID group = jdbc.queryForObject("SELECT group_id FROM league_members WHERE user_id = ?", UUID.class,
                users.get(0).id());
        jdbc.update("UPDATE league_groups SET week_start = week_start - 7 WHERE id = ?", group);
        jdbc.update("UPDATE league_members SET week_start = week_start - 7 WHERE group_id = ?", group);
        for (ApiClient.User user : users) {
            jdbc.update("UPDATE session_rewards SET created_at = created_at - interval '7 days' WHERE user_id = ?",
                    user.id());
        }

        JsonNode first = api.json(api.perform(users.get(0), get("/api/v1/rankings/league"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(first.at("/league/tier").asInt()).isEqualTo(2);
        assertThat(first.at("/lastWeek/change").asText()).isEqualTo("UP");
        assertThat(first.at("/lastWeek/from/tier").asInt()).isEqualTo(1);

        JsonNode second = api.json(api.perform(users.get(1), get("/api/v1/rankings/league")));
        assertThat(second.at("/league/tier").asInt()).isEqualTo(1);
        assertThat(second.at("/lastWeek/change").asText()).isEqualTo("SAME");
    }

    @Test
    void quienNoParticipaNoEntraEnNingunGrupo() throws Exception {
        ApiClient.User user = api.newUser();
        api.perform(user, put("/api/v1/rankings/preferences").contentType(MediaType.APPLICATION_JSON)
                .content("{\"global\": true, \"leagues\": false}")).andExpect(status().isOk());
        JsonNode league = api.json(api.perform(user, get("/api/v1/rankings/league"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(league.get("participating").asBoolean()).isFalse();
        assertThat(league.get("league").isNull()).isTrue();
        assertThat(league.get("entries")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM league_members WHERE user_id = ?", Integer.class,
                user.id())).isZero();
    }

    private void reward(ApiClient.User user, int xp) {
        if (xp == 0) {
            return;
        }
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
