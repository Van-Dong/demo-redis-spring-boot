package com.dongnv.demo_redis.service;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.util.Collections;

@Component
public class RedisClient {
    private final RedisTemplate<String, Object> redisTemplate;

    public RedisClient(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    // -------------------- Các thao tác giá trị --------------------
    public void set(String key, Object value) {
        Objects.requireNonNull(key, "key must not be null");
        redisTemplate.opsForValue().set(key, value);
    }

    public void set(String key, Object value, Duration ttl) {
        Objects.requireNonNull(key, "key must not be null");
        if (ttl == null) {
            set(key, value);
            return;
        }
        redisTemplate.opsForValue().set(key, value, ttl.toMillis(), TimeUnit.MILLISECONDS);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(String key, Class<T> type) {
        Objects.requireNonNull(key, "key must not be null");
        Object val = redisTemplate.opsForValue().get(key);
        if (val == null) return null;
        if (type.isInstance(val)) return (T) val;
        return null;
    }

    public boolean delete(String key) {
        Objects.requireNonNull(key, "key must not be null");
        return Boolean.TRUE.equals(redisTemplate.delete(key));
    }

    public boolean exists(String key) {
        Objects.requireNonNull(key, "key must not be null");
        Boolean has = redisTemplate.hasKey(key);
        return Boolean.TRUE.equals(has);
    }

    // -------------------- Bộ đếm nguyên tử (counters) --------------------
    public Long increment(String key, long delta) {
        Objects.requireNonNull(key, "key must not be null");
        return redisTemplate.opsForValue().increment(key, delta);
    }

    public Long decrement(String key, long delta) {
        return increment(key, -Math.abs(delta));
    }

    // -------------------- Các thao tác Hash --------------------
    public void putHash(String key, String hashKey, Object value) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(hashKey, "hashKey must not be null");
        redisTemplate.opsForHash().put(key, hashKey, value);
    }

    @SuppressWarnings("unchecked")
    public <T> T getHash(String key, String hashKey, Class<T> type) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(hashKey, "hashKey must not be null");
        Object val = redisTemplate.opsForHash().get(key, hashKey);
        if (val == null) return null;
        if (type.isInstance(val)) return (T) val;
        return null;
    }

    public Long deleteHash(String key, Object... hashKeys) {
        Objects.requireNonNull(key, "key must not be null");
        if (hashKeys == null || hashKeys.length == 0) return 0L;
        return redisTemplate.opsForHash().delete(key, hashKeys);
    }

    // -------------------- Các thao tác Key & tiện ích --------------------
    public Set<String> keys(String pattern) {
        if (pattern == null) return Collections.emptySet();
        Set<String> ks = redisTemplate.keys(pattern);
        return ks == null ? Collections.emptySet() : ks;
    }

    public boolean expire(String key, Duration ttl) {
        Objects.requireNonNull(key, "key must not be null");
        if (ttl == null) return false;
        return Boolean.TRUE.equals(redisTemplate.expire(key, ttl.toMillis(), TimeUnit.MILLISECONDS));
    }

    // -------------------- Khóa phân tán (Distributed lock) --------------------
    private static final String UNLOCK_LUA =
            "if redis.call('get', KEYS[1]) == ARGV[1] then " +
            "return redis.call('del', KEYS[1]) else return 0 end";

    /**
     * Cố gắng lấy một khóa cho `key` với `ownerId` và TTL truyền vào.
     * Trả về true nếu đã lấy được khóa.
     */
    public boolean tryLock(String key, String ownerId, Duration ttl) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        Objects.requireNonNull(ttl, "ttl must not be null");
        return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(key, ownerId, ttl.toMillis(), TimeUnit.MILLISECONDS));
    }

    /**
     * Giải phóng khóa chỉ khi giá trị hiện tại khớp `ownerId`. Trả về true nếu đã giải phóng thành công.
     */
    public boolean unlock(String key, String ownerId) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(UNLOCK_LUA);
        script.setResultType(Long.class);

        Long res = redisTemplate.execute(script, Collections.singletonList(key), ownerId);
        return res != null && res > 0;
    }
}
