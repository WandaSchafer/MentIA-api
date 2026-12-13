package com.mentia.common;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Chequeo de textos que vienen de la IA (feedback E2-17, motivo del agente E2-07): nada clínico ni comparaciones con
 * otras personas (reglas 2 y 5 del CLAUDE.md).
 */
public final class SafeText {

    /**
     * Raíces de términos clínicos o de comparación que un texto de la IA no puede traer. Se comparan sin tildes y en
     * minúscula; van como raíces para que este archivo no use los términos prohibidos.
     */
    public static final List<String> FORBIDDEN = List.of("diagnos", "defici", "capacidad", "cognitiv", "deterior",
            "trastorno", "paciente", "terapia", "tratamiento", "otras personas", "otros usuarios", "promedio",
            "percentil", "ranking");

    private SafeText() {
    }

    public static boolean hasForbidden(String text) {
        String lower = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        return FORBIDDEN.stream().anyMatch(lower::contains);
    }

    /** Una sola línea, no vacía, de hasta {@code maxChars}, sin términos prohibidos. */
    public static boolean isSafeLine(String text, int maxChars) {
        return text != null && !text.isBlank() && text.length() <= maxChars && !text.contains("\n")
                && !text.contains("\r") && !hasForbidden(text);
    }
}
