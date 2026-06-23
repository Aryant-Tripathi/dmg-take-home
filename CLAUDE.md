# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Spring Boot 4.1.0 take-home project on Java 17. Currently a skeleton: only `DmgTakeHomeApplication` (the `@SpringBootApplication` entrypoint) exists — no controllers, services, entities, or repositories yet. Domain logic still needs to be built out under `src/main/java/org/learn/dmgtakehome/`.

## Commands

Build/run use the bundled Maven wrapper (`./mvnw`); no local Maven install required.

```bash
./mvnw spring-boot:run                      # run the app (default port 8080)
./mvnw clean package                        # build jar to target/
./mvnw test                                 # run all tests
./mvnw test -Dtest=ClassName                # single test class
./mvnw test -Dtest=ClassName#methodName     # single test method
```

## Architecture & Stack

- **Web**: `spring-boot-starter-webmvc` — synchronous servlet MVC (not WebFlux).
- **Persistence**: two JDBC drivers on the runtime classpath — H2 (in-memory, dev/test) and MySQL (`mysql-connector-j`). No JPA/Spring Data starter is wired in yet; choose and add the data-access approach when building persistence. `spring-boot-h2console` is included, so the H2 web console can be enabled for inspecting the in-memory DB.
- **Lombok**: enabled via Maven compiler `annotationProcessorPaths` and excluded from the packaged jar. Use Lombok annotations (`@Data`, `@Builder`, etc.) for boilerplate.
- **Config**: `src/main/resources/application.properties` holds only the app name. Datasource (URL, driver, credentials) and H2 console settings are not yet configured — add them here when persistence is introduced.

## Conventions

- Base package: `org.learn.dmgtakehome`. Keep new code under it so Spring Boot component scanning picks it up automatically.
