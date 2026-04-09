# Copilot Config: Redis Learning Workspace

## Project Overview

This is a **Redis learning/demo workspace** showcasing different Redis deployment patterns using **Spring Boot 3.5.13** and **Docker Compose** for local infrastructure. It contains multiple modules demonstrating various Redis use cases.

### Module Structure

| Module | Status | Purpose |
|--------|--------|---------|
| **redis-standalone** | ✅ Complete | Basic Redis demo with Pub/Sub messaging and cache operations |
| **redis-sentinel** | ✅ Complete | High-availability Redis with automatic master/slave failover (3 sentinels, 1 master, 2 replicas) |
| **redis-cluster** | ✅ Complete | Distributed Redis cluster with sharding (6 nodes: 3 master + 3 replica), load distribution, distributed locks, rate limiting |
| **redis-replication** | 🔲 Placeholder | Intended for manual replication demo (not yet implemented) |

---

## Technology Stack

- **Language**: Java 17
- **Framework**: Spring Boot 3.5.13
- **Build Tool**: Maven with `./mvnw` wrapper scripts
- **Container Orchestration**: Docker Compose
- **Redis Client**: Lettuce (via spring-boot-starter-data-redis)
- **Key Dependencies**: commons-pool2, Lombok, GenericJackson2JsonRedisSerializer

---

## Build & Run Commands

### Prerequisites
- Docker and Docker Compose installed
- Java 17 runtime
- Maven (via `./mvnw`)

### Standalone Demo (Pub/Sub + Cache)
```bash
cd redis-standalone

# Start Redis infrastructure
docker-compose up -d

# Verify Redis is running
docker-compose ps

# Build and run Spring Boot application
cd demo-redis
./mvnw clean install
./mvnw spring-boot:run
# Application starts at http://localhost:8080
```

### Sentinel HA Demo (Master + 2 Replicas + 3 Sentinels)
```bash
cd redis-sentinel

# Start Redis infrastructure (all containers + health checks)
docker-compose up -d

# Verify all containers are healthy
docker-compose ps

# Build and run Spring Boot application
cd spring-boot
./mvnw clean install
./mvnw spring-boot:run
# Application runs with automatic failover support
```

### Redis Cluster Demo (6 Nodes: 3 Master + 3 Replica with automatic sharding)
```bash
cd redis-cluster

# Start Redis infrastructure
docker-compose up -d

# **CRITICAL STEP**: Initialize the cluster (required once per cluster creation)
docker exec -it redis-node-1 redis-cli --cluster create \
  redis-node-1:7001 redis-node-2:7002 redis-node-3:7003 \
  redis-node-4:7004 redis-node-5:7005 redis-node-6:7006 \
  --cluster-replicas 1
# Type 'yes' when prompted to confirm

# Verify cluster is initialized
docker exec -it redis-node-1 redis-cli cluster info

# Build and run Spring Boot application
cd spring-boot
./mvnw clean install
./mvnw spring-boot:run
# Application runs with automatic topology discovery and read-scaling
```

### Verify Redis Replication Status
```bash
# Check master replication info
docker exec -it redis-master redis-cli info replication

# Check sentinel status
docker exec -it redis-sentinel-1 redis-cli -p 26379 sentinel masters

# From host (if ports mapped)
redis-cli -p 26379 sentinel get-master-addr-by-name mymaster

# Check cluster status
docker exec -it redis-node-1 redis-cli cluster info
docker exec -it redis-node-1 redis-cli cluster nodes
```

---

## Architecture & Design Patterns

### Code Organization (per module)
Every Spring Boot project follows this clean architecture:

```
src/main/java/com/dongnv/{module_name}/
├── config/                 # Redis connection, cache, and pooling configuration
├── controller/             # REST API endpoints (@RestController)
├── service/                # Business logic with RedisTemplate/RedisClient operations
├── model/                  # Entity classes (@Data/@Entity)
└── subscriber/             # Message listeners for Pub/Sub patterns (standalone only)
```

Supported module names:
- `demo_redis` (standalone)
- `demo_redis_sentinel` (sentinel HA)
- `demo_redis_cluster` (distributed cluster)

### Key Implementation Patterns

#### 1. **Connection Configuration**
- **Lettuce Connection Pool**: Max-active=8-10, min-idle=0-1
- **Serialization**: GenericJackson2JsonRedisSerializer for values + StringRedisSerializer for keys
- **Sentinel HA**: Custom SocketAddressResolver converts Docker hostnames to 127.0.0.1 for host execution
- **Cluster**: Custom SocketAddressResolver maps `redis-node-X` to `127.0.0.1:700X`, enables topology auto-refresh every 30 seconds

#### 2. **Caching Strategy**
- Default TTL: 30 minutes
- Custom TTLs: 5min (user data), 1h (products)
- Null caching: Explicitly disabled in all configs
- Spring Cache abstraction with `@EnableCaching` and `@Cacheable`/`@CacheEvict` decorators

#### 3. **Key Naming Convention**
- **Standalone module**: Channel names for Pub/Sub, user keys for cache
- **Sentinel module**: `product:<UUID>` namespace
- **Cluster module**: `product:<UUID>` for data, `product-index` for ID set (avoids cluster-unfriendly KEYS command)
- Pattern: `entity:identifier` for relational data

#### 4. **Redis Data Patterns**
- **Pub/Sub**: Channel-based message broadcasting (UserSubscriber pattern in standalone)
- **Cache-Aside**: Spring `@Cacheable`/`@CachePut` for transparent caching
- **Persistence**: Standalone and Sentinel have RDB + AOF; Cluster persists via AOF on all nodes
- **Distributed Locks**: Cluster module implements SET NX with Lua-verified release
- **Rate Limiting**: Fixed-window counter pattern with per-window TTL (cluster module)
- **Cluster Indexing**: Set-based indexes instead of KEYS for O(1) membership, cluster-aware design

#### 5. **Cluster-Specific Patterns**
- **Index Sets**: `product-index` Set stores all product IDs (avoids O(N) KEYS scan across nodes)
- **Hash Storage**: Each product as `product:<UUID>` Hash for efficient field operations
- **ReadFrom.REPLICA_PREFERRED**: Lettuce routes reads to replicas when available, reduces master load
- **Topology Refresh**: Automatic detection of MOVED/ASK redirects, periodic sync every 30 seconds
- **Max Redirects**: Set to 3 (prevents infinite redirect loops)

---

## Configuration Files

### Standalone Module
- `docker-compose.yml`: Single Redis 7.2 container (6379) with AOF+RDB persistence
- `demo-redis/src/main/resources/application.properties`: Client connection
- `RedisCacheConfig.java`: Cache configuration, key serializers
- `RedisPubSubConfig.java`: Pub/Sub listener container

### Sentinel Module
- `docker-compose.yml`: Master (6379) + 2 replicas (6380-6381) + 3 sentinels (26379-26381)
- `redis/master/redis.conf`: Master persistence settings
- `redis/slave/redis.conf`: Replica configuration
- `application.yml`: Docker internal hostname connection (10.0.13.x)
- `application-local-template.yml`: Host-based connection template (update when using IDE)
- `RedisConfig.java`: Sentinel-aware connection factory with failover support

### Cluster Module
- `docker-compose.yml`: 6 Redis nodes (7001-7006) in cluster mode, AOF persistence, health checks
- `spring-boot/src/main/resources/application.yml`: Cluster node configuration and pool settings
- `ClusterConfig.java`: Cluster-aware Lettuce factory with custom SocketAddressResolver, topology refresh (30s), `ReadFrom.REPLICA_PREFERRED`
- `RedisCacheConfig.java`: Cache TTL definitions (5min/1h), Jackson serialization
- `RedisTemplateConfig.java`: String key + JSON value serialization
- `ProductService.java`: CRUD with `product-index` Set for cluster-safe pagination, `@Cacheable` for reads
- `RedisClient.java`: Utility with cluster-safe ops (single-key commands), distributed locks (SET NX + Lua), rate limiting
- `ProductController.java`: Endpoints for CRUD + `/lock/acquire/{key}` + `/lock/release/{key}` + `/rate/{clientId}`

---

## Development Workflow

### When to Use Each Module

**redis-standalone**: Learning basic Redis operations
- ✅ Simple Pub/Sub messaging
- ✅ Cache operations with TTL
- ✅ High throughput, single-node setup
- ❌ No automatic failover

**redis-sentinel**: Learning HA patterns
- ✅ Automatic master election (quorum-based: 2/3)
- ✅ Replica synchronization monitoring
- ✅ Production-like failover behavior
- ✅ Custom DNS resolution for docker-to-host execution
- ❌ Not a true distributed system (single master bottleneck)

**redis-cluster**: Learning distributed Redis with sharding
- ✅ Automatic sharding (3 masters partition data)
- ✅ Read scaling (replicas handle reads via `ReadFrom.REPLICA_PREFERRED`)
- ✅ Distributed locks (owner-verified Lua scripts)
- ✅ Rate limiting (fixed-window counter patterns)
- ✅ Cluster-aware data design (index sets instead of KEYS)
- ✅ Topology auto-refresh (handles node changes, redirects)
- ❌ No Pub/Sub (not applicable in cluster context)

### Port Mappings

| Service | Container Port | Host Mapping | Purpose |
|---------|----------------|--------------|---------|
| redis-master | 6379 | 6379 | Primary data store |
| redis-slave-1 | 6379 | 6380 | Read replica, failover target |
| redis-slave-2 | 6379 | 6381 | Read replica, failover target |
| redis-sentinel-1 | 26379 | 26379 | HA orchestrator 1/3 |
| redis-sentinel-2 | 26379 | 26380 | HA orchestrator 2/3 |
| redis-sentinel-3 | 26379 | 26381 | HA orchestrator 3/3 |
| redis-node-1 to redis-node-6 | 7001-7006 | 7001-7006 | Cluster nodes (3 master + 3 replica) |
| redis-node bus ports | 17001-17006 | 17001-17006 | Cluster gossip protocol |
| Spring Boot (standalone) | 8080 | 8080 | Demo app REST API |
| Spring Boot (sentinel) | 8080 | 8080 | Demo app REST API |
| Spring Boot (cluster) | 8080 | 8080 | Demo app REST API |

---

## Common Tasks & Commands

### Debugging & Inspection

```bash
# View all container logs
docker-compose logs -f

# Inspect specific container
docker exec -it redis-master redis-cli
  > INFO server
  > KEY *
  > SHUTDOWN

# Check network connectivity (from app container)
docker exec -it demo-redis-app ping redis-master

# Monitor sentinel events
docker exec -it redis-sentinel-1 redis-cli -p 26379
  > MONITOR
  > SUBSCRIBE +sentinel-event
```

### Resetting State

```bash
# Stop and remove all containers (preserves volumes)
docker-compose down

# Full reset including data volumes
docker-compose down -v

# Restart specific service
docker-compose restart redis-master

# View persistent data
docker-compose exec redis-master ls -la /data
```

### Testing Failover (Sentinel Only)

```bash
# Kill the master deliberately
docker exec -it redis-master redis-cli SHUTDOWN

# Sentinels will detect failure and promote a slave (5-10 sec)
docker compose logs redis-sentinel-1 | grep failover

# Verify new master
docker exec -it redis-sentinel-1 redis-cli -p 26379 sentinel get-master-addr-by-name mymaster
```

---

## Key Implementation Details

### Sentinel-Specific: Custom SocketAddressResolver
When running Spring Boot from the IDE (not in container), the app connects to Sentinel using Docker internal hostnames (e.g., `redis-sentinel-1`). The custom resolver in `RedisConfig.java` automatically converts these to `127.0.0.1` to support host-based execution. This is **critical** for IDE debugging.

### Cluster-Specific: Custom SocketAddressResolver
Similar to Sentinel, when the cluster nodes announce themselves via gossip protocol (e.g., `redis-node-1:7001`), the custom resolver in `ClusterConfig.java` remaps these to `127.0.0.1:700X` for host-based IDE execution. Additionally:
- **Topology Refresh**: Enabled for MOVED/ASK redirects (adaptive) and periodic sync (30s) to auto-detect cluster changes
- **Max Redirects**: Set to 3 to prevent infinite loops during resharding
- **Read Preference**: `ReadFrom.REPLICA_PREFERRED` routes read commands to replicas, reducing master load

### Persistence Strategy
- **Master**: Both RDB snapshots + AOF rewrite enabled
- **Replicas**: Inherit master config, no separate persistence needed (replication lag is minimal)
- **Cluster**: All nodes use AOF persistence for durability
- **Default persistence dir**: `/data` inside containers (Docker volume mount)

### Network Topology
- All containers connect via `redis-net` bridge network (Docker Compose managed)
- No cross-host networking needed for dev/test
- Health checks enabled on all services (HEALTHCHECK in Dockerfile equivalent)

---

## Common Issues & Solutions

| Issue | Cause | Solution |
|-------|-------|----------|
| Cannot connect from IDE | Spring app uses Docker DNS (redis-master) | Use application-local-template.yml, update hostnames to 127.0.0.1:6379 |
| Sentinel not detecting master down | Quorum check failing | Verify 2+ sentinels are running: `docker-compose ps` |
| Data lost after container restart | Persisten folders not mapped | Ensure docker-compose.yml has volumes for /data and /etc/redis |
| Slow Pub/Sub messages | Network latency or listener blocking | Check subscriber thread pool: `RedisPubSubConfig.java` |

---

## Next Steps for Extending

1. **redis-replication**: Add manual replication demo without sentinel
2. **Performance Testing**: Load testing scripts for different patterns
3. **Monitoring**: Add Redis Exporter for Prometheus metrics
4. **Cluster Resharding**: Demo dynamic scale-up/down scenarios
5. **Advanced Patterns**: Streams, Sorted Sets, Lua scripting examples
6. **Integration Tests**: Test suites for cluster failover and lock contention

---

## Useful References

- [Spring Data Redis Docs](https://spring.io/projects/spring-data-redis)
- [Redis Sentinel Guide](https://redis.io/docs/management/sentinel/)
- [Lettuce Java Client](https://lettuce.io/)
- [Redis Configuration](https://redis.io/docs/management/config/) (redis.conf options)
