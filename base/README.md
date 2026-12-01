# Easy Eats: serviço base (API Gateway)

O serviço **base** é a porta de entrada única do Easy Eats. O front-end (Painel Super Admin) faz todas as chamadas para o base, que:

1. confere se a requisição tem um token JWT válido, emitido pelo serviço **user**;
2. repassa a requisição para o microsserviço certo, tirando o prefixo `/api/...` do caminho.

O base não tem banco de dados nem regra de negócio. Ele só faz roteamento e segurança.

## Visão geral

```
                         ┌───────────────────────────┐
  Navegador / Painel ──► │  base (gateway) :8080      │
                         │  1. valida o JWT           │
                         │  2. escolhe a rota         │
                         └──────┬─────────┬─────────┬─┘
             /api/user/**       │         │         │  /api/client/**
                                ▼         ▼         ▼
                         user :8081  product :8082  client :8084
                                     /api/product/**
```

| O front-end chama | O gateway repassa para |
|---|---|
| `POST :8080/api/user/auth/login?username=..&password=..` | `POST :8081/auth/login?username=..&password=..` |
| `GET :8080/api/user/usuarios` | `GET :8081/usuarios` |
| `GET :8080/api/product/categories` | `GET :8082/categories` |
| `GET :8080/api/client/client?page=0&size=20` | `GET :8084/client?page=0&size=20` |

### Convenção de portas

| Serviço | Porta |
|---|---|
| base (gateway) | 8080 |
| user | 8081 |
| product | 8082 |
| client | 8084 |

## Por que um gateway?

- **Um endereço só:** o front-end conhece apenas o gateway, e os endereços reais dos serviços ficam em configuração.
- **Segurança centralizada:** hoje só o serviço user valida o token. Os serviços product e client aceitam qualquer requisição. Com o gateway, o token é conferido antes de chegar em qualquer um deles, sem mudar o código dos colegas.
- **CORS num lugar só:** a autorização para o navegador chamar a API de outro endereço é configurada aqui, e não em cada serviço.

## Regras de segurança

| Requisição | Precisa de token? |
|---|---|
| `POST /api/user/auth/login` | Não. É assim que se obtém o token. |
| `GET /actuator/health` | Não. Serve para saber se o gateway está no ar. |
| `OPTIONS` em qualquer caminho | Não. É o preflight de CORS do navegador. |
| Qualquer outra | Sim: `Authorization: Bearer <token>` |

Respostas do gateway:

- **401** quando falta o token, ele está vencido ou a assinatura não confere. Nesse caso a requisição nem chega ao microsserviço.
- **503** quando o microsserviço de destino está desligado ou inacessível. O corpo vem no formato ProblemDetail.
- Qualquer outra resposta vem do próprio microsserviço, sem alteração.

### Como o gateway confere o token

O serviço user assina o token com um segredo (`jwt.secret`, algoritmo HMAC). O gateway recebe o mesmo segredo pela variável `JWT_SECRET` e recalcula a assinatura. Se bater e o token não estiver vencido, a requisição passa. O gateway **não** consulta o banco de usuários.

> **Importante:** o `JWT_SECRET` precisa ser **igual** no serviço user e no gateway. Se forem diferentes, todo token será recusado com 401.

### Criando o primeiro usuário

`POST /api/user/usuarios` exige token pelo gateway. Isso evita que qualquer pessoa crie uma conta no painel interno. O primeiro usuário precisa ser criado direto no serviço user, sem passar pelo gateway:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8081/usuarios `
  -ContentType "application/json" `
  -Body '{"username":"admin","password":"troque-esta-senha"}'
```

Depois disso, os outros usuários podem ser cadastrados pela tela **Usuários** do painel, já logado.

## Estrutura do projeto (o que cada arquivo faz)

```
base/
├── pom.xml                         Dependências e build Maven
├── Dockerfile                      Imagem Docker em dois estágios (build + runtime)
├── .dockerignore                   Pastas que não entram na imagem Docker
├── compose.yaml                    Sobe o gateway em contêiner
├── mvnw, mvnw.cmd, .mvn/           Maven Wrapper (roda o Maven sem instalá-lo)
└── src/
    ├── main/
    │   ├── java/com/easyeats/base/
    │   │   ├── BaseApplication.java            Classe principal (main)
    │   │   ├── config/
    │   │   │   ├── GatewayProperties.java      Lê o bloco easyeats.gateway do application.yml
    │   │   │   ├── JwtConfig.java              Cria o validador de tokens JWT
    │   │   │   └── SecurityConfig.java         Rotas públicas/protegidas e CORS
    │   │   └── error/
    │   │       └── GatewayExceptionHandler.java  Converte "serviço fora do ar" em 503
    │   └── resources/
    │       └── application.yml                 Porta, rotas e configurações
    └── test/java/com/easyeats/base/
        ├── GatewayIntegrationTest.java         Roteamento e segurança, ponta a ponta
        ├── GatewayServiceUnavailableTest.java  Resposta 503 com serviço desligado
        └── config/JwtConfigTest.java           Escolha do algoritmo HMAC
```

### `pom.xml`

Declara as bibliotecas usadas:

| Dependência | Para que serve |
|---|---|
| `spring-cloud-starter-gateway-server-webmvc` | O roteador do gateway (Spring Cloud Gateway, versão Servlet/MVC) |
| `spring-boot-starter-security-oauth2-resource-server` | Spring Security + validação de token JWT |
| `spring-boot-starter-actuator` | Endpoint `/actuator/health` |
| `spring-boot-devtools` | Reinício automático em desenvolvimento |
| `spring-boot-starter-test`, `spring-boot-starter-security-test` | Testes |

O bloco `<dependencyManagement>` importa o BOM do Spring Cloud **2025.1.5**, que é a linha compatível com o Spring Boot 4.1. As dependências de JPA, PostgreSQL e Lombok geradas pelo Spring Initializr foram removidas porque o gateway não usa banco.

### `application.yml`

- `server.port`: porta do gateway (padrão 8080).
- `spring.cloud.gateway.server.webmvc.routes`: as três rotas. Cada uma tem:
  - `uri`: endereço do microsserviço;
  - `predicates: Path=...`: quais caminhos usam essa rota;
  - `filters: StripPrefix=2`: remove `/api/xxx` antes de repassar.
- `easyeats.gateway.jwt-secret`: segredo para conferir os tokens.
- `easyeats.gateway.cors-allowed-origins`: sites que podem chamar o gateway pelo navegador.
- `easyeats.gateway.public-routes`: rotas que não exigem token.
- `management.endpoints...`: expõe só o `/actuator/health`.

### `BaseApplication.java`

Classe com o `main` que inicia o Spring Boot. A anotação `@ConfigurationPropertiesScan` faz o Spring preencher a `GatewayProperties` com os valores do `application.yml`.

### `config/GatewayProperties.java`

Um `record` que representa o bloco `easyeats.gateway` do YAML. Ele valida que o `jwt-secret` foi informado e troca listas vazias por `List.of()`, para o resto do código não lidar com `null`.

### `config/JwtConfig.java`

Cria o `JwtDecoder`, que o Spring Security usa para validar o token. Ele:

1. decodifica o segredo de Base64;
2. escolhe o algoritmo pelo tamanho do segredo (HS256, HS384 ou HS512), com a mesma regra da biblioteca jjwt do serviço user;
3. confere assinatura e expiração de cada token recebido.

### `config/SecurityConfig.java`

Define a cadeia de filtros do Spring Security:

- desliga CSRF (não se aplica a autenticação por token no cabeçalho);
- liga CORS e define as origens permitidas;
- `STATELESS`: não cria sessão, cada requisição traz o próprio token;
- libera `OPTIONS`, `/actuator/health` e as rotas públicas do YAML;
- exige token em todo o resto (`oauth2ResourceServer().jwt()`).

### `error/GatewayExceptionHandler.java`

Quando o microsserviço está desligado, o gateway recebe uma `ResourceAccessException`. Sem tratamento, isso viraria um 500. Esta classe devolve **503 Service Unavailable** no formato ProblemDetail, e o painel mostra "Serviço X indisponível".

### Testes

| Teste | O que verifica |
|---|---|
| `GatewayIntegrationTest` | Sobe o gateway e um servidor HTTP falso no lugar dos microsserviços. Verifica que: o login é público; o prefixo é removido; uma rota protegida sem token dá 401 e não chega ao serviço; o token válido passa e o `Authorization` é repassado; token com outro segredo ou vencido dá 401; o `/actuator/health` é público. |
| `GatewayServiceUnavailableTest` | Aponta o product para uma porta fechada e verifica a resposta 503. |
| `JwtConfigTest` | Regra de escolha do algoritmo e recusa de segredo curto. |

## Como rodar

### Pré-requisitos

- JDK **25** (mesma versão dos outros serviços).
- Os microsserviços user, product e client rodando nas portas da convenção.

> O serviço **product** hoje usa a porta 8080 por padrão, que é a mesma do gateway. Rode o product com `SERVER_PORT=8082` até a porta padrão dele ser ajustada.

### Desenvolvimento

```powershell
.\mvnw.cmd spring-boot:run
```

### Testes

```powershell
.\mvnw.cmd test
```

### Docker

```powershell
docker compose up --build
```

Dentro do contêiner, o compose aponta os serviços para `host.docker.internal`, ou seja, para a máquina onde eles estão rodando.

### Variáveis de ambiente

| Variável | Padrão | Descrição |
|---|---|---|
| `SERVER_PORT` | `8080` | Porta do gateway |
| `USER_SERVICE_URL` | `http://localhost:8081` | Endereço do serviço user |
| `PRODUCT_SERVICE_URL` | `http://localhost:8082` | Endereço do serviço product |
| `CLIENT_SERVICE_URL` | `http://localhost:8084` | Endereço do serviço client |
| `JWT_SECRET` | segredo de desenvolvimento | Igual ao `JWT_SECRET` do serviço user |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:4200` | Origens permitidas, separadas por vírgula |

### Teste rápido com o PowerShell

```powershell
# 1. Login (público): devolve o token em texto
$token = Invoke-RestMethod -Method Post "http://localhost:8080/api/user/auth/login?username=admin&password=troque-esta-senha"

# 2. Sem token: 401
Invoke-WebRequest http://localhost:8080/api/product/categories

# 3. Com token: lista as categorias do serviço product
Invoke-RestMethod http://localhost:8080/api/product/categories -Headers @{ Authorization = "Bearer $token" }
```

## Limitações e próximos passos

- **Os serviços continuam acessíveis direto pelas portas 8081, 8082 e 8084.** O gateway só protege quem passa por ele. Em produção, apenas a porta do gateway deve ficar exposta. No docker compose, isso significa não publicar as portas dos outros serviços.
- **Não há papéis (roles).** Qualquer usuário com token válido acessa tudo. Quando o serviço user incluir papéis no token, dá para restringir rotas aqui no `SecurityConfig`.
- **O login ainda recebe a senha na URL (query string)**, porque é assim que o serviço user funciona hoje. O ideal é o user aceitar a senha no corpo JSON, para ela não aparecer em logs.
