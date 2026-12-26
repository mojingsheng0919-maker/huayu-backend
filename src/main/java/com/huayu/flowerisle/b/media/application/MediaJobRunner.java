package com.huayu.flowerisle.b.media.application;

import com.huayu.flowerisle.b.common.JsonSupport;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.MediaUrls;
import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.infra.ImageRejectedException;
import com.huayu.flowerisle.b.media.infra.MediaImageProcessor;
import com.huayu.flowerisle.b.media.infra.MediaImageProcessor.ProcessedImage;
import com.huayu.flowerisle.b.media.infra.MediaMetrics;
import com.huayu.flowerisle.b.media.mapper.AssetBindingEntity;
import com.huayu.flowerisle.b.media.mapper.AssetBindingMapper;
import com.huayu.flowerisle.b.media.mapper.MediaAssetEntity;
import com.huayu.flowerisle.b.media.mapper.MediaAssetMapper;
import com.huayu.flowerisle.b.media.mapper.MediaJobEntity;
import com.huayu.flowerisle.b.media.mapper.MediaJobMapper;
import com.huayu.flowerisle.b.media.port.CdnPurgeClient;
import com.huayu.flowerisle.b.media.port.CdnPurgeClient.PurgeReceipt;
import com.huayu.flowerisle.b.media.port.ContentReleaseEligibilityPort;
import com.huayu.flowerisle.b.media.port.ObjectStorage;
import com.huayu.flowerisle.b.portal.port.CatalogCacheInvalidator;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 持久媒体任务执行器；调度器和测试都调用 runOnce，不在数据库事务内做对象存储/CDN 网络访问。 */
@Component
public class MediaJobRunner {

    private static final Logger log = LoggerFactory.getLogger(MediaJobRunner.class);
    private static final int MAX_ATTEMPTS = 4;
    private static final int[] RETRY_MINUTES = {1, 5, 15};

    private final MediaJobMapper jobMapper;
    private final MediaAssetMapper assetMapper;
    private final AssetBindingMapper bindingMapper;
    private final ObjectStorage storage;
    private final MediaImageProcessor imageProcessor;
    private final MediaReleaseCoordinator releaseCoordinator;
    private final ContentReleaseEligibilityPort eligibility;
    private final CatalogCacheInvalidator cacheInvalidator;
    private final CdnPurgeClient cdnPurgeClient;
    private final MediaUrls mediaUrls;
    private final MediaMetrics metrics;
    private final FlowerIsleProperties properties;
    private final TimeProvider time;
    private final JsonSupport json;
    private final TransactionTemplate transactions;

    public MediaJobRunner(
            MediaJobMapper jobMapper,
            MediaAssetMapper assetMapper,
            AssetBindingMapper bindingMapper,
            ObjectStorage storage,
            MediaImageProcessor imageProcessor,
            MediaReleaseCoordinator releaseCoordinator,
            ContentReleaseEligibilityPort eligibility,
            CatalogCacheInvalidator cacheInvalidator,
            CdnPurgeClient cdnPurgeClient,
            MediaUrls mediaUrls,
            MediaMetrics metrics,
            FlowerIsleProperties properties,
            TimeProvider time,
            JsonSupport json,
            PlatformTransactionManager transactionManager) {
        this.jobMapper = jobMapper;
        this.assetMapper = assetMapper;
        this.bindingMapper = bindingMapper;
        this.storage = storage;
        this.imageProcessor = imageProcessor;
        this.releaseCoordinator = releaseCoordinator;
        this.eligibility = eligibility;
        this.cacheInvalidator = cacheInvalidator;
        this.cdnPurgeClient = cdnPurgeClient;
        this.mediaUrls = mediaUrls;
        this.metrics = metrics;
        this.properties = properties;
        this.time = time;
        this.json = json;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** 返回本轮成功完成的任务数，便于测试与指标验证。 */
    public int runOnce() {
        LocalDateTime now = time.utcNow();
        List<MediaJobEntity> candidates =
                jobMapper.findClaimable(now, properties.getMedia().getWorkerBatchSize());
        int completed = 0;
        for (MediaJobEntity candidate : candidates) {
            LocalDateTime lease = now.plusSeconds(properties.getMedia().getLeaseSeconds());
            Boolean claimed =
                    transactions.execute(
                            status ->
                                    jobMapper.claim(
                                                    candidate.getId(),
                                                    candidate.getVersion(),
                                                    now,
                                                    lease)
                                            == 1);
            if (!Boolean.TRUE.equals(claimed)) {
                continue;
            }
            try {
                handle(candidate);
                transactions.executeWithoutResult(
                        status -> jobMapper.succeed(candidate.getId(), time.utcNow()));
                completed++;
            } catch (RuntimeException ex) {
                failure(candidate, ex);
            }
        }
        return completed;
    }

    private void handle(MediaJobEntity job) {
        switch (job.getJobType()) {
            case "PROCESS" -> handleProcess(job);
            case "RELEASE" -> handleRelease(job);
            case "CLEANUP" -> handleCleanup(job);
            default -> throw new IllegalArgumentException("unknown media job type");
        }
    }

    private void handleProcess(MediaJobEntity job) {
        MediaAssetEntity asset = assetMapper.selectById(job.getMediaId());
        if (asset == null || !"PROCESSING".equals(asset.getState())) {
            return;
        }
        if (asset.getImmutableKey() == null || asset.getActualSha256() == null) {
            throw new IllegalStateException("immutable asset is not finalized");
        }
        byte[] original =
                storage.getBytes(asset.getImmutableKey())
                        .orElseThrow(() -> new IllegalStateException("immutable object missing"));
        try {
            ProcessedImage processed = imageProcessor.process(original, asset.getActualMime());
            String previewKey = "preview/" + asset.getId() + "/" + asset.getActualSha256() + ".jpg";
            String stagedKey = "staging/" + asset.getId() + "/" + asset.getActualSha256() + ".jpg";
            storage.putBytes(previewKey, processed.previewBytes(), "image/jpeg");
            storage.putBytes(stagedKey, processed.publicBytes(), "image/jpeg");
            LocalDateTime now = time.utcNow();
            transactions.executeWithoutResult(
                    status -> {
                        MediaAssetEntity locked = assetMapper.lockById(asset.getId());
                        if (locked == null || !"PROCESSING".equals(locked.getState())) {
                            return;
                        }
                        locked.setPreviewKey(previewKey);
                        locked.setStagedPublicKey(stagedKey);
                        locked.setActualMime(processed.actualMime());
                        locked.setWidth(processed.sourceWidth());
                        locked.setHeight(processed.sourceHeight());
                        locked.setState("READY");
                        locked.setRejectReason(null);
                        locked.setProcessedAt(now);
                        locked.setUpdatedAt(now);
                        locked.setVersion(locked.getVersion() + 1);
                        assetMapper.updateById(locked);
                    });
            if (asset.getConfirmedAt() != null) {
                Duration elapsed =
                        Duration.between(
                                asset.getConfirmedAt().toInstant(ZoneOffset.UTC),
                                now.toInstant(ZoneOffset.UTC));
                metrics.processingFinished("READY", elapsed);
            }
        } catch (ImageRejectedException ex) {
            transactions.executeWithoutResult(
                    status -> {
                        MediaAssetEntity locked = assetMapper.lockById(asset.getId());
                        if (locked != null && "PROCESSING".equals(locked.getState())) {
                            LocalDateTime now = time.utcNow();
                            locked.setState("REJECTED");
                            locked.setRejectReason(ex.getMessage());
                            locked.setProcessedAt(now);
                            locked.setUpdatedAt(now);
                            locked.setVersion(locked.getVersion() + 1);
                            assetMapper.updateById(locked);
                        }
                    });
            metrics.processingFinished("REJECTED", Duration.ZERO);
        }
    }

    private void handleRelease(MediaJobEntity job) {
        ContentKind kind = ContentKind.valueOf(job.getTargetType());
        String targetId = job.getTargetId();
        long version = job.getTargetVersion();
        if (!eligibility.isPublicAtRevision(kind, targetId, version)) {
            return;
        }
        List<AssetBindingEntity> bindings =
                bindingMapper.findByTargetVersion(kind.name(), targetId, version);
        if (bindings.isEmpty()) {
            return;
        }
        Map<String, MediaAssetEntity> assets = new HashMap<>();
        List<String> assetIds = new ArrayList<>();
        for (AssetBindingEntity binding : bindings) {
            assetIds.add(binding.getAssetId());
        }
        for (MediaAssetEntity asset : assetMapper.selectBatchIds(assetIds)) {
            assets.put(asset.getId(), asset);
        }
        Set<String> keep = new HashSet<>(assetIds);
        for (String assetId : assetIds) {
            MediaAssetEntity asset = assets.get(assetId);
            if (asset == null
                    || !"READY".equals(asset.getState())
                    || asset.getStagedPublicKey() == null
                    || asset.getActualSha256() == null) {
                throw new RetryableJobException("media not ready for release");
            }
            String publicKey =
                    asset.getPublicKey() != null
                            ? asset.getPublicKey()
                            : "public/" + asset.getId() + "/" + asset.getActualSha256() + ".jpg";
            if (storage.head(publicKey).isEmpty()) {
                storage.copy(asset.getStagedPublicKey(), publicKey);
            }
            asset.setPublicKey(publicKey);
        }
        Boolean released =
                transactions.execute(
                        status -> {
                            List<AssetBindingEntity> active =
                                    bindingMapper.lockActiveForTarget(kind.name(), targetId);
                            long activeVersion =
                                    active.stream()
                                            .mapToLong(AssetBindingEntity::getTargetVersion)
                                            .max()
                                            .orElse(0L);
                            if (activeVersion > version) {
                                return false;
                            }
                            if (!eligibility.isPublicAtRevision(kind, targetId, version)) {
                                return false;
                            }
                            LocalDateTime now = time.utcNow();
                            bindingMapper.deactivateTarget(kind.name(), targetId, now);
                            for (MediaAssetEntity orphan :
                                    assetMapper.findOrphansAfterTargetHidden(
                                            kind.name(), targetId)) {
                                if (keep.contains(orphan.getId())) {
                                    continue;
                                }
                                String oldKey = orphan.getPublicKey();
                                if (oldKey != null
                                        && assetMapper.clearPublicKey(orphan.getId(), oldKey, now)
                                                == 1) {
                                    releaseCoordinator.ensureCleanupJob(
                                            orphan.getId(), oldKey, now);
                                }
                            }
                            for (String assetId : assetIds) {
                                MediaAssetEntity locked = assetMapper.lockById(assetId);
                                if (locked == null || !"READY".equals(locked.getState())) {
                                    throw new RetryableJobException("asset state changed");
                                }
                                String publicKey = assets.get(assetId).getPublicKey();
                                if (locked.getPublicKey() == null) {
                                    assetMapper.setPublicKey(assetId, publicKey, now);
                                }
                                bindingMapper.activate(
                                        assetId, kind.name(), targetId, version, now);
                            }
                            return true;
                        });
        if (Boolean.TRUE.equals(released)) {
            evictCache(kind, targetId);
        }
    }

    private void handleCleanup(MediaJobEntity job) {
        CleanupPayload payload = json.read(job.getPayloadJson(), CleanupPayload.class);
        if (payload == null) {
            return;
        }
        if (payload.quarantineKey() != null && !payload.quarantineKey().isBlank()) {
            storage.delete(payload.quarantineKey());
        }
        if (payload.publicKey() != null && !payload.publicKey().isBlank()) {
            // 撤回后又重新发布：旧清理任务不能误删再次生效的同一公共对象。
            MediaAssetEntity current = assetMapper.selectById(job.getMediaId());
            if (current != null && payload.publicKey().equals(current.getPublicKey())) {
                log.info("skip stale cleanup for re-released assetId={}", job.getMediaId());
                return;
            }
            storage.delete(payload.publicKey());
            String publicUrl = mediaUrls.publicUrl(payload.publicKey());
            PurgeReceipt receipt = cdnPurgeClient.purge(publicUrl);
            if (receipt == null || !receipt.purged()) {
                throw new RetryableJobException("cdn purge was not acknowledged");
            }
            log.info(
                    "media cleanup completed assetId={} purgeMode={} purgeRef={}",
                    job.getMediaId(),
                    receipt.mode(),
                    receipt.reference());
        }
    }

    private void failure(MediaJobEntity job, RuntimeException ex) {
        int attempts = (job.getAttempts() == null ? 0 : job.getAttempts()) + 1;
        LocalDateTime now = time.utcNow();
        String error = safeError(ex);
        transactions.executeWithoutResult(
                status -> {
                    if (attempts >= MAX_ATTEMPTS) {
                        jobMapper.dead(job.getId(), error, now);
                    } else {
                        int delay = RETRY_MINUTES[Math.min(attempts - 1, RETRY_MINUTES.length - 1)];
                        jobMapper.retry(job.getId(), now.plusMinutes(delay), error, now);
                    }
                });
        if (attempts >= MAX_ATTEMPTS) {
            metrics.jobDead(job.getJobType());
        }
        if ("CLEANUP".equals(job.getJobType())) {
            metrics.cleanupFailure();
        }
        log.warn(
                "media job attempt failed jobId={} jobType={} attempt={} errorType={}",
                job.getId(),
                job.getJobType(),
                attempts,
                ex.getClass().getSimpleName());
    }

    private static String safeError(RuntimeException ex) {
        String value = ex.getClass().getSimpleName();
        if (ex instanceof RetryableJobException && ex.getMessage() != null) {
            value = value + ": " + ex.getMessage();
        }
        return value.length() > 300 ? value.substring(0, 300) : value;
    }

    private void evictCache(ContentKind kind, String targetId) {
        try {
            if (kind == ContentKind.SPECIES) {
                cacheInvalidator.evictSpeciesById(targetId);
            } else if (kind == ContentKind.TEMPLATE) {
                cacheInvalidator.evictTutorial(targetId);
            }
        } catch (RuntimeException ex) {
            log.warn(
                    "cache eviction after media release failed kind={} targetId={}",
                    kind,
                    targetId);
        }
    }

    private record CleanupPayload(String assetId, String publicKey, String quarantineKey) {}

    private static class RetryableJobException extends RuntimeException {
        RetryableJobException(String message) {
            super(message);
        }
    }
}
