package com.huayu.flowerisle.b.common;

import java.util.Map;
import org.springframework.http.HttpStatus;

public class BizException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Map<String, String> fields;
    private final Integer retryAfter;

    public BizException(
            HttpStatus status,
            String code,
            String message,
            Map<String, String> fields,
            Integer retryAfter) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = fields;
        this.retryAfter = retryAfter;
    }

    public static BizException badRequest(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message, null, null);
    }

    public static BizException unauthorized() {
        return new BizException(
                HttpStatus.UNAUTHORIZED,
                "SESSION_EXPIRED",
                "缺少有效凭证或会话已过期",
                null,
                null);
    }

    public static BizException validation(String message) {
        return new BizException(
                HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", message, null, null);
    }

    public static BizException validation(String field, String message) {
        return new BizException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "VALIDATION_FAILED",
                "字段校验失败",
                Map.of(field, message),
                null);
    }

    public static BizException forbidden(String code, String message) {
        return new BizException(HttpStatus.FORBIDDEN, code, message, null, null);
    }

    public static BizException notFound() {
        return new BizException(HttpStatus.NOT_FOUND, "NOT_FOUND", "资源不存在或不可见", null, null);
    }

    public static BizException conflict(String code, String message) {
        return new BizException(HttpStatus.CONFLICT, code, message, null, null);
    }

    public static BizException notReady(String message, Integer retryAfter) {
        return new BizException(HttpStatus.CONFLICT, "MEDIA_NOT_READY", message, null, retryAfter);
    }

    public static BizException rateLimited(int retryAfter) {
        return new BizException(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                "请求过于频繁，请稍后再试",
                null,
                retryAfter);
    }

    public static BizException unavailable(String message) {
        return new BizException(
                HttpStatus.SERVICE_UNAVAILABLE, "UNAVAILABLE", message, null, null);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Map<String, String> getFields() {
        return fields;
    }

    public Integer getRetryAfter() {
        return retryAfter;
    }
}
