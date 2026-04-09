package com.dongnv.demo_redis_cluster.controller;

import com.dongnv.demo_redis_cluster.model.Product;
import com.dongnv.demo_redis_cluster.service.ProductService;
import com.dongnv.demo_redis_cluster.service.RedisClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * ProductController — API tương tự redis-sentinel, hoạt động trên Redis Cluster.
 *
 * <p>Endpoints:</p>
 * <ul>
 *   <li>POST   /api/products             — tạo product</li>
 *   <li>GET    /api/products             — danh sách (dùng product-index Set, không KEYS)</li>
 *   <li>GET    /api/products/{id}        — đọc theo id (có @Cacheable)</li>
 *   <li>PUT    /api/products/{id}        — cập nhật (có @CacheEvict)</li>
 *   <li>DELETE /api/products/{id}        — xóa</li>
 *   <li>POST   /api/products/lock/{key}  — demo distributed lock</li>
 *   <li>POST   /api/products/rate/{cid}  — demo rate limit</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;
    private final RedisClient redisClient;

    // ───────────────────────── CRUD ─────────────────────────────────

    @PostMapping
    public ResponseEntity<Product> create(@RequestBody Product product) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.create(product));
    }

    @GetMapping
    public ResponseEntity<List<Product>> findAll() {
        return ResponseEntity.ok(productService.findAll());
    }

    /**
     * Lần đầu: fetch từ Redis Hash (simulate DB), kết quả cache vào "products".
     * Lần sau: trả thẳng từ cache (đọc từ replica nhờ ReadFrom.REPLICA_PREFERRED).
     */
    @GetMapping("/{id}")
    public ResponseEntity<Product> findById(@PathVariable String id) {
        Product product = productService.findById(id);
        if (product == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(product);
    }

    /**
     * Cập nhật → @CacheEvict xóa cache → GET tiếp theo fetch dữ liệu mới.
     */
    @PutMapping("/{id}")
    public ResponseEntity<Product> update(@PathVariable String id, @RequestBody Product product) {
        Product updated = productService.update(id, product);
        if (updated == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable String id) {
        boolean deleted = productService.delete(id);
        if (!deleted) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(Map.of("message", "Đã xóa product " + id));
    }

    // ───────────────────────── Distributed Lock ─────────────────────

    /**
     * POST /api/products/lock/acquire/{key}?ttlSeconds=10
     * Thử lấy khóa. Trả về ownerId nếu thành công (200), 423 nếu đang bị giữ.
     */
    @PostMapping("/lock/acquire/{key}")
    public ResponseEntity<Map<String, String>> lockAcquire(
            @PathVariable String key,
            @RequestParam(defaultValue = "10") long ttlSeconds) {

        String lockKey = "lock:" + key;
        String ownerId = UUID.randomUUID().toString();
        boolean ok = redisClient.tryLock(lockKey, ownerId, Duration.ofSeconds(ttlSeconds));

        if (ok) return ResponseEntity.ok(Map.of("ownerId", ownerId, "message", "lấy khóa thành công"));
        return ResponseEntity.status(HttpStatus.LOCKED).body(Map.of("message", "khóa đang bị giữ bởi người khác"));
    }

    /**
     * POST /api/products/lock/release/{key}?ownerId=...
     * Giải phóng khóa. Chỉ xóa nếu ownerId khớp (atomic Lua script).
     */
    @PostMapping("/lock/release/{key}")
    public ResponseEntity<Map<String, String>> lockRelease(
            @PathVariable String key,
            @RequestParam String ownerId) {

        String lockKey = "lock:" + key;
        boolean ok = redisClient.unlock(lockKey, ownerId);

        if (ok) return ResponseEntity.ok(Map.of("message", "giải phóng khóa thành công"));
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", "không thể giải phóng (không phải owner hoặc đã hết TTL)"));
    }

    // ───────────────────────── Rate Limit ────────────────────────────

    /**
     * POST /api/products/rate/{clientId}?limit=5&windowSeconds=60
     * Fixed-window rate limiting dùng Redis counter.
     * Trong cluster, rate key nằm trên một node nhất định theo hash slot — không vấn đề gì.
     */
    @PostMapping("/rate/{clientId}")
    public ResponseEntity<String> rateCheck(
            @PathVariable String clientId,
            @RequestParam(defaultValue = "5") int limit,
            @RequestParam(defaultValue = "60") int windowSeconds) {

        long window = Instant.now().getEpochSecond() / windowSeconds;
        String rateKey = String.format("rate:%s:%d", clientId, window);

        Long cnt = redisClient.increment(rateKey, 1);
        if (cnt != null && cnt == 1) {
            redisClient.expire(rateKey, Duration.ofSeconds(windowSeconds));
        }
        if (cnt != null && cnt > limit) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body("vượt giới hạn yêu cầu");
        }
        return ResponseEntity.ok("được phép (" + cnt + "/" + limit + ")");
    }
}
