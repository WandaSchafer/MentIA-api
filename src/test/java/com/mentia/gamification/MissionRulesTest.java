package com.mentia.gamification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

class MissionRulesTest {

    private static final MissionActivityQuery.Activity ACTIVITY = new MissionActivityQuery.Activity(4, 2, 1);

    @Test
    void calculaElAvanceDeCadaTipo() {
        assertThat(MissionRules.progress(Map.of("type", "sessions_completed", "min", 3), ACTIVITY, (c, a) -> 0))
                .isEqualTo(4);
        assertThat(MissionRules.progress(Map.of("type", "active_days", "min", 3), ACTIVITY, (c, a) -> 0))
                .isEqualTo(2);
        assertThat(MissionRules.progress(Map.of("type", "perfect_sessions", "min", 1), ACTIVITY, (c, a) -> 0))
                .isEqualTo(1);
        assertThat(MissionRules.progress(Map.of("type", "category_items", "category", "ATENCION", "min", 2,
                "minAccuracy", 0.9), ACTIVITY, (c, a) -> c.equals("ATENCION") && a == 0.9 ? 5 : 0)).isEqualTo(5);
        assertThat(MissionRules.progress(Map.of("type", "inventada", "min", 1), ACTIVITY, (c, a) -> 9)).isZero();
        assertThat(MissionRules.target(Map.of("type", "sessions_completed", "min", 3))).isEqualTo(3);
        assertThat(MissionRules.isKnown(Map.of("type", "inventada"))).isFalse();
    }
}
