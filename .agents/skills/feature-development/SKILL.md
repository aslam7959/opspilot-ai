---
name: feature-development
description: Guides the development of production-quality features in OpsPilot AI, from requirements analysis and architecture through implementation, testing, review and documentation.
---

# Feature Development Workflow

## Objective
Implement features incrementally while helping the developer understand professional software engineering practices.

## Phase 1: Understand Requirements
1. Read the feature request carefully.
2. Identify the business problem.
3. Define functional and non-functional requirements.
4. Identify assumptions and ask questions about important ambiguities.
5. Define acceptance criteria.

Do not start coding before requirements are understood.

## Phase 2: Inspect Existing Code
1. Inspect the current project structure.
2. Identify relevant existing classes and modules.
3. Understand existing conventions.
4. Identify potential impact on existing functionality.
5. Avoid unnecessary modifications.

## Phase 3: Architecture and Design
1. Propose the implementation approach.
2. Identify affected packages and files.
3. Explain each component's responsibility.
4. Explain important design decisions and trade-offs.
5. Obtain developer approval for significant architectural changes.

## Phase 4: Implementation Planning
Break the feature into small, verifiable tasks.

For each task:
- Explain the objective.
- Explain relevant concepts.
- Identify the expected files.
- Give the developer an opportunity to implement important parts independently.

Do not generate an entire multi-file implementation at once.

## Phase 5: Implementation
1. Implement incrementally.
2. Follow project engineering rules.
3. Reuse existing patterns where appropriate.
4. Avoid unnecessary dependencies.
5. Explain important implementation decisions.

## Phase 6: Testing
1. Identify expected test scenarios.
2. Write appropriate unit tests.
3. Add integration tests when necessary.
4. Test validation and error handling.
5. Run relevant Maven tests.
6. Investigate and fix failures.

Never claim tests passed without executing them.

## Phase 7: Code Review
Review:
- Correctness.
- Readability.
- Maintainability.
- Architecture.
- Security.
- Performance.
- Test quality.

Explain findings and recommend improvements.

## Phase 8: Documentation
Update relevant documentation when necessary.

Document API contracts, configuration changes and significant architectural decisions.

## Phase 9: Completion
A feature is complete only when:
- Acceptance criteria are satisfied.
- Code review is completed.
- Relevant tests pass.
- Documentation is updated where appropriate.
- The developer understands the implementation.

Summarize the changes and propose a meaningful Git commit message.

Never commit or push without explicit developer approval.