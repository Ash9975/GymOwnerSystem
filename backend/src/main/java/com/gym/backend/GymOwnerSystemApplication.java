package com.gym.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class GymOwnerSystemApplication {
    public static void main(String[] args) {
        SpringApplication.run(GymOwnerSystemApplication.class, args);
    }
}