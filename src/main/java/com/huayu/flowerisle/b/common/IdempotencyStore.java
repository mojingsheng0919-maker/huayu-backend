package com.huayu.flowerisle.b.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.security.CurrentActor;
import com.huayu.flowerisle.b.species.mapper.ContentIdempotencyEntity;
import com.huayu.flowerisle.b.species.mapper.ContentIdempotencyMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 发布/新建幂等：Redis SETNX 抢同一操作锁，数据库 (actor, operation, key) 唯一保存成功结果 24h。 调用方必须在 Spring
 * 事务内调用；数据库记录与业务写入同事务提交/回滚。
 */
@Component
public class IdempotencyStore {

    private final StringRedisTemplate redis;
    private final ContentIdempotencyMapper mapper;
    private final FlowerIsleProperties properties;
    private final TimeProvider time;
    private final ObjectMapper objectMapper;

    public IdempotencyStore(
            StringRedisTemplate redis,
            ContentIdempotencyMapper mapper,
            FlowerIsleProperties properties,
            TimeProvider time,
            ObjectMapper objectMapper) {
        this.redis = redis;
        this.mapper = mapper;
        this.properties = properties;
        this.time = time;
        this.objectMapper = objectMapper;
    }

    public IdempotentResult execute(
            CurrentActor actor,
            String operation,
            String rawKey,
            Object payload,
            Supplier<IdempotentResult> work) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("idempotent write requires an active transaction");
        }
        String key = rawKey == null ? "" : rawKey.trim();
        if (key.length() < 8 || key.length() > 128) {
            throw BizException.validation("Idempotency-Key", "长度必须为 8–128");
        }
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("idempotency payload serialization failed", ex);
        }
        String requestHash = sha256(operation + "\n" + actor.accountId() + "\n" + payloadJson);
        String redisKey = "fi:b:idem:" + operation + ":" + actor.accountId() + ":" + key;
        Boolean acquired;
        try {
            acquired =
                    redis.opsForValue()
                            .setIfAbsent(
                                    redisKey,
                                    "IN_PROGRESS",
                                    Duration.ofSeconds(
                                            properties.getIdempotency().getLockSeconds()));
        } catch (DataAccessException ex) {
            throw BizException.unavailable("幂等服务暂不可用，请稍后重试");
        }
        if (!Boolean.TRUE.equals(acquired)) {
            return inspectExisting(actor, operation, key, requestHash);
        }
        try {
            ContentIdempotencyEntity existing = mapper.lock(actor.accountId(), operation, key);
            if (existing != null && existing.getExpiresAt().isAfter(time.utcNow())) {
                return replay(existing, requestHash);
            }
            if (existing != null) {
                mapper.delete(actor.accountId(), operation, key);
            }
            IdempotentResult result = work.get();
            LocalDateTime now = time.utcNow();
            ContentIdempotencyEntity record = new ContentIdempotencyEntity();
            record.setActorId(actor.accountId());
            record.setOperation(operation);
            record.setIdemKey(key);
            record.setRequestHash(requestHash);
            record.setState("SUCCEEDED");
            record.setResourceId(result.id());
            record.setResourceVersion(result.version());
            record.setCreatedAt(now);
            record.setUpdatedAt(now);
            record.setExpiresAt(now.plusSeconds(properties.getIdempotency().getTtlSeconds()));
            mapper.insert(record);
            return result;
        } catch (RuntimeException ex) {
            try {
                redis.delete(redisKey);
            } catch (DataAccessException ignored) {
                // 原异常优先；锁会自然过期，不会放行并发写入。
            }
            throw ex;
        }
    }

    private IdempotentResult inspectExisting(
            CurrentActor actor, String operation, String key, String requestHash) {
        ContentIdempotencyEntity existing = mapper.lock(actor.accountId(), operation, key);
        if (existing != null && existing.getExpiresAt().isAfter(time.utcNow())) {
            return replay(existing, requestHash);
        }
        throw BizException.conflict("REQUEST_IN_PROGRESS", "相同请求正在处理中，请稍后按原键查询");
    }

    private static IdempotentResult replay(ContentIdempotencyEntity existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw BizException.conflict("IDEMPOTENCY_CONFLICT", "同一幂等键不能用于不同请求内容");
        }
        return new IdempotentResult(existing.getResourceId(), existing.getResourceVersion());
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
