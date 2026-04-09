package com.dongnv.demo_redis_cluster.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Cấu hình RedisTemplate cho Redis Cluster.
 * Key serializer: String, Value serializer: JSON.
 */
@Configuration
public class RedisTemplateConfig {

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory redisConnectionFactory, ObjectMapper objectMapper) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(redisConnectionFactory);


        ObjectMapper redisMapper = objectMapper.copy()  // tạo objectMapper mới copy config từ objectMapper gốc
                .activateDefaultTyping( // Với một số kiểu object nhất định, chèn thêm TYPE METADATA (tên đầy đủ của class) vào JSON để khi đọc lại có thể khôi phục đúng class ban đầu
                        LaissezFaireSubTypeValidator.instance, // chọn validator kiếm tra xem class có được phép deserialize không
                        ObjectMapper.DefaultTyping.NON_FINAL, // thêm TYPE INFO cho các class không phải final
                        JsonTypeInfo.As.PROPERTY // chèn TYPE INFO thành một property trong object JSON
                );
        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer jsonSerializer = new GenericJackson2JsonRedisSerializer(redisMapper);

        template.setKeySerializer(stringSerializer);
        template.setValueSerializer(jsonSerializer);
        template.setHashKeySerializer(stringSerializer);
        template.setHashValueSerializer(jsonSerializer);

        template.afterPropertiesSet();
        return template;
    }
}
