package com.fooddelivery.delivery;

import com.fooddelivery.delivery.client.CustomerClient;
import com.fooddelivery.delivery.client.CustomerClientFallback;
import com.fooddelivery.delivery.client.OrderClientFallback;
import com.fooddelivery.delivery.exception.ResourceNotFoundException;
import com.fooddelivery.delivery.exception.ServiceUnavailableException;
import feign.RetryableException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** The fallbacks alone, given the error the Feign call ended with. */
class FallbackTest {

    private final Throwable serviceDown = mock(RetryableException.class);

    @Test
    void noDriverListMeansNoDriverYetInsteadOfAFailure() {
        CustomerClient fallback = new CustomerClientFallback().create(serviceDown);
        assertThat(fallback.getDrivers()).isEmpty();
    }

    @Test
    void otherCallsFailWithA503Message() {
        assertThatThrownBy(() -> new CustomerClientFallback().create(serviceDown).getDriver(6L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("customer-service is unavailable, please try again later");
        assertThatThrownBy(() -> new OrderClientFallback().create(serviceDown).getOrder(1L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("order-service is unavailable, please try again later");
    }

    @Test
    void aClearAnswerFromTheOtherServiceIsPassedOn() {
        ResourceNotFoundException notFound = new ResourceNotFoundException("Driver not found with id 99");
        assertThatThrownBy(() -> new CustomerClientFallback().create(notFound).getDriver(99L)).isSameAs(notFound);
    }
}
