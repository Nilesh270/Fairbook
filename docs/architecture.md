# System Architecture — Event Ticket Booking Platform

This document defines the architecture **before implementation**. It matches [requirements.md](requirements.md).

## 1. Design principles

1. **Correctness over cleverness** — never oversell; idempotency is mandatory.
2. **Absorb the stampede** — the hot path must queue or reject cleanly under overload.
3. **Single writer per event** — inventory mutations for one event are ordered (no lost updates).
4. **Evolve to events** — v1 can be synchronous modular monolith; v2 adds Kafka without rewriting the domain.
5. **Measure everything that matters** — load tests are part of the product proof.

## 2. High-level context

```text
┌──────────┐     HTTPS/REST      ┌─────────────────────────────────────────┐
│ Buyer UI │ ──────────────────► │           FairBook Platform             │
└──────────┘                     │  API · Booking Engine · Workers         │
                                 └───────┬──────────┬──────────┬───────────┘
                                         │          │          │
                                         ▼          ▼          ▼
                                    PostgreSQL    Redis      Kafka (v2+)
                                    (durable)   (queue/TTL)  (commands/events)
```

**External actors:** Buyer (UI), Load generator (Gatling/k6), Operator (metrics).

## 3. Logical components

| Component | Responsibility |
|---|---|
| **Buyer UI** | List events, request hold, confirm, show status |
| **API Gateway / App** | Auth stub, validation, rate hints, REST endpoints |
| **Waiting Room** | Per-event queue under overload; admit rate control |
| **Booking Engine** | Inventory, hold, confirm, expire, cancel; idempotency ledger |
| **Async Workers** | Hold expiry sweeper; (v2) command consumers, projectors |
| **Read Model** | Event list, remaining capacity, booking status queries |
| **Metrics** | Micrometer → Prometheus; Grafana dashboards |

### Module layout (modular monolith)

```text
fairbook/
  api/          # REST controllers, DTOs
  engine/       # domain: inventory, hold/confirm state machine
  worker/       # expiry jobs; later Kafka listeners
  ui/           # minimal static or server-rendered pages
```

One deployable Spring Boot app in v1. Split processes later if needed (same codebase).

## 4. Domain model (conceptual)

```text
Event
  id, name, opensAt, capacity, status (DRAFT|ON_SALE|CLOSED)

TicketInventory (per Event)
  capacity, heldCount, confirmedCount
  remaining = capacity - held - confirmed

Hold
  holdId, eventId, userId, quantity, requestId, expiresAt, status

Booking
  bookingId, eventId, userId, quantity, requestId, status
```

**State machine (per request / hold):**

```text
                  overload
  REQUEST ──► QUEUED ──► HELD ──► CONFIRMED
                │          │
                │          ├──► EXPIRED (TTL)
                │          └──► CANCELLED (from confirmed path via cancel)
                └──► REJECTED (sold out / invalid / overload overflow)
```

## 5. Critical flows

### 5.1 Hold request (v1)

```text
Buyer → API: POST /holds { eventId, quantity, requestId, userId }
  1. Idempotency lookup(requestId) → return prior result if present
  2. If event under stampede / API saturated → enqueue (QUEUED) or 429
  3. Booking Engine (ordered per eventId):
       - if remaining >= quantity → create HELD, decrement remaining
       - else REJECTED
  4. Persist hold + idempotency record (Postgres); TTL key in Redis
  5. Return status + holdId + expiresAt
```

### 5.2 Confirm

```text
Buyer → API: POST /holds/{holdId}/confirm { requestId }
  - If hold active → CONFIRMED, inventory moves held → confirmed
  - If expired → REJECTED / EXPIRED (no confirm)
```

### 5.3 Expire (async)

```text
Worker (every N seconds or Redis TTL listener):
  - Find expired HELD → release inventory → mark EXPIRED
```

### 5.4 Stampede path (v1 → v2)

**v1:** API thread pool + Redis list/ZSET waiting room per `eventId`; worker admits K requests/sec into engine.  
**v2:** API publishes `BookingCommand` to Kafka (key = `eventId`); single-logical-writer consumers per partition process holds/confirms; emit `BookingEvent`s.

## 6. Data stores

| Store | Role | Data |
|---|---|---|
| **PostgreSQL** | System of record | events, holds, bookings, idempotency keys |
| **Redis** | Speed / TTL / queue | hold TTL, waiting-room queues, rate counters |
| **Kafka (v2)** | Spike absorption + async | `booking.commands`, `booking.events`, DLQ |

**Consistency rule:** Inventory mutations commit in Postgres (and engine memory if used) with idempotency row in the same transaction when possible. Redis is an accelerator for TTL/queue — recovery must reconcile from Postgres after restart.

## 7. Concurrency & scaling model

```text
                    ┌─ event-A writer (ordered) ─┐
  many buyers ──►   ├─ event-B writer (ordered) ─┼──► scale out by events
                    └─ event-C writer (ordered) ─┘
```

- **Horizontal scale:** many events in parallel.
- **Vertical / partition:** one event’s inventory is serialized (lock, single consumer partition, or actor).
- **API:** stateless; scale replicas behind a load balancer.
- **Kafka (v2):** partitions by `eventId` hash.

## 8. API surface (v1 draft)

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/events` | List on-sale events |
| `GET` | `/api/events/{id}` | Detail + remaining |
| `POST` | `/api/holds` | Create hold / enqueue |
| `GET` | `/api/holds/{id}` | Hold status |
| `POST` | `/api/holds/{id}/confirm` | Confirm hold |
| `POST` | `/api/bookings/{id}/cancel` | Cancel booking |
| `GET` | `/api/requests/{requestId}` | Idempotent lookup |
| `GET` | `/actuator/health` | Health |
| `GET` | `/actuator/prometheus` | Metrics |

Exact JSON schemas will be fixed during API implementation.

## 9. Target architecture diagrams

### 9.1 v1 (implement first)

```text
UI → Spring Boot API → Waiting Room (Redis)
                     → Booking Engine → PostgreSQL
                     → Expiry Worker
                     → Prometheus
```

### 9.2 v2 (growth)

```text
UI → API → Kafka: booking.commands (key=eventId)
              ↓
         Engine Consumers (per partition)
              ↓
         Kafka: booking.events → Projector → PostgreSQL
              ↓
         Expiry / DLQ workers
```

## 10. Tech stack (locked direction)

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3 |
| Build | Maven |
| DB | PostgreSQL |
| Cache/queue | Redis |
| Messaging (v2) | Apache Kafka |
| Metrics | Micrometer, Prometheus, Grafana |
| Load test | Gatling or k6 |
| Deploy | Docker Compose on one VM |

## 11. Extreme load testing strategy

| Scenario | Intent |
|---|---|
| **Open-time stampede** | Capacity C tickets, V users (V >> C) at T0 |
| **Retry storm** | Same `requestId` replayed under timeout |
| **Hold expiry churn** | Many holds allowed to expire; inventory returns |
| **Overload** | Push until queue max / 429; assert no oversell |
| **Kill worker mid-load** | Process restart; reconcile; no duplicate confirms |

**Pass criteria:** oversell count = 0; idempotent retries stable; report published with p50/p99, RPS, queue depth, and breaking point.

## 12. Threats & mitigations (engineering, not full security audit)

| Risk | Mitigation |
|---|---|
| Double confirm | Idempotency table + transactional state transition |
| Oversell | Single writer per event + capacity check in same critical section |
| Redis loss | Postgres is SoR; rebuild queue/TTL from DB on boot |
| Poison messages (v2) | DLQ + alert |
| Thundering herd on expiry | Batched sweeper with limits |

## 13. What we deliberately defer

- Seat-level maps, payments, real auth, multi-region, K8s, bot warfare.

## 14. Architecture acceptance

Architecture is accepted when:
- Components and v1/v2 boundary are agreed
- Data stores and single-writer rule are agreed
- Load-test strategy is agreed
- Open decisions in requirements §7 are signed off

**No production code until this document and requirements are approved.**
