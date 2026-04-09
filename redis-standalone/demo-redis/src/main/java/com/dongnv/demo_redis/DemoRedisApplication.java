package com.dongnv.demo_redis;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching // bật cơ chế AOP cache của Sping (bật Spring Cache - cái @Cachable đấy). Nên đặt ở Main class cho dễ nhìn
public class DemoRedisApplication {

	public static void main(String[] args) {
		SpringApplication.run(DemoRedisApplication.class, args);
	}

}
