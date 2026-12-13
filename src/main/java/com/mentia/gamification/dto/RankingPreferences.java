package com.mentia.gamification.dto;

import jakarta.validation.constraints.NotNull;

/** Schema {@code RankingPreferences} del contrato (E2-10): si aparece en el ranking mundial y en las ligas. */
public record RankingPreferences(@NotNull(message = "Indicá si aparecés en el ranking mundial") Boolean global,
        @NotNull(message = "Indicá si aparecés en las ligas") Boolean leagues) {
}
