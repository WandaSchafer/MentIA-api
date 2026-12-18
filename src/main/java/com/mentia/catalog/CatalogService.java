package com.mentia.catalog;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.catalog.domain.Category;
import com.mentia.catalog.domain.Exercise;
import com.mentia.catalog.domain.ExerciseLevel;
import com.mentia.catalog.dto.CategoryRef;
import com.mentia.catalog.dto.CategoryResponse;
import com.mentia.catalog.dto.ExerciseDefinition;
import com.mentia.catalog.dto.LevelDefinition;
import com.mentia.catalog.dto.VariantDefinition;

/**
 * Consultas del catálogo para el resto de los módulos. Solo expone categorías y ejercicios activos.
 */
@Service
@Transactional(readOnly = true)
public class CatalogService {

    private static final Logger log = LoggerFactory.getLogger(CatalogService.class);

    private final CategoryRepository categoryRepository;
    private final ExerciseRepository exerciseRepository;
    private final ExerciseVariantRepository variantRepository;
    private final ExerciseLevelRepository levelRepository;
    private final ExerciseLevelCurveRepository curveRepository;

    public CatalogService(CategoryRepository categoryRepository, ExerciseRepository exerciseRepository,
            ExerciseVariantRepository variantRepository, ExerciseLevelRepository levelRepository,
            ExerciseLevelCurveRepository curveRepository) {
        this.categoryRepository = categoryRepository;
        this.exerciseRepository = exerciseRepository;
        this.variantRepository = variantRepository;
        this.levelRepository = levelRepository;
        this.curveRepository = curveRepository;
    }

    public List<CategoryResponse> activeCategories() {
        return categoryRepository.findByActiveTrueOrderByMvpDescNameAsc().stream()
                .map(CategoryResponse::from)
                .toList();
    }

    public Set<String> activeCategoryCodes() {
        return activeCategories().stream()
                .map(CategoryResponse::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public List<ExerciseDefinition> activeExercises(String categoryCode) {
        return exerciseRepository.findActiveByCategoryCode(categoryCode).stream()
                .map(ExerciseDefinition::from)
                .toList();
    }

    public List<VariantDefinition> activeVariants(UUID exerciseId) {
        return variantRepository.findByExerciseIdAndActiveTrueOrderByVariantKey(exerciseId).stream()
                .map(VariantDefinition::from)
                .toList();
    }

    /**
     * Variantes activas para un público (E2-23). Si el juego tiene variantes propias de ese público, solo esas (el
     * supervisado juega con objetos cotidianos en vez de símbolos abstractos); si no, las que no tienen público. Si
     * tampoco hay, todas, antes que dejar a la persona sin juego.
     */
    public List<VariantDefinition> activeVariants(UUID exerciseId, Audience audience) {
        List<VariantDefinition> all = activeVariants(exerciseId);
        List<VariantDefinition> own = all.stream().filter(v -> v.audience() == audience).toList();
        if (!own.isEmpty()) {
            return own;
        }
        List<VariantDefinition> shared = all.stream().filter(v -> v.audience() == null).toList();
        return shared.isEmpty() ? all : shared;
    }

    /** Categorías activas del MVP, en el mismo orden que {@link #activeCategories()}. */
    public List<CategoryRef> activeMvpCategories() {
        return categoryRepository.findByActiveTrueOrderByMvpDescNameAsc().stream()
                .filter(Category::isMvp)
                .map(CategoryRef::from)
                .toList();
    }

    /** Todas las categorías activas, en el mismo orden que {@link #activeCategories()}. */
    public List<CategoryRef> activeCategoryRefs() {
        return categoryRepository.findByActiveTrueOrderByMvpDescNameAsc().stream()
                .map(CategoryRef::from)
                .toList();
    }

    /**
     * Las búsquedas por id no filtran por {@code active}: una sesión vieja puede referenciar contenido que
     * después se desactivó, y tiene que poder mostrarse igual.
     */
    public ExerciseDefinition exercise(UUID exerciseId) {
        return exerciseRepository.findById(exerciseId).map(ExerciseDefinition::from)
                .orElseThrow(() -> new IllegalStateException("Ejercicio inexistente: " + exerciseId));
    }

    public VariantDefinition variant(UUID variantId) {
        return variantRepository.findById(variantId).map(VariantDefinition::from)
                .orElseThrow(() -> new IllegalStateException("Variante inexistente: " + variantId));
    }

    public String categoryCode(UUID categoryId) {
        return categoryRepository.findById(categoryId).map(Category::getCode)
                .orElseThrow(() -> new IllegalStateException("Categoría inexistente: " + categoryId));
    }

    /** Parámetros de un ejercicio en un nivel para el público general. */
    public LevelDefinition level(UUID exerciseId, int level) {
        return level(exerciseId, level, Audience.GENERAL);
    }

    /**
     * Parámetros de un ejercicio en un nivel, sin tope (E2-04), para un público (E2-23). Si el juego tiene curva
     * propia para ese público, se usa esa. Si no, como siempre: una fila de {@code exercise_levels} manda sobre la
     * curva general, así un nivel se puede ajustar a mano; si no hay fila, se calcula con la curva general.
     */
    public LevelDefinition level(UUID exerciseId, int level, Audience audience) {
        if (audience != Audience.GENERAL) {
            var own = curveRepository.findByExerciseIdAndAudience(exerciseId, audience.name());
            if (own.isPresent()) {
                return LevelCurve.from(own.get().getCurve()).at(level);
            }
        }
        if (level >= 1 && level <= Short.MAX_VALUE) {
            var row = levelRepository.findById(new ExerciseLevel.Key(exerciseId, (short) level));
            if (row.isPresent()) {
                return LevelDefinition.from(row.get());
            }
        }
        return curveRepository.findByExerciseIdAndAudience(exerciseId, Audience.GENERAL.name())
                .map(curve -> LevelCurve.from(curve.getCurve()).at(level))
                .orElseThrow(() -> new IllegalStateException(
                        "El ejercicio " + exerciseId + " no tiene definido el nivel " + level + " ni una curva"));
    }

    /**
     * Los ejercicios activos de una categoría inactiva no se usan (las consultas los filtran),
     * pero conviene enterarse: suele ser un error en una migración de contenido.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warnAboutInconsistentExercises() {
        List<String> inconsistent = exerciseRepository.findActiveWithInactiveCategory().stream()
                .map(Exercise::getCode)
                .toList();
        if (!inconsistent.isEmpty()) {
            log.warn("Ejercicios activos con categoría inactiva (no se van a usar): {}", inconsistent);
        }
    }
}
