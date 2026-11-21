---
trigger: model_decision
description: "Modular monolith architecture, package design, domain boundaries and architectural decisions."
---

# OpsPilot AI — Architecture Standards

## 1. Architectural Approach

- Start with a modular monolith.
- Organize the application around business capabilities.
- Maintain clear boundaries between modules.
- Avoid premature microservices.
- Introduce architectural complexity only when justified.

## 2. Separation of Concerns

Maintain clear responsibilities:

- Controller: HTTP communication.
- Service: Business operations and orchestration.
- Repository: Data persistence.
- Entity: Database representation.
- DTO: Data transfer between application boundaries.
- Mapper: Object conversion.
- Configuration: Framework and application configuration.

Do not mix responsibilities unnecessarily.

## 3. Package Organization

- Use meaningful, lowercase package names.
- Organize code by business capability as the application grows.
- Avoid placing all classes in one package.
- Keep related classes together.
- Avoid excessively deep package structures.

## 4. Dependency Direction

- Controllers depend on services.
- Services coordinate business operations.
- Repositories handle persistence.
- Business logic must not depend on HTTP-specific implementation details.
- Avoid circular dependencies.

## 5. Domain Design

- Identify domain concepts before implementing features.
- Give business entities meaningful responsibilities.
- Protect important business invariants.
- Avoid unnecessary abstractions.
- Keep business rules explicit and testable.

## 6. Database Architecture

- Design relationships deliberately.
- Use appropriate primary and foreign keys.
- Avoid unnecessary bidirectional relationships.
- Consider indexes for frequently queried fields.
- Avoid exposing persistence entities directly through APIs.
- Use transactions where business consistency requires them.

## 7. API Architecture

- Keep API contracts consistent.
- Use request and response DTOs.
- Follow REST conventions.
- Apply validation at application boundaries.
- Support pagination for large collections.
- Maintain backward compatibility when changing established APIs.

## 8. Scalability

- Design for maintainability first.
- Identify performance bottlenecks before optimizing.
- Use caching only when justified.
- Consider asynchronous processing for suitable workloads.
- Introduce messaging and distributed components when business requirements justify them.

## 9. Architecture Decision Records

Document significant architectural decisions in:

docs/decisions/

Each decision record should include:
- Context.
- Problem.
- Options considered.
- Decision.
- Consequences.

Do not create unnecessary ADRs for trivial implementation choices.

## 10. Architecture Review

Before introducing a major architectural change:

1. Explain the problem.
2. Present possible approaches.
3. Explain trade-offs.
4. Identify affected modules.
5. Obtain developer approval.

Never redesign the architecture without justification.