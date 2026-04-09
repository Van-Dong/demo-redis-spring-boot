package com.dongnv.demo_redis.config;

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

@Configuration
public class RedisCacheConfig {

    /** MẶC ĐỊNH TỰ AUTO-CONFIG nếu bật @EnableCaching và spring.cache.type=redis rồi
     *   nhưng TTL = no expiration + serialization = JDK => cực kỳ hạn chế
     * Cấu hình CacheManager cho Spring Cache
     * (với app nhỏ chó thể cho cấu hình vào RedisConfig luôn)
     * (Còn muốn clean architecture or app lớn thì tách class riêng cho rõ ràng)
     */
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory redisConnectionFactory, ObjectMapper objectMapper) {
        // 1. serializer
        ObjectMapper redisMapper = objectMapper.copy()  // tạo objectMapper mới copy config từ objectMapper gốc
                .activateDefaultTyping( // Với một số kiểu object nhất định, chèn thêm TYPE METADATA (tên đầy đủ của class) vào JSON để khi đọc lại có thể khôi phục đúng class ban đầu
                        LaissezFaireSubTypeValidator.instance, // chọn validator kiếm tra xem class có được phép deserialize không
                        ObjectMapper.DefaultTyping.NON_FINAL, // thêm TYPE INFO cho các class không phải final
                        JsonTypeInfo.As.PROPERTY // chèn TYPE INFO thành một property trong object JSON
                );
        RedisSerializer<Object> jsonSerializer = new GenericJackson2JsonRedisSerializer(redisMapper);

        // 2. Default config (note: Spring Cache không dùng Redis Hash => không cần config hash serializer )
        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(30)) // TTL mặc định
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jsonSerializer))
                .disableCachingNullValues(); // tránh cache null

        // 3. Config riêng từng cache theo domain. VD: @Cacheable(value = "users", key = "#id") => 5m
        Map<String, RedisCacheConfiguration> cacheConfigs = new HashMap<>();

        cacheConfigs.put("users", defaultConfig.entryTtl(Duration.ofMinutes(5)));
        cacheConfigs.put("products", defaultConfig.entryTtl(Duration.ofHours(1)));

        return RedisCacheManager.builder(redisConnectionFactory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(cacheConfigs)
                .transactionAware() // sync với transaction (WAIT transaction DB commit rồi mới update cache => consistency)
                .build();
    }
}
