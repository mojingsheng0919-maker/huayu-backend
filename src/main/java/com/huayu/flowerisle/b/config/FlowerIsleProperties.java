package com.huayu.flowerisle.b.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 所有可调参数从环境/配置文件注入；仓库内不含真实口令或密钥。 */
@Getter
@Setter
@ConfigurationProperties(prefix = "flowerisle")
public class FlowerIsleProperties {

    private String traceHeader = "X-Trace-Id";
    private final Security security = new Security();
    private final Idempotency idempotency = new Idempotency();
    private final RateLimit rateLimit = new RateLimit();
    private final Catalog catalog = new Catalog();
    private final Media media = new Media();
    private final Storage storage = new Storage();

    @Getter
    @Setter
    public static class Security {
        private boolean enabled = true;
    }

    @Getter
    @Setter
    public static class Idempotency {
        private long ttlSeconds = 86400;
        private long lockSeconds = 1800;
    }

    @Getter
    @Setter
    public static class RateLimit {
        private long uploadWindowSeconds = 60;
        private int uploadMaxRequests = 20;
    }

    @Getter
    @Setter
    public static class Catalog {
        private boolean cacheEnabled = true;
        private long cacheTtlSeconds = 600;
        private long cacheJitterSeconds = 120;
        private long nullCacheSeconds = 30;
        private int homeFlowers = 6;
        private int homeTutorials = 6;
        private int homeWorks = 8;
        private int detailTutorials = 4;
        private int detailWorks = 8;
        private String quote = "";
    }

    @Getter
    @Setter
    public static class Media {
        private long uploadTtlSeconds = 300;
        private long uploadUrlTtlSeconds = 300;
        private long previewTtlSeconds = 120;
        private long maxBytes = 10_485_760L;
        private long maxPixels = 25_000_000L;
        private int maxSide = 12_000;
        private int publicMaxSide = 2_000;
        private int previewMaxSide = 800;
        private float jpegQuality = 0.85f;
        private long tempRetentionHours = 24;
        private boolean workerEnabled = true;
        private long workerIntervalMs = 2_000;
        private int workerBatchSize = 8;
        private long leaseSeconds = 120;
        private boolean cleanupEnabled = true;
        private String cleanupCron = "0 15 3 * * *";
        private String reconciliationCron = "0 30 4 * * *";
        private String cdnPurgeUrl = "";
        private String cdnPurgeToken = "";
    }

    @Getter
    @Setter
    public static class Storage {
        private String endpoint = "http://127.0.0.1:9000";
        private String region = "us-east-1";
        private String accessKey = "";
        private String secretKey = "";
        private String bucket = "huayu-media";
        private boolean pathStyle = true;
        private String publicBaseUrl = "";
    }
}

