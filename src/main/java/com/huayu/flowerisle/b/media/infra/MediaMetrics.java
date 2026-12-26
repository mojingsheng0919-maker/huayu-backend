package com.huayu.flowerisle.b.media.infra;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class MediaMetrics {

    private final MeterRegistry registry;

    public MediaMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void policyIssued(String purpose) {
        registry.counter("huayu.media.upload.policy.issued", "purpose", purpose).increment();
    }

    public void confirmSucceeded(String purpose) {
        registry.counter("huayu.media.upload.confirm", "purpose", purpose, "outcome", "accepted")
                .increment();
    }

    public void confirmRejected(String purpose) {
        registry.counter("huayu.media.upload.confirm", "purpose", purpose, "outcome", "rejected")
                .increment();
    }

    public void confirmRetryable(String purpose) {
        registry.counter("huayu.media.upload.confirm", "purpose", purpose, "outcome", "retryable")
                .increment();
    }

    public void processingFinished(String outcome, Duration elapsed) {
        Timer.builder("huayu.media.processing.duration")
                .tag("outcome", outcome)
                .publishPercentileHistogram()
                .register(registry)
                .record(elapsed);
    }

    public void cleanupFailure() {
        registry.counter("huayu.media.cleanup.failures").increment();
    }

    public void jobDead(String jobType) {
        registry.counter("huayu.media.job.dead", "jobType", jobType).increment();
    }

    public void degraded(String reason) {
        registry.counter("huayu.portal.degraded", "reason", reason).increment();
    }

    public Counter counter(String name, String... tags) {
        return registry.counter(name, tags);
    }
}

