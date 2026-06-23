# Low-Level Design (LLD) — Multi-Tenant Notification Service

> Implementation blueprint. Builds on `01-PLAN.md` + `02-HLD.md`. Concrete schemas, API contracts, class designs, state tables, config keys, and the test matrix. The implementation follows this document.

---

## 1. Data Model

### 1.1 Enumerations
```
Role            : PLATFORM_ADMIN, TENANT_ADMIN
Channel         : EMAIL, SMS, PUSH, IN_APP
TenantStatus    : ACTIVE, SUSPENDED
NotificationState (delivery state machine):
   PENDING, SCHEDULED, QUEUED, SENDING, SENT, DELIVERED,
   RATE_LIMITED, FAILED_TRANSIENT, FAILED_PERMANENT, CANCELLED
FailureType     : TRANSIENT, PERMANENT
AuditEventType  : STATE_TRANSITION, ATTEMPT, RATE_LIMITED, CANCELLED
```

### 1.2 Tables (JPA entities; Flyway-managed DDL)

**tenant**
| col | type | notes |
|-----|------|-------|
| id | BIGINT PK | |
| name | VARCHAR(120) | unique |
| status | VARCHAR(20) | TenantStatus |
| created_at / updated_at | TIMESTAMP | |

**app_user**
| id PK · tenant_id FK (null for platform admin) · username (unique) · password_hash · role · enabled · timestamps |

**global_limit** (singleton row, platform-admin managed)
| id PK · max_rate_per_sec_ceiling INT · max_burst_ceiling INT · max_retry_attempts INT · updated_at |

**rate_limit_policy** (per tenant+channel)
| id PK · tenant_id FK · channel · rate_per_sec INT · burst INT · timestamps · UNIQUE(tenant_id, channel) |
> Validation: rate_per_sec ≤ global ceiling, burst ≤ global burst ceiling.

**channel_config** (per tenant+channel)
| id PK · tenant_id FK · channel · enabled BOOL · settings_json TEXT · timestamps · UNIQUE(tenant_id, channel) |

**template**
| id PK · tenant_id FK · name · channel · version INT · subject (nullable, email) · body TEXT · active BOOL · timestamps · UNIQUE(tenant_id, name, channel, version) |
> New PUT creates a new version; `active` flips to newest. Body holds `{{var}}` placeholders.

**notification** (the delivery unit; one row per recipient send)
| col | type | notes |
|-----|------|-------|
| id | BIGINT PK | |
| tenant_id | FK | indexed |
| channel | VARCHAR | |
| recipient | VARCHAR(320) | email/phone/device/userId |
| template_id | FK nullable | nullable if raw body supplied |
| variables_json | TEXT | substitution map |
| rendered_subject | VARCHAR nullable | filled at dispatch |
| rendered_body | TEXT nullable | filled at dispatch |
| state | VARCHAR(20) | NotificationState, indexed |
| attempt_count | INT | default 0 |
| max_attempts | INT | snapshot of policy |
| scheduled_at | TIMESTAMP nullable | future = scheduled |
| next_attempt_at | TIMESTAMP | poll key, indexed |
| last_error | VARCHAR(500) nullable | |
| idempotency_key | VARCHAR(120) | |
| version | BIGINT | `@Version` optimistic lock |
| created_at / updated_at | TIMESTAMP | |

Indexes: `(state, next_attempt_at)` for the poller; `(tenant_id, idempotency_key)` UNIQUE for dedupe; `(tenant_id, channel, created_at)` for reports.

> **Outbox note**: rather than a separate outbox table, the `notification` row *is* the queue — `state ∈ {QUEUED, SCHEDULED, RATE_LIMITED, FAILED_TRANSIENT}` with `next_attempt_at <= now` defines "ready". This keeps one source of truth and makes the idempotency guard trivial. (A split outbox table is the alternative; documented as a variant.)

**audit_event** (append-only)
| id PK · notification_id FK (nullable for admin actions) · tenant_id · event_type · from_state · to_state · attempt_no · channel · message VARCHAR(500) · created_at | — no updates/deletes ever.

---

## 2. State Machine (transition table)

| From | Event | To | Guard | Side effects |
|------|-------|----|----|----|
| — | submit (immediate) | QUEUED | channel enabled, valid | persist + audit |
| — | submit (future) | SCHEDULED | scheduledAt > now | persist + audit |
| SCHEDULED | due (poll) | QUEUED | next_attempt_at ≤ now | audit |
| QUEUED | claim | SENDING | CAS on version | audit ATTEMPT start |
| SENDING | provider ok | SENT | — | audit |
| SENT | sim receipt | DELIVERED | — | audit (terminal) |
| SENDING | transient fail | FAILED_TRANSIENT | — | set error, audit |
| FAILED_TRANSIENT | backoff | QUEUED | attempt ≤ max | next_attempt_at = backoff; audit |
| FAILED_TRANSIENT | exhausted | FAILED_PERMANENT | attempt > max | terminal; audit |
| SENDING | permanent fail | FAILED_PERMANENT | — | terminal; audit |
| QUEUED/SENDING | no rate token | RATE_LIMITED | bucket empty | re-enqueue small delay; audit |
| RATE_LIMITED | retry | QUEUED | token available | audit |
| PENDING/SCHEDULED/QUEUED | cancel | CANCELLED | not yet SENDING/SENT | terminal; audit |

**Idempotency/no-duplicate guard**: claim transition `QUEUED → SENDING` uses optimistic locking (`@Version`); a worker that loses the CAS aborts. Any unit already in `{SENT, DELIVERED, FAILED_PERMANENT, CANCELLED}` is skipped on claim. Dedupe at intake via `UNIQUE(tenant_id, idempotency_key)`.

---

## 3. API Contracts

Base path `/api/v1`. All non-auth endpoints require `Authorization: Bearer <jwt>`. Error envelope:
```json
{ "code": "VALIDATION_ERROR", "message": "...", "details": [ ... ], "traceId": "..." }
```
Status codes: `200/201/202` success, `400` validation, `401` no/invalid token, `403` RBAC/cross-tenant, `404` not found, `409` conflict (dup idempotency w/ different body), `422` business rule, `429` (reserved), `500`.

### 3.1 Auth
```
POST /auth/login
  req:  { "username": "...", "password": "..." }
  res:  200 { "token": "...", "role": "TENANT_ADMIN", "tenantId": 12, "expiresAt": "..." }
```

### 3.2 Tenants (PLATFORM_ADMIN)
```
POST   /tenants                 { name } -> 201 { id, name, status }
GET    /tenants                 -> 200 [ ... ]
GET    /tenants/{id}            -> 200 { ... }
PATCH  /tenants/{id}            { status } -> 200
```

### 3.3 Global limits (PLATFORM_ADMIN)
```
GET /admin/global-limits
PUT /admin/global-limits  { maxRatePerSecCeiling, maxBurstCeiling, maxRetryAttempts }
```

### 3.4 Templates (TENANT_ADMIN, own tenant)
```
POST   /templates    { name, channel, subject?, body }      -> 201 { id, version }
GET    /templates    ?channel=&name=                        -> 200 [ ... ]
GET    /templates/{id}                                      -> 200
PUT    /templates/{id}  { subject?, body }  (new version)   -> 200 { id, version }
DELETE /templates/{id}  (soft: active=false)               -> 204
POST   /templates/{id}/preview { variables }                -> 200 { renderedSubject, renderedBody }
```

### 3.5 Channel config + rate policy (TENANT_ADMIN, own tenant)
```
GET /channels/{channel}/config
PUT /channels/{channel}/config  { enabled, settings }
GET /rate-limits
PUT /rate-limits  { channel, ratePerSec, burst }   (≤ global ceiling, else 422)
```

### 3.6 Notifications (send flow)
```
POST /notifications
  headers: Idempotency-Key: <client-key>   (also accepted in body)
  req: {
    "channel": "EMAIL",
    "recipients": ["a@x.com","b@x.com"],     // fan-out -> one notification row each
    "templateId": 5,                          // OR
    "rawBody": "...", "subject": "...",        // raw send (no template)
    "variables": { "name": "Sam" },
    "scheduledAt": "2026-07-01T10:00:00Z"      // optional; absent = immediate
  }
  res: 202 { "batchId": "...", "notifications": [ { id, recipient, status } ] }

GET  /notifications/{id}          -> 200 { id, state, attemptCount, lastError, history:[audit] }
POST /notifications/{id}/cancel   -> 200 { id, state: CANCELLED }  (or 422 if too late)
```

### 3.7 Reports (TENANT_ADMIN own / PLATFORM_ADMIN any)
```
GET /reports/deliveries
   ?channel=&state=&from=&to=&page=&size=
   -> 200 { page, total, items:[ {id, channel, recipient, state, attemptCount, createdAt} ],
            summary:{ sent, delivered, failed, retried, rateLimited } }
```

---

## 4. Class Design (per package)

### 4.1 `security`
- `JwtAuthFilter` — parses bearer token, builds `Authentication` with role + `TenantContext`.
- `TenantContext` (request-scoped) — `userId`, `tenantId`, `role`. Source for tenant-scoped queries.
- `JwtService` — issue/verify (HS256, configurable secret + TTL).
- `@PreAuthorize("hasRole('PLATFORM_ADMIN')")` etc. on controller methods.
- `TenantGuard` helper — asserts `pathTenantId == context.tenantId` for tenant-scoped resources.

### 4.2 `channel`
```java
interface ChannelProvider {
    Channel channel();
    DeliveryResult send(OutgoingMessage msg);   // OK | TRANSIENT | PERMANENT
}
class MockEmailProvider implements ChannelProvider { ... }  // + Sms/Push/InApp
class ChannelProviderRegistry {                 // Factory/Registry
    ChannelProvider get(Channel c);             // resolves by enum
}
record DeliveryResult(Status status, String detail) {}
```
Mock providers read `failureRate` + `latencyMs` from config to simulate behavior; deterministic seed option for tests.

### 4.3 `template`
- `TemplateService` — CRUD, versioning, active-flag management, ownership checks.
- `TemplateRenderer` — `{{var}}` substitution; **strict mode** → missing variable = `400`. Returns rendered subject+body.

### 4.4 `ratelimit`
```java
class TokenBucket { boolean tryAcquire(); }      // refill by elapsed nanos
class RateLimitService {
    boolean tryAcquire(long tenantId, Channel c); // ConcurrentHashMap<(tenant,channel),Bucket>
}
```
Bucket params from `rate_limit_policy` (fallback to config defaults). Thread-safe; refill computed on access.

### 4.5 `notification`
- `NotificationService.submit(request, ctx)` — validate → dedupe → fan-out per recipient → persist (TX) → audit. Returns batch.
- `NotificationService.getStatus(id, ctx)` / `cancel(id, ctx)`.
- `StateMachine` — `transition(notification, event)` enforcing the table in §2; throws on illegal transitions.

### 4.6 `dispatch`
```java
interface Dispatcher { void start(); void submit(Notification n); }
class InProcessDispatcher implements Dispatcher {
    Map<Channel, ThreadPoolExecutor> pools;       // bounded pool + bounded queue per channel
    // rejectedExecution -> mark RATE_LIMITED/re-queue (never drop)
}
class KafkaDispatcher implements Dispatcher { ... } // topic-per-channel, partition by tenantId
class DispatchScheduler {                           // @Scheduled(fixedDelay)
    // claim batch: state in (QUEUED,SCHEDULED,RATE_LIMITED,FAILED_TRANSIENT)
    //              AND next_attempt_at <= now, FOR UPDATE SKIP LOCKED
    // fairness: group ready rows by tenant, round-robin draw
    // hand each to Dispatcher
}
class DeliveryWorker {                              // runs in pool thread
    // rate-limit -> claim(CAS to SENDING) -> render -> provider.send -> outcome+audit
    // transient -> backoff schedule; permanent -> terminal
}
class BackoffPolicy { Duration next(int attempt); } // base * 2^(attempt-1) + jitter, capped
```
Bean wiring: `@ConditionalOnProperty(name="notification.dispatch.mode", havingValue="inprocess"|"kafka")`.

### 4.7 `audit`
- `AuditService.record(notification, fromState, toState, type, msg)` — append-only insert. Called inside the same TX as the state change.

### 4.8 `common`
- `GlobalExceptionHandler` (`@RestControllerAdvice`) → error envelope.
- DTOs + Bean Validation annotations; `PageResponse<T>`; error `code` enum.

---

## 5. Concurrency & Correctness Details

- **Claim safety**: `DispatchScheduler` selects ready rows with `SKIP LOCKED` (MySQL); on H2, fallback = short transactional `UPDATE ... SET state=SENDING WHERE id=? AND version=?` guarded by `@Version` so only one worker wins.
- **No duplicate send**: a unit reaching `SENT` can never re-enter `SENDING` (guard in §2). Idempotency key blocks duplicate intake.
- **Bounded pools**: `ThreadPoolExecutor(core, max, keepAlive, ArrayBlockingQueue(capacity), CallerRunsOrReject)`. Rejection → re-queue to DB with small delay (back-pressure, no loss).
- **Fairness**: ready set grouped by tenant; round-robin (optionally weighted by tenant priority) before submitting to pools.
- **Backoff**: `min(cap, base * 2^(attempt-1)) + random(0..jitter)`; defaults base=2s, cap=5m, jitter=1s, maxAttempts=5.
- **Scheduler cadence**: `fixedDelay` poll (default 1s), batch size capped (default 200) to bound per-tick work.

---

## 6. `application.yml` Config Catalog

```yaml
notification:
  dispatch:
    mode: inprocess          # inprocess | kafka
    poll-interval-ms: 1000
    batch-size: 200
  pools:                     # per-channel bounded worker pools
    email:  { core: 4, max: 8,  queue-capacity: 1000 }
    sms:    { core: 4, max: 8,  queue-capacity: 1000 }
    push:   { core: 4, max: 8,  queue-capacity: 1000 }
    in-app: { core: 2, max: 4,  queue-capacity: 1000 }
  retry:
    base-ms: 2000
    cap-ms: 300000
    jitter-ms: 1000
    max-attempts: 5
  rate-limit:
    default-rate-per-sec: 50
    default-burst: 100
  mock:
    failure-rate: 0.1        # simulated transient failures
    latency-ms: 20
security:
  jwt:
    secret: ${JWT_SECRET:dev-secret-change-me}
    ttl-minutes: 60
spring:
  profiles: dev              # dev=H2, prod=MySQL
kafka:                       # used only when dispatch.mode=kafka
  bootstrap-servers: localhost:9092
  topic-prefix: notif.
```

---

## 7. Test Matrix (requirement → test)

| Requirement | Test type | Test |
|-------------|-----------|------|
| Template var substitution | unit | renderer fills vars; missing var → 400 |
| Rate limit token bucket | unit | acquire/refill math; burst then throttle |
| Backoff calc | unit | exponential + cap + jitter bounds |
| State transitions | unit | each legal transition; illegal throws |
| Idempotency guard | unit/integration | dup idempotency-key → same id, single send |
| Immediate send flow | integration | submit → QUEUED → SENT → DELIVERED |
| Scheduled send | integration | future scheduledAt not sent early; sent at due |
| Retry on transient | integration | flaky mock → retries → eventually SENT |
| Permanent failure | integration | permanent mock → FAILED_PERMANENT, no retry |
| Rate limit under burst | integration | burst > limit → some RATE_LIMITED then drained |
| Per-tenant fairness | concurrency | 2 tenants, 1 noisy → both progress, no starvation |
| No duplicate delivery | concurrency | parallel workers on same row → exactly one SENT |
| RBAC role | integration | tenant-admin hits admin route → 403 |
| RBAC tenant scoping | integration | tenant A reads tenant B resource → 403/404 |
| Validation | integration | bad payload → 400 envelope |
| Audit trail | integration | every transition produces an audit row |

---

## 8. Implementation Order (maps to PLAN §11 phases)

1. Add deps (JPA, validation, security/jwt, flyway, springdoc, optional kafka). `application.yml`, profiles, Flyway baseline.
2. Entities + repositories + Flyway DDL.
3. Security: JwtService, JwtAuthFilter, TenantContext, login, seed users.
4. Tenant + global-limit + channel-config + rate-policy CRUD (admin/tenant-admin).
5. Template CRUD + renderer + preview.
6. Notification intake (submit/get/cancel) + state machine + audit.
7. Dispatch: in-process pools + scheduler + workers + mock providers + backoff + rate limit + fairness.
8. Reports.
9. Kafka dispatcher behind config.
10. Tests per §7 + README + finalize docs.

---

## 9. README Checklist (submission requirement)

- Overview + architecture summary (link this doc set).
- Run instructions (dev H2 quickstart; prod MySQL; optional Kafka).
- Auth + seed credentials for each role.
- Full assumption list (mirrors PLAN §9).
- API reference (or Swagger UI link).
- Design-decision rationale + trade-offs (incl. single-node rate-limit caveat).
- Test instructions + coverage of the matrix.
- Include CLAUDE.md, skills, and raw AI dev files per submission rules.
```
