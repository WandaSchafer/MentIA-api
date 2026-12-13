package com.mentia.catalog;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mentia.catalog.dto.CategoryResponse;
import com.mentia.catalog.dto.StageResponse;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    private final CatalogService catalogService;
    private final StageService stageService;

    public CatalogController(CatalogService catalogService, StageService stageService) {
        this.catalogService = catalogService;
        this.stageService = stageService;
    }

    @GetMapping("/categories")
    public List<CategoryResponse> categories() {
        return catalogService.activeCategories();
    }

    /** Etapas con nombre (E2-04), para mostrar el camino de niveles. */
    @GetMapping("/stages")
    public List<StageResponse> stages() {
        return stageService.stages();
    }
}
