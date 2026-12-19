package com.leetcode150.rbac;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.leetcode150")
public class UserRbacApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserRbacApplication.class, args);
    }
}