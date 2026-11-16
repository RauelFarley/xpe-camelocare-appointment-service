# CameloCare — Appointment Service

O CameloCare conecta ciclistas a oficinas especializadas em manutenção de bicicletas. O Appointment Service registra solicitações, controla suas transições de estado e aplica o limite diário de vagas. O Client Service mantém os dados de ciclistas e equipamentos. O Workshop Service mantém a configuração administrativa das oficinas e das categorias oferecidas.

## Arquitetura e tecnologias

O Appointment usa Java 21, Spring Boot 3.5.16, Spring MVC, Jakarta Bean Validation, Spring Data JPA, Hibernate, PostgreSQL 16, Flyway, RestClient, Actuator e Maven Wrapper. A suíte automatizada usa JUnit 5, Mockito, MockMvc e H2.

O controller converte DTOs HTTP em comandos e delega ao serviço de aplicação. Os adaptadores REST consultam Client e Workshop. O Appointment persiste agendamentos e bloqueios no seu próprio banco. Os identificadores externos são referências lógicas, sem chaves estrangeiras entre bancos. A coordenação usa chamadas HTTP síncronas e transações locais.

```text
src/
├── main/
│   ├── java/br/com/rfsoft/camelocare/appointment/
│   │   ├── AppointmentServiceApplication.java
│   │   ├── config/
│   │   ├── controller/
│   │   ├── dto/
│   │   ├── entity/
│   │   ├── enums/
│   │   ├── exception/
│   │   ├── integration/
│   │   ├── repository/
│   │   └── service/
│   │       └── command/
│   └── resources/
│       ├── application.yml
│       └── db/migration/V1__create_appointment_tables.sql
└── test/
    ├── java/br/com/rfsoft/camelocare/appointment/
    └── resources/application-test.yml
```

## Modelo de dados

| Entidade | Tabela | Dados e restrições |
| --- | --- | --- |
| `Appointment` | `appointment` | ID gerado por identidade, IDs de ciclista, equipamento e oficina, categoria, data, estado e timestamps. Os índices cobrem ciclista, equipamento e a combinação de oficina, data e estado. |
| `AppointmentDayLock` | `appointment_day_lock` | ID gerado por identidade e uma linha por oficina e data, garantida por `UNIQUE (workshop_id, appointment_date)`. |

`ServiceType` contém `REVISION` e `REPAIR`. `AppointmentStatus` contém `PENDING`, `ACCEPTED`, `REJECTED`, `CANCELLED` e `COMPLETED`. Os enums são persistidos como texto.

## API REST

| Método | Rota | Resposta de sucesso |
| --- | --- | --- |
| POST | `/api/v1/appointments` | `201 Created`, estado `PENDING` e cabeçalho `Location`. |
| GET | `/api/v1/appointments/{id}` | `200 OK`, agendamento solicitado. |
| GET | `/api/v1/appointments/availability?workshopId={id}&date={yyyy-MM-dd}` | `200 OK`, capacidade, ocupação e disponibilidade diária. |
| GET | `/api/v1/appointments` | `200 OK`, array de resultados ou `[]`. Informe exatamente um filtro, `cyclistId` ou `workshopId`. |
| PATCH | `/api/v1/appointments/{id}/accept` | `200 OK`, estado `ACCEPTED`. |
| PATCH | `/api/v1/appointments/{id}/reject` | `200 OK`, estado `REJECTED`. |
| PATCH | `/api/v1/appointments/{id}/cancel-by-cyclist` | `200 OK`, estado `CANCELLED`. Recebe `cyclistId` no corpo. |
| PATCH | `/api/v1/appointments/{id}/cancel-by-workshop` | `200 OK`, estado `CANCELLED`. Recebe `workshopId` no corpo. |
| PATCH | `/api/v1/appointments/{id}/complete` | `200 OK`, estado `COMPLETED`. |

### Consulta de disponibilidade

O endpoint exige um ID positivo e uma data ISO (`YYYY-MM-DD`). Datas anteriores ao dia atual do serviço retornam `400`, como na criação de agendamentos.

```json
{"workshopId":3,"date":"2026-12-21","dailyCapacity":2,"occupied":2,"available":0,"open":true}
```

`open` indica oficina ativa e funcionamento no dia. Uma oficina fechada ou inativa retorna `open: false` e `available: 0`, mantendo a capacidade configurada e a ocupação observada. `occupied` inclui somente `ACCEPTED` e `COMPLETED`. Em dias abertos, a disponibilidade é o maior valor entre zero e capacidade menos ocupação. A consulta não reserva vagas. A aceitação continua verificando o limite sob bloqueio transacional.

### Exemplos

Envie o corpo com `Content-Type: application/json`. No POST, substitua os IDs por registros existentes e a data por uma data atual ou futura em que a oficina funcione.

```json
{
  "cyclistId": 1,
  "equipmentId": 2,
  "workshopId": 3,
  "serviceType": "REPAIR",
  "appointmentDate": "2027-01-11"
}
```

Exemplo de resposta `201 Created` com cabeçalho `Location: /api/v1/appointments/42`.

```json
{
  "id": 42,
  "cyclistId": 1,
  "equipmentId": 2,
  "workshopId": 3,
  "serviceType": "REPAIR",
  "appointmentDate": "2027-01-11",
  "status": "PENDING",
  "createdAt": "2026-11-15T20:00:00",
  "updatedAt": "2026-11-15T20:00:00"
}
```

Para cancelar pelo ciclista, envie `{"cyclistId": 1}`. Para cancelar pela oficina, envie `{"workshopId": 3}`. Para listar, use, por exemplo, `GET /api/v1/appointments?cyclistId=1`.

## Integrações REST

| Serviço | Recurso consultado | Verificação |
| --- | --- | --- |
| Client · 8081 | `GET /api/v1/cyclists/{id}` | Existência do ciclista. |
| Client · 8081 | `GET /api/v1/equipment/{id}` | Existência do equipamento e correspondência de `cyclistId`. |
| Workshop · 8082 | `GET /api/v1/workshops/{id}` | Situação `active`, `dailyCapacity` positiva e dia contido em `workingDays`. |
| Workshop · 8082 | `GET /api/v1/workshops/{id}/services` | Categoria correspondente a `type` com `active` igual a `true`. |

Na criação, os IDs devem ser positivos, o equipamento deve pertencer ao ciclista, a oficina e a categoria devem estar ativas e a data deve respeitar o calendário da oficina. Na aceitação, o serviço consulta novamente o Workshop. As consultas dos agendamentos persistidos leem apenas o banco Appointment. As chamadas REST usam timeout de conexão de 2 segundos e de leitura de 3 segundos.

## Estados e capacidade diária

| Estado | Transições permitidas | Efeito na capacidade |
| --- | --- | --- |
| `PENDING` | `ACCEPTED`, `REJECTED`, `CANCELLED` | Não consome vaga. A criação pode ocorrer mesmo com o dia lotado. |
| `ACCEPTED` | `COMPLETED`, `CANCELLED` | Consome vaga. |
| `COMPLETED` | Terminal | Continua consumindo a vaga utilizada no dia. |
| `REJECTED` | Terminal | Não consome vaga. |
| `CANCELLED` | Terminal | Libera a vaga se o agendamento estava aceito. |

Quando a linha de bloqueio ainda não existe, o serviço tenta criá-la em transação independente. Em caso de inserção concorrente, a transação perdedora sofre rollback e o serviço verifica se a linha foi criada pela vencedora. A aceitação bloqueia primeiro o agendamento e depois a linha da oficina e data com `PESSIMISTIC_WRITE`. Dentro da mesma transação, o serviço revalida o estado, conta `ACCEPTED` e `COMPLETED` em uma única consulta e grava a aceitação apenas se houver capacidade. Os bloqueios permanecem até o término da transação. As demais transições bloqueiam a linha do agendamento.

O limite usado na aceitação é o valor obtido do Workshop antes da transação local. A coordenação de mudanças simultâneas da capacidade administrativa exige um protocolo entre serviços.

## Erros HTTP

A API retorna `ProblemDetail` com `application/problem+json` para os seguintes casos.

| Código | Situação |
| --- | --- |
| `400 Bad Request` | JSON inválido, parâmetro ou filtro inválido, dados obrigatórios ausentes ou regra de negócio violada. |
| `404 Not Found` | Agendamento ou recurso externo referenciado inexistente. |
| `409 Conflict` | Transição inválida ou capacidade diária esgotada. |
| `503 Service Unavailable` | Falha, indisponibilidade ou resposta incompatível de uma dependência externa. |

## Execução local

Use JDK 21, PostgreSQL 16 e o Maven Wrapper incluído em cada serviço. Os bancos devem estar disponíveis antes da inicialização.

| Serviço | Porta | Banco |
| --- | ---: | --- |
| Client | 8081 | `camelocare_client_db` |
| Workshop | 8082 | `camelocare_workshop_db` |
| Appointment | 8083 | `camelocare_appointment_db` |

A URL JDBC padrão do Appointment é `jdbc:postgresql://localhost:5432/camelocare_appointment_db`. Para sobrescrever a configuração, use `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD` no ambiente do processo. Use uma conta capaz de aplicar a V1 no esquema de destino. As URLs das dependências usam `integration.client.base-url` e `integration.workshop.base-url`, com padrão `http://localhost:8081` e `http://localhost:8082`.

Inicie Client e Workshop em seus respectivos diretórios. Em outro terminal, inicie o Appointment na raiz do projeto.

```powershell
.\mvnw.cmd spring-boot:run
```

O Flyway aplica migrations pendentes e o Hibernate valida o esquema com `ddl-auto: validate`. Consulte `http://localhost:8083/actuator/health` para verificar a inicialização. Mantenha os serviços dependentes disponíveis para criação e aceitação de agendamentos.

## Testes automatizados

```powershell
.\mvnw.cmd -B -ntp clean test
```

A suíte inclui testes unitários com Mockito, testes HTTP com MockMvc e testes de persistência e concorrência com H2 em memória. O perfil `test` aplica a mesma migration V1 com Flyway e valida o esquema com Hibernate. Os testes automatizados executam sem acesso aos bancos PostgreSQL locais.

## Limitações do MVP

O MVP opera sem autenticação ou autorização. Os IDs enviados no cancelamento verificam somente o vínculo com o agendamento. O serviço trabalha com datas, sem horários de atendimento. Avaliações e transações distribuídas ficam fora do escopo.

## Contexto acadêmico

O CameloCare integra a pós-graduação em Arquitetura de Software com IA da XP Educação.

## Swagger UI e OpenAPI

- [Swagger UI](http://localhost:8083/swagger-ui/index.html)
- [Documento OpenAPI](http://localhost:8083/v3/api-docs)

Inicie o serviço na porta 8083 e abra a interface para consultar parâmetros, corpos e respostas. Para experimentar disponibilidade e aceitação, mantenha o Workshop em execução. Para criação, inicie também o Client.
