package com.huayu.flowerisle.b.media.application;

import com.huayu.flowerisle.b.common.JsonSupport;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.mapper.AssetBindingEntity;
import com.huayu.flowerisle.b.media.mapper.AssetBindingMapper;
import com.huayu.flowerisle.b.media.mapper.MediaAssetEntity;
import com.huayu.flowerisle.b.media.mapper.MediaAssetMapper;
import com.huayu.flowerisle.b.media.mapper.MediaJobEntity;
import com.huayu.flowerisle.b.media.mapper.MediaJobMapper;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 在业务事务内完成数据库侧的发布/撤回状态变化并登记持久任务；不在事务内访问对象存储或 CDN。 */
@Component
public class MediaReleaseCoordinator {

    private final AssetBindingMapper bindingMapper;
    private final MediaAssetMapper assetMapper;
    private final MediaJobMapper jobMapper;
    private final JsonSupport json;
    private final TimeProvider time;

    public MediaReleaseCoordinator(
            AssetBindingMapper bindingMapper,
            MediaAssetMapper assetMapper,
            MediaJobMapper jobMapper,
            JsonSupport json,
            TimeProvider time) {
        this.bindingMapper = bindingMapper;
        this.assetMapper = assetMapper;
        this.jobMapper = jobMapper;
        this.json = json;
        this.time = time;
    }

    /** 内容发布/切换版本：先撤旧版非复用公共地址，再登记新版衍生图发布任务。 */
    public void prepareNewVersion(ContentKind kind, String targetId, long version) {
        LocalDateTime now = time.utcNow();
        List<AssetBindingEntity> newBindings =
                bindingMapper.lockByTargetVersion(kind.name(), targetId, version);
        Set<String> keep =
                newBindings.stream()
                        .map(AssetBindingEntity::getAssetId)
                        .collect(Collectors.toSet());
        bindingMapper.deactivateTarget(kind.name(), targetId, now);
        for (MediaAssetEntity orphan :
                assetMapper.findOrphansAfterTargetHidden(kind.name(), targetId)) {
            if (keep.contains(orphan.getId())) {
                continue;
            }
            String oldKey = orphan.getPublicKey();
            if (oldKey != null && assetMapper.clearPublicKey(orphan.getId(), oldKey, now) == 1) {
                ensureCleanupJob(orphan.getId(), oldKey, now);
            }
        }
        ensureReleaseJob(kind, targetId, version, now);
    }

    /** 下架/撤回：数据库事务内立即令所有公开绑定和 public_key 失效，再登记对象/CDN 清理。 */
    public void revokeTarget(ContentKind kind, String targetId) {
        LocalDateTime now = time.utcNow();
        bindingMapper.deactivateTarget(kind.name(), targetId, now);
        for (MediaAssetEntity orphan :
                assetMapper.findOrphansAfterTargetHidden(kind.name(), targetId)) {
            String oldKey = orphan.getPublicKey();
            if (oldKey != null && assetMapper.clearPublicKey(orphan.getId(), oldKey, now) == 1) {
                ensureCleanupJob(orphan.getId(), oldKey, now);
            }
        }
    }

    public MediaJobEntity ensureReleaseJob(
            ContentKind kind, String targetId, long version, LocalDateTime now) {
        String dedup = "RELEASE:" + kind.name() + ":" + targetId + ":" + version;
        MediaJobEntity existing = jobMapper.findByDedupKey(dedup);
        if (existing != null) {
            if ("SUCCEEDED".equals(existing.getState()) || "DEAD".equals(existing.getState())) {
                existing.setState("PENDING");
                existing.setAttempts(0);
                existing.setNextAttemptAt(now);
                existing.setLeaseUntil(null);
                existing.setLastError(null);
                existing.setUpdatedAt(now);
                existing.setVersion(existing.getVersion() + 1);
                jobMapper.updateById(existing);
            }
            return existing;
        }
        MediaJobEntity job = new MediaJobEntity();
        job.setId("job_" + UUID.randomUUID().toString().replace("-", ""));
        job.setJobType("RELEASE");
        job.setDedupKey(dedup);
        job.setTargetType(kind.name());
        job.setTargetId(targetId);
        job.setTargetVersion(version);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetType", kind.name());
        payload.put("targetId", targetId);
        payload.put("targetVersion", version);
        job.setPayloadJson(json.write(payload));
        job.setState("PENDING");
        job.setAttempts(0);
        job.setNextAttemptAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        job.setVersion(1L);
        jobMapper.insert(job);
        return job;
    }

    public void ensureCleanupJob(String assetId, String publicKey, LocalDateTime now) {
        String dedup = "CLEANUP:" + assetId + ":" + publicKey;
        MediaJobEntity existing = jobMapper.findByDedupKey(dedup);
        if (existing != null) {
            if ("SUCCEEDED".equals(existing.getState()) || "DEAD".equals(existing.getState())) {
                existing.setState("PENDING");
                existing.setAttempts(0);
                existing.setNextAttemptAt(now);
                existing.setLeaseUntil(null);
                existing.setLastError(null);
                existing.setUpdatedAt(now);
                existing.setVersion(existing.getVersion() + 1);
                jobMapper.updateById(existing);
            }
            return;
        }
        MediaJobEntity job = new MediaJobEntity();
        job.setId("job_" + UUID.randomUUID().toString().replace("-", ""));
        job.setJobType("CLEANUP");
        job.setDedupKey(dedup);
        job.setMediaId(assetId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("assetId", assetId);
        payload.put("publicKey", publicKey);
        job.setPayloadJson(json.write(payload));
        job.setState("PENDING");
        job.setAttempts(0);
        job.setNextAttemptAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        job.setVersion(1L);
        jobMapper.insert(job);
    }
}
