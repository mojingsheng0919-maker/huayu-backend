package com.huayu.flowerisle.b.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        String code,
        String message,
        String traceId,
        Map<String, String> fields,
        Integer retryAfter) {

    public static ApiError of(String code, String message) {
        return new ApiError(code, message, TraceContext.currentTraceId(), null, null);
    }
}

