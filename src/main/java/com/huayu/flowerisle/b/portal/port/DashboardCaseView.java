package com.huayu.flowerisle.b.portal.port;

import java.time.Instant;

/** 对齐 OpenAPI Case 的公开摘要；不含举报正文和证据。 */
public record DashboardCaseView(
        String id,
        String kind,
        String targetType,
        String targetId,
        String state,
        long version,
        Instant createdAt) {}

