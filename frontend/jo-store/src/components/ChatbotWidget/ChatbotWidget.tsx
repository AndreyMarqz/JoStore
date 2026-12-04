import { type FormEvent, useEffect, useRef, useState } from "react";
import { CustomerGatewayError } from "../../services/customerGateway";
import {
  orderGateway,
  type ApiAssistantProduct,
} from "../../services/orderGateway";
import "./ChatbotWidget.css";

type ChatMessage = {
  id: string;
  role: "client" | "assistant";
  text: string;
  recommendations?: ApiAssistantProduct[];
  rating?: "useful" | "not-useful";
};
type Props = { customerId?: string };
const starterMessages = [
  {
    label: "Encontre looks leves para o calor",
    message: "Quero sugestões para dias de calor",
  },
  {
    label: "Descubra peças para o meu estilo",
    message: "Quais roupas combinam com meu estilo?",
  },
  {
    label: "Veja opções para dias mais frios",
    message: "Ajude-me a encontrar uma roupa para o frio",
  },
];

function AssistantText({ text }: { text: string }) {
  const clean = text
    .replace(/\s*\[produtos sugeridos\s*:[^\]]*\]/gi, "")
    .replace(/^\s*[-–—]\s+/gm, "")
    .trim();
  return (
    <p>
      {clean.split(/(\*\*[^*\n]+\*\*|\*[^*\n]+\*)/g).map((part, index) => {
        if (/^\*\*[^*\n]+\*\*$/.test(part))
          return <strong key={index}>{part.slice(2, -2)}</strong>;
        if (/^\*[^*\n]+\*$/.test(part))
          return <strong key={index}>{part.slice(1, -1)}</strong>;
        return part.replace(/^\s*\*\s+/gm, "• ");
      })}
    </p>
  );
}

function productSlug(product: ApiAssistantProduct) {
  return product.name
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLocaleLowerCase("pt-BR")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
}

function RecommendationCarousel({
  products,
}: {
  products: ApiAssistantProduct[];
}) {
  const carouselRef = useRef<HTMLDivElement>(null);

  function move(direction: -1 | 1) {
    carouselRef.current?.scrollBy({
      left: direction * carouselRef.current.clientWidth * 0.78,
      behavior: "smooth",
    });
  }

  return (
    <div
      className="chatbot-recommendations"
      data-cy="assistant-recommendations"
    >
      {products.length > 1 ? (
        <button
          type="button"
          className="chatbot-carousel-control"
          aria-label="Ver recomendações anteriores"
          onClick={() => move(-1)}
        >
          ‹
        </button>
      ) : null}
      <div className="chatbot-recommendation-carousel" ref={carouselRef}>
        {products.map((product) => (
          <button
            data-cy="assistant-recommendation-card"
            key={product.id}
            type="button"
            className="chatbot-product"
            onClick={() => {
              window.location.assign(`/produto/${productSlug(product)}`);
            }}
          >
            {product.imageUrl ? (
              <img src={product.imageUrl} alt="" />
            ) : (
              <span className="chatbot-product-placeholder" aria-hidden="true">
                Jo
              </span>
            )}
            <span>
              <strong>{product.name}</strong>
              <small>
                {product.categoryName} ·{" "}
                {product.price.toLocaleString("pt-BR", {
                  style: "currency",
                  currency: "BRL",
                })}
              </small>
            </span>
          </button>
        ))}
      </div>
      {products.length > 1 ? (
        <button
          type="button"
          className="chatbot-carousel-control"
          aria-label="Ver mais recomendações"
          onClick={() => move(1)}
        >
          ›
        </button>
      ) : null}
    </div>
  );
}

export function ChatbotWidget({ customerId }: Props) {
  const [isOpen, setIsOpen] = useState(false);
  const [conversationId, setConversationId] = useState<string | null>(null);
  const [text, setText] = useState("");
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const messagesRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (isOpen && customerId && !loading) inputRef.current?.focus();
  }, [isOpen, customerId, loading]);

  useEffect(() => {
    if (messagesRef.current)
      messagesRef.current.scrollTop = messagesRef.current.scrollHeight;
  }, [messages, loading, isOpen]);

  async function sendMessage(message: string) {
    const question = message.trim();
    if (!customerId || !question || loading) return;
    setMessages((current) => [
      ...current,
      { id: `client-${Date.now()}`, role: "client", text: question },
    ]);
    setText("");
    setError("");
    setLoading(true);
    try {
      const response = await orderGateway.askAssistant(
        customerId,
        question,
        conversationId,
      );
      setConversationId(response.conversationId);
      setMessages((current) => [
        ...current,
        {
          id: response.messageId,
          role: "assistant",
          text: response.answer,
          recommendations: response.recommendations,
        },
      ]);
    } catch (reason) {
      setError(
        reason instanceof CustomerGatewayError
          ? reason.message
          : "Não foi possível conversar com a JoStore AI.",
      );
    } finally {
      setLoading(false);
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void sendMessage(text);
  }

  async function rate(messageId: string, useful: boolean) {
    if (!customerId) return;
    try {
      await orderGateway.rateAssistantMessage(customerId, messageId, useful);
      setMessages((current) =>
        current.map((message) =>
          message.id === messageId
            ? { ...message, rating: useful ? "useful" : "not-useful" }
            : message,
        ),
      );
    } catch (reason) {
      setError(
        reason instanceof CustomerGatewayError
          ? reason.message
          : "Não foi possível registrar sua avaliação.",
      );
    }
  }

  return (
    <div className={`chatbot-shell${isOpen ? " is-open" : ""}`}>
      {isOpen ? (
        <section
          className="chatbot-panel"
          aria-labelledby="chatbot-title"
          data-cy="assistant-chat"
        >
          <div className="chatbot-header">
            <div>
              <h2 id="chatbot-title" className="chatbot-title">
                JoStore AI
              </h2>
              <p>Seu assistente de estilo</p>
            </div>
            <button
              type="button"
              className="chatbot-close"
              aria-label="Fechar chatbot"
              onClick={() => setIsOpen(false)}
            >
              ×
            </button>
          </div>

          <div className="chatbot-messages" ref={messagesRef}>
            <div className="chatbot-message chatbot-message--assistant">
              {customerId
                ? "Olá! Posso encontrar roupas, responder dúvidas e sugerir opções conforme o seu estilo."
                : "Entre na sua conta para receber recomendações personalizadas."}
            </div>
            {messages.map((message) => (
              <article
                key={message.id}
                className={`chatbot-message chatbot-message--${message.role}`}
              >
                {message.role === "assistant" ? (
                  <AssistantText text={message.text} />
                ) : (
                  <p>{message.text}</p>
                )}
                {message.recommendations?.length ? (
                  <RecommendationCarousel products={message.recommendations} />
                ) : null}
                {message.role === "assistant" ? (
                  <div className="chatbot-feedback">
                    {message.rating ? (
                      <small>Obrigado pela avaliação.</small>
                    ) : (
                      <>
                        <span>Essa resposta foi útil?</span>
                        <button
                          type="button"
                          onClick={() => void rate(message.id, true)}
                        >
                          Útil
                        </button>
                        <button
                          type="button"
                          onClick={() => void rate(message.id, false)}
                        >
                          Não útil
                        </button>
                      </>
                    )}
                  </div>
                ) : null}
              </article>
            ))}
            {loading ? (
              <div className="chatbot-message chatbot-message--assistant chatbot-message--loading">
                A JoStore AI está pensando…
              </div>
            ) : null}
            {error ? (
              <p className="chatbot-error" role="alert">
                {error}
              </p>
            ) : null}
          </div>

          {customerId && messages.length === 0 && !loading ? (
            <div
              className="chatbot-starters"
              aria-label="Sugestões para iniciar a conversa"
            >
              {starterMessages.map(({ label, message }) => (
                <button
                  key={message}
                  type="button"
                  onClick={() => void sendMessage(message)}
                >
                  {label}
                </button>
              ))}
            </div>
          ) : null}
          <form className="chatbot-input-row" onSubmit={submit}>
            <input
              ref={inputRef}
              data-cy="assistant-input"
              type="text"
              className="chatbot-input"
              value={text}
              onChange={(event) => setText(event.target.value)}
              placeholder={
                customerId
                  ? "Ex.: quero uma roupa para o frio"
                  : "Entre para conversar"
              }
              disabled={!customerId || loading}
            />
            <button
              data-cy="assistant-send"
              type="submit"
              className="chatbot-send"
              aria-label="Enviar mensagem"
              disabled={!customerId || !text.trim() || loading}
            >
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path d="M22 2 11 13" />
                <path d="m22 2-7 20-4-9-9-4 20-7Z" />
              </svg>
            </button>
          </form>
        </section>
      ) : null}

      <button
        type="button"
        className="chatbot-toggle"
        aria-label="Abrir chatbot"
        data-cy="assistant-open"
        onClick={() => setIsOpen((value) => !value)}
      >
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M12 3v3M9 3h6" />
          <rect x="4" y="6" width="16" height="13" rx="4" />
          <path d="M4 11H2M22 11h-2M9 19v2m6-2v2M9 14h6" />
          <circle cx="9" cy="11" r=".8" />
          <circle cx="15" cy="11" r=".8" />
        </svg>
      </button>
    </div>
  );
}
