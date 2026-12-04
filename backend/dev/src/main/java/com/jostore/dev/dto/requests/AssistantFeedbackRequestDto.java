package com.jostore.dev.dto.requests;

import jakarta.validation.constraints.NotNull;

public record AssistantFeedbackRequestDto(
    @NotNull(message = "Informe se a resposta foi útil.") Boolean useful) {}
