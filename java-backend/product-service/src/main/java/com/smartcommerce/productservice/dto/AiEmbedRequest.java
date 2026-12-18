package com.smartcommerce.productservice.dto;
import java.math.BigDecimal;
import java.util.UUID;
public record AiEmbedRequest(UUID productId, String name, String description, String category, BigDecimal price) {}
