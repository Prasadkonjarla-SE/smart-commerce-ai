package com.smartcommerce.backend.dto;
import java.util.UUID;
public record AiSearchMatch(UUID productId, double score, String matchReason) {}
