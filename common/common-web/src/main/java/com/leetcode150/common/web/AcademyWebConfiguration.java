package com.leetcode150.common.web;

import java.util.List;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class AcademyWebConfiguration implements WebMvcConfigurer {

    @Bean
    public FilterRegistrationBean<CorrelationIdFilter> correlationIdFilterRegistration() {
        FilterRegistrationBean<CorrelationIdFilter> registration =
                new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    /**
     * Runs after Boot's server observation filter ({@code HIGHEST_PRECEDENCE + 1}),
     * which has already made the request's span current by then.
     */
    @Bean
    public FilterRegistrationBean<TracingMdcFilter> tracingMdcFilterRegistration() {
        FilterRegistrationBean<TracingMdcFilter> registration =
                new FilterRegistrationBean<>(new TracingMdcFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }

    @Bean
    public CorrelationSpanProcessor correlationSpanProcessor() {
        return new CorrelationSpanProcessor();
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentUserArgumentResolver());
    }
}