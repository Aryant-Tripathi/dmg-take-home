# High-Level Design (HLD) — Multi-Tenant Notification Service

> Builds on `01-PLAN.md`. Describes system context, components, request/dispatch flows, data flow, deployment, and the scaling story. Diagram-driven; concrete schemas/contracts live in `03-LLD.md`.

---

## 1. System Context

```
                          ┌──────────────────────────────────────────────┐
                          │            Notification Service               │
                          │              (Spring Boot app)                │
   Platform Admin ───────▶│  REST API  ──▶  Core Services  ──▶  Dispatch  │──▶ Channel Providers
   Tenant Admin   ───────▶│   (JWT)         (templates,         (bounded   │     (mock: email,
   Tenant Apps    ───────▶│                  rate-limit,         pools /    │      sms, push,
   (send calls)           │                  state machine)      Kafka)     │      in-app)
                          │                       │                         │
                          │                       ▼                         │
                          │               Relational DB (H2/MySQL)          │
                          │        (tenants, templates, notifications,      │
                          │         outbox/queue, audit log)                │
                          └──────────────────────────────────────────────┘
```

**Actors**
- **Platform Admin** — manages tenants and global limits. Cross-tenant authority.
- **Tenant Admin** — manages templates, channel config, rate policy; views reports. Scoped to own tenant.
- **Tenant Application** — calls the send API with a JWT to dispatch notifications.
- **Channel Providers** — external delivery systems, represented here by mock adapters.

---

## 2. Architectural Style

- **Modular monolith**, package-by-feature (see `01-PLAN.md` §7).
- **Layered**: `Controller → Service → Repository`, DTOs at the API boundary, entities never leak out.
- **Asynchronous core**: API intake is fast and synchronous (validate + persist + enqueue); actual delivery is async via the dispatch subsystem. This decouples request latency from provider latency and is what lets us absorb high volume.
- **Transactional outbox**: the API writes the notification + an outbox/queue row in the **same DB transaction**, guaranteeing no send is lost and giving a single source of truth for idempotency.

---

## 3. Component Diagram

```
┌─────────────────────────────────────────────────────────────────────────────┐
│ WEB / SECURITY                                                                │
│   AuthController · NotificationController · TemplateController ·              │
│   TenantController · ChannelConfigController · RateLimitController ·          │
│   ReportController                                                            │
│   JwtAuthFilter ─▶ SecurityContext (userId, tenantId, role) ─▶ @PreAuthorize  │
└─────────────────────────────────────────────────────────────────────────────┘
                │
                ▼
┌─────────────────────────────────────────────────────────────────────────────┐
│ APPLICATION SERVICES                                                          │
│   NotificationService   (intake, idempotency, state transitions)             │
│   TemplateService       (CRUD, versioning) ─▶ TemplateRenderer               │
│   TenantService / GlobalLimitService                                          │
│   RateLimitService      (token buckets, fairness)                            │
│   AuditService          (append-only events)                                 │
└─────────────────────────────────────────────────────────────────────────────┘
                │
                ▼
┌─────────────────────────────────────────────────────────────────────────────┐
│ DISPATCH SUBSYSTEM                                                            │
│   Scheduler (poller) ─▶ picks DUE + RETRY-READY rows                          │
│        │                                                                      │
│        ▼                                                                      │
│   Dispatcher  (interface)                                                     │
│     ├─ InProcessDispatcher  ─▶ per-channel bounded ThreadPoolExecutor         │
│     └─ KafkaDispatcher       ─▶ topic-per-channel, consumer worker pools      │
│                    │                                                          │
│                    ▼                                                          │
│   DeliveryWorker ─▶ RateLimitService.tryAcquire ─▶ ChannelProviderRegistry    │
│                                                        ├─ EmailProvider(mock)  │
│                                                        ├─ SmsProvider(mock)    │
│                                                        ├─ PushProvider(mock)   │
│                                                        └─ InAppProvider(mock)  │
└─────────────────────────────────────────────────────────────────────────────┘
                │
                ▼
┌─────────────────────────────────────────────────────────────────────────────┐
│ PERSISTENCE (JPA + Flyway)                                                    │
│   Tenant · User · GlobalLimit · RateLimitPolicy · ChannelConfig ·            │
│   Template · Notification(+state) · OutboxEntry · AuditEvent                  │
└─────────────────────────────────────────────────────────────────────────────┘
```

The **Dispatcher** is the single seam where in-process vs Kafka is chosen — selected by `notification.dispatch.mode` in `application.yml`. Everything above it is backend-agnostic.

---

## 4. Key Request Flows (sequence)

### 4.1 Immediate send (happy path)
```
Client ─POST /notifications (JWT, Idempotency-Key)─▶ NotificationController
  Controller ─▶ NotificationService.submit()
    ├─ validate payload + channel enabled for tenant
    ├─ idempotency check: (tenantId, idempotencyKey) seen? ─▶ return existing id
    ├─ render not done here (done at dispatch) — store template ref + variables
    ├─ TX BEGIN
    │    persist Notification(state=PENDING)
    │    persist OutboxEntry(state=QUEUED, nextAttemptAt=now)
    │    AuditEvent(PENDING→QUEUED)
    │  TX COMMIT
    └─ return 202 Accepted { notificationId, status=QUEUED }

[async] Scheduler poll ─▶ Dispatcher.dispatch(outboxEntry)
   DeliveryWorker (bounded pool, channel=EMAIL):
     ├─ RateLimitService.tryAcquire(tenant, channel)? 
     │     └─ no  ─▶ state=RATE_LIMITED, re-enqueue (nextAttemptAt += small delay)
     ├─ guard: notification.state already SENT? ─▶ skip (idempotent)
     ├─ state=SENDING (optimistic lock / CAS)  + AuditEvent
     ├─ render template with variables
     ├─ ChannelProvider.send() 
     │     ├─ success ─▶ state=SENT ─▶ (sim callback) DELIVERED + AuditEvent
     │     ├─ transient failure ─▶ state=FAILED_TRANSIENT, schedule retry w/ backoff
     │     └─ permanent failure ─▶ state=FAILED_PERMANENT (terminal) + AuditEvent
     └─ AuditEvent for outcome
```

### 4.2 Scheduled send
```
submit() with scheduledAt in future
  ─▶ persist Notification(state=SCHEDULED), OutboxEntry(nextAttemptAt=scheduledAt)
Scheduler poll only picks rows where nextAttemptAt <= now
  ─▶ at due time, transitions SCHEDULED→QUEUED and dispatches as 4.1
Cancel before due: POST /{id}/cancel ─▶ state=CANCELLED (guarded: only if not yet SENDING)
```

### 4.3 Retry with backoff
```
On FAILED_TRANSIENT:
  attempt++ ; if attempt > maxAttempts ─▶ FAILED_PERMANENT (give up)
  else nextAttemptAt = now + base * 2^(attempt-1) + jitter ; state=QUEUED
  AuditEvent records attempt #, delay, error
Scheduler re-picks when nextAttemptAt <= now. Idempotency guard ensures an already-SENT
unit is never re-sent even if a duplicate retry row is processed.
```

### 4.4 Per-tenant fairness under load
```
Scheduler/queue draw is NOT pure FIFO. Ready rows are grouped by tenant; the dispatcher
draws round-robin (optionally weighted) across tenants so a single high-volume tenant
cannot monopolize a channel's bounded pool. Combined with per-tenant token buckets,
this bounds both share and rate.
```

---

## 5. Data Flow Summary

```
Write path:   API ─(TX)─▶ Notification + Outbox + Audit ──▶ DB
Read path:    Scheduler ──poll──▶ ready Outbox rows ──▶ Dispatcher ──▶ Worker
Update path:  Worker ─(TX, CAS on state)─▶ Notification.state + Audit ──▶ DB
Report path:  ReportController ─▶ query Notification/Audit (tenant-scoped) ─▶ JSON
```

The **DB is the source of truth** even in Kafka mode (Kafka carries the work item; state + audit + idempotency still live in the DB).

---

## 6. RBAC Model

| Capability | Platform Admin | Tenant Admin |
|------------|:-:|:-:|
| Create/manage tenants | ✅ | ❌ |
| Set global limits | ✅ | ❌ |
| Manage own templates | ✅ (any) | ✅ (own tenant) |
| Channel config | ✅ | ✅ (own) |
| Rate policy (≤ global) | ✅ | ✅ (own) |
| Send notifications | ✅ | ✅ (own) |
| View delivery reports | ✅ (any) | ✅ (own) |

- Enforcement: `@PreAuthorize` at method level + **tenant-scoping filter** — every tenant-scoped query is constrained by `tenantId` from the JWT. Cross-tenant access → `403`.

---

## 7. Concurrency & Scaling Story

**Single node (default, in-process)**
- One bounded `ThreadPoolExecutor` per channel; bounded work queue; rejection → re-queue to DB (never drop).
- Scheduler poller pulls batches of ready outbox rows with row-level locking (`SELECT ... FOR UPDATE SKIP LOCKED` semantics on MySQL; emulated on H2) so the same row isn't double-claimed.
- Token buckets in memory, keyed by (tenant, channel), refilled by elapsed time.

**Scale-out (Kafka mode)**
- `KafkaDispatcher` publishes work to **topic-per-channel**, partitioned by `tenantId` (preserves per-tenant ordering + fairness via partition assignment).
- Multiple app instances run consumer groups; bounded consumer concurrency per instance = the "bounded worker pool" at cluster scale.
- Rate limiting becomes distributed — design note in LLD: move token bucket to a shared store (e.g. Redis) when running multi-instance. For the submission, in-process buckets are documented as the single-node default.

**Why this satisfies the brief**
- "Bounded worker pools" → explicit bounded executors / bounded consumer concurrency.
- "High volume concurrently" → async outbox + pools + batch polling.
- "Per-tenant fairness + rate limits" → round-robin draw + token buckets.
- "No duplicate delivery" → DB idempotency key + CAS state guard.
- "Audit trail" → append-only AuditEvent on every transition.

---

## 8. Cross-Cutting Concerns

- **Validation** — Bean Validation (`@Valid`) on DTOs; channel-enabled + template-exists checks in service.
- **Error handling** — `@RestControllerAdvice` → consistent error envelope (`code`, `message`, `details`, `traceId`).
- **Observability** — structured logs with `tenantId`/`notificationId` MDC; counters for sent/failed/retried/rate-limited (Micrometer-ready).
- **Config profiles** — `dev` (H2), `prod` (MySQL); dispatch mode + pool sizes + rate defaults externalized to `application.yml`.
- **API docs** — springdoc OpenAPI / Swagger UI.

---

## 9. Deployment View

```
            ┌─────────────────────────────────────────┐
 dev:       │  Spring Boot app  +  H2 (in-memory)      │   ./mvnw spring-boot:run
            └─────────────────────────────────────────┘

            ┌──────────────┐   ┌──────────────┐   (optional Kafka mode)
 prod:      │ App instance │   │ App instance │   ┌──────────┐  ┌──────────┐
            │  (in-proc or │   │  (kafka      │──▶│  Kafka   │  │  MySQL   │
            │   kafka)     │   │   consumer)  │   └──────────┘  └──────────┘
            └──────┬───────┘   └──────┬───────┘
                   └───────── MySQL ──┘
```

- Default submission runs as a single self-contained app on H2 — no infra needed to evaluate.
- Kafka + MySQL shown as the production topology; gated by config, documented in README.

---

## 10. Open Points Resolved in LLD

- Exact entity columns, indexes, and the unique constraint backing idempotency.
- Full API request/response/error contracts and status codes.
- State-transition table with guards and the optimistic-locking/version strategy.
- Token-bucket parameters and refill math; backoff formula constants.
- `application.yml` config key catalog.
- Test matrix mapping each requirement → test case.

---

## 11. Next Step

Proceed to **`03-LLD.md`**: concrete schemas, API contracts, class-level design, state tables, config keys, and the test matrix — the blueprint the implementation follows.
