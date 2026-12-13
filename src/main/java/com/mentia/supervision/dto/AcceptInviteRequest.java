package com.mentia.supervision.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AcceptInviteRequest(
        @NotBlank(message = "El código es obligatorio")
        @Size(max = 32, message = "El código no es válido")
        String code) {

    @Override
    public String toString() {
        return "AcceptInviteRequest[code=***]";
    }
}
