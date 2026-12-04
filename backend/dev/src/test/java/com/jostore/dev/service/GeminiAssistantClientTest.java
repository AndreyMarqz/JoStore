package com.jostore.dev.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GeminiAssistantClientTest {
  @Test
  void removesUnrequestedCheckoutAdviceWithoutRemovingRecommendations() {
    String response =
        "Confira os detalhes nos cards abaixo! Caso deseje finalizar a compra, por favor, utilize a tela de pagamento em nosso site.";
    assertEquals(
        "Confira os detalhes nos cards abaixo!",
        GeminiAssistantClient.removeUnrequestedCheckoutGuidance(response));
  }

  @Test
  void preservesProductInformation() {
    String response = "A camisa custa R$ 99,90. Você prefere outra cor?";
    assertEquals(response, GeminiAssistantClient.removeUnrequestedCheckoutGuidance(response));
  }
}
