package com.huayu.flowerisle.b.media.infra;

import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.port.CdnPurgeClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * 配置 {@code CDN_PURGE_URL} 时 POST {"urls":[url]}（可选 Bearer token）并要求 2xx； 未配置 CDN 时只给 ORIGIN_ONLY
 * 诚实回执，不冒充边缘缓存已清。不同 CDN 厂商协议不同，O 可提供自己的 CdnPurgeClient Bean 替换此默认实现。
 */
@Component
public class OriginOnlyCdnPurgeClient implements CdnPurgeClient {

    private final FlowerIsleProperties properties;
    private final HttpClient httpClient;

    public OriginOnlyCdnPurgeClient(FlowerIsleProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    @Override
    public PurgeReceipt purge(String publicUrl) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String fingerprint =
                    HexFormat.of()
                            .formatHex(digest.digest(publicUrl.getBytes(StandardCharsets.UTF_8)))
                            .substring(0, 12);
            String endpoint = properties.getMedia().getCdnPurgeUrl();
            if (endpoint == null || endpoint.isBlank()) {
                return new PurgeReceipt("ORIGIN_ONLY", "origin-only:" + fingerprint, true);
            }
            String escaped = publicUrl.replace("\\", "\\\\").replace("\"", "\\\"");
            String body = "{\"urls\":[\"" + escaped + "\"]}";
            HttpRequest.Builder request =
                    HttpRequest.newBuilder(URI.create(endpoint))
                            .timeout(Duration.ofSeconds(8))
                            .header("Content-Type", "application/json")
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            body, StandardCharsets.UTF_8));
            String token = properties.getMedia().getCdnPurgeToken();
            if (token != null && !token.isBlank()) {
                request.header("Authorization", "Bearer " + token);
            }
            HttpResponse<Void> response =
                    httpClient.send(request.build(), HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("cdn purge rejected");
            }
            return new PurgeReceipt(
                    "HTTP_PURGE", "http-" + response.statusCode() + ":" + fingerprint, true);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("cdn purge interrupted", ex);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("cdn purge unavailable", ex);
        }
    }
}
