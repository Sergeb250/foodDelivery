package com.fooddelivery.delivery.client;

import com.fooddelivery.delivery.exception.BadRequestException;
import com.fooddelivery.delivery.exception.ResourceNotFoundException;
import com.fooddelivery.delivery.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;

/** Shared by the fallbacks: decides which error the caller gets when a Feign call fails. */
@Slf4j
final class FallbackErrors {

    private FallbackErrors() {
    }

    /**
     * A clear answer from the other service (404, 400, 403, already decoded by FeignConfig) is passed on unchanged.
     * Anything else (not running, timeout, 5xx, circuit open) becomes a 503.
     */
    static RuntimeException toException(String service, Throwable cause) {
        if (cause instanceof ResourceNotFoundException || cause instanceof BadRequestException
                || cause instanceof AccessDeniedException) {
            return (RuntimeException) cause;
        }
        log.warn("{} call failed, fallback used: {}", service, cause.toString());
        return new ServiceUnavailableException(service);
    }
}
