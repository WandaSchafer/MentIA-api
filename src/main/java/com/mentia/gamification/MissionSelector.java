package com.mentia.gamification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Elige las misiones de una semana (E2-09). El orden sale de un hash de la persona, la semana y el código: cambia
 * cada semana, es distinto para cada persona y siempre da lo mismo para el mismo par. Primero toma como máximo una
 * misión por tipo de condición, y si no alcanza completa con las que siguen. Función pura.
 */
final class MissionSelector {

    private MissionSelector() {
    }

    record Candidate(String code, String type) {
    }

    static List<String> pick(List<Candidate> candidates, UUID userId, LocalDate weekStart, int count) {
        List<Candidate> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.comparingInt((Candidate c) -> (userId + "|" + weekStart + "|" + c.code()).hashCode())
                .thenComparing(Candidate::code));
        List<String> picked = new ArrayList<>();
        Set<String> types = new HashSet<>();
        for (Candidate candidate : ordered) {
            if (picked.size() < count && types.add(candidate.type())) {
                picked.add(candidate.code());
            }
        }
        for (Candidate candidate : ordered) {
            if (picked.size() < count && !picked.contains(candidate.code())) {
                picked.add(candidate.code());
            }
        }
        return picked;
    }
}
