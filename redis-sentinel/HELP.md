# Lưu ý với redis-sentinel
+ Các cấu hình trong file application sau chỉ có tác dụng kết nối tới Redis và dùng Sentinel để tìm master thôi
```
spring:
  application:
    name: demo-redis-sentinel
  data:
    redis:
      sentinel:
        master: mymaster
        nodes:
          - localhost:26379
          - localhost:26380
          - localhost:26381
      timeout: 2000ms
      lettuce:
        pool:
          max-active: 8
          max-idle: 8
          min-idle: 0
          max-wait: -1ms
          time-between-eviction-runs: 60s
        read-from: replica-preferred  # dùng để read/write splitting (nếu không nó chỉ read/write từ master thôi)
```
+ Lưu ý: spring.data.redis.lettuce.read-from=REPLICA_PREFERRED chỉ hỗ trợ từ Spring Boot 3.4+ thôi
  + Do đó nếu bạn dùng phiên bản Spring Boot cũ thì ta phải custom bằng LettuceConnectionFactory trong java code
+ Cẩn thận với vấn đề local/dev chạy standalone còn production chạy redis-sentinel
  + => cần có cơ chế switch sentinel/standalone
+ Để xem các lệnh chạy trên redis, ta có thể exec vào container và chạy lệnh sau để xem log
  + ```redis-cli MONITOR | grep "product:"```
+ Lưu ý: trong file docker-compose cần set cấu hình slave annouce hostname để tránh dùng IP internal của docker 