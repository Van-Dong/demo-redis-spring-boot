package com.dongnv.demo_redis_sentinel.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Product implements Serializable {

    private String id;
    private String name;
    private String description;
    private double price;
    private int stock;

    @Builder.Default
    private Instant createdAt = Instant.now();
}
