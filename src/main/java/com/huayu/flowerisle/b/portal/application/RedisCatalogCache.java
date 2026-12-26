package com.huayu.flowerisle.b.portal.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.portal.infra.PortalMetrics;
import com.huayu.flowerisle.b.portal.port.CatalogCacheInvalidator;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerDetail;
import com.huayu.flowerisle.b.species.mapper.SpeciesEntity;
import com.huayu.flowerisle.b.species.mapper.SpeciesMapper;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialDetail;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** 仅缓存公开可重建详情，key 由公开 slug/ID 组成；TTL 加随机抖动，空值短缓存。 Redis 异常时公开读有限回源 DB；私有数据永不进入此缓存。 */
@Component
public class RedisCatalogCache implements CatalogCacheInvalidator {

    private static final Logger log = LoggerFactory.getLogger(RedisCatalogCache.class);
    private static final String NULL_SENTINEL = "__NULL__";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final FlowerIsleProperties properties;
    private final PortalMetrics metrics;
    private final SpeciesMapper speciesMapper;

    public RedisCatalogCache(
            StringRedisTemplate redis,
            ObjectMapper objectMapper,
            FlowerIsleProperties properties,
            PortalMetrics metrics,
            SpeciesMapper speciesMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.metrics = metrics;
        this.speciesMapper = speciesMapper;
    }

    public CacheLookup<FlowerDetail> lookupSpecies(String slug) {
        return lookup(keySpecies(slug), FlowerDetail.class);
    }

    public CacheLookup<TutorialDetail> lookupTutorial(String id) {
        return lookup(keyTutorial(id), TutorialDetail.class);
    }

    public void storeSpecies(String slug, FlowerDetail detail) {
        store(keySpecies(slug), detail, normalTtl());
    }

    public void storeSpeciesNull(String slug) {
        store(
                keySpecies(slug),
                null,
                Duration.ofSeconds(properties.getCatalog().getNullCacheSeconds()));
    }

    public void storeTutorial(String id, TutorialDetail detail) {
        store(keyTutorial(id), detail, normalTtl());
    }

    public void storeTutorialNull(String id) {
        store(
                keyTutorial(id),
                null,
                Duration.ofSeconds(properties.getCatalog().getNullCacheSeconds()));
    }

    @Override
    public void evictSpecies(String slug) {
        delete(keySpecies(slug));
    }

    @Override
    public void evictSpeciesById(String id) {
        SpeciesEntity entity = speciesMapper.selectById(id);
        if (entity != null) {
            delete(keySpecies(entity.getSlug()));
        }
    }

    @Override
    public void evictTutorial(String id) {
        delete(keyTutorial(id));
    }

    private <T> CacheLookup<T> lookup(String key, Class<T> type) {
        if (!properties.getCatalog().isCacheEnabled()) {
            return CacheLookup.miss();
        }
        try {
            String raw = redis.opsForValue().get(key);
            if (raw == null) {
                metrics.cache("miss");
                return CacheLookup.miss();
            }
            if (NULL_SENTINEL.equals(raw)) {
                metrics.cache("null_hit");
                return CacheLookup.nullHit();
            }
            metrics.cache("hit");
            return CacheLookup.hit(objectMapper.readValue(raw, type));
        } catch (DataAccessException ex) {
            metrics.cache("redis_error");
            log.warn("public catalog cache read failed key={}", key);
            return CacheLookup.miss();
        } catch (Exception ex) {
            metrics.cache("decode_error");
            log.warn("public catalog cache decode failed key={}", key);
            delete(key);
            return CacheLookup.miss();
        }
    }

    private void store(String key, Object value, Duration ttl) {
        if (!properties.getCatalog().isCacheEnabled()) {
            return;
        }
        try {
            String raw = value == null ? NULL_SENTINEL : objectMapper.writeValueAsString(value);
            redis.opsForValue().set(key, raw, ttl);
        } catch (DataAccessException ex) {
            metrics.cache("redis_error");
            log.warn("public catalog cache write failed key={}", key);
        } catch (Exception ex) {
            metrics.cache("encode_error");
            log.warn("public catalog cache encode failed key={}", key);
        }
    }

    private void delete(String key) {
        if (!properties.getCatalog().isCacheEnabled()) {
            return;
        }
        try {
            redis.delete(key);
        } catch (DataAccessException ex) {
            metrics.cache("evict_failed");
            log.warn("public catalog cache eviction failed key={}", key);
        }
    }

    private Duration normalTtl() {
        long jitter =
                properties.getCatalog().getCacheJitterSeconds() <= 0
                        ? 0
                        : ThreadLocalRandom.current()
                                .nextLong(properties.getCatalog().getCacheJitterSeconds() + 1);
        return Duration.ofSeconds(properties.getCatalog().getCacheTtlSeconds() + jitter);
    }

    private static String keySpecies(String slug) {
        return "fi:b:cache:species:" + slug;
    }

    private static String keyTutorial(String id) {
        return "fi:b:cache:tutorial:" + id;
    }

    public record CacheLookup<T>(boolean present, T value) {
        public static <T> CacheLookup<T> miss() {
            return new CacheLookup<>(false, null);
        }

        public static <T> CacheLookup<T> hit(T value) {
            return new CacheLookup<>(true, value);
        }

        public static <T> CacheLookup<T> nullHit() {
            return new CacheLookup<>(true, null);
        }

        public boolean isNullHit() {
            return present && value == null;
        }
    }
}
