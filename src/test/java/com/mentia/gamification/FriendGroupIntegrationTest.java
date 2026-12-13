package com.mentia.gamification;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

class FriendGroupIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void crearInvitarSumarSesionesYSalir() throws Exception {
        ApiClient.User owner = api.newUser();
        ApiClient.User friend = api.newUser();
        ApiClient.User outsider = api.newUser();

        JsonNode invite = api.json(api.perform(owner, post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Los del martes\", \"weeklyGoal\": 3}"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));
        String groupId = invite.get("groupId").asText();
        String code = invite.get("code").asText();
        assertThat(jdbc.queryForObject("SELECT invite_code_hash FROM friend_groups WHERE id = ?::uuid", String.class,
                groupId)).as("el código se guarda hasheado").isNotEqualTo(code);

        api.perform(friend, post("/api/v1/groups/join").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"" + code.toLowerCase() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(matchesContract());
        api.perform(friend, post("/api/v1/groups/join").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"" + code + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_IN_GROUP"));

        reward(owner, 40);
        reward(friend, 30);
        reward(friend, 30);

        JsonNode detail = api.json(api.perform(owner, get("/api/v1/groups/{id}", groupId))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(detail.at("/weeklyGoal/progress").asInt()).isEqualTo(3);
        assertThat(detail.at("/weeklyGoal/met").asBoolean()).isTrue();
        assertThat(detail.at("/ranking/0/username").asText()).isEqualTo(friend.username());
        assertThat(detail.at("/ranking/0/xp").asInt()).isEqualTo(60);
        assertThat(detail.at("/ranking/1/me").asBoolean()).isTrue();
        assertThat(detail.get("owner").asBoolean()).isTrue();

        // Quien no es del grupo no lo ve, ni con el id.
        api.perform(outsider, get("/api/v1/groups/{id}", groupId)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));

        // Un código nuevo invalida el anterior.
        api.perform(friend, post("/api/v1/groups/{id}/invite-code", groupId)).andExpect(status().isOk())
                .andExpect(matchesContract());
        api.perform(outsider, post("/api/v1/groups/join").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"" + code + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INVITE"));

        // Sale quien lo creó: el grupo queda a cargo de la otra persona.
        api.perform(owner, delete("/api/v1/groups/{id}/members/me", groupId)).andExpect(status().isNoContent());
        JsonNode mine = api.json(api.perform(friend, get("/api/v1/groups"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("owner").asBoolean()).isTrue();
        assertThat(mine.get(0).get("members").asInt()).isEqualTo(1);

        // Sale la última persona: el grupo se borra.
        api.perform(friend, delete("/api/v1/groups/{id}/members/me", groupId)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM friend_groups WHERE id = ?::uuid", Integer.class,
                groupId)).isZero();
    }

    @Test
    void topesYPerfilSupervisado() throws Exception {
        ApiClient.User user = api.newUser();
        for (int i = 0; i < 3; i++) {
            api.perform(user, post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\": \"Grupo " + i + "\", \"weeklyGoal\": 5}")).andExpect(status().isCreated());
        }
        api.perform(user, post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Uno más\", \"weeklyGoal\": 5}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_LIMIT"));
        api.perform(user, post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"x\", \"weeklyGoal\": 0}")).andExpect(status().isBadRequest());

        ApiClient.User account = api.newUser();
        jdbc.update("UPDATE users SET role = 'SUPERVISED' WHERE id = ?", account.id());
        ApiClient.User supervised = new ApiClient.User(account.username(), account.id(),
                api.login(account.username()));
        api.perform(supervised, get("/api/v1/groups")).andExpect(status().isForbidden());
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
