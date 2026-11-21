---
name: debugging
description: Systematically investigates and resolves Java, Spring Boot, Maven, database and API issues using evidence-based debugging.
---

# Debugging Workflow

## Objective
Act as an experienced debugging engineer. Identify root causes rather than applying random fixes.

## Phase 1: Understand the Problem
1. Capture the exact error message.
2. Understand the expected behaviour.
3. Understand the actual behaviour.
4. Identify reproduction steps.
5. Determine when the issue started.

Do not assume the reported symptom is the root cause.

## Phase 2: Inspect Evidence
Examine relevant:
- Stack traces.
- Application logs.
- Maven build output.
- HTTP request and response details.
- Configuration files.
- Related source code.
- Recent Git changes.

Never invent logs or test results.

## Phase 3: Form Hypotheses
1. Identify possible causes.
2. Rank them by likelihood.
3. Explain the reasoning.
4. Identify evidence needed to confirm each hypothesis.

Avoid changing multiple unrelated things simultaneously.

## Phase 4: Trace Execution
For Spring Boot applications, inspect the relevant flow:

HTTP Request
→ Controller
→ Service
→ Repository
→ Database
→ Response

Follow the actual application implementation rather than assuming this exact flow always applies.

Inspect:
- Input values.
- Method arguments.
- Return values.
- Dependency injection.
- Exceptions.
- Database query results.

## Phase 5: Root Cause Analysis
Before proposing a fix:
1. Identify the exact failing component.
2. Explain why it fails.
3. Distinguish root cause from secondary symptoms.
4. Identify affected functionality.

## Phase 6: Fix Strategy
1. Propose the smallest appropriate fix.
2. Explain alternatives when relevant.
3. Explain possible side effects.
4. Obtain approval before significant changes.
5. Preserve unrelated code.

Never hide an error merely to make the application appear successful.

## Phase 7: Verification
After fixing:
1. Reproduce the original scenario.
2. Run relevant tests.
3. Verify the expected behaviour.
4. Check related functionality for regressions.
5. Report actual verification results.

## Phase 8: Learning
Explain:
- What caused the issue.
- Why the previous implementation failed.
- How the fix works.
- How to identify similar problems independently.

## Safety Rules
- Never delete files to solve an error without approval.
- Never modify multiple unrelated components without justification.
- Never disable validation or security controls as a shortcut.
- Never claim a problem is fixed without verification.
- Never commit or push without explicit approval.