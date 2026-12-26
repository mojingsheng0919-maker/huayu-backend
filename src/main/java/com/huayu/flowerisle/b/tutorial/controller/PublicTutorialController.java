package com.huayu.flowerisle.b.tutorial.controller;

import com.huayu.flowerisle.b.common.ApiResponse;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.PublicSort;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialDetail;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.Tutorials;
import com.huayu.flowerisle.b.tutorial.application.TutorialQueryService;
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
@RequestMapping("/api/v1/templates")
public class PublicTutorialController {

    private final TutorialQueryService tutorialQueryService;

    public PublicTutorialController(TutorialQueryService tutorialQueryService) {
        this.tutorialQueryService = tutorialQueryService;
    }

    /** M04。 */
    @GetMapping
    public ApiResponse<Tutorials> list(
            @RequestParam(required = false, defaultValue = "1") @Min(1) int page,
            @RequestParam(required = false, defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) @Size(max = 80) String q,
            @RequestParam(required = false) @Min(1) @Max(5) Integer difficulty,
            @RequestParam(required = false) @Min(0) Integer maxMinutes,
            @RequestParam(required = false) @Size(max = 80) String material,
            @RequestParam(required = false) @Size(max = 40) String speciesId,
            @RequestParam(required = false, defaultValue = "LATEST") PublicSort sort) {
        return ApiResponse.ok(
                tutorialQueryService.listPublic(
                        q, difficulty, maxMinutes, material, speciesId, sort, page, size));
    }

    /** M05。 */
    @GetMapping("/{id}")
    public ApiResponse<TutorialDetail> detail(@PathVariable String id) {
        return ApiResponse.ok(tutorialQueryService.getPublic(id));
    }
}

