package com.jostore.dev.dto.responses;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AssistantMessageResponseDto(
    UUID conversationId,
    UUID messageId,
    String answer,
    List<AssistantProductResponseDto> recommendations,
    Instant createdAt) {}
