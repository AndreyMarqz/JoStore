package com.jostore.dev.dto.responses;

import com.jostore.dev.model.enums.PurposeEnum;
import com.jostore.dev.model.enums.StateEnum;
import java.util.Set;
import java.util.UUID;

public record AddressResponseDto(
    UUID id,
    String label,
    Set<PurposeEnum> roles,
    String residenceType,
    String streetType,
    String street,
    String number,
    String neighborhood,
    String zipCode,
    String city,
    StateEnum state,
    String country,
    String complement,
    String notes) {}
