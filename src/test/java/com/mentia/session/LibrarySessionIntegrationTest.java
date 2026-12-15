package com.mentia.session;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-21: biblioteca de juegos. */
class LibrarySessionIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Test
    void losDesbloqueosTraenTipoYConsignaDeCadaJuego() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        JsonNode unlocks = api.json(api.perform(user, get("/api/v1/unlocks"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        JsonNode game = unlocks.at("/categories/0/games/0");
        assertThat(game.get("exerciseType").asText()).isNotBlank();
        assertThat(game.get("description").asText()).isNotBlank();
    }

    @Test
    void unJuegoDesbloqueadoArmaUnaSesionSoloConEseJuego() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        // Abierta con otros juegos: se abandona y se arma la del juego elegido.
        create(user, "{\"durationMinutes\": 15}").andExpect(status().isCreated());

        JsonNode session = api.json(create(user, "{\"durationMinutes\": 15, \"exerciseCode\": \"ODD_ONE_OUT\"}")
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));
        assertThat(session.get("items").size()).isBetween(1, 3);
        for (JsonNode item : session.get("items")) {
            assertThat(item.get("exerciseCode").asText()).isEqualTo("ODD_ONE_OUT");
            assertThat(item.get("difficultyLevel").asInt()).isEqualTo(1);
        }

        // Pedirla de nuevo la retoma.
        create(user, "{\"exerciseCode\": \"ODD_ONE_OUT\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(session.get("id").asText()));
    }

    @Test
    void unJuegoBloqueadoOInexistenteNoArmaSesion() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        create(user, "{\"exerciseCode\": \"STROOP\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GAME_LOCKED"))
                .andExpect(matchesContract());
        create(user, "{\"exerciseCode\": \"NO_EXISTE\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GAME_NOT_FOUND"))
                .andExpect(matchesContract());
    }

    private org.springframework.test.web.servlet.ResultActions create(ApiClient.User user, String body)
            throws Exception {
        return api.perform(user, post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
