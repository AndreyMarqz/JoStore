package com.jostore.dev.dto.requests;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record CardPaymentRequestDto(
    @NotNull UUID cardId, @NotNull @DecimalMin(value = "0.01") BigDecimal amount) {}
