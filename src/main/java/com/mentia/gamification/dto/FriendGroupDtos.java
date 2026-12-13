package com.mentia.gamification.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** DTOs de los grupos con meta común (E2-18). */
public final class FriendGroupDtos {

    private FriendGroupDtos() {
    }

    /** Schema {@code CreateGroupRequest}: nombre del grupo y meta de sesiones por semana entre todos. */
    public record CreateGroupRequest(
            @NotBlank(message = "Ponele un nombre al grupo")
            @Size(min = 3, max = 40, message = "El nombre va de 3 a 40 caracteres") String name,
            @NotNull(message = "Elegí la meta de la semana")
            @Min(value = 1, message = "La meta es de al menos 1 sesión")
            @Max(value = 500, message = "La meta es de hasta 500 sesiones") Integer weeklyGoal) {
    }

    /** Schema {@code JoinGroupRequest}. */
    public record JoinGroupRequest(@NotBlank(message = "Ingresá el código del grupo") String code) {
    }

    /** Schema {@code GroupInvite}: el código se muestra una sola vez. */
    public record GroupInvite(UUID groupId, String code) {
    }

    /** Schema {@code GroupSummary}. */
    public record GroupSummary(UUID id, String name, int members, boolean owner, WeeklyGoal weeklyGoal) {
    }

    /** Meta común de la semana: sesiones completadas entre todos. */
    public record WeeklyGoal(int target, int progress, boolean met) {
    }

    /** Schema {@code GroupDetail}: la meta y el ranking del grupo, que siempre se ve. */
    public record GroupDetail(UUID id, String name, boolean owner, LocalDate weekStart, LocalDate weekEnd,
            WeeklyGoal weeklyGoal, List<Member> ranking) {
    }

    public record Member(int position, String username, int xp, int sessions, boolean me) {
    }
}
