package com.fooddelivery.gateway;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * Gateway on its own, with no service registered: a request the JWT filter lets through ends in the circuit
 * breaker fallback (503, nowhere to route it), a request it blocks ends in 401.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "eureka.client.enabled=false")
@AutoConfigureWebTestClient
class GatewayApiTest {

    @Autowired
    private WebTestClient client;

    @Value("${app.jwt.secret}")
    private String secret;

    @Test
    void protectedPathWithoutTokenIs401() {
        client.get().uri("/api/orders/my").exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.message").isEqualTo("Missing bearer token");
    }

    @Test
    void invalidTokenIs401() {
        client.get().uri("/api/orders/my").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token").exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.message").isEqualTo("Invalid or expired token");
    }

    @Test
    void validTokenPassesTheFilter() {
        client.get().uri("/api/orders/my").header(HttpHeaders.AUTHORIZATION, "Bearer " + token()).exchange()
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.message").isEqualTo("order-service is unavailable, please try again later");
    }

    @Test
    void publicPathNeedsNoToken() {
        client.get().uri("/api/restaurants").exchange()
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.message").isEqualTo("restaurant-service is unavailable, please try again later");
    }

    @Test
    void internalPathsAreNotRouted() {
        client.get().uri("/internal/customers/drivers").header(HttpHeaders.AUTHORIZATION, "Bearer " + token()).exchange()
                .expectStatus().isNotFound();
    }

    private String token() {
        return Jwts.builder()
                .subject("alice")
                .claim("userId", 2L)
                .claim("role", "CUSTOMER")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }
}
