# Requirements — Event Ticket Booking Platform

Working title: **FairBook** (final name TBD).

## 1. Problem (user-facing)

At event open time, tens of thousands of users try to buy a small number of tickets at once.

Users need:
- A fair chance to get a ticket
- A clear outcome (queued, held, confirmed, rejected, expired)
- No double-sold tickets
- Safe retries when the network fails or they refresh
- The site to stay up under overload (maybe slow or queued — not corrupt)

## 2. Goals

- **G1.** Correct inventory under extreme concurrency (never oversell).
- **G2.** Idempotent booking: same `requestId` never creates two confirmed tickets.
- **G3.** Honest behaviour under overload (queue, admit rate, or reject) instead of silent failure.
- **G4.** Measurable performance: publish load-test results (throughput, latency, lag, success/reject rates).
- **G5.** Deployable demo: users can browse events and attempt a booking end-to-end.

## 3. Personas

| Persona | Needs |
|---|---|
| **Buyer** | Find event, request tickets, see status, confirm before hold expires |
| **Organizer (admin, later)** | Create event, set capacity and open time |
| **Operator** | Metrics, lag, error rates during a drop |

## 4. Functional requirements

### v1 (must have)

| ID | Requirement |
|---|---|
| **F1** | List events (name, venue/time, capacity, remaining, sale open time). |
| **F2** | Show availability for an event (remaining tickets). |
| **F3** | Request a hold for `N` tickets (`N >= 1`), all-or-nothing. |
| **F4** | Confirm a hold into a confirmed booking before TTL expires. |
| **F5** | Expire unpaid/unconfirmed holds and return tickets to inventory. |
| **F6** | Cancel a confirmed booking and free inventory (simple cancel rules). |
| **F7** | Every mutating request carries a client `requestId`; replays are idempotent. |
| **F8** | Expose booking status: `QUEUED`, `HELD`, `CONFIRMED`, `REJECTED`, `EXPIRED`, `CANCELLED`. |
| **F9** | Under overload, accept into a **per-event waiting queue** or reject with a clear error (no inventory corruption). |
| **F10** | Minimal buyer UI: list → select event → request tickets → poll/show status. |
| **F11** | Health and basic metrics endpoints. |
| **F12** | Load-test harness and a published report for at least one stampede scenario. |

### v2 (improve next)

| ID | Requirement |
|---|---|
| **F13** | Kafka-based command ingest and domain events. |
| **F14** | Waitlist when sold out (optional notify stub). |
| **F15** | Admin API to create/update events and capacity. |
| **F16** | Stronger waiting room (virtual queue position, controlled admit rate). |
| **F17** | Dead-letter queue and retry policy for async workers. |
| **F18** | Dashboards (Grafana) for lag, p99, book success rate. |

### v3 (later)

| ID | Requirement |
|---|---|
| **F19** | Seat map / section selection. |
| **F20** | Real authentication (OTP or login). |
| **F21** | Webhooks / email notification stubs. |
| **F22** | Multi-instance active inventory with stronger coordination. |
| **F23** | Transfer tickets / richer cancel policies. |

## 5. Non-functional requirements

| ID | Requirement |
|---|---|
| **N1** | **No oversell:** confirmed tickets never exceed event capacity. |
| **N2** | **Idempotency:** duplicate `requestId` returns the original outcome. |
| **N3** | **Hold TTL:** configurable (default proposal: **3 minutes**). |
| **N4** | **Durability (v1+):** confirmed bookings survive process restart (Postgres). |
| **N5** | **Overload safety:** stampede must not corrupt inventory; prefer queue/429 over crash. |
| **N6** | **Observability:** latency, throughput, queue depth, hold/confirm/reject counts. |
| **N7** | **Testability:** deterministic unit tests; seeded concurrency/soak tests; replayable load scenarios. |
| **N8** | **Deployability:** run via Docker Compose on a single VM for demo and load tests. |

Performance *targets* (p99, peak RPS) are set after the first measurement pass — not guessed up front. The load report must include the failure point.

## 6. Out of scope

- Real payment gateways, refunds, tax/invoices
- Full IRCTC-style multi-segment train routing
- Bot detection / CAPTCHA product
- Native mobile apps
- Multi-region active-active (until v1 is proven)
- Kubernetes (optional much later)

## 7. Open decisions (owner sign-off)

1. **Hold TTL:** 3 minutes default — OK?
2. **Group size cap:** max tickets per hold (proposal: **6**)?
3. **Queue policy:** FIFO per event with max queue length; overflow → `429` / `REJECTED_OVERLOAD`?
4. **Confirm without payment:** confirm is an explicit API call (payment stub) — OK?
5. **Project name:** FairBook / other?

## 8. Acceptance for “v1 done”

- Buyer can complete hold → confirm on a running Compose stack.
- Concurrent stampede test shows **0 oversell** and idempotent retries.
- Load report published with charts/numbers and known limits.
- Requirements F1–F12 satisfied; N1–N8 addressed at v1 level (Kafka optional until v2).
