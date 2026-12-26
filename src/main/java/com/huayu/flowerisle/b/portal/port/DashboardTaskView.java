package com.huayu.flowerisle.b.portal.port;

import com.huayu.flowerisle.b.portal.api.PortalModels.User;
import java.time.Instant;

/** 对齐 OpenAPI Task 的公开摘要；不含证据正文。 */
public record DashboardTaskView(
        String id,
        String targetType,
        String targetId,
        long targetRevision,
        long taskVersion,
        String state,
        String machineResult,
        User author,
        Instant createdAt) {}

