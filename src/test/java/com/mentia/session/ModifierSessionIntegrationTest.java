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

@TestPropertySource(properties = "mentia.modifiers.session-chance=1.0")
class ModifierSessionIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void enNivelAltoLaSesionTraeUnModificadorYSuMotivo() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        jdbc.update("UPDATE performance_profiles SET level = 20 WHERE user_id = ?", user.id());

        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 10}"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));

        int withModifier = 0;
        for (JsonNode item : session.get("items")) {
            JsonNode modifier = item.at("/params/modifier");
            if (!modifier.isMissingNode()) {
                withModifier++;
                if (modifier.asText().equals("COUNTDOWN")) {
                    assertThat(item.at("/params/roundLimitMs").asLong()).isGreaterThanOrEqualTo(8000);
                }
            }
        }
        assertThat(withModifier).as("como máximo uno por sesión, y con nivel 20 siempre hay uno posible")
                .isEqualTo(1);
        boolean reason = false;
        for (JsonNode entry : session.get("rationale")) {
            reason |= entry.get("code").asText().equals("MODIFIER");
        }
        assertThat(reason).isTrue();
    }

    @Test
    void elSupervisadoNuncaRecibeModificadores() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        jdbc.update("UPDATE performance_profiles SET level = 20 WHERE user_id = ?", user.id());
        jdbc.update("UPDATE users SET role = 'SUPERVISED' WHERE id = ?", user.id());
        ApiClient.User supervised = new ApiClient.User(user.username(), user.id(), api.login(user.username()));

        JsonNode session = api.json(api.perform(supervised, post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 10}"))
                .andExpect(status().isCreated()));
        for (JsonNode item : session.get("items")) {
            assertThat(item.at("/params/modifier").isMissingNode()).isTrue();
        }
    }
}
