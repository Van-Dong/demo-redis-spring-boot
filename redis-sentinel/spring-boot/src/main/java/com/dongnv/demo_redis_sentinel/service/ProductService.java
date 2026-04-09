package com.dongnv.demo_redis_sentinel.service;

import com.dongnv.demo_redis_sentinel.model.Product;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private static final String KEY_PREFIX = "product:";
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(30);

    private final RedisTemplate<String, Object> redisTemplate;

    // ------------------------------------------------------------------
    // Tạo mới – lưu vào Redis Hash, expire sau 30 phút
    // ------------------------------------------------------------------
    public Product create(Product product) {
        if (product.getId() == null || product.getId().isBlank()) {
            product.setId(UUID.randomUUID().toString());
        }
        String key = KEY_PREFIX + product.getId();

        Map<String, Object> fields = Map.of(
                "id",          product.getId(),
                "name",        product.getName(),
                "description", product.getDescription() != null ? product.getDescription() : "",
                "price",       String.valueOf(product.getPrice()),
                "stock",       String.valueOf(product.getStock()),
                "createdAt",   product.getCreatedAt().toString()
        );

        redisTemplate.opsForHash().putAll(key, fields);
        redisTemplate.expire(key, DEFAULT_TTL);

        log.info("Saved product [id={}] to Redis key '{}'", product.getId(), key);
        return product;
    }

    // ------------------------------------------------------------------
    // Lấy theo id
    // ------------------------------------------------------------------
    public Product findById(String id) {
        String key = KEY_PREFIX + id;
        Map<Object, Object> fields = redisTemplate.opsForHash().entries(key);

        if (fields.isEmpty()) {
            log.warn("Product [id={}] not found in Redis", id);
            return null;
        }

        return mapToProduct(fields);
    }

    // ------------------------------------------------------------------
    // Lấy tất cả (scan theo pattern "product:*")
    // ------------------------------------------------------------------
    public List<Product> findAll() {
        Set<String> keys = redisTemplate.keys(KEY_PREFIX + "*");
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }

        return keys.stream()
                .map(key -> {
                    Map<Object, Object> fields = redisTemplate.opsForHash().entries(key);
                    return mapToProduct(fields);
                })
                .collect(Collectors.toList());
    }

    // ------------------------------------------------------------------
    // Cập nhật
    // ------------------------------------------------------------------
    public Product update(String id, Product updated) {
        String key = KEY_PREFIX + id;
        if (Boolean.FALSE.equals(redisTemplate.hasKey(key))) {
            log.warn("Update failed – product [id={}] not found", id);
            return null;
        }

        updated.setId(id);
        Map<String, Object> fields = Map.of(
                "name",        updated.getName(),
                "description", updated.getDescription() != null ? updated.getDescription() : "",
                "price",       String.valueOf(updated.getPrice()),
                "stock",       String.valueOf(updated.getStock())
        );

        redisTemplate.opsForHash().putAll(key, fields);
        redisTemplate.expire(key, DEFAULT_TTL);

        log.info("Updated product [id={}]", id);
        return findById(id);
    }

    // ------------------------------------------------------------------
    // Xóa
    // ------------------------------------------------------------------
    public boolean delete(String id) {
        String key = KEY_PREFIX + id;
        Boolean deleted = redisTemplate.delete(key);
        log.info("Deleted product [id={}]: {}", id, deleted);
        return Boolean.TRUE.equals(deleted);
    }

    // ------------------------------------------------------------------
    // Helper
    // ------------------------------------------------------------------
    private Product mapToProduct(Map<Object, Object> fields) {
        return Product.builder()
                .id(str(fields, "id"))
                .name(str(fields, "name"))
                .description(str(fields, "description"))
                .price(Double.parseDouble(str(fields, "price")))
                .stock(Integer.parseInt(str(fields, "stock")))
                .build();
    }

    private String str(Map<Object, Object> map, String key) {
        Object val = map.get(key);
        return val != null ? val.toString() : "";
    }
}
