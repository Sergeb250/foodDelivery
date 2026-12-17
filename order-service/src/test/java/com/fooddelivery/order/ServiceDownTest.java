package com.fooddelivery.order;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real Feign clients, but customer-service is registered at a port where nothing listens:
 * the caller must get a clear 503 from the fallback, not a 500 or a hanging request, and the circuit must open.
 */
// Eureka is off in tests, so the simple discovery list tells Feign where "customer-service" is.
@SpringBootTest(properties = "spring.cloud.discovery.client.simple.instances.customer-service[0].uri=http://localhost:1")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ServiceDownTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Value("${app.jwt.secret}")
    private String secret;

    @Test
    void placingAnOrderWhileCustomerServiceIsDownReturns503() throws Exception {
        placeOrder()
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("customer-service is unavailable, please try again later"));
    }

    @Test
    void repeatedFailuresOpenTheCircuit() throws Exception {
        // minimum-number-of-calls is 5 and all of them fail: the failure rate is 100%, above the 50% threshold.
        for (int i = 0; i < 5; i++) {
            placeOrder().andExpect(status().isServiceUnavailable());
        }
        CircuitBreaker circuit = circuitBreakerRegistry.circuitBreaker("customer-service");
        assertThat(circuit.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // While open, the fallback answers without calling customer-service at all.
        placeOrder().andExpect(status().isServiceUnavailable());
        assertThat(circuit.getMetrics().getNumberOfNotPermittedCalls()).isPositive();
    }

    private ResultActions placeOrder() throws Exception {
        String token = Jwts.builder()
                .subject("alice")
                .claim("userId", 2L)
                .claim("name", "Alice Mensah")
                .claim("role", "CUSTOMER")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();

        return mockMvc.perform(post("/api/orders")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"restaurantId\": 1, \"items\": [{\"menuItemId\": 1, \"quantity\": 1}]}"));
    }
}
