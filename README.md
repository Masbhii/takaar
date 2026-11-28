# Takaar — Inventory & Stock Opname API

Single-warehouse inventory API with an immutable stock ledger, concurrency-safe stock accounting, retry-safe idempotent writes, stock opname sessions, low-stock alerts, and printable barcode/QR label PDFs.

## Tech Stack
- **Java 21 (LTS)** · **Spring Boot 3.5.16** · **Maven Wrapper (`./mvnw`)**
- **PostgreSQL 16** · **Flyway** · **Spring Data JPA** (master data) + **JdbcClient** (stock write path)
- **Spring Security** (stateless JWT resource server) · **springdoc-openapi** · **Actuator**
- **Docker** (multi-stage non-root build) · **Testcontainers PostgreSQL**

## Quickstart (Docker Compose)
```bash
cp .env.example .env
docker compose up --build
curl http://localhost:8080/actuator/health
```

## Verification
```bash
./mvnw -B verify
```
*(Integration tests require Docker for Testcontainers PostgreSQL.)*

## Documentation
- [Architecture & Design Decisions](docs/DECISIONS.md)
