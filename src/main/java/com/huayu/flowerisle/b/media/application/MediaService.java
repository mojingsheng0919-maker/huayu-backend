package com.huayu.flowerisle.b.media.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.JsonSupport;
import com.huayu.flowerisle.b.common.RedisSlidingWindowRateLimiter;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.api.MediaModels.Asset;
import com.huayu.flowerisle.b.media.api.MediaModels.AssetState;
import com.huayu.flowerisle.b.media.api.MediaModels.Confirm;
import com.huayu.flowerisle.b.media.api.MediaModels.Policy;
import com.huayu.flowerisle.b.media.api.MediaModels.UploadInput;
import com.huayu.flowerisle.b.media.infra.MediaImageProcessor;
import com.huayu.flowerisle.b.media.infra.MediaMetrics;
import com.huayu.flowerisle.b.media.mapper.MediaAssetEntity;
import com.huayu.flowerisle.b.media.mapper.MediaAssetMapper;
import com.huayu.flowerisle.b.media.mapper.MediaJobEntity;
import com.huayu.flowerisle.b.media.mapper.MediaJobMapper;
import com.huayu.flowerisle.b.media.port.ObjectStorage;
import com.huayu.flowerisle.b.media.port.ObjectStorage.PresignedRequest;
import com.huayu.flowerisle.b.media.port.ObjectStorage.StoredObject;
import com.huayu.flowerisle.b.media.port.ObjectStorageException;
import com.huayu.flowerisle.b.security.CurrentActor;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MediaService {

    private final MediaAssetMapper assetMapper;
    private final MediaJobMapper jobMapper;
    private final ObjectStorage storage;
    private final FlowerIsleProperties properties;
    private final TimeProvider time;
    private final JsonSupport json;
    private final RedisSlidingWindowRateLimiter rateLimiter;
    private final MediaMetrics metrics;
    private final TransactionTemplate transactions;

    public MediaService(
            MediaAssetMapper assetMapper,
            MediaJobMapper jobMapper,
            ObjectStorage storage,
            FlowerIsleProperties properties,
            TimeProvider time,
            JsonSupport json,
            RedisSlidingWindowRateLimiter rateLimiter,
            MediaMetrics metrics,
            PlatformTransactionManager transactionManager) {
        this.assetMapper = assetMapper;
        this.jobMapper = jobMapper;
        this.storage = storage;
        this.properties = properties;
        this.time = time;
        this.json = json;
        this.rateLimiter = rateLimiter;
        this.metrics = metrics;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public Policy createUploadPolicy(CurrentActor actor, UploadInput input) {
        requireActive(actor);
        rateLimiter.checkUploadPolicy(actor);
        LocalDateTime now = time.utcNow();
        Duration ttl = Duration.ofSeconds(properties.getMedia().getUploadUrlTtlSeconds());
        String mediaId = "md_" + UUID.randomUUID().toString().replace("-", "");
        String key =
                "quarantine/"
                        + safeSegment(actor.accountId())
                        + "/"
                        + mediaId
                        + "/"
                        + UUID.randomUUID().toString().replace("-", "");
        String mime = input.mime().toLowerCase(Locale.ROOT);
        PresignedRequest presigned;
        try {
            presigned = storage.presignPut(key, mime, ttl);
        } catch (ObjectStorageException ex) {
            throw BizException.unavailable("对象存储暂不可用，请稍后重试");
        }
        MediaAssetEntity asset = new MediaAssetEntity();
        asset.setId(mediaId);
        asset.setOwnerId(actor.accountId());
        asset.setPurpose(input.purpose().name());
        asset.setDeclaredMime(mime);
        asset.setDeclaredBytes(input.bytes());
        asset.setDeclaredSha256(input.sha256().toLowerCase(Locale.ROOT));
        asset.setQuarantineKey(key);
        asset.setState("UPLOAD_PENDING");
        asset.setUploadExpiresAt(now.plusSeconds(properties.getMedia().getUploadTtlSeconds()));
        asset.setCreatedAt(now);
        asset.setUpdatedAt(now);
        asset.setVersion(1L);
        transactions.executeWithoutResult(status -> assetMapper.insert(asset));
        metrics.policyIssued(input.purpose().name());
        Instant expiresAt =
                now.plusSeconds(properties.getMedia().getUploadTtlSeconds())
                        .toInstant(ZoneOffset.UTC);
        return new Policy(mediaId, presigned.url(), Map.of("Content-Type", mime), expiresAt);
    }

    public Asset confirm(CurrentActor actor, Confirm command) {
        requireActive(actor);
        MediaAssetEntity snapshot = assetMapper.selectById(command.mediaId());
        if (snapshot == null) {
            throw BizException.notFound();
        }
        requireOwner(actor, snapshot);
        String suppliedSha = command.sha256().toLowerCase(Locale.ROOT);
        if (!snapshot.getDeclaredSha256().equals(suppliedSha)) {
            throw BizException.validation("sha256", "确认摘要与申请凭证时声明的不一致");
        }
        if (!"UPLOAD_PENDING".equals(snapshot.getState())) {
            return toAsset(snapshot);
        }
        Boolean claimed =
                transactions.execute(
                        status -> {
                            MediaAssetEntity locked = assetMapper.lockById(snapshot.getId());
                            if (locked == null) {
                                throw BizException.notFound();
                            }
                            if (!"UPLOAD_PENDING".equals(locked.getState())) {
                                return false;
                            }
                            locked.setState("PROCESSING");
                            locked.setConfirmedAt(time.utcNow());
                            locked.setUpdatedAt(time.utcNow());
                            locked.setVersion(locked.getVersion() + 1);
                            assetMapper.updateById(locked);
                            return true;
                        });
        if (!Boolean.TRUE.equals(claimed)) {
            return toAsset(assetMapper.selectById(snapshot.getId()));
        }
        return verifyUploadedObject(snapshot);
    }

    private Asset verifyUploadedObject(MediaAssetEntity asset) {
        String purpose = asset.getPurpose();
        try {
            Optional<StoredObject> head = storage.head(asset.getQuarantineKey());
            if (head.isEmpty()) {
                boolean expired = time.utcNow().isAfter(asset.getUploadExpiresAt());
                if (expired) {
                    MediaAssetEntity rejected = reject(asset.getId(), "上传凭证已过期，请重新上传", purpose);
                    metrics.confirmRetryable(purpose);
                    throw BizException.notReady("上传凭证已过期，请重新上传", null);
                }
                revertToPending(asset.getId());
                metrics.confirmRetryable(purpose);
                throw BizException.notReady("文件尚未上传完成，请稍后重试", 2);
            }
            long maxBytes = properties.getMedia().getMaxBytes();
            if (head.get().contentLength() <= 0 || head.get().contentLength() > maxBytes) {
                return rejectedUpload(asset, "文件大小超过允许范围");
            }
            Optional<byte[]> bytesOpt = storage.getBytes(asset.getQuarantineKey());
            if (bytesOpt.isEmpty()) {
                revertToPending(asset.getId());
                metrics.confirmRetryable(purpose);
                throw BizException.notReady("文件尚未上传完成，请稍后重试", 2);
            }
            byte[] bytes = bytesOpt.get();
            if (bytes.length == 0 || bytes.length > maxBytes) {
                return rejectedUpload(asset, "文件大小超过允许范围");
            }
            if (bytes.length != asset.getDeclaredBytes()) {
                return rejectedUpload(asset, "文件字节数与声明不一致");
            }
            String actualSha = sha256(bytes);
            if (!actualSha.equals(asset.getDeclaredSha256())) {
                return rejectedUpload(asset, "文件摘要与声明不一致");
            }
            String actualMime = MediaImageProcessor.detectMime(bytes);
            if (actualMime == null || !actualMime.equals(asset.getDeclaredMime())) {
                return rejectedUpload(asset, "文件真实格式与声明类型不一致");
            }
            String immutableKey =
                    "immutable/"
                            + asset.getId()
                            + "/"
                            + UUID.randomUUID().toString().replace("-", "");
            StoredObject copied;
            try {
                copied = storage.copy(asset.getQuarantineKey(), immutableKey);
            } catch (ObjectStorageException ex) {
                revertToPending(asset.getId());
                throw BizException.unavailable("对象存储暂不可用，请稍后重试");
            }
            MediaAssetEntity finalized =
                    transactions.execute(
                            status -> {
                                MediaAssetEntity locked = assetMapper.lockById(asset.getId());
                                LocalDateTime now = time.utcNow();
                                locked.setImmutableKey(immutableKey);
                                locked.setProviderVersionId(copied.versionId());
                                locked.setActualMime(actualMime);
                                locked.setActualBytes((long) bytes.length);
                                locked.setActualSha256(actualSha);
                                locked.setConfirmedAt(now);
                                locked.setUpdatedAt(now);
                                locked.setVersion(locked.getVersion() + 1);
                                assetMapper.updateById(locked);
                                ensureProcessJob(asset.getId(), now);
                                return locked;
                            });
            metrics.confirmSucceeded(purpose);
            try {
                // 已固化到不可变内部键，隔离区临时对象可以立刻回收；失败不影响已成功确认。
                storage.delete(asset.getQuarantineKey());
            } catch (ObjectStorageException ex) {
                metrics.cleanupFailure();
                // 后续临时对象清理任务/对账可补偿；此处不把成功固化的结果误报为失败。
            }
            return toAsset(finalized);
        } catch (BizException ex) {
            throw ex;
        } catch (ObjectStorageException ex) {
            revertToPending(asset.getId());
            metrics.confirmRetryable(purpose);
            throw BizException.unavailable("对象存储暂不可用，请稍后重试");
        }
    }

    public Asset getOwnAsset(CurrentActor actor, String mediaId) {
        requireActive(actor);
        MediaAssetEntity asset = assetMapper.selectById(mediaId);
        if (asset == null) {
            throw BizException.notFound();
        }
        requireOwner(actor, asset);
        return toAsset(asset);
    }

    private Asset rejectedUpload(MediaAssetEntity asset, String reason) {
        MediaAssetEntity rejected = reject(asset.getId(), reason, asset.getPurpose());
        metrics.confirmRejected(asset.getPurpose());
        return toAsset(rejected);
    }

    private MediaAssetEntity reject(String assetId, String reason, String purpose) {
        return transactions.execute(
                status -> {
                    MediaAssetEntity locked = assetMapper.lockById(assetId);
                    if ("PROCESSING".equals(locked.getState())
                            || "UPLOAD_PENDING".equals(locked.getState())) {
                        LocalDateTime now = time.utcNow();
                        locked.setState("REJECTED");
                        locked.setRejectReason(reason);
                        locked.setConfirmedAt(
                                locked.getConfirmedAt() == null ? now : locked.getConfirmedAt());
                        locked.setUpdatedAt(now);
                        locked.setVersion(locked.getVersion() + 1);
                        assetMapper.updateById(locked);
                    }
                    return locked;
                });
    }

    private void revertToPending(String assetId) {
        transactions.executeWithoutResult(
                status -> {
                    MediaAssetEntity locked = assetMapper.lockById(assetId);
                    if (locked != null && "PROCESSING".equals(locked.getState())) {
                        locked.setState("UPLOAD_PENDING");
                        locked.setConfirmedAt(null);
                        locked.setUpdatedAt(time.utcNow());
                        locked.setVersion(locked.getVersion() + 1);
                        assetMapper.updateById(locked);
                    }
                });
    }

    private void ensureProcessJob(String mediaId, LocalDateTime now) {
        String dedup = "PROCESS:" + mediaId;
        if (jobMapper.findByDedupKey(dedup) != null) {
            return;
        }
        MediaJobEntity job = new MediaJobEntity();
        job.setId("job_" + UUID.randomUUID().toString().replace("-", ""));
        job.setJobType("PROCESS");
        job.setDedupKey(dedup);
        job.setMediaId(mediaId);
        job.setPayloadJson(json.write(Map.of("mediaId", mediaId)));
        job.setState("PENDING");
        job.setAttempts(0);
        job.setNextAttemptAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        job.setVersion(1L);
        jobMapper.insert(job);
    }

    public Asset toAsset(MediaAssetEntity asset) {
        AssetState state;
        String previewUrl = null;
        String reason = null;
        switch (asset.getState()) {
            case "READY" -> {
                state = AssetState.READY;
                if (asset.getPreviewKey() != null) {
                    try {
                        previewUrl =
                                storage.presignGet(
                                        asset.getPreviewKey(),
                                        Duration.ofSeconds(
                                                properties.getMedia().getPreviewTtlSeconds()));
                    } catch (ObjectStorageException ex) {
                        previewUrl = null;
                    }
                }
            }
            case "REJECTED" -> {
                state = AssetState.REJECTED;
                reason = safeReason(asset.getRejectReason());
            }
            case "CLEANUP" -> {
                state = AssetState.REJECTED;
                reason = "上传凭证已失效，请重新上传";
            }
            default -> state = AssetState.PROCESSING;
        }
        return new Asset(asset.getId(), state, previewUrl, reason);
    }

    private static String safeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "图片未通过校验";
        }
        return reason.length() > 200 ? reason.substring(0, 200) : reason;
    }

    public static void requireActive(CurrentActor actor) {
        if (!actor.authenticated()) {
            throw BizException.unauthorized();
        }
        if (!actor.active()) {
            throw BizException.forbidden("FORBIDDEN", "账号当前不可执行该操作");
        }
    }

    private static void requireOwner(CurrentActor actor, MediaAssetEntity asset) {
        if (!actor.accountId().equals(asset.getOwnerId())) {
            throw BizException.forbidden("MEDIA_NOT_OWNED", "只能操作本人上传的图片");
        }
    }

    private static String safeSegment(String value) {
        String safe = value.replaceAll("[^A-Za-z0-9_-]", "_");
        return safe.length() > 40 ? safe.substring(0, 40) : safe;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
