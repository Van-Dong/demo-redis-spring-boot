⚙️ Khởi tạo cluster

Sau khi chạy:
```
docker-compose up -d
```

👉 Tạo cluster (rất quan trọng, nhiều người quên bước này):

```
docker exec -it redis-node-1 redis-cli --cluster create \
redis-node-1:7001 \
redis-node-2:7002 \
redis-node-3:7003 \
redis-node-4:7004 \
redis-node-5:7005 \
redis-node-6:7006 \
--cluster-replicas 1
```

👉 Khi hỏi yes/no → gõ yes

🧠 Giải thích nhanh (quan trọng)
+ --cluster-enabled yes → bật cluster mode
+ --cluster-config-file nodes.conf → Redis tự lưu topology cluster
+ --cluster-replicas 1 → mỗi master có 1 replica
+ 6 node → Redis sẽ tự chia:
  + 3 master
  + 3 replica