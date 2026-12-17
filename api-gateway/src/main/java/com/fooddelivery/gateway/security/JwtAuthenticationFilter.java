package com.fooddelivery.gateway.security;

import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

/**
 * Runs on every request before it is routed: public paths pass, everything else needs a valid token,
 * so requests without one are rejected here and never reach a service.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    /** Request attribute holding the caller's user id; the rate limiter uses it as its key. */
    public static final String USER_ID_ATTRIBUTE = "userId";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtValidator jwtValidator;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (isPublic(request)) {
            return chain.filter(exchange);
        }

        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            return unauthorized(exchange, "Missing bearer token");
        }

        Optional<Long> userId = jwtValidator.validate(header.substring(BEARER_PREFIX.length()));
        if (userId.isEmpty()) {
            return unauthorized(exchange, "Invalid or expired token");
        }

        exchange.getAttributes().put(USER_ID_ATTRIBUTE, userId.get());
        // The Authorization header is forwarded unchanged: the service reads the user's id and role from it.
        return chain.filter(exchange);
    }

    private boolean isPublic(ServerHttpRequest request) {
        String path = request.getPath().value();
        HttpMethod method = request.getMethod();
        return path.startsWith("/actuator/health")
                || (HttpMethod.POST.equals(method)
                    && (path.equals("/api/customers/register") || path.equals("/api/customers/login")))
                || (HttpMethod.GET.equals(method) && path.startsWith("/api/restaurants"));
    }

    /** Same JSON shape as the services' error responses. */
    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = """
                {"timestamp":"%s","status":401,"error":"Unauthorized","message":"%s","path":"%s"}"""
                .formatted(Instant.now(), message, exchange.getRequest().getPath().value());
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    /** Negative order: runs before the routing filters and before the rate limiter. */
    @Override
    public int getOrder() {
        return -1;
    }
}
