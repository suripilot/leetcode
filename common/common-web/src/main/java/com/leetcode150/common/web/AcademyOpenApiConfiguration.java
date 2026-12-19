package com.leetcode150.common.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

@Configuration
public class AcademyOpenApiConfiguration {

    @Bean
    public OpenAPI leetcode150OpenApi(@Value("${spring.application.name:leetcode150}") String applicationName) {
        return new OpenAPI().info(new Info()
                .title(applicationName + " API")
                .version("0.1.0"));
    }
}