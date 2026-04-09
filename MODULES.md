# Redis Modules Decision Matrix & Learning Path

## Which Module Should I Use?

### Learning Path (Recommended Order)

```
1. STANDALONE (1 hour)
   ↓ Learn: Basic caching, Pub/Sub, TTL management
   ↓ 3 endpoints, single Redis node
   ↓
2. SENTINEL (2 hours)
   ↓ Learn: High-availability patterns, automatic failover, quorum voting
   ↓ 3 sentinels, 1 master, 2 replicas, custom DNS resolution
   ↓
3. CLUSTER (3 hours)
   ↓ Learn: Sharding, consistent hashing, topology management
   ↓ Distributed locks, rate limiting, read scaling
   ↓ 6 nodes (3 masters partition data, 3 replicas read)
```

---

## Quick Decision Tree

**Q: I just want to learn Redis basics**
→ **Use Standalone** — simplest setup, pure Redis operations

**Q: I need failover / HA in production**
→ **Use Sentinel** — master election, automatic replica promotion

**Q: My data is too big for one master**
→ **Use Cluster** — automatic sharding across 3 masters, read scaling to replicas

**Q: I need distributed locks or rate limiting**
→ **Use Cluster** — has Lua-verified locks and fixed-window rate limiting

**Q: I need Pub/Sub messaging**
→ **Standalone or Sentinel** — Cluster doesn't support Pub/Sub in distributed context

**Q: I want to test failover behavior**
→ **Sentinel** — kill master with `docker exec redis-master redis-cli SHUTDOWN`, watch promotion in 5-10s

---

## Feature Matrix

| Feature | Standalone | Sentinel | Cluster |
|---------|-----------|----------|---------|
| **Setup Time** | 2 min | 5 min | 10 min |
| **Complexity** | Low | Medium | High |
| **Redis Nodes** | 1 | 3 (1M+2R) | 6 (3M+3R) |
| **Sentinel/Cluster Coordinators** | None | 3 Sentinels | Internal Gossip |
| **Data Partitioning** | Single DB | Single Master | 3 Master Shards |
| **Auto Failover** | ❌ | ✅ (2/3 quorum) | ✅ (gossip consensus) |
| **Pub/Sub** | ✅ | ✅ | ❌ |
| **Cache-Aside** | ✅ | ✅ | ✅ |
| **Distributed Locks** | ❌ | ❌ | ✅ (Lua + SET NX) |
| **Rate Limiting** | ❌ | ❌ | ✅ (fixed-window) |
| **Read Scaling** | ❌ | ⚠️ (manual) | ✅ (ReadFrom.REPLICA_PREFERRED) |
| **Max Data Size** | Node RAM | Node RAM | 3× Node RAM |
| **Typical Use** | Dev/Testing | Production HA | Production Distributed |

---

## Architecture Patterns by Module

### Standalone: Single-Node Simplicity
```
┌─────────────┐
│ Spring Boot │  @EnableCaching
└──────┬──────┘  UserController
       │         UserSubscriber (Pub/Sub)
       ↓
┌─────────────────────────────────┐
│ Redis 7.2                       │
│ 127.0.0.1:6379                  │
│ AOF + RDB Persistence           │
└─────────────────────────────────┘

Key Patterns:
- users:<username> (string/hash)
- cache: userdata for 5min
- Pub/Sub channels: user-channel-*
- Simple CRUD + messaging
```

### Sentinel: HA with Health Monitoring
```
┌─────────────┐
│ Spring Boot │  Custom SocketAddressResolver
└─────┬───────┘  (docker hostname → 127.0.0.1)
      │
      ↓
┌──────────────────────────────────────────┐
│ Sentinel (Redis Cluster Orchestration)   │
│ ┌─────────────┬─────────────┬─────────────┐
│ │ Sentinel 1  │ Sentinel 2  │ Sentinel 3  │
│ │ :26379      │ :26380      │ :26381      │
│ │ Quorum: 2/3 │             │ (Master ID) │
│ └─────────────┴─────────────┴─────────────┘
│ Monitors: redis-master and replicas
└──────┬───────────────────────────────────┘
       │
       ↓
┌──────────────────────────────────────────┐
│ Redis Data Layer                         │
│ ┌──────────────┬──────────────┬──────────────┐
│ │ Master       │ Replica 1    │ Replica 2    │
│ │ :6379        │ :6380        │ :6381        │
│ │ (Primary)    │ (Read-only)  │ (Read-only)  │
│ │ RDB+AOF      │ Replication  │ Replication  │
│ └──────────────┴──────────────┴──────────────┘
└──────────────────────────────────────────┘

Key Patterns:
- product:<UUID> (hash, 1h TTL)
- Manual failover testing
- Quorum voting for master election
- Automatic replica promotion
```

### Cluster: Distributed Sharding with Read Scaling
```
┌──────────────┐
│ Spring Boot  │  Custom SocketAddressResolver
│ ClusterConfig│  ReadFrom.REPLICA_PREFERRED
└──────┬───────┘  Topology Refresh: 30s + on MOVED/ASK
       │
       ↓
┌──────────────────────────────────────────────────────────────┐
│ Redis Cluster Gossip Protocol                                │
│ ┌──────────────────────────────────────────────────────────┐ │
│ │ Master Slot Partition (automatic via cluster-replicas 1)│ │
│ │ ┌──────────────────┬──────────────────┬──────────────────┐
│ │ │ Master 1         │ Master 2         │ Master 3         │
│ │ │ :7001            │ :7002            │ :7003            │
│ │ │ (Slots 0-5460)   │ (Slots 5461-10922)(Slots 10923-16383)
│ │ │ ↓ Replicate       │ ↓ Replicate       │ ↓ Replicate      │
│ │ │ Replica 1 (:7004)│ Replica 1 (:7005)│ Replica 1 (:7006)│
│ │ └──────────────────┴──────────────────┴──────────────────┘
│ │ Reads distributed to replicas (ReadFrom.REPLICA_PREFERRED)
│ └──────────────────────────────────────────────────────────┘
└──────────────────────────────────────────────────────────────┘

Key Patterns:
- product:<UUID> (hash) — auto-sharded by hash slot
- product-index (set) — O(1) ID lookup without KEYS command
- Distributed locks with owner verification (Lua script)
- Rate limiting via fixed-window counters
- NO Pub/Sub, NO multi-key transactions
- Cluster-aware: All ops on single keys only
```

---

## Configuration Checklist

### Before Running Standalone
- ✅ Docker running
- ✅ cd `redis-standalone`
- ✅ `docker-compose up -d`
- ✅ `cd demo-redis && ./mvnw spring-boot:run`

### Before Running Sentinel
- ✅ Docker running
- ✅ cd `redis-sentinel`
- ✅ `docker-compose up -d`
- ✅ Verify: `docker-compose ps` (all healthy)
- ✅ `cd spring-boot && ./mvnw spring-boot:run`
- ℹ️ DNS: App auto-resolves redis-master → 127.0.0.1:6379

### Before Running Cluster
- ✅ Docker running
- ✅ cd `redis-cluster`
- ✅ `docker-compose up -d`
- ✅ Verify: `docker-compose ps` (all healthy)
- ⚠️ **CRITICAL**: Initialize cluster (one-time only):
  ```bash
  docker exec -it redis-node-1 redis-cli --cluster create \
    redis-node-1:7001 redis-node-2:7002 redis-node-3:7003 \
    redis-node-4:7004 redis-node-5:7005 redis-node-6:7006 \
    --cluster-replicas 1
  # Type 'yes' when prompted
  ```
- ✅ Verify: `docker exec -it redis-node-1 redis-cli -p 7001 cluster info`
- ✅ `cd spring-boot && ./mvnw spring-boot:run`

---

## Common Development Tasks

### Task: Add a new cache entry with custom TTL
**Module**: Any
**File**: `RedisCacheConfig.java` or `RedisTemplate`

```java
// Add new cache definition
@Bean
public CacheManager cacheManager(RedisConnectionFactory cf) {
    RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
        .entryTtl(Duration.ofMinutes(30));
    
    RedisCacheConfiguration orderConfig = RedisCacheConfiguration.defaultCacheConfig()
        .entryTtl(Duration.ofHours(24));  // ← New cache with 24h TTL
    
    return RedisCacheManager.create(
        RedisCacheManagerBuilder.fromConnectionFactory(cf)
            .cacheDefaults(defaultConfig)
            .withCacheConfiguration("orders", orderConfig)
            .build()
    );
}

// Use in service
@Service
public class OrderService {
    @Cacheable(value = "orders", key = "#orderId")
    public Order getOrder(String orderId) { ... }
}
```

### Task: Implement a distributed lock
**Module**: Cluster (Sentinel/Standalone can't verify lock ownership across replicas)
**File**: `RedisClient.java`

```java
public boolean tryLock(String key, String owner, int ttlSeconds) {
    String result = redisTemplate.execute((RedisCallback<String>) connection -> {
        Boolean success = connection.setNX(
            key.getBytes(),
            (owner + ":" + System.currentTimeMillis()).getBytes(),
            Expiration.seconds(ttlSeconds)
        );
        return success ? "OK" : null;
    });
    return result != null;
}

public boolean unlock(String key, String owner) {
    // Lua script: only unlock if owner matches
    // Prevents race condition: owner A unlocks owner B's lock
    String script = "if redis.call('get', KEYS[1]) == ARGV[1] then " +
                    "  return redis.call('del', KEYS[1]) " +
                    "else return 0 end";
    return (Long) redisTemplate.execute(
        new DefaultRedisScript<>(script, Long.class),
        List.of(key),
        owner
    ) > 0;
}
```

### Task: Debug slow queries
**All Modules**

```bash
# Enable slow log (1ms threshold)
docker exec -it redis redis-cli CONFIG SET slowlog-log-slower-than 1000

# View slow log
docker exec -it redis redis-cli SLOWLOG GET 10

# For cluster, check each node
docker exec -it redis-node-1 redis-cli -p 7001 SLOWLOG GET 10
docker exec -it redis-node-2 redis-cli -p 7002 SLOWLOG GET 10
```

### Task: Monitor replication lag (Sentinel/Cluster)
**File**: CLI commands

```bash
# Sentinel: Check replica offset
docker exec -it redis-master redis-cli INFO replication
# Look for "slave0:offset=" and "master_repl_offset="

# Cluster: Check replica offset
docker exec -it redis-node-1 redis-cli -p 7001 INFO replication
```

---

## Troubleshooting by Module

### Standalone Issues
| Issue | Fix |
|-------|-----|
| Port 6379 already in use | `docker-compose down -v` or use different port in docker-compose.yml |
| Pub/Sub not receiving messages | Check RedisPubSubConfig.java listener count |
| Cache not working | Ensure `@EnableCaching` on main class |

### Sentinel Issues
| Issue | Fix |
|-------|-----|
| Connect refused from IDE | Custom SocketAddressResolver auto-maps Docker DNS to 127.0.0.1 |
| Failover not happening | Verify 3 sentinels healthy: `docker-compose ps` |
| Quorum warnings in logs | Check 2+ sentinels running |

### Cluster Issues
| Issue | Fix |
|-------|-----|
| Cluster initialization fails | Ensure all 6 nodes healthy: `docker-compose ps` |
| MOVED redirects in logs | Cluster auto-detecting topology, normal up to 3 redirects |
| Topology refresh lagging | Check every 30s + on MOVED/ASK, not every request |
| KEYS command returns partial results | This is expected! Use Set indexes instead |

---

## Next Steps After Familiarization

1. **Custom Lua Scripts** → Extend RedisClient for complex operations
2. **Monitoring** → Add Redis Exporter + Prometheus for metrics
3. **Performance Testing** → Load test each module with JMH
4. **Cluster Resharding** → Add/remove nodes dynamically
5. **Streams** → Demo Redis Streams for event logging
6. **Sorted Sets** → Demo leaderboards with ZADD/ZRANGE

---

**Ready to dive in?** Start with [QUICK_START.md](QUICK_START.md) or jump to [.github/copilot-instructions.md](.github/copilot-instructions.md) for full details.
