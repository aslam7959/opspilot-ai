---
trigger: model_decision
description: "Spring Boot development, REST APIs, dependency injection, configuration and exception handling."
---

# Spring Boot Engineering Standards

## 1. Framework
- Use the Spring Boot version defined in pom.xml.
- Use Java 17.
- Follow official Spring Boot conventions.
- Prefer Spring-managed components.

## 2. Dependency Injection
- Prefer constructor injection.
- Avoid field injection using @Autowired.
- Use final fields for required dependencies.
- Keep dependency relationships simple.

## 3. REST API Development
- Use @RestController for REST controllers.
- Use appropriate HTTP methods and status codes.
- Keep controllers focused on HTTP handling.
- Put business logic in service classes.
- Use DTOs for request and response objects.
- Validate incoming requests.

## 4. Layered Responsibilities
- Controller: HTTP request and response handling.
- Service: Business logic and orchestration.
- Repository: Data access.
- Entity: Persistence model.
- DTO: API data transfer.
- Configuration: Application configuration.

Introduce layers when required by actual features.

## 5. Configuration
- Use application.yml.
- Externalize environment-specific settings.
- Never hardcode credentials or secrets.
- Use type-safe configuration properties when appropriate.

## 6. Exception Handling
- Use centralized exception handling where appropriate.
- Use @RestControllerAdvice for API exception handling.
- Return consistent and meaningful error responses.
- Never expose internal stack traces to API clients.

## 7. Database
- Introduce Spring Data JPA when persistence is implemented.
- Keep database access out of controllers.
- Use transactions at appropriate service boundaries.
- Avoid unnecessary database queries.

## 8. Performance and Maintainability
- Avoid unnecessary dependencies.
- Avoid premature optimization.
- Use pagination for potentially large result sets.
- Keep application configuration maintainable.

## 9. Developer Learning
- Explain Spring annotations and their purpose.
- Explain request-to-response execution flow.
- Explain dependency injection and bean lifecycle when relevant.
- Ask the developer to implement selected features independently.
