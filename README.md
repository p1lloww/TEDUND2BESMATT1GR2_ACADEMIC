# SCEA — academic-service (Estrutura Acadêmica)

Parte da 2ª unidade do TED de Arquitetura de Software (UCSal, GR2): o SCEA (Sistema de Controle de Espaços
Acadêmicos) passa de monólito modular a microsserviços com composição por orquestração. Visão geral, portas e
os outros repositórios: [TEDUND2BESMATT1GR2_ORCHESTRATOR](https://github.com/p1lloww/TEDUND2BESMATT1GR2_ORCHESTRATOR).

Este serviço é o módulo **Estrutura Acadêmica** do monólito: instituições, pró-reitorias, centros acadêmicos,
cursos, turnos e docentes.

```
 gateway ──lb://academic-service──▶ academic-service :8081 ──▶ PostgreSQL próprio :5433 (scea_academic)
                                        │
                                        └─ registra-se no discovery :8761 como academic-service
```

## Rodar

Requer Java 21 e Docker. O [discovery](https://github.com/p1lloww/TEDUND2BESMATT1GR2_DISCOVERY) precisa estar no ar.

```bash
cp .env.example .env      # uma vez; SCEA_JWT_SECRET igual ao dos outros serviços
./mvnw spring-boot:run
```

O Spring Boot sobe o `compose.yaml` sozinho (PostgreSQL na porta 5433), aplica as migrations e registra o
serviço no Eureka. Ao parar a aplicação, o container do banco para junto; os dados ficam no volume `academic-db`.

| Endereço | O quê |
|---|---|
| http://localhost:8081/actuator/health | saúde (aberto, sem token) |
| http://localhost:8081/swagger-ui.html | Swagger (só em desenvolvimento) |
| `localhost:5433`, banco `scea_academic` | PostgreSQL do serviço (`DB_USER` / `DB_PASSWORD` do `.env`) |

Todas as outras rotas exigem o token do login (cabeçalho `Authorization: Bearer ...`), emitido pelo
identity-service.

## Como está montado

| Parte | Onde | De onde veio |
|---|---|---|
| Banco | `compose.yaml`, `src/main/resources/db/migration` | migrations da pasta `academic/` do monólito |
| Código comum | `br.edu.ucsal.as.scea.shared` | cópia do `shared/` do monólito, sem `mail` (D50) |
| Segurança | `shared/security/SecurityConfig`, `JwtConfig` | resource server: confere assinatura, expiração e emissor do JWT HS256 (D49) |
| Módulo | `br.edu.ucsal.as.scea.academic` | entra no EST-02, nos mesmos pacotes do monólito |

Sem CORS aqui: só o gateway conversa com o navegador.

## Testes

```bash
./mvnw test
```

Usam um PostgreSQL descartável (Testcontainers), por isso precisam do Docker. Conferem as tabelas criadas
pelo Flyway, o health e o resource server (sem token, token de outro segredo e token expirado recebem 401;
token válido passa), além dos testes do `shared/` herdados do monólito.

## Versões

Spring Boot 4.1.3, Spring Cloud 2025.1.5, Java 21, PostgreSQL 17.
