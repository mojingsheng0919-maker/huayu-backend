package com.huayu.flowerisle.b.media.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.huayu.flowerisle.b.common.JsonSupport;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.infra.MediaMetrics;
import com.huayu.flowerisle.b.media.mapper.AssetBindingMapper;
import com.huayu.flowerisle.b.media.mapper.MediaAssetEntity;
import com.huayu.flowerisle.b.media.mapper.MediaAssetMapper;
import com.huayu.flowerisle.b.media.mapper.MediaJobEntity;
import com.huayu.flowerisle.b.media.mapper.MediaJobMapper;
import com.huayu.flowerisle.b.media.port.ObjectStorage;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MediaMaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(MediaMaintenanceService.class);

    private final MediaAssetMapper assetMapper;
    private final AssetBindingMapper bindingMapper;
    private final MediaJobMapper jobMapper;
    private final ObjectStorage storage;
    private final JsonSupport json;
    private final TimeProvider time;
    private final MediaMetrics metrics;
    private final FlowerIsleProperties properties;
    private final TransactionTemplate transactions;

    public MediaMaintenanceService(
            MediaAssetMapper assetMapper,
            AssetBindingMapper bindingMapper,
            MediaJobMapper jobMapper,
            ObjectStorage storage,
            JsonSupport json,
            TimeProvider time,
            MediaMetrics metrics,
            FlowerIsleProperties properties,
            PlatformTransactionManager transactionManager) {
        this.assetMapper = assetMapper;
        this.bindingMapper = bindingMapper;
        this.jobMapper = jobMapper;
        this.storage = storage;
        this.json = json;
        this.time = time;
        this.metrics = metrics;
        this.properties = properties;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** 24h 以前仍未确认且从未绑定的隔离区对象进入清理队列；已绑定草稿永不在此清理。 */
    public int enqueueStaleUploads(int limit) {
        LocalDateTime cutoff =
                time.utcNow().minusHours(properties.getMedia().getTempRetentionHours());
        List<MediaAssetEntity> stale = assetMapper.findStaleUnbound(cutoff, limit);
        int queued = 0;
        for (MediaAssetEntity candidate : stale) {
            Boolean added =
                    transactions.execute(
                            status -> {
                                MediaAssetEntity locked = assetMapper.lockById(candidate.getId());
                                if (locked == null
                                        || !"UPLOAD_PENDING".equals(locked.getState())
                                        || bindingMapper.countByAsset(locked.getId()) > 0) {
                                    return false;
                                }
                                LocalDateTime now = time.utcNow();
                                locked.setState("CLEANUP");
                                locked.setUpdatedAt(now);
                                locked.setVersion(locked.getVersion() + 1);
                                assetMapper.updateById(locked);
                                String dedup = "CLEANUP:QUARANTINE:" + locked.getId();
                                if (jobMapper.findByDedupKey(dedup) != null) {
                                    return false;
                                }
                                MediaJobEntity job = new MediaJobEntity();
                                job.setId("job_" + UUID.randomUUID().toString().replace("-", ""));
                                job.setJobType("CLEANUP");
                                job.setDedupKey(dedup);
                                job.setMediaId(locked.getId());
                                Map<String, Object> payload = new LinkedHashMap<>();
                                payload.put("assetId", locked.getId());
                                payload.put("quarantineKey", locked.getQuarantineKey());
                                job.setPayloadJson(json.write(payload));
                                job.setState("PENDING");
                                job.setAttempts(0);
                                job.setNextAttemptAt(now);
                                job.setCreatedAt(now);
                                job.setUpdatedAt(now);
                                job.setVersion(1L);
                                jobMapper.insert(job);
                                return true;
                            });
            if (Boolean.TRUE.equals(added)) {
                queued++;
            }
        }
        return queued;
    }

    /** 日常对账：公开地址对应的对象是否仍存在、是否有死信、是否有陈旧临时对象。 */
    public ReconciliationReport reconcile() {
        List<MediaAssetEntity> publicAssets =
                assetMapper.selectList(
                        new LambdaQueryWrapper<MediaAssetEntity>()
                                .isNotNull(MediaAssetEntity::getPublicKey));
        List<String> missing = new ArrayList<>();
        for (MediaAssetEntity asset : publicAssets) {
            try {
                if (storage.head(asset.getPublicKey()).isEmpty()) {
                    missing.add(asset.getId());
                    metrics.degraded("public_object_missing");
                    log.error("public object missing assetId={}", asset.getId());
                }
            } catch (RuntimeException ex) {
                metrics.degraded("reconciliation_storage_unavailable");
                log.warn("reconciliation storage probe failed assetId={}", asset.getId());
            }
        }
        Long deadJobs =
                jobMapper.selectCount(
                        new LambdaQueryWrapper<MediaJobEntity>()
                                .eq(MediaJobEntity::getState, "DEAD"));
        LocalDateTime cutoff =
                time.utcNow().minusHours(properties.getMedia().getTempRetentionHours());
        int stalePending = assetMapper.findStaleUnbound(cutoff, 100).size();
        return new ReconciliationReport(
                publicAssets.size(),
                List.copyOf(missing),
                deadJobs == null ? 0 : deadJobs,
                stalePending);
    }

    public record ReconciliationReport(
            int checkedPublicAssets,
            List<String> missingPublicAssetIds,
            long deadJobs,
            int staleUnboundUploads) {}
}
