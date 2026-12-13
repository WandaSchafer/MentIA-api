package com.mentia.progress;

import static com.mentia.support.Contract.matchesContract;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import java.sql.Timestamp;

import com.fasterxml.jackson.databind.JsonNode;
import com.mentia.support.ApiClient;
import com.mentia.support.IntegrationTest;

class ProgressIntegrationTest extends IntegrationTest {

    private static final ZoneId AR = ZoneId.of("America/Argentina/Buenos_Aires");

    @Autowired
    ApiClient api;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ProgressService progressService;

    ApiClient.User user;

    @BeforeEach
    void setUp() throws Exception {
        user = api.skipAssessment(api.newUser());
        completeSession(0.6);
        completeSession(1.0);
        String abandoned = api.json(api.perform(user, post("/api/v1/sessions")).andExpect(status().isCreated()))
                .get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/abandon", abandoned)).andExpect(status().isNoContent());
    }

    @Test
    void elResumenCuentaSesionesDiasActivosYRacha() throws Exception {
        api.perform(user, get("/api/v1/progress/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionsCompleted").value(2))
                .andExpect(jsonPath("$.sessionsAbandoned").value(1))
                .andExpect(jsonPath("$.activeDaysLast30").value(1))
                .andExpect(jsonPath("$.currentStreakDays").value(1))
                .andExpect(jsonPath("$.lastSessionAt").isNotEmpty())
                .andExpect(jsonPath("$.dailyGoal.goal").value("SOFT"))
                .andExpect(jsonPath("$.dailyGoal.target").value(1))
                .andExpect(jsonPath("$.dailyGoal.completedToday").value(2))
                .andExpect(jsonPath("$.dailyGoal.met").value(true))
                .andExpect(jsonPath("$.streakFreezes").value(0))
                .andExpect(jsonPath("$.streakRepair").isEmpty())
                .andExpect(jsonPath("$.gamification.xp").isNumber())
                .andExpect(matchesContract());
    }

    @Test
    void laHoraHabitualNecesitaSuficientesSesiones() {
        // En el setUp completó 2 sesiones hoy: con mínimo 3 no alcanza, con mínimo 2 sí.
        assertThat(progressService.usualTrainingHour(user.id(), 28, 3)).isEmpty();
        assertThat(progressService.usualTrainingHour(user.id(), 28, 2)).isPresent();
    }

    @Test
    void conUnaMetaMasAltaHoyTodaviaNoSumaALaRacha() throws Exception {
        api.perform(user, put("/api/v1/progress/daily-goal").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goal\": \"INTENSE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goal").value("INTENSE"))
                .andExpect(jsonPath("$.target").value(3))
                .andExpect(jsonPath("$.completedToday").value(2))
                .andExpect(jsonPath("$.met").value(false))
                .andExpect(matchesContract());

        // Dos sesiones no alcanzan la meta intensa: hoy no suma, pero tampoco corta.
        api.perform(user, get("/api/v1/progress/summary"))
                .andExpect(jsonPath("$.currentStreakDays").value(0))
                .andExpect(jsonPath("$.dailyGoal.met").value(false));

        api.perform(user, put("/api/v1/progress/daily-goal").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goal\": \"OTRA\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void elHistorialListaTodasLasSesionesPaginadas() throws Exception {
        JsonNode page = api.json(api.perform(user, get("/api/v1/sessions").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));

        assertThat(page.get("totalElements").asLong()).isEqualTo(3);
        assertThat(page.get("items")).hasSize(2);
        assertThat(page.get("items").get(0).get("status").asText()).as("la más reciente primero").isEqualTo("ABANDONED");
        assertThat(page.get("items").get(1).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(page.get("items").get(1).get("accuracy").asDouble()).isEqualTo(1.0);
        assertThat(page.get("items").get(1).get("itemsCompleted").asInt()).isPositive();

        JsonNode second = api.json(api.perform(user, get("/api/v1/sessions").param("page", "1").param("size", "2")));
        assertThat(second.get("items")).hasSize(1);
    }

    @Test
    void laEvolucionPorCategoriaAgrupaPorSemana() throws Exception {
        JsonNode categories = api.json(api.perform(user, get("/api/v1/progress/categories"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));

        LocalDate weekStart = LocalDate.now(AR).with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        Set<String> codes = new HashSet<>();
        for (JsonNode category : categories) {
            codes.add(category.get("category").asText());
            JsonNode point = category.get("points").get(0);
            assertThat(point.get("periodStart").asText()).isEqualTo(weekStart.toString());
            assertThat(point.get("sessions").asInt()).isEqualTo(2);
            assertThat(point.get("accuracy").asDouble()).isBetween(0.6, 1.0);
        }
        assertThat(codes).containsExactlyInAnyOrder("ATENCION", "MEMORIA_VISUAL", "MEMORIA_TRABAJO");

        api.perform(user, get("/api/v1/progress/categories").param("from", "2026-12-01").param("to", "2026-11-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("from"));
    }

    @Test
    void laEvolucionDiariaSeparaAyerYHoyEnLaZonaArgentina() throws Exception {
        LocalDate today = LocalDate.now(AR);
        Timestamp earlyToday = Timestamp.from(today.atTime(0, 30).atZone(AR).toInstant());
        Timestamp lateYesterday = Timestamp.from(today.minusDays(1).atTime(23, 30).atZone(AR).toInstant());
        jdbc.update("UPDATE attempts SET created_at = ? WHERE user_id = ?", earlyToday, user.id());
        jdbc.update("""
                UPDATE attempts SET created_at = ? WHERE session_id = (
                    SELECT id FROM training_sessions WHERE user_id = ? AND status = 'COMPLETED'
                    ORDER BY finished_at ASC LIMIT 1)
                """, lateYesterday, user.id());

        JsonNode categories = api.json(api.perform(user, get("/api/v1/progress/categories")
                        .param("granularity", "day").param("from", today.minusDays(1).toString())
                        .param("to", today.toString()))
                .andExpect(status().isOk()).andExpect(matchesContract()));
        assertThat(categories).hasSize(3);
        for (JsonNode category : categories) {
            JsonNode points = category.get("points");
            assertThat(points).hasSize(2);
            assertThat(points.get(0).get("periodStart").asText()).isEqualTo(today.minusDays(1).toString());
            assertThat(points.get(1).get("periodStart").asText()).isEqualTo(today.toString());
            assertThat(points.get(0).get("accuracy").asDouble()).isEqualTo(0.6);
            assertThat(points.get(1).get("accuracy").asDouble()).isEqualTo(1.0);
            assertThat(points.get(0).get("sessions").asInt()).isEqualTo(1);
            assertThat(points.get(1).get("sessions").asInt()).isEqualTo(1);
        }
    }

    @Test
    void elResumenSemanalComparaConLaSemanaAnteriorDeLaMismaPersona() throws Exception {
        LocalDate today = LocalDate.now(AR);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        // La sesión con 0.6 pasa a la semana anterior.
        jdbc.update("""
                UPDATE training_sessions SET finished_at = finished_at - interval '7 days' WHERE id = (
                    SELECT id FROM training_sessions WHERE user_id = ? AND status = 'COMPLETED'
                    ORDER BY finished_at ASC LIMIT 1)
                """, user.id());

        JsonNode weekly = api.json(api.perform(user, get("/api/v1/progress/weekly"))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(weekly.get("weekStart").asText()).isEqualTo(weekStart.toString());
        assertThat(weekly.get("weekEnd").asText()).isEqualTo(weekStart.plusDays(6).toString());
        assertThat(weekly.at("/current/sessions").asInt()).isEqualTo(1);
        assertThat(weekly.at("/current/accuracy").asDouble()).isEqualTo(1.0);
        assertThat(weekly.at("/current/activeDays").asInt()).isEqualTo(1);
        assertThat(weekly.at("/current/goalDaysMet").asInt()).isEqualTo(1);
        assertThat(weekly.at("/previous/sessions").asInt()).isEqualTo(1);
        assertThat(weekly.at("/previous/accuracy").asDouble()).isEqualTo(0.6);
        assertThat(weekly.at("/previous/goalDaysMet").asInt()).isEqualTo(1);
        assertThat(weekly.get("categories")).hasSize(3);
        for (JsonNode category : weekly.get("categories")) {
            assertThat(category.at("/current/sessions").asInt()).isEqualTo(1);
            assertThat(category.at("/current/level").asInt()).isPositive();
            assertThat(category.at("/previous/accuracy").asDouble()).isEqualTo(0.6);
        }

        // La semana anterior pedida por fecha: no tiene semana previa con actividad.
        JsonNode before = api.json(api.perform(user, get("/api/v1/progress/weekly")
                        .param("week", today.minusWeeks(1).toString()))
                .andExpect(status().isOk())
                .andExpect(matchesContract()));
        assertThat(before.get("weekStart").asText()).isEqualTo(weekStart.minusWeeks(1).toString());
        assertThat(before.at("/current/sessions").asInt()).isEqualTo(1);
        assertThat(before.at("/previous/sessions").asInt()).isZero();
        assertThat(before.at("/previous/accuracy").isNull()).isTrue();
        assertThat(before.at("/categories/0/previous/level").isNull()).isTrue();

        api.perform(user, get("/api/v1/progress/weekly").param("week", today.plusDays(8).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("week"));
    }

    private void completeSession(double accuracy) throws Exception {
        JsonNode session = api.json(api.perform(user, post("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 10}")).andExpect(status().isCreated()));
        String id = session.get("id").asText();
        api.perform(user, post("/api/v1/sessions/{id}/start", id)).andExpect(status().isOk());
        for (JsonNode item : session.get("items")) {
            api.attempt(user, id, item.get("sessionItemId").asText(), accuracy, 400).andExpect(status().isCreated());
        }
        api.perform(user, post("/api/v1/sessions/{id}/complete", id)).andExpect(status().isOk());
    }
}
