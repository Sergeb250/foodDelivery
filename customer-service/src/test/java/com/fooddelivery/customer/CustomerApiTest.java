package com.fooddelivery.customer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** customer-service on its own: register, login, profile access and the driver list other services use. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registerThenLoginThenReadOwnProfile() throws Exception {
        String body = """
                {"username": "newbie", "email": "newbie@test.com", "password": "Secret123!",
                 "firstName": "New", "lastName": "Bie", "deliveryAddress": "1 Ring Road", "city": "Accra"}
                """;
        mockMvc.perform(post("/api/customers/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customer.role").value("CUSTOMER"));

        String token = login("newbie", "Secret123!");
        mockMvc.perform(get("/api/customers/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryAddress").value("1 Ring Road"));

        mockMvc.perform(post("/api/customers/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCannotBeSelfRegistered() throws Exception {
        mockMvc.perform(post("/api/customers/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username": "sneaky", "email": "sneaky@test.com", "password": "Secret123!",
                         "firstName": "S", "lastName": "N", "role": "ADMIN"}
                        """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void customersSeeOnlyTheirOwnProfile() throws Exception {
        String alice = login("alice", "Password123!");
        mockMvc.perform(get("/api/customers/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"));
        mockMvc.perform(get("/api/customers/3").header(HttpHeaders.AUTHORIZATION, "Bearer " + alice))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/customers/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void driverListIsAvailableToOtherServicesWithoutAToken() throws Exception {
        JsonNode drivers = objectMapper.readTree(mockMvc.perform(get("/internal/customers/drivers"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(drivers).hasSize(2);
        assertThat(drivers.get(0).get("fullName").asText()).isEqualTo("Dave Tetteh");
        assertThat(drivers.get(0).has("email")).isFalse();

        // Alice is a customer, not a driver.
        mockMvc.perform(get("/internal/customers/drivers/2")).andExpect(status().isNotFound());
    }

    private String login(String username, String password) throws Exception {
        String response = mockMvc.perform(post("/api/customers/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"%s\", \"password\": \"%s\"}".formatted(username, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("token").asText();
    }
}
