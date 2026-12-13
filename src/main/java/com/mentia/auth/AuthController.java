package com.mentia.auth;

import com.mentia.auth.dto.LoginRequest;
import com.mentia.auth.dto.RecoveryCodeResponse;
import com.mentia.auth.dto.RecoveryResetRequest;
import com.mentia.auth.dto.RegenerateRecoveryRequest;
import com.mentia.auth.dto.RegisterRequest;
import com.mentia.auth.dto.RegisterResponse;
import com.mentia.auth.dto.SwitchProfileRequest;
import com.mentia.auth.dto.TokenResponse;
import com.mentia.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RecoveryService recoveryService;

    public AuthController(AuthService authService, RecoveryService recoveryService) {
        this.authService = authService;
        this.recoveryService = recoveryService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal AuthenticatedUser user) {
        authService.logout(user);
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@AuthenticationPrincipal AuthenticatedUser user) {
        return authService.refresh(user);
    }

    @PostMapping("/profiles/supervisor")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void enableSupervisorProfile(@AuthenticationPrincipal AuthenticatedUser user) {
        authService.enableSupervisorProfile(user);
    }

    @PostMapping("/switch-profile")
    public TokenResponse switchProfile(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody SwitchProfileRequest request) {
        return authService.switchProfile(user, request.profile());
    }

    @PostMapping("/recovery/reset")
    public RecoveryCodeResponse resetPassword(@Valid @RequestBody RecoveryResetRequest request) {
        return recoveryService.reset(request);
    }

    @PostMapping("/recovery/regenerate")
    public RecoveryCodeResponse regenerateRecoveryCode(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RegenerateRecoveryRequest request) {
        return recoveryService.regenerate(user.userId(), request.password());
    }
}
