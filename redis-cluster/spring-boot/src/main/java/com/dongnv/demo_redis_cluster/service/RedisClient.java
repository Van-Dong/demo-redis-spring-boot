package com.dongnv.demo_redis_cluster.service;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * RedisClient - các hàm thường dùng tương tác với Redis Cluster.
 *
 * <p><b>Lưu ý cluster:</b> Các lệnh multi-key (MGET, MSET, pipelines) chỉ hoạt động
 * khi tất cả key thuộc cùng một hash slot. Để tránh lỗi, các hàm ở đây chỉ thao
 * tác trên từng key đơn lẻ hoặc dùng hash tags nếu cần nhóm key vào cùng slot.</p>
 */
@Component
public class RedisClient {

    private final RedisTemplate<String, Object> redisTemplate;

    public RedisClient(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    // -------------------- Thao tác giá trị --------------------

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
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    // -------------------- Bộ đếm nguyên tử --------------------

    public Long increment(String key, long delta) {
        Objects.requireNonNull(key, "key must not be null");
        return redisTemplate.opsForValue().increment(key, delta);
    }

    public Long decrement(String key, long delta) {
        return increment(key, -Math.abs(delta));
    }

    // -------------------- Thao tác Hash --------------------

    public void putHash(String key, String hashKey, Object value) {
        Objects.requireNonNull(key, "key must not be null");
        redisTemplate.opsForHash().put(key, hashKey, value);
    }

    @SuppressWarnings("unchecked")
    public <T> T getHash(String key, String hashKey, Class<T> type) {
        Objects.requireNonNull(key, "key must not be null");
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

    // -------------------- Set operations --------------------

    public Long addToSet(String key, Object... values) {
        Objects.requireNonNull(key, "key must not be null");
        return redisTemplate.opsForSet().add(key, values);
    }

    public Long removeFromSet(String key, Object... values) {
        Objects.requireNonNull(key, "key must not be null");
        return redisTemplate.opsForSet().remove(key, values);
    }

    public Set<Object> setMembers(String key) {
        Objects.requireNonNull(key, "key must not be null");
        Set<Object> members = redisTemplate.opsForSet().members(key);
        return members != null ? members : Collections.emptySet();
    }

    // -------------------- Key & tiện ích --------------------

    public boolean expire(String key, Duration ttl) {
        Objects.requireNonNull(key, "key must not be null");
        if (ttl == null) return false;
        return Boolean.TRUE.equals(redisTemplate.expire(key, ttl.toMillis(), TimeUnit.MILLISECONDS));
    }

    // -------------------- Khóa phân tán --------------------

    private static final String UNLOCK_LUA =
            "if redis.call('get', KEYS[1]) == ARGV[1] then " +
            "return redis.call('del', KEYS[1]) else return 0 end";

    /**
     * Thử lấy khóa. Trả về true nếu thành công, false nếu khóa đang bị giữ.
     * Trong cluster, key phải thuộc một slot duy nhất — dùng tên key nhất quán.
     */
    public boolean tryLock(String key, String ownerId, Duration ttl) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        Objects.requireNonNull(ttl, "ttl must not be null");
        return Boolean.TRUE.equals(
                redisTemplate.opsForValue().setIfAbsent(key, ownerId, ttl.toMillis(), TimeUnit.MILLISECONDS));
    }

    /**
     * Giải phóng khóa (chỉ nếu ownerId trùng). Atomic qua Lua script.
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
