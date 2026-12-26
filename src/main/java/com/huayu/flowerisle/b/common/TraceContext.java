package com.huayu.flowerisle.b.common;

import java.util.UUID;
import org.slf4j.MDC;

public final class TraceContext {

    public static final String TRACE_ID = "traceId";
    public static final String USER_ID = "userId";

    private TraceContext() {}

    public static String currentTraceId() {
        String existing = MDC.get(TRACE_ID);
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        String generated = newTraceId();
        MDC.put(TRACE_ID, generated);
        return generated;
    }

    public static String newTraceId() {
        return "tr_" + UUID.randomUUID().toString().replace("-", "");
    }

    public static void setUser(String accountId) {
        if (accountId == null || accountId.isBlank()) {
            MDC.remove(USER_ID);
        } else {
            MDC.put(USER_ID, accountId);
        }
    }
}

