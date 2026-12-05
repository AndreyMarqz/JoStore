# JoStore

A JoStore é um projeto acadêmico de e-commerce de roupas. A aplicação reúne catálogo, cadastro de clientes, carrinho, compra, acompanhamento de pedidos, troca, análise de vendas e um assistente de recomendações. O projeto adapta ao contexto de vestuário os exemplos de livros do Documento de Requisitos da disciplina.

> **Projeto de demonstração:** pagamentos são simulados. A sessão local e o controle administrativo atuais não fornecem autenticação e autorização adequadas para uma loja pública. Não utilize dados reais de pagamento nem publique o sistema como ambiente de produção sem desenvolver e validar essas proteções.

## Funcionalidades

- **Cliente:** cadastro e manutenção do perfil, endereços e cartões; navegação pelo catálogo; carrinho; seleção de endereço, frete, cartões e cupons; acompanhamento de pedidos, solicitações de troca e consulta de notificações e cupons.
- **Administrador:** consulta de clientes e pedidos, alteração de status, tratamento das trocas e análise de vendas por categoria em gráfico de linhas.
- **JoStore AI:** conversa para dúvidas e recomendações de roupas. O back-end seleciona produtos candidatos e envia ao Gemini a pergunta, o contexto recente e o perfil resumido do cliente.

O sistema utiliza regras de estoque, prazo de reserva e processamento simulado de pagamento. A autorização e o recebimento de troca estão implementados; a negativa administrativa de troca precisa ser confirmada em relação às instruções finais da disciplina.

## Tecnologias e arquitetura

| Camada        | Tecnologias                                                       |
| ------------- | ----------------------------------------------------------------- |
| Interface     | React 19, TypeScript, Vite 8, CSS, Material UI, Swiper e Recharts |
| API           | Java 21, Spring Boot 4.1.1, Spring Data JPA, Hibernate e JDBC     |
| Dados         | PostgreSQL 18, Flyway e Docker Compose                            |
| Recomendações | Google Gemini, histórico e perfil de recomendações local          |
| Testes        | JUnit, Testcontainers e Cypress                                   |

O navegador executa o front-end, que envia requisições HTTP à API Spring Boot. A API aplica as regras e acessa o PostgreSQL. Para o assistente, o back-end consulta dados do sistema e chama a API do Gemini; a chave permanece no back-end.

```text
Navegador / React → API Spring Boot → PostgreSQL
                          └────────→ Google Gemini
```

## Organização do repositório

```text
backend/dev/                 Aplicação Java, Maven Wrapper e Docker Compose
  src/main/java/             Controllers, serviços, entidades e repositórios
  src/main/resources/
    db/migration/            Criação e evolução do banco e cargas de demonstração
    openapi/                 Contratos de clientes e vendas
  src/test/                  Testes Java
frontend/jo-store/           Aplicação React e configuração Vite
  src/                       Páginas, componentes e serviços HTTP
  cypress/                   Testes de interface e suporte E2E
docs/                        Documentação complementar e diagramas
```

## Pré-requisitos

Os comandos abaixo usam **Windows e PowerShell**. Em outros sistemas, adapte caminhos, comandos e separadores.

1. Git.
2. JDK 21. O projeto inclui Maven Wrapper (`mvnw.cmd`), portanto não exige Maven instalado separadamente.
3. Node.js **24** e npm. A versão 24 atende às faixas declaradas pelas versões instaladas de Vite e Cypress; use uma distribuição Node compatível com seu sistema.
4. Docker Desktop com Docker Compose, iniciado antes de subir o PostgreSQL. Testes Java de integração com Testcontainers também dependem de Docker.
5. Um navegador compatível. A chave do Google AI Studio é necessária apenas para usar a integração real do chatbot.

Confira as ferramentas em um terminal:

```powershell
git --version
java -version
node --version
npm.cmd --version
docker --version
docker compose version
```

Confirme que `java -version` informa Java 21. Caso haja mais de um JDK, configure `JAVA_HOME` para o JDK 21 e atualize o `Path` no terminal antes de executar o Maven Wrapper.

## Executar localmente

### 1. Obter o projeto

```powershell
git clone https://github.com/AndreyMarqz/JoStore.git
Set-Location JoStore
```

Os próximos caminhos partem da raiz clonada. Use terminais separados para o back-end e o front-end.

### 2. Iniciar o PostgreSQL

No primeiro terminal:

```powershell
Set-Location backend/dev
docker compose up -d postgres
docker compose ps -a
docker compose logs postgres
```

O serviço de desenvolvimento utiliza banco `jostore`, usuário `jostore`, senha local `jostore_dev` e porta **5432**, conforme `compose.yaml`. Essas credenciais são destinadas somente ao ambiente local. Aguarde o banco ficar pronto antes de iniciar a API. O volume nomeado preserva os dados entre reinícios do contêiner.

O PostgreSQL 18 usa o volume em `/var/lib/postgresql`. Não remova volumes para resolver erros sem antes verificar se existem dados que devem ser preservados.

### 3. Configurar o Gemini

Na pasta `backend/dev`, copie o exemplo caso ainda não exista um `.env`:

```powershell
Copy-Item .env.example .env
```

Não sobrescreva um `.env` existente sem antes conferir seu conteúdo. Edite `backend/dev/.env` e defina `GEMINI_API_KEY` com sua própria chave do Google AI Studio. `GEMINI_MODEL` é opcional e já possui um valor de exemplo. O back-end também aceita a variável de ambiente `GEMINI_API_KEY` no processo em que é iniciado.

Não envie chaves reais para o Git, mensagens ou arquivos de exemplo. Se uma chave tiver sido exposta, revogue-a e gere outra. Sem uma chave válida, os demais módulos podem ser usados, mas a conversa real com o Gemini não estará disponível.

### 4. Iniciar o back-end

Ainda em `backend/dev`:

```powershell
.\mvnw.cmd spring-boot:run
```

A API usa, por padrão, `http://localhost:8080/api/v1`. Na inicialização, o Flyway aplica as migrations pendentes de `src/main/resources/db/migration`; o Hibernate valida o mapeamento das entidades. Mantenha o terminal aberto e confira os logs se a aplicação não iniciar.

Para conferir o catálogo após a inicialização:

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/products
```

### 5. Iniciar o front-end

Em outro terminal, a partir da raiz do repositório:

```powershell
Set-Location frontend/jo-store
npm.cmd ci
npm.cmd run dev
```

Abra o endereço informado pelo Vite, normalmente `http://localhost:5173`. O front-end usa `http://localhost:8080/api/v1` como API padrão. Para outro endereço, defina `VITE_API_URL` **antes** de iniciar o Vite:

```powershell
$env:VITE_API_URL = "http://localhost:8080/api/v1"
npm.cmd run dev
```

Não use credenciais ou chaves secretas em variáveis `VITE_`: seus valores podem ser incluídos no código entregue ao navegador.

### 6. Acessar e encerrar

Use a interface para cadastrar um cliente e acessar o perfil. O painel administrativo está em `/admin`. As sessões e os controles de acesso atuais são de demonstração e não substituem autenticação no servidor.

Para encerrar, interrompa cada aplicação com `Ctrl+C`. Se desejar parar o banco sem apagar o volume, execute em `backend/dev`:

```powershell
docker compose stop postgres
```

## Banco e massa de apresentação

As migrations V1 a V15 estão em `backend/dev/src/main/resources/db/migration/`. Elas incluem estrutura, catálogo e dados de demonstração, inclusive históricos de vendas nas migrations V12 e V13. Não edite migrations já executadas: o Flyway registra seus checksums. Mudanças posteriores devem usar uma nova migration ou um script separado e controlado.

Para consultar o banco no DBeaver, use host `localhost`, porta `5432`, banco `jostore`, usuário e senha indicados acima; atualize a árvore do esquema `public` após a API iniciar e aplicar as migrations.

As cargas existentes **não substituem a preparação e conferência do roteiro final**. Antes da gravação, verifique estoque dos cinco produtos, três cartões e cupom para o cliente novo, e confirme que há vendas entregues no período de 10/11/2025 a 15/03/2026. Registre como o cupom de demonstração foi disponibilizado. Não há garantia neste README de que uma carga específica para todo o roteiro já esteja pronta.

## JoStore AI e preferências

O cliente pode conversar pelo chatbot e registrar preferências no perfil. O sistema calcula pontuação por categoria com preferências escolhidas, itens de pedidos entregues e avaliações das respostas. Essa pontuação ajuda a selecionar candidatos e é incluída no contexto enviado ao Gemini.

Esse mecanismo é um **recomendador local por regras**: enviar perfil e produtos como contexto não é treinamento nem ajuste fino dos pesos do Gemini. Os tamanhos atualmente informados ao assistente vêm de uma lista fixa, não de confirmação de estoque por tamanho. Respostas geradas podem variar e devem ser conferidas contra o catálogo.

## Testes

### Testes Java

Em `backend/dev`, com Java 21 e Docker em execução:

```powershell
.\mvnw.cmd test
```

Os testes de integração usam Testcontainers e podem precisar baixar uma imagem PostgreSQL na primeira execução. Não é necessário apontá-los para o banco de desenvolvimento.

### Cypress com banco isolado

As fixtures de vendas e análise alteram dados. Use **somente o banco de testes** `jostore_e2e`, na porta **5433**, e a API E2E na porta **8081**; não as aponte ao banco `jostore` de desenvolvimento.

1. Em `backend/dev`, suba o serviço isolado:

   ```powershell
   docker compose --profile e2e up -d postgres-e2e
   docker compose ps -a
   ```

2. Em um terminal separado, na mesma pasta, inicie a API com perfil E2E:

   ```powershell
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=e2e" "-Dspring-boot.run.arguments=--server.port=8081"
   ```

3. Em `frontend/jo-store`, instale as dependências se ainda não o fez e abra o Cypress:

   ```powershell
   npm.cmd ci
   npm.cmd run cy:apresentacao
   ```

4. Escolha E2E, o navegador e a especificação desejada. O front-end de testes usa `http://localhost:5174`; a configuração Cypress tenta iniciá-lo automaticamente. A API E2E precisa estar pronta antes da execução. As suítes estão em `cypress/e2e/`, incluindo `gerenciamento-vendas`, `analise-vendas` e `recomendacoes-ia`.

Outros comandos, na pasta do front-end:

```powershell
npm.cmd run cy:vendas
npm.cmd run cy:ia
npm.cmd run build
npm.cmd run lint
```

Os scripts de apresentação configuram pausas de 3 segundos nos comandos preparados para esse fim. Os testes Cypress do chatbot simulam respostas da API: eles validam a interface, mas não comprovam uma chamada real ao Gemini. Os testes devem ser executados novamente no ambiente de apresentação; resultados anteriores não garantem o estado atual. O lint global já apresentou erros de regras de hooks do React e deve ser conferido separadamente.

As variáveis `JOSTORE_E2E_DB_HOST`, `JOSTORE_E2E_DB_PORT`, `JOSTORE_E2E_DB_USER`, `JOSTORE_E2E_DB_PASSWORD`, `JOSTORE_E2E_DB_NAME`, `JOSTORE_E2E_JDBC_URL` e `JOSTORE_E2E_API_URL` permitem configurar o ambiente isolado; os padrões estão em `cypress.config.ts` e `application-e2e.properties`. O nome do banco aceito pelas fixtures é `jostore_e2e`.

## Contratos e documentos

- [Contrato OpenAPI de clientes](backend/dev/src/main/resources/openapi/customer-api.yaml).
- [Contrato OpenAPI de vendas](backend/dev/src/main/resources/openapi/sales-api.yaml), que referencia o contrato de clientes.
- [Coleção Postman de clientes](backend/dev/postman/JoStore-Customer-CRUD.postman_collection.json).
- [Notas da implementação de vendas](docs/IMPLEMENTACAO_VENDAS.md) e [notas do chatbot](docs/chatbot-ia-recomendacoes.md). Essas notas são registros complementares e podem conter caminhos ou resultados de execuções anteriores; confira a configuração atual antes de reproduzi-los.
- [Plano de testes](docs/PlanoTestes_GrupoAndrey.docx) e [DVP mantido no repositório](docs/DVP_JoStore_Atualizado.docx); suas versões e escopo devem ser revisados para a entrega final.

## Como seria o deploy

Não há uma plataforma nem configuração de publicação completa definida neste repositório. A sequência abaixo é um roteiro geral, **não foi executada nem validada como deploy**:

1. Escolher um servidor ou plataforma para a API, hospedagem dos arquivos estáticos e PostgreSQL. Preparar rede, domínio, HTTPS, backups e armazenamento persistente.
2. Criar um banco e credenciais próprios do ambiente. Configurar a conexão do Spring Boot por variáveis como `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD`; manter o banco inacessível publicamente quando possível.
3. Configurar `GEMINI_API_KEY` e, se necessário, `GEMINI_MODEL` no gerenciador de segredos do ambiente, sem incluí-los no front-end ou no repositório.
4. Com Java 21, gerar o back-end em `backend/dev` com `./mvnw.cmd clean package` no Windows (ou `./mvnw clean package` em Unix), executar os testes cabíveis e iniciar o JAR gerado em `target/` segundo o serviço escolhido. Migrations devem ser planejadas e executadas com backup e permissões controladas.
5. Em `frontend/jo-store`, definir `VITE_API_URL` para a URL HTTPS pública da API **antes** de executar `npm ci` e `npm run build`. Publicar o conteúdo de `dist/` em um servidor de arquivos estáticos com fallback para `index.html`, necessário para rotas da aplicação.
6. Adaptar o CORS: [WebConfig.java](backend/dev/src/main/java/com/jostore/dev/config/WebConfig.java) permite atualmente apenas `localhost:5173` e `localhost:5174`. Configurar as origens reais e validar a comunicação pelo domínio HTTPS.
7. Implementar e testar autenticação e autorização no servidor, proteger endpoints administrativos e dados de clientes, revisar integrações de pagamento e testar a instalação completa antes de qualquer acesso público. O cabeçalho de perfil usado atualmente não comprova a identidade do usuário.

## Solução de problemas

- **Banco não inicia:** confira `docker compose ps -a` e `docker compose logs postgres`. Verifique se a porta 5432 está livre e se o Docker Desktop está iniciado.
- **API não conecta ao banco:** confirme host, porta, banco e credenciais em `application.properties`. Aguarde o PostgreSQL ficar pronto e confira os logs do back-end.
- **Tabelas não aparecem no DBeaver:** confirme que a conexão aponta para o banco `jostore`, esquema `public`, e atualize a árvore após a API aplicar as migrations.
- **Java incorreto:** confira `java -version` e o `JAVA_HOME` no mesmo terminal do Maven Wrapper; o projeto requer JDK 21.
- **Chatbot sem chave ou com modelo indisponível:** confira o `.env` em `backend/dev`, a validade da chave e o modelo habilitado para ela; reinicie o back-end após alterar a configuração. Não compartilhe a chave ao pedir ajuda.
- **Cypress não carrega ou usa dados errados:** confirme front-end de testes na porta 5174, API E2E na 8081 e PostgreSQL E2E na 5433. Confira que a API usa o perfil `e2e` e o banco `jostore_e2e`.
- **Erro de CORS ou API inacessível:** confira `VITE_API_URL`, a porta do back-end e as origens permitidas em `WebConfig.java`.
