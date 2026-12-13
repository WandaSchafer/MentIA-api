package com.mentia.supervision.dto;

import java.time.Instant;

/** {@code code} se muestra una sola vez: el servidor solo guarda su hash. */
public record InviteResponse(String code, Instant expiresAt) {

    @Override
    public String toString() {
        return "InviteResponse[code=***, expiresAt=" + expiresAt + "]";
    }
}
