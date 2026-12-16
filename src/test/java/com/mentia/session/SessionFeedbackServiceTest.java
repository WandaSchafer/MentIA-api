package com.mentia.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import com.mentia.ai.AiPurpose;
import com.mentia.ai.AiRequest;
import com.mentia.ai.AiResponse;
import com.mentia.ai.AiUnavailableException;
import com.mentia.ai.GuardedAiService;
import com.mentia.catalog.CatalogService;
import com.mentia.catalog.dto.CategoryResponse;
import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.dto.SessionResultResponse;
import com.mentia.session.dto.SessionResultResponse.CategoryResult;
import com.mentia.session.dto.SessionResultResponse.Feedback;
import com.mentia.session.dto.SessionResultResponse.FeedbackSource;

class SessionFeedbackServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final SessionResultResponse LEVEL_UP = new SessionResultResponse(UUID.randomUUID(),
            SessionType.TRAINING, SessionStatus.COMPLETED, 6, 6, 5, 1, 0.8, 6000,
            List.of(new CategoryResult("ATENCION", 6, 0.8, 900, 3, 4, 90, 10, 1.0, 1.0, null)), List.of(), List.of(), null, null, null);

    private final GuardedAiService ai = mock(GuardedAiService.class);
    private final CatalogService catalog = mock(CatalogService.class);

    @Test
    void usaElTextoDeLaIaSiPasaLosChequeos() {
        given(ai.generate(eq(AiPurpose.USER_FEEDBACK), any(AiRequest.class), eq(USER)))
                .willReturn(new AiResponse("\"¡Llegaste al nivel 4 en atención!\"", 50, 12));
        Feedback feedback = service(true, Duration.ofSeconds(2)).feedback(USER, LEVEL_UP);
        assertThat(feedback.source()).isEqualTo(FeedbackSource.AI);
        assertThat(feedback.text()).isEqualTo("¡Llegaste al nivel 4 en atención!");
    }

    @Test
    void vuelveALasReglasSiLaIaFallaOInventaDatos() {
        given(ai.generate(eq(AiPurpose.USER_FEEDBACK), any(AiRequest.class), eq(USER)))
                .willThrow(new AiUnavailableException(AiUnavailableException.Reason.DISABLED, "off"));
        assertThat(service(true, Duration.ofSeconds(2)).feedback(USER, LEVEL_UP))
                .isEqualTo(new Feedback("Subiste al nivel 4 en atención.", SessionResultResponse.FeedbackKind.LEVEL_UP,
                        FeedbackSource.RULES));

        given(ai.generate(eq(AiPurpose.USER_FEEDBACK), any(AiRequest.class), eq(USER)))
                .willReturn(new AiResponse("Subiste 3 niveles en atención.", 50, 12));
        assertThat(service(true, Duration.ofSeconds(2)).feedback(USER, LEVEL_UP).source())
                .isEqualTo(FeedbackSource.RULES);
    }

    @Test
    void vuelveALasReglasSiLaIaTarda() {
        given(ai.generate(eq(AiPurpose.USER_FEEDBACK), any(AiRequest.class), eq(USER))).willAnswer(invocation -> {
            Thread.sleep(2000);
            return new AiResponse("Llegaste al nivel 4 en atención.", 50, 12);
        });
        assertThat(service(true, Duration.ofMillis(100)).feedback(USER, LEVEL_UP).source())
                .isEqualTo(FeedbackSource.RULES);
    }

    @Test
    void conLaIaApagadaEnFeedbackNoLaLlama() {
        assertThat(service(false, Duration.ofSeconds(2)).feedback(USER, LEVEL_UP).source())
                .isEqualTo(FeedbackSource.RULES);
        verify(ai, never()).generate(any(), any(), any());
    }

    @Test
    void rechazaTerminosClinicosLineasLargasYVariasLineas() {
        String rules = "Subiste al nivel 4 en atención.";
        assertThat(SessionFeedbackService.acceptable("Tu capacidad de atención mejoró.", rules, 140)).isFalse();
        assertThat(SessionFeedbackService.acceptable("Mejor que el promedio de otras personas.", rules, 140)).isFalse();
        assertThat(SessionFeedbackService.acceptable("Sin ningún DÉFICIT.", rules, 140)).isFalse();
        assertThat(SessionFeedbackService.acceptable("Bien.\nSeguí así.", rules, 140)).isFalse();
        assertThat(SessionFeedbackService.acceptable("a".repeat(141), rules, 140)).isFalse();
        assertThat(SessionFeedbackService.acceptable("", rules, 140)).isFalse();
        assertThat(SessionFeedbackService.acceptable("Nivel 4 en atención, bien ahí.", rules, 140)).isTrue();
    }

    @SuppressWarnings("unchecked")
    private SessionFeedbackService service(boolean useAi, Duration timeout) {
        given(catalog.activeCategories()).willReturn(List.of(new CategoryResponse("ATENCION", "Atención", "", true)));
        ObjectProvider<GuardedAiService> provider = mock(ObjectProvider.class);
        given(provider.getIfAvailable()).willReturn(ai);
        SessionProperties properties = new SessionProperties(Duration.ofHours(12),
                new SessionProperties.Feedback(useAi, timeout, 140, 120, 0.05));
        return new SessionFeedbackService(properties, catalog, provider);
    }
}
