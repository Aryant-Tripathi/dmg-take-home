# Flows — Step-by-Step Scenarios

> Companion to `01-PLAN` / `02-HLD` / `03-LLD`. Walks every runtime scenario end-to-end:
> the request, the internal steps, the resulting persistent state, and the audit trail.
> Useful as the script for the recorded video.
>
> Base URL `http://localhost:8080/api/v1`. Seeded accounts:
> platform admin `admin/admin123`, tenant admin `acme-admin/acme123` (tenant id 1,
> sample EMAIL template `welcome` id 1 with `{{name}}`,`{{product}}`, all channels enabled).
>
> Convention used below: `B=http://localhost:8080/api/v1` and
> `TOK=$(curl -s -X POST $B/auth/login -H 'Content-Type: application/json' -d '{"username":"acme-admin","password":"acme123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')`

---

## 0. State machine reference

```
PENDING ──▶ QUEUED ──▶ SENDING ──▶ SENT ──▶ DELIVERED        (happy path)
              ▲           │
   SCHEDULED ─┘           ├──▶ FAILED_TRANSIENT ──▶ (backoff) ──▶ SENDING   (retry)
                          │           └──▶ FAILED_PERMANENT                  (exhausted)
                          └──▶ FAILED_PERMANENT                              (permanent error)
QUEUED/SCHEDULED/RATE_LIMITED/FAILED_TRANSIENT ──▶ RATE_LIMITED ──▶ (requeue) ──▶ SENDING
PENDING/SCHEDULED/QUEUED/RATE_LIMITED/FAILED_TRANSIENT ──▶ CANCELLED         (cancel)
```

Terminal states: `DELIVERED`, `FAILED_PERMANENT`, `CANCELLED`.
"Dispatchable" (poller-eligible) states: `QUEUED`, `SCHEDULED`, `RATE_LIMITED`, `FAILED_TRANSIENT`.
Every transition writes one append-only `audit_event` row.

---

## 1. Authentication (get a JWT)

**Actor:** any user. **Endpoint:** `POST /auth/login`.

Steps:
1. Client posts `{username, password}`.
2. `AuthService` loads the `AppUser`; verifies `enabled` and BCrypt password.
3. On success `JwtService.issue` mints an HS256 JWT with claims `uid`, `role`, and `tid`
   (tenant id; absent for platform admin).
4. Response: `{ token, role, tenantId, expiresAt }`.

```bash
curl -s -X POST $B/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"acme-admin","password":"acme123"}'
```

**Failure:** wrong/disabled credentials → `401 {code: UNAUTHORIZED}`. No token issued.

Every subsequent request carries `Authorization: Bearer <token>`. `JwtAuthFilter` parses it into an
`AuthPrincipal` (userId, tenantId, role) placed in the security context; an invalid/expired token
leaves the context unauthenticated and protected routes return `401`.

---

## 2. Platform-admin: provision a tenant

**Actor:** platform admin. **Role guard:** `@PreAuthorize("hasRole('PLATFORM_ADMIN')")`.

```bash
PTOK=$(curl -s -X POST $B/auth/login -H 'Content-Type: application/json' -d '{"username":"admin","password":"admin123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')
curl -s -X POST $B/tenants -H "Authorization: Bearer $PTOK" -H 'Content-Type: application/json' -d '{"name":"globex"}'
```

Steps: uniqueness check on name → persist `Tenant(status=ACTIVE)` → `201 {id,name,status}`.
Duplicate name → `409 CONFLICT`.

Suspend/activate: `PATCH /tenants/{id} {"status":"SUSPENDED"}`. A suspended tenant cannot submit
(see scenario 7 guard).

Global ceilings: `PUT /admin/global-limits {maxRatePerSecCeiling, maxBurstCeiling, maxRetryAttempts}`.
`maxRetryAttempts` is snapshotted onto each notification at submit time.

---

## 3. Tenant-admin: channel configuration

**Actor:** tenant admin (own tenant only). Channels must be **enabled** before they accept sends.

```bash
curl -s -X PUT $B/channels/EMAIL/config -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -d '{"enabled":true,"settings":"{\"from\":\"no-reply@acme.com\"}"}'
curl -s $B/channels/EMAIL/config -H "Authorization: Bearer $TOK"
```

Steps: upsert `channel_config(tenant,channel)`. The dispatch path calls `requireEnabled`; a disabled
channel rejects submit with `422`.

---

## 4. Tenant-admin: rate-limit policy

```bash
curl -s -X PUT $B/rate-limits -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -d '{"channel":"EMAIL","ratePerSec":20,"burst":40}'
```

Steps: validate `ratePerSec ≤ global ceiling` and `burst ≤ global burst` (else `422`) → upsert
`rate_limit_policy(tenant,channel)`. If no policy exists, the effective rate falls back to
`notification.rate-limit.default-*`. The policy feeds the token bucket in scenario 8.

---

## 5. Tenant-admin: templates (versioning + preview)

```bash
# Create -> version 1, active
curl -s -X POST $B/templates -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -d '{"name":"welcome","channel":"EMAIL","subject":"Hi {{name}}","body":"Welcome to {{product}}, {{name}}!"}'

# Update -> new active version 2, version 1 deactivated (history preserved)
curl -s -X PUT $B/templates/1 -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -d '{"subject":"Hello {{name}}","body":"Welcome aboard {{product}}."}'

# Preview render with sample variables
curl -s -X POST $B/templates/1/preview -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -d '{"variables":{"name":"Sam","product":"Notif"}}'

# Soft delete (deactivate)
curl -s -X DELETE $B/templates/1 -H "Authorization: Bearer $TOK"
```

Steps: `POST`/`PUT` compute the next version, deactivate the prior active row, insert a new active
row. `preview` renders subject+body via `TemplateRenderer`; a missing variable → `400`.

---

## 6. Submit — immediate, template-based (happy path)

**Actor:** tenant admin. **Endpoint:** `POST /notifications` (`202 Accepted`).

```bash
curl -s -X POST $B/notifications -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: order-42' \
  -d '{"channel":"EMAIL","recipients":["a@x.com","b@x.com"],"templateId":1,
       "variables":{"name":"Sam","product":"Notif"}}'
```

Intake steps (all in one DB transaction):
1. Resolve idempotency key (header or body, else generated UUID) → this is the `batchId`.
2. **Idempotent replay check:** if a batch with this id already exists, return it unchanged (no new rows).
3. Guard: tenant `ACTIVE`; channel `enabled`.
4. Resolve content: template’s subject/body (template channel must match) — or raw body (scenario 11).
5. **Render eagerly** with variables → missing variable aborts the whole submit with `400`.
6. Fan out: one `notification` row per distinct recipient, each with
   `idempotencyKey = batchId + "::" + recipient`, `state=PENDING`, `maxAttempts` snapshotted,
   `nextAttemptAt=now`.
7. Transition `PENDING → QUEUED` (audit "accepted").
8. Response `202 { batchId, notifications:[{id,recipient,state:QUEUED}] }`.

Async dispatch (scenario 8) then drives each row `QUEUED → SENDING → SENT → DELIVERED`.

Verify:
```bash
curl -s $B/notifications/1 -H "Authorization: Bearer $TOK"   # state + full audit history
```
Audit history for a delivered unit: `PENDING→QUEUED`, `QUEUED→SENDING` (attempt 1),
`SENDING→SENT`, `SENT→DELIVERED`.

---

## 7. Submit — guard failures

| Scenario | Trigger | Result |
|----------|---------|--------|
| Suspended tenant | tenant `status=SUSPENDED` | `422 BUSINESS_RULE` |
| Disabled channel | channel config `enabled=false` | `422` "Channel not enabled" |
| Missing template variable | template needs `{{product}}`, not supplied | `400 VALIDATION_ERROR` (variable name listed) |
| Empty recipients | `recipients:[]` | `400` |
| Neither template nor body | no `templateId`, blank `rawBody` | `400` |
| Template channel mismatch | `templateId` is SMS, request EMAIL | `422` |

No rows are persisted on a guard failure (single transaction rolls back).

---

## 8. Async dispatch lifecycle (the engine)

Runs continuously while the app is up (`DispatchScheduler.poll`, `@Scheduled` every
`poll-interval-ms`):

1. **Poll** ready rows: `state ∈ dispatchable AND next_attempt_at <= now`, ordered by
   `next_attempt_at`, capped at `batch-size`.
2. **Fairness:** group ready rows by tenant, draw round-robin (`fairOrder`) so one noisy tenant
   cannot monopolise a channel.
3. For each row, in order:
   a. **Rate limit:** `RateLimitService.tryAcquire(tenant, channel)`.
      - no token → `markRateLimited` (state `RATE_LIMITED`, `next_attempt_at = now + requeue-ms`,
        audit) → skip (scenario 9).
      - token granted → continue.
   b. **Claim:** single conditional `UPDATE … SET state=SENDING, attempt_count+1
      WHERE id=? AND state IN (dispatchable)`. Rows-affected `1` = won, `0` = already taken
      (scenario 12). Winner records an `ATTEMPT` audit.
   c. **Dispatch:** hand the `OutgoingMessage` to the `Dispatcher` (pool / kafka mode).
4. **Worker** (`DeliveryWorker`, pool thread, no DB transaction held during the call):
   `ChannelProvider.send()` → outcome.
   - OK → `completeSuccess`: `SENDING→SENT→DELIVERED` (audit each).
   - transient → `completeFailure`: scenario 10.
   - permanent → `completeFailure`: `SENDING→FAILED_PERMANENT` (terminal).

The slow provider call happens off-transaction; only the short state mutations are transactional.

---

## 9. Rate-limited under burst

**Setup:** low policy (e.g. `ratePerSec=2, burst=1`), submit 5 recipients at once.

Steps: the first tick grants ~`burst` tokens; the rest transition `→ RATE_LIMITED` with a short
`next_attempt_at` push-out. Subsequent ticks refill the bucket and re-pick the rate-limited rows,
draining them over time. **Nothing is dropped.**

Observe: some units show a `RATE_LIMITED` audit event; all eventually reach `DELIVERED`.
(Covered by `RateLimitIT`.)

---

## 10. Transient failure → retry with backoff → exhaustion

**Setup:** provider returns transient (`notification.mock.failure-rate=1.0`), `maxRetryAttempts=2`.

Per attempt:
1. `SENDING` → provider transient failure.
2. `completeFailure`: if `attempt_count < maxAttempts` → `FAILED_TRANSIENT`,
   `next_attempt_at = now + backoff(attempt)` where
   `backoff = min(cap, base·2^(attempt-1)) + jitter`; audit records the delay.
3. Poller re-picks the row when due → new `SENDING` attempt.
4. When `attempt_count >= maxAttempts` → `FAILED_PERMANENT` (terminal).

Result for maxAttempts=2: `attempt_count=2`, audit shows a `FAILED_TRANSIENT` then a
`FAILED_PERMANENT`. (Covered by `RetryIT`.) A transient error that later succeeds instead ends at
`DELIVERED`.

---

## 11. Permanent failure (no retry) and raw-body sends

**Permanent:** provider returns permanent (`permanent-failure-rate=1.0`) → `SENDING →
FAILED_PERMANENT` immediately, `attempt_count=1`, no `FAILED_TRANSIENT`. (Covered by
`PermanentFailureIT`.)

**Raw body (no template):** supply `rawBody` (+ optional `subject`) instead of `templateId`;
`{{variables}}` in the raw body are still rendered at submit.

```bash
curl -s -X POST $B/notifications -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: raw-1' \
  -d '{"channel":"SMS","recipients":["+15550100"],"rawBody":"Hi {{name}}","variables":{"name":"Sam"}}'
```

---

## 12. Idempotency & no-duplicate delivery

**Duplicate submit:** re-POST with the same `Idempotency-Key` → the existing batch is returned, no
new rows created (scenario 6 step 2). The unique `(tenant_id, idempotency_key)` constraint backs this.

**Concurrent dispatch:** two workers racing the same row both run the conditional claim `UPDATE`;
the DB lets exactly one match `state IN (dispatchable)`, so exactly one wins (the other gets
rows-affected `0` and stops). Completion also only proceeds while `SENDING`, so a unit already
`SENT` can never be delivered twice. (Covered by `ClaimConcurrencyIT`.)

---

## 13. Scheduled send & cancellation

**Scheduled:** include a future `scheduledAt`. Intake persists `state=SCHEDULED`,
`next_attempt_at=scheduledAt`. The poller ignores it until due, then it flows like an immediate send.

```bash
curl -s -X POST $B/notifications -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: sched-1' \
  -d '{"channel":"EMAIL","recipients":["s@x.com"],"templateId":1,
       "variables":{"name":"Sam","product":"Notif"},"scheduledAt":"2999-01-01T00:00:00Z"}'
```

**Cancel:** `POST /notifications/{id}/cancel`. Allowed from `PENDING/SCHEDULED/QUEUED/RATE_LIMITED/
FAILED_TRANSIENT` → `CANCELLED` (terminal, audited). Once `SENDING`/`SENT`, cancel is rejected with
`422` (the state machine forbids the transition).

---

## 14. Per-tenant fairness

When many tenants have ready work, the poller interleaves them round-robin rather than FIFO. Example:
tenant A has 4 ready rows and tenant B has 1 — `fairOrder` yields `A,B,A,A,A`, so B is served in the
first round instead of waiting behind A's backlog. Combined with per-tenant token buckets, this
bounds both share and rate per tenant. (Covered by `DispatchSchedulerFairnessTest`.)

---

## 15. Delivery reports

**Actor:** tenant admin (own tenant) or platform admin (optional `tenantId`, omitted = all).

```bash
curl -s "$B/reports/deliveries?channel=EMAIL&state=DELIVERED&page=0&size=20" -H "Authorization: Bearer $TOK"
```

Returns a page of items plus a per-state `summary` map honouring the same filters. Use it to see
counts of `DELIVERED` / `FAILED_PERMANENT` / `RATE_LIMITED` / etc.

---

## 16. RBAC & tenant isolation

| Scenario | Result |
|----------|--------|
| No / invalid / expired token on a protected route | `401 UNAUTHORIZED` |
| Tenant admin calls a platform-only route (`/tenants`, `/admin/**`) | `403 FORBIDDEN` |
| Tenant admin reads another tenant's notification | `404 NOT_FOUND` (scoped query) |
| Platform admin reads any tenant's report | allowed |

Enforcement: `@PreAuthorize` on controllers + tenant id taken from the JWT (never from the client),
so a tenant admin cannot act outside its own tenant. (Covered by `RbacIT`.)

---

## 17. Dispatch backend modes

**In-process (default, `notification.dispatch.mode=inprocess`):** bounded `ThreadPoolExecutor` per
channel; a full queue applies back-pressure (CallerRuns) — never drops.

**Kafka mode (`mode=kafka`):** `SimulatedBrokerDispatcher` — topic-per-channel bounded queues +
consumer threads, an in-JVM stand-in with the same produce/consume semantics (real `spring-kafka`
wiring documented inline; kafka-clients 4.x was unavailable offline).

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments="--notification.dispatch.mode=kafka"
```

Behaviour and outcomes are identical from the API's perspective; only the transport between claim and
worker changes. This demonstrates the `Dispatcher` seam and config-driven backend selection.

---

## 18. Error envelope (all failures)

Every error returns:

```json
{ "code": "VALIDATION_ERROR", "message": "...", "details": ["field: reason"], "traceId": "ab12cd34", "timestamp": "..." }
```

Codes → HTTP: `VALIDATION_ERROR`→400, `UNAUTHORIZED`→401, `FORBIDDEN`→403, `NOT_FOUND`→404,
`CONFLICT`→409, `BUSINESS_RULE`→422, `INTERNAL_ERROR`→500.
```
