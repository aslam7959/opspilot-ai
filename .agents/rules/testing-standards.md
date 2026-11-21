---
trigger: model_decision
description: "JUnit, Mockito, Spring Boot unit, integration, API and end-to-end testing practices."
---

# OpsPilot AI — Testing Standards

## 1. Testing Philosophy

- Treat testing as part of development, not a final activity.
- Write tests for meaningful business behaviour.
- Prefer reliable, repeatable and maintainable tests.
- Do not write tests merely to increase coverage numbers.
- Never claim tests passed without executing them.

## 2. Testing Levels

Use appropriate testing levels:

- Unit tests: Verify individual classes and business logic.
- Integration tests: Verify interactions between application components.
- API tests: Verify HTTP endpoints, status codes and response contracts.
- End-to-end tests: Verify important complete workflows when appropriate.

## 3. Unit Testing

- Use JUnit for Java unit tests.
- Use Mockito when mocking external dependencies is appropriate.
- Test expected behaviour and important edge cases.
- Keep tests independent.
- Avoid unnecessary mocking.
- Do not test private methods directly.
- Use descriptive test names.

## 4. Spring Boot Testing

- Use Spring Boot testing support where appropriate.
- Use @WebMvcTest for focused MVC controller tests when suitable.
- Use @DataJpaTest for repository tests when persistence is introduced.
- Use @SpringBootTest for application integration tests when necessary.
- Avoid loading the entire application context for every test.

## 5. Test Scenarios

For each feature, consider:

- Normal successful scenarios.
- Invalid input.
- Missing data.
- Boundary conditions.
- Exception handling.
- Authorization failures when security is implemented.
- Data consistency.

## 6. Test Data

- Keep test data predictable.
- Avoid depending on production data.
- Clean up test data where necessary.
- Avoid tests that depend on execution order.
- Do not expose credentials or secrets in test fixtures.

## 7. Code Coverage

- Prioritize meaningful behavioural coverage.
- Identify untested critical business logic.
- Do not sacrifice test quality to reach an arbitrary percentage.
- Explain important coverage gaps.

## 8. Build Verification

Before declaring a feature complete:

1. Compile the application.
2. Run relevant unit tests.
3. Run relevant integration tests.
4. Review failures.
5. Verify the final result.

Use Maven Wrapper for build commands.

## 9. Continuous Integration

When CI is introduced:

- Run automated tests on pull requests.
- Verify compilation.
- Check code quality.
- Prevent known failing builds from being merged.

## 10. Developer Learning

- Explain what each test verifies.
- Explain why a particular testing strategy was chosen.
- Ask the developer to write selected tests independently.
- Review test quality, not just test execution results.