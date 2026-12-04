# uberhub-auth-service

Microsserviço responsável pela **autenticação via Firebase Admin SDK**, **emissão e rotação de tokens JWT**, **gestão de contas e papéis (`ROLE_MENTEE`, `ROLE_MENTOR`, `ROLE_ADMIN`)** e **tokens FCM** da plataforma **UberHub Mentorias** (IFTM / UberHub).

- **URL Base (Produção / Render):** `https://uberhub-auth-service.onrender.com`
- **URL Base (Local):** `http://localhost:8081`
- **Porta padrão:** `8081`
- **Banco MongoDB:** `uberhub_auth` (coleções: `credenciais` e `fcmTokens`)
- **Guia de testes locais (Postman Mock):** [`docs/POSTMAN-TESTES.md`](docs/POSTMAN-TESTES.md)

> **Nota (Render Free):** após 15 minutos sem requisições, a instância entra em modo de hibernação e a primeira chamada pode levar ~30–50 segundos para responder; as chamadas seguintes respondem normalmente.
>
> Todos os endpoints abaixo aceitam o caminho **com ou sem** o prefixo `/api/v1` (compatível com chamadas diretas entre microsserviços ou via API Gateway `:8080`). Nos exemplos abaixo, substitua `http://localhost:8081` por `https://uberhub-auth-service.onrender.com` para testar diretamente no ambiente publicado.

---

## 1. Descrição do Projeto

### Problema
Em uma arquitetura com múltiplos microsserviços e três aplicativos móveis distintos (Mentorado, Mentor e Administrador), é necessário centralizar a verificação de identidade, o controle de papéis de acesso e o estado das contas de usuário para evitar duplicação de credenciais e brechas de segurança.

### Objetivo
O **`uberhub-auth-service`** é a autoridade de identidade da plataforma **UberHub Mentorias**. Ele valida os tokens de login emitidos pelo Firebase Auth (Google Sign-In), persiste as contas no MongoDB e emite tokens **JWT (HS256)** próprios da plataforma contendo os papéis (`roles`) consumidos por todos os demais microsserviços.

### Principais Funcionalidades
- Registro idempotente de usuário a partir do `idToken` do Firebase (`POST /api/v1/auth/register`).
- Login com troca de Firebase ID Token por par `accessToken` (1h) + `refreshToken` (24h) com header `Cache-Control: no-store`.
- Renovação segura com **rotação de `refreshToken`** (`jti` de uso único — bloqueia reutilização de tokens antigos).
- Recuperação de senha com resposta genérica **anti-enumeração** de e-mails.
- Consulta de dados do usuário logado (`/users/me`) e gestão de tokens FCM para notificações push (`/users/me/fcm-token` e `/users/{id}/fcm-tokens`).
- Gestão administrativa de contas: listagem de usuários, consulta por ID, suspensão/reativação (`ACTIVE` / `SUSPENDED`) e promoção de papéis (`PUT /api/v1/users/{idOrEmail}/add-role`, consumido pelo `admin-service` ao aprovar mentores).

---

## 2. Requisitos do Sistema

### Requisitos Funcionais (RF)
| ID | Requisito |
| :--- | :--- |
| **RF01** | Registrar nova conta de usuário vinculada de forma única ao `firebaseUid` validado pelo Firebase Admin SDK, atribuindo papel inicial `ROLE_MENTEE`. |
| **RF02** | Autenticar usuários ativos e emitir `accessToken` (validade 1h) e `refreshToken` (validade 24h) assinados com HS256. |
| **RF03** | Renovar o par de tokens a partir de um `refreshToken` válido, invalidando o token anterior (rotação de `jti`). |
| **RF04** | Processar solicitações de recuperação de senha retornando sempre uma mensagem genérica para evitar enumeração de contas. |
| **RF05** | Permitir que o usuário autenticado consulte seus próprios dados (`GET /api/v1/users/me`) e registre/atualize seu token FCM (`PUT /api/v1/users/me/fcm-token`). |
| **RF06** | Permitir consulta de tokens FCM de um usuário por serviços autenticados (`GET /api/v1/users/{id}/fcm-tokens`). |
| **RF07** | Permitir que administradores listem usuários, consultem por ID, alterem status (`ACTIVE`/`SUSPENDED`) e adicionem papéis (`MENTEE`, `MENTOR`, `ADMIN`) sem remover os papéis atuais. |
| **RF08** | Disponibilizar endpoint de verificação de saúde (`GET /api/v1/auth/health`). |

### Requisitos Não Funcionais (RNF)
| ID | Requisito |
| :--- | :--- |
| **RNF01 — Segurança** | Sessão 100% stateless com Spring Security + `JwtAuthFilter`; `refreshToken` é recusado como credencial de acesso (`401`) e contas `SUSPENDED` não podem renovar ou autenticar sessão. |
| **RNF02 — Isolamento de Dados** | Banco MongoDB dedicado (`uberhub_auth`), com índices únicos em `firebaseUid` e `email`. |
| **RNF03 — Testabilidade** | Perfil isolado `postman-mock` (`-Plocal-mock`) para execução de testes automatizados de contrato (Newman/Postman) sem dependência de banco ou Firebase. |
| **RNF04 — Portabilidade** | Empacotamento em container Docker (multi-stage build, Java 21) com configuração externalizada por variáveis de ambiente. |
| **RNF05 — Compatibilidade de Rotas** | Suporte simultâneo a rotas com e sem prefixo `/api/v1`. |

---

## 3. Arquitetura e Tecnologias

### Stack Tecnológica
| Camada | Tecnologia |
| :--- | :--- |
| **Linguagem & Runtime** | Java 21 (Eclipse Temurin) |
| **Framework** | Spring Boot 4.1.2 (Web MVC, Security, Validation, Actuator) |
| **Persistência** | Spring Data MongoDB (MongoDB 7 / MongoDB Atlas) |
| **Autenticação** | Firebase Admin SDK 9.7.0 + JWT HS256 (`JwtUberHubSessionService`) |
| **Build & Container** | Maven 3.9 + Docker (multi-stage) |

### Organização dos Componentes (Arquitetura em Camadas + Portas e Adaptadores)
```text
src/main/java/br/edu/iftm/uberhub_mentorias_auth_service/
├── config/       # SecurityConfig, JwtAuthFilter, FirebaseConfig
├── controller/   # AuthController (/auth/**), UserController (/users/** e /auth/health)
├── dto/          # Requests e Responses validados (Jakarta Validation)
├── exception/    # AuthErrorCode, AuthException, AuthExceptionHandler
├── model/        # Credencial, FcmToken (MongoDB), UserAccount, TokenPair, VerifiedIdentity
├── port/         # FirebaseIdentityVerifier, UserAccountPort, UberHubSessionService, PasswordRecoveryGateway
├── repository/   # CredencialRepository, FcmTokenRepository (Spring Data MongoDB)
└── service/      # AuthService, UserManagementService, JwtUberHubSessionService, MongoUserAccountAdapter, Firebase*Adapter
```

### Formato do JWT Emitido
- **Algoritmo:** `HS256` (assinado com `JWT_SECRET`, que deve ser idêntico em todos os microsserviços).
- **Access Token (`3600s` / 1h):** claims `sub` (`userId`), `userId`, `firebaseUid`, `roles` (ex.: `"ROLE_MENTEE,ROLE_MENTOR"`), `iat`, `exp`.
- **Refresh Token (`86400s` / 24h):** claims `sub`, `userId`, `firebaseUid`, `token_type: "refresh"`, `jti`, `iat`, `exp`.

---

## 4. Modelagem do Sistema

### 4.1 Arquitetura e Integração entre Serviços
```mermaid
flowchart LR
    Apps["Apps Mobile (Mentorado / Mentor / Admin)"] -->|1. Login Google| FB["Firebase Auth"]
    Apps -->|2. HTTPS + idToken / JWT| GW["API Gateway :8080"]
    GW -->|/api/v1/auth/** e /api/v1/users/**| AU["uberhub-auth-service :8081"]
    AU -->|Verifica idToken| FB
    AD["admin-service :8085"] -->|PUT /users/{id}/add-role| AU
    AU --- DB[("MongoDB: uberhub_auth\n(credenciais, fcmTokens)")]
```

### 4.2 Fluxo de Autenticação, Refresh e Promoção de Papel
```mermaid
sequenceDiagram
    actor User as Usuário (App Mobile)
    participant Firebase as Firebase Auth
    participant Auth as uberhub-auth-service
    participant Admin as admin-service

    User->>Firebase: Login com Google
    Firebase-->>User: Firebase ID Token
    User->>Auth: POST /api/v1/auth/login {idToken}
    Auth->>Firebase: verifyIdToken(idToken)
    Firebase-->>Auth: VerifiedIdentity (uid, email)
    Auth-->>User: 200 OK {accessToken, refreshToken, expiresIn}

    User->>Auth: POST /api/v1/auth/refresh {refreshToken}
    Auth-->>User: 200 OK {novo accessToken, novo refreshToken}

    Admin->>Auth: PUT /api/v1/users/{mentorId}/add-role {role: "ROLE_MENTOR"}
    Auth-->>Admin: 200 OK {role: ["ROLE_MENTEE", "ROLE_MENTOR"]}
```

### 4.3 Modelagem de Dados (MongoDB)
```mermaid
erDiagram
    CREDENCIAIS {
        string id PK "ObjectId"
        string firebaseUid UK "UID do Firebase"
        string email UK "E-mail do usuario"
        string name
        string picture
        list roles "ROLE_MENTEE | ROLE_MENTOR | ROLE_ADMIN"
        string status "ACTIVE | SUSPENDED"
        datetime createdAt
        datetime updatedAt
    }

    FCM_TOKENS {
        string id PK "ObjectId"
        string userId FK "Ref para credenciais.id"
        string token "Token FCM do dispositivo"
        string deviceId
        datetime updatedAt
    }

    CREDENCIAIS ||--o{ FCM_TOKENS : "possui"
```

---

## 5. Funcionalidades Implementadas e Endpoints

### Resumo dos Endpoints

#### Autenticação (`/auth/**`)
| Método | Rota | Acesso | Descrição |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Público | Cria conta de usuário a partir do `idToken` do Firebase |
| `POST` | `/api/v1/auth/login` | Público | Valida `idToken` do Firebase e emite `accessToken` + `refreshToken` |
| `POST` | `/api/v1/auth/refresh` | Público | Rotaciona o `refreshToken` e emite novo par de tokens |
| `POST` | `/api/v1/auth/recover-password` | Público | Solicita recuperação de senha (resposta genérica anti-enumeração) |
| `GET` | `/api/v1/auth/health` | Público | Health check do serviço |

#### Usuários, Papéis e FCM (`/users/**`)
| Método | Rota | Acesso | Consumidores |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/users/me` | Autenticado | Apps Mobile |
| `PUT` | `/api/v1/users/me/fcm-token` | Autenticado | Apps Mobile |
| `GET` | `/api/v1/users/{id}/fcm-tokens` | Autenticado | Serviços internos |
| `GET` | `/api/v1/users` | `ADMIN` | App Administrador |
| `GET` | `/api/v1/users/{id}` | `ADMIN` | App Administrador |
| `PUT` | `/api/v1/users/{id}/status` | `ADMIN` | App Administrador |
| `PUT` | `/api/v1/users/{idOrEmail}/add-role` | `ADMIN` | **`admin-service`** |

---

### Exemplos de Consumo (Endpoint por Endpoint)

#### 1. Health Check
`GET /api/v1/auth/health`

```bash
curl -X GET "http://localhost:8081/api/v1/auth/health"
```

**Resposta (`200 OK`):**
```json
{
  "status": "UP",
  "service": "uberhub-auth-service",
  "timestamp": "2026-12-03T17:30:00Z"
}
```

#### 2. Registrar Usuário
`POST /api/v1/auth/register`

```bash
curl -X POST "http://localhost:8081/api/v1/auth/register" \
  -H "Content-Type: application/json" \
  -d '{
    "idToken": "<FIREBASE_ID_TOKEN>"
  }'
```

**Resposta (`201 Created`):**
```json
{
  "userId": "673b8f9a1234567890abcdef"
}
```

#### 3. Login (Trocar Firebase ID Token por JWT da Plataforma)
`POST /api/v1/auth/login`

```bash
curl -X POST "http://localhost:8081/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{
    "idToken": "<FIREBASE_ID_TOKEN>"
  }'
```

**Resposta (`200 OK`, header `Cache-Control: no-store`):**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "refreshToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

#### 4. Renovar Tokens (Refresh)
`POST /api/v1/auth/refresh`

```bash
curl -X POST "http://localhost:8081/api/v1/auth/refresh" \
  -H "Content-Type: application/json" \
  -d '{
    "refreshToken": "<REFRESH_TOKEN>"
  }'
```

**Resposta (`200 OK`, header `Cache-Control: no-store`):**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "refreshToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

#### 5. Recuperar Senha
`POST /api/v1/auth/recover-password`

```bash
curl -X POST "http://localhost:8081/api/v1/auth/recover-password" \
  -H "Content-Type: application/json" \
  -d '{
    "email": "usuario@estudante.iftm.edu.br"
  }'
```

**Resposta (`200 OK`):**
```json
{
  "message": "Se houver uma conta elegível, enviaremos as instruções de recuperação."
}
```

#### 6. Dados do Usuário Logado
`GET /api/v1/users/me`

```bash
curl -X GET "http://localhost:8081/api/v1/users/me" \
  -H "Authorization: Bearer <ACCESS_TOKEN>"
```

**Resposta (`200 OK`):**
```json
{
  "id": "673b8f9a1234567890abcdef",
  "firebaseUid": "firebase-uid-123",
  "name": "Arthur Santana",
  "email": "arthur@estudante.iftm.edu.br",
  "picture": "https://example.com/avatar.png",
  "role": ["ROLE_MENTEE", "ROLE_MENTOR"],
  "status": "ACTIVE",
  "createdAt": "2026-12-03T14:00:00Z"
}
```

#### 7. Registrar / Atualizar Token FCM (Push Notifications)
`PUT /api/v1/users/me/fcm-token`

Aceita `"token"` ou `"fcmToken"` no JSON.

```bash
curl -X PUT "http://localhost:8081/api/v1/users/me/fcm-token" \
  -H "Authorization: Bearer <ACCESS_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "token": "fcm-device-token-xyz",
    "deviceId": "android-pixel-8"
  }'
```

**Resposta (`200 OK`):**
```json
{
  "id": "673b94001234567890abcdef",
  "userId": "673b8f9a1234567890abcdef",
  "token": "fcm-device-token-xyz",
  "deviceId": "android-pixel-8",
  "updatedAt": "2026-12-03T17:30:00Z"
}
```

#### 8. Listar Tokens FCM de um Usuário
`GET /api/v1/users/{id}/fcm-tokens`

```bash
curl -X GET "http://localhost:8081/api/v1/users/673b8f9a1234567890abcdef/fcm-tokens" \
  -H "Authorization: Bearer <ACCESS_TOKEN>"
```

**Resposta (`200 OK`):**
```json
[
  {
    "id": "673b94001234567890abcdef",
    "userId": "673b8f9a1234567890abcdef",
    "token": "fcm-device-token-xyz",
    "deviceId": "android-pixel-8",
    "updatedAt": "2026-12-03T17:30:00Z"
  }
]
```

#### 9. Listar Todos os Usuários (Admin)
`GET /api/v1/users`

```bash
curl -X GET "http://localhost:8081/api/v1/users" \
  -H "Authorization: Bearer <JWT_ADMIN>"
```

**Resposta (`200 OK`):** Lista JSON de objetos de usuário (mesmo formato de `GET /api/v1/users/me`).

#### 10. Buscar Usuário por ID (Admin)
`GET /api/v1/users/{id}`

```bash
curl -X GET "http://localhost:8081/api/v1/users/673b8f9a1234567890abcdef" \
  -H "Authorization: Bearer <JWT_ADMIN>"
```

**Resposta (`200 OK`):** Objeto de usuário (mesmo formato de `GET /api/v1/users/me`).

#### 11. Alterar Status do Usuário (Admin)
`PUT /api/v1/users/{id}/status`

Valores aceitos em `status`: `"ACTIVE"` ou `"SUSPENDED"`.

```bash
curl -X PUT "http://localhost:8081/api/v1/users/673b8f9a1234567890abcdef/status" \
  -H "Authorization: Bearer <JWT_ADMIN>" \
  -H "Content-Type: application/json" \
  -d '{
    "status": "SUSPENDED"
  }'
```

**Resposta (`200 OK`):** Objeto do usuário atualizado com `"status": "SUSPENDED"`.

#### 12. Adicionar Papel ao Usuário *(usado pelo `admin-service`)*
`PUT /api/v1/users/{idOrEmail}/add-role`

Adiciona o papel sem remover os papéis existentes. Aceita `{idOrEmail}` como ID do usuário ou e-mail, e `role` como `"MENTOR"` ou `"ROLE_MENTOR"` (também `"MENTEE"` / `"ADMIN"`).

```bash
curl -X PUT "http://localhost:8081/api/v1/users/673b8f9a1234567890abcdef/add-role" \
  -H "Authorization: Bearer <JWT_ADMIN>" \
  -H "Content-Type: application/json" \
  -d '{
    "role": "ROLE_MENTOR"
  }'
```

**Resposta (`200 OK`):**
```json
{
  "id": "673b8f9a1234567890abcdef",
  "firebaseUid": "firebase-uid-123",
  "name": "Arthur Santana",
  "email": "arthur@estudante.iftm.edu.br",
  "role": ["ROLE_MENTEE", "ROLE_MENTOR"],
  "status": "ACTIVE",
  "createdAt": "2026-12-03T14:00:00Z"
}
```

---

## 6. Configuração e Execução

### Variáveis de Ambiente
| Variável | Obrigatória | Padrão local | Descrição |
| :--- | :---: | :--- | :--- |
| `PORT` | Não | `8081` | Porta HTTP do serviço |
| `SPRING_MONGODB_URI` (ou `MONGODB_URI`) | Sim (prod) | `mongodb://localhost:27017/uberhub_auth` | Connection string do MongoDB / Atlas |
| `JWT_SECRET` | Sim (prod) | *(dev default)* | Segredo HMAC-SHA256 (mínimo 32 caracteres), **deve ser idêntico em todos os microsserviços** |
| `FIREBASE_ENABLED` | Não | `false` | `true` habilita verificação real de ID Tokens via Firebase Admin SDK |
| `GOOGLE_APPLICATION_CREDENTIALS` | Só se `FIREBASE_ENABLED=true` | — | Caminho do arquivo JSON da conta de serviço do Firebase |

### Execução Local (JDK 21)
```powershell
# Modo completo (com MongoDB e JWT real)
.\mvnw.cmd spring-boot:run

# Modo demonstração local sem banco / sem Firebase (postman-mock)
.\mvnw.cmd -Plocal-mock spring-boot:run "-Dspring-boot.run.profiles=postman-mock"
```

### Execução com Docker
```powershell
docker build -t uberhub-auth-service .
docker run -p 8081:8081 `
  -e SPRING_MONGODB_URI="mongodb+srv://<usuario>:<senha>@<cluster>/uberhub_auth" `
  -e JWT_SECRET="<seu-segredo-minimo-32-caracteres>" `
  uberhub-auth-service
```
