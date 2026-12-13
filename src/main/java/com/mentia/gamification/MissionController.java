package com.mentia.gamification;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mentia.gamification.dto.WeeklyMissions;
import com.mentia.security.AuthenticatedUser;

@RestController
public class MissionController {

    private final MissionService missionService;

    public MissionController(MissionService missionService) {
        this.missionService = missionService;
    }

    /** Misiones de esta semana (E2-09). */
    @GetMapping("/api/v1/missions")
    public WeeklyMissions missions(@AuthenticationPrincipal AuthenticatedUser user) {
        return missionService.current(user.userId());
    }
}
