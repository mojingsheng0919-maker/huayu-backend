package com.huayu.flowerisle.b.media.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.Roles;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.MediaUrls;
import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.api.MediaBindingFacade;
import com.huayu.flowerisle.b.media.api.MediaReadFacade;
import com.huayu.flowerisle.b.media.mapper.AssetBindingEntity;
import com.huayu.flowerisle.b.media.mapper.AssetBindingMapper;
import com.huayu.flowerisle.b.media.mapper.MediaAssetEntity;
import com.huayu.flowerisle.b.media.mapper.MediaAssetMapper;
import com.huayu.flowerisle.b.media.port.ObjectStorage;
import com.huayu.flowerisle.b.media.port.ObjectStorageException;
import com.huayu.flowerisle.b.security.CurrentActor;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Pic;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MediaBindingService implements MediaBindingFacade, MediaReadFacade {

    private final AssetBindingMapper bindingMapper;
    private final MediaAssetMapper assetMapper;
    private final ObjectStorage storage;
    private final MediaUrls urls;
    private final FlowerIsleProperties properties;
    private final com.huayu.flowerisle.b.common.TimeProvider time;

    public MediaBindingService(
            AssetBindingMapper bindingMapper,
            MediaAssetMapper assetMapper,
            ObjectStorage storage,
            MediaUrls urls,
            FlowerIsleProperties properties,
            com.huayu.flowerisle.b.common.TimeProvider time) {
        this.bindingMapper = bindingMapper;
        this.assetMapper = assetMapper;
        this.storage = storage;
        this.urls = urls;
        this.properties = properties;
        this.time = time;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bind(
            CurrentActor actor,
            List<String> assetIds,
            ContentKind kind,
            String targetId,
            long targetVersion) {
        MediaService.requireActive(actor);
        if (kind == null || targetId == null || targetId.isBlank() || targetVersion < 1) {
            throw BizException.validation("绑定目标非法");
        }
        List<String> requested = distinct(assetIds);
        List<AssetBindingEntity> existing =
                bindingMapper.lockByTargetVersion(kind.name(), targetId, targetVersion);
        if (!existing.isEmpty()) {
            Set<String> current = new HashSet<>();
            existing.forEach(binding -> current.add(binding.getAssetId()));
            if (current.equals(new HashSet<>(requested))) {
                return;
            }
            throw BizException.conflict("STATE_CONFLICT", "该版本已绑定不同的图片集合");
        }
        if (requested.isEmpty()) {
            return;
        }
        LocalDateTime now = time.utcNow();
        for (String assetId : requested) {
            MediaAssetEntity asset = assetMapper.selectById(assetId);
            if (asset == null) {
                throw BizException.notFound();
            }
            if (!actor.accountId().equals(asset.getOwnerId())) {
                throw BizException.forbidden("MEDIA_NOT_OWNED", "只能绑定本人上传的图片");
            }
            if (!kind.name().equals(asset.getPurpose())) {
                throw BizException.validation("mediaIds", "图片用途与目标内容不匹配");
            }
            if (!"READY".equals(asset.getState())) {
                throw BizException.notReady("图片尚未就绪，请稍后重试", 2);
            }
            AssetBindingEntity binding = new AssetBindingEntity();
            binding.setAssetId(assetId);
            binding.setTargetType(kind.name());
            binding.setTargetId(targetId);
            binding.setTargetVersion(targetVersion);
            binding.setBoundBy(actor.accountId());
            binding.setActivePublic(false);
            binding.setCreatedAt(now);
            binding.setUpdatedAt(now);
            binding.setVersion(1L);
            bindingMapper.insert(binding);
        }
    }

    @Override
    public List<String> boundAssetIds(ContentKind kind, String targetId, long targetVersion) {
        return bindingMapper.findByTargetVersion(kind.name(), targetId, targetVersion).stream()
                .map(AssetBindingEntity::getAssetId)
                .toList();
    }

    @Override
    public void requireReadyBindings(ContentKind kind, String targetId, long targetVersion) {
        for (AssetBindingEntity binding :
                bindingMapper.findByTargetVersion(kind.name(), targetId, targetVersion)) {
            MediaAssetEntity asset = assetMapper.selectById(binding.getAssetId());
            if (asset == null
                    || !"READY".equals(asset.getState())
                    || !kind.name().equals(asset.getPurpose())) {
                throw BizException.notReady("内容引用的图片尚未就绪，请稍后重试", 2);
            }
        }
    }

    @Override
    public Map<String, Pic> publicPics(Collection<String> mediaIds) {
        if (mediaIds == null || mediaIds.isEmpty()) {
            return Map.of();
        }
        List<MediaAssetEntity> assets =
                assetMapper.selectBatchIds(distinct(new ArrayList<>(mediaIds)));
        Map<String, MediaAssetEntity> byId = new LinkedHashMap<>();
        assets.forEach(asset -> byId.put(asset.getId(), asset));
        Map<String, Pic> result = new LinkedHashMap<>();
        for (String mediaId : mediaIds) {
            MediaAssetEntity asset = byId.get(mediaId);
            if (asset == null
                    || !"READY".equals(asset.getState())
                    || asset.getPublicKey() == null
                    || asset.getPublicKey().isBlank()) {
                continue;
            }
            String url = urls.publicUrl(asset.getPublicKey());
            if (url != null) {
                result.put(
                        mediaId,
                        new Pic(
                                mediaId,
                                url,
                                asset.getWidth() == null ? 0 : asset.getWidth(),
                                asset.getHeight() == null ? 0 : asset.getHeight(),
                                ""));
            }
        }
        return result;
    }

    @Override
    public Map<String, Pic> editorPreviews(CurrentActor actor, Collection<String> mediaIds) {
        MediaService.requireActive(actor);
        if (!actor.hasAnyRole(Roles.STAFF)) {
            throw BizException.forbidden("FORBIDDEN", "无权查看编辑图片");
        }
        if (mediaIds == null || mediaIds.isEmpty()) {
            return Map.of();
        }
        List<MediaAssetEntity> assets =
                assetMapper.selectBatchIds(distinct(new ArrayList<>(mediaIds)));
        Map<String, MediaAssetEntity> byId = new LinkedHashMap<>();
        assets.forEach(asset -> byId.put(asset.getId(), asset));
        Map<String, Pic> result = new LinkedHashMap<>();
        for (String mediaId : distinct(new ArrayList<>(mediaIds))) {
            MediaAssetEntity asset = byId.get(mediaId);
            if (asset == null
                    || !"READY".equals(asset.getState())
                    || asset.getPreviewKey() == null) {
                continue;
            }
            try {
                String url =
                        storage.presignGet(
                                asset.getPreviewKey(),
                                Duration.ofSeconds(properties.getMedia().getPreviewTtlSeconds()));
                result.put(
                        mediaId,
                        new Pic(
                                mediaId,
                                url,
                                asset.getWidth() == null ? 0 : asset.getWidth(),
                                asset.getHeight() == null ? 0 : asset.getHeight(),
                                ""));
            } catch (ObjectStorageException ex) {
                // 单个预览暂不可用时省略；私有编辑数据不回退到公共地址。
            }
        }
        return result;
    }

    private static List<String> distinct(List<String> ids) {
        if (ids == null) {
            return List.of();
        }
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String id : ids) {
            if (id == null || id.isBlank()) {
                throw BizException.validation("mediaIds", "图片 ID 不能为空");
            }
            result.add(id);
        }
        if (result.size() > 100) {
            throw BizException.validation("mediaIds", "图片数量不能超过 100");
        }
        return new ArrayList<>(result);
    }
}
