package com.jostore.dev.dto.responses;

import com.jostore.dev.model.enums.CardFlagEnum;
import java.util.UUID;

public record CreditCardResponseDto(
    UUID id, String holder, CardFlagEnum brand, String last4, boolean preferred) {}
