# SCEA — academic-service (Estrutura Acadêmica)

Parte da 2ª unidade do TED de Arquitetura de Software (UCSal, GR2): o SCEA (Sistema de Controle de Espaços
Acadêmicos) passa de monólito modular a microsserviços com composição por orquestração. Visão geral, portas e
os outros repositórios: [TEDUND2BESMATT1GR2_ORCHESTRATOR](https://github.com/p1lloww/TEDUND2BESMATT1GR2_ORCHESTRATOR).

> **Subir o sistema inteiro** (os 8 projetos, a infraestrutura e o front, com um comando): veja o
> [guia de execução](https://github.com/p1lloww/TEDUND2BESMATT1GR2_ORCHESTRATOR/blob/main/docs/GUIA_EXECUCAO.md).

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
| Módulo | `br.edu.ucsal.as.scea.academic` | pacote `academic/` do monólito sem mudança de regra (EST-02) |
| Contas e espaços | `identity/api` (contrato, só leituras) e `academic/client` | `HttpAccountsApi` e `HttpCenterSpacesQuery` (`@HttpExchange` via Eureka, token repassado): o id da conta de cada docente, o emissor dos relatórios e se o CA tem espaços ativos (EST-04) |

Sem CORS aqui: só o gateway conversa com o navegador.

**Auditoria (EST-06):** cada operação grava o evento de auditoria na tabela `audit_outbox` **na mesma transação**
(D08), e uma tarefa a cada 2 s publica na exchange `scea.audit` do RabbitMQ (compose do ORCHESTRATOR), marcando como
enviado só quando o RabbitMQ confirma. Com o RabbitMQ fora, a operação funciona normalmente e o evento espera na
tabela até ele voltar. O código fica em `shared/audit/outbox`, igual em todos os serviços.

Cadastrar, editar e inativar docente são **sagas do orquestrador** (mexem também na conta, no identity): o
gateway manda essas rotas a ele, e ele chama as rotas internas daqui (`/internal/professors`), cada passo com a
sua compensação (EST-05):

| Passo | Compensação (se a conta falhar) |
|---|---|
| `POST /internal/professors` (docente sem conta) | `DELETE /internal/professors/{id}` |
| `PUT /internal/professors/{id}` (devolve o e-mail anterior) | o mesmo `PUT` com os dados de antes |
| `PATCH /internal/professors/{id}/deactivate` | `PATCH /internal/professors/{id}/reactivate` |

O academic lê do identity-service o id da conta de cada docente e o e-mail de quem emite os relatórios, e pergunta ao
spaces-service se o CA tem espaços ativos antes de inativá-lo (D28). Se um desses serviços não responde, a operação
recebe **503** com o nome do serviço, nunca um palpite.

O spaces-service e o requests-service leem daqui a `AcademicApi`, uma rota por método (EST-03). Levam o token do
usuário em nome de quem a operação roda, de qualquer perfil (D54). Resultado vazio é **200 com o campo nulo**, não
404, como no identity:

| Rota | Resposta | Método da `AcademicApi` |
|---|---|---|
| `GET /internal/centers/{centerId}/institution` | `{institutionId}` (nulo se o CA não existe) | `findCenterInstitutionId` (RN030, D26) |
| `GET /internal/centers/{centerId}/active` | `{active}` | `isCenterActive` (RN008, RN013) |
| `GET /internal/accounts/{accountId}/center` | `{centerId}` (nulo sem docente ativo) | `findActiveAccountCenterId` (RN015) |
| `GET /internal/accounts/{accountId}/professor` | `{professor: ProfessorSummary}` (nulo sem docente ativo) | `findActiveAccountProfessor` (RN030, RF039) |
| `POST /internal/professors/summaries` `{professorIds: [uuid]}` (até 200) | `{professors: {id: ProfessorSummary}}` (id desconhecido fica de fora) | `findProfessors` (RF030, RF042) |

`ProfessorSummary` = `{professorId, fullName, centerId, centerName, institutionId}`, o record de `academic/api`.
As duas rotas de conta perguntam ao identity qual é o docente da conta: sem o identity, **503**.

## Testes

```bash
./mvnw test
```

Usam um PostgreSQL descartável (Testcontainers), por isso precisam do Docker. Conferem as tabelas criadas
pelo Flyway, o health e o resource server (sem token, token de outro segredo e token expirado recebem 401;
perfil sem ADMIN recebe 403), os testes do módulo e do `shared/` herdados do monólito e o 503 dos clientes
pendentes sem deixar o docente pela metade.

## Versões

Spring Boot 4.1.3, Spring Cloud 2025.1.5, Java 21, PostgreSQL 17.
