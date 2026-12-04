package com.jostore.dev.dto.responses;

import com.jostore.dev.model.enums.CouponTypeEnum;
import java.math.BigDecimal;
import java.util.UUID;

public record CouponResponseDto(
    UUID id, String code, CouponTypeEnum type, BigDecimal value, String description) {}
