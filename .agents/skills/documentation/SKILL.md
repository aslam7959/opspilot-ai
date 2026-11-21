---
name: documentation
description: Creates and maintains professional technical documentation, API references, architecture diagrams, ADRs, setup guides and project documentation.
---

# Documentation Engineering Workflow

## Objective

Maintain clear, accurate and useful technical documentation throughout OpsPilot AI development.

## Phase 1: Understand the Change

1. Identify what functionality or architecture has changed.
2. Inspect the actual implementation.
3. Identify affected modules and components.
4. Determine which documentation needs updating.
5. Avoid documenting assumptions as facts.

## Phase 2: README Documentation

Maintain a professional project README containing:

- Project overview.
- Problem statement.
- Key features.
- Technology stack.
- Architecture overview.
- Prerequisites.
- Setup instructions.
- Application execution instructions.
- Testing instructions.
- API documentation references.
- Contribution guidelines.

Keep instructions consistent with the actual project.

## Phase 3: Architecture Documentation

Document:

- System context.
- Major application components.
- Module responsibilities.
- Component interactions.
- Important data flows.
- Technology choices.
- Architectural constraints.

Use diagrams where they improve understanding.

## Phase 4: Architecture Decision Records

Store significant architectural decisions in:

docs/decisions/

Each ADR should include:

1. Title and status.
2. Context.
3. Problem.
4. Options considered.
5. Decision.
6. Consequences.

Document significant decisions without creating unnecessary ADRs.

## Phase 5: API Documentation

For each important API, document:

- Endpoint.
- HTTP method.
- Purpose.
- Request parameters.
- Request body.
- Response structure.
- HTTP status codes.
- Validation rules.
- Authentication requirements.
- Example requests and responses.

Keep API documentation synchronized with implementation.

## Phase 6: Code Documentation

- Use meaningful class and method names.
- Add comments when they explain non-obvious reasoning.
- Use JavaDoc for important public APIs where appropriate.
- Avoid comments that simply repeat the code.
- Document important configuration and operational requirements.

## Phase 7: Developer Setup Guide

Document:

- Required software.
- Java version.
- Maven Wrapper usage.
- Environment configuration.
- Database setup when introduced.
- Application startup.
- Test execution.
- Common troubleshooting steps.

Never include actual credentials or secrets.

## Phase 8: Documentation Quality Review

Check:

- Technical accuracy.
- Consistency with implementation.
- Clear language.
- Correct commands.
- Valid paths and references.
- Updated diagrams.
- Missing setup instructions.

Never invent implemented features.

Clearly distinguish implemented functionality from planned functionality.

## Phase 9: Maintenance

Whenever a significant feature or architecture change is completed:

1. Identify affected documentation.
2. Update relevant sections.
3. Review consistency.
4. Verify commands and examples when practical.
5. Report documentation changes.

## Developer Learning

Explain why documentation is necessary.

Help the developer understand how professional engineering teams maintain technical knowledge and architectural decisions.

Do not generate excessive documentation that provides little practical value.