# OpsPilot AI

## Project Overview

OpsPilot AI is an AI-native enterprise incident management and Site Reliability Engineering (SRE) platform built with Java 17 and Spring Boot.

Its long-term objective is to help engineering teams detect, investigate, understand, and respond to production incidents through AI-assisted investigation, operational knowledge retrieval, and human-approved automation.

> **Project Status:** Early foundation stage. The repository currently contains the initial Spring Boot application bootstrap and AI-native engineering configuration; business modules and API endpoints are planned and not yet implemented.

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

## Project Objectives (Planned Capabilities)

The following capabilities represent the **planned** target feature set for OpsPilot AI and are **not yet implemented**:

- **Centralized incident management** to track incident lifecycle, severity, ownership, and status transitions.
- **Service health monitoring** to surface degraded components and operational signals.
- **AI-assisted incident investigation** to correlate symptoms, narrow root causes, and summarize findings.
- **Runbook and documentation-based knowledge retrieval (RAG)** grounded in internal engineering documentation.
- **Suggested remediation actions** tailored to the diagnosed incident context.
- **Human approval for sensitive operations** so high-impact actions remain under explicit engineer control.
- **Incident history and audit trails** to maintain accountability across human and AI-assisted actions.
- **Post-incident reports** to capture timelines, root causes, and follow-up actions.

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
| Configuration | YAML (`application.yaml`) + Spring Configuration Processor |
| Developer Productivity | Lombok, Spring Boot DevTools (`runtime`, optional) |
| Testing | JUnit / Spring Boot testing support (`spring-boot-starter-webmvc-test`, `spring-boot-starter-validation-test`) |

*Note: Persistence (such as PostgreSQL), containerization (Docker), caching (Redis), messaging (Kafka), Spring Security, and AI integrations are not currently configured or implemented in this repository.*

---

## Architecture

OpsPilot AI follows a **Modular Monolith** architecture.

The application is designed and developed initially as a single deployable Spring Boot JAR with clearly separated business modules, strict layer responsibilities (Controller, Service, Repository, DTO, Entity), and explicit module boundaries.

This approach avoids premature microservices complexity while preserving clean domain separation so modules remain maintainable, testable, and independently evolvable if distributed scaling is ever justified in the future.

---

## Planned Modules

The following business modules are **proposed** for future development and have not yet been created in the codebase:

- **Incident Management** — Core incident intake, lifecycle state management, severity classification, and ownership tracking.
- **Service Monitoring** — Service registry metadata and operational health status tracking.
- **AI Investigation** — Structured incident analysis and root-cause hypothesis generation.
- **Knowledge Base** — Storage and retrieval of runbooks, architecture docs, and operational playbooks.
- **Remediation Management** — Proposed remediation workflows with explicit human-in-the-loop approval gates.
- **Audit and Reporting** — Action audit trails, incident timelines, and post-incident review summaries.

---

## Project Structure

Only directories and files currently present in the repository are shown below:

```text
opspilot-ai/
├── .agents/
│   ├── agents/
│   │   ├── code-reviewer/agent.md
│   │   ├── java-developer/agent.md
│   │   ├── security-engineer/agent.md
│   │   ├── software-architect/agent.md
│   │   └── test-engineer/agent.md
│   ├── rules/
│   │   ├── architecture.md
│   │   ├── java-standards.md
│   │   ├── security-standards.md
│   │   ├── spring-boot-standards.md
│   │   └── testing-standards.md
│   └── skills/
│       ├── api-development/SKILL.md
│       ├── code-review/SKILL.md
│       ├── debugging/SKILL.md
│       ├── documentation/SKILL.md
│       ├── feature-development/SKILL.md
│       └── test-engineering/SKILL.md
├── .mvn/
│   └── wrapper/
│       └── maven-wrapper.properties
├── src/
│   ├── main/
│   │   ├── java/com/opspilot/ai/
│   │   │   └── OpspilotAiApplication.java
│   │   └── resources/
│   │       ├── static/
│   │       ├── templates/
│   │       └── application.yaml
│   └── test/
│       └── java/com/opspilot/ai/
│           └── OpspilotAiApplicationTests.java
├── AGENTS.md
├── HELP.md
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
- **Maven Wrapper** (included in this repository via `mvnw.cmd` and `mvnw`; no global Maven installation is required)

### Build and Test (Windows)

```powershell
./mvnw.cmd clean test
```

### Run the Application (Windows)

```powershell
./mvnw.cmd spring-boot:run
```

Once started, the application listens by default at:

```text
http://localhost:8080
```

---

## Development Workflow

- **Stable branch:** `main`
- **Active development branch:** `development`

All work follows an incremental, quality-gated workflow:

1. Understand requirements and architectural impact before coding.
2. Implement changes in small, reviewable steps on the `development` branch (or controlled feature branches off `development`).
3. Run automated tests with the Maven Wrapper and verify actual results.
4. Review changes for correctness, architecture, security, and maintainability.
5. Commit with clear, meaningful commit messages only after verification and review.

---

## Testing

Automated tests are executed using the Maven Wrapper:

```powershell
./mvnw.cmd clean test
```

**Current Test Coverage:** At this foundation stage, the test suite consists solely of the Spring Boot application context smoke test (`OpspilotAiApplicationTests#contextLoads()`). Unit tests, controller tests, repository tests, and integration tests will be added incrementally as modules and endpoints are implemented.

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
| 1 | Project foundation and engineering standards | Completed / In Progress |
| 2 | API conventions and error handling | Planned |
| 3 | Incident management module | Planned |
| 4 | Persistence and database integration | Planned |
| 5 | AI-powered investigation | Planned |
| 6 | Knowledge retrieval and RAG | Planned |
| 7 | Controlled remediation workflows | Planned |
| 8 | Monitoring, testing, and deployment | Planned |
