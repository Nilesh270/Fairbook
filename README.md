# FairBook

Event ticket booking platform for **open-time stampedes**: fair outcomes, no oversell, safe retries, and published extreme load-test results.

## Current status

**Phase 3 — waiting room & UI.** Per-event FIFO queue under load, admit worker, buyer UI at `/`, request status polling, and Micrometer/Prometheus metrics.

## Docs

1. [Requirements](docs/requirements.md)
2. [Architecture](docs/architecture.md)
3. [Phases](docs/phases.md)

## Prerequisites

- JDK 21+
- Docker (optional, for Postgres/Redis later)

## Build and run

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

Then open:

- http://localhost:8080/api/hello
- http://localhost:8080/actuator/health

## Infrastructure stubs

Copy env template once, then start Postgres/Redis:

```powershell
copy .env.example .env
docker compose up -d postgres redis
```

Credentials are read from `.env` (`POSTGRES_USER`, `POSTGRES_PASSWORD`, etc.).  
Do not commit `.env` — only `.env.example` is tracked.

Then run the app (needs Postgres + Redis up):

```powershell
.\mvnw.cmd spring-boot:run
```

Open the buyer UI: http://localhost:8080/

Useful endpoints:
- `GET /api/events`
- `POST /api/holds` (may return `QUEUED` under load)
- `GET /api/requests/{requestId}`
- `POST /api/holds/{holdId}/confirm`
- `POST /api/bookings/{bookingId}/cancel`
- `GET /actuator/prometheus`
