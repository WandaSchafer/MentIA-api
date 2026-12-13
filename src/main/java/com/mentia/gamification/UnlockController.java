package com.mentia.gamification;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mentia.gamification.dto.UnlocksResponse;
import com.mentia.security.AuthenticatedUser;
import com.mentia.session.TrialSessionService;
import com.mentia.session.dto.SessionResponse;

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

    /** 201 si se creó la prueba; 200 si había una abierta del mismo juego y se retoma. */
    @PostMapping("/api/v1/unlocks/{exerciseCode}/trial")
    public ResponseEntity<SessionResponse> trial(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String exerciseCode) {
        TrialSessionService.Started started = unlockService.startTrial(user.userId(), exerciseCode);
        return ResponseEntity.status(started.created() ? HttpStatus.CREATED : HttpStatus.OK).body(started.session());
    }
}
