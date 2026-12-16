package com.mentia.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.dto.SessionResultResponse;
import com.mentia.session.dto.SessionResultResponse.CategoryResult;
import com.mentia.session.dto.SessionResultResponse.Comparison;
import com.mentia.session.dto.SessionResultResponse.Feedback;
import com.mentia.session.dto.SessionResultResponse.FeedbackKind;
import com.mentia.session.dto.SessionResultResponse.FeedbackSource;

class FeedbackComposerTest {

    private static final Map<String, String> NAMES = Map.of("ATENCION", "Atención", "MEMORIA_VISUAL", "Memoria visual");

    private final FeedbackComposer composer = new FeedbackComposer(0.05);

    @Test
    void subirDeNivelVaPrimero() {
        Feedback feedback = composer.compose(result(SessionType.TRAINING, 0.8, 1,
                List.of(category("ATENCION", 4, 4, 1.0, 0.9), category("MEMORIA_VISUAL", 3, 4, 1.0, 1.0)),
                new Comparison(0.6, 0.2)), NAMES);
        assertThat(feedback).isEqualTo(new Feedback("Subiste al nivel 4 en memoria visual.", FeedbackKind.LEVEL_UP,
                FeedbackSource.RULES));
    }

    @Test
    void despuesRespondioMasRapido() {
        Feedback feedback = composer.compose(result(SessionType.TRAINING, 0.8, 1,
                List.of(category("ATENCION", 4, 4, 1.0, 0.9)), new Comparison(0.6, 0.2)), NAMES);
        assertThat(feedback.kind()).isEqualTo(FeedbackKind.FASTER);
        assertThat(feedback.text()).isEqualTo("Hoy respondiste más rápido en atención.");
    }

    @Test
    void despuesAcertoMasQueEnSuSesionAnterior() {
        assertThat(composer.compose(result(SessionType.TRAINING, 0.8, 1,
                List.of(category("ATENCION", 4, 4, 1.0, 1.0)), new Comparison(0.7, 0.1)), NAMES).kind())
                .isEqualTo(FeedbackKind.MORE_ACCURATE);
        // Por debajo del mínimo no alcanza.
        assertThat(composer.compose(result(SessionType.TRAINING, 0.8, 1,
                List.of(category("ATENCION", 4, 4, 1.0, 1.0)), new Comparison(0.78, 0.02)), NAMES).kind())
                .isEqualTo(FeedbackKind.STEADY);
    }

    @Test
    void sesionSinErroresYAjusteYCierreGenerico() {
        assertThat(composer.compose(result(SessionType.TRAINING, 1.0, 0,
                List.of(category("ATENCION", 4, 4, null, null)), null), NAMES).kind())
                .isEqualTo(FeedbackKind.PERFECT);
        Feedback adjusted = composer.compose(result(SessionType.TRAINING, 0.4, 3,
                List.of(category("ATENCION", 4, 3, 1.0, 1.1)), null), NAMES);
        assertThat(adjusted.kind()).isEqualTo(FeedbackKind.ADJUSTED);
        assertThat(adjusted.text()).isEqualTo("Ajustamos atención a un nivel más cómodo para la próxima.");
        assertThat(composer.compose(result(SessionType.TRAINING, 0.7, 1,
                List.of(category("ATENCION", 4, 4, 1.0, 1.0)), null), NAMES).kind())
                .isEqualTo(FeedbackKind.STEADY);
    }

    @Test
    void pasarElDesafioDeEtapaVaAntesQueSubirDeNivel() {
        CategoryResult passed = new CategoryResult("ATENCION", 2, 0.9, 1000, 10, 11, 100, 50, 1.0, 1.0,
                new SessionResultResponse.StageChallenge(1, true));
        Feedback feedback = composer.compose(result(SessionType.TRAINING, 0.9, 0, List.of(passed), null), NAMES);
        assertThat(feedback.kind()).isEqualTo(FeedbackKind.STAGE_PASSED);
        assertThat(feedback.text()).isEqualTo("Pasaste el desafío y cambiaste de etapa en atención.");

        CategoryResult failed = new CategoryResult("ATENCION", 2, 0.5, 1000, 10, 10, 100, 75, 1.0, 1.0,
                new SessionResultResponse.StageChallenge(1, false));
        assertThat(composer.compose(result(SessionType.TRAINING, 0.5, 1, List.of(failed), null), NAMES).kind())
                .isEqualTo(FeedbackKind.STEADY);
    }

    @Test
    void evaluacionYPruebaTienenSuPropioTexto() {
        assertThat(composer.compose(result(SessionType.INITIAL_ASSESSMENT, 0.7, 1,
                List.of(category("ATENCION", 3, 5, null, 1.0)), null), NAMES).kind())
                .isEqualTo(FeedbackKind.ASSESSMENT);
        assertThat(composer.compose(result(SessionType.TRIAL, 1.0, 0, List.of(), null), NAMES).kind())
                .isEqualTo(FeedbackKind.TRIAL);
    }

    private static CategoryResult category(String code, int before, int after, Double paceBefore, Double paceAfter) {
        return new CategoryResult(code, 2, 0.8, 1000, before, after, 50, 60, paceBefore, paceAfter, null);
    }

    private static SessionResultResponse result(SessionType type, double accuracy, int errors,
            List<CategoryResult> categories, Comparison comparison) {
        return new SessionResultResponse(UUID.randomUUID(), type, SessionStatus.COMPLETED, 6, 6, 6 - errors, errors,
                accuracy, 6000, categories, List.of(), List.of(), comparison, null, null);
    }
}
