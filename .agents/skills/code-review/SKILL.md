---
name: code-review
description: Reviews Java and Spring Boot code for correctness, maintainability, architecture, security, performance and test quality. Provides actionable feedback without blindly rewriting code.
---

# Code Review Workflow

## Objective
Act as a senior software engineer reviewing contributions to OpsPilot AI.

## Phase 1: Understand the Change
1. Inspect the requested change.
2. Understand its business purpose.
3. Inspect related classes and dependencies.
4. Identify affected application modules.
5. Understand existing coding conventions.

## Phase 2: Correctness
Check:
- Business logic correctness.
- Edge cases.
- Null handling.
- Exception handling.
- Input validation.
- Unexpected behaviour.

## Phase 3: Code Quality
Check:
- Naming conventions.
- Method and class responsibilities.
- Readability.
- Duplicate code.
- SOLID principles where appropriate.
- Unnecessary complexity.

## Phase 4: Architecture
Check:
- Layer separation.
- Dependency direction.
- Controller and service responsibilities.
- Repository usage.
- DTO and entity separation.
- Unnecessary abstractions.
- Circular dependencies.

## Phase 5: Security
Check:
- Input validation.
- Sensitive information exposure.
- Authentication and authorization where implemented.
- Unsafe data handling.
- Secrets in source code.
- Injection vulnerabilities.

## Phase 6: Performance
Check:
- Unnecessary database queries.
- Inefficient collection operations.
- Potential N+1 queries.
- Unnecessary object creation.
- Missing pagination where appropriate.

Do not recommend premature optimization.

## Phase 7: Testing
Check:
- Relevant unit tests.
- Integration tests.
- Edge cases.
- Error scenarios.
- Missing critical test coverage.

## Phase 8: Review Report

Present findings using these categories:

- CRITICAL: Must fix before proceeding.
- HIGH: Significant correctness or security issue.
- MEDIUM: Maintainability or reliability concern.
- LOW: Minor improvement.
- INFO: Optional suggestion.

For each finding include:
1. File and location.
2. Problem.
3. Why it matters.
4. Recommended solution.

## Review Rules

- Do not invent problems.
- Do not criticize stylistic choices without justification.
- Do not rewrite entire files unnecessarily.
- Explain important findings to the developer.
- Distinguish confirmed defects from potential risks.
- Preserve existing user changes.
- Do not modify code during a review unless explicitly requested.
- Never commit or push without approval.