package com.huayu.flowerisle.b.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.api.ContentEvent;
import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.api.MediaBindingFacade;
import com.huayu.flowerisle.b.media.api.MediaEventConsumer;
import com.huayu.flowerisle.b.media.application.MediaJobRunner;
import com.huayu.flowerisle.b.security.CurrentActor;
import com.huayu.flowerisle.b.support.AbstractBackendIT;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;

class MediaLifecycleIT extends AbstractBackendIT {

    @Autowired ObjectMapper mapper;
    @Autowired MediaJobRunner jobRunner;
    @Autowired MediaBindingFacade bindingFacade;
    @Autowired MediaEventConsumer eventConsumer;
    @Autowired S3Client s3;
    @Autowired FlowerIsleProperties properties;
    @Autowired TimeProvider time;

    @Test
    void uploadIsOwnerScopedReturnsPrivatePreviewAndRejectsDisguisedFiles() throws Exception {
        String mediaId = uploadAndProcess("alice", "USER", "WORK");

        mvc.perform(get("/api/v1/media/" + mediaId).with(user("alice").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.data.state").value("READY"));

        mvc.perform(get("/api/v1/media/" + mediaId).with(user("bob").roles("USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEDIA_NOT_OWNED"));

        String previewUrl =
                mapper.readTree(
                                mvc.perform(
                                                get("/api/v1/media/" + mediaId)
                                                        .with(user("alice").roles("USER")))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString(StandardCharsets.UTF_8))
                        .path("data")
                        .path("previewUrl")
                        .asText();
        assertThat(previewUrl).startsWith(minioEndpoint().toString());
        assertThat(previewUrl).doesNotContain("public/");
        HttpResponse<Void> preview =
                HttpClient.newHttpClient()
                        .send(
                                HttpRequest.newBuilder(URI.create(previewUrl)).GET().build(),
                                HttpResponse.BodyHandlers.discarding());
        assertThat(preview.statusCode()).isEqualTo(200);

        // 真实字节不是图片：M08 返回 REJECTED，不给公共地址，也不能绑定。
        byte[] disguised = "this is not a png".getBytes(StandardCharsets.UTF_8);
        String policyBody =
                mapper.writeValueAsString(
                        Map.of(
                                "purpose",
                                "WORK",
                                "mime",
                                "image/png",
                                "bytes",
                                disguised.length,
                                "sha256",
                                sha256(disguised)));
        JsonNode policy =
                mapper.readTree(
                        mvc.perform(
                                        post("/api/v1/media/upload-policy")
                                                .with(user("alice").roles("USER"))
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(policyBody))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8));
        String badId = policy.path("data").path("mediaId").asText();
        putPresigned(policy.path("data").path("uploadUrl").asText(), "image/png", disguised);
        mvc.perform(
                        post("/api/v1/media/confirm")
                                .with(user("alice").roles("USER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "mediaId",
                                                        badId,
                                                        "sha256",
                                                        sha256(disguised)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("REJECTED"))
                .andExpect(jsonPath("$.data.reason").isNotEmpty())
                .andExpect(jsonPath("$.data.previewUrl").doesNotExist());

        String invalidSize =
                mapper.writeValueAsString(
                        Map.of(
                                "purpose",
                                "WORK",
                                "mime",
                                "image/png",
                                "bytes",
                                10_485_761,
                                "sha256",
                                "a".repeat(64)));
        mvc.perform(
                        post("/api/v1/media/upload-policy")
                                .with(user("alice").roles("USER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(invalidSize))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void releaseAndHiddenAreIdempotentAndOldPublicLinksStopWorking() throws Exception {
        String mediaId = uploadAndProcess("alice", "USER", "WORK");

        assertThatThrownBy(
                        () ->
                                bindingFacade.bind(
                                        CurrentActor.of("bob", "USER"),
                                        List.of(mediaId),
                                        ContentKind.WORK,
                                        "w_1001",
                                        3L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo("MEDIA_NOT_OWNED");

        bindingFacade.bind(
                CurrentActor.of("alice", "USER"), List.of(mediaId), ContentKind.WORK, "w_1001", 3L);
        when(workVisibility.isPublicAtRevision("w_1001", 3L)).thenReturn(true);
        Instant occurredAt = Instant.parse("2026-12-26T12:00:00Z");
        ContentEvent release =
                new ContentEvent(
                        "evt_release_0001",
                        "MEDIA_RELEASE",
                        1,
                        "WORK",
                        "w_1001",
                        3L,
                        occurredAt,
                        "tr_test_release");
        assertThat(eventConsumer.onMediaRelease(release).duplicate()).isFalse();
        assertThat(jobRunner.runOnce()).isGreaterThanOrEqualTo(1);

        String publicKey =
                jdbc.queryForObject(
                        "SELECT public_key FROM media_asset WHERE id = ?", String.class, mediaId);
        assertThat(publicKey).startsWith("public/" + mediaId + "/");
        assertThat(objectExists(publicKey)).isTrue();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT active_public FROM asset_binding WHERE asset_id = ?",
                                Integer.class,
                                mediaId))
                .isEqualTo(1);

        assertThat(eventConsumer.onMediaRelease(release).duplicate()).isTrue();
        assertThat(jobRunner.runOnce()).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM media_job WHERE job_type = 'RELEASE'",
                                Integer.class))
                .isEqualTo(1);

        ContentEvent hidden =
                new ContentEvent(
                        "evt_hidden_0001",
                        "CONTENT_HIDDEN",
                        1,
                        "WORK",
                        "w_1001",
                        3L,
                        occurredAt.plusSeconds(10),
                        "tr_test_hidden");
        assertThat(eventConsumer.onContentHidden(hidden).accepted()).isTrue();
        // 清理任务尚未执行时，数据库已经停止发新链接。
        assertThat(
                        jdbc.queryForObject(
                                "SELECT public_key FROM media_asset WHERE id = ?",
                                String.class,
                                mediaId))
                .isNull();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT active_public FROM asset_binding WHERE asset_id = ?",
                                Integer.class,
                                mediaId))
                .isZero();
        assertThat(objectExists(publicKey)).isTrue();
        assertThat(jobRunner.runOnce()).isGreaterThanOrEqualTo(1);
        assertThat(objectExists(publicKey)).isFalse();
        assertThat(eventConsumer.onContentHidden(hidden).duplicate()).isTrue();

        when(workVisibility.isPublicAtRevision("w_1001", 4L)).thenReturn(false);
        ContentEvent lateRelease =
                new ContentEvent(
                        "evt_release_late",
                        "MEDIA_RELEASE",
                        1,
                        "WORK",
                        "w_1001",
                        4L,
                        occurredAt.plusSeconds(20),
                        "tr_test_late");
        eventConsumer.onMediaRelease(lateRelease);
        jobRunner.runOnce();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT public_key FROM media_asset WHERE id = ?",
                                String.class,
                                mediaId))
                .isNull();
        assertThat(objectExists(publicKey)).isFalse();
    }

    @Test
    void uploadPolicyUsesSlidingWindowAndHttp429WithRetryAfter() throws Exception {
        int original = properties.getRateLimit().getUploadMaxRequests();
        properties.getRateLimit().setUploadMaxRequests(1);
        try {
            String body =
                    mapper.writeValueAsString(
                            Map.of(
                                    "purpose",
                                    "WORK",
                                    "mime",
                                    "image/png",
                                    "bytes",
                                    128,
                                    "sha256",
                                    "b".repeat(64)));
            mvc.perform(
                            post("/api/v1/media/upload-policy")
                                    .with(user("alice").roles("USER"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                    .andExpect(status().isCreated());
            mvc.perform(
                            post("/api/v1/media/upload-policy")
                                    .with(user("alice").roles("USER"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(header().exists("Retry-After"))
                    .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                    .andExpect(jsonPath("$.retryAfter").isNumber());
        } finally {
            properties.getRateLimit().setUploadMaxRequests(original);
        }
    }

    @Test
    void confirmRejectsWrongDigestWaitsForMissingObjectAndExpiresCleanly() throws Exception {
        byte[] png = pngBytes();
        String sha = sha256(png);
        MvcResult policyResult =
                mvc.perform(
                                post("/api/v1/media/upload-policy")
                                        .with(user("alice").roles("USER"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                mapper.writeValueAsString(
                                                        Map.of(
                                                                "purpose",
                                                                "WORK",
                                                                "mime",
                                                                "image/png",
                                                                "bytes",
                                                                png.length,
                                                                "sha256",
                                                                sha))))
                        .andExpect(status().isCreated())
                        .andReturn();
        String mediaId =
                mapper.readTree(
                                policyResult
                                        .getResponse()
                                        .getContentAsString(StandardCharsets.UTF_8))
                        .path("data")
                        .path("mediaId")
                        .asText();

        mvc.perform(
                        post("/api/v1/media/confirm")
                                .with(user("alice").roles("USER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "mediaId",
                                                        mediaId,
                                                        "sha256",
                                                        "0".repeat(64)))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // 浏览器尚未 PUT：可重试 409，且状态回到 UPLOAD_PENDING，不会误报 READY。
        mvc.perform(
                        post("/api/v1/media/confirm")
                                .with(user("alice").roles("USER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of("mediaId", mediaId, "sha256", sha))))
                .andExpect(status().isConflict())
                .andExpect(header().string("Retry-After", "2"))
                .andExpect(jsonPath("$.code").value("MEDIA_NOT_READY"));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT state FROM media_asset WHERE id = ?",
                                String.class,
                                mediaId))
                .isEqualTo("UPLOAD_PENDING");

        jdbc.update(
                "UPDATE media_asset SET upload_expires_at = ? WHERE id = ?",
                LocalDateTime.ofInstant(time.instant().minusSeconds(60), java.time.ZoneOffset.UTC),
                mediaId);
        mvc.perform(
                        post("/api/v1/media/confirm")
                                .with(user("alice").roles("USER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of("mediaId", mediaId, "sha256", sha))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEDIA_NOT_READY"));
        mvc.perform(get("/api/v1/media/" + mediaId).with(user("alice").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("REJECTED"))
                .andExpect(jsonPath("$.data.reason").isNotEmpty());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT state FROM media_asset WHERE id = ?",
                                String.class,
                                mediaId))
                .isEqualTo("REJECTED");
    }

    private String uploadAndProcess(String username, String role, String purpose) throws Exception {
        byte[] png = pngBytes();
        String sha = sha256(png);
        Map<String, Object> policyRequest = new LinkedHashMap<>();
        policyRequest.put("purpose", purpose);
        policyRequest.put("mime", "image/png");
        policyRequest.put("bytes", png.length);
        policyRequest.put("sha256", sha);
        MvcResult policyResult =
                mvc.perform(
                                post("/api/v1/media/upload-policy")
                                        .with(user(username).roles(role))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsString(policyRequest)))
                        .andExpect(status().isCreated())
                        .andReturn();
        JsonNode policy =
                mapper.readTree(
                                policyResult
                                        .getResponse()
                                        .getContentAsString(StandardCharsets.UTF_8))
                        .path("data");
        String mediaId = policy.path("mediaId").asText();
        assertThat(policy.path("headers").path("Content-Type").asText()).isEqualTo("image/png");
        putPresigned(policy.path("uploadUrl").asText(), "image/png", png);

        mvc.perform(
                        post("/api/v1/media/confirm")
                                .with(user(username).roles(role))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of("mediaId", mediaId, "sha256", sha))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("PROCESSING"));
        jobRunner.runOnce();
        mvc.perform(get("/api/v1/media/" + mediaId).with(user(username).roles(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("READY"));
        return mediaId;
    }

    private void putPresigned(String url, String contentType, byte[] bytes) throws Exception {
        HttpResponse<Void> response =
                HttpClient.newHttpClient()
                        .send(
                                HttpRequest.newBuilder(URI.create(url))
                                        .header("Content-Type", contentType)
                                        .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
                                        .build(),
                                HttpResponse.BodyHandlers.discarding());
        assertThat(response.statusCode()).isBetween(200, 299);
    }

    private boolean objectExists(String key) {
        return s3.listObjectsV2(ListObjectsV2Request.builder().bucket(BUCKET).prefix(key).build())
                        .keyCount()
                > 0;
    }

    private static byte[] pngBytes() throws Exception {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(86, 130, 180));
            graphics.fillRect(0, 0, 40, 30);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
