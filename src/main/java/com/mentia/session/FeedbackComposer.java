package com.mentia.session;

import java.util.Locale;
import java.util.Map;

import com.mentia.session.domain.SessionType;
import com.mentia.session.dto.SessionResultResponse;
import com.mentia.session.dto.SessionResultResponse.CategoryResult;
import com.mentia.session.dto.SessionResultResponse.Feedback;
import com.mentia.session.dto.SessionResultResponse.FeedbackKind;
import com.mentia.session.dto.SessionResultResponse.FeedbackSource;

/**
 * Feedback de una línea con reglas (E2-17): elige el dato más destacado de la sesión, comparando solo con la misma
 * persona, y lo dice con un texto fijo. Es el respaldo de la IA y no decide nada del entrenamiento. Función pura.
 *
 * <p>Orden: pasó un desafío de etapa (E2-11), subió de nivel, respondió más rápido (bajó el ritmo), acertó más que en su sesión anterior, sesión sin
 * errores, se ajustó un área a un nivel más cómodo y, si no hay nada de eso, un cierre genérico.
 */
final class FeedbackComposer {

    private final double accuracyDeltaMin;

    FeedbackComposer(double accuracyDeltaMin) {
        this.accuracyDeltaMin = accuracyDeltaMin;
    }

    /** @param categoryNames nombre visible de cada área por código */
    Feedback compose(SessionResultResponse result, Map<String, String> categoryNames) {
        if (result.type() == SessionType.TRIAL) {
            return rules(FeedbackKind.TRIAL, "Ya lo probaste. Se desbloquea cuando subas de nivel en esa área.");
        }
        if (result.type() == SessionType.INITIAL_ASSESSMENT) {
            return rules(FeedbackKind.ASSESSMENT, "Listo, ya sabemos por dónde arrancar en cada área.");
        }
        for (CategoryResult category : result.categories()) {
            if (category.stageChallenge() != null && category.stageChallenge().passed()) {
                return rules(FeedbackKind.STAGE_PASSED, "Pasaste el desafío y cambiaste de etapa en "
                        + name(categoryNames, category.category()) + ".");
            }
        }
        for (CategoryResult category : result.categories()) {
            if (category.difficultyLevelAfter() > category.difficultyLevelBefore()) {
                return rules(FeedbackKind.LEVEL_UP, "Subiste al nivel " + category.difficultyLevelAfter() + " en "
                        + name(categoryNames, category.category()) + ".");
            }
        }
        for (CategoryResult category : result.categories()) {
            if (category.paceBefore() != null && category.paceAfter() != null
                    && category.paceAfter() < category.paceBefore()) {
                return rules(FeedbackKind.FASTER,
                        "Hoy respondiste más rápido en " + name(categoryNames, category.category()) + ".");
            }
        }
        if (result.comparison() != null && result.comparison().accuracyDelta() >= accuracyDeltaMin) {
            return rules(FeedbackKind.MORE_ACCURATE, "Acertaste más que en tu sesión anterior.");
        }
        if (result.itemsCompleted() > 0 && result.errorCount() == 0 && result.accuracy() >= 1.0) {
            return rules(FeedbackKind.PERFECT, "Sesión sin errores, muy bien.");
        }
        for (CategoryResult category : result.categories()) {
            if (category.difficultyLevelAfter() < category.difficultyLevelBefore()) {
                return rules(FeedbackKind.ADJUSTED, "Ajustamos " + name(categoryNames, category.category())
                        + " a un nivel más cómodo para la próxima.");
            }
        }
        return rules(FeedbackKind.STEADY, "Sesión completa. Seguí así.");
    }

    private static Feedback rules(FeedbackKind kind, String text) {
        return new Feedback(text, kind, FeedbackSource.RULES);
    }

    private static String name(Map<String, String> names, String code) {
        String name = names.getOrDefault(code, code);
        return name.isEmpty() ? name : name.substring(0, 1).toLowerCase(Locale.ROOT) + name.substring(1);
    }
}
