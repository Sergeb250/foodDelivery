package com.fooddelivery.gateway.config;

import com.fooddelivery.gateway.security.JwtAuthenticationFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimitConfig {

    /** One request budget per user (not per IP), so one busy user cannot use up everyone else's. */
    @Bean
    public KeyResolver userKeyResolver() {
        return exchange -> Mono.justOrEmpty(exchange.<Long>getAttribute(JwtAuthenticationFilter.USER_ID_ATTRIBUTE))
                .map(String::valueOf);
    }
}
