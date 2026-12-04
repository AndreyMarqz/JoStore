package com.jostore.dev.controller;

import com.jostore.dev.dto.requests.AssistantFeedbackRequestDto;
import com.jostore.dev.dto.requests.AssistantMessageRequestDto;
import com.jostore.dev.dto.requests.CustomerPreferencesRequestDto;
import com.jostore.dev.dto.responses.AssistantMessageResponseDto;
import com.jostore.dev.dto.responses.CustomerPreferenceResponseDto;
import com.jostore.dev.service.RecommendationService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/customers/{customerId}/assistant")
public class AssistantController {
  private final RecommendationService recommendations;

  public AssistantController(RecommendationService recommendations) {
    this.recommendations = recommendations;
  }

  @GetMapping("/preferences")
  public List<CustomerPreferenceResponseDto> preferences(@PathVariable UUID customerId) {
    return recommendations.preferences(customerId);
  }

  @PutMapping("/preferences")
  public List<CustomerPreferenceResponseDto> updatePreferences(
      @PathVariable UUID customerId, @Valid @RequestBody CustomerPreferencesRequestDto request) {
    return recommendations.updatePreferences(customerId, request.categoryIds());
  }

  @PostMapping("/messages")
  @ResponseStatus(HttpStatus.CREATED)
  public AssistantMessageResponseDto message(
      @PathVariable UUID customerId, @Valid @RequestBody AssistantMessageRequestDto request) {
    return recommendations.answer(customerId, request.conversationId(), request.message());
  }

  @PostMapping("/messages/{messageId}/feedback")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void feedback(
      @PathVariable UUID customerId,
      @PathVariable UUID messageId,
      @Valid @RequestBody AssistantFeedbackRequestDto request) {
    recommendations.feedback(customerId, messageId, request.useful());
  }
}
