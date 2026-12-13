package com.mentia.auth.dto;

import com.mentia.security.Role;
import java.util.List;

/**
 * {@code expiresIn} en segundos hasta el vencimiento. {@code role} es el perfil activo del token y {@code profiles}
 * los perfiles a los que la cuenta puede cambiar, para que el front muestre el selector. Los permisos igual los
 * controla el servidor.
 */
public record TokenResponse(String accessToken, String tokenType, long expiresIn, Role role, List<Role> profiles) {

    public TokenResponse {
        profiles = List.copyOf(profiles);
    }

    public static TokenResponse bearer(String accessToken, long expiresIn, Role role, List<Role> profiles) {
        return new TokenResponse(accessToken, "Bearer", expiresIn, role, profiles);
    }
}
