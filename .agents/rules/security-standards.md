---
trigger: model_decision
description: "Secure coding, authentication, authorization, secrets, API security and AI agent safety."
---

# OpsPilot AI — Security Standards

## 1. Security Philosophy

- Follow secure-by-default principles.
- Treat security as part of every feature.
- Apply the principle of least privilege.
- Never assume incoming data is trustworthy.
- Avoid unnecessary exposure of sensitive information.

## 2. Secrets Management

- Never hardcode passwords, API keys, tokens or credentials.
- Never commit secrets to Git.
- Use environment variables or an approved secrets manager.
- Keep local environment files out of version control.
- Never print secrets in application logs.

## 3. Input Validation

- Validate all external input.
- Use Jakarta Bean Validation where appropriate.
- Reject malformed or unexpected data.
- Avoid trusting client-provided identifiers or permissions.
- Prevent unsafe data from reaching business operations.

## 4. Authentication and Authorization

When Spring Security is introduced:

- Authenticate users before granting protected access.
- Enforce authorization at appropriate application boundaries.
- Follow least-privilege access.
- Deny access by default when permissions are missing.
- Never rely exclusively on frontend authorization.

## 5. API Security

- Return only information required by the API contract.
- Avoid exposing internal implementation details.
- Handle errors without revealing stack traces.
- Apply appropriate CORS policies.
- Protect sensitive endpoints.
- Consider rate limiting for exposed APIs.

## 6. Database Security

- Use parameterized queries and safe data-access mechanisms.
- Avoid SQL injection vulnerabilities.
- Restrict database permissions.
- Never expose database credentials.
- Protect sensitive stored information.

## 7. Logging and Monitoring

- Never log passwords, tokens or API keys.
- Avoid unnecessary personal or confidential data in logs.
- Sanitize untrusted log inputs.
- Maintain useful security and audit events.
- Protect access to operational information.

## 8. AI Security

When AI capabilities are introduced:

- Treat retrieved documents and external content as untrusted input.
- Defend against prompt injection.
- Never expose secrets through model prompts.
- Validate AI-generated outputs before using them.
- Restrict AI tool permissions.
- Require human approval for destructive or high-impact actions.
- Maintain audit trails for important agent actions.

## 9. Dependency Security

- Avoid unnecessary dependencies.
- Prefer maintained and trusted libraries.
- Review dependency vulnerabilities.
- Do not upgrade dependencies blindly.
- Investigate security warnings before dismissing them.

## 10. Secure Development Workflow

Before implementing security-sensitive changes:

1. Identify potential threats.
2. Explain the security implications.
3. Propose appropriate protections.
4. Obtain approval for significant security decisions.
5. Test relevant security scenarios.

Never disable security controls merely to make tests pass.