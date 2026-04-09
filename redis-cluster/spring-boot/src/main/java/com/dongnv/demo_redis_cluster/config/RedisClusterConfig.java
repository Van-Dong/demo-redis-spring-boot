package com.dongnv.demo_redis_cluster.config;

import io.lettuce.core.ReadFrom;
import io.lettuce.core.cluster.ClusterClientOptions;
import io.lettuce.core.cluster.ClusterTopologyRefreshOptions;
import io.lettuce.core.internal.HostAndPort;
import io.lettuce.core.resource.ClientResources;
import io.lettuce.core.resource.DefaultClientResources;
import io.lettuce.core.resource.MappingSocketAddressResolver;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Cấu hình Lettuce client cho Redis Cluster.
 *
 * <p><b>Lý do cần SocketAddressResolver:</b><br>
 * Cluster node trong Docker sẽ announce hostname (redis-node-x) qua gossip.
 * Spring Boot chạy trên host có thể không resolve được hostname này, nên cần remap về
 * {@code 127.0.0.1:700X} để xử lý MOVED/ASK redirect ổn định.</p>
 *
 * <p><b>ClusterTopologyRefreshOptions:</b> bật auto-refresh topology để Lettuce
 * cập nhật khi node failover, resharding hoặc thêm node mới.</p>
 */
@Configuration
public class RedisClusterConfig {

    @Bean(destroyMethod = "shutdown")
    public ClientResources clientResources() {
        Map<String, Integer> hostPortMappings = new HashMap<>();
        hostPortMappings.put("redis-node-1", 7001);
        hostPortMappings.put("redis-node-2", 7002);
        hostPortMappings.put("redis-node-3", 7003);
        hostPortMappings.put("redis-node-4", 7004);
        hostPortMappings.put("redis-node-5", 7005);
        hostPortMappings.put("redis-node-6", 7006);

                MappingSocketAddressResolver resolver = MappingSocketAddressResolver.create((Function<HostAndPort, HostAndPort>) hostAndPort -> {
                        String host = hostAndPort.getHostText();
                        Integer mappedPort = hostPortMappings.get(host);

                        // Chỉ remap các hostname nội bộ Docker; host khác giữ nguyên.
                        if (mappedPort != null) {
                                return HostAndPort.of("127.0.0.1", mappedPort);
                        }
                        return hostAndPort;
                });

        return DefaultClientResources.builder()
                .socketAddressResolver(resolver)
                .build();
    }

    @Bean
    public LettuceConnectionFactory lettuceConnectionFactory(
            RedisProperties redisProperties,
            ClientResources clientResources
    ) {
        RedisProperties.Cluster clusterProps = redisProperties.getCluster();
        if (clusterProps == null || clusterProps.getNodes() == null || clusterProps.getNodes().isEmpty()) {
            throw new IllegalStateException("spring.data.redis.cluster.nodes must not be empty");
        }

        // 1. Cluster configuration: danh sách nodes từ application.yml
        RedisClusterConfiguration clusterConfig = new RedisClusterConfiguration(clusterProps.getNodes());
        clusterConfig.setMaxRedirects(clusterProps.getMaxRedirects() != null
                ? clusterProps.getMaxRedirects() : 3);

        // 2. Topology refresh: Lettuce tự động cập nhật khi cluster thay đổi
        ClusterTopologyRefreshOptions topologyRefresh = ClusterTopologyRefreshOptions.builder()
                .enableAllAdaptiveRefreshTriggers()            // refresh khi MOVED/ASK/disconnect xảy ra
                .enablePeriodicRefresh(Duration.ofSeconds(30)) // refresh định kỳ mỗi 30s
                .build();

        ClusterClientOptions clusterClientOptions = ClusterClientOptions.builder()
                .topologyRefreshOptions(topologyRefresh)
                .build();

        // 3. Lettuce client config: ReadFrom.REPLICA_PREFERRED → ưu tiên đọc từ replica
        LettuceClientConfiguration clientConfig = LettucePoolingClientConfiguration.builder()
                .clientResources(clientResources)
                .readFrom(ReadFrom.REPLICA_PREFERRED)
                .clientOptions(clusterClientOptions)
                .commandTimeout(Duration.ofMillis(2000))
                .build();

        return new LettuceConnectionFactory(clusterConfig, clientConfig);
    }
}
