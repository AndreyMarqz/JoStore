package com.jostore.dev.service;

import com.jostore.dev.dto.responses.AssistantMessageResponseDto;
import com.jostore.dev.dto.responses.AssistantProductResponseDto;
import com.jostore.dev.dto.responses.CustomerPreferenceResponseDto;
import com.jostore.dev.exception.BusinessRuleException;
import com.jostore.dev.exception.ResourceNotFoundException;
import com.jostore.dev.model.audit.OperationLog;
import com.jostore.dev.repository.CustomerRepository;
import com.jostore.dev.repository.OperationLogRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recomendador incremental da JoStore. O Gemini redige a conversa; esta classe aprende e preserva
 * os sinais de personalização do cliente no banco local.
 */
@Service
public class RecommendationService {
  private static final BigDecimal EXPLICIT_PREFERENCE_WEIGHT = BigDecimal.valueOf(6);
  private static final BigDecimal HELPFUL_FEEDBACK_WEIGHT = BigDecimal.valueOf(3);
  private static final BigDecimal UNHELPFUL_FEEDBACK_WEIGHT = BigDecimal.valueOf(-2);
  private static final List<String> CLOTHING_SIZES = List.of("PP", "P", "M", "G", "GG");

  private final JdbcTemplate jdbc;
  private final CustomerRepository customers;
  private final OperationLogRepository operationLogs;
  private final GeminiAssistantClient gemini;

  public RecommendationService(
      JdbcTemplate jdbc,
      CustomerRepository customers,
      OperationLogRepository operationLogs,
      GeminiAssistantClient gemini) {
    this.jdbc = jdbc;
    this.customers = customers;
    this.operationLogs = operationLogs;
    this.gemini = gemini;
  }

  @Transactional(readOnly = true)
  public List<CustomerPreferenceResponseDto> preferences(UUID customerId) {
    requireCustomer(customerId);
    return jdbc
        .queryForList(
            """
                           SELECT c.cat_id AS category_id, c.cat_nome AS category_name,
                                  EXISTS(SELECT 1 FROM preferencias_cliente p WHERE p.pref_cli_id=? AND p.pref_cat_id=c.cat_id) AS selected,
                                  COALESCE(r.prf_pontos, 0) AS score
                             FROM categorias_produto c
                        LEFT JOIN perfis_recomendacao r ON r.prf_cli_id=? AND r.prf_cat_id=c.cat_id
                            WHERE c.cat_ativa=true ORDER BY c.cat_nome
                           """,
            customerId,
            customerId)
        .stream()
        .map(this::preferenceResponse)
        .toList();
  }

  @Transactional
  public List<CustomerPreferenceResponseDto> updatePreferences(
      UUID customerId, List<UUID> categoryIds) {
    requireCustomer(customerId);
    var selected =
        new ArrayList<>(new LinkedHashSet<>(categoryIds == null ? List.of() : categoryIds));
    if (selected.isEmpty())
      throw new BusinessRuleException("Selecione ao menos uma categoria de preferência.");
    // Validação individual evita depender da conversão automática de arrays UUID
    // pelo driver JDBC.
    int found = 0;
    for (UUID id : selected)
      found +=
          jdbc.queryForObject(
              "SELECT count(*) FROM categorias_produto WHERE cat_id=? AND cat_ativa=true",
              Integer.class,
              id);
    if (found != selected.size())
      throw new BusinessRuleException(
          "Uma ou mais categorias de preferência não estão disponíveis.");
    jdbc.update("DELETE FROM preferencias_cliente WHERE pref_cli_id=?", customerId);
    for (UUID id : selected)
      jdbc.update(
          "INSERT INTO preferencias_cliente(pref_id,pref_cli_id,pref_cat_id) VALUES (?,?,?)",
          UUID.randomUUID(),
          customerId,
          id);
    refreshCustomerProfile(customerId);
    operationLogs.save(
        new OperationLog(
            customerId,
            "UPDATE",
            "PREFERENCIAS_IA",
            "Categorias selecionadas para recomendação: " + selected.size()));
    return preferences(customerId);
  }

  @Transactional
  public AssistantMessageResponseDto answer(UUID customerId, UUID conversationId, String question) {
    requireCustomer(customerId);
    refreshCustomerProfile(customerId);
    UUID effectiveConversation = ensureConversation(customerId, conversationId);
    List<AssistantProductResponseDto> products =
        candidateProducts(customerId, effectiveConversation, question);
    String profile = preferenceContext(customerId);
    String answer =
        gemini
            .answer(profile, conversationContext(effectiveConversation), question, products)
            .replaceAll("(?i)\\s*\\[produtos sugeridos\\s*:[^\\]]*\\]", "")
            .trim();
    products = productsForAnswer(products, answer);
    Instant now = Instant.now();
    UUID customerMessage = UUID.randomUUID();
    UUID assistantMessage = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mensagens_ia(msg_id,msg_conv_id,msg_cli_id,msg_papel,msg_conteudo,msg_created_at) VALUES (?,?,?,?,?,?)",
        customerMessage,
        effectiveConversation,
        customerId,
        "CLIENTE",
        question.trim(),
        Timestamp.from(now));
    jdbc.update(
        "INSERT INTO mensagens_ia(msg_id,msg_conv_id,msg_cli_id,msg_papel,msg_conteudo,msg_created_at) VALUES (?,?,?,?,?,?)",
        assistantMessage,
        effectiveConversation,
        customerId,
        "ASSISTENTE",
        answer,
        Timestamp.from(now));
    for (AssistantProductResponseDto product : products) {
      jdbc.update(
          "INSERT INTO mensagens_ia_produtos(mip_msg_id,mip_pro_id) VALUES (?,?)",
          assistantMessage,
          product.id());
    }
    operationLogs.save(
        new OperationLog(
            customerId,
            "INSERT",
            "MENSAGEM_IA",
            "Conversa "
                + effectiveConversation
                + "; resposta "
                + assistantMessage
                + "; produtos sugeridos: "
                + products.size()));
    return new AssistantMessageResponseDto(
        effectiveConversation, assistantMessage, answer, products, now);
  }

  @Transactional
  public void feedback(UUID customerId, UUID messageId, boolean useful) {
    requireCustomer(customerId);
    Integer owned =
        jdbc.queryForObject(
            "SELECT count(*) FROM mensagens_ia WHERE msg_id=? AND msg_cli_id=? AND msg_papel='ASSISTENTE'",
            Integer.class,
            messageId,
            customerId);
    if (owned == null || owned == 0)
      throw new ResourceNotFoundException("Resposta do assistente não encontrada.");
    Integer exists =
        jdbc.queryForObject(
            "SELECT count(*) FROM feedbacks_chat_ia WHERE fdb_msg_id=?", Integer.class, messageId);
    if (exists != null && exists > 0)
      throw new BusinessRuleException("Esta resposta já foi avaliada.");
    jdbc.update(
        "INSERT INTO feedbacks_chat_ia(fdb_id,fdb_msg_id,fdb_util,fdb_created_at) VALUES (?,?,?,?)",
        UUID.randomUUID(),
        messageId,
        useful,
        Timestamp.from(Instant.now()));
    refreshCustomerProfile(customerId);
    operationLogs.save(
        new OperationLog(
            customerId,
            "INSERT",
            "FEEDBACK_IA",
            "Resposta " + messageId + " avaliada como " + (useful ? "útil" : "não útil") + "."));
  }

  /** Reprocessa todos os sinais persistidos para manter o treinamento reproduzível. */
  @Transactional
  public void refreshCustomerProfile(UUID customerId) {
    requireCustomer(customerId);
    jdbc.update("DELETE FROM perfis_recomendacao WHERE prf_cli_id=?", customerId);
    Map<UUID, BigDecimal> scores = new java.util.LinkedHashMap<>();
    jdbc.queryForList(
            "SELECT pref_cat_id AS category_id FROM preferencias_cliente WHERE pref_cli_id=?",
            customerId)
        .forEach(
            row -> addScore(scores, (UUID) row.get("category_id"), EXPLICIT_PREFERENCE_WEIGHT));
    jdbc.queryForList(
            """
                SELECT p.pro_cat_id AS category_id, SUM(i.ipe_quantidade) AS quantity
                  FROM pedidos o JOIN itens_pedido i ON i.ipe_ped_id=o.ped_id
                  JOIN produtos p ON p.pro_id=i.ipe_pro_id
                 WHERE o.ped_cli_id=? AND o.ped_status='ENTREGUE'
                 GROUP BY p.pro_cat_id
                """,
            customerId)
        .forEach(
            row ->
                addScore(
                    scores,
                    (UUID) row.get("category_id"),
                    BigDecimal.valueOf(((Number) row.get("quantity")).longValue())));
    jdbc.queryForList(
            """
                SELECT p.pro_cat_id AS category_id, f.fdb_util AS useful
                  FROM feedbacks_chat_ia f JOIN mensagens_ia_produtos mp ON mp.mip_msg_id=f.fdb_msg_id
                  JOIN produtos p ON p.pro_id=mp.mip_pro_id JOIN mensagens_ia m ON m.msg_id=f.fdb_msg_id
                 WHERE m.msg_cli_id=?
                """,
            customerId)
        .forEach(
            row ->
                addScore(
                    scores,
                    (UUID) row.get("category_id"),
                    Boolean.TRUE.equals(row.get("useful"))
                        ? HELPFUL_FEEDBACK_WEIGHT
                        : UNHELPFUL_FEEDBACK_WEIGHT));
    Instant now = Instant.now();
    scores.forEach(
        (category, score) ->
            jdbc.update(
                "INSERT INTO perfis_recomendacao(prf_cli_id,prf_cat_id,prf_pontos,prf_updated_at) VALUES (?,?,?,?)",
                customerId,
                category,
                score,
                Timestamp.from(now)));
  }

  private void addScore(Map<UUID, BigDecimal> scores, UUID category, BigDecimal value) {
    scores.merge(category, value, BigDecimal::add);
  }

  private UUID ensureConversation(UUID customerId, UUID conversationId) {
    if (conversationId != null) {
      Integer owned =
          jdbc.queryForObject(
              "SELECT count(*) FROM conversas_ia WHERE conv_id=? AND conv_cli_id=?",
              Integer.class,
              conversationId,
              customerId);
      if (owned != null && owned > 0) return conversationId;
      throw new ResourceNotFoundException("Conversa não encontrada.");
    }
    UUID created = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO conversas_ia(conv_id,conv_cli_id,conv_created_at) VALUES (?,?,?)",
        created,
        customerId,
        Timestamp.from(Instant.now()));
    return created;
  }

  private List<AssistantProductResponseDto> candidateProducts(
      UUID customerId, UUID conversationId, String query) {
    LinkedHashMap<UUID, AssistantProductResponseDto> candidates = new LinkedHashMap<>();
    String normalizedQuery = normalize(query);
    boolean alternatives =
        normalizedQuery.matches(
                ".*\\b(outras?|mais|parecid[oa]s?|alternativas?|varias?|varios?)\\b.*")
            && normalizedQuery.matches(
                ".*\\b(op[cç][aã]o|opcoes|modelos?|pecas?|roupas?|produtos?|parecid[oa]s?|alternativas?)\\b.*");
    boolean productIntent =
        alternatives
            || normalizedQuery.matches(
                ".*\\b(recomend\\w*|sug(?:ira|erir|estoes|estao|ere)|indic\\w*|procur\\w*|busc\\w*|roupa\\w*|produto\\w*|camis\\w*|vestido\\w*|regata\\w*|jaqueta\\w*|calca\\w*|saia\\w*|tamanho\\w*|tecido\\w*|modelos?|peca\\w*|estoque|disponivel|calor|frio|verao)\\b.*");
    if (!productIntent) return List.of();

    List<AssistantProductResponseDto> recent = recentConversationProducts(conversationId);
    List<AssistantProductResponseDto> catalog =
        findProducts(
            """
                           SELECT p.pro_id AS id, p.pro_nome AS name, c.cat_nome AS category_name, p.pro_descricao AS description,
                                  p.pro_preco AS price, p.pro_imagem_url AS image_url, COALESCE(r.prf_pontos,0) AS score
                             FROM produtos p JOIN categorias_produto c ON c.cat_id=p.pro_cat_id
                        LEFT JOIN perfis_recomendacao r ON r.prf_cli_id=? AND r.prf_cat_id=p.pro_cat_id
                        LEFT JOIN estoques e ON e.est_pro_id=p.pro_id
                            WHERE p.pro_ativo=true AND COALESCE(e.est_quantidade_disponivel,0)>0
                            ORDER BY score DESC, p.pro_nome
                           """,
            customerId);
    List<String> weatherCategories = weatherCategories(normalizedQuery);
    if (!weatherCategories.isEmpty()) {
      return productsForWeather(catalog, weatherCategories);
    }
    List<AssistantProductResponseDto> named =
        catalog.stream()
            .filter(product -> matchesSpecificProduct(normalizedQuery, product))
            .toList();
    boolean referring =
        normalizedQuery.matches(".*\\b(esse|essa|este|esta|dele|dela|mesma|mesmo)\\b.*");
    List<AssistantProductResponseDto> referenced =
        !named.isEmpty() ? named : referring && recent.size() == 1 ? recent : List.of();
    if (!alternatives && !referenced.isEmpty())
      return referenced.size() == 1 ? referenced : List.of();
    if (alternatives && !referenced.isEmpty()) {
      var category = referenced.getFirst().categoryName();
      return catalog.stream()
          .filter(product -> product.categoryName().equals(category))
          .filter(product -> !product.id().equals(referenced.getFirst().id()))
          .limit(6)
          .toList();
    }
    List<String> categoryNames =
        jdbc.queryForList(
            "SELECT cat_nome FROM categorias_produto WHERE cat_ativa=true", String.class);
    List<String> requestedCategories = requestedCategories(normalizedQuery, categoryNames);
    if (!requestedCategories.isEmpty()) {
      return catalog.stream()
          .filter(product -> requestedCategories.contains(normalize(product.categoryName())))
          .limit(6)
          .toList();
    }
    if (referring && !alternatives && recent.size() > 1 && named.isEmpty()) return List.of();
    if (alternatives) recent.forEach(product -> candidates.putIfAbsent(product.id(), product));
    if (!normalizedQuery.isBlank()) {
      String search = "%" + normalizedQuery + "%";
      findProducts(
              """
                               SELECT p.pro_id AS id, p.pro_nome AS name, c.cat_nome AS category_name, p.pro_descricao AS description,
                                      p.pro_preco AS price, p.pro_imagem_url AS image_url, COALESCE(r.prf_pontos,0) AS score
                                 FROM produtos p JOIN categorias_produto c ON c.cat_id=p.pro_cat_id
                            LEFT JOIN perfis_recomendacao r ON r.prf_cli_id=? AND r.prf_cat_id=p.pro_cat_id
                            LEFT JOIN estoques e ON e.est_pro_id=p.pro_id
                                WHERE p.pro_ativo=true AND COALESCE(e.est_quantidade_disponivel,0)>0
                                  AND (LOWER(p.pro_nome) LIKE ? OR LOWER(p.pro_descricao) LIKE ? OR LOWER(c.cat_nome) LIKE ?)
                                ORDER BY score DESC, p.pro_nome LIMIT 6
                               """,
              customerId,
              search,
              search,
              search)
          .forEach(product -> candidates.putIfAbsent(product.id(), product));
    }

    // Uma resposta anterior pode citar categorias sem que o cliente repita seus
    // nomes.
    // Recuperamos essas categorias para que o pedido por "mais opções" gere novos
    // cards.
    if (candidates.size() < 4) {
      findProducts(
              """
                               SELECT p.pro_id AS id, p.pro_nome AS name, c.cat_nome AS category_name, p.pro_descricao AS description,
                                      p.pro_preco AS price, p.pro_imagem_url AS image_url, COALESCE(r.prf_pontos,0) AS score
                                 FROM produtos p JOIN categorias_produto c ON c.cat_id=p.pro_cat_id
                            LEFT JOIN perfis_recomendacao r ON r.prf_cli_id=? AND r.prf_cat_id=p.pro_cat_id
                            LEFT JOIN estoques e ON e.est_pro_id=p.pro_id
                                WHERE p.pro_ativo=true AND COALESCE(e.est_quantidade_disponivel,0)>0
                                  AND EXISTS (SELECT 1 FROM mensagens_ia m
                                                WHERE m.msg_conv_id=?
                                                  AND LOWER(m.msg_conteudo) LIKE '%' || LOWER(c.cat_nome) || '%')
                                ORDER BY score DESC, p.pro_nome LIMIT 6
                               """,
              customerId, conversationId)
          .forEach(product -> candidates.putIfAbsent(product.id(), product));
    }

    // "Calor" não é uma palavra necessariamente gravada no catálogo. A intenção
    // direciona a primeira recomendação para categorias adequadas ao clima.
    if (candidates.size() < 4 && hasWarmWeatherIntent(conversationId, normalizedQuery)) {
      findProducts(
              """
                               SELECT p.pro_id AS id, p.pro_nome AS name, c.cat_nome AS category_name, p.pro_descricao AS description,
                                      p.pro_preco AS price, p.pro_imagem_url AS image_url, COALESCE(r.prf_pontos,0) AS score
                                 FROM produtos p JOIN categorias_produto c ON c.cat_id=p.pro_cat_id
                            LEFT JOIN perfis_recomendacao r ON r.prf_cli_id=? AND r.prf_cat_id=p.pro_cat_id
                            LEFT JOIN estoques e ON e.est_pro_id=p.pro_id
                                WHERE p.pro_ativo=true AND COALESCE(e.est_quantidade_disponivel,0)>0
                                  AND c.cat_nome IN ('Camisetas', 'Regatas', 'Vestidos', 'Saias')
                                ORDER BY score DESC, p.pro_nome LIMIT 6
                               """,
              customerId)
          .forEach(product -> candidates.putIfAbsent(product.id(), product));
    }

    // Evita uma resposta sem sugestões quando o pedido é amplo.
    if (candidates.size() < 3) {
      findProducts(
              """
                               SELECT p.pro_id AS id, p.pro_nome AS name, c.cat_nome AS category_name, p.pro_descricao AS description,
                                      p.pro_preco AS price, p.pro_imagem_url AS image_url, COALESCE(r.prf_pontos,0) AS score
                                 FROM produtos p JOIN categorias_produto c ON c.cat_id=p.pro_cat_id
                            LEFT JOIN perfis_recomendacao r ON r.prf_cli_id=? AND r.prf_cat_id=p.pro_cat_id
                            LEFT JOIN estoques e ON e.est_pro_id=p.pro_id
                                WHERE p.pro_ativo=true AND COALESCE(e.est_quantidade_disponivel,0)>0
                                ORDER BY score DESC, p.pro_nome LIMIT 6
                               """,
              customerId)
          .forEach(product -> candidates.putIfAbsent(product.id(), product));
    }
    return candidates.values().stream().limit(6).toList();
  }

  static List<String> requestedCategories(String normalizedQuery, List<String> categoryNames) {
    return categoryNames.stream()
        .map(RecommendationService::normalize)
        .filter(
            category -> {
              String singular =
                  category.endsWith("s") ? category.substring(0, category.length() - 1) : category;
              return normalizedQuery.matches(
                  ".*\\b" + java.util.regex.Pattern.quote(singular) + "s?\\b.*");
            })
        .toList();
  }

  static List<AssistantProductResponseDto> productsForAnswer(
      List<AssistantProductResponseDto> candidates, String answer) {
    String normalizedAnswer = normalize(answer);
    List<AssistantProductResponseDto> mentioned =
        candidates.stream()
            .filter(product -> normalizedAnswer.contains(normalize(product.name())))
            .toList();
    boolean includesOthers =
        normalizedAnswer.matches(
            "(?s).*\\b(outr[oa]s|mais)\\s+(opcoes|modelos|produtos|pecas)\\b.*");
    return mentioned.isEmpty() || includesOthers ? candidates : mentioned;
  }

  static List<String> weatherCategories(String query) {
    if (query.matches(".*\\b(frio|frios|inverno|fria|frias|gelado|gelados)\\b.*")) {
      return List.of("jaquetas", "moletons", "tricos", "blazers", "calcas");
    }
    if (query.matches(".*\\b(calor|quente|quentes|verao|praia)\\b.*")) {
      return List.of("camisetas", "regatas", "vestidos", "saias");
    }
    return List.of();
  }

  private boolean matchesSpecificProduct(String query, AssistantProductResponseDto product) {
    String name = normalize(product.name());
    if (query.contains(name)) return true;
    List<String> keywords =
        java.util.Arrays.stream(name.split("[^a-z0-9]+"))
            .filter(
                word ->
                    word.length() > 3
                        && !List.of(
                                "camisa",
                                "camiseta",
                                "vestido",
                                "regata",
                                "calca",
                                "saia",
                                "jaqueta")
                            .contains(word))
            .toList();
    return keywords.stream()
        .anyMatch(word -> query.matches(".*\\b" + java.util.regex.Pattern.quote(word) + "\\b.*"));
  }

  private List<AssistantProductResponseDto> findProducts(String sql, Object... parameters) {
    return jdbc.queryForList(sql, parameters).stream().map(this::productResponse).toList();
  }

  private boolean hasWarmWeatherIntent(UUID conversationId, String normalizedQuery) {
    if (normalizedQuery.matches(".*\\b(calor|quente|verao|praia)\\b.*")) return true;
    Integer mentions =
        jdbc.queryForObject(
            """
                SELECT count(*) FROM mensagens_ia
                 WHERE msg_conv_id=?
                   AND (LOWER(msg_conteudo) LIKE '%calor%' OR LOWER(msg_conteudo) LIKE '%verao%'
                        OR LOWER(msg_conteudo) LIKE '%camisetas%' OR LOWER(msg_conteudo) LIKE '%regatas%')
                """,
            Integer.class, conversationId);
    return mentions != null && mentions > 0;
  }

  static List<AssistantProductResponseDto> productsForWeather(
      List<AssistantProductResponseDto> catalog, List<String> categories) {
    return catalog.stream()
        .filter(product -> categories.contains(normalize(product.categoryName())))
        .limit(6)
        .toList();
  }

  private static String normalize(String value) {
    if (value == null) return "";
    return Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT);
  }

  /**
   * Produtos mostrados pela última resposta continuam sendo candidatos quando o cliente usa
   * pronomes.
   */
  private List<AssistantProductResponseDto> recentConversationProducts(UUID conversationId) {
    return jdbc
        .queryForList(
            """
                SELECT p.pro_id AS id, p.pro_nome AS name, c.cat_nome AS category_name, p.pro_descricao AS description,
                       p.pro_preco AS price, p.pro_imagem_url AS image_url, MAX(m.msg_created_at) AS suggested_at
                  FROM mensagens_ia m
                  JOIN mensagens_ia_produtos mp ON mp.mip_msg_id=m.msg_id
                  JOIN produtos p ON p.pro_id=mp.mip_pro_id
                  JOIN categorias_produto c ON c.cat_id=p.pro_cat_id
                  JOIN estoques e ON e.est_pro_id=p.pro_id
                 WHERE m.msg_conv_id=? AND m.msg_papel='ASSISTENTE' AND p.pro_ativo=true
                   AND e.est_quantidade_disponivel>0
                 GROUP BY p.pro_id, p.pro_nome, c.cat_nome, p.pro_descricao, p.pro_preco, p.pro_imagem_url
                 ORDER BY suggested_at DESC LIMIT 6
                """,
            conversationId)
        .stream()
        .map(this::productResponse)
        .toList();
  }

  private String conversationContext(UUID conversationId) {
    List<Map<String, Object>> rows =
        new ArrayList<>(
            jdbc.queryForList(
                """
                   SELECT m.msg_papel AS role, m.msg_conteudo AS content,
                          COALESCE(string_agg(p.pro_nome, ', ' ORDER BY p.pro_nome), '') AS recommended_products
                     FROM mensagens_ia m
                LEFT JOIN mensagens_ia_produtos mp ON mp.mip_msg_id=m.msg_id
                LEFT JOIN produtos p ON p.pro_id=mp.mip_pro_id
                    WHERE m.msg_conv_id=?
                    GROUP BY m.msg_id, m.msg_papel, m.msg_conteudo, m.msg_created_at
                    ORDER BY m.msg_created_at DESC LIMIT 8
                   """,
                conversationId));
    Collections.reverse(rows);
    if (rows.isEmpty()) return "Ainda não há mensagens anteriores.";
    return rows.stream()
        .map(
            row -> {
              String role = "CLIENTE".equals(row.get("role")) ? "Cliente" : "JoStore AI";
              String products = (String) row.get("recommended_products");
              String suffix =
                  products == null || products.isBlank()
                      ? ""
                      : " [produtos sugeridos: " + products + "]";
              return role + ": " + row.get("content") + suffix;
            })
        .reduce((left, right) -> left + "\n" + right)
        .orElse("Ainda não há mensagens anteriores.");
  }

  private String preferenceContext(UUID customerId) {
    List<CustomerPreferenceResponseDto> profile = preferences(customerId);
    String selected =
        profile.stream()
            .filter(CustomerPreferenceResponseDto::selected)
            .map(CustomerPreferenceResponseDto::categoryName)
            .reduce("", (a, b) -> a.isBlank() ? b : a + ", " + b);
    String ranked =
        profile.stream()
            .filter(item -> item.score().compareTo(BigDecimal.ZERO) > 0)
            .sorted((a, b) -> b.score().compareTo(a.score()))
            .limit(4)
            .map(item -> item.categoryName() + " (" + item.score() + ")")
            .reduce("", (a, b) -> a.isBlank() ? b : a + ", " + b);
    return "Preferências escolhidas: "
        + (selected.isBlank() ? "nenhuma" : selected)
        + ". Categorias aprendidas: "
        + (ranked.isBlank() ? "sem histórico suficiente" : ranked)
        + ".";
  }

  private CustomerPreferenceResponseDto preferenceResponse(Map<String, Object> row) {
    return new CustomerPreferenceResponseDto(
        (UUID) row.get("category_id"),
        (String) row.get("category_name"),
        Boolean.TRUE.equals(row.get("selected")),
        (BigDecimal) row.get("score"));
  }

  private AssistantProductResponseDto productResponse(Map<String, Object> row) {
    return new AssistantProductResponseDto(
        (UUID) row.get("id"),
        (String) row.get("name"),
        (String) row.get("category_name"),
        (String) row.get("description"),
        (BigDecimal) row.get("price"),
        (String) row.get("image_url"),
        CLOTHING_SIZES);
  }

  private void requireCustomer(UUID customerId) {
    if (!customers.existsById(customerId))
      throw new ResourceNotFoundException("Cliente não encontrado.");
  }
}
