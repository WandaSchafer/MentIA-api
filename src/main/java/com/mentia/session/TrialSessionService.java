package com.mentia.session;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.auth.AuthService;
import com.mentia.catalog.Audience;
import com.mentia.catalog.CatalogService;
import com.mentia.catalog.VariantSelector;
import com.mentia.catalog.dto.ExerciseDefinition;
import com.mentia.catalog.dto.LevelDefinition;
import com.mentia.engine.PaceScaler;
import com.mentia.performance.PaceService;
import com.mentia.profile.ProfileService;
import com.mentia.session.domain.PlannedItem;
import com.mentia.session.domain.SessionType;
import com.mentia.session.dto.SessionResponse;

/**
 * Sesiones para probar una vez un juego bloqueado (E2-06): un solo ítem, en el nivel en el que el juego se desbloquea
 * y con el ritmo del área. Al cerrarla no se mueven el nivel, el ritmo, la XP ni la racha. Quién puede probar qué lo
 * decide gamificación; este servicio solo arma la sesión.
 */
@Service
public class TrialSessionService {

    private final SessionService sessionService;
    private final SessionRepository repository;
    private final CatalogService catalogService;
    private final VariantSelector variantSelector;
    private final PaceService paceService;
    private final RandomGenerator random;
    private final ProfileService profileService;
    private final AuthService authService;

    public TrialSessionService(SessionService sessionService, SessionRepository repository,
            CatalogService catalogService, VariantSelector variantSelector, PaceService paceService,
            RandomGenerator random, ProfileService profileService, AuthService authService) {
        this.profileService = profileService;
        this.authService = authService;
        this.sessionService = sessionService;
        this.repository = repository;
        this.catalogService = catalogService;
        this.variantSelector = variantSelector;
        this.paceService = paceService;
        this.random = random;
    }

    /** Si ya completó la prueba de ese juego. Abandonarla no cuenta. */
    @Transactional(readOnly = true)
    public boolean hasCompletedTrial(UUID userId, UUID exerciseId) {
        return repository.existsCompletedWithExercise(userId, SessionType.TRIAL, exerciseId);
    }

    /**
     * Si hay una prueba abierta de ese mismo juego la devuelve para retomarla; una prueba abierta de otro juego se
     * abandona.
     */
    @Transactional
    public Started start(UUID userId, ExerciseDefinition exercise, int level) {
        Optional<SessionResponse> open = sessionService.resumable(userId, SessionType.TRIAL);
        if (open.isPresent()) {
            if (open.get().items().stream().allMatch(i -> i.exerciseCode().equals(exercise.code()))) {
                return new Started(open.get(), false);
            }
            sessionService.abandonOpen(userId, SessionType.TRIAL);
        }
        double pace = paceService.multiplier(paceService.multipliers(userId), exercise.categoryId());
        Audience audience = Audience.of(authService.isSupervised(userId));
        LevelDefinition definition = PaceScaler.apply(catalogService.level(exercise.id(), level, audience), pace);
        UUID variantId = variantSelector.pick(userId, exercise.id(), level,
                profileService.colorPreferences(userId).paletteCode(), audience).id();
        PlannedItem item = new PlannedItem(exercise.id(), variantId, exercise.categoryId(), level, random.nextLong(),
                definition.params(), definition.estimatedSeconds(), definition.targetResponseMs());
        int minutes = Math.max(1, (int) Math.ceil(definition.estimatedSeconds() / 60.0));
        SessionResponse session = sessionService.create(userId, SessionType.TRIAL, minutes, List.of(item),
                RationaleBuilder.trial(exercise.categoryCode(), exercise.name(), level));
        return new Started(session, true);
    }

    /** {@code created = false} cuando se devuelve una prueba abierta para retomarla. */
    public record Started(SessionResponse session, boolean created) {
    }
}
