package com.dongnv.demo_redis.controller;

import com.dongnv.demo_redis.service.RedisClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Controller minh họa tách riêng luồng khóa phân tán.
 *
 * - `POST /api/v1/lock/acquire/{key}?ttlSeconds=10` : thử lấy khóa, trả về `ownerId` nếu thành công
 * - `POST /api/v1/lock/release/{key}?ownerId=...` : giải phóng khóa chỉ khi `ownerId` trùng
 *
 * Lưu ý: đây là ví dụ đơn giản; production nên cân nhắc thư viện Redisson cho tính năng phong phú hơn.
 */
@RestController
@RequestMapping("/api/v1/lock")
public class LockController {

    private final RedisClient redisClient;

    public LockController(RedisClient redisClient) {
        this.redisClient = redisClient;
    }

    /**
     * Thử lấy khóa với TTL (giây). Trả về ownerId nếu thành công.
     */
    @PostMapping("/acquire/{key}")
    public ResponseEntity<Map<String, String>> acquire(@PathVariable String key,
                                                       @RequestParam(name = "ttlSeconds", defaultValue = "10") long ttlSeconds) {
        String lockKey = "lock:" + key;
        String ownerId = UUID.randomUUID().toString();
        boolean ok = redisClient.tryLock(lockKey, ownerId, Duration.ofSeconds(ttlSeconds));
        if (ok) {
            return ResponseEntity.ok(Map.of("ownerId", ownerId, "message", "đã lấy được khóa"));
        }
        return ResponseEntity.status(HttpStatus.LOCKED).body(Map.of("message", "khóa đang được giữ bởi người khác"));
    }

    /**
     * Giải phóng khóa. Chỉ xóa khi ownerId trùng với giá trị đang lưu trong Redis.
     */
    @PostMapping("/release/{key}")
    public ResponseEntity<Map<String, String>> release(@PathVariable String key,
                                                       @RequestParam(name = "ownerId") String ownerId) {
        String lockKey = "lock:" + key;
        boolean ok = redisClient.unlock(lockKey, ownerId);
        if (ok) {
            return ResponseEntity.ok(Map.of("message", "đã giải phóng khóa"));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", "không thể giải phóng (không phải owner hoặc khóa đã hết hạn)"));
    }
}
