package com.dongnv.demo_redis_cluster.service;

import com.dongnv.demo_redis_cluster.model.Product;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * ProductService cho Redis Cluster.
 *
 * <p><b>Tại sao dùng product-index Set thay vì KEYS/SCAN?</b><br>
 * Trong cluster, lệnh {@code KEYS product:*} hay {@code SCAN} chỉ chạy trên
 * <em>một node duy nhất</em> được kết nối — bỏ sót tất cả data trên các node khác.
 * Giải pháp: duy trì một Redis Set {@code product-index} chứa tất cả product ID.
 * Set này có thể nằm trên bất kỳ slot nào, các lệnh SADD/SREM/SMEMBERS chỉ cần
 * đúng một lệnh trên đúng node chứa key đó.</p>
 *
 * <p><b>Spring @Cacheable trong cluster:</b> hoạt động trong suốt — CacheManager
 * dùng cùng connection factory biết về tất cả nodes. Khi lưu cache, Lettuce tự
 * tính hash slot và gửi đến đúng node.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private static final String KEY_PREFIX = "product:";
    // Set chứa tất cả product ID — thay thế cho KEYS pattern trong cluster
    private static final String PRODUCT_INDEX = "product-index";
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(30);

    private final RedisTemplate<String, Object> redisTemplate;
    private final RedisClient redisClient;

    // ------------------------------------------------------------------
    // Tạo mới — lưu Hash + đăng ký vào product-index
    // ------------------------------------------------------------------
    public Product create(Product product) {
        if (product.getId() == null || product.getId().isBlank()) {
            product.setId(UUID.randomUUID().toString());
        }
        String key = KEY_PREFIX + product.getId();

//        Map<String, Object> fields = Map.of(
//                "id",          product.getId(),
//                "name",        product.getName(),
//                "description", product.getDescription() != null ? product.getDescription() : "",
//                "price",       String.valueOf(product.getPrice()),
//                "stock",       String.valueOf(product.getStock()),
//                "createdAt",   product.getCreatedAt().toString()
//        );
//
//        redisTemplate.opsForHash().putAll(key, fields);
        redisClient.set(key, product, DEFAULT_TTL);
//        redisTemplate.expire(key, DEFAULT_TTL);

        // Đăng ký id vào index để findAll có thể tìm được
        redisClient.addToSet(PRODUCT_INDEX, product.getId());

        log.info("Saved product [id={}] → key '{}'", product.getId(), key);
        return product;
    }

    // ------------------------------------------------------------------
    // Lấy theo id — kết quả được cache vào cache "products" (TTL 1h)
    // @Cacheable: lần đầu gọi DB (Redis Hash), lần sau đọc từ cache
    // Khi Lettuce ghi cache, tự routing đến đúng node theo hash slot
    // ------------------------------------------------------------------
    @Cacheable(value = "products", key = "#id", unless = "#result == null")
    public Product findById(String id) {
        String key = KEY_PREFIX + id;
        Map<Object, Object> fields = redisTemplate.opsForHash().entries(key);

        if (fields.isEmpty()) {
            log.warn("Product [id={}] not found", id);
            return null;
        }
        return mapToProduct(fields);
    }

    // ------------------------------------------------------------------
    // Lấy tất cả — dùng product-index Set thay vì KEYS pattern
    // ------------------------------------------------------------------
    public List<Product> findAll() {
        Set<Object> ids = redisClient.setMembers(PRODUCT_INDEX);
        if (ids.isEmpty()) return List.of();

        return ids.stream()
                .map(id -> {
                    Map<Object, Object> fields = redisTemplate.opsForHash().entries(KEY_PREFIX + id);
                    if (fields.isEmpty()) {
                        // TTL expired nhưng index vẫn còn → cleanup lazy
                        redisClient.removeFromSet(PRODUCT_INDEX, id);
                        return null;
                    }
                    return mapToProduct(fields);
                })
                .filter(p -> p != null)
                .collect(Collectors.toList());
    }

    // ------------------------------------------------------------------
    // Cập nhật — evict cache để lần đọc sau lấy dữ liệu mới
    // ------------------------------------------------------------------
    @CacheEvict(value = "products", key = "#id")
    public Product update(String id, Product incoming) {
        String key = KEY_PREFIX + id;

        if (!Boolean.TRUE.equals(redisTemplate.hasKey(key))) {
            log.warn("Product [id={}] not found for update", id);
            return null;
        }

        incoming.setId(id);
        Map<String, Object> fields = Map.of(
                "id",          id,
                "name",        incoming.getName(),
                "description", incoming.getDescription() != null ? incoming.getDescription() : "",
                "price",       String.valueOf(incoming.getPrice()),
                "stock",       String.valueOf(incoming.getStock()),
                "createdAt",   Instant.now().toString()
        );

        redisTemplate.opsForHash().putAll(key, fields);
        redisTemplate.expire(key, DEFAULT_TTL);

        log.info("Updated product [id={}]", id);
        return incoming;
    }

    // ------------------------------------------------------------------
    // Xóa — evict cache + xóa khỏi index
    // ------------------------------------------------------------------
    @CacheEvict(value = "products", key = "#id")
    public boolean delete(String id) {
        String key = KEY_PREFIX + id;
        Boolean deleted = redisTemplate.delete(key);

        if (Boolean.TRUE.equals(deleted)) {
            redisClient.removeFromSet(PRODUCT_INDEX, id);
            log.info("Deleted product [id={}]", id);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    private Product mapToProduct(Map<Object, Object> fields) {
        return Product.builder()
                .id(String.valueOf(fields.get("id")))
                .name(String.valueOf(fields.get("name")))
                .description(String.valueOf(fields.get("description")))
                .price(Double.parseDouble(String.valueOf(fields.get("price"))))
                .stock(Integer.parseInt(String.valueOf(fields.get("stock"))))
                .createdAt(Instant.parse(String.valueOf(fields.get("createdAt"))))
                .build();
    }
}
