package com.mentia.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.mentia.auth.domain.User;
import com.mentia.auth.dto.AccountType;
import com.mentia.auth.dto.LoginRequest;
import com.mentia.auth.dto.RegisterRequest;
import com.mentia.auth.dto.RegisterResponse;
import com.mentia.auth.dto.TokenResponse;
import com.mentia.common.error.ApiException;
import com.mentia.common.error.ErrorCode;
import com.mentia.profile.ProfileService;
import com.mentia.profile.domain.AgeRange;
import com.mentia.security.AuthenticatedUser;
import com.mentia.security.JwtService;
import com.mentia.security.SecurityProperties;
import com.mentia.security.TokenRevocationService;
import com.mentia.security.Role;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-10-20T12:00:00Z");
    private static final String PASSWORD = "una-clave-larga";
    private static final String RECOVERY_CODE = "7KQ2M-X9PTD-4HBWE-RC6ZN";

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProfileService profileService;

    @Mock
    private TokenRevocationService revocationService;

    @Mock
    private RecoveryService recoveryService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        jwtService = new JwtService(new SecurityProperties("s".repeat(40), Duration.ofHours(24)), clock);
        authService = new AuthService(userRepository, profileService, passwordEncoder, jwtService,
                revocationService, recoveryService, clock);
        lenient().when(recoveryService.newCode()).thenReturn(new RecoveryService.NewCode(RECOVERY_CODE, "hash-del-codigo"));
    }

    @Test
    void normalizaElUsernameAMinusculasYGuardaElHash() {
        UUID id = UUID.randomUUID();
        given(userRepository.saveAndFlush(any())).willAnswer(inv -> withId(inv.getArgument(0), id));

        RegisterResponse response = authService.register(
                new RegisterRequest("Lector.Nocturno", PASSWORD, AgeRange.FROM_25_TO_30));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).existsByUsername("lector.nocturno");
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("lector.nocturno");
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getPasswordHash())
                .isNotEqualTo(PASSWORD)
                .doesNotContain(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, saved.getValue().getPasswordHash())).isTrue();

        assertThat(response.userId()).isEqualTo(id);
        assertThat(response.recoveryCode()).as("se muestra una sola vez").isEqualTo(RECOVERY_CODE);
        assertThat(saved.getValue().getRecoveryCodeHash()).as("se guarda solo el hash").isEqualTo("hash-del-codigo");
    }

    @Test
    void elTokenLlevaLaVersionVigenteDelUsuario() {
        User user = existingUser("lector");
        given(revocationService.currentVersion(user.getId())).willReturn(2);

        TokenResponse response = authService.login(new LoginRequest("lector", PASSWORD));

        assertThat(jwtService.parse(response.accessToken())).get()
                .extracting(AuthenticatedUser::tokenVersion).isEqualTo(2);
    }

    @Test
    void creaElPerfilDeEntrenamientoConElRangoEtario() {
        UUID id = UUID.randomUUID();
        given(userRepository.saveAndFlush(any())).willAnswer(inv -> withId(inv.getArgument(0), id));

        authService.register(new RegisterRequest("usuario", PASSWORD, AgeRange.FROM_31_TO_40));

        verify(profileService).createInitialProfile(id, AgeRange.FROM_31_TO_40);
    }

    @Test
    void usernameExistenteSinDistinguirMayusculasDevuelveUsernameTaken() {
        given(userRepository.existsByUsername("repetido")).willReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("REPETIDO", PASSWORD, AgeRange.FROM_18_TO_24)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.USERNAME_TAKEN);
        verify(userRepository, never()).saveAndFlush(any());
        verify(profileService, never()).createInitialProfile(any(), any());
    }

    @Test
    void registroConcurrenteDelMismoUsernameDevuelveUsernameTaken() {
        given(userRepository.saveAndFlush(any())).willThrow(new DataIntegrityViolationException("uk_users_username"));

        assertThatThrownBy(() -> authService.register(new RegisterRequest("usuario", PASSWORD, AgeRange.FROM_41)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.USERNAME_TAKEN);
        verify(profileService, never()).createInitialProfile(any(), any());
    }

    @Test
    void loginEmiteUnTokenDelUsuario() {
        User user = existingUser("lector");

        TokenResponse response = authService.login(new LoginRequest("LECTOR", PASSWORD));

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(Duration.ofHours(24).toSeconds());
        Optional<AuthenticatedUser> parsed = jwtService.parse(response.accessToken());
        assertThat(parsed).get().extracting(AuthenticatedUser::userId).isEqualTo(user.getId());
    }

    @Test
    void contrasenaIncorrectaYUsuarioInexistenteDanElMismoError() {
        existingUser("lector");
        given(userRepository.findByUsername("nadie")).willReturn(Optional.empty());

        ApiException wrongPassword = loginFails(new LoginRequest("lector", "otra-clave-larga"));
        ApiException unknownUser = loginFails(new LoginRequest("nadie", PASSWORD));

        assertThat(wrongPassword.getCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        assertThat(unknownUser.getCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        assertThat(wrongPassword.getStatus()).isEqualTo(unknownUser.getStatus());
        assertThat(wrongPassword.getMessage()).isEqualTo(unknownUser.getMessage());
    }

    @Test
    void logoutRevocaElJtiHastaQueVence() {
        AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), "jti-1", NOW, NOW.plusSeconds(3600), 0, Role.USER);

        authService.logout(user);

        verify(revocationService).revoke("jti-1", NOW.plusSeconds(3600));
    }

    private ApiException loginFails(LoginRequest request) {
        try {
            authService.login(request);
        } catch (ApiException e) {
            return e;
        }
        throw new AssertionError("Se esperaba ApiException");
    }

    @Test
    void renovarMantieneUsuarioYVersionRotaElTokenYRevocaElAnterior() {
        User user = withId(new User("lector", "hash", "recovery-hash", NOW), UUID.randomUUID());
        given(userRepository.findById(user.getId())).willReturn(Optional.of(user));
        AuthenticatedUser previous = new AuthenticatedUser(user.getId(), "anterior", NOW.minusSeconds(3600),
                NOW.plusSeconds(3600), 3, Role.USER);

        TokenResponse response = authService.refresh(previous);

        AuthenticatedUser renewed = jwtService.parse(response.accessToken()).orElseThrow();
        assertThat(renewed.userId()).isEqualTo(user.getId());
        assertThat(renewed.tokenVersion()).isEqualTo(3);
        assertThat(renewed.jti()).isNotEqualTo("anterior");
        assertThat(renewed.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        verify(revocationService).revoke(previous.jti(), previous.expiresAt());
    }

    @Test
    void renovarNoAceptaUnaSesionRevocada() {
        AuthenticatedUser previous = new AuthenticatedUser(UUID.randomUUID(), "revocado", NOW,
                NOW.plusSeconds(3600), 0, Role.USER);
        given(revocationService.isRevoked(previous)).willReturn(true);
        assertThatThrownBy(() -> authService.refresh(previous)).isInstanceOf(ApiException.class);
        verify(revocationService, never()).revoke(any(), any());
    }

    @Test
    void registraUnaCuentaSupervisadaCuandoSeLaPide() {
        UUID id = UUID.randomUUID();
        given(userRepository.saveAndFlush(any())).willAnswer(inv -> withId(inv.getArgument(0), id));

        authService.register(new RegisterRequest("acompanado", PASSWORD, AgeRange.FROM_41, AccountType.SUPERVISED));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(Role.SUPERVISED);
        assertThat(saved.getValue().availableProfiles()).containsExactly(Role.SUPERVISED);
    }

    @Test
    void loginArrancaConElTipoDeCuentaYListaLosPerfiles() {
        User user = existingUser("lector");
        user.enableSupervisor();

        TokenResponse response = authService.login(new LoginRequest("lector", PASSWORD));

        assertThat(response.role()).isEqualTo(Role.USER);
        assertThat(response.profiles()).containsExactly(Role.USER, Role.SUPERVISOR);
        assertThat(jwtService.parse(response.accessToken()).orElseThrow().role()).isEqualTo(Role.USER);
    }

    @Test
    void cambiarAlPerfilSupervisorEmiteOtroTokenYRevocaElAnterior() {
        User user = withId(new User("lector", "hash", "recovery-hash", NOW), UUID.randomUUID());
        user.enableSupervisor();
        given(userRepository.findById(user.getId())).willReturn(Optional.of(user));
        AuthenticatedUser current = new AuthenticatedUser(user.getId(), "actual", NOW, NOW.plusSeconds(3600), 2,
                Role.USER);

        TokenResponse response = authService.switchProfile(current, Role.SUPERVISOR);

        AuthenticatedUser switched = jwtService.parse(response.accessToken()).orElseThrow();
        assertThat(switched.role()).isEqualTo(Role.SUPERVISOR);
        assertThat(switched.tokenVersion()).isEqualTo(2);
        assertThat(response.role()).isEqualTo(Role.SUPERVISOR);
        verify(revocationService).revoke("actual", NOW.plusSeconds(3600));
    }

    @Test
    void noSePuedeCambiarAUnPerfilQueLaCuentaNoTiene() {
        User user = withId(new User("lector", "hash", "recovery-hash", NOW), UUID.randomUUID());
        given(userRepository.findById(user.getId())).willReturn(Optional.of(user));
        AuthenticatedUser current = new AuthenticatedUser(user.getId(), "actual", NOW, NOW.plusSeconds(3600), 0,
                Role.USER);

        for (Role profile : new Role[] {Role.SUPERVISOR, Role.ADMIN, Role.SUPERVISED}) {
            assertThatThrownBy(() -> authService.switchProfile(current, profile))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PROFILE_NOT_AVAILABLE));
        }
        verify(revocationService, never()).revoke(any(), any());
    }

    @Test
    void unaCuentaSupervisadaNoPuedeActivarElPerfilSupervisor() {
        User user = withId(new User("acompanado", "hash", "recovery-hash", NOW, Role.SUPERVISED),
                UUID.randomUUID());
        given(userRepository.findById(user.getId())).willReturn(Optional.of(user));
        AuthenticatedUser current = new AuthenticatedUser(user.getId(), "actual", NOW, NOW.plusSeconds(3600), 0,
                Role.SUPERVISED);

        assertThatThrownBy(() -> authService.enableSupervisorProfile(current))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.PROFILE_NOT_AVAILABLE));
        assertThat(user.isSupervisorEnabled()).isFalse();
    }

    @Test
    void renovarConservaElPerfilActivo() {
        User user = withId(new User("lector", "hash", "recovery-hash", NOW), UUID.randomUUID());
        user.enableSupervisor();
        given(userRepository.findById(user.getId())).willReturn(Optional.of(user));
        AuthenticatedUser previous = new AuthenticatedUser(user.getId(), "anterior", NOW, NOW.plusSeconds(3600), 0,
                Role.SUPERVISOR);

        TokenResponse response = authService.refresh(previous);

        assertThat(jwtService.parse(response.accessToken()).orElseThrow().role()).isEqualTo(Role.SUPERVISOR);
    }

    private User existingUser(String username) {
        User user = withId(new User(username, passwordEncoder.encode(PASSWORD), "hash-del-codigo", NOW),
                UUID.randomUUID());
        given(userRepository.findByUsername(username)).willReturn(Optional.of(user));
        return user;
    }

    private static User withId(User user, UUID id) {
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
