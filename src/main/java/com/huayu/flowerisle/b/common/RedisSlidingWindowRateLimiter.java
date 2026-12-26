package com.huayu.flowerisle.b.common;

import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.security.CurrentActor;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** Redis ZSET + Lua 的原子滑动窗口；Redis 不可用时敏感接口失败关闭。 */
@Component
public class RedisSlidingWindowRateLimiter {

    private static final DefaultRedisScript<Long> SCRIPT =
            new DefaultRedisScript<>(
                    """
                    local key = KEYS[1]
                    local now = tonumber(ARGV[1])
                    local window = tonumber(ARGV[2])
                    local limit = tonumber(ARGV[3])
                    local member = ARGV[4]
                    redis.call('ZREMRANGEBYSCORE', key, '-inf', now - window)
                    local count = redis.call('ZCARD', key)
                    if count >= limit then
                      local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
                      local retry = tonumber(oldest[2]) + window - now
                      if retry < 1 then retry = 1 end
                      return -retry
                    end
                    redis.call('ZADD', key, now, member)
                    redis.call('PEXPIRE', key, window)
                    return 0
                    """,
                    Long.class);

    private final StringRedisTemplate redis;
    private final FlowerIsleProperties properties;
    private final TimeProvider time;

    public RedisSlidingWindowRateLimiter(
            StringRedisTemplate redis, FlowerIsleProperties properties, TimeProvider time) {
        this.redis = redis;
        this.properties = properties;
        this.time = time;
    }

    public void checkUploadPolicy(CurrentActor actor) {
        long windowMs = properties.getRateLimit().getUploadWindowSeconds() * 1000L;
        int limit = properties.getRateLimit().getUploadMaxRequests();
        String key = "fi:b:rl:upload-policy:" + actor.accountId();
        long nowMs = time.instant().toEpochMilli();
        Long result;
        try {
            result =
                    redis.execute(
                            SCRIPT,
                            List.of(key),
                            String.valueOf(nowMs),
                            String.valueOf(windowMs),
                            String.valueOf(limit),
                            nowMs + ":" + UUID.randomUUID());
        } catch (DataAccessException ex) {
            throw BizException.unavailable("频控服务暂不可用，请稍后重试");
        }
        if (result != null && result < 0) {
            throw BizException.rateLimited((int) Math.max(1, (-result + 999) / 1000));
        }
    }
}

