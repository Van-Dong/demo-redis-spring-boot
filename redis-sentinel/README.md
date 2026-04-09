# Redis Sentinel - Local Development Setup

## Kiến trúc

```
┌─────────────────────────────────────────────────────────────────┐
│                        Docker Network: redis-net                │
│                                                                 │
│  ┌──────────────┐     replicaof     ┌──────────────┐           │
│  │ redis-master │ ◄──────────────── │ redis-slave-1│           │
│  │   port 6379  │                   │   port 6379  │           │
│  └──────┬───────┘ ◄──────────────── └──────────────┘           │
│         │              replicaof    ┌──────────────┐           │
│         │                          │ redis-slave-2│           │
│         │                          │   port 6379  │           │
│         │                          └──────────────┘           │
│         │                                                       │
│         │  monitor      ┌──────────────────────────────────┐   │
│         └──────────────►│  redis-sentinel-1  (port 26379)  │   │
│         │               │  redis-sentinel-2  (port 26379)  │   │
│         └──────────────►│  redis-sentinel-3  (port 26379)  │   │
│                         └──────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────────┘

Port mapping ra host:
  redis-master   → localhost:6379
  redis-slave-1  → localhost:6380
  redis-slave-2  → localhost:6381
  sentinel-1     → localhost:26379
  sentinel-2     → localhost:26380
  sentinel-3     → localhost:26381
```

**Quorum:** 2/3 sentinels phải đồng ý mới tiến hành failover.

---

## Cấu trúc thư mục

```
redis-sentinel/
├── docker-compose.yml
├── redis/
│   ├── master/
│   │   └── redis.conf
│   └── slave/
│       └── redis.conf
└── spring-boot/
    ├── application.yml          # Kết nối từ trong Docker
    ├── application-local.yml    # Kết nối từ IDE / host
    ├── RedisConfig.java         # Spring Boot config bean
    └── pom-snippet.xml          # Maven dependencies
```

---

## Khởi động

```bash
# Vào thư mục chứa docker-compose.yml
cd redis-sentinel

# Kéo image và khởi động toàn bộ stack
docker compose up -d

# Xem logs
docker compose logs -f

# Kiểm tra trạng thái
docker compose ps
```

---

## Xác minh hoạt động

### Kiểm tra Redis Master
```bash
docker exec -it redis-master redis-cli info replication
```
Output mẫu:
```
role:master
connected_slaves:2
slave0:ip=...,port=6379,state=online,...
slave1:ip=...,port=6379,state=online,...
```

### Kiểm tra Sentinel
```bash
docker exec -it redis-sentinel-1 redis-cli -p 26379 sentinel masters
docker exec -it redis-sentinel-1 redis-cli -p 26379 sentinel get-master-addr-by-name mymaster
```

### Kiểm tra từ host (nếu cần)
```bash
redis-cli -p 26379 sentinel get-master-addr-by-name mymaster
```

---

## Kết nối từ Spring Boot

### Trường hợp 1: Spring Boot chạy trong Docker Compose (khuyến nghị)

Thêm service Spring Boot vào `docker-compose.yml`:

```yaml
  spring-app:
    image: your-spring-app:latest
    depends_on:
      - redis-sentinel-1
      - redis-sentinel-2
      - redis-sentinel-3
    networks:
      - redis-net
    environment:
      SPRING_PROFILES_ACTIVE: docker
```

Dùng `application.yml`:
```yaml
spring:
  data:
    redis:
      sentinel:
        master: mymaster
        nodes:
          - redis-sentinel-1:26379
          - redis-sentinel-2:26379
          - redis-sentinel-3:26379
```

### Trường hợp 2: Spring Boot chạy trên host / IDE

**Bước 1:** Thêm vào file hosts của Windows  
(`C:\Windows\System32\drivers\etc\hosts`) – chạy Notepad với quyền Administrator:

```
127.0.0.1  redis-master
127.0.0.1  redis-slave-1
127.0.0.1  redis-slave-2
```

> **Lý do:** Sentinel dùng `announce-hostnames yes` nên trả về hostname  
> `redis-master:6379` thay vì IP nội bộ Docker. Mapping hosts file giúp  
> Spring Boot resolve hostname đó thành `localhost:6379` (port được publish ra host).

**Bước 2:** Active profile `local` khi chạy Spring Boot:
```bash
# Maven
./mvnw spring-boot:run -Dspring.profiles.active=local

# Hoặc trong IDE: VM options
-Dspring.profiles.active=local
```

Dùng `application-local.yml`:
```yaml
spring:
  data:
    redis:
      sentinel:
        master: mymaster
        nodes:
          - localhost:26379
          - localhost:26380
          - localhost:26381
```

---

## Thêm password (tùy chọn)

1. Bỏ comment `requirepass yourpassword` trong `redis/master/redis.conf`
2. Bỏ comment `requirepass yourpassword` và `masterauth yourpassword` trong `redis/slave/redis.conf`
3. Thêm `sentinel auth-pass mymaster yourpassword` vào lệnh sentinel trong `docker-compose.yml`
4. Thêm vào `application.yml`:
   ```yaml
   spring:
     data:
       redis:
         password: yourpassword
         sentinel:
           password: yourpassword
   ```

---

## Kiểm tra Failover

```bash
# Dừng master để mô phỏng sự cố
docker stop redis-master

# Theo dõi sentinel bầu master mới (~5-10 giây)
docker exec -it redis-sentinel-1 redis-cli -p 26379 sentinel get-master-addr-by-name mymaster

# Khởi động lại master (sẽ trở thành replica sau)
docker start redis-master
```

---

## Dọn dẹp

```bash
# Dừng và xóa container, giữ volume
docker compose down

# Dừng và xóa toàn bộ (kể cả data)
docker compose down -v
```

---

## Tham khảo

- [Redis Sentinel Documentation](https://redis.io/docs/management/sentinel/)
- [Spring Data Redis - Sentinel](https://docs.spring.io/spring-data/redis/docs/current/reference/html/#redis:sentinel)
- [Lettuce Sentinel Guide](https://lettuce.io/core/release/reference/#redis-sentinel)
