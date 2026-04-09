package com.dongnv.demo_redis.service;

import com.dongnv.demo_redis.model.User;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Service minh họa việc sử dụng Spring Cache với @Cacheable và @CacheEvict.
 * - `getProfile` được cache vào cache tên "users" với key = id của user
 * - `updateProfile` sẽ xóa (evict) entry trong cache để lần đọc tiếp theo lấy dữ liệu mới
 */
@Service
public class UserService {

    @Cacheable(value = "users", key = "#id") // Tạo key theo format `cacheName::key` => users::123
    public User getProfile(String id) {
        // Giả lập một cuộc gọi đắt tiền tới DB / tính toán
        try {
            Thread.sleep(200); // giả lập thời gian chậm trễ
        } catch (InterruptedException ignored) {}
        return new User(id, "User-" + id);
    }

    @CacheEvict(value = "users", key = "#id")
    public User updateProfile(String id, User incoming) {
        // Giả lập cập nhật vào DB
        try {
            Thread.sleep(100); // giả lập độ trễ khi ghi
        } catch (InterruptedException ignored) {}
        // Trả về user đã cập nhật - trong app thật cần persist vào DB
        return new User(id, incoming.getName());
    }
}
