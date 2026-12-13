package com.mentia.supervision.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.mentia.gamification.dto.AchievementResponse;
import com.mentia.progress.dto.ProgressSummary;

/**
 * Lo que un supervisor ve de una persona que acompaña: su resumen de progreso (sesiones, días activos, racha, XP) y
 * sus logros. Es desempeño dentro de MentIA, comparado solo con la misma persona.
 */
public record SupervisedSummaryResponse(UUID linkId, String username, Instant since, ProgressSummary progress,
        List<AchievementResponse> achievements) {
}
