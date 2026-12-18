package com.smartcommerce.productservice.dto;
import java.util.UUID;
public record AiSearchMatch(UUID productId, double score, String matchReason) {}
