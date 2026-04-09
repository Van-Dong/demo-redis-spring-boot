package com.dongnv.demo_redis.subscriber;

import org.springframework.stereotype.Component;

@Component
public class UserSubscriber {

    public void handleMessage(String message) {
        System.out.println("Received: " + message);
    }

}
