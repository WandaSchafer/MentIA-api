package com.mentia.session.dto;

import java.util.List;
import java.util.UUID;

import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;

/**
 * Schema {@code SessionResult} del contrato. La comparación es solo contra la sesión anterior del mismo usuario
 * y del mismo tipo, y habla de desempeño dentro de MentIA.
 */
public record SessionResultResponse(
        UUID sessionId,
        SessionType type,
        SessionStatus status,
        int itemsTotal,
        int itemsCompleted,
        int correctCount,
        int errorCount,
        double accuracy,
        long totalTimeMs,
        List<CategoryResult> categories,
        List<Adaptation> adaptations,
        List<GameResult> games,
        Comparison comparison,
        Rewards gamification,
        Feedback feedback) {

    public SessionResultResponse withGamification(Rewards rewards) {
        return new SessionResultResponse(sessionId, type, status, itemsTotal, itemsCompleted, correctCount, errorCount,
                accuracy, totalTimeMs, categories, adaptations, games, comparison, rewards, feedback);
    }

    public SessionResultResponse withFeedback(Feedback line) {
        return new SessionResultResponse(sessionId, type, status, itemsTotal, itemsCompleted, correctCount, errorCount,
                accuracy, totalTimeMs, categories, adaptations, games, comparison, gamification, line);
    }

    /**
     * {@code levelProgressBefore} y {@code levelProgressAfter}: puntos dentro del nivel (0 a 100) antes y después
     * de la sesión. En la evaluación inicial no hay "antes". {@code paceBefore} y {@code paceAfter}: ritmo de juego
     * del área antes y después de la sesión (E2-05); null en resultados guardados antes de que existiera el ritmo.
     * {@code stageChallenge}: resultado del desafío de etapa del área (E2-11), o null si la sesión no lo traía.
     */
    public record CategoryResult(
            String category,
            int itemsCompleted,
            double accuracy,
            Integer avgResponseTimeMs,
            int difficultyLevelBefore,
            int difficultyLevelAfter,
            Integer levelProgressBefore,
            Integer levelProgressAfter,
            Double paceBefore,
            Double paceAfter,
            StageChallenge stageChallenge) {
    }

    /**
     * Nivel real de cada juego de la sesión (E2-22): cada juego sube o baja solo con sus rondas, y el área toma el
     * más bajo de sus juegos. {@code levelProgressBefore}: null si el juego se jugó en otro nivel que el suyo (propuesta
     * del agente) o en la evaluación inicial. {@code stageChallenge}: si este juego traía el desafío de etapa.
     */
    public record GameResult(
            String exerciseCode,
            String category,
            int itemsCompleted,
            double accuracy,
            int difficultyLevelBefore,
            int difficultyLevelAfter,
            Integer levelProgressBefore,
            Integer levelProgressAfter,
            StageChallenge stageChallenge) {
    }

    /** {@code stage}: la etapa que se intentó cerrar. Si {@code passed}, el juego pasó a la etapa siguiente; el área pasa (con su insignia) cuando pasan todos sus juegos. */
    public record StageChallenge(int stage, boolean passed) {
    }

    public record Adaptation(String category, int from, int to, Direction direction) {

        public static Adaptation between(String category, int from, int to) {
            Direction direction = to > from ? Direction.UP : to < from ? Direction.DOWN : Direction.KEEP;
            return new Adaptation(category, from, to, direction);
        }
    }

    public enum Direction {
        UP,
        KEEP,
        DOWN
    }

    public record Comparison(double previousAccuracy, double accuracyDelta) {
    }

    public record Rewards(int xpEarned, int xpTotal, int level, boolean leveledUp,
            List<AchievementRef> unlockedAchievements) {
    }

    public record AchievementRef(String code, String name) {
    }

    /**
     * Feedback de una línea (E2-17), comparado solo con la misma persona. {@code kind} dice de qué habla y
     * {@code source} si el texto salió de la IA o de las reglas.
     */
    public record Feedback(String text, FeedbackKind kind, FeedbackSource source) {
    }

    public enum FeedbackKind {
        STAGE_PASSED,
        LEVEL_UP,
        FASTER,
        MORE_ACCURATE,
        PERFECT,
        ADJUSTED,
        STEADY,
        ASSESSMENT,
        TRIAL
    }

    public enum FeedbackSource {
        RULES,
        AI
    }
}
