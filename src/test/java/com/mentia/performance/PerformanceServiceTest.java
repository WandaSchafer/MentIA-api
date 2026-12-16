package com.mentia.performance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.mentia.auth.AuthService;
import com.mentia.catalog.CatalogService;
import com.mentia.catalog.StageService;
import com.mentia.catalog.dto.CategoryRef;
import com.mentia.catalog.dto.StageResponse;
import com.mentia.engine.AdaptationProperties;
import com.mentia.engine.EngineProperties;
import com.mentia.engine.PaceCalibrator;
import com.mentia.engine.PaceProperties;
import com.mentia.engine.StageChallengeProperties;
import com.mentia.engine.StageChallengeRules;
import com.mentia.performance.AssessmentProperties.Threshold;
import com.mentia.performance.domain.PerformanceProfile;
import com.mentia.performance.dto.CategoryOutcome;
import com.mentia.performance.dto.PerformanceProfileResponse;

@ExtendWith(MockitoExtension.class)
class PerformanceServiceTest {

    private static final PaceProperties PACE = new PaceProperties(1.0, 0.5, 3.0,
            new PaceProperties.Calibration(2, 1.0, 0.10, 0.5, 0.2, 0.8));

    private static final Instant BEFORE = Instant.parse("2026-11-01T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-03T10:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final UUID ATTENTION = UUID.randomUUID();
    private static final UUID VISUAL = UUID.randomUUID();
    private static final EngineProperties ENGINE = new EngineProperties(3, 1, 10, 0.3, 10);
    private static final AdaptationProperties ADAPTATION = new AdaptationProperties(0.85, 0.60, 1.25,
            new AdaptationProperties.LevelProgress(50, 25, 10, 25));

    @Mock
    PerformanceRepository repository;

    @Mock
    CatalogService catalogService;

    @Mock
    PaceProfileRepository paceRepository;

    @Mock
    StageService stageService;

    @Mock
    StageBadgeStore badgeStore;

    @Mock
    AuthService authService;

    @Mock
    GameLevelStore gameLevelStore;

    PerformanceService service;

    @BeforeEach
    void setUp() {
        InitialLevelPolicy policy = new InitialLevelPolicy(
                new AssessmentProperties(2, List.of(new Threshold(0.0, 1))), ENGINE);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new PerformanceService(repository, policy, catalogService, ENGINE, ADAPTATION, clock,
                new PaceService(paceRepository, PACE, new PaceCalibrator(PACE), clock), stageService,
                badgeStore, new StageChallengeRules(new StageChallengeProperties(true, 0.8, 75), ENGINE, ADAPTATION),
                authService, gameLevelStore);
    }

    @Test
    void elScoreSeActualizaConMediaMovilYElNivelYElProgresoSonLosDecididos() {
        PerformanceProfile profile = new PerformanceProfile(USER, ATTENTION, 60.0, 3, 50, 6, BEFORE);
        given(repository.findById(new PerformanceProfile.Key(USER, ATTENTION))).willReturn(Optional.of(profile));

        service.recordSession(USER, Map.of(ATTENTION, new CategoryOutcome(List.of(1.0, 0.8), 4, 50)));

        // 60 × 0.7 + 90 × 0.3 = 69
        assertThat(profile.getScore()).isCloseTo(69.0, within(1e-9));
        assertThat(profile.getLevel()).isEqualTo(4);
        assertThat(profile.getLevelProgress()).isEqualTo(50);
        assertThat(profile.getSamples()).isEqualTo(8);
        assertThat(profile.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void elNivelSeAcotaAlRangoConfigurado() {
        PerformanceProfile profile = new PerformanceProfile(USER, ATTENTION, 90.0, 10, 100, 6, BEFORE);
        given(repository.findById(new PerformanceProfile.Key(USER, ATTENTION))).willReturn(Optional.of(profile));

        service.recordSession(USER, Map.of(ATTENTION, new CategoryOutcome(List.of(1.0), 11, 100)));

        assertThat(profile.getLevel()).isEqualTo(10);
    }

    @Test
    void unaCategoriaSinIntentosNoCambia() {
        service.recordSession(USER, Map.of(ATTENTION, new CategoryOutcome(List.of(), 4, 50)));

        verify(repository, never()).findById(any());
        verify(repository, never()).save(any());
    }

    @Test
    void unaCategoriaSinPerfilArrancaConElScoreDeLaSesion() {
        given(repository.findById(new PerformanceProfile.Key(USER, VISUAL))).willReturn(Optional.empty());

        service.recordSession(USER, Map.of(VISUAL, new CategoryOutcome(List.of(0.5), 3, 25)));

        ArgumentCaptor<PerformanceProfile> saved = ArgumentCaptor.forClass(PerformanceProfile.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getScore()).isEqualTo(50.0);
        assertThat(saved.getValue().getLevel()).isEqualTo(3);
        assertThat(saved.getValue().getLevelProgress()).isEqualTo(25);
        assertThat(saved.getValue().getSamples()).isEqualTo(1);
    }

    @Test
    void elPerfilSeDevuelveEnElOrdenDeLasCategoriasYRedondeado() {
        given(repository.findByIdUserId(USER)).willReturn(List.of(
                new PerformanceProfile(USER, VISUAL, 72.3456, 4, 80, 2, BEFORE),
                new PerformanceProfile(USER, ATTENTION, 55.0, 3, 20, 2, BEFORE)));
        given(catalogService.activeCategoryRefs()).willReturn(List.of(
                new CategoryRef(ATTENTION, "ATENCION"), new CategoryRef(VISUAL, "MEMORIA_VISUAL"),
                new CategoryRef(UUID.randomUUID(), "MEMORIA_TRABAJO")));
        given(stageService.resolver()).willReturn(level -> new StageResponse(1, "Orilla", "orilla", 1, 10));
        given(badgeStore.byCategory(USER)).willReturn(Map.of(VISUAL, List.of(1)));

        PerformanceProfileResponse response = service.profile(USER);

        assertThat(response.categories()).containsExactly(
                new PerformanceProfileResponse.Entry("ATENCION", 55.0, 3, 1, "Orilla", "orilla", 20, 1.0, BEFORE, false, List.of()),
                new PerformanceProfileResponse.Entry("MEMORIA_VISUAL", 72.3, 4, 1, "Orilla", "orilla", 80, 1.0, BEFORE, false, List.of(1)));
    }
}
