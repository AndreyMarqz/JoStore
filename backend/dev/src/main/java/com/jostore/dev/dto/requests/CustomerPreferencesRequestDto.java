package com.jostore.dev.dto.requests;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record CustomerPreferencesRequestDto(
    @NotNull(message = "Informe as categorias de preferência.") List<UUID> categoryIds) {}
