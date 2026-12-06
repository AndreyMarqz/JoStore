/// <reference types="cypress" />

const customerId = "10000000-0000-0000-0000-000000000001";

const clientSession = {
  id: customerId,
  code: "CLI-IA-001",
  fullName: "Cliente de Recomendações",
  cpf: "12345678901",
  gender: "Feminino",
  birthDate: "1995-01-01",
  phone: { type: "Celular", areaCode: "11", number: "999999999" },
  email: "cliente.ia@jostore.test",
  status: "ATIVO",
  addresses: [],
  cards: [],
};

describe("RNF0044 - Chatbot de recomendação com IA generativa", () => {
  beforeEach(() => {
    cy.intercept("GET", `**/api/v1/customers/${customerId}`, {
      statusCode: 200,
      body: clientSession,
    });
    cy.intercept("POST", "**/api/v1/customers/*/assistant/messages", {
      statusCode: 201,
      body: {
        conversationId: "20000000-0000-0000-0000-000000000001",
        messageId: "30000000-0000-0000-0000-000000000001",
        answer:
          "Para dias frios, a Jaqueta Urban combina bem com uma camiseta básica.",
        recommendations: [
          {
            id: "40000000-0000-0000-0000-000000000001",
            name: "Jaqueta Urban",
            categoryName: "Jaquetas",
            description: "Jaqueta leve para o dia a dia.",
            price: 249.9,
            imageUrl: null,
          },
        ],
        createdAt: "2026-11-20T12:00:00Z",
      },
    }).as("assistantMessage");
    cy.intercept(
      "POST",
      "**/api/v1/customers/*/assistant/messages/*/feedback",
      {
        statusCode: 204,
      },
    ).as("assistantFeedback");

    cy.visit("/", {
      onBeforeLoad(window) {
        window.localStorage.setItem(
          "jostore.session.v1",
          JSON.stringify(clientSession),
        );
      },
    });
  });

  it("recomenda produtos reais e registra a avaliação útil da resposta", () => {
    cy.slowClick('[data-cy="assistant-open"]');
    cy.get('[data-cy="assistant-chat"]').should("be.visible");
    cy.slowType('[data-cy="assistant-input"]', "Quero uma roupa para o frio");
    cy.slowClick('[data-cy="assistant-send"]');
    cy.wait("@assistantMessage");

    cy.contains("Jaqueta Urban").should("be.visible");
    cy.contains("Essa resposta foi útil?").should("be.visible");
    cy.wait(Number(Cypress.expose("uiActionDelayMs") ?? 1000));
    cy.contains("button", "Útil").click();
    cy.wait("@assistantFeedback");
    cy.contains("Obrigado pela avaliação.").should("be.visible");
  });

  it("exibe várias recomendações no carrossel quando o cliente pede mais opções", () => {
    cy.intercept("POST", "**/api/v1/customers/*/assistant/messages", {
      statusCode: 201,
      body: {
        conversationId: "20000000-0000-0000-0000-000000000001",
        messageId: "30000000-0000-0000-0000-000000000002",
        answer:
          "Separei algumas opções leves para você conferir nos cards abaixo.",
        recommendations: [
          {
            id: "40000000-0000-0000-0000-000000000001",
            name: "Camiseta Essential",
            categoryName: "Camisetas",
            description: "Algodão leve.",
            price: 89.9,
            imageUrl: null,
          },
          {
            id: "40000000-0000-0000-0000-000000000002",
            name: "Regata Fresh",
            categoryName: "Regatas",
            description: "Modelagem leve.",
            price: 69.9,
            imageUrl: null,
          },
          {
            id: "40000000-0000-0000-0000-000000000003",
            name: "Vestido Brisa",
            categoryName: "Vestidos",
            description: "Tecido fluido.",
            price: 159.9,
            imageUrl: null,
          },
        ],
        createdAt: "2026-11-20T12:01:00Z",
      },
    }).as("multipleAssistantOptions");

    cy.slowClick('[data-cy="assistant-open"]');
    cy.slowType(
      '[data-cy="assistant-input"]',
      "Gostaria de ver mais de uma opção",
    );
    cy.slowClick('[data-cy="assistant-send"]');
    cy.wait("@multipleAssistantOptions");

    cy.get('[data-cy="assistant-recommendations"]').should("be.visible");
    cy.get('[data-cy="assistant-recommendation-card"]').should(
      "have.length",
      3,
    );
    cy.contains("Camiseta Essential").should("be.visible");
    cy.contains("Regata Fresh").should("be.visible");
    cy.slowClick('[aria-label="Ver mais recomendações"]');
  });
});
