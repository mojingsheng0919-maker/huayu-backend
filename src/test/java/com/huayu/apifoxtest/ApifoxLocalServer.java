package com.huayu.apifoxtest;

import com.huayu.flowerisle.b.HuayuBackendApplication;
import com.huayu.flowerisle.b.portal.api.PortalModels.WorkCard;
import com.huayu.flowerisle.b.portal.port.DashboardCaseView;
import com.huayu.flowerisle.b.portal.port.DashboardTaskView;
import com.huayu.flowerisle.b.portal.port.InteractionMetricsPort;
import com.huayu.flowerisle.b.portal.port.PublicWorkQueryPort;
import com.huayu.flowerisle.b.portal.port.RegistrationMetricsPort;
import com.huayu.flowerisle.b.portal.port.WorkDashboardPort;
import com.huayu.flowerisle.b.portal.port.WorkVisibilityPort;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;

/**
 * 仅供人工用桌面 Apifox 联调 B 的测试启动器：不进入 src/main，不进入生产制品。
 *
 * <p>用真实 MySQL/Redis/MinIO 容器，A/C/O 端口是固定测试替身；Bearer token 只在本测试进程中接受：
 * apifox-user-token、apifox-editor-token、apifox-auditor-token、apifox-admin-token、apifox-other-token。
 */
@Configuration(proxyBeanMethods = false)
public class ApifoxLocalServer {

    private static final String DB_NAME = "huayu";
    private static final String DB_USER = "huayu";
    private static final String DB_PASSWORD = "huayu-test-password";
    private static final String S3_USER = "huayu-test";
    private static final String S3_PASSWORD = "huayu-test-secret";
    private static final String BUCKET = "huayu-test";

    public static void main(String[] args) {
        MySQLContainer<?> mysql =
                new MySQLContainer<>("mysql:8.4")
                        .withDatabaseName(DB_NAME)
                        .withUsername(DB_USER)
                        .withPassword(DB_PASSWORD)
                        .withStartupTimeout(Duration.ofMinutes(6));
        GenericContainer<?> redis =
                new GenericContainer<>("redis:7.4-alpine")
                        .withExposedPorts(6379)
                        .withStartupTimeout(Duration.ofMinutes(3));
        GenericContainer<?> minio =
                new GenericContainer<>("minio/minio:RELEASE.2025-04-22T22-12-26Z")
                        .withEnv("MINIO_ROOT_USER", S3_USER)
                        .withEnv("MINIO_ROOT_PASSWORD", S3_PASSWORD)
                        .withCommand("server", "/data")
                        .withExposedPorts(9000)
                        .waitingFor(
                                Wait.forHttp("/minio/health/live")
                                        .forPort(9000)
                                        .withStartupTimeout(Duration.ofMinutes(3)));
        mysql.start();
        redis.start();
        minio.start();
        String minioEndpoint = "http://" + minio.getHost() + ":" + minio.getMappedPort(9000);
        try (S3Client s3 =
                S3Client.builder()
                        .endpointOverride(URI.create(minioEndpoint))
                        .region(Region.US_EAST_1)
                        .credentialsProvider(
                                StaticCredentialsProvider.create(
                                        AwsBasicCredentials.create(S3_USER, S3_PASSWORD)))
                        .serviceConfiguration(
                                S3Configuration.builder().pathStyleAccessEnabled(true).build())
                        .build()) {
            try {
                s3.headBucket(HeadBucketRequest.builder().bucket(BUCKET).build());
            } catch (RuntimeException ex) {
                s3.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
            }
        }

        // 18080 被本机 Docker VM 的 NoCloud seed HTTP 服务占用，联调服务使用 18081。
        System.setProperty("server.port", "18081");
        System.setProperty(
                "spring.datasource.url",
                "jdbc:mysql://"
                        + mysql.getHost()
                        + ":"
                        + mysql.getMappedPort(3306)
                        + "/"
                        + DB_NAME
                        + "?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true");
        System.setProperty("spring.datasource.username", DB_USER);
        System.setProperty("spring.datasource.password", DB_PASSWORD);
        System.setProperty("spring.data.redis.host", redis.getHost());
        System.setProperty("spring.data.redis.port", String.valueOf(redis.getMappedPort(6379)));
        System.setProperty("flowerisle.storage.endpoint", minioEndpoint);
        System.setProperty("flowerisle.storage.region", "us-east-1");
        System.setProperty("flowerisle.storage.access-key", S3_USER);
        System.setProperty("flowerisle.storage.secret-key", S3_PASSWORD);
        System.setProperty("flowerisle.storage.bucket", BUCKET);
        System.setProperty("flowerisle.storage.path-style", "true");
        System.setProperty(
                "flowerisle.storage.public-base-url", minioEndpoint + "/" + BUCKET + "/public");
        System.setProperty("flowerisle.media.worker-enabled", "true");
        System.setProperty("flowerisle.media.cleanup-enabled", "false");
        System.setProperty("flowerisle.media.worker-interval-ms", "1500");
        System.setProperty("flowerisle.catalog.quote", "花屿后端 B · Apifox 联调");
        System.setProperty("logging.level.root", "INFO");

        new SpringApplicationBuilder(HuayuBackendApplication.class, ApifoxLocalServer.class)
                .web(WebApplicationType.SERVLET)
                .run(args);
    }

    @Bean
    @Order(1)
    SecurityFilterChain apifoxSecurityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .securityMatcher("/api/v1/**", "/actuator/**")
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(
                        new ApifoxTokenFilter(), UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers(HttpMethod.OPTIONS, "/**")
                                        .permitAll()
                                        .requestMatchers("/actuator/health/**", "/actuator/info")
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
                                        .authenticated());
        return http.build();
    }

    private static final class ApifoxTokenFilter extends OncePerRequestFilter {

        private static final Map<String, String[]> TOKENS =
                Map.of(
                        "apifox-user-token", new String[] {"apifox_user", "USER"},
                        "apifox-other-token", new String[] {"apifox_other", "USER"},
                        "apifox-editor-token", new String[] {"apifox_editor", "USER", "EDITOR"},
                        "apifox-auditor-token", new String[] {"apifox_auditor", "USER", "AUDITOR"},
                        "apifox-admin-token", new String[] {"apifox_admin", "USER", "ADMIN"});

        @Override
        protected void doFilterInternal(
                HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String header = request.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                String token = header.substring(7).trim();
                String[] identity = TOKENS.get(token);
                if (identity != null) {
                    List<SimpleGrantedAuthority> authorities =
                            java.util.Arrays.stream(identity, 1, identity.length)
                                    .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                                    .toList();
                    UsernamePasswordAuthenticationToken authentication =
                            UsernamePasswordAuthenticationToken.authenticated(
                                    identity[0], null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
            chain.doFilter(request, response);
        }
    }

    @Bean
    InteractionMetricsPort interactionMetricsPort() {
        return (targetType, ids) ->
                ids.stream().collect(Collectors.toMap(Function.identity(), id -> 7L));
    }

    @Bean
    RegistrationMetricsPort registrationMetricsPort() {
        return day -> 10L;
    }

    @Bean
    PublicWorkQueryPort publicWorkQueryPort() {
        return new PublicWorkQueryPort() {
            @Override
            public List<WorkCard> publicBySpecies(String speciesId, int limit) {
                return List.of();
            }

            @Override
            public List<WorkCard> publicByTemplate(String templateId, int limit) {
                return List.of();
            }

            @Override
            public Map<String, Long> publicWorkCountsBySpecies(Collection<String> speciesIds) {
                return speciesIds.stream().collect(Collectors.toMap(Function.identity(), id -> 2L));
            }

            @Override
            public Map<String, Long> publicWorkCountsByTemplate(Collection<String> templateIds) {
                return templateIds.stream()
                        .collect(Collectors.toMap(Function.identity(), id -> 2L));
            }

            @Override
            public List<WorkCard> homeWorks(int limit) {
                return List.of();
            }

            @Override
            public Long publicWorkCount() {
                return 12L;
            }
        };
    }

    @Bean
    WorkDashboardPort workDashboardPort() {
        return new WorkDashboardPort() {
            @Override
            public Long submittedOn(LocalDate shanghaiDay) {
                return 3L;
            }

            @Override
            public Long pendingCount() {
                return 5L;
            }

            @Override
            public Long openCasesCount() {
                return 2L;
            }

            @Override
            public List<DashboardTaskView> openTasks(int limit) {
                return List.of();
            }

            @Override
            public List<DashboardCaseView> openCases(int limit) {
                return List.of();
            }
        };
    }

    @Bean
    WorkVisibilityPort workVisibilityPort() {
        return (workId, revision) -> revision >= 1;
    }
}
