package com.mentia.catalog;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.mentia.catalog.dto.StageResponse;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

/** E2-04: etapas con nombre, de a 10 niveles y sin tope. */
class StageIntegrationTest extends IntegrationTest {

    @Autowired
    ApiClient api;

    @Autowired
    StageService stageService;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void listaLasEtapasConSusNiveles() throws Exception {
        api.perform(api.newUser(), get("/api/v1/stages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].name").value("Orilla"))
                .andExpect(jsonPath("$[0].levelFrom").value(1))
                .andExpect(jsonPath("$[0].levelTo").value(10))
                .andExpect(jsonPath("$[2].visualKey").value("arrecife"))
                .andExpect(jsonPath("$[2].levelFrom").value(21))
                .andExpect(matchesContract());
    }

    @Test
    void despuesDeLaUltimaEtapaSigueConNumero() {
        assertThat(stageService.forLevel(1)).isEqualTo(new StageResponse(1, "Orilla", "orilla", 1, 10));
        assertThat(stageService.forLevel(10).name()).isEqualTo("Orilla");
        assertThat(stageService.forLevel(11).name()).isEqualTo("Bahía");
        assertThat(stageService.forLevel(80).name()).isEqualTo("Abismo");
        assertThat(stageService.forLevel(81)).isEqualTo(new StageResponse(9, "Abismo 2", "abismo", 81, 90));
        assertThat(stageService.forLevel(250).name()).isEqualTo("Abismo 18");
    }

    @Test
    void elPerfilDeDesempenoTraeElNombreDeLaEtapa() throws Exception {
        ApiClient.User user = api.skipAssessment(api.newUser());
        jdbc.update("""
                UPDATE performance_profiles SET level = 23 WHERE user_id = ?
                AND category_id = (SELECT id FROM categories WHERE code = 'ATENCION')""", user.id());

        api.perform(user, get("/api/v1/profile/performance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[?(@.category == 'ATENCION')].stage").value(3))
                .andExpect(jsonPath("$.categories[?(@.category == 'ATENCION')].stageName").value("Arrecife"))
                .andExpect(jsonPath("$.categories[?(@.category == 'MEMORIA_VISUAL')].stageName").value("Orilla"))
                .andExpect(matchesContract());
    }
}
