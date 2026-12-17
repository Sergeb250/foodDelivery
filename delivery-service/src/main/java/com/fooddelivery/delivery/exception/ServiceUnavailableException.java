package com.fooddelivery.delivery.exception;

/** Another service could not be reached or failed; the client gets 503 instead of a long wait or a 500. */
public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException(String serviceName) {
        super(serviceName + " is unavailable, please try again later");
    }
}
