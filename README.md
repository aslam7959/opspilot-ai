# OpsPilot AI

## Project Overview

OpsPilot AI is an AI-native enterprise incident management and Site Reliability Engineering (SRE) platform built with Java 17 and Spring Boot 4.2.0.

Its long-term objective is to help engineering teams detect, investigate, understand, and respond to production incidents through AI-assisted investigation, operational knowledge retrieval, and human-approved automation.

> **Project Status:** **Incident Management Foundation Implemented.** Core incident CRUD, lifecycle state transitions, reopening, reassignment, append-only audit history, soft archival, optimistic locking, Flyway V1–V3 PostgreSQL migrations, stable `PageResponse<T>` pagination, and comprehensive automated tests (472 executions across 15 test suites) are implemented. Authentication/RBAC, AI investigation, RAG knowledge retrieval, and remediation automation remain planned for upcoming milestones.

---

## Problem Statement

Modern engineering teams frequently face high-pressure production incidents that are slow and error-prone to diagnose manually:

- **Application failures and HTTP 500 errors** caused by unhandled exceptions or broken integrations.
- **High latency and service degradation** that impact user experience and SLAs.
- **Database connection exhaustion** under traffic spikes, slow queries, or leaked connections.
- **Kafka lag and processing delays** in asynchronous and event-driven pipelines.
- **Deployment-related regressions** introduced by configuration or code changes.
- **Slow manual incident investigation**, where responders must piece together logs, metrics, runbooks, and prior incident context across disconnected tools.

---

## Implemented Capabilities (Incident Management Module)

- **Incident CRUD & Validation:** Create, retrieve, update, and soft-archive incidents with Jakarta Bean Validation aligned to database column lengths and consistent `ApiErrorResponse` handling.
- **Lifecycle Workflow & Transitions:** Controlled state machine (`REPORTED` -> `ACKNOWLEDGED` -> `INVESTIGATING` -> `IN_PROGRESS` -> `RESOLVED` -> `CLOSED`), approved reopening (`RESOLVED` -> `INVESTIGATING` with required reason), and assignment/reassignment with no-op duplicate protection and `CLOSED`-incident guards.
- **Append-Only Incident History:** Immutable `IncidentHistory` audit trail recording `CREATED`, `STATUS_CHANGED`, `REOPENED`, `REASSIGNED`, and `ARCHIVED` events with actor metadata (`HUMAN`, `AI_AGENT`, `SYSTEM`) and deterministic timeline ordering (`changedAt DESC, id DESC`).
- **Soft Archival:** Non-destructive archival (`archivedAt`) that excludes archived records from active views while preserving dedicated archived listing and audit history access.
- **Optimistic Locking:** Defense-in-depth concurrency control combining JPA `@Version` with explicit client `expectedVersion` validation across update, status transition, reopen, and reassignment APIs (returning HTTP `409 Conflict` on stale writes).
- **Dynamic Filtering, Deterministic Sorting & Stable Pagination:** Unified `GET /api/incidents` endpoint supporting combined `severity`, `status`, `assigneeName`, and wildcard-escaped case-insensitive `title` filtering, allowlisted sorting with `id` tie-breakers, and a framework-independent `PageResponse<T>` envelope.
- **Schema Versioning & Test Isolation:** Flyway migrations (`V1`–`V3`) for PostgreSQL with Hibernate `ddl-auto: validate` and `open-in-view: false`, paired with an isolated H2 `test` profile for reliable local and CI test execution.

## Planned Capabilities (Future Milestones)

- **Authentication & RBAC** (Spring Security / JWT, replacing client-supplied actor identity).
- **Service health monitoring** to surface degraded components and operational signals.
- **AI-assisted incident investigation** to correlate symptoms, narrow root causes, and summarize findings.
- **Runbook and documentation-based knowledge retrieval (RAG)** grounded in internal engineering documentation.
- **Suggested remediation actions** with explicit human-in-the-loop approval gates.
- **Post-incident reports** and OpenAPI/Swagger interactive documentation.

---

## Technology Stack

Only technologies currently confirmed in `pom.xml` and project configuration are listed below:

| Category | Technology |
| :--- | :--- |
| Language | Java 17 |
| Framework | Spring Boot 4.2.0 |
| Build Tool | Maven (via Maven Wrapper) |
| Web Layer | Spring Web MVC (`spring-boot-starter-webmvc`) |
| Validation | Jakarta Validation (`spring-boot-starter-validation`) |
| Persistence | Spring Data JPA / Hibernate (`spring-boot-starter-data-jpa`) |
| Production Database | PostgreSQL (`org.postgresql:postgresql`) |
| Schema Migrations | Flyway (`spring-boot-starter-flyway`, `flyway-database-postgresql`) |
| Test Database | H2 In-Memory (`com.h2database:h2`, `test` scope, PostgreSQL compatibility mode) |
| Configuration | YAML (`application.yaml`, `application-test.yaml`) |
| Developer Productivity | Lombok, Spring Boot DevTools (`runtime`, optional) |
| Testing | JUnit Jupiter, Mockito, Spring Boot Test (`webmvc-test`, `validation-test`, `data-jpa-test`) |
| CI | GitHub Actions (`.github/workflows/ci.yml`) |

*Note: Spring Security, OpenAPI/Springdoc, Docker, Redis, Kafka, and AI/LLM integrations are planned for future milestones and are not yet installed.*

---

## Architecture

OpsPilot AI follows a **Modular Monolith** architecture.

The application is built as a single deployable Spring Boot JAR with clearly separated business modules, strict layer responsibilities (`Controller` -> `Service` -> `Repository` -> `Entity`), DTO boundaries (`IncidentResponse`, `IncidentHistoryResponse`, `PageResponse<T>`, `ApiErrorResponse`), and explicit module boundaries.

---

## API Reference

Complete REST API documentation — including the `PageResponse<T>` contract, unified query parameters, archived listing, history pagination, deprecated legacy routes, and example success/error payloads — is maintained in:

- [docs/api/incident-api.md](docs/api/incident-api.md)

### Primary Endpoints

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `GET` | `/api/incidents` | Unified paginated, filtered, and sorted active incidents (`PageResponse<IncidentResponse>`) |
| `POST` | `/api/incidents` | Create an incident (initializes `REPORTED` and `CREATED` history) |
| `GET` | `/api/incidents/{id}` | Retrieve an active incident by ID |
| `PUT` | `/api/incidents/{id}` | Update incident details (requires `expectedVersion`) |
| `DELETE` | `/api/incidents/{id}` | Soft-archive an incident (records `ARCHIVED` history) |
| `GET` | `/api/incidents/archived` | Paginated archived incidents (`PageResponse<IncidentResponse>`) |
| `PATCH` | `/api/incidents/{id}/status` | Transition incident lifecycle status (requires `expectedVersion`) |
| `POST` | `/api/incidents/{id}/reopen` | Reopen a `RESOLVED` incident to `INVESTIGATING` (requires `expectedVersion` and `reason`) |
| `PATCH` | `/api/incidents/{id}/assignee` | Reassign incident owner (requires `expectedVersion`) |
| `GET` | `/api/incidents/{id}/history` | Paginated append-only incident history (`PageResponse<IncidentHistoryResponse>`) |

---

## Project Structure

```text
opspilot-ai/
├── .agents/
│   ├── agents/                     # Role-scoped custom AI agents
│   ├── rules/                      # Architecture, Java, Spring Boot, security, and testing rules
│   └── skills/                     # Reusable engineering workflow guides
├── .github/
│   └── workflows/
│       └── ci.yml                  # GitHub Actions CI (Java 17 + Maven Wrapper)
├── docs/
│   └── api/
│       └── incident-api.md         # Incident Management REST API contract
├── src/
│   ├── main/
│   │   ├── java/com/opspilot/ai/
│   │   │   ├── OpspilotAiApplication.java
│   │   │   ├── common/
│   │   │   │   ├── dto/            # Generic PageResponse<T>
│   │   │   │   └── exception/      # GlobalExceptionHandler, ApiErrorResponse, domain exceptions
│   │   │   └── incident/
│   │   │       ├── controller/     # IncidentController, IncidentWorkflowController
│   │   │       ├── dto/            # Request and response DTOs
│   │   │       ├── model/          # Incident, IncidentHistory, Severity, IncidentStatus, enums
│   │   │       ├── repository/     # IncidentRepository, IncidentHistoryRepository
│   │   │       ├── service/        # IncidentService, IncidentWorkflowService
│   │   │       └── specification/  # IncidentSpecification (JPA Criteria filtering)
│   │   └── resources/
│   │       ├── application.yaml
│   │       └── db/migration/       # Flyway V1–V3 SQL migrations
│   └── test/
│       ├── java/com/opspilot/ai/   # Unit, slice (@WebMvcTest, @DataJpaTest), and integration tests
│       └── resources/
│           └── application-test.yaml
├── AGENTS.md
├── README.md
├── mvnw
├── mvnw.cmd
└── pom.xml
```

---

## Getting Started

### Prerequisites

- **JDK 17** installed and configured on your `PATH` (`JAVA_HOME`)
- **Git**
- **Maven Wrapper** (included via `mvnw.cmd` and `mvnw`; no global Maven installation required)
- **PostgreSQL 18** (only required for running the application locally; automated tests run completely isolated on in-memory H2)

### Build and Test (Windows — No PostgreSQL Required)

Automated tests activate the `test` profile (`src/test/resources/application-test.yaml`) using in-memory H2 and do not require PostgreSQL or `DB_PASSWORD`:

```powershell
.\mvnw.cmd clean test
```

### Run the Application Locally (Windows)

Ensure PostgreSQL is running with database `opspilot_db` and set `DB_PASSWORD` in your shell environment (never commit credentials):

```powershell
$env:DB_PASSWORD = "<your-local-postgres-password>"
.\mvnw.cmd spring-boot:run
```

Flyway automatically applies pending migrations (`V1`–`V3`) on startup, and Hibernate validates the schema (`ddl-auto: validate`). The application listens by default at `http://localhost:8080`.

---

## Development Workflow

- **Stable branch:** `main`
- **Active integration branch:** `development`
- **Feature branches:** `feature/<scope>` branched off `development` and merged via reviewed Pull Requests with passing GitHub Actions CI.

---

## Testing

Execute the complete automated test suite using the Maven Wrapper:

```powershell
.\mvnw.cmd clean test
```

The test suite covers domain rules (`IncidentTest`), `PageResponse<T>` mapping (`PageResponseTest`), JPA Specifications (`IncidentSpecificationTest`), repository queries (`IncidentRepositoryTest`, `IncidentHistoryRepositoryTest`), unit and integration service logic including transactional rollbacks (`IncidentServiceTest`, `IncidentServiceIntegrationTest`, `IncidentServiceTransactionTest`, `IncidentWorkflowServiceTest`, `IncidentWorkflowServiceIntegrationTest`), web controller validation and error handling (`IncidentControllerTest`, `IncidentWorkflowControllerTest`, `GlobalExceptionHandlerTest`), and Spring Boot context loading (`OpspilotAiApplicationTests`, `IncidentServiceSpringTest`).

---

## AI-Native Engineering

This repository is structured for disciplined, human-owned AI-assisted software engineering:

- **`AGENTS.md`** — Project-wide engineering philosophy, technology constraints, architecture rules, teaching principles, and AI safety boundaries.
- **`.agents/rules/`** — Domain-specific engineering standards (`architecture.md`, `java-standards.md`, `spring-boot-standards.md`, `security-standards.md`, `testing-standards.md`).
- **`.agents/skills/`** — Reusable step-by-step development workflows (`feature-development`, `api-development`, `code-review`, `debugging`, `test-engineering`, `documentation`).
- **`.agents/agents/`** — Specialized custom subagents with role-scoped permissions (`software-architect`, `java-developer`, `code-reviewer`, `test-engineer`, `security-engineer`).

---

## Roadmap

| Phase | Milestone | Status |
| :--- | :--- | :--- |
| 1 | Project foundation, GitHub Actions CI, and engineering standards | Completed |
| 2 | Incident Management module (CRUD, workflow, history, archival, optimistic locking, Flyway V1–V3) | Completed |
| 3 | API hardening, exception handling, and `PageResponse<T>` pagination contract | Completed |
| 4 | Authentication, authorization (RBAC), and verified actor identity | Planned |
| 5 | OpenAPI / Swagger documentation and UTC timestamp standardization | Planned |
| 6 | AI-powered incident investigation and RAG knowledge retrieval | Planned |
| 7 | Human-approved remediation workflows and post-incident reporting | Planned |
