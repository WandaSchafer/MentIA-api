package com.mentia.gamification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.mentia.gamification.LeagueStandings.Member;
import com.mentia.gamification.LeagueStandings.Zone;

class LeagueStandingsTest {

    private static List<Member> members(int... xp) {
        return java.util.Arrays.stream(xp).mapToObj(x -> new Member(UUID.randomUUID(), x, x > 0 ? 1 : 0)).toList();
    }

    @Test
    void subeElVeintePorCientoDeArribaYBajaElDeAbajo() {
        List<LeagueStandings.Standing> standings = LeagueStandings.compute(
                members(300, 200, 150, 120, 100, 90, 80, 50, 20, 10), 3, 6, 0.2, 0.2);
        assertThat(standings).extracting(LeagueStandings.Standing::zone).containsExactly(
                Zone.PROMOTE, Zone.PROMOTE, Zone.STAY, Zone.STAY, Zone.STAY, Zone.STAY, Zone.STAY, Zone.STAY,
                Zone.DEMOTE, Zone.DEMOTE);
        assertThat(standings.get(0).position()).isEqualTo(1);
    }

    @Test
    void sinXpNoSubeYEnLosExtremosNoSeSaleDeLaEscala() {
        assertThat(LeagueStandings.compute(members(0, 0, 0, 0, 0), 2, 6, 0.2, 0.2))
                .extracting(LeagueStandings.Standing::zone)
                .containsExactly(Zone.STAY, Zone.STAY, Zone.STAY, Zone.STAY, Zone.DEMOTE);
        assertThat(LeagueStandings.compute(members(100, 50, 40, 30, 0), 1, 6, 0.2, 0.2))
                .extracting(LeagueStandings.Standing::zone)
                .containsExactly(Zone.PROMOTE, Zone.STAY, Zone.STAY, Zone.STAY, Zone.STAY);
        assertThat(LeagueStandings.compute(members(100, 50, 40, 30, 0), 6, 6, 0.2, 0.2))
                .extracting(LeagueStandings.Standing::zone)
                .containsExactly(Zone.STAY, Zone.STAY, Zone.STAY, Zone.STAY, Zone.DEMOTE);
    }

    @Test
    void enUnGrupoDeDosNadieSubeNiBaja() {
        assertThat(LeagueStandings.compute(members(100, 0), 3, 6, 0.2, 0.2))
                .extracting(LeagueStandings.Standing::zone).containsOnly(Zone.STAY);
        assertThat(LeagueStandings.nextTier(Zone.PROMOTE, 3)).isEqualTo(4);
        assertThat(LeagueStandings.nextTier(Zone.DEMOTE, 3)).isEqualTo(2);
    }
}
