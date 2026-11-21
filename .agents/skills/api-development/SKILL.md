---
name: api-development
description: Designs, implements, documents and tests production-quality REST APIs using Java and Spring Boot.
---

# API Development Workflow

## Objective

Build secure, maintainable and consistent REST APIs following professional engineering practices.

## Phase 1: Understand API Requirements

1. Identify the business operation.
2. Identify the API consumer.
3. Define request and response requirements.
4. Identify validation requirements.
5. Define success and failure scenarios.
6. Establish acceptance criteria.

Do not start implementation before understanding the API contract.

## Phase 2: API Design

Define:

- Endpoint path.
- HTTP method.
- Request parameters.
- Request body.
- Response structure.
- HTTP status codes.
- Validation rules.
- Error responses.
- Authentication and authorization requirements.

Follow REST conventions.

Avoid unnecessary endpoints and inconsistent naming.

## Phase 3: Implementation Design

Identify the required components:

- Controller.
- Request DTO.
- Response DTO.
- Service.
- Repository, when persistence is required.
- Entity, when database persistence is required.
- Mapper, when object conversion requires one.
- Exception handling.

Explain each component's responsibility.

## Phase 4: Controller Development

- Use @RestController.
- Use appropriate request mappings.
- Keep controllers thin.
- Delegate business operations to services.
- Return meaningful HTTP status codes.
- Avoid business logic inside controllers.

## Phase 5: Request Validation

- Validate incoming request data.
- Use Jakarta Bean Validation where appropriate.
- Provide meaningful validation messages.
- Reject invalid input.
- Never rely exclusively on frontend validation.

## Phase 6: Service Layer

- Implement business rules in services.
- Keep operations focused.
- Handle expected business exceptions.
- Use transactions when necessary.
- Avoid unnecessary coupling.

## Phase 7: Response Design

- Return DTOs instead of exposing persistence entities.
- Maintain consistent response structures.
- Avoid leaking internal implementation details.
- Return appropriate status codes.
- Design pagination for potentially large collections.

## Phase 8: Error Handling

- Use centralized exception handling where appropriate.
- Use @RestControllerAdvice.
- Return consistent error responses.
- Avoid exposing stack traces.
- Distinguish validation, business and unexpected errors.

## Phase 9: API Testing

Test:

- Successful requests.
- Invalid request bodies.
- Missing required fields.
- Missing resources.
- Duplicate resources where relevant.
- Unauthorized access when security is implemented.
- Unexpected failures.

Use appropriate controller and integration tests.

## Phase 10: API Documentation

Document:

- Endpoint.
- HTTP method.
- Purpose.
- Request schema.
- Response schema.
- Status codes.
- Validation requirements.
- Authentication requirements.

Use OpenAPI documentation when introduced into the project.

## Phase 11: API Review

Review:

- REST conventions.
- Request and response consistency.
- Validation.
- Security.
- Error handling.
- Performance.
- Test coverage.
- Backward compatibility.

## Developer Learning

Explain the complete request-to-response lifecycle.

Help the developer understand how Controller, Service, Repository, DTO and Entity interact.

Ask the developer to implement selected endpoints independently.

Never commit or push without explicit approval.