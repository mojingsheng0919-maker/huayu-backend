package com.huayu.flowerisle.b.media.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "flowerisle.media",
        name = "worker-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class MediaJobScheduler {

    private final MediaJobRunner runner;

    public MediaJobScheduler(MediaJobRunner runner) {
        this.runner = runner;
    }

    @Scheduled(fixedDelayString = "${flowerisle.media.worker-interval-ms:2000}")
    public void poll() {
        runner.runOnce();
    }
}

