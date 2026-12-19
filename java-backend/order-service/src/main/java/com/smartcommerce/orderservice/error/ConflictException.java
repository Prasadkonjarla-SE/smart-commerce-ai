package com.smartcommerce.orderservice.error;

import java.util.Map;

/** HTTP 409: the request is valid but conflicts with the current state. Client-safe message. */
public class ConflictException extends RuntimeException {

    private final Map<String, Object> properties;

    public ConflictException(String clientSafeMessage) {
        this(clientSafeMessage, Map.of());
    }

    public ConflictException(String clientSafeMessage, Map<String, Object> properties) {
        super(clientSafeMessage);
        this.properties = Map.copyOf(properties);
    }

    public Map<String, Object> properties() {
        return properties;
    }
}
