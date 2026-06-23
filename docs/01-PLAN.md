# Project Plan — Multi-Tenant Notification Service

> Living planning document. Drives the HLD (`02-HLD.md`), LLD (`03-LLD.md`), and implementation.
> This is the document walked through first in the recorded video.

---

## 1. Problem Restatement

Build a **multi-tenant notification service** that:

- Sends across **multiple channels**: email, SMS, push, in-app.
- Supports **tenant-defined templates** with variable substitution.
- Supports **immediate** and **scheduled** sends.
- Enforces **per-tenant rate limiting** and **fairness** under load.
- **Retries** transient failures with **backoff**.
- **Avoids duplicate deliveries** on retry (idempotency).
- Dispatches **high volumes concurrently** using **bounded worker pools**.
- Persists **delivery state transitions + retry attempts** with an **audit trail**.
- Enforces **RBAC** for two roles: **platform admin** and **tenant admin**.

The brief is intentionally open-ended; scoping is itself evaluated. We interpret generously and aim for a **feature-rich, production-shaped** submission (breadth *and* depth).

---

## 2. Locked Scoping Decisions

| Area | Decision | Rationale |
|------|----------|-----------|
| **Channel providers** | Mock/stub adapters behind a `ChannelProvider` interface, with configurable simulated latency + failure rate. | No external creds, deterministic tests, fully demoable. Real providers (SendGrid/Twilio/FCM) swap in later without touching core. |
| **Async dispatch** | **Default: in-process bounded worker pools** (one bounded `ExecutorService` per channel) fed by a **DB-backed outbox/queue**. Abstracted behind a `Dispatcher` / `NotificationQueue` interface so a **Kafka** implementation can be selected via `application.yml` config. | Matches the brief's explicit "bounded worker pools" wording, runs with zero infra, and still demonstrates a scale-out path. Strategy pattern + config-driven bean selection. |
| **Scheduling** | Spring `@Scheduled` poller scanning for *due* and *retry-ready* jobs in the DB. | Self-contained, survives restarts (state in DB), no Quartz/cron infra. |
| **Auth / RBAC** | **Spring Security + JWT**. Role claims (`PLATFORM_ADMIN`, `TENANT_ADMIN`), method-level `@PreAuthorize`, tenant scoping derived from the token. | Production-shaped, fully testable, strong RBAC story. |
| **Database** | H2 (in-memory) for dev/tests; MySQL profile for "prod" (both drivers already on classpath). Flyway for schema migrations. | Already wired in `pom.xml`; Flyway gives versioned, reviewable schema. |
| **Persistence layer** | Spring Data JPA. | Fast, standard, integrates with `@Transactional` for state-transition atomicity. |
| **Ambition** | Feature-rich, prod-shaped: all 4 channels, templates, scheduling, rate limiting, retry/backoff, idempotency, audit trail, RBAC, unit + integration tests. | Maximizes the breadth/depth evaluation axis. |

---

## 3. Core Domain Entities (first cut — refined in LLD)

- **Tenant** — the customer org. Holds status and global config.
- **User** — belongs to a tenant (or is a platform admin); carries role for RBAC.
- **GlobalLimit** — platform-admin-managed global guardrails (e.g. max rate per tenant ceiling).
- **RateLimitPolicy** — per-tenant, per-channel rate config (e.g. tokens/sec, burst).
- **ChannelConfig** — per-tenant per-channel enable/disable + provider settings.
- **Template** — tenant-owned, channel-specific, with a body containing `{{variables}}`; versioned.
- **NotificationRequest** — a logical send request (tenant, channel, recipient(s), template ref, variables, scheduledAt, **idempotencyKey**).
- **Notification / DeliveryAttempt** — the materialized per-recipient delivery unit; carries state machine + retry count + next-attempt time.
- **DeliveryEvent / AuditLog** — append-only record of every state transition and attempt outcome.

### Delivery state machine (first cut)
```
PENDING ─▶ QUEUED ─▶ SENDING ─▶ SENT ─▶ DELIVERED
                         │
                         ├─▶ FAILED_TRANSIENT ─▶ (backoff) ─▶ QUEUED   (retry, bounded)
                         └─▶ FAILED_PERMANENT  (terminal)
                  SCHEDULED ─▶ QUEUED (when due)
                  RATE_LIMITED ─▶ QUEUED (re-enqueue)
                  CANCELLED (terminal)
```
Every transition writes an audit event.

---

## 4. Core API Surface (first cut — detailed in HLD/LLD)

**Platform admin**
- `POST /api/v1/tenants`, `GET/PATCH /api/v1/tenants/{id}` — manage tenants.
- `PUT /api/v1/admin/global-limits` — global rate ceilings.

**Tenant admin**
- `POST/GET/PUT/DELETE /api/v1/templates` — manage templates (versioned).
- `PUT/GET /api/v1/channels/{channel}/config` — channel configuration.
- `PUT/GET /api/v1/rate-limits` — per-channel rate policy (within global ceiling).
- `GET /api/v1/reports/deliveries` — delivery reports (filter by status/channel/time).

**Send flow (tenant-scoped)**
- `POST /api/v1/notifications` — submit immediate or scheduled send; accepts `Idempotency-Key`.
- `GET /api/v1/notifications/{id}` — status + attempt history.
- `POST /api/v1/notifications/{id}/cancel` — cancel a scheduled/pending send.

**Auth**
- `POST /api/v1/auth/login` — issue JWT.

---

## 5. Key Mechanisms (the "depth" the eval rewards)

1. **Bounded worker pools** — per-channel bounded `ThreadPoolExecutor` with bounded queue + rejection policy (re-queue to DB, never drop). Pool sizes configurable.
2. **Per-tenant rate limiting** — token-bucket per (tenant, channel). A request that can't acquire a token is re-enqueued (`RATE_LIMITED`), not dropped.
3. **Per-tenant fairness** — round-robin / weighted draw across tenants when pulling from the queue so one noisy tenant can't starve others.
4. **Retry with backoff** — exponential backoff + jitter, bounded max attempts; transient vs permanent failure classification from the channel adapter.
5. **Idempotency / no duplicate delivery** — `idempotencyKey` unique per tenant; dispatch guarded by optimistic locking / DB state check so a retry never double-sends an already-`SENT` unit.
6. **Audit trail** — append-only event log for every transition; immutable.
7. **Pluggable dispatch backend** — `Dispatcher` interface; `InProcessDispatcher` (default) and `KafkaDispatcher` selected via config.

---

## 6. Design Patterns To Apply

- **Strategy** — `ChannelProvider` per channel; `Dispatcher` backend (in-process vs Kafka).
- **Factory / Registry** — resolve `ChannelProvider` by channel enum.
- **Template Method / chain** — send pipeline (validate → render → rate-limit → dispatch → record).
- **State** — delivery state machine with guarded transitions.
- **Outbox** — DB-backed queue for reliable async handoff + idempotency.
- **Repository / Service layering** — controller → service → repository, DTO boundaries.
- **Builder** — DTOs/entities via Lombok `@Builder`.

---

## 7. Module / Package Layout (target)

```
org.learn.dmgtakehome
├── config        # security, async pools, web, openapi
├── security      # JWT filter, RBAC, tenant context
├── tenant        # tenant + global limits
├── template      # templates + rendering engine
├── channel       # ChannelProvider interface + mock adapters + registry
├── notification  # request intake, Notification entity, state machine, controller/service
├── dispatch      # Dispatcher interface, in-process pools, Kafka impl, scheduler poller
├── ratelimit     # token bucket + fairness
├── audit         # event log
└── common        # errors, DTOs, validation, pagination
```

---

## 8. Testing Strategy

- **Unit**: template rendering, rate-limit token bucket, backoff calculation, state-machine transitions, idempotency guard, RBAC checks.
- **Integration** (`@SpringBootTest` on H2): full send flow (immediate + scheduled), retry path with a flaky mock adapter, duplicate-delivery prevention, rate-limit enforcement under burst, RBAC (403 for wrong role / cross-tenant access).
- **Concurrency**: burst-load test asserting fairness + no duplicate sends + bounded pool behavior.

---

## 9. Assumptions (mirrored into README)

- Mock channel adapters simulate provider behavior; "DELIVERED" is simulated via callback/poll.
- Single-node deployment for the in-process dispatcher; Kafka mode is the horizontal-scale story.
- Recipients are supplied in the request (no contact-book/subscription management).
- Template variables are flat key/value; rendering is string substitution with missing-var validation.
- Delivery receipts from real providers are out of scope (simulated).

---

## 10. Out of Scope (explicit)

- Real provider integrations and billing.
- Contact/subscription management, unsubscribe handling, localization.
- Multi-region, HA clustering of the in-process dispatcher.
- UI / dashboards (reports are JSON APIs only).

---

## 11. Delivery Phases (commit-friendly milestones)

1. **Foundation** — config, profiles, Flyway baseline, JWT security, tenant/user entities, RBAC.
2. **Templates** — CRUD + rendering engine + validation.
3. **Send intake** — `NotificationRequest` API, validation, idempotency, persistence, state machine.
4. **Dispatch core** — in-process bounded pools, mock channel adapters, audit events.
5. **Rate limit + fairness** — token bucket, per-tenant fair scheduling.
6. **Retry + scheduling** — backoff, scheduled-send poller, retry poller.
7. **Reports + admin** — delivery reports, global limits.
8. **Kafka mode** — `KafkaDispatcher` behind config flag.
9. **Tests + docs** — integration/concurrency tests, README, this doc set finalized.

---

## 12. Next Steps

1. Review/confirm this plan.
2. Produce **`02-HLD.md`** — system context, component diagram, request/dispatch sequence flows, data flow, deployment, scaling story.
3. Produce **`03-LLD.md`** — concrete entity schemas, API contracts (request/response/errors), class designs, state-transition tables, config keys, package-by-package detail.
4. Implement per the phases above with frequent commits.
