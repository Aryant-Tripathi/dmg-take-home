# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Multi-tenant notification service (Spring Boot 4.1.0, Java 17). Dispatches email/SMS/push/in-app
notifications with tenant templates, scheduled/immediate sends, per-tenant rate limiting + fairness,
retry-with-backoff, idempotent delivery, and an append-only audit trail. Two roles: platform admin
and tenant admin. Runs self-contained on in-memory H2.

Design intent is documented in `docs/01-PLAN.md` → `docs/02-HLD.md` → `docs/03-LLD.md`; `README.md`
documents the as-built system and where it deviates from the LLD.

## Commands

```bash
./mvnw spring-boot:run                      # run (dev profile, H2, port 8080)
./mvnw test                                 # unit tests (surefire, *Test)
./mvnw verify                               # unit + integration tests (failsafe, *IT)
./mvnw test -Dtest=ClassName#method         # single test
./mvnw spring-boot:run -Dspring-boot.run.arguments="--notification.dispatch.mode=kafka"
```

Seeded dev accounts: platform admin `admin`/`admin123`; tenant admin `acme-admin`/`acme123`
(tenant `acme`, id 1, with a sample EMAIL template `welcome`, id 1).

## Architecture

Layered (`Controller → Service → Repository`), package-by-feature, with an **asynchronous dispatch
core**. Request intake is synchronous (validate + render + persist + enqueue); delivery is async.

- **The `notification` row is the queue** (transactional outbox): a row is "ready" when its state is
  dispatchable (`QUEUED/SCHEDULED/RATE_LIMITED/FAILED_TRANSIENT`) and `next_attempt_at <= now`.
- **`DispatchScheduler`** (`@Scheduled` poller) pulls ready rows, applies per-tenant round-robin
  fairness (`fairOrder`) and token-bucket rate limiting, then **claims** each row to `SENDING` via a
  single conditional `UPDATE ... WHERE state IN (dispatchable)` — the atomic no-duplicate guard.
- **`Dispatcher`** is the backend seam selected by `notification.dispatch.mode`:
  `InProcessDispatcher` (bounded `ThreadPoolExecutor` per channel, default) or
  `SimulatedBrokerDispatcher` (`mode=kafka`, in-JVM stand-in for spring-kafka; real wiring documented
  inline — kafka-clients 4.x was unavailable offline).
- **`DeliveryWorker`** runs the slow `ChannelProvider.send()` off-transaction, then `DispatchService`
  records the outcome (`completeSuccess` → SENT→DELIVERED, or `completeFailure` → backoff retry or
  terminal). Completion is guarded to only act while `SENDING`.
- **`StateMachine`** validates every transition and writes an `AuditEvent` (append-only).
- **`ChannelProvider`** strategy + `ChannelProviderRegistry` factory; mock providers simulate
  latency + failures via `notification.mock.*`.

## Conventions & gotchas

- Base package `org.learn.dmgtakehome`; keep new code under it for component scanning.
- **Spring Boot 4 specifics** (differ from Boot 3): starters are renamed (`spring-boot-starter-webmvc`,
  `spring-boot-starter-jackson`); Jackson 3 lives under `tools.jackson.*` (see `util/JsonUtil`, a Lombok `@UtilityClass`);
  `@AutoConfigureMockMvc` is in `org.springframework.boot.webmvc.test.autoconfigure`.
- Schema is Hibernate `ddl-auto` (no Flyway). RBAC via JWT + `@PreAuthorize`; tenant scoping through
  `CurrentUser`/`AuthPrincipal` from the token.
- Integration tests (`*IT`, `src/test/.../it/`) boot the full app on H2 and drive it through MockMvc +
  JWT login; they control provider behaviour and poller cadence via `@TestPropertySource`. Run them
  with `./mvnw verify`, not `test`.
