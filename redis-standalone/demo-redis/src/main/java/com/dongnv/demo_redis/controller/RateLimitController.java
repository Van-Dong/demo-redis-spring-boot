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
import java.time.Instant;

/**
 * Controller minh họa giới hạn tần suất đơn giản (fixed-window).
 *
 * - `POST /api/v1/rate/check/{clientId}?limit=5&windowSeconds=60` : kiểm tra và tăng counter,
 *    nếu vượt giới hạn trả về 429.
 *
 * Lưu ý: Đây là cách đơn giản để minh họa; cho production cân nhắc Sliding Log hoặc Token Bucket.
 */
@RestController
@RequestMapping("/api/v1/rate")
public class RateLimitController {

    private final RedisClient redisClient;

    public RateLimitController(RedisClient redisClient) {
        this.redisClient = redisClient;
    }

    /**
     * Kiểm tra giới hạn và tăng counter. Trả về 200 nếu được phép, 429 nếu vượt giới hạn.
     */
    @PostMapping("/check/{clientId}")
    public ResponseEntity<String> check(@PathVariable String clientId,
                                        @RequestParam(name = "limit", defaultValue = "5") int limit,
                                        @RequestParam(name = "windowSeconds", defaultValue = "60") int windowSeconds) {
        // Xác định cửa sổ theo epoch/windowSeconds để cố định bucket
        long window = Instant.now().getEpochSecond() / windowSeconds;
        String key = String.format("rate:%s:%d", clientId, window);

        Long cnt = redisClient.increment(key, 1);
        if (cnt != null && cnt == 1) {
            // lần đầu tạo key -> đặt TTL cho cửa sổ
            redisClient.expire(key, Duration.ofSeconds(windowSeconds));
        }

        if (cnt != null && cnt > limit) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body("vượt giới hạn yêu cầu");
        }
        return ResponseEntity.ok("được phép");
    }
}
