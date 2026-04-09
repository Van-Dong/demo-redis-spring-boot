# Redis Learning Workspace - Quick Start Guide

> Fast reference for running, debugging, and extending Redis modules with Spring Boot

## TL;DR - Run Your Module

### 1. Standalone (5 min, basic Pub/Sub + caching)
```bash
cd redis-standalone
docker-compose up -d
cd demo-redis && ./mvnw spring-boot:run
# 🌐 http://localhost:8080
```

### 2. Sentinel (5 min, HA failover)
```bash
cd redis-sentinel
docker-compose up -d
cd spring-boot && ./mvnw spring-boot:run
# 🌐 http://localhost:8080
```

### 3. Cluster (10 min, distributed sharding + locks)
```bash
cd redis-cluster
docker-compose up -d
# ⚠️ CRITICAL: Initialize cluster (one-time)
docker exec -it redis-node-1 redis-cli --cluster create \
  redis-node-1:7001 redis-node-2:7002 redis-node-3:7003 \
  redis-node-4:7004 redis-node-5:7005 redis-node-6:7006 \
  --cluster-replicas 1
# Type 'yes' when prompted
cd spring-boot && ./mvnw spring-boot:run
# 🌐 http://localhost:8080
```

---

## Module Comparison

| Feature | Standalone | Sentinel | Cluster |
|---------|-----------|----------|---------|
| **Nodes** | 1 Redis | 1 Master + 2 Replicas + 3 Sentinels | 6 nodes (3 M + 3 R) |
| **Failover** | ❌ None | ✅ Auto (quorum 2/3) | ✅ Auto (gossip) |
| **Sharding** | ❌ Single DB | ❌ Single Master | ✅ 3 Masters |
| **Pub/Sub** | ✅ Yes | ✅ Yes | ❌ No |
| **Locks** | ❌ Not demo'd | ❌ Not demo'd | ✅ Lua-verified |
| **Rate Limit** | ❌ Not demo'd | ❌ Not demo'd | ✅ Fixed-window |
| **API Endpoints** | `/api/v1/user/message` | `/api/products` (CRUD) | `/api/products` (CRUD) + `/lock/...` + `/rate/...` |
| **Best For** | Learning basics | Learning HA patterns | Learning sharding + distributed systems |

---

## Common Commands

### View Logs
```bash
# All services
docker-compose logs -f

# Specific service
docker-compose logs -f redis-master
docker-compose logs -f redis-sentinel-1
```

### Test Redis Connection
```bash
# Standalone
docker exec -it redis redis-cli PING

# Sentinel Master
docker exec -it redis-master redis-cli PING

# Cluster - any node
docker exec -it redis-node-1 redis-cli -p 7001 PING

# Sentinel status
docker exec -it redis-sentinel-1 redis-cli -p 26379 PING
docker exec -it redis-sentinel-1 redis-cli -p 26379 sentinel masters
```

### Inspect Data
```bash
# List all keys
docker exec -it redis redis-cli KEYS '*'

# Cluster: inspect specific slot
docker exec -it redis-node-1 redis-cli -p 7001 cluster keyslot "product:<uuid>"

# Cluster: view nodes
docker exec -it redis-node-1 redis-cli -p 7001 cluster nodes

# Check replication status (sentinel/cluster)
docker exec -it redis-master redis-cli info replication
```

### Reset Everything
```bash
# Stop containers (keep volumes)
docker-compose down

# Full reset (delete all data)
docker-compose down -v

# Restart one service
docker-compose restart redis
```

---

## Project Structure

```
redis/
├── .github/
│   └── copilot-instructions.md          # Full workspace documentation
├── redis-standalone/
│   ├── docker-compose.yml               # Single Redis node
│   └── demo-redis/
│       ├── pom.xml
│       └── src/main/java/.../
│           ├── config/RedisCacheConfig, RedisPubSubConfig
│           ├── controller/UserController
│           ├── service/UserService
│           ├── model/User
│           └── subscriber/UserSubscriber
├── redis-sentinel/
│   ├── docker-compose.yml               # Master + 2 replicas + 3 sentinels
│   ├── redis/master/redis.conf
│   ├── redis/slave/redis.conf
│   └── spring-boot/
│       ├── application.yml
│       ├── application-local-template.yml
│       └── src/main/java/.../
│           ├── config/RedisConfig       # SocketAddressResolver for IDE
│           ├── controller/ProductController
│           ├── service/ProductService
│           └── model/Product
├── redis-cluster/
│   ├── docker-compose.yml               # 6 nodes cluster mode
│   └── spring-boot/
│       ├── application.yml
│       └── src/main/java/.../
│           ├── config/ClusterConfig, RedisCacheConfig, RedisTemplateConfig
│           ├── controller/ProductController
│           ├── service/ProductService, RedisClient
│           └── model/Product
└── redis-replication/                   # Placeholder (empty)
    └── docker-compose.yml
```

---

## Development Patterns

### Serialization (All Modules)
```java
// Keys: StringRedisSerializer → plain text keys
// Values: GenericJackson2JsonRedisSerializer → JSON objects
redisTemplate.getStringSerializer();        // Keys
redisTemplate.getValueSerializer();         // Values (JSON)
```

### Spring Cache (All Modules)
```java
@EnableCaching  // ← Enable on @SpringBootApplication

// Cache reads
@Cacheable("products")
public Product getProduct(UUID id) { ... }

// Invalidate cache
@CacheEvict("products")
public void updateProduct(UUID id, Product p) { ... }
```

### Cluster-Safe Operations (Cluster Module Only)
```java
// ✅ SAFE: Single-key operations on any master
redisTemplate.opsForValue().set("user:123:name", "Alice");
redisTemplate.opsForHash().put("product:456", "price", "99.99");

// ❌ AVOID: Multi-key operations (keys may map to different slots)
// redisTemplate.opsForList().rightPush("queue:new", "item");  // Multi-key
// NO redisTemplate.keys("*");  // Only works on one node at a time

// ✅ CLUSTER-SAFE ALTERNATIVE: Use Set for indexing
redisTemplate.opsForSet().add("product-index", "456", "789");
Set<String> ids = redisTemplate.opsForSet().members("product-index");
```

### Distributed Locks (Cluster Module)
```java
// Acquire: SET key owner NX EX ttl
String owner = UUID.randomUUID().toString();
Boolean acquired = redisClient.tryLock("process:critical", owner, 30);

// Release: Only release if we're the owner (Lua atomicity)
if (acquired) {
    redisClient.unlock("process:critical", owner);
}
```

### Rate Limiting (Cluster Module)
```java
// Fixed-window counter pattern
String window = "requests:" + clientId + ":" + Instant.now().getEpochSecond() / 60;
Long count = redisTemplate.opsForValue().increment(window);
redisTemplate.expire(window, 61, TimeUnit.SECONDS);  // TTL per window

if (count > LIMIT) {
    // Rate limited!
}
```

---

## Debugging Tips

### IDE Won't Connect to Redis
**Problem**: `Connection refused` or `Cannot resolve hostname`

**Solution**: Cluster and Sentinel use Docker internal DNS (redis-node-1, redis-master).
- ✅ **Running app in Docker container**: Works automatically
- ✅ **Running app in IDE (host machine)**: Custom SocketAddressResolver remaps to 127.0.0.1

Check [ClusterConfig.java](redis-cluster/spring-boot/src/main/java/com/dongnv/demo_redis_cluster/config/ClusterConfig.java) and [RedisConfig.java](redis-sentinel/spring-boot/src/main/java/com/dongnv/demo_redis_sentinel/config/RedisConfig.java) for mapping logic.

### High Latency / Slow Responses
**Problem**: Redis operations taking 100ms+ per request

**Check**:
1. Network connectivity: `docker-compose ps` (all containers healthy?)
2. Cluster topology: `docker exec redis-node-1 redis-cli -p 7001 cluster info`
3. RedisTemplate serialization: Ensure you're using Jackson2JsonRedisSerializer, not custom serializers
4. Thread pools: Check `spring.data.redis.lettuce.pool.max-active`
5. Key lookups: Are you scanning all keys with `KEYS *`? Use Sets/Hashes instead

### Sentinel Failover Not Working
**Problem**: Master fails but no promotion happens

**Check**:
1. All 3 sentinels healthy: `docker-compose ps` 
2. Sentinel quorum: `docker exec redis-sentinel-1 redis-cli -p 26379 sentinel masters`
3. Monitor logs: `docker-compose logs redis-sentinel-1`
4. Trigger manually: `docker exec redis-master redis-cli SHUTDOWN`

### Cluster Errors: MOVED / ASK Redirects
**Problem**: Cluster topology changes aren't being auto-detected

**Solution**: ClusterConfig.java enables topology refresh:
- **Adaptive**: On every MOVED/ASK error, topology syncs
- **Periodic**: Every 30 seconds, forced topology refresh

Retry the operation; Lettuce will handle redirects automatically (max 3 redirects per request).

---

## Build & Deployment

### Build Current Module
```bash
./mvnw clean install
./mvnw spring-boot:run
```

### Build All Modules
```bash
# From root redis/
./mvnw clean install -DskipTests
# Creates JARs in each module's target/ folder
```

### Runtime Requirements
- Java 17+
- Docker & Docker Compose
- Maven (via `./mvnw` wrapper)

### Application Startup
All modules listen on **http://localhost:8080** by default.

```bash
# Health check
curl http://localhost:8080/actuator/health

# Standalone: Pub/Sub endpoint
curl -X POST http://localhost:8080/api/v1/user/message

# Sentinel/Cluster: Product CRUD
curl http://localhost:8080/api/products
curl http://localhost:8080/api/products/create
```

---

## Next Steps

1. **Run Standalone** → understand basic Pub/Sub + caching
2. **Test Failover in Sentinel** → kill master, watch replica promote
3. **Explore Cluster** → understand sharding, custom SocketAddressResolver, ReadFrom routing
4. **Extend**: Add Sorted Sets (leaderboards), Streams, or custom Lua scripts

---

## Documentation Map

- **Full details**: [.github/copilot-instructions.md](.github/copilot-instructions.md)
- **Cluster-specific**: [redis-cluster/HELP.md](redis-cluster/HELP.md)
- **Sentinel-specific**: [redis-sentinel/README.md](redis-sentinel/README.md)
- **Standalone-specific**: [redis-standalone/HELP.md](redis-standalone/HELP.md)

---

**Last updated**: April 2026 | **Status**: ✅ All 3 modules functional
