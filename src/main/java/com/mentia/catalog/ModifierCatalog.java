package com.mentia.catalog;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.catalog.dto.ModifierDefinition;

/** Catálogo de modificadores de nivel (E2-11). Solo lectura. */
@Service
public class ModifierCatalog {

    private static final TypeReference<List<String>> LIST = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ModifierCatalog(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<ModifierDefinition> active() {
        return jdbc.query("""
                SELECT code, name, description, min_level, exercise_codes::text AS exercises, params::text AS params
                FROM modifiers WHERE active ORDER BY min_level, code""",
                (rs, i) -> new ModifierDefinition(rs.getString("code"), rs.getString("name"),
                        rs.getString("description"), rs.getInt("min_level"),
                        Set.copyOf(new LinkedHashSet<>(read(rs.getString("exercises"), LIST))),
                        Map.copyOf(read(rs.getString("params"), MAP))));
    }

    private <T> T read(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalStateException("Modificador con JSON inválido", e);
        }
    }
}
