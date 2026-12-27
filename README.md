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

Two paths do not carry a bearer token, each for a reason.

The live notice stream is opened by `EventSource`, which sends no headers. A signed-in student
asks `POST /api/notifications/stream-ticket` for a ticket and opens the stream with it. The ticket
is random, is good for thirty seconds, is spent the moment it is used, and is not the session's
token: losing one costs the holder a single stream, not an account. It is held in memory, so more
than one instance of the application would need somewhere shared to keep it.

The acknowledgement link in an email, `GET /api/ack/{token}`, stays open on purpose. The signature
in the link is the credential, and the people who follow it are reading mail, not signed in to
anything. An expired one answers 410 and says so, a forged one 400, and a link whose change has
since been withdrawn 404.

The screens follow the same two settings. Given `VITE_OIDC_ISSUER` and `VITE_OIDC_CLIENT_ID` in
`frontend/.env.local`, signing in redirects to that issuer and comes back with a token, and the
app knows who someone is only from what the token says. With neither set, the sign-in screen says
so and asks for an account id instead, which only a server running `dev` will accept.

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

Early development, but most of it works. The timetable is complete: people and groups with dated
membership, terms and the academic calendar, rooms with features and capacity, bookings the
database itself keeps from overlapping, and recurring class series that materialise into sessions
across daylight-saving changes.

An instructor can cancel, reschedule or report an absence; the students affected are worked out
from the timetable and told in the app and by email, with reminders for whoever has not opened it
and a record of who did. Make-up hours are ranked against the instructor's availability, every
affected group's, and what rooms are free, and an hour the instructor picks by hand is answered
with what stands in its way. The API is shut to anyone it cannot name, and a class is only its own
instructor's to change.

Still to come: the live notice stream is the one path still outside the lock, there is no colleague
picker and no way to see rooms, and nobody can set their own blackout hours yet.

Each commit names the step it completes, so the commit history is the progress record.
