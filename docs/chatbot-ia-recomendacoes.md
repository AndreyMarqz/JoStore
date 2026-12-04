# JoStore AI — recomendação personalizada

## Configuração local

Crie uma chave de API no Google AI Studio e, no PowerShell, defina-a apenas na sessão em que o Spring Boot será iniciado:

```powershell
$env:GEMINI_API_KEY = "sua-chave"
Set-Location "backend/dev"
mvn spring-boot:run
```

O valor nunca é enviado ao front-end, nem deve ser salvo no repositório. O arquivo `.env.example` documenta os nomes das variáveis, mas o Spring Boot recebe a chave pelo ambiente do processo.

## Como a personalização evolui

A integração usa o Gemini somente para redigir a resposta do chat. A seleção dos produtos é feita localmente e é persistida no PostgreSQL para poder ser reproduzida e atualizada continuamente:

- categoria marcada pelo cliente: peso 6;
- quantidade de itens em pedidos `ENTREGUE`: peso 1 por unidade;
- feedback `Útil` sobre produtos sugeridos: peso 3;
- feedback `Não útil`: peso -2.

Ao alterar preferências, concluir uma entrega ou avaliar uma resposta, o perfil de recomendação é recalculado. O Gemini recebe somente o perfil resumido e os produtos reais candidatos do catálogo, nunca cartões, senhas ou dados pessoais desnecessários.

## Demonstração

1. Entre com um cliente e escolha categorias em **Meu perfil → Preferências de estilo**.
2. Abra o botão **JoStore AI** no canto inferior direito e peça sugestões.
3. Avalie a resposta como útil ou não útil.
4. Faça uma nova pergunta: o perfil persistido passa a considerar o feedback e os pedidos entregues.

Sem `GEMINI_API_KEY`, a interface informa que o assistente precisa ser configurado. Isso evita resposta simulada apresentada como IA generativa.
