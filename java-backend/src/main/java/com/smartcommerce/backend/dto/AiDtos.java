package com.smartcommerce.backend.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AiEmbedRequest(UUID productId, String name, String description, String category, BigDecimal price) {}
public record AiSearchRequest(String query, int limit) {}
public record AiSearchMatch(UUID productId, double score, String matchReason) {}
public record AiSearchResponse(List<AiSearchMatch> matches) {}
