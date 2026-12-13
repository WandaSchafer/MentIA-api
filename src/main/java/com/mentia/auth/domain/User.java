package com.mentia.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.mentia.security.Role;

/**
 * Usuario seudonimizado: no tiene nombre real, email ni ningún otro dato personal.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "username", nullable = false, unique = true, length = 30)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "recovery_code_hash")
    private String recoveryCodeHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "recovery_failed_attempts", nullable = false)
    private int recoveryFailedAttempts;

    @Column(name = "recovery_locked_until")
    private Instant recoveryLockedUntil;

    // Tipo de cuenta: USER o SUPERVISED al registrarse; ADMIN se asigna a mano en la base (ver README).
    // Nunca SUPERVISOR: ese es un perfil que se activa con supervisorEnabled.
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role = Role.USER;

    @Column(name = "supervisor_enabled", nullable = false)
    private boolean supervisorEnabled;

    protected User() {
    }

    public User(String username, String passwordHash, String recoveryCodeHash, Instant createdAt) {
        this(username, passwordHash, recoveryCodeHash, createdAt, Role.USER);
    }

    public User(String username, String passwordHash, String recoveryCodeHash, Instant createdAt, Role role) {
        if (role != Role.USER && role != Role.SUPERVISED) {
            throw new IllegalArgumentException("Al registrarse solo se crean cuentas USER o SUPERVISED");
        }
        this.username = username;
        this.passwordHash = passwordHash;
        this.recoveryCodeHash = recoveryCodeHash;
        this.createdAt = createdAt;
        this.role = role;
    }

    /** Tipo de cuenta. Es también el perfil con el que arranca cada login. */
    public Role getRole() {
        return role;
    }

    public boolean isSupervisorEnabled() {
        return supervisorEnabled;
    }

    /** Solo una cuenta USER o ADMIN puede sumar el perfil supervisor. */
    public boolean canEnableSupervisor() {
        return role == Role.USER || role == Role.ADMIN;
    }

    public void enableSupervisor() {
        if (!canEnableSupervisor()) {
            throw new IllegalStateException("Una cuenta " + role + " no puede activar el perfil supervisor");
        }
        supervisorEnabled = true;
    }

    /** Perfiles a los que puede cambiar la cuenta, empezando por su tipo de cuenta. */
    public List<Role> availableProfiles() {
        return supervisorEnabled ? List.of(role, Role.SUPERVISOR) : List.of(role);
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void changeRecoveryCode(String recoveryCodeHash) {
        this.recoveryCodeHash = recoveryCodeHash;
    }

    public boolean isRecoveryLocked(Instant now) {
        return recoveryLockedUntil != null && now.isBefore(recoveryLockedUntil);
    }

    /** Al llegar a {@code maxAttempts} fallidos seguidos, bloquea la recuperación durante {@code lockout}. */
    public void registerFailedRecovery(Instant now, int maxAttempts, Duration lockout) {
        recoveryFailedAttempts++;
        if (recoveryFailedAttempts >= maxAttempts) {
            recoveryLockedUntil = now.plus(lockout);
            recoveryFailedAttempts = 0;
        }
    }

    public void clearFailedRecoveries() {
        recoveryFailedAttempts = 0;
        recoveryLockedUntil = null;
    }

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRecoveryCodeHash() {
        return recoveryCodeHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
