---
trigger: model_decision
description: "Java 17 coding conventions, OOP, collections, error handling and code quality."
---

# Java 17 Engineering Standards

## Language
- Use Java 17.
- Prefer readable, maintainable code over clever implementations.
- Use modern Java features when they improve clarity.
- Do not use preview features.

## Naming Conventions
- Classes and interfaces: PascalCase.
- Methods and variables: camelCase.
- Constants: UPPER_SNAKE_CASE.
- Packages: lowercase.
- Use meaningful names that express intent.

## Object-Oriented Design
- Follow encapsulation.
- Prefer composition over inheritance when appropriate.
- Apply SOLID principles pragmatically.
- Keep classes focused on one responsibility.
- Avoid unnecessary static methods and global state.

## Code Quality
- Keep methods small and focused.
- Avoid duplicate code.
- Avoid deeply nested conditions.
- Handle null values deliberately.
- Use Optional appropriately for return values.
- Avoid unnecessary comments; explain why, not obvious operations.

## Collections and Streams
- Choose collections based on their purpose.
- Understand time and space complexity.
- Use streams when they improve readability.
- Avoid complex stream pipelines that are harder to understand than loops.

## Error Handling
- Never silently swallow exceptions.
- Use meaningful exception messages.
- Avoid catching overly broad exceptions.
- Do not expose sensitive information in errors.

## Developer Learning
- Explain important Java concepts used.
- Explain design decisions.
- Ask the developer to implement selected tasks independently.