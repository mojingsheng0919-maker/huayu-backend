package com.huayu.flowerisle.b.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/** 为每个请求生成或接受受控 traceId，并保证线程复用时清理 MDC。 */
public class TraceIdFilter extends OncePerRequestFilter {

    private static final Pattern SAFE_TRACE = Pattern.compile("[A-Za-z0-9_-]{8,64}");
    private final String headerName;

    public TraceIdFilter(String headerName) {
        this.headerName = headerName;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String supplied = request.getHeader(headerName);
        String traceId =
                supplied != null && SAFE_TRACE.matcher(supplied).matches()
                        ? supplied
                        : TraceContext.newTraceId();
        MDC.put(TraceContext.TRACE_ID, traceId);
        MDC.remove(TraceContext.USER_ID);
        response.setHeader("X-Trace-Id", traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(TraceContext.TRACE_ID);
            MDC.remove(TraceContext.USER_ID);
        }
    }
}

