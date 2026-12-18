package com.mentia.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.mentia.catalog.dto.VariantDefinition;
import com.mentia.support.IntegrationTest;

/** E2-24: N-Back del catálogo, con su escala para el usuario común y para el supervisado. */
class NBackAudienceIntegrationTest extends IntegrationTest {

    @Autowired
    CatalogService catalogService;

    @Autowired
    ExerciseRepository exercises;

    @Autowired
    VariantSelector selector;

    private UUID nBack() {
        return exercises.findByCode("N_BACK").orElseThrow().getId();
    }

    @Test
    void elUsuarioComunCreceEnCargaYVelocidad() {
        var start = catalogService.level(nBack(), 1, Audience.GENERAL);
        assertThat(start.params()).containsEntry("n", 2).containsEntry("stimulusMs", 2500)
                .containsEntry("matchBy", "item").containsEntry("help", false);
        assertThat(catalogService.level(nBack(), 5, Audience.GENERAL).params()).containsEntry("stimulusMs", 1800);
        assertThat(catalogService.level(nBack(), 6, Audience.GENERAL).params()).containsEntry("n", 3)
                .containsEntry("stimulusMs", 2500);
        var advanced = catalogService.level(nBack(), 13, Audience.GENERAL);
        assertThat(advanced.params()).containsEntry("n", 4).containsEntry("stimulusMs", 2200);
        assertThat(catalogService.level(nBack(), 100, Audience.GENERAL).params()).containsEntry("stimulusMs", 1200);
        assertThat(start.targetResponseMs()).isEqualTo(1500);
    }

    @Test
    void elSupervisadoCreceEnLaReglaSinApuro() {
        var start = catalogService.level(nBack(), 1, Audience.SUPERVISED);
        assertThat(start.params()).containsEntry("n", 1).containsEntry("stimulusMs", 4000)
                .containsEntry("matchBy", "item").containsEntry("help", false);
        assertThat(start.targetResponseMs()).isNull();
        assertThat(catalogService.level(nBack(), 6, Audience.SUPERVISED).params()).containsEntry("n", 1)
                .containsEntry("matchBy", "category").containsEntry("stimulusMs", 3500);
        assertThat(catalogService.level(nBack(), 13, Audience.SUPERVISED).params()).containsEntry("n", 2)
                .containsEntry("matchBy", "item").containsEntry("help", true).containsEntry("stimulusMs", 3500);
    }

    @Test
    @SuppressWarnings("unchecked")
    void cadaPublicoTieneSusVariantes() {
        List<VariantDefinition> supervised = catalogService.activeVariants(nBack(), Audience.SUPERVISED);
        assertThat(supervised).hasSizeGreaterThanOrEqualTo(2).allSatisfy(v -> {
            List<String> symbols = (List<String>) v.content().get("symbols");
            Map<String, String> categories = (Map<String, String>) v.content().get("categories");
            Map<String, String> names = (Map<String, String>) v.content().get("names");
            assertThat(categories.keySet()).containsExactlyInAnyOrderElementsOf(symbols);
            assertThat(names.keySet()).containsExactlyInAnyOrderElementsOf(symbols);
            // Para jugar por categoría hacen falta al menos dos categorías con al menos dos objetos.
            assertThat(categories.values().stream().distinct().count()).isGreaterThanOrEqualTo(2);
        });
        assertThat(catalogService.activeVariants(nBack(), Audience.GENERAL))
                .noneMatch(v -> v.audience() == Audience.SUPERVISED);
        for (int i = 0; i < 20; i++) {
            assertThat(selector.pick(UUID.randomUUID(), nBack(), 6, "DEFAULT", Audience.SUPERVISED).audience())
                    .isEqualTo(Audience.SUPERVISED);
        }
    }
}
