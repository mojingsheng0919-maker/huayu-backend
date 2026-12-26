package com.huayu.flowerisle.b.species.controller;

import com.huayu.flowerisle.b.common.ApiResponse;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerDetail;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Flowers;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Sort;
import com.huayu.flowerisle.b.species.application.SpeciesService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/species")
public class PublicSpeciesController {

    private final SpeciesService speciesService;

    public PublicSpeciesController(SpeciesService speciesService) {
        this.speciesService = speciesService;
    }

    /** M02。 */
    @GetMapping
    public ApiResponse<Flowers> list(
            @RequestParam(required = false, defaultValue = "1") @Min(1) int page,
            @RequestParam(required = false, defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) @Size(max = 80) String q,
            @RequestParam(required = false) @Size(max = 120) String season,
            @RequestParam(required = false) @Size(max = 120) String family,
            @RequestParam(required = false) @Size(max = 120) String genus,
            @RequestParam(required = false) @Min(1) @Max(5) Integer difficulty,
            @RequestParam(required = false) @Size(max = 300) String light,
            @RequestParam(required = false) String petSafety,
            @RequestParam(required = false, defaultValue = "LATEST") Sort sort) {
        return ApiResponse.ok(
                speciesService.listPublic(
                        q, season, family, genus, difficulty, light, petSafety, sort, page, size));
    }

    /** M03。 */
    @GetMapping("/{slug}")
    public ApiResponse<FlowerDetail> detail(@PathVariable String slug) {
        return ApiResponse.ok(speciesService.getPublic(slug));
    }
}

