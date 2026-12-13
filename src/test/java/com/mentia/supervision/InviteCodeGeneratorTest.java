package com.mentia.supervision;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class InviteCodeGeneratorTest {

    private final InviteCodeGenerator generator = new InviteCodeGenerator();

    @Test
    void generaDosGruposDeCincoSinSimbolosAmbiguos() {
        String code = generator.generate();

        assertThat(code).matches("[23456789A-HJ-NP-Z]{5}-[23456789A-HJ-NP-Z]{5}");
    }

    @Test
    void elHashIgnoraGuionesEspaciosYMayusculas() {
        assertThat(InviteCodeGenerator.hash("7kq2m x9ptd")).isEqualTo(InviteCodeGenerator.hash("7KQ2M-X9PTD"));
        assertThat(InviteCodeGenerator.hash("7KQ2M-X9PTD")).hasSize(64).isNotEqualTo(InviteCodeGenerator.hash("7KQ2M-X9PTE"));
    }

    @Test
    void noRepiteCodigos() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            codes.add(generator.generate());
        }
        assertThat(codes).hasSize(1000);
    }
}
