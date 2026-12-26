package com.huayu.flowerisle.b.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.huayu.flowerisle.b.common.ApiError;
import com.huayu.flowerisle.b.common.TraceContext;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * B 的默认回退安全链。A 的认证过滤器/安全链应在自己的模块中接入并排在前面。
 *
 * <p>无有效 Authentication 时受保护接口一律 401；这里不提供演示账号，也不从自定义请求头读取身份。
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, ObjectMapper objectMapper, FlowerIsleProperties properties)
            throws Exception {
        http.csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers(HttpMethod.OPTIONS, "/**")
                                        .permitAll()
                                        .requestMatchers(
                                                "/actuator/health/**",
                                                "/actuator/info",
                                                "/v3/api-docs/**",
                                                "/swagger-ui.html",
                                                "/swagger-ui/**")
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/home",
                                                "/api/v1/species",
                                                "/api/v1/species/**",
                                                "/api/v1/templates",
                                                "/api/v1/templates/**",
                                                "/api/v1/search")
                                        .permitAll()
                                        .anyRequest()
                                        .authenticated())
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(
                                                (request, response, ex) ->
                                                        writeError(
                                                                response,
                                                                objectMapper,
                                                                HttpServletResponse.SC_UNAUTHORIZED,
                                                                "SESSION_EXPIRED",
                                                                "缺少有效凭证或会话已过期"))
                                        .accessDeniedHandler(
                                                (request, response, ex) ->
                                                        writeError(
                                                                response,
                                                                objectMapper,
                                                                HttpServletResponse.SC_FORBIDDEN,
                                                                "FORBIDDEN",
                                                                "无权执行该操作")));
        return http.build();
    }

    private static void writeError(
            HttpServletResponse response,
            ObjectMapper objectMapper,
            int status,
            String code,
            String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        if (status == HttpServletResponse.SC_UNAUTHORIZED) {
            response.setHeader("WWW-Authenticate", "Bearer");
        }
        objectMapper.writeValue(
                response.getWriter(),
                new ApiError(code, message, TraceContext.currentTraceId(), null, null));
    }
}

