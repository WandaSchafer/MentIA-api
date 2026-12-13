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

    @Test
    void laEvaluacionCalibraElRitmoConLosTiemposDeRespuesta() throws Exception {
        ApiClient.User user = api.newUser();
        JsonNode session = api.json(api.perform(user, post("/api/v1/assessment/start"))
                .andExpect(status().isCreated()));
        String sessionId = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", sessionId)).andExpect(status().isOk());

        // En atención tarda 1.5 veces el tiempo objetivo; en el resto, justo el objetivo.
        for (JsonNode item : session.get("items")) {
            double factor = item.get("category").asText().equals("ATENCION") ? 1.5 : 1.0;
            api.attempt(user, sessionId, item.get("sessionItemId").asText(), 0.8, responseTime(item, factor))
                    .andExpect(status().isCreated());
        }

        JsonNode result = api.json(api.perform(user, post("/api/v1/sessions/{id}/complete", sessionId))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(category(result, "ATENCION").get("paceBefore").asDouble()).isEqualTo(1.0);
        assertThat(category(result, "ATENCION").get("paceAfter").asDouble()).isEqualTo(1.5);
        assertThat(category(result, "MEMORIA_TRABAJO").get("paceAfter").asDouble()).isEqualTo(1.0);

        api.perform(user, get("/api/v1/profile/performance"))
                .andExpect(jsonPath("$.categories[?(@.category == 'ATENCION')].pace").value(1.5))
                .andExpect(jsonPath("$.categories[?(@.category == 'MEMORIA_VISUAL')].pace").value(1.0));
    }

    @Test
    void despuesDeCadaSesionElRitmoSeAjustaDeAPoco() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 10, \"category\": \"ATENCION\"}"))
                .andExpect(status().isCreated()));
        String sessionId = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", sessionId)).andExpect(status().isOk());

        // Acierta pero tarda 1.4 veces el objetivo: el ritmo observado es 1.4 y sube la mitad del camino (0.2).
        for (JsonNode item : session.get("items")) {
            api.attempt(user, sessionId, item.get("sessionItemId").asText(), 0.9, responseTime(item, 1.4))
                    .andExpect(status().isCreated());
        }

        JsonNode result = api.json(api.perform(user, post("/api/v1/sessions/{id}/complete", sessionId))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        JsonNode attention = category(result, "ATENCION");
        assertThat(attention.get("paceBefore").asDouble()).isEqualTo(1.0);
        assertThat(attention.get("paceAfter").asDouble()).isEqualTo(1.2);
        api.perform(user, get("/api/v1/profile/performance"))
                .andExpect(jsonPath("$.categories[?(@.category == 'ATENCION')].pace").value(1.2));
    }

    private int responseTime(JsonNode item, double factor) {
        Integer target = jdbc.queryForObject("SELECT target_response_ms FROM session_items WHERE id = ?::uuid",
                Integer.class, item.get("sessionItemId").asText());
        return target == null ? 1000 : (int) Math.round(target * factor);
    }

    private static JsonNode category(JsonNode result, String code) {
        for (JsonNode category : result.get("categories")) {
            if (category.get("category").asText().equals(code)) {
                return category;
            }
        }
        throw new AssertionError("El resultado no trae " + code);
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
