package com.smartcommerce.userservice.error;

/** A request that passed bean validation but is still invalid (HTTP 400). Message is client-safe. */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String clientSafeMessage) {
        super(clientSafeMessage);
    }
}
