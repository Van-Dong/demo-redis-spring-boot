package com.dongnv.demo_redis.controller;

import com.dongnv.demo_redis.model.User;
import com.dongnv.demo_redis.service.RedisClient;
import com.dongnv.demo_redis.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Controller minh họa các chức năng:
 * 1) Spring Cache: @Cacheable và @CacheEvict
 * 2) Khóa phân tán (Distributed lock)
 * 3) Giới hạn tần suất (Rate limit)
 *
 * Các endpoint:
 * - GET /api/v1/user/profile/{id}         => cache kết quả bằng @Cacheable
 * - POST /api/v1/user/profile/{id}        => cập nhật và xóa cache bằng @CacheEvict
 * - POST /api/v1/user/process/{id}        => xử lý distributed lock và rate limit
 *
 * Các luồng hoạt động (tóm tắt):
 * - Cache: sử dụng @Cacheable để lưu kết quả đọc; @CacheEvict để xóa khi có cập nhật.
 * - Rate limit: dùng bộ đếm cố định (fixed-window) trong Redis theo key `rate:{clientId}:{window}`.
 *   Nếu lần tăng vượt ngưỡng -> trả về 429.
 * - Distributed lock: dùng key `lock:process:{id}` lưu ownerId (UUID) bằng SET NX với TTL.
 *   Khi giải phóng khóa, dùng Lua script để xóa chỉ khi giá trị khớp ownerId (tránh xóa nhầm).
 */
@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final RedisClient redisClient;

    /**
     * Cached read example.
     * Flow:
     * - First call: `UserService.getProfile` is executed and result cached in Redis (cache name: "users").
     * - Subsequent calls within TTL read from Redis cache and avoid executing the method body.
     */
    @GetMapping("/profile/{id}")
    public ResponseEntity<User> getProfile(@PathVariable String id) {
        User u = userService.getProfile(id);
        return ResponseEntity.ok(u);
    }

    /**
     * Update example which evicts cache so next read returns fresh data.
     * Flow:
     * - Call updateProfile -> method annotated with @CacheEvict removes cache key for the user
     * - Next GET /profile/{id} will re-populate cache with updated value
     */
    @PostMapping("/profile/{id}")
    public ResponseEntity<User> updateProfile(@PathVariable String id, @RequestBody User incoming) {
        User updated = userService.updateProfile(id, incoming);
        return ResponseEntity.ok(updated);
    }
}
