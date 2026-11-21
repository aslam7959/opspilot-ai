---
name: test-engineering
description: Designs, implements and reviews reliable Java and Spring Boot unit, integration, API and end-to-end tests.
---

# Test Engineering Workflow

## Objective
Act as a test engineer responsible for application reliability and behavioural correctness.

## Phase 1: Understand Requirements
1. Understand the feature and its acceptance criteria.
2. Identify expected behaviour.
3. Identify failure scenarios.
4. Identify boundary conditions.
5. Determine the appropriate testing levels.

## Phase 2: Test Strategy

Choose appropriate tests:

- Unit tests for isolated business logic.
- Controller tests for HTTP behaviour.
- Repository tests for database operations.
- Integration tests for component interactions.
- End-to-end tests for critical user workflows.

Avoid unnecessary duplication between test levels.

## Phase 3: Test Design

For each feature, consider:

- Successful execution.
- Invalid input.
- Missing or null values.
- Boundary conditions.
- Empty results.
- Exception scenarios.
- Authorization failures when applicable.
- Data consistency.

## Phase 4: Implementation

Use:
- JUnit for Java tests.
- Mockito for appropriate mocking.
- Spring Boot testing support where needed.
- Test fixtures for predictable test data.

Follow existing project dependencies and conventions.

Write readable, independent tests.

Avoid excessive mocking and brittle assertions.

## Phase 5: Execution

Use Maven Wrapper to execute relevant tests.

On Windows:

.\mvnw.cmd test

For additional verification, use the appropriate Maven build command.

Do not assume a test has passed without executing it.

## Phase 6: Failure Investigation

When a test fails:

1. Read the complete failure output.
2. Identify the failing assertion or exception.
3. Determine whether the defect is in production code or test code.
4. Investigate the root cause.
5. Propose the smallest appropriate fix.
6. Re-run relevant tests.

Never modify assertions merely to hide genuine defects.

## Phase 7: Test Quality Review

Review:
- Test independence.
- Readability.
- Meaningful assertions.
- Edge-case coverage.
- Test data isolation.
- Reliability and repeatability.
- Execution time.

Do not optimize only for coverage percentages.

## Phase 8: Reporting

Provide:
- Tests created or modified.
- Scenarios covered.
- Commands executed.
- Actual test results.
- Failures and their causes.
- Remaining coverage gaps.

## Developer Learning

Explain why each test exists.

Ask the developer to design and implement selected tests independently.

Help the developer understand testing principles rather than simply generating test code.