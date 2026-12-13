package com.mentia.session;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.performance.PaceService;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-05: el ritmo escala los tiempos de los ítems sin cambiar el nivel. */
class PaceIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    PaceService paceService;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void conRitmoMasLentoLosItemsTraenMasTiempoYElMismoNivel() throws Exception {
        ApiClient.User reference = api.skipAssessment(api.newUser());
        ApiClient.User slower = api.skipAssessment(api.newUser());
        UUID workingMemory = jdbc.queryForObject("SELECT id FROM categories WHERE code = 'MEMORIA_TRABAJO'", UUID.class);
        paceService.set(slower.id(), workingMemory, 1.5);

        JsonNode base = reverseSequenceItem(reference);
        JsonNode slow = reverseSequenceItem(slower);

        assertThat(slow.get("difficultyLevel").asInt()).isEqualTo(base.get("difficultyLevel").asInt());
        assertThat(slow.at("/params/sequenceLength").asInt()).isEqualTo(base.at("/params/sequenceLength").asInt());
        assertThat(slow.at("/params/itemDisplayMs").asInt())
                .isEqualTo((int) Math.round(base.at("/params/itemDisplayMs").asInt() * 1.5));

        api.perform(slower, get("/api/v1/profile/performance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[?(@.category == 'MEMORIA_TRABAJO')].pace").value(1.5))
                .andExpect(jsonPath("$.categories[?(@.category == 'ATENCION')].pace").value(1.0))
                .andExpect(matchesContract());
    }

    @Test
    void elRitmoQuedaAcotadoAlRangoPermitido() {
        UUID attention = jdbc.queryForObject("SELECT id FROM categories WHERE code = 'ATENCION'", UUID.class);
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, username, password_hash, created_at) VALUES (?, ?, 'x', now())",
                userId, "pace_" + userId.toString().substring(0, 8));

        assertThat(paceService.set(userId, attention, 9.0)).isEqualTo(3.0);
        assertThat(paceService.set(userId, attention, 0.1)).isEqualTo(0.5);
    }

    private JsonNode reverseSequenceItem(ApiClient.User user) throws Exception {
        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 10, \"category\": \"MEMORIA_TRABAJO\"}"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));
        for (JsonNode item : session.get("items")) {
            if (item.get("exerciseCode").asText().equals("REVERSE_SEQUENCE")) {
                return item;
            }
        }
        throw new AssertionError("La sesión no trajo Secuencia inversa");
    }
}
