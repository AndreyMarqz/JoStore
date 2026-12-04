package com.jostore.dev.dto.responses;

import com.jostore.dev.model.enums.CustomerStatusEnum;
import java.util.UUID;

public record CustomerSummaryResponseDto(
    UUID id, String code, String fullName, String cpf, String email, CustomerStatusEnum status) {}
