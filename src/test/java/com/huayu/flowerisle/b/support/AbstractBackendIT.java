package com.huayu.flowerisle.b.support;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;

import com.huayu.flowerisle.b.portal.port.InteractionMetricsPort;
import com.huayu.flowerisle.b.portal.port.PublicWorkQueryPort;
import com.huayu.flowerisle.b.portal.port.RegistrationMetricsPort;
import com.huayu.flowerisle.b.portal.port.WorkDashboardPort;
import com.huayu.flowerisle.b.portal.port.WorkVisibilityPort;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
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

/** 真实 MySQL 8 / Redis 7 / MinIO；A/C/O 端口仅在测试上下文使用 Mockito 替身。 */
@SpringBootTest(
        properties = {
            "flowerisle.media.worker-enabled=false",
            "flowerisle.media.cleanup-enabled=false",
            "logging.level.root=WARN",
            "spring.main.banner-mode=off"
        })
@AutoConfigureMockMvc
@Import(AbstractBackendIT.Ports.class)
@Tag("integration")
public abstract class AbstractBackendIT {

    protected static final String DB_NAME = "huayu";
    protected static final String DB_USER = "huayu";
    protected static final String DB_PASSWORD = "huayu-test-password";
    protected static final String S3_USER = "huayu-test";
    protected static final String S3_PASSWORD = "huayu-test-secret";
    protected static final String BUCKET = "huayu-test";
    protected static final int MINIO_PORT = 9000;

    protected static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>("mysql:8.4")
                    .withDatabaseName(DB_NAME)
                    .withUsername(DB_USER)
                    .withPassword(DB_PASSWORD)
                    .withStartupTimeout(Duration.ofMinutes(6))
                    .withReuse(false);
    protected static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7.4-alpine")
                    .withExposedPorts(6379)
                    .withStartupTimeout(Duration.ofMinutes(3))
                    .withReuse(false);
    protected static final GenericContainer<?> MINIO =
            new GenericContainer<>("minio/minio:RELEASE.2025-04-22T22-12-26Z")
                    .withEnv("MINIO_ROOT_USER", S3_USER)
                    .withEnv("MINIO_ROOT_PASSWORD", S3_PASSWORD)
                    .withCommand("server", "/data")
                    .withExposedPorts(MINIO_PORT)
                    .waitingFor(
                            Wait.forHttp("/minio/health/live")
                                    .forPort(MINIO_PORT)
                                    .withStartupTimeout(Duration.ofMinutes(3)))
                    .withReuse(false);

    static {
        MYSQL.start();
        REDIS.start();
        MINIO.start();
        try (S3Client client =
                S3Client.builder()
                        .endpointOverride(minioEndpoint())
                        .region(Region.US_EAST_1)
                        .credentialsProvider(
                                StaticCredentialsProvider.create(
                                        AwsBasicCredentials.create(S3_USER, S3_PASSWORD)))
                        .serviceConfiguration(
                                S3Configuration.builder().pathStyleAccessEnabled(true).build())
                        .build()) {
            try {
                client.headBucket(HeadBucketRequest.builder().bucket(BUCKET).build());
            } catch (RuntimeException ex) {
                client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
            }
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.datasource.url",
                () ->
                        "jdbc:mysql://"
                                + MYSQL.getHost()
                                + ":"
                                + MYSQL.getMappedPort(3306)
                                + "/"
                                + DB_NAME
                                + "?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true");
        registry.add("spring.datasource.username", () -> DB_USER);
        registry.add("spring.datasource.password", () -> DB_PASSWORD);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("flowerisle.storage.endpoint", () -> minioEndpoint().toString());
        registry.add("flowerisle.storage.region", () -> "us-east-1");
        registry.add("flowerisle.storage.access-key", () -> S3_USER);
        registry.add("flowerisle.storage.secret-key", () -> S3_PASSWORD);
        registry.add("flowerisle.storage.bucket", () -> BUCKET);
        registry.add("flowerisle.storage.path-style", () -> "true");
        registry.add(
                "flowerisle.storage.public-base-url",
                () -> minioEndpoint() + "/" + BUCKET + "/public");
    }

    protected static URI minioEndpoint() {
        return URI.create("http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(MINIO_PORT));
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected StringRedisTemplate redis;
    @Autowired protected InteractionMetricsPort interactionMetrics;
    @Autowired protected RegistrationMetricsPort registrationMetrics;
    @Autowired protected PublicWorkQueryPort workQuery;
    @Autowired protected WorkDashboardPort dashboardPort;
    @Autowired protected WorkVisibilityPort workVisibility;

    @BeforeEach
    void cleanSharedState() {
        for (String table :
                List.of(
                        "species_alias",
                        "species_image",
                        "material",
                        "tutorial_step",
                        "asset_binding",
                        "media_job",
                        "consumer_receipt",
                        "media_asset",
                        "content_idempotency",
                        "content_audit_log",
                        "tutorial",
                        "species",
                        "visit_daily")) {
            jdbc.update("DELETE FROM " + table);
        }
        try (RedisConnection connection = redis.getConnectionFactory().getConnection()) {
            connection.serverCommands().flushDb();
        }
        reset(interactionMetrics, registrationMetrics, workQuery, dashboardPort, workVisibility);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Ports {

        @Bean
        InteractionMetricsPort interactionMetricsPort() {
            return mock(InteractionMetricsPort.class);
        }

        @Bean
        RegistrationMetricsPort registrationMetricsPort() {
            return mock(RegistrationMetricsPort.class);
        }

        @Bean
        PublicWorkQueryPort publicWorkQueryPort() {
            return mock(PublicWorkQueryPort.class);
        }

        @Bean
        WorkDashboardPort workDashboardPort() {
            return mock(WorkDashboardPort.class);
        }

        @Bean
        WorkVisibilityPort workVisibilityPort() {
            return mock(WorkVisibilityPort.class);
        }
    }
}
