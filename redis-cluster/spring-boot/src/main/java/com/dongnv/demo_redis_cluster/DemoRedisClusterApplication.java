package com.dongnv.demo_redis_cluster;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

/**
 * Redis Cluster Demo Application.
 * - Kết nối tới Redis Cluster 6 nodes (3 master + 3 replica)
 * - Lettuce tự động biết topology qua cluster gossip
 * - ReadFrom.REPLICA_PREFERRED phân tải read sang replicas
 * - @EnableCaching kích hoạt Spring Cache với Redis backend
 */
@SpringBootApplication
@EnableCaching
public class DemoRedisClusterApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoRedisClusterApplication.class, args);
    }

}
