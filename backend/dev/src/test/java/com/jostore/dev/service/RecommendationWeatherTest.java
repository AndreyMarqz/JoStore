package com.jostore.dev.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jostore.dev.dto.responses.AssistantProductResponseDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecommendationWeatherTest {
  private AssistantProductResponseDto product(String name, String category) {
    return new AssistantProductResponseDto(
        UUID.randomUUID(), name, category, "", BigDecimal.TEN, "", List.of());
  }

  @Test
  void coldRequestAfterWarmRequestUsesOnlyColdProducts() {
    var catalog =
        List.of(
            product("Regata", "Regatas"),
            product("Jaqueta", "Jaquetas"),
            product("Tricô", "Tricôs"),
            product("Vestido", "Vestidos"));
    var warm =
        RecommendationService.productsForWeather(
            catalog, RecommendationService.weatherCategories("quero sugestoes para dias de calor"));
    var cold =
        RecommendationService.productsForWeather(
            catalog, RecommendationService.weatherCategories("tem opcoes para frio tambem?"));
    assertEquals(
        List.of("Regata", "Vestido"),
        warm.stream().map(AssistantProductResponseDto::name).toList());
    assertEquals(
        List.of("Jaqueta", "Tricô"), cold.stream().map(AssistantProductResponseDto::name).toList());
  }

  @Test
  void noColdStockReturnsNoUnrelatedProducts() {
    var catalog = List.of(product("Regata", "Regatas"));
    assertEquals(
        List.of(),
        RecommendationService.productsForWeather(
            catalog, RecommendationService.weatherCategories("opcoes para frio")));
  }

  @Test
  void identifiesOnlyTheRequestedCategory() {
    var categories = List.of("Camisas", "Camisetas", "Jaquetas");
    assertEquals(
        List.of("jaquetas"),
        RecommendationService.requestedCategories("quero jaqueta", categories));
    assertEquals(
        List.of("jaquetas"), RecommendationService.requestedCategories("jaquetas", categories));
    assertEquals(
        List.of("camisetas"), RecommendationService.requestedCategories("camisetas", categories));
  }

  @Test
  void displaysOnlyMentionedProductsUnlessOtherOptionsAreOffered() {
    var jacket = product("Jaqueta Street Denim", "Jaquetas");
    var other = product("Jaqueta Puffer", "Jaquetas");
    var candidates = List.of(jacket, other);
    assertEquals(
        List.of(jacket),
        RecommendationService.productsForAnswer(candidates, "Temos a **Jaqueta Street Denim**."));
    assertEquals(
        candidates,
        RecommendationService.productsForAnswer(
            candidates, "Temos a Jaqueta Street Denim e outras opções."));
  }
}
