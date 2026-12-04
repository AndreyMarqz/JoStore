package com.jostore.dev.service;

import com.jostore.dev.dto.responses.AssistantProductResponseDto;
import com.jostore.dev.exception.AssistantUnavailableException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Integração isolada para que a chave Gemini nunca seja exposta ao navegador. */
@Component
public class GeminiAssistantClient {
  private static final Logger log = LoggerFactory.getLogger(GeminiAssistantClient.class);
  private final RestClient restClient;
  private final String apiKey;
  private final String model;

  public GeminiAssistantClient(
      @Value("${jostore.ai.gemini.api-key:}") String apiKey,
      @Value("${jostore.ai.gemini.model:gemini-3.1-flash-lite}") String model) {
    this.restClient =
        RestClient.builder().baseUrl("https://generativelanguage.googleapis.com").build();
    this.apiKey = apiKey == null || apiKey.isBlank() ? readApiKeyFromDotEnv() : apiKey.trim();
    this.model = model;
  }

  /**
   * O Spring recebe a chave normalmente por variável de ambiente. Como o projeto também é executado
   * localmente pelo Maven, este fallback aceita um .env sem adicionar dependência nem imprimir
   * segredo no log.
   */
  private String readApiKeyFromDotEnv() {
    for (Path path : List.of(Path.of(".env"), Path.of("backend", "dev", ".env"))) {
      if (!Files.isRegularFile(path)) continue;
      try {
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
          String value = line.trim();
          if (value.isEmpty() || value.startsWith("#")) continue;
          int separator = value.indexOf('=');
          if (separator < 1 || !"GEMINI_API_KEY".equals(value.substring(0, separator).trim()))
            continue;
          String key = value.substring(separator + 1).trim();
          if ((key.startsWith("\"") && key.endsWith("\""))
              || (key.startsWith("'") && key.endsWith("'"))) {
            key = key.substring(1, key.length() - 1);
          }
          if (!key.isBlank()) return key;
        }
      } catch (IOException ignored) {
        // A ausência ou leitura inválida do .env é tratada como chave não configurada.
      }
    }
    return "";
  }

  @SuppressWarnings("unchecked")
  public String answer(
      String customerContext,
      String conversationContext,
      String message,
      List<AssistantProductResponseDto> candidates) {
    if (apiKey == null || apiKey.isBlank()) {
      throw new AssistantUnavailableException(
          "O assistente ainda não foi configurado. Defina a chave GEMINI_API_KEY no back-end.");
    }
    String scopeReply = outOfScopeReply(message);
    if (scopeReply != null) return scopeReply;
    String catalog =
        candidates.stream()
            .map(
                product ->
                    "- "
                        + product.name()
                        + " | "
                        + product.categoryName()
                        + " | R$ "
                        + product.price()
                        + " | tamanhos: "
                        + String.join(", ", product.sizes())
                        + " | "
                        + product.description())
            .reduce("", (left, right) -> left + "\n" + right);
    String instruction =
        "Você é a JoStore AI, assistente de uma loja de roupas. Responda em português do Brasil, de forma curta e cordial. "
            + "Use somente os produtos e dados informados abaixo. Não invente preço, estoque, produto, política ou desconto. "
            + "Você pode ajudar a buscar roupas, tirar dúvidas sobre os produtos apresentados e sugerir combinações de estilo. "
            + "Você não executa ações no sistema: nunca reserve ou bloqueie estoque, adicione itens ao carrinho, compre, finalize pagamento, "
            + "aplique cupons, altere pedidos ou modifique dados do cliente. Responda somente à pergunta feita. "
            + "Não ofereça instruções de compra, pagamento ou carrinho ao recomendar produtos ou responder dúvidas; só explique como comprar se o cliente pedir explicitamente para fazer a compra pelo chat. "
            + "Quando o cliente disser 'esse produto', 'ele', 'ela' ou fizer referência à última sugestão, use primeiro os produtos da conversa recente. "
            + "Se a referência apontar para um único produto recomendado anteriormente, responda sem pedir que ele o repita.\n"
            + "Ao mencionar um produto pelo nome, destaque o nome em negrito usando dois asteriscos antes e depois, por exemplo **Camisa Urban**. "
            + "Quando o cliente pedir mais de uma opção, outras opções ou vários modelos, indique de dois a quatro produtos dentre os candidatos e, se mencionar onde encontrá-los, use a palavra carrossel. Nunca chame o carrossel de cards. "
            + "Não responda apenas com categorias genéricas quando houver produtos candidatos para mostrar.\n"
            + "Recomende somente produtos da lista de candidatos desta mensagem, mesmo que produtos diferentes apareçam na conversa anterior. "
            + "Se não houver candidatos adequados, diga que não encontrou opções disponíveis e não invente nomes.\n"
            + "As informações entre colchetes na conversa são contexto interno: nunca as reproduza na resposta.\n"
            + "Perfil do cliente:\n"
            + customerContext
            + "\nConversa recente:\n"
            + conversationContext
            + "\nProdutos candidatos do catálogo:"
            + catalog
            + "\nPergunta do cliente: "
            + message;
    Map<String, Object> body =
        Map.of(
            "contents",
            List.of(Map.of("role", "user", "parts", List.of(Map.of("text", instruction)))));
    try {
      Map<String, Object> response =
          restClient
              .post()
              .uri("/v1beta/models/{model}:generateContent?key={key}", model, apiKey)
              .contentType(MediaType.APPLICATION_JSON)
              .body(body)
              .retrieve()
              .body(Map.class);
      List<Map<String, Object>> candidatesResponse =
          (List<Map<String, Object>>) response.get("candidates");
      Map<String, Object> content =
          (Map<String, Object>) candidatesResponse.getFirst().get("content");
      List<Map<String, Object>> parts = (List<Map<String, Object>>) content.get("parts");
      String text = String.valueOf(parts.getFirst().get("text")).trim();
      if (text.isBlank()) throw new IllegalStateException("Resposta vazia");
      return removeUnrequestedCheckoutGuidance(text);
    } catch (RestClientResponseException exception) {
      String responseBody = exception.getResponseBodyAsString();
      String normalizedResponse = responseBody == null ? "" : responseBody.toLowerCase(Locale.ROOT);
      log.warn(
          "Falha na chamada ao Gemini: HTTP {}. Corpo resumido: {}",
          exception.getStatusCode().value(),
          summarize(responseBody));
      if (exception.getStatusCode().value() == 401
          || exception.getStatusCode().value() == 403
          || normalizedResponse.contains("api_key_invalid")
          || normalizedResponse.contains("api key not valid")) {
        throw new AssistantUnavailableException(
            "A chave da Google AI Studio não foi aceita. Verifique GEMINI_API_KEY.");
      }
      if (exception.getStatusCode().value() == 429) {
        throw new AssistantUnavailableException(
            "O limite temporário da Google AI Studio foi atingido. Tente novamente em instantes.");
      }
      if (exception.getStatusCode().value() == 404) {
        throw new AssistantUnavailableException(
            "O modelo Gemini configurado não está disponível para esta chave.");
      }
      if (exception.getStatusCode().value() == 400) {
        throw new AssistantUnavailableException(
            "A Google AI Studio recusou o conteúdo da solicitação. Tente reformular a pergunta.");
      }
      if (exception.getStatusCode().value() == 500 || exception.getStatusCode().value() == 503) {
        throw new AssistantUnavailableException(
            "A Google AI Studio está indisponível no momento. Tente novamente em instantes.");
      }
      throw new AssistantUnavailableException(
          "A Google AI Studio recusou a solicitação (HTTP "
              + exception.getStatusCode().value()
              + "). Tente novamente em instantes.");
    } catch (Exception exception) {
      log.warn(
          "Falha ao interpretar a resposta do Gemini: {}", exception.getClass().getSimpleName());
      throw new AssistantUnavailableException(
          "A JoStore AI não respondeu agora. Tente novamente em instantes.");
    }
  }

  private String summarize(String response) {
    if (response == null) return "sem corpo";
    return response.replaceAll("[\\r\\n]+", " ").substring(0, Math.min(response.length(), 280));
  }

  /** Remove orientações de checkout que o modelo acrescente sem solicitação. */
  static String removeUnrequestedCheckoutGuidance(String response) {
    return response
        .replaceAll(
            "(?iu)(?:^|(?<=[.!?])\\s+|\\n+)(?:caso|se)\\s+(?:você\\s+)?(?:deseje|desejar|queira|quiser)\\s+(?:finalizar|concluir|realizar)\\s+(?:a\\s+)?compra[^.!?]*[.!?]?",
            " ")
        .trim();
  }

  /** Bloqueia comandos transacionais antes de chegarem ao modelo generativo. */
  private String outOfScopeReply(String message) {
    String normalized =
        message == null
            ? ""
            : message
                .toLowerCase(Locale.ROOT)
                .replaceAll("[áàâãä]", "a")
                .replaceAll("[éêë]", "e")
                .replaceAll("[íîï]", "i")
                .replaceAll("[óôõö]", "o")
                .replaceAll("[úûü]", "u")
                .replace('ç', 'c');
    boolean asksToBuy =
        normalized.matches(
                ".*\\b(compre|compra|comprar|finalize|finalizar|conclua|concluir|pague|pagar)\\b.*")
            && normalized.matches(".*\\b(aqui|chat|chatbot|voce|pra mim|para mim|por mim)\\b.*");
    if (asksToBuy) {
      return "Não consigo finalizar a compra pelo chat. Abra o produto no carrossel, adicione-o ao carrinho ou selecione Comprar agora e siga as etapas da compra.";
    }
    boolean asksForTransaction =
        normalized.matches(".*\\b(reserv|separ|segur|bloque).*")
            || normalized.matches(".*(adicione|adicionar|coloque|colocar).*(carrinho|sacola).*")
            || normalized.matches(".*\\b(finalize|compre|pague)\\b.*")
            || normalized.matches(".*(aplique|aplicar).*(cupom|desconto).*")
            || normalized.matches(
                ".*(cancele|cancelar|altere|alterar).*(pedido|compra|cadastro).*");
    return asksForTransaction
        ? "Posso ajudar a encontrar produtos e tirar dúvidas, mas não realizo reservas, bloqueios de estoque, compras ou alterações no sistema. Use as opções da loja para executar essa ação."
        : null;
  }
}
