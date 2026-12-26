package com.huayu.flowerisle.b.media.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;

public final class MediaModels {

    private MediaModels() {}

    public enum Purpose {
        WORK,
        SPECIES,
        TEMPLATE
    }

    public enum AssetState {
        PROCESSING,
        READY,
        REJECTED
    }

    public record UploadInput(
            @NotNull Purpose purpose,
            @NotNull
                    @Pattern(
                            regexp = "^(image/jpeg|image/png|image/webp)$",
                            message = "仅支持 JPEG、PNG、WebP")
                    String mime,
            @NotNull @Min(1) @Max(10_485_760) Long bytes,
            @NotNull
                    @Pattern(
                            regexp = "^[0-9a-fA-F]{64}$",
                            message = "sha256 必须是 64 位十六进制")
                    String sha256) {}

    public record Confirm(
            @NotBlank @Size(max = 40) String mediaId,
            @NotBlank
                    @Pattern(
                            regexp = "^[0-9a-fA-F]{64}$",
                            message = "sha256 必须是 64 位十六进制")
                    String sha256) {}

    public record Policy(
            String mediaId, String uploadUrl, Map<String, String> headers, Instant expiresAt) {}

    public record Asset(String mediaId, AssetState state, String previewUrl, String reason) {}
}

