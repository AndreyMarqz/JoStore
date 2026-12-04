package com.jostore.dev.dto.responses;

import java.math.BigDecimal;
import java.util.UUID;

public record CustomerPreferenceResponseDto(
    UUID categoryId, String categoryName, boolean selected, BigDecimal score) {}
