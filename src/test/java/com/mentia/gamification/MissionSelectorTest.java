package com.mentia.gamification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class MissionSelectorTest {

    private static final List<MissionSelector.Candidate> CANDIDATES = List.of(
            new MissionSelector.Candidate("SESSIONS_3", "sessions_completed"),
            new MissionSelector.Candidate("SESSIONS_5", "sessions_completed"),
            new MissionSelector.Candidate("ACTIVE_DAYS_3", "active_days"),
            new MissionSelector.Candidate("PERFECT_1", "perfect_sessions"),
            new MissionSelector.Candidate("ATENCION_PERFECT_2", "category_items"),
            new MissionSelector.Candidate("MEMORIA_VISUAL_PERFECT_2", "category_items"));

    private static final Map<String, String> TYPES = Map.of("SESSIONS_3", "sessions_completed",
            "SESSIONS_5", "sessions_completed", "ACTIVE_DAYS_3", "active_days", "PERFECT_1", "perfect_sessions",
            "ATENCION_PERFECT_2", "category_items", "MEMORIA_VISUAL_PERFECT_2", "category_items");

    @Test
    void eligeTresDeTiposDistintosYSiempreLasMismasParaLaMismaSemana() {
        UUID user = UUID.randomUUID();
        LocalDate week = LocalDate.of(2026, 12, 7);
        List<String> picked = MissionSelector.pick(CANDIDATES, user, week, 3);
        assertThat(picked).hasSize(3).doesNotHaveDuplicates();
        Set<String> types = new HashSet<>();
        picked.forEach(code -> types.add(TYPES.get(code)));
        assertThat(types).hasSize(3);
        assertThat(MissionSelector.pick(CANDIDATES, user, week, 3)).isEqualTo(picked);
    }

    @Test
    void cambiaSegunLaSemana() {
        UUID user = UUID.randomUUID();
        Set<List<String>> distinct = new HashSet<>();
        for (int week = 0; week < 8; week++) {
            distinct.add(MissionSelector.pick(CANDIDATES, user, LocalDate.of(2026, 1, 5).plusWeeks(week), 3));
        }
        assertThat(distinct).hasSizeGreaterThan(1);
    }

    @Test
    void siPideMasQueTiposCompletaConLasQueSiguen() {
        assertThat(MissionSelector.pick(CANDIDATES, UUID.randomUUID(), LocalDate.of(2026, 12, 7), 6))
                .containsExactlyInAnyOrderElementsOf(TYPES.keySet());
    }
}
