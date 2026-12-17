package com.fooddelivery.delivery;

import com.fooddelivery.delivery.client.CustomerClient;
import com.fooddelivery.delivery.client.CustomerClient.DriverDto;
import com.fooddelivery.delivery.client.OrderClient;
import com.fooddelivery.delivery.client.OrderClient.OrderDto;
import com.fooddelivery.delivery.event.DeliveryStatusUpdatedEvent;
import com.fooddelivery.delivery.event.OrderCancelledEvent;
import com.fooddelivery.delivery.event.OrderPlacedEvent;
import com.fooddelivery.delivery.messaging.OrderEventListener;
import com.fooddelivery.delivery.model.DeliveryStatus;
import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * delivery-service on its own: customer-service and order-service are mocks of its REST clients, RabbitMQ is a
 * mock RabbitTemplate, and incoming events are handed straight to the listener.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class DeliveryApiTest {

    private static final long ALICE = 2L;
    private static final long BOB = 4L;
    private static final long DAVE = 6L;
    private static final long ERIN = 7L;
    private static final long ADMIN = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderEventListener orderEventListener;

    @Value("${app.jwt.secret}")
    private String secret;

    @MockitoBean
    private CustomerClient customerClient;

    @MockitoBean
    private OrderClient orderClient;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void stubOtherServices() {
        when(customerClient.getDrivers()).thenReturn(List.of(
                new DriverDto(DAVE, "Dave Tetteh", "+233200000006"),
                new DriverDto(ERIN, "Erin Addo", "+233200000007")));
    }

    @Test
    void eachPlacedOrderGetsTheFirstFreeDriverAndRepeatedEventsAreIgnored() throws Exception {
        orderPlaced(100);
        orderPlaced(101);
        orderPlaced(102);
        deliveryOf(100).andExpect(jsonPath("$.status").value("ASSIGNED")).andExpect(jsonPath("$.driverId").value(DAVE));
        deliveryOf(101).andExpect(jsonPath("$.driverId").value(ERIN));
        deliveryOf(102).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.driverId").doesNotExist());

        // The same event again (RabbitMQ can redeliver): no second delivery, no extra event.
        orderPlaced(100);
        deliveryOf(100).andExpect(jsonPath("$.driverId").value(DAVE));
        verify(rabbitTemplate, times(3)).convertAndSend(eq("food-delivery.events"), eq("delivery.status-updated"),
                any(DeliveryStatusUpdatedEvent.class));
    }

    @Test
    void driverPicksUpAndDeliversAndEachStepIsPublished() throws Exception {
        orderPlaced(200);
        long id = idOf(deliveryOf(200));

        mockMvc.perform(as(patch("/api/deliveries/{id}/status", id), ALICE, "CUSTOMER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"PICKED_UP\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(patch("/api/deliveries/{id}/status", id), ERIN, "DRIVER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"PICKED_UP\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(as(patch("/api/deliveries/{id}/status", id), DAVE, "DRIVER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"PICKED_UP\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED_UP"));
        mockMvc.perform(as(patch("/api/deliveries/{id}/status", id), DAVE, "DRIVER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveredAt").isNotEmpty());

        ArgumentCaptor<DeliveryStatusUpdatedEvent> events = ArgumentCaptor.forClass(DeliveryStatusUpdatedEvent.class);
        verify(rabbitTemplate, times(3)).convertAndSend(eq("food-delivery.events"), eq("delivery.status-updated"),
                events.capture());
        assertThat(events.getAllValues()).extracting(DeliveryStatusUpdatedEvent::status)
                .containsExactly(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP, DeliveryStatus.DELIVERED);

        // A late cancel event does not undo a delivery that already happened.
        orderEventListener.onOrderCancelled(new OrderCancelledEvent(200L));
        deliveryOf(200).andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    void cancelledOrderCancelsItsDelivery() throws Exception {
        orderPlaced(250);
        orderEventListener.onOrderCancelled(new OrderCancelledEvent(250L));
        deliveryOf(250).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void participantsCanReadTheDeliveryOthersCannot() throws Exception {
        orderPlaced(300);
        long id = idOf(deliveryOf(300));
        mockMvc.perform(as(get("/api/deliveries/{id}", id), ALICE, "CUSTOMER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerName").value("Alice Mensah"));
        mockMvc.perform(as(get("/api/deliveries/order/300"), BOB, "RESTAURANT_OWNER")).andExpect(status().isOk());
        mockMvc.perform(as(get("/api/deliveries/my"), DAVE, "DRIVER"))
                .andExpect(jsonPath("$[0].orderId").value(300));
        mockMvc.perform(as(get("/api/deliveries/{id}", id), 3L, "CUSTOMER")).andExpect(status().isForbidden());
    }

    @Test
    void adminAssignsADriverOnlyWhileTheOrderIsOpen() throws Exception {
        when(customerClient.getDrivers()).thenReturn(List.of());
        orderPlaced(400);
        long id = idOf(deliveryOf(400).andExpect(jsonPath("$.status").value("PENDING")));
        when(customerClient.getDriver(ERIN)).thenReturn(new DriverDto(ERIN, "Erin Addo", "+233200000007"));

        when(orderClient.getOrder(400L)).thenReturn(new OrderDto(400L, "CANCELLED"));
        mockMvc.perform(as(put("/api/deliveries/{id}/driver", id), ADMIN, "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"driverId\": 7}"))
                .andExpect(status().isBadRequest());

        when(orderClient.getOrder(400L)).thenReturn(new OrderDto(400L, "PLACED"));
        mockMvc.perform(as(put("/api/deliveries/{id}/driver", id), ADMIN, "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"driverId\": 7}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.driverName").value("Erin Addo"));
        verify(rabbitTemplate).convertAndSend("food-delivery.events", "delivery.status-updated",
                new DeliveryStatusUpdatedEvent(400L, id, DeliveryStatus.ASSIGNED, ERIN, "Erin Addo"));
    }

    /** What RabbitMQ would hand to the listener when order-service publishes order.placed. */
    private void orderPlaced(long orderId) {
        orderEventListener.onOrderPlaced(new OrderPlacedEvent(orderId, ALICE, "Alice Mensah", "+233200000002", BOB,
                "Mama's Trattoria", new BigDecimal("65.00"), "45 Cantonments Road, Accra", "12 Oxford Street, Osu"));
    }

    private ResultActions deliveryOf(long orderId) throws Exception {
        return mockMvc.perform(as(get("/api/deliveries/order/{orderId}", orderId), ADMIN, "ADMIN"))
                .andExpect(status().isOk());
    }

    private long idOf(ResultActions result) throws Exception {
        return JsonPath.<Number>read(result.andReturn().getResponse().getContentAsString(), "$.id").longValue();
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
