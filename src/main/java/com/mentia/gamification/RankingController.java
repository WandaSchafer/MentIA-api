package com.mentia.gamification;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.mentia.gamification.dto.GlobalRanking;
import com.mentia.gamification.dto.LeagueRanking;
import com.mentia.gamification.dto.RankingPreferences;
import com.mentia.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
public class RankingController {

    private final RankingService rankingService;
    private final LeagueService leagueService;

    public RankingController(RankingService rankingService, LeagueService leagueService) {
        this.rankingService = rankingService;
        this.leagueService = leagueService;
    }

    /** Grupo de liga de la semana (E2-10). */
    @GetMapping("/api/v1/rankings/league")
    public LeagueRanking league(@AuthenticationPrincipal AuthenticatedUser user) {
        return leagueService.league(user);
    }

    /** Ranking mundial de la semana (E2-10). */
    @GetMapping("/api/v1/rankings/global")
    public GlobalRanking global(@AuthenticationPrincipal AuthenticatedUser user) {
        return rankingService.global(user);
    }

    @GetMapping("/api/v1/rankings/preferences")
    public RankingPreferences preferences(@AuthenticationPrincipal AuthenticatedUser user) {
        return rankingService.preferences(user);
    }

    /** Aparecer o no en el ranking mundial y en las ligas. Se puede cambiar cuando quiera. */
    @PutMapping("/api/v1/rankings/preferences")
    public RankingPreferences updatePreferences(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RankingPreferences request) {
        return rankingService.updatePreferences(user, request);
    }
}
