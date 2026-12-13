package com.mentia.auth.dto;

import com.mentia.security.Role;

/**
 * Tipo de cuenta que se puede elegir al registrarse. {@code ADMIN} nunca se elige: se asigna a mano en la base.
 * El perfil supervisor no es un tipo de cuenta: se activa después desde una cuenta {@code USER}.
 */
public enum AccountType {
    USER(Role.USER),
    SUPERVISED(Role.SUPERVISED);

    private final Role role;

    AccountType(Role role) {
        this.role = role;
    }

    public Role role() {
        return role;
    }
}
