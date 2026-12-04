package com.jostore.dev.dto.requests;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record OrderQuoteRequestDto(@NotNull UUID deliveryAddressId, List<UUID> couponIds) {}
