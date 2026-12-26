package com.huayu.flowerisle.b.media.api;

import java.time.Instant;

public record ContentEvent(
        String eventId,
        String eventType,
        int schemaVersion,
        String targetType,
        String targetId,
        long revision,
        Instant occurredAt,
        String traceId) {}

