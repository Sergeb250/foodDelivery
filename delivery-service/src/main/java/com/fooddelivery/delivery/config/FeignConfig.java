package com.fooddelivery.delivery.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fooddelivery.delivery.exception.BadRequestException;
import com.fooddelivery.delivery.exception.ResourceNotFoundException;
import com.fooddelivery.delivery.exception.ServiceUnavailableException;
import feign.RequestInterceptor;
import feign.Response;
import feign.codec.ErrorDecoder;
import org.springframework.cloud.openfeign.CircuitBreakerNameResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.io.InputStream;

/** Applies to every @FeignClient of this service. */
@Configuration
public class FeignConfig {

    /** Sends the logged-in user's token along, so the other service applies its own access rules. */
    @Bean
    public RequestInterceptor forwardAuthorizationHeader() {
        return template -> {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
                String authorization = attributes.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
                if (authorization != null) {
                    template.header(HttpHeaders.AUTHORIZATION, authorization);
                }
            }
        };
    }

    /**
     * One circuit breaker per called service ("restaurant-service"), not one per method: when a service is down,
     * all its calls fail together, so they should open together.
     */
    @Bean
    public CircuitBreakerNameResolver circuitBreakerNameResolver() {
        return (feignClientName, target, method) -> feignClientName;
    }

    /** Turns an error answer from another service into this service's own exceptions. */
    @Bean
    public ErrorDecoder errorDecoder(ObjectMapper objectMapper) {
        return (methodKey, response) -> {
            String service = response.request().requestTemplate().feignTarget().name();
            String message = readMessage(response, objectMapper);
            return switch (response.status()) {
                case 400, 409 -> new BadRequestException(message);
                case 401, 403 -> new AccessDeniedException(message);
                case 404 -> new ResourceNotFoundException(message);
                default -> new ServiceUnavailableException(service);
            };
        };
    }

    // Our services answer errors as {"message": "..."}; keep that text for the caller.
    private static String readMessage(Response response, ObjectMapper objectMapper) {
        if (response.body() == null) {
            return "Request failed with status " + response.status();
        }
        try (InputStream body = response.body().asInputStream()) {
            JsonNode json = objectMapper.readTree(body);
            if (json != null && json.hasNonNull("message")) {
                return json.get("message").asText();
            }
        } catch (IOException ignored) {
            // Not JSON: fall through to the generic message.
        }
        return "Request failed with status " + response.status();
    }
}
