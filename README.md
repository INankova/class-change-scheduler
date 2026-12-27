# Class Change & Make-up Scheduler

Instructors announce an absence, a cancellation, a reschedule, or a make-up session. The system
works out who is affected from the class schedule, notifies them in the app and by email, and
tracks who has read it.

When a session is cancelled, an algorithm proposes make-up slots ranked by suitability — slots
where the instructor and every affected student group are free and a room with enough capacity
is available.

## Built with

- Java 25, Spring Boot 4, Spring Modulith
- PostgreSQL 17, Flyway
- React 19 + TypeScript (from M5)
- JUnit 5, Testcontainers, jqwik, ArchUnit

## Running it

You need JDK 25 and Docker. Maven is not required — the wrapper fetches its own version.

```powershell
docker compose up -d
```

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local,dev
```

| | |
|---|---|
| Application | http://localhost:8080 |
| Health | http://localhost:8080/actuator/health |
| Captured email (from M3) | http://localhost:8025 |

The `dev` profile leaves the API open and takes the caller from an `X-Instructor-Id` or
`X-Student-Id` header, which is what makes it usable without an identity provider. A real
deployment runs without it and needs `OIDC_JWKS_URI` pointing at the institution's key set;
every call then carries a bearer token whose subject is the person's identifier.

Build and test:

```powershell
.\mvnw.cmd verify
```

## Layout

Packages live under `com.classchange`:

```
identity/       people, groups, membership with validity dates
scheduling/     terms, calendar, courses, sessions, rooms, bookings
availability/   the schedule projected for the algorithm
makeup/         the slot suggestion algorithm
announcement/   the change workflow
notification/   notifications, delivery, read tracking
web/            controllers, DTOs, SSE
```

Each module appears with the step that introduces it. Module boundaries are enforced by the
build, not by convention.

## Status

Early development. The timetable is complete: people and groups with dated membership, terms and
the academic calendar, rooms with features and capacity, bookings the database itself keeps from
overlapping, and recurring class series that materialise into sessions across daylight-saving
changes. A demo term loads from a fixture, and instructors can read their week over HTTP.

Nothing announces anything yet. Cancellations, notifications and the make-up suggestion algorithm
are the next three milestones.

Each commit names the step it completes, so the commit history is the progress record.
