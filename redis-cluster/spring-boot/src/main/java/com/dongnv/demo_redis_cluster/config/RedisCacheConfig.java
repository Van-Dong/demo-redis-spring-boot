package com.dongnv.demo_redis_cluster.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Cấu hình Spring Cache cho Redis Cluster.
 * Hoạt động hoàn toàn trong suốt với cluster — CacheManager dùng cùng
 * connection factory đã biết về tất cả nodes.
 */
@Configuration
public class RedisCacheConfig {

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory redisConnectionFactory, ObjectMapper objectMapper) {
        // Copy Spring Boot's auto-configured ObjectMapper (already has JavaTimeModule registered)
        // then add default typing so GenericJackson2JsonRedisSerializer embeds @class property.
        ObjectMapper redisMapper = objectMapper.copy()  // tạo objectMapper mới copy config từ objectMapper gốc
                .activateDefaultTyping( // Với một số kiểu object nhất định, chèn thêm TYPE METADATA (tên đầy đủ của class) vào JSON để khi đọc lại có thể khôi phục đúng class ban đầu
                        LaissezFaireSubTypeValidator.instance, // chọn validator kiếm tra xem class có được phép deserialize không
                        ObjectMapper.DefaultTyping.NON_FINAL, // thêm TYPE INFO cho các class không phải final
                        JsonTypeInfo.As.PROPERTY // chèn TYPE INFO thành một property trong object JSON
                );
        RedisSerializer<Object> jsonSerializer = new GenericJackson2JsonRedisSerializer(redisMapper);

        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(30))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jsonSerializer))
                .disableCachingNullValues(); // nếu kết quả null sẽ ném lỗi IllegalArgumentException  => HTTP 500 (cẩn thận)

        Map<String, RedisCacheConfiguration> cacheConfigs = new HashMap<>();
        cacheConfigs.put("users", defaultConfig.entryTtl(Duration.ofMinutes(5)));
        cacheConfigs.put("products", defaultConfig.entryTtl(Duration.ofHours(1)));

        return RedisCacheManager.builder(redisConnectionFactory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(cacheConfigs)
                .build();
    }
}
