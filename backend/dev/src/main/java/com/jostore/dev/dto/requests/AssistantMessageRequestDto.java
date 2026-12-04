package com.jostore.dev.dto.requests;

import jakarta.validation.constraints.NotBlank;
import java.util.UUID;

public record AssistantMessageRequestDto(
    UUID conversationId,
    @NotBlank(message = "Digite uma mensagem para o assistente.") String message) {}
