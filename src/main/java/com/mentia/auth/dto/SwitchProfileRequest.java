package com.mentia.auth.dto;

import com.mentia.security.Role;
import jakarta.validation.constraints.NotNull;

public record SwitchProfileRequest(
        @NotNull(message = "El perfil es obligatorio")
        Role profile) {
}
