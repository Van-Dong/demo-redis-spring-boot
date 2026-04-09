package com.dongnv.demo_redis_sentinel.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import io.lettuce.core.ReadFrom;
import io.lettuce.core.api.StatefulConnection;
import io.lettuce.core.resource.ClientResources;
import io.lettuce.core.resource.DefaultClientResources;
import io.lettuce.core.resource.SocketAddressResolver;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisSentinelConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.Duration;
import java.util.Map;

/**
 * Redis Sentinel configuration.
 *
 * <p>Vấn đề khi chạy Spring Boot trên host / IDE với Docker:</p>
 * <ul>
 *   <li>Sentinel dùng {@code announce-hostnames yes} → trả về hostname Docker
 *       (vd: {@code redis-master:6379}) thay vì Docker internal IP.</li>
 *   <li>Spring Boot trên host không thể resolve hostname {@code redis-master}.</li>
 * </ul>
 *
 * <p>Giải pháp: {@link SocketAddressResolver} tùy chỉnh intercept mọi kết nối
 * trước khi Lettuce mở socket và remap hostname Docker → {@code 127.0.0.1} với
 * port tương ứng đã được publish ra host. Không cần sửa file {@code hosts}.</p>
 */
@Slf4j
@Configuration
public class RedisConfig {

    // Mapping: Docker service hostname → port published ra host
    private static final Map<String, Integer> DOCKER_HOST_PORT_MAP = Map.of(
            "redis-master",  6379,
            "redis-slave-1", 6380,
            "redis-slave-2", 6381
    );

    /**
     * Custom SocketAddressResolver để remap Docker internal hostname → 127.0.0.1:<host-port>.
     *
     * <p>Vấn đề: Sentinel trả về hostname nội bộ Docker (vd: redis-slave-1:6379),
     * nhưng Spring Boot chạy trên host không resolve được hostname đó
     * → Lettuce không kết nối được tới replicas → fallback toàn bộ reads về master.</p>
     *
     * <p>Fix: SocketAddressResolver intercept trước khi Lettuce mở socket,
     * remap hostname → 127.0.0.1 + port đã publish ra host.</p>
     */
    @Bean(destroyMethod = "shutdown")
    public ClientResources clientResources() {
        return DefaultClientResources.builder()
                .socketAddressResolver(new SocketAddressResolver() {
                    @Override
                    public SocketAddress resolve(io.lettuce.core.RedisURI redisURI) {
                        String host = redisURI.getHost();
                        Integer mappedPort = DOCKER_HOST_PORT_MAP.get(host);
                        if (mappedPort != null) {
                            log.debug("Remapping Redis address: {}:{} → 127.0.0.1:{}", host, redisURI.getPort(), mappedPort);
                            return new InetSocketAddress("127.0.0.1", mappedPort);
                        }
                        return new InetSocketAddress(host, redisURI.getPort());
                    }
                })
                .build();
    }

    /**
     * Thực ra chỉ cần cấu hình ở file application.yml là đủ, tuy nhiên do ta dùng docker-compose để mô phỏng redis-sentinel nên gặp vấn đề về announce internal ip container.
     * Do đó ta cần custom cấu hình để thêm host-mapping vào để tránh lỗi. (Chú ý: docker-compose có announce settings cho cả sentinel, master, slave đấy)
     */
    @Bean
    public LettuceConnectionFactory redisConnectionFactory(RedisProperties redisProperties,
                                                           ClientResources clientResources) {
        RedisProperties.Sentinel sentinelProps = redisProperties.getSentinel();

        RedisSentinelConfiguration sentinelConfig = new RedisSentinelConfiguration();
        sentinelConfig.setMaster(sentinelProps.getMaster());
        sentinelProps.getNodes().forEach(node -> {
            String[] parts = node.split(":");
            sentinelConfig.sentinel(parts[0], Integer.parseInt(parts[1]));
        });

        if (redisProperties.getPassword() != null) {
            sentinelConfig.setPassword(redisProperties.getPassword());
        }

        RedisProperties.Pool pool = redisProperties.getLettuce().getPool();

        // clientResources PHẢI được truyền vào builder — nếu không, custom SocketAddressResolver
        // bên trong sẽ không được Lettuce gọi khi mở socket tới replica.
        // Khi hosts file trỏ redis-slave-1 → 127.0.0.1, hostname resolve đúng nhưng PORT vẫn sai
        // (Lettuce kết nối 127.0.0.1:6379 thay vì 127.0.0.1:6380) → connection thất bại
        // → REPLICA_PREFERRED fallback về master cho toàn bộ reads.
        LettucePoolingClientConfiguration clientConfig = LettucePoolingClientConfiguration.builder()
                .clientResources(clientResources)  // ← key fix: bind resolver
                .commandTimeout(redisProperties.getTimeout() != null
                        ? redisProperties.getTimeout() : Duration.ofSeconds(2))
                .poolConfig(buildPoolConfig(pool))
                .readFrom(ReadFrom.REPLICA_PREFERRED)
                .build();

        LettuceConnectionFactory factory = new LettuceConnectionFactory(sentinelConfig, clientConfig);

        log.info("Redis Sentinel factory created → master: {}, nodes: {}",
                sentinelProps.getMaster(), sentinelProps.getNodes());
        return factory;
    }

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory, ObjectMapper objectMapper) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);


        ObjectMapper redisMapper = objectMapper.copy()  // tạo objectMapper mới copy config từ objectMapper gốc
                .activateDefaultTyping( // Với một số kiểu object nhất định, chèn thêm TYPE METADATA (tên đầy đủ của class) vào JSON để khi đọc lại có thể khôi phục đúng class ban đầu
                        LaissezFaireSubTypeValidator.instance, // chọn validator kiếm tra xem class có được phép deserialize không
                        ObjectMapper.DefaultTyping.NON_FINAL, // thêm TYPE INFO cho các class không phải final
                        JsonTypeInfo.As.PROPERTY // chèn TYPE INFO thành một property trong object JSON
                );
        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer jsonSerializer = new GenericJackson2JsonRedisSerializer(redisMapper);

        template.setKeySerializer(stringSerializer);
        template.setHashKeySerializer(stringSerializer);
        template.setValueSerializer(jsonSerializer);
        template.setHashValueSerializer(jsonSerializer);

        template.afterPropertiesSet();
        return template;
    }

    @SuppressWarnings("unchecked")
    private GenericObjectPoolConfig<StatefulConnection<?, ?>> buildPoolConfig(RedisProperties.Pool pool) {
        GenericObjectPoolConfig<StatefulConnection<?, ?>> config = new GenericObjectPoolConfig<>();
        if (pool != null) {
            config.setMaxTotal(pool.getMaxActive());
            config.setMaxIdle(pool.getMaxIdle());
            config.setMinIdle(pool.getMinIdle());
            if (pool.getMaxWait() != null) {
                config.setMaxWait(pool.getMaxWait());
            }
        }
        return config;
    }
}

