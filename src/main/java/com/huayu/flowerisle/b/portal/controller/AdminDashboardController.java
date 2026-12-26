package com.huayu.flowerisle.b.portal.controller;

import com.huayu.flowerisle.b.common.ApiResponse;
import com.huayu.flowerisle.b.portal.api.PortalModels.Dashboard;
import com.huayu.flowerisle.b.portal.application.DashboardService;
import com.huayu.flowerisle.b.security.ActorProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/dashboard")
public class AdminDashboardController {

    private final DashboardService dashboardService;
    private final ActorProvider actors;

    public AdminDashboardController(DashboardService dashboardService, ActorProvider actors) {
        this.dashboardService = dashboardService;
        this.actors = actors;
    }

    /** M19。 */
    @GetMapping
    @PreAuthorize("hasAnyRole('EDITOR','AUDITOR','ADMIN')")
    public ResponseEntity<ApiResponse<Dashboard>> dashboard() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(ApiResponse.ok(dashboardService.getDashboard(actors.current())));
    }
}

