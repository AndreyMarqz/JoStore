package com.jostore.dev.dto.responses;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AssistantProductResponseDto(
    UUID id,
    String name,
    String categoryName,
    String description,
    BigDecimal price,
    String imageUrl,
    List<String> sizes) {}
