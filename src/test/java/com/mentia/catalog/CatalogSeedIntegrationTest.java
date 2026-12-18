package com.mentia.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.catalog.domain.Category;
import com.mentia.catalog.domain.Exercise;
import com.mentia.catalog.domain.ExerciseLevel;
import com.mentia.catalog.domain.ExerciseType;
import com.mentia.catalog.domain.Modality;
import com.mentia.catalog.dto.LevelDefinition;
import com.mentia.support.IntegrationTest;

@Transactional
class CatalogSeedIntegrationTest extends IntegrationTest {

    @Autowired
    CategoryRepository categories;

    @Autowired
    ExerciseRepository exercises;

    @Autowired
    ExerciseLevelRepository levels;

    @Autowired
    ExerciseLevelCurveRepository curves;

    @Autowired
    CatalogService catalogService;

    @Autowired
    JdbcTemplate jdbc;

    private static final java.util.Set<String> NEW_GAMES = java.util.Set.of("MEMORY_PAIRS", "SYMBOL_SEARCH",
            "SPEED_MATCH");

    @Test
    void siembraLasCategoriasConSuAlcance() {
        assertThat(categories.findAll())
                .extracting(Category::getCode, Category::isMvp, Category::isActive)
                .containsExactlyInAnyOrder(
                        tuple("ATENCION", true, true),
                        tuple("MEMORIA_VISUAL", true, true),
                        tuple("MEMORIA_TRABAJO", true, true),
                        tuple("MEMORIA_AUDITIVA", false, false));
    }

    @Test
    void siembraUnEjercicioPorMecanica() {
        List<Exercise> all = exercises.findAll();
        assertThat(all).extracting(Exercise::getType).containsExactlyInAnyOrder(ExerciseType.values());
        assertThat(all).allSatisfy(e -> assertThat(e.isPostMvp()).isFalse());

        Exercise auditory = exercises.findByCode("AUDITORY_SEQUENCE").orElseThrow();
        assertThat(auditory.isActive()).isFalse();
        assertThat(auditory.getModality()).isEqualTo(Modality.AUDITORY);
        assertThat(auditory.getCategory().getCode()).isEqualTo("MEMORIA_AUDITIVA");
    }

    @Test
    void filtraEjerciciosActivosPorCategoria() {
        assertThat(exercises.findActiveByCategoryCode("MEMORIA_TRABAJO"))
                .extracting(Exercise::getType)
                .containsExactlyInAnyOrder(ExerciseType.REVERSE_SEQUENCE, ExerciseType.N_BACK,
                        ExerciseType.SPEED_MATCH);
        assertThat(exercises.findActiveByCategoryCode("MEMORIA_AUDITIVA")).isEmpty();
    }

    @Test
    void ningunEjercicioActivoQuedaEnUnaCategoriaInactiva() {
        assertThat(exercises.findActiveWithInactiveCategory()).isEmpty();
    }

    @Test
    void unEjercicioActivoDeCategoriaInactivaNoSeDevuelve() {
        jdbc.update("UPDATE categories SET active = false WHERE code = 'ATENCION'");

        assertThat(exercises.findActiveByCategoryCode("ATENCION")).isEmpty();
        assertThat(exercises.findActiveWithInactiveCategory())
                .extracting(Exercise::getType)
                .containsExactlyInAnyOrder(ExerciseType.ODD_ONE_OUT, ExerciseType.STROOP,
                        ExerciseType.SYMBOL_SEARCH);
    }

    @Test
    void cadaEjercicioTieneNivelesDel1Al10ConParametros() {
        // Los juegos de E2-20 en adelante no tienen filas: sus niveles salen solo de la curva. El N-Back tampoco
        // desde E2-24, que cambió su escala.
        for (Exercise exercise : exercises.findAll()) {
            List<ExerciseLevel> exerciseLevels = levels.findByIdExerciseIdOrderByIdLevel(exercise.getId());
            if (NEW_GAMES.contains(exercise.getCode()) || exercise.getCode().equals("N_BACK")) {
                assertThat(exerciseLevels).isEmpty();
                assertThat(curves.findByExerciseIdAndAudience(exercise.getId(), "GENERAL")).as(exercise.getCode()).isPresent();
                continue;
            }
            assertThat(exerciseLevels).extracting(ExerciseLevel::getLevel)
                    .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
            assertThat(exerciseLevels).allSatisfy(level -> {
                assertThat(level.getParams()).isNotEmpty();
                assertThat(level.getEstimatedSeconds()).isPositive();
            });
        }
    }

    @Test
    void laDificultadCreceConElNivel() {
        Exercise reverse = exercises.findByCode("REVERSE_SEQUENCE").orElseThrow();
        List<ExerciseLevel> exerciseLevels = levels.findByIdExerciseIdOrderByIdLevel(reverse.getId());
        assertThat(exerciseLevels.get(0).getParams()).containsEntry("sequenceLength", 3);
        assertThat(exerciseLevels.get(9).getParams()).containsEntry("sequenceLength", 12);
    }

    @Test
    void laCurvaDeCadaEjercicioReproduceLosNiveles1A10() {
        for (Exercise exercise : exercises.findAll()) {
            LevelCurve curve = LevelCurve.from(curves.findByExerciseIdAndAudience(exercise.getId(), "GENERAL").orElseThrow().getCurve());
            for (ExerciseLevel row : levels.findByIdExerciseIdOrderByIdLevel(exercise.getId())) {
                LevelDefinition fromCurve = curve.at(row.getLevel());
                String where = exercise.getCode() + " nivel " + row.getLevel();
                assertThat(fromCurve.estimatedSeconds()).as(where).isEqualTo(row.getEstimatedSeconds());
                assertThat(fromCurve.targetResponseMs()).as(where).isEqualTo(row.getTargetResponseMs());
                assertThat(fromCurve.params().keySet()).as(where).isEqualTo(row.getParams().keySet());
                row.getParams().forEach((name, value) -> assertThat(
                        new BigDecimal(fromCurve.params().get(name).toString()))
                        .as(where + " " + name).isEqualByComparingTo(new BigDecimal(value.toString())));
            }
        }
    }

    @Test
    void sinTopeLosNivelesAltosSeCalculanConLaCurva() {
        Exercise reverse = exercises.findByCode("REVERSE_SEQUENCE").orElseThrow();
        Exercise oddOneOut = exercises.findByCode("ODD_ONE_OUT").orElseThrow();

        LevelDefinition level11 = catalogService.level(reverse.getId(), 11);
        LevelDefinition level60 = catalogService.level(reverse.getId(), 60);
        assertThat(level11.params()).containsEntry("sequenceLength", 13);
        // Al llegar a los límites de la curva, los parámetros quedan acotados.
        assertThat(level60.params()).containsEntry("sequenceLength", 14).containsEntry("itemDisplayMs", 400);
        assertThat(catalogService.level(oddOneOut.getId(), 60).targetResponseMs()).isEqualTo(1000);
    }

    @Test
    void soloLasMecanicasDeVelocidadTienenTiempoObjetivo() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT DISTINCT e.type FROM exercise_levels l JOIN exercises e ON e.id = l.exercise_id
                WHERE l.target_response_ms IS NOT NULL""");
        // El N-Back ya no tiene filas (E2-24): su tiempo objetivo sale de la curva general.
        assertThat(rows).extracting(r -> r.get("type"))
                .containsExactlyInAnyOrder("ODD_ONE_OUT", "STROOP");
        assertThat(jdbc.queryForList("""
                SELECT c.audience FROM exercise_level_curves c JOIN exercises e ON e.id = c.exercise_id
                WHERE e.code = 'N_BACK' AND c.curve -> 'targetResponseMs' IS NOT NULL"""))
                .extracting(r -> r.get("audience")).containsExactly("GENERAL");
    }
}
