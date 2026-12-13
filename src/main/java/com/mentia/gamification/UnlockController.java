package com.mentia.gamification;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mentia.gamification.dto.UnlocksResponse;
import com.mentia.security.AuthenticatedUser;

@RestController
public class UnlockController {

    private final UnlockService unlockService;

    public UnlockController(UnlockService unlockService) {
        this.unlockService = unlockService;
    }

    @GetMapping("/api/v1/unlocks")
    public UnlocksResponse unlocks(@AuthenticationPrincipal AuthenticatedUser user) {
        return unlockService.overview(user.userId());
    }
}
