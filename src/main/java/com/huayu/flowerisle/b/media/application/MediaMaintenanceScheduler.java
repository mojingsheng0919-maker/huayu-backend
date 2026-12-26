package com.huayu.flowerisle.b.media.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "flowerisle.media",
        name = "cleanup-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class MediaMaintenanceScheduler {

    private final MediaMaintenanceService maintenanceService;

    public MediaMaintenanceScheduler(MediaMaintenanceService maintenanceService) {
        this.maintenanceService = maintenanceService;
    }

    @Scheduled(cron = "${flowerisle.media.cleanup-cron:0 15 3 * * *}")
    public void queueStaleUploads() {
        maintenanceService.enqueueStaleUploads(200);
    }

    @Scheduled(cron = "${flowerisle.media.reconciliation-cron:0 30 4 * * *}")
    public void reconcile() {
        maintenanceService.reconcile();
    }
}

