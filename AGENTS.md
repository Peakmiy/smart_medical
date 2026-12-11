# Project Conventions

This repository contains three sub-projects:
- `smart_medical_system/`: Spring Boot backend (Java)
- `smart_medical_agent/`: Python AI triage agent service
- `smart_medical_vue3/`: Vue 3 frontend

## Backend (`smart_medical_system`) Package & Layering Conventions

Base package: `com.example.smart_medical_system`

- `service/`: **Interfaces only** (`XxxService`). Do **not** place concrete `@Service` classes directly under `service/`.
- `service/impl/`: **All service implementations** (`XxxServiceImpl implements XxxService`) annotated with `@Service`.
- Callers (`controller/`, other `service/impl/`, etc.) must inject and depend on the `service.*` interface, not the `service.impl.*` concrete class.
- Keep unit tests aligned with the production package structure: tests for `service.impl.XxxServiceImpl` belong in `src/test/java/com/example/smart_medical_system/service/impl/` and should be named `XxxServiceImplTest` (or `XxxService<Feature>Test`).
- Other packages:
  - `controller/`: REST controllers (`*Controller`)
  - `mapper/`: MyBatis-Plus mapper interfaces (`*Mapper`)
  - `entity/`: Database entities
  - `dto/`: Request/response DTOs and VOs
  - `enums/`: Enum types
  - `common/`: Shared result wrapper, error codes, and exception handling
  - `config/`: Spring / Redis / Sa-Token / WebSocket / LLM configuration and interceptors
  - `client/`: External HTTP/LLM clients
  - `websocket/`: WebSocket handlers and interceptors
