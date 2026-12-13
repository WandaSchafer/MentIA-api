package com.mentia.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.common.error.ErrorCode;
import com.mentia.common.error.ProblemDetails;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * API stateless con JWT. Los endpoints públicos son los marcados con {@code security: []} en openapi.yaml.
 */
@Configuration
public class SecurityConfig {

    private static final String[] TRAINING_ROLES = java.util.Arrays.stream(Role.values())
            .filter(Role::trains).map(Role::name).toArray(String[]::new);

    private final ObjectMapper objectMapper;

    public SecurityConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
            TokenRevocationService revocationService) throws Exception {
        return http
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, revocationService),
                        UsernamePasswordAuthenticationFilter.class)
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/login",
                                "/api/v1/auth/recovery/reset").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Sesión y cambio de perfil: cualquier perfil autenticado.
                        .requestMatchers("/api/v1/auth/**").authenticated()
                        .requestMatchers("/api/v1/admin/**").hasRole(Role.ADMIN.name())
                        // Herramientas de debug.
                        .requestMatchers(HttpMethod.POST, "/api/v1/assessment/skip").hasRole(Role.ADMIN.name())
                        // Vínculo supervisor y supervisado (E2-03). El servicio vuelve a chequear el perfil.
                        .requestMatchers(HttpMethod.POST, "/api/v1/supervision/invites").hasRole(Role.SUPERVISED.name())
                        .requestMatchers(HttpMethod.GET, "/api/v1/supervision/supervisors")
                                .hasRole(Role.SUPERVISED.name())
                        .requestMatchers(HttpMethod.POST, "/api/v1/supervision/links").hasRole(Role.SUPERVISOR.name())
                        .requestMatchers(HttpMethod.GET, "/api/v1/supervision/supervised",
                                "/api/v1/supervision/supervised/*/summary")
                                .hasRole(Role.SUPERVISOR.name())
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/supervision/links/*")
                                .hasAnyRole(Role.SUPERVISOR.name(), Role.SUPERVISED.name())
                        .requestMatchers("/api/v1/supervision/**").denyAll()
                        // Todo lo demás es entrenamiento: el perfil supervisor no entra (regla 6 de CLAUDE.md).
                        .anyRequest().hasAnyRole(TRAINING_ROLES))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) -> writeProblem(response,
                                ProblemDetails.of(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED,
                                        "Necesitás iniciar sesión para acceder a este recurso.")))
                        .accessDeniedHandler((request, response, ex) -> writeProblem(response,
                                ProblemDetails.of(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN,
                                        "No tenés acceso a este recurso con el perfil actual."))))
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private void writeProblem(HttpServletResponse response, ProblemDetail problem) throws IOException {
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
