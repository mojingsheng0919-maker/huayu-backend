package com.huayu.flowerisle.b.portal.controller;

import com.huayu.flowerisle.b.common.ApiResponse;
import com.huayu.flowerisle.b.portal.api.PortalModels.Home;
import com.huayu.flowerisle.b.portal.api.PortalModels.Results;
import com.huayu.flowerisle.b.portal.application.HomeService;
import com.huayu.flowerisle.b.portal.application.SearchService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1")
public class PublicPortalController {

    private final HomeService homeService;
    private final SearchService searchService;

    public PublicPortalController(HomeService homeService, SearchService searchService) {
        this.homeService = homeService;
        this.searchService = searchService;
    }

    /** M01。 */
    @GetMapping("/home")
    public ApiResponse<Home> home() {
        return ApiResponse.ok(homeService.home());
    }

    /** M06。 */
    @GetMapping("/search")
    public ApiResponse<Results> search(
            @RequestParam @NotBlank @Size(max = 80) String q,
            @RequestParam(required = false, defaultValue = "ALL") String type,
            @RequestParam(required = false, defaultValue = "1") @Min(1) int page,
            @RequestParam(required = false, defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(searchService.search(q, type, page, size));
    }
}

