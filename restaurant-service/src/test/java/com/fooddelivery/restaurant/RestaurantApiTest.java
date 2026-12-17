package com.fooddelivery.restaurant;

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

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** restaurant-service on its own. Tokens are signed here with the shared secret, as customer-service would. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RestaurantApiTest {

    private static final String NEW_RESTAURANT = """
            {"name": "Bob's Bistro", "cuisineType": "French", "address": "9 Liberation Road", "city": "Accra"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Value("${app.jwt.secret}")
    private String secret;

    @Test
    void browsingIsPublic() throws Exception {
        mockMvc.perform(get("/api/restaurants").param("city", "Kumasi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].ownerId").value(5))
                .andExpect(jsonPath("$[0].ownerName").value("Carol Asante"));
        mockMvc.perform(get("/api/restaurants/1/menu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)));
        mockMvc.perform(get("/api/restaurants/1/menu").param("availableOnly", "true"))
                .andExpect(jsonPath("$", hasSize(3)));
        mockMvc.perform(get("/api/restaurants/99")).andExpect(status().isNotFound());
    }

    @Test
    void ownerFromTheTokenBecomesTheRestaurantOwner() throws Exception {
        mockMvc.perform(post("/api/restaurants").header(HttpHeaders.AUTHORIZATION, bearer(4, "bob", "Bob Owusu",
                                "RESTAURANT_OWNER"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_RESTAURANT))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerId").value(4))
                .andExpect(jsonPath("$.ownerName").value("Bob Owusu"));
    }

    @Test
    void onlyOwnersMayChangeRestaurants() throws Exception {
        mockMvc.perform(post("/api/restaurants").header(HttpHeaders.AUTHORIZATION, bearer(2, "alice",
                                "Alice Mensah", "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_RESTAURANT))
                .andExpect(status().isForbidden());
        // Bob owns restaurants 1 and 2, not Carol's restaurant 3.
        mockMvc.perform(put("/api/restaurants/3").header(HttpHeaders.AUTHORIZATION, bearer(4, "bob", "Bob Owusu",
                                "RESTAURANT_OWNER"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_RESTAURANT))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/restaurants").contentType(MediaType.APPLICATION_JSON).content(NEW_RESTAURANT))
                .andExpect(status().isUnauthorized());
    }

    private String bearer(long id, String username, String name, String role) {
        String token = Jwts.builder()
                .subject(username)
                .claim("userId", id)
                .claim("name", name)
                .claim("role", role)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        return "Bearer " + token;
    }
}
