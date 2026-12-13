package com.mentia.supervision;

import static com.mentia.support.Contract.matchesContract;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.support.IntegrationTest;

/** E2-03: el supervisado invita con un código, el supervisor lo acepta y cualquiera de los dos corta el vínculo. */
class SupervisionIntegrationTest extends IntegrationTest {

    private static final String PASSWORD = "una-clave-larga";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void elSupervisadoInvitaYElSupervisorQuedaVinculado() throws Exception {
        String supervised = supervisedAccount();
        String supervisor = supervisorAccount();

        String code = invite(supervised);
        JsonNode link = json(accept(supervisor, code)
                .andExpect(status().isCreated())
                .andExpect(matchesContract()));

        perform(supervisor, get("/api/v1/supervision/supervised"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].linkId").value(link.get("linkId").asText()))
                .andExpect(matchesContract());
        perform(supervised, get("/api/v1/supervision/supervisors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(matchesContract());
    }

    @Test
    void elCodigoSirveUnaSolaVezYSeAceptaSinGuionNiMayusculas() throws Exception {
        String supervised = supervisedAccount();
        String code = invite(supervised);

        accept(supervisorAccount(), code.replace("-", "").toLowerCase()).andExpect(status().isCreated());
        accept(supervisorAccount(), code)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INVITE"))
                .andExpect(matchesContract());
    }

    @Test
    void unCodigoNuevoAnulaElAnteriorYUnoVencidoNoSirve() throws Exception {
        String supervised = supervisedAccount();
        String first = invite(supervised);
        String second = invite(supervised);

        accept(supervisorAccount(), first).andExpect(jsonPath("$.code").value("INVALID_INVITE"));

        jdbc.update("UPDATE supervision_invites SET expires_at = now() - interval '1 minute', "
                + "created_at = now() - interval '1 hour' WHERE used_at IS NULL");
        accept(supervisorAccount(), second).andExpect(jsonPath("$.code").value("INVALID_INVITE"));
    }

    @Test
    void noSeRepiteElVinculoNiSePasaDelTope() throws Exception {
        String supervisor = supervisorAccount();
        String supervised = supervisedAccount();
        accept(supervisor, invite(supervised)).andExpect(status().isCreated());

        accept(supervisor, invite(supervised))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LINK_EXISTS"));

        accept(supervisor, invite(supervisedAccount())).andExpect(status().isCreated());
        accept(supervisor, invite(supervisedAccount())).andExpect(status().isCreated());
        accept(supervisor, invite(supervisedAccount()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPERVISION_LIMIT"))
                .andExpect(matchesContract());
    }

    @Test
    void cualquieraDeLosDosCortaElVinculoYUnoAjenoNoSeVe() throws Exception {
        String supervised = supervisedAccount();
        String supervisor = supervisorAccount();
        String linkId = json(accept(supervisor, invite(supervised))).get("linkId").asText();

        // Otro supervisor no puede cortarlo: responde como inexistente.
        perform(supervisorAccount(), delete("/api/v1/supervision/links/{id}", linkId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_NOT_FOUND"))
                .andExpect(matchesContract());

        perform(supervised, delete("/api/v1/supervision/links/{id}", linkId))
                .andExpect(status().isNoContent())
                .andExpect(matchesContract());
        perform(supervisor, get("/api/v1/supervision/supervised")).andExpect(jsonPath("$.length()").value(0));
        perform(supervisor, delete("/api/v1/supervision/links/{id}", linkId)).andExpect(status().isNotFound());

        // Se puede volver a vincular con un código nuevo.
        String again = json(accept(supervisor, invite(supervised)).andExpect(status().isCreated()))
                .get("linkId").asText();
        perform(supervisor, delete("/api/v1/supervision/links/{id}", again)).andExpect(status().isNoContent());
    }

    @Test
    void elSupervisorVeElResumenSoloMientrasElVinculoEsteActivo() throws Exception {
        String supervised = supervisedAccount();
        String supervisor = supervisorAccount();
        String linkId = json(accept(supervisor, invite(supervised))).get("linkId").asText();
        String summary = "/api/v1/supervision/supervised/{id}/summary";

        perform(supervisor, get(summary, linkId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linkId").value(linkId))
                .andExpect(jsonPath("$.progress.sessionsCompleted").value(0))
                .andExpect(jsonPath("$.achievements").isArray())
                .andExpect(matchesContract());

        // Ni otro supervisor ni el propio supervisado lo ven por este camino.
        perform(supervisorAccount(), get(summary, linkId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_NOT_FOUND"));
        perform(supervised, get(summary, linkId)).andExpect(status().isForbidden());

        perform(supervised, delete("/api/v1/supervision/links/{id}", linkId)).andExpect(status().isNoContent());
        perform(supervisor, get(summary, linkId))
                .andExpect(status().isNotFound())
                .andExpect(matchesContract());
    }

    @Test
    void cadaPerfilSoloUsaSuLadoDelVinculo() throws Exception {
        String user = loginAs(register("USER"));
        String supervisor = supervisorAccount();
        String supervised = supervisedAccount();

        perform(user, post("/api/v1/supervision/invites")).andExpect(status().isForbidden());
        perform(supervisor, post("/api/v1/supervision/invites")).andExpect(status().isForbidden());
        perform(supervised, get("/api/v1/supervision/supervised")).andExpect(status().isForbidden());
        accept(supervised, "7KQ2M-X9PTD").andExpect(status().isForbidden());
        accept(user, "7KQ2M-X9PTD")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private String invite(String supervisedToken) throws Exception {
        return json(perform(supervisedToken, post("/api/v1/supervision/invites"))
                .andExpect(status().isCreated())
                .andExpect(matchesContract()))
                .get("code").asText();
    }

    private ResultActions accept(String supervisorToken, String code) throws Exception {
        return perform(supervisorToken, post("/api/v1/supervision/links").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"code": "%s"}""".formatted(code)));
    }

    private String supervisedAccount() throws Exception {
        return loginAs(register("SUPERVISED"));
    }

    /** Cuenta común con el perfil supervisor activado y en uso. */
    private String supervisorAccount() throws Exception {
        String token = loginAs(register("USER"));
        perform(token, post("/api/v1/auth/profiles/supervisor")).andExpect(status().isNoContent());
        return json(perform(token, post("/api/v1/auth/switch-profile").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"profile": "SUPERVISOR"}""")).andExpect(status().isOk()))
                .get("accessToken").asText();
    }

    private String register(String accountType) throws Exception {
        String username = "s_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "password": "%s", "ageRange": "41+", "accountType": "%s"}"""
                .formatted(username, PASSWORD, accountType)))
                .andExpect(status().isCreated());
        return username;
    }

    private String loginAs(String username) throws Exception {
        return json(mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "password": "%s"}""".formatted(username, PASSWORD)))
                .andExpect(status().isOk()))
                .get("accessToken").asText();
    }

    private ResultActions perform(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
