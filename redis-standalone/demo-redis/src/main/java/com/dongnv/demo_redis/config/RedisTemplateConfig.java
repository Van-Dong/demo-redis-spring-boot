package com.dongnv.demo_redis.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
public class RedisTemplateConfig {
    /** Spring Boot mặc định dùng Lettuce (non-blocking, scalable hơn Jedis) và đã auto-config.
    * Do đó chỉ nên custom Lettuce config khi cần thôi. (Production lớn thì mới cần)
    */

    /**
     * Cấu hình RedisTemplate - API chính để làm việc với Redis
     * DEFAULT: Spring Boot auto config sẽ tự tạo RedisTemplate<Object, Object> như default serialization redis có vấn đề =(((
     */
    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory redisConnectionFactory, ObjectMapper objectMapper) {
        RedisTemplate<String, Object> redisTemplate = new RedisTemplate<>();
        redisTemplate.setConnectionFactory(redisConnectionFactory);

        ObjectMapper redisMapper = objectMapper.copy()  // tạo objectMapper mới copy config từ objectMapper gốc
                .activateDefaultTyping( // Với một số kiểu object nhất định, chèn thêm TYPE METADATA (tên đầy đủ của class) vào JSON để khi đọc lại có thể khôi phục đúng class ban đầu
                        LaissezFaireSubTypeValidator.instance, // chọn validator kiếm tra xem class có được phép deserialize không
                        ObjectMapper.DefaultTyping.NON_FINAL, // thêm TYPE INFO cho các class không phải final
                        JsonTypeInfo.As.PROPERTY // chèn TYPE INFO thành một property trong object JSON
                );
        RedisSerializer<Object> jsonSerializer = new GenericJackson2JsonRedisSerializer(redisMapper);

        /**
         * Default serialization như sau:
         * | Thành phần | Default                         |
         * | ---------- | ------------------------------- |
         * | key        | StringRedisSerializer           |
         * | value      | JdkSerializationRedisSerializer |
         * | hash key   | JdkSerialization                |
         * | hash value | JdkSerialization                |
         */
        //Redis chỉ lưu byte[], nên phải chọn cách serialize (production gần như luôn dùng JSON)
        redisTemplate.setKeySerializer(new StringRedisSerializer()); // key luôn là StringRedisSerialize
        redisTemplate.setValueSerializer(jsonSerializer); // JSON => object dễ debug

        // Cấu hình serializer cho hash (bắt buộc nếu dùng hash)
        redisTemplate.setHashKeySerializer(new StringRedisSerializer());
        redisTemplate.setHashValueSerializer(jsonSerializer);

        return redisTemplate;
    }
}
