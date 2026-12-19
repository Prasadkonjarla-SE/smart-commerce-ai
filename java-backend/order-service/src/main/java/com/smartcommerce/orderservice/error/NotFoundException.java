package com.smartcommerce.orderservice.error;

import java.util.Map;

/** HTTP 404. The message and properties are client-safe and returned in the ProblemDetail. */
public class NotFoundException extends RuntimeException {

    private final Map<String, Object> properties;

    public NotFoundException(String clientSafeMessage) {
        this(clientSafeMessage, Map.of());
    }

    public NotFoundException(String clientSafeMessage, Map<String, Object> properties) {
        super(clientSafeMessage);
        this.properties = Map.copyOf(properties);
    }

    public Map<String, Object> properties() {
        return properties;
    }
}
