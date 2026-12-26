package com.huayu.flowerisle.b.portal.infra;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class PortalMetrics {

    private final MeterRegistry registry;

    public PortalMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void degraded(String reason) {
        registry.counter("huayu.portal.degraded", "reason", reason).increment();
    }

    public void cache(String result) {
        registry.counter("huayu.portal.cache", "result", result).increment();
    }
}

