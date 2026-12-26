package com.huayu.flowerisle.b.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiError> handleBiz(BizException ex) {
        ApiError body =
                new ApiError(
                        ex.getCode(),
                        ex.getMessage(),
                        TraceContext.currentTraceId(),
                        ex.getFields(),
                        ex.getRetryAfter());
        ResponseEntity.BodyBuilder response = ResponseEntity.status(ex.getStatus());
        response.header("Cache-Control", "private, no-store");
        if (ex.getRetryAfter() != null) {
            response.header("Retry-After", String.valueOf(ex.getRetryAfter()));
        }
        return response.body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult()
                .getFieldErrors()
                .forEach(
                        error ->
                                fields.putIfAbsent(
                                        error.getField(),
                                        error.getDefaultMessage() == null
                                                ? "非法值"
                                                : error.getDefaultMessage()));
        return ResponseEntity.unprocessableEntity()
                .header("Cache-Control", "private, no-store")
                .body(
                        new ApiError(
                                "VALIDATION_FAILED",
                                "字段校验失败",
                                TraceContext.currentTraceId(),
                                fields,
                                null));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(ConstraintViolationException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getConstraintViolations()
                .forEach(v -> fields.put(v.getPropertyPath().toString(), v.getMessage()));
        return ResponseEntity.unprocessableEntity()
                .header("Cache-Control", "private, no-store")
                .body(
                        new ApiError(
                                "VALIDATION_FAILED",
                                "字段校验失败",
                                TraceContext.currentTraceId(),
                                fields,
                                null));
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MissingRequestHeaderException.class,
        MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ApiError> handleBadRequest(Exception ex) {
        return ResponseEntity.badRequest()
                .header("Cache-Control", "private, no-store")
                .body(ApiError.of("BAD_REQUEST", "请求格式或参数错误"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .header("Cache-Control", "private, no-store")
                .body(ApiError.of("FORBIDDEN", "无权执行该操作"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNoResource(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .header("Cache-Control", "private, no-store")
                .body(ApiError.of("NOT_FOUND", "资源不存在"));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiError> handleData(DataAccessException ex) {
        log.error("database operation failed", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header("Cache-Control", "private, no-store")
                .body(ApiError.of("UNAVAILABLE", "服务暂不可用，请稍后重试"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("unhandled request failure path={}", request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .header("Cache-Control", "private, no-store")
                .body(ApiError.of("INTERNAL_ERROR", "服务内部错误"));
    }
}
