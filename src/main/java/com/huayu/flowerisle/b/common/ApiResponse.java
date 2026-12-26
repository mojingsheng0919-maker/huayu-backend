package com.huayu.flowerisle.b.common;

/** 花屿统一成功响应；成功 code 固定为 OK（包括 201）。 */
public record ApiResponse<T>(String code, String message, T data, String traceId) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>("OK", "操作成功", data, TraceContext.currentTraceId());
    }
}

