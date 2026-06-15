package com.chirag.service_request_platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching
public class ServiceRequestPlatformApplication {

	public static void main(String[] args) {
		SpringApplication.run(ServiceRequestPlatformApplication.class, args);
	}

}
