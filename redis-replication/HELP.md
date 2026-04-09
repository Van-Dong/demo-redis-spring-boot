# Lưu ý với redis replication trong spring-boot-starter-data-redis
+ Spring Data Redis + Lettuce không support để read replica trong mode redis replication 
+ Do đó ta phải tự tạo nhiều connection thủ công: 1 tới redis-master, 1 tới replica-1, 1 tới replica-2,...
+ Chính vì vậy nên redis replication ít dùng trong thực tế, bởi cấu hình khó