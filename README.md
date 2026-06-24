# Multi-Tenant Notification Service

A multi-tenant notification platform that dispatches high volumes of notifications across
**email, SMS, push, and in-app** channels with tenant-defined templates, scheduled and immediate
sends, per-tenant rate limiting and fairness, retry-with-backoff on transient failures,
idempotent (no-duplicate) delivery, and a persisted audit trail of every state transition.

Built with **Spring Boot 4 / Java 17**. Runs fully self-contained on an in-memory H2 database — no
external infrastructure required to evaluate.

> Design documents (read in this order): [`docs/01-PLAN.md`](docs/01-PLAN.md) →
> [`docs/02-HLD.md`](docs/02-HLD.md) → [`docs/03-LLD.md`](docs/03-LLD.md).
> Step-by-step runtime scenarios: [`docs/04-FLOWS.md`](docs/04-FLOWS.md).

---

## Quick Start

```bash
# Run (dev profile, in-memory H2, dispatch running)
./mvnw spring-boot:run

# Unit tests
./mvnw test

# Unit + integration tests
./mvnw verify
```

App starts on `http://localhost:8080`. H2 console at `/h2-console` (JDBC URL `jdbc:h2:mem:notifdb`,
user `sa`, empty password).

### Seeded accounts (dev)

| Role | Username | Password | Scope |
|------|----------|----------|-------|
| Platform admin | `admin` | `admin123` | All tenants, global limits |
| Tenant admin | `acme-admin` | `acme123` | Tenant `acme` (id 1) |

The demo tenant `acme` is seeded with all four channels enabled and a sample EMAIL template
`welcome` (id 1) using `{{name}}` and `{{product}}`.

---

## End-to-end example

```bash
B=http://localhost:8080/api/v1

# 1. Login (tenant admin)
TOKEN=$(curl -s -X POST $B/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"acme-admin","password":"acme123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')

# 2. Submit a notification (immediate, template-based, multi-recipient)
curl -s -X POST $B/notifications -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-1' \
  -d '{"channel":"EMAIL","recipients":["a@x.com","b@x.com"],
       "templateId":1,"variables":{"name":"Sam","product":"Notif"}}'

# 3. Check status + audit trail
curl -s $B/notifications/1 -H "Authorization: Bearer $TOKEN"

# 4. Delivery report with per-state summary
curl -s "$B/reports/deliveries?channel=EMAIL" -H "Authorization: Bearer $TOKEN"
```

---

## API Reference

All endpoints are under `/api/v1`. Every endpoint except `/auth/login` requires
`Authorization: Bearer <jwt>`. Errors use a consistent envelope:
`{ "code", "message", "details", "traceId", "timestamp" }`.

### Auth
| Method | Path | Role | Description |
|--------|------|------|-------------|
| POST | `/auth/login` | – | Issue a JWT (`token`, `role`, `tenantId`, `expiresAt`) |

### Platform admin
| Method | Path | Description |
|--------|------|-------------|
| POST | `/tenants` | Create tenant |
| GET | `/tenants`, `/tenants/{id}` | List / get tenants |
| PATCH | `/tenants/{id}` | Update tenant status (`ACTIVE`/`SUSPENDED`) |
| GET/PUT | `/admin/global-limits` | Read / set global rate + retry ceilings |

### Tenant admin (own tenant)
| Method | Path | Description |
|--------|------|-------------|
| POST | `/templates` | Create template (auto-versioned, becomes active) |
| GET | `/templates?channel=&` | List templates |
| GET | `/templates/{id}` | Get template |
| PUT | `/templates/{id}` | New active version |
| DELETE | `/templates/{id}` | Soft-delete (deactivate) |
| POST | `/templates/{id}/preview` | Render with sample variables |
| GET/PUT | `/channels/{channel}/config` | Enable/disable + settings |
| GET/PUT | `/rate-limits` | Per-channel rate policy (≤ global ceiling) |

### Notifications & reports (tenant admin; reports also platform admin)
| Method | Path | Description |
|--------|------|-------------|
| POST | `/notifications` | Submit (immediate or `scheduledAt`); `Idempotency-Key` header; multi-recipient fan-out; `templateId` or `rawBody` |
| GET | `/notifications/{id}` | Status + full audit history |
| POST | `/notifications/{id}/cancel` | Cancel if not yet sending |
| GET | `/reports/deliveries` | Filter `channel/state/from/to`, paginated, with per-state summary |

---

## How the core requirements are met

- **Bounded worker pools** — `InProcessDispatcher` runs one bounded `ThreadPoolExecutor` per
  channel with a bounded queue; a full queue applies back-pressure via `CallerRunsPolicy` (work is
  never dropped). Pool sizes are configurable per channel.
- **Per-tenant rate limiting** — thread-safe token buckets keyed by `(tenant, channel)`; a unit
  with no available token is re-queued as `RATE_LIMITED`, never dropped.
- **Per-tenant fairness** — the poller groups ready rows by tenant and draws round-robin, so one
  high-volume tenant cannot starve others (`DispatchScheduler.fairOrder`).
- **Retry with backoff** — transient failures are retried with exponential backoff + jitter, capped,
  bounded by `maxAttempts`; permanent failures are terminal immediately.
- **No duplicate delivery** — intake is deduped by a unique `(tenant, idempotencyKey)`; dispatch
  claims a row to `SENDING` with a single conditional `UPDATE ... WHERE state IN (dispatchable)`, so
  only one worker can ever win, and completion only proceeds while still `SENDING`.
- **Audit trail** — every state transition and attempt writes an append-only `audit_event` row,
  surfaced via the notification status endpoint.
- **RBAC** — stateless JWT with role claims; `@PreAuthorize` on controllers and tenant-scoping
  derived from the token (cross-tenant access → 404/403).
- **Pluggable dispatch backend** — `notification.dispatch.mode` selects the backend behind the
  `Dispatcher` interface (`inprocess` default; `kafka` scale-out seam).

---

## Configuration

Key `application.yml` settings (all overridable via env/CLI):

```yaml
notification:
  dispatch: { mode: inprocess, poll-interval-ms: 1000, batch-size: 200 }
  pools:    { email: {core:4,max:8,queue-capacity:1000}, ... }   # per channel
  retry:    { base-ms: 2000, cap-ms: 300000, jitter-ms: 1000, max-attempts: 5 }
  rate-limit: { default-rate-per-sec: 50, default-burst: 100 }
  mock:     { failure-rate: 0.1, permanent-failure-rate: 0.0, latency-ms: 10 }
security:
  jwt: { secret: ${JWT_SECRET:...}, ttl-minutes: 120 }
```

Profiles: `dev` (H2, default) and `prod` (MySQL via `DB_URL`/`DB_USERNAME`/`DB_PASSWORD`).

---

## Assumptions

- **Mock channel providers** simulate real delivery with configurable latency and transient/permanent
  failure rates (`notification.mock.*`). `DELIVERED` is a simulated provider receipt. Real providers
  (SendGrid/Twilio/FCM) drop in by implementing `ChannelProvider` — no core changes.
- **Recipients are supplied in the request** (no contact book / subscription management).
- **Template variables are a flat string map**; rendering is strict — a missing variable is a `400`
  at submit time (fail fast rather than at delivery).
- **Rendering happens at submit time** (template version is immutable once chosen), so validation
  errors surface immediately and dispatch just sends stored content.
- **Single-node rate limiting** — token buckets are in-memory. This is correct for the default
  single-node deployment; a multi-instance Kafka deployment would move buckets to a shared store
  (e.g. Redis). Documented in `docs/02-HLD.md §7`.
- **Channel/template management is tenant-admin scoped**; platform admin manages tenants and global
  limits and can read platform-wide reports.

---

## Notable implementation decisions (and deviations from the LLD)

These were pragmatic choices made during implementation; the design docs capture the original intent.

- **Schema via Hibernate `ddl-auto`** (not Flyway). Chosen for a self-contained, offline-robust
  build; Flyway versioned migrations are the recommended production follow-up.
- **Notification row *is* the queue** (transactional outbox) — no separate outbox table; a row is
  "ready" when its state is dispatchable and `next_attempt_at <= now`. Single source of truth,
  trivial idempotency.
- **Claim via conditional `UPDATE`** returning rows-affected, rather than load-modify-save under an
  optimistic lock. Atomic, exception-free, and the clean no-duplicate guard.
- **Kafka mode is a documented in-JVM stand-in** (`SimulatedBrokerDispatcher`): topic-per-channel
  bounded queues + consumer threads with the same produce/consume semantics. The real
  `spring-kafka` wiring is documented inline; it was not added because Spring Boot 4 requires
  `kafka-clients` 4.x, which was unavailable in the offline build environment. The `Dispatcher`
  seam and config-driven selection are real and tested.
- **OpenAPI/Swagger UI omitted** — the available `springdoc` version targets Spring Boot 3 and is
  incompatible with Spring Boot 4; the API is documented above instead.

---

## Testing

```bash
./mvnw verify    # 33 tests: 20 unit (surefire) + 13 integration (failsafe, *IT)
```

Coverage of the core flows:

| Area | Test |
|------|------|
| Template rendering / missing var | `TemplateRendererTest` |
| Token-bucket rate limiting | `TokenBucketTest` |
| Backoff math | `BackoffPolicyTest` |
| State-machine guards | `StateMachineTest` |
| Per-tenant fairness ordering | `DispatchSchedulerFairnessTest` |
| Immediate send → DELIVERED + audit, idempotency, scheduled, validation | `NotificationFlowIT` |
| Transient retry → backoff → exhaust to permanent | `RetryIT` |
| Permanent failure terminal (no retry) | `PermanentFailureIT` |
| Rate-limit throttle under burst, then drain | `RateLimitIT` |
| No-duplicate delivery under concurrent claims | `ClaimConcurrencyIT` |
| RBAC (401, role 403, cross-tenant 404) | `RbacIT` |

---

## Project layout

```
src/main/java/org/learn/dmgtakehome/
├── security/     JWT auth, RBAC, tenant scoping, login
├── tenant/       tenants + global limits
├── user/         users
├── template/     templates + renderer
├── channel/      channel config + provider strategy + mock providers + registry
├── notification/ intake, Notification entity (=queue), state machine
├── dispatch/     Dispatcher seam, in-process pools, scheduler, workers, backoff, kafka stand-in
├── ratelimit/    token bucket + rate policy
├── audit/        append-only audit trail
├── report/       delivery reports
├── common/       enums, base entity, errors
├── util/         JsonUtil (@UtilityClass)
└── config/       data seeder, dispatch config
```

---

## Submission artifacts

- **Design docs**: `docs/01-PLAN.md`, `docs/02-HLD.md`, `docs/03-LLD.md`.
- **AI development guide**: `CLAUDE.md` (used by Claude Code during development).
- Commit history reflects the phased build (foundation → security → templates → intake → dispatch →
  reports → kafka seam → tests).
