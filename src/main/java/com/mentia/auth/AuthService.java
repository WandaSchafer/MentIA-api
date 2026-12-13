package com.mentia.auth;

import com.mentia.auth.domain.User;
import com.mentia.auth.dto.LoginRequest;
import com.mentia.auth.dto.RegisterRequest;
import com.mentia.auth.dto.RegisterResponse;
import com.mentia.auth.dto.TokenResponse;
import com.mentia.common.error.ApiException;
import com.mentia.common.error.ErrorCode;
import com.mentia.profile.ProfileService;
import com.mentia.security.AuthenticatedUser;
import com.mentia.security.JwtService;
import com.mentia.security.Role;
import com.mentia.security.TokenRevocationService;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String USERNAME_TAKEN_DETAIL = "Ese nombre de usuario ya está en uso. Probá con otro.";
    private static final String INVALID_CREDENTIALS_DETAIL = "El nombre de usuario o la contraseña no son correctos.";

    private final UserRepository userRepository;
    private final ProfileService profileService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenRevocationService revocationService;
    private final RecoveryService recoveryService;
    private final Clock clock;

    // Hash contra el que se compara cuando el username no existe, para que la respuesta tarde lo mismo
    // y no se pueda averiguar qué usernames están registrados.
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository, ProfileService profileService,
                       PasswordEncoder passwordEncoder, JwtService jwtService,
                       TokenRevocationService revocationService, RecoveryService recoveryService, Clock clock) {
        this.userRepository = userRepository;
        this.profileService = profileService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.revocationService = revocationService;
        this.recoveryService = recoveryService;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String username = normalizeUsername(request.username());
        if (userRepository.existsByUsername(username)) {
            throw usernameTaken();
        }

        RecoveryService.NewCode recoveryCode = recoveryService.newCode();
        User user;
        try {
            user = userRepository.saveAndFlush(new User(username, passwordEncoder.encode(request.password()),
                    recoveryCode.hash(), Instant.now(clock), request.accountTypeOrDefault().role()));
        } catch (DataIntegrityViolationException e) {
            // Dos registros simultáneos con el mismo username: gana el primero en llegar a la base.
            throw usernameTaken();
        }

        profileService.createInitialProfile(user.getId(), request.ageRange());
        return new RegisterResponse(user.getId(), recoveryCode.plain());
    }

    /** Mismo error y mismo costo exista o no el username. */
    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        Optional<User> user = userRepository.findByUsername(normalizeUsername(request.username()));
        String hash = user.map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (user.isEmpty() || !passwordMatches) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_CREDENTIALS, INVALID_CREDENTIALS_DETAIL);
        }
        // Cada login arranca con el perfil del tipo de cuenta; para supervisar se cambia de perfil.
        User found = user.get();
        return issue(found, revocationService.currentVersion(found.getId()), found.getRole());
    }

    /** Para herramientas de admin que eligen a una cuenta por su alias. Devuelve solo el id interno. */
    @Transactional(readOnly = true)
    public Optional<UUID> findUserId(String username) {
        return userRepository.findByUsername(normalizeUsername(username.trim())).map(User::getId);
    }

    /** Alias de varias cuentas, para mostrar a la otra persona de un vínculo. Ids inexistentes se omiten. */
    @Transactional(readOnly = true)
    public Map<UUID, String> findUsernames(Collection<UUID> ids) {
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getUsername));
    }

    /** Si la cuenta es de una persona supervisada (E2-11: sin modificadores; E2-07: perfil cuidadoso). */
    @Transactional(readOnly = true)
    public boolean isSupervised(UUID userId) {
        return userRepository.findById(userId).map(u -> u.getRole() == Role.SUPERVISED).orElse(false);
    }

    /** Alias de las cuentas de usuario común entre esos ids, para el ranking (E2-10). Supervisados y admins no entran. */
    @Transactional(readOnly = true)
    public Map<UUID, String> findCommonUsernames(Collection<UUID> ids) {
        return userRepository.findAllById(ids).stream()
                .filter(u -> u.getRole() == Role.USER)
                .collect(Collectors.toMap(User::getId, User::getUsername));
    }

    public void logout(AuthenticatedUser user) {
        revocationService.revoke(user.jti(), user.expiresAt());
    }

    /** Renueva solo una sesión vigente. Conserva su versión y revoca el token anterior. */
    @Transactional
    public TokenResponse refresh(AuthenticatedUser principal) {
        if (revocationService.isRevoked(principal)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "La sesión ya no está vigente.");
        }
        User user = currentUser(principal);
        // Conserva el perfil activo si la cuenta todavía lo tiene; si no, vuelve al tipo de cuenta.
        Role profile = user.availableProfiles().contains(principal.role()) ? principal.role() : user.getRole();
        // No elevar a la versión actual: un reset concurrente debe invalidar también este token nuevo.
        TokenResponse response = issue(user, principal.tokenVersion(), profile);
        revocationService.revoke(principal.jti(), principal.expiresAt());
        return response;
    }

    /** Suma el perfil supervisor a la cuenta. Es idempotente y no cambia el perfil activo. */
    @Transactional
    public void enableSupervisorProfile(AuthenticatedUser principal) {
        User user = currentUser(principal);
        if (!user.canEnableSupervisor()) {
            throw profileNotAvailable();
        }
        user.enableSupervisor();
    }

    /**
     * Emite un token con otro perfil de la misma cuenta y revoca el actual, para que cada perfil use solo sus
     * funciones. Pedir el perfil que ya está activo también renueva el token.
     */
    @Transactional
    public TokenResponse switchProfile(AuthenticatedUser principal, Role profile) {
        if (revocationService.isRevoked(principal)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "La sesión ya no está vigente.");
        }
        User user = currentUser(principal);
        if (!user.availableProfiles().contains(profile)) {
            throw profileNotAvailable();
        }
        TokenResponse response = issue(user, principal.tokenVersion(), profile);
        revocationService.revoke(principal.jti(), principal.expiresAt());
        return response;
    }

    private User currentUser(AuthenticatedUser principal) {
        return userRepository.findById(principal.userId()).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "La sesión ya no está vigente."));
    }

    private TokenResponse issue(User user, int tokenVersion, Role profile) {
        JwtService.IssuedToken token = jwtService.issue(user.getId(), tokenVersion, profile);
        return TokenResponse.bearer(token.token(), token.expiresInSeconds(), profile, user.availableProfiles());
    }

    private static ApiException profileNotAvailable() {
        return new ApiException(HttpStatus.FORBIDDEN, ErrorCode.PROFILE_NOT_AVAILABLE,
                "Tu cuenta no tiene ese perfil.");
    }

    private static ApiException usernameTaken() {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.USERNAME_TAKEN, USERNAME_TAKEN_DETAIL);
    }

    static String normalizeUsername(String username) {
        return username.toLowerCase(Locale.ROOT);
    }
}
