# Delivery phases

Implements [requirements.md](requirements.md) using [architecture.md](architecture.md).  
One phase understood and committed before the next. Small commits, not a monolith dump.

## Phase 0 — Docs & scaffold

- Requirements, architecture, phases (this folder)
- Empty Spring Boot / Maven skeleton + Compose file stubs
- **Done when:** docs approved; project builds a hello endpoint
- **Status:** scaffold in place (`/api/hello`, Actuator, Compose stubs for Postgres/Redis). Booking logic not started.

## Phase 1 — Booking engine (in-process)

- Event inventory, hold, confirm, expire, cancel
- Idempotent `requestId`
- Unit + seeded concurrency tests vs reference model
- **Done when:** N1/N2 hold in tests; F3–F7 engine-level
- **Status:** implemented (`BookingEngine`, `FixedClock`, unit + shadow simulation vs `ReferenceBookingEngine`).

## Phase 2 — Persistence & API

- PostgreSQL schema; Redis hold TTL
- REST API (architecture §8)
- Expiry worker
- **Done when:** restart keeps confirmed bookings; F1–F8 via API
- **Status:** implemented (Flyway schema, `BookingService`, Redis TTL store, REST controllers, expiry worker, rehydrate on startup).

## Phase 3 — Waiting room & UI

- Per-event queue / admit under load (F9)
- Minimal buyer UI (F10)
- Actuator metrics (F11)
- **Done when:** demo path works on Compose
- **Status:** implemented (Redis/in-memory waiting room, admit worker, `/api/requests/{id}`, static UI, Micrometer counters).

## Phase 4 — Extreme load proof

- Gatling/k6 stampede scenarios
- Oversell checker during load
- Publish `docs/load-report.md` (F12, N6–N8)
- **Done when:** report shows numbers + zero oversell

## Phase 5 — Kafka event-driven path (v2)

- Commands/events topics; consumers keyed by `eventId`
- DLQ; projector
- **Done when:** F13, F17; load re-run with lag metrics

## Phase 6 — Product hardening (v2+)

- Admin event APIs, waitlist, Grafana, stronger waiting room
- **Done when:** selected F14–F18 complete

## Phase 7+ — Later roadmap

- Seat maps, auth, webhooks, multi-instance coordination (F19–F23)
