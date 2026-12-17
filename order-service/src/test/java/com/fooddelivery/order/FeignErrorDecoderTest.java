package com.fooddelivery.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fooddelivery.order.client.RestaurantClient;
import com.fooddelivery.order.config.FeignConfig;
import com.fooddelivery.order.exception.BadRequestException;
import com.fooddelivery.order.exception.ResourceNotFoundException;
import com.fooddelivery.order.exception.ServiceUnavailableException;
import feign.Request;
import feign.RequestTemplate;
import feign.Response;
import feign.Target;
import feign.codec.ErrorDecoder;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** How an error answer from restaurant-service becomes an exception in order-service. */
class FeignErrorDecoderTest {

    private final ErrorDecoder decoder = new FeignConfig().errorDecoder(new ObjectMapper());

    @Test
    void keepsTheStatusMeaningAndTheMessageOfTheOtherService() {
        Exception notFound = decode(404, "{\"message\": \"Restaurant not found with id 9\"}");
        assertThat(notFound).isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Restaurant not found with id 9");

        assertThat(decode(400, "{\"message\": \"bad\"}")).isInstanceOf(BadRequestException.class);
        assertThat(decode(403, "{\"message\": \"no\"}")).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void serverErrorsBecomeServiceUnavailable() {
        assertThat(decode(500, "oops, not json"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("restaurant-service is unavailable, please try again later");
    }

    private Exception decode(int status, String body) {
        RequestTemplate template = new RequestTemplate();
        template.feignTarget(new Target.HardCodedTarget<>(RestaurantClient.class, "restaurant-service",
                "http://localhost:8082"));
        Request request = Request.create(Request.HttpMethod.GET, "http://localhost:8082/api/restaurants/9",
                Map.of(), null, StandardCharsets.UTF_8, template);
        Response response = Response.builder()
                .status(status)
                .request(request)
                .headers(Map.of())
                .body(body, StandardCharsets.UTF_8)
                .build();
        return decoder.decode("RestaurantClient#getRestaurant(Long)", response);
    }
}
