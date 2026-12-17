package com.fooddelivery.order;

import com.fooddelivery.order.client.CustomerClient;
import com.fooddelivery.order.client.CustomerClient.CustomerDto;
import com.fooddelivery.order.client.RestaurantClient;
import com.fooddelivery.order.client.RestaurantClient.MenuItemDto;
import com.fooddelivery.order.client.RestaurantClient.RestaurantDto;
import com.fooddelivery.order.event.DeliveryStatusUpdatedEvent;
import com.fooddelivery.order.event.OrderCancelledEvent;
import com.fooddelivery.order.event.OrderPlacedEvent;
import com.fooddelivery.order.exception.ResourceNotFoundException;
import com.fooddelivery.order.messaging.DeliveryEventListener;
import com.fooddelivery.order.model.DeliveryStatus;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * order-service on its own: the other services are replaced by mocks of its REST clients and RabbitMQ by a
 * mock RabbitTemplate, so this checks only order-service's own rules, data and events.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderApiTest {

    private static final long ALICE = 2L;
    private static final long BOB = 4L;
    private static final long DAVE = 6L;

    @Autowired
    private MockMvc mockMvc;

    @Value("${app.jwt.secret}")
    private String secret;

    @MockitoBean
    private CustomerClient customerClient;

    @MockitoBean
    private RestaurantClient restaurantClient;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private DeliveryEventListener deliveryEventListener;

    @BeforeEach
    void stubOtherServices() {
        when(customerClient.getCustomer(ALICE))
                .thenReturn(new CustomerDto(ALICE, "Alice", "Mensah", "+233200000002", "12 Oxford Street, Osu"));
        when(restaurantClient.getRestaurant(1L))
                .thenReturn(new RestaurantDto(1L, "Mama's Trattoria", "45 Cantonments Road", "Accra", true, BOB));
        when(restaurantClient.getMenu(1L)).thenReturn(List.of(
                new MenuItemDto(1L, 1L, "Margherita Pizza", new BigDecimal("65.00"), true),
                new MenuItemDto(4L, 1L, "Truffle Risotto", new BigDecimal("110.00"), false)));
    }

    @Test
    void placeOrderUsesPricesFromRestaurantServiceAndPublishesOrderPlaced() throws Exception {
        mockMvc.perform(as(post("/api/orders"), ALICE, "CUSTOMER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restaurantId\": 1, \"items\": [{\"menuItemId\": 1, \"quantity\": 2}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.totalAmount").value(130.00))
                .andExpect(jsonPath("$.customerName").value("Alice Mensah"))
                .andExpect(jsonPath("$.items[0].menuItemName").value("Margherita Pizza"))
                .andExpect(jsonPath("$.deliveryAddress").value("12 Oxford Street, Osu"))
                // The response does not wait for delivery-service.
                .andExpect(jsonPath("$.deliveryStatus").value("PENDING"))
                .andExpect(jsonPath("$.driverName").doesNotExist());

        ArgumentCaptor<OrderPlacedEvent> sent = ArgumentCaptor.forClass(OrderPlacedEvent.class);
        verify(rabbitTemplate).convertAndSend(eq("food-delivery.events"), eq("order.placed"), sent.capture());
        assertThat(sent.getValue().pickupAddress()).isEqualTo("45 Cantonments Road, Accra");
        assertThat(sent.getValue().restaurantOwnerId()).isEqualTo(BOB);
    }

    @Test
    void itemsFromAnotherRestaurantOrUnavailableItemsAreRejected() throws Exception {
        mockMvc.perform(as(post("/api/orders"), ALICE, "CUSTOMER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restaurantId\": 1, \"items\": [{\"menuItemId\": 8, \"quantity\": 1}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Menu item 8 does not belong to restaurant 1"));
        mockMvc.perform(as(post("/api/orders"), ALICE, "CUSTOMER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restaurantId\": 1, \"items\": [{\"menuItemId\": 4, \"quantity\": 1}]}"))
                .andExpect(status().isBadRequest());
        // Nothing was saved, so nothing is announced.
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    void deliveryEventsMoveTheOrder() throws Exception {
        long orderId = placeOrder();

        deliveryEventListener.onDeliveryStatusUpdated(
                new DeliveryStatusUpdatedEvent(orderId, 50L, DeliveryStatus.ASSIGNED, DAVE, "Dave Tetteh"));
        mockMvc.perform(as(get("/api/orders/{id}", orderId), ALICE, "CUSTOMER"))
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.deliveryStatus").value("ASSIGNED"))
                .andExpect(jsonPath("$.driverName").value("Dave Tetteh"));

        deliveryEventListener.onDeliveryStatusUpdated(
                new DeliveryStatusUpdatedEvent(orderId, 50L, DeliveryStatus.PICKED_UP, DAVE, "Dave Tetteh"));

        // The assigned driver may now read the order; the customer can no longer cancel it.
        mockMvc.perform(as(get("/api/orders/{id}", orderId), DAVE, "DRIVER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"));
        mockMvc.perform(as(post("/api/orders/{id}/cancel", orderId), ALICE, "CUSTOMER"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void eventForAnUnknownOrderFailsSoRabbitRetriesAndDeadLettersIt() {
        assertThatThrownBy(() -> deliveryEventListener.onDeliveryStatusUpdated(
                new DeliveryStatusUpdatedEvent(999L, 50L, DeliveryStatus.ASSIGNED, DAVE, "Dave Tetteh")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void ownerProgressesTheOrderAndCustomerCanCancelEarly() throws Exception {
        long orderId = placeOrder();
        mockMvc.perform(as(patch("/api/orders/{id}/status", orderId), BOB, "RESTAURANT_OWNER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mockMvc.perform(as(get("/api/orders/incoming"), BOB, "RESTAURANT_OWNER"))
                .andExpect(status().isOk());

        mockMvc.perform(as(post("/api/orders/{id}/cancel", orderId), ALICE, "CUSTOMER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.deliveryStatus").value("CANCELLED"));
        verify(rabbitTemplate).convertAndSend("food-delivery.events", "order.cancelled", new OrderCancelledEvent(orderId));
    }

    @Test
    void strangersCannotReadAnOrder() throws Exception {
        long orderId = placeOrder();
        mockMvc.perform(as(get("/api/orders/{id}", orderId), 3L, "CUSTOMER")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/orders/{id}", orderId)).andExpect(status().isUnauthorized());
    }

    private long placeOrder() throws Exception {
        String response = mockMvc.perform(as(post("/api/orders"), ALICE, "CUSTOMER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restaurantId\": 1, \"items\": [{\"menuItemId\": 1, \"quantity\": 1}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.<Number>read(response, "$.id").longValue();
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId, String role) {
        String token = Jwts.builder()
                .subject("user" + userId)
                .claim("userId", userId)
                .claim("name", "User " + userId)
                .claim("role", role)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
