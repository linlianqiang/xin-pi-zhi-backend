# Project Notes

- Java 21 and Spring Boot 3.4; Maven is the build tool.
- Keep HTTP concerns in `api`, use `application` for use cases, `domain` for business rules, and `infrastructure` for external systems.
- API responses use `ApiResponse`; validate incoming request DTOs with Jakarta Bean Validation.
- Run `mvn test` before considering a change complete.
- Do not add a database, cache, or authentication provider without an explicit product decision.