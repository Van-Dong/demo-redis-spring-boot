package com.dongnv.demo_redis.config;

import com.dongnv.demo_redis.subscriber.UserSubscriber;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.adapter.MessageListenerAdapter;

import java.util.concurrent.Executors;

@Configuration
public class RedisPubSubConfig {

    /** Mô hình kiến trúc Pub/Sub trong Spring sử dụng Redis
     * Publisher (RedisTemplate.convertAndSend)
     *         ↓
     *      Redis
     *         ↓
     * RedisMessageListenerContainer
     *         ↓
     *      Subscriber (MessageListener)
     */
    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(
            RedisConnectionFactory redisConnectionFactory,
            MessageListenerAdapter userAdapter
    ) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redisConnectionFactory);

        // subcribe chanel - thường để 1 kênh chung và trong message có trường eventType (ORDER.CREATED,...) để routing => dễ scale, dễ quản lý nhưng cần code thêm
        // Nếu có nhiều channel => cần inject nhiều messageListenerAdapter tương ứng rồi thêm topic tương ứng
        container.addMessageListener(userAdapter, new ChannelTopic("user-channel"));
        container.setTaskExecutor(Executors.newFixedThreadPool(5)); // config thread pools dùng chung cho listener

        return container;
    }

    /**
     * Lưu ý: mỗi channel một MessageListenerAdapter
     *  => nếu có nhiều channel thì cần tạo MessageListenerAdapter và bean Subscriber tương ứng
     */
    @Bean
    public MessageListenerAdapter userAdapter(UserSubscriber userSubscriber) {
        return new MessageListenerAdapter(userSubscriber, "handleMessage");
    }
}
