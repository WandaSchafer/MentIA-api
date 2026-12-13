package com.mentia.auth;

import static com.mentia.support.Contract.matchesContract;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.support.IntegrationTest;

/** E2-02: tipos de cuenta, perfil supervisor y cambio de perfil, de punta a punta. */
class ProfilesIntegrationTest extends IntegrationTest {

    private static final String PASSWORD = "una-clave-larga";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void unUsuarioComunActivaElPerfilSupervisorYCambiaEntreEntrenarYSupervisar() throws Exception {
        register("entrena_y_acompana", null);
        String userToken = accessToken(login("entrena_y_acompana")
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.profiles.length()").value(1)));

        perform(userToken, post("/api/v1/auth/profiles/supervisor"))
                .andExpect(status().isNoContent())
                .andExpect(matchesContract());

        String supervisorToken = accessToken(switchProfile(userToken, "SUPERVISOR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SUPERVISOR"))
                .andExpect(jsonPath("$.profiles[0]").value("USER"))
                .andExpect(jsonPath("$.profiles[1]").value("SUPERVISOR"))
                .andExpect(matchesContract()));

        // El token anterior queda revocado.
        perform(userToken, get("/api/v1/profile")).andExpect(status().isUnauthorized());
        // Con el perfil supervisor no se entrena.
        perform(supervisorToken, get("/api/v1/profile"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        String backToUser = accessToken(switchProfile(supervisorToken, "USER").andExpect(status().isOk()));
        perform(backToUser, get("/api/v1/profile")).andExpect(status().isOk());
    }

    @Test
    void unaCuentaSupervisadaEntrenaPeroNoPuedeSerSupervisora() throws Exception {
        register("con_acompanante", "SUPERVISED");
        String token = accessToken(login("con_acompanante")
                .andExpect(jsonPath("$.role").value("SUPERVISED"))
                .andExpect(jsonPath("$.profiles[0]").value("SUPERVISED"))
                .andExpect(matchesContract()));

        perform(token, get("/api/v1/profile")).andExpect(status().isOk());
        perform(token, post("/api/v1/auth/profiles/supervisor"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROFILE_NOT_AVAILABLE"))
                .andExpect(matchesContract());
        switchProfile(token, "SUPERVISOR")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROFILE_NOT_AVAILABLE"));
    }

    @Test
    void nadiePuedeElegirseAdminNiSupervisorAlRegistrarse() throws Exception {
        for (String type : new String[] {"ADMIN", "SUPERVISOR"}) {
            mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                    {"username": "quiere_%s", "password": "%s", "ageRange": "18-24", "accountType": "%s"}"""
                    .formatted(type.toLowerCase(), PASSWORD, type)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @Test
    void sinActivarloNoSePuedeCambiarAlPerfilSupervisor() throws Exception {
        register("solo_entrena", "USER");
        String token = accessToken(login("solo_entrena"));

        switchProfile(token, "SUPERVISOR")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROFILE_NOT_AVAILABLE"))
                .andExpect(matchesContract());
        // El token sigue vigente.
        perform(token, get("/api/v1/profile")).andExpect(status().isOk());
    }

    private void register(String username, String accountType) throws Exception {
        String type = accountType == null ? "" : ", \"accountType\": \"%s\"".formatted(accountType);
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "password": "%s", "ageRange": "41+"%s}""".formatted(username, PASSWORD, type)))
                .andExpect(status().isCreated())
                .andExpect(matchesContract());
    }

    private ResultActions login(String username) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "password": "%s"}""".formatted(username, PASSWORD)))
                .andExpect(status().isOk());
    }

    private ResultActions switchProfile(String token, String profile) throws Exception {
        return perform(token, post("/api/v1/auth/switch-profile").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"profile": "%s"}""".formatted(profile)));
    }

    private ResultActions perform(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private String accessToken(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("accessToken").asText();
    }
}
