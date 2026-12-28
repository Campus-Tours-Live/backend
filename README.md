# CampusToursLive.ai — Core API

The **Core API** for CampusToursLive.ai: the system of record for authentication context,
users & roles, guide / participant onboarding, and the tour-offering supply side. It is a
stateless Spring Boot service that validates a Google OIDC `id_token` on every request.

> The web app (Next.js), the **BFF**, and this **Core API** are **independent services, each in
> its own repository**. This repo is the Core API only. Where it sits in the wider system:
>
> ```
> browser → web app → BFF → Core API (this repo) → PostgreSQL
> ```
>
> The Core is called only by the BFF (`/v1/*` → Core); it is never called by the browser directly.

---

## Contents

- [CampusToursLive.ai — Core API](#campustoursliveai--core-api)
  - [Contents](#contents)
  - [Tech stack](#tech-stack)
  - [Prerequisites](#prerequisites)
  - [Google OAuth setup](#google-oauth-setup)
  - [Getting started](#getting-started)
    - [1. Install the toolchain](#1-install-the-toolchain)
    - [2. Verify the toolchain](#2-verify-the-toolchain)
    - [3. Run](#3-run)
    - [4. Verify it's up](#4-verify-its-up)
  - [Configuration (environment variables)](#configuration-environment-variables)
  - [Testing](#testing)
  - [Database \& migrations](#database--migrations)
  - [Architecture](#architecture)
  - [External integration: College Scorecard](#external-integration-college-scorecard)
  - [Idempotent writes (`Idempotency-Key`)](#idempotent-writes-idempotency-key)
  - [API overview](#api-overview)
  - [API documentation (OpenAPI / Swagger)](#api-documentation-openapi--swagger)
  - [Authentication \& roles](#authentication--roles)
  - [Code quality (format \& coverage)](#code-quality-format--coverage)
  - [Git hooks \& commit conventions](#git-hooks--commit-conventions)
  - [Build \& package](#build--package)
  - [Troubleshooting](#troubleshooting)

---

## Tech stack

| Area             | Choice                                                                            |
| ---------------- | --------------------------------------------------------------------------------- |
| Language / build | **Java 21**, Maven (via the `./mvnw` wrapper)                                     |
| Framework        | **Spring Boot 3.4.7** (Web MVC)                                                   |
| Persistence      | Spring Data JPA + **PostgreSQL 15**; **Flyway** owns the schema (`ddl-auto=none`) |
| Security         | Spring Security **OAuth2 Resource Server** — Google OIDC `id_token` (JWT)         |
| Observability    | Spring Boot **Actuator** (health + k8s liveness/readiness probes)                 |
| Testing          | JUnit 5, Mockito, Spring Test, **Testcontainers** (real Postgres)                 |
| Tooling          | **Spotless** (google-java-format, AOSP) + **JaCoCo** (coverage)                   |
| Resilience       | Spring Cache + **Caffeine**, **Resilience4j** rate limiter (outbound Scorecard)   |
| Misc             | Lombok                                                                            |

---

## Prerequisites

- **JDK 21** and **Docker Desktop** — the install + verification commands are in
  [Getting started](#getting-started) below.
- Maven is **not** needed separately — the bundled `./mvnw` wrapper downloads it on first run.
- A **Google OAuth Client** — create it once (see [Google OAuth setup](#google-oauth-setup)). The
  Core needs only the **Client ID** (the `id_token` audience it enforces); the client secret belongs
  to the BFF. `.env.example` ships a **placeholder**, so a seeded backend boots — but every
  signed-in request `401`s until you replace it with your real Client ID. (An _explicitly empty_
  value is different: the code fails fast at startup, guarding against a deploy that would trust any
  caller. See [Configuration](#configuration-environment-variables).)_

---

## Google OAuth setup

The platform authenticates with **Google Sign-In**. The BFF runs the OAuth login flow; this Core
service only **validates** the resulting `id_token`. Both share **one** OAuth client.

> ℹ️ The [Google Cloud console](https://console.cloud.google.com/) is mid-redesign, so menu labels
> differ by account. The steps below use the classic **APIs & Services** navigation (left nav:
> _Credentials_, _OAuth consent screen_). Newer consoles put the same screens under
> [**Google Auth platform**](https://console.cloud.google.com/auth) (_Clients_ / _Branding_ /
> _Audience_) — the actions are identical.

**1. Create / select a Google Cloud project**

- In the top-bar project picker, select your project — or click **New project** → name it →
  **Create**.

**2. Configure the OAuth consent screen** _(once per project)_

- **APIs & Services → OAuth consent screen** → **User type: External** → enter the app name,
  user-support email, and contact email → **Save**.
- Add yourself as a **test user**: under **Test users** (on the consent screen, or the **Audience**
  tab) → **Add users** → your Google account. _(In **Testing** mode only listed test users can sign
  in — otherwise sign-in returns `access_denied`.)_

**3. Create the OAuth client (Web application)**

1. **APIs & Services → Credentials → + Create credentials → OAuth client ID**.
2. **Application type → Web application**; give it a **Name** (e.g. `CampusToursLive BFF`).
3. Under **Authorized redirect URIs → Add URI** → `http://localhost:3001/auth/callback` (must equal
   the BFF's `GOOGLE_REDIRECT_URI`). Optionally add `http://localhost:3001` under **Authorized
   JavaScript origins**.
4. Click **Create**. Google shows the **Client ID** and **Client secret**.

> ⚠️ **Save both immediately.** The **Client secret is shown only once** — copy the Client ID _and_
> the secret into a password manager (or _Download JSON_) right away. If you lose it or it leaks,
> **regenerate** the secret in the console (and update wherever it's configured).

**Who uses what — both services must point at the _same_ client:**

| Value             | Core (this repo)                                         | BFF                                                                    |
| ----------------- | -------------------------------------------------------- | ---------------------------------------------------------------------- |
| **Client ID**     | `GOOGLE_CLIENT_ID` — the `id_token` audience it enforces | `GOOGLE_CLIENT_ID` — identifies the app to Google                      |
| **Client secret** | _not used_                                               | `GOOGLE_CLIENT_SECRET` — required to exchange the auth code for tokens |

> The Core checks `id_token.aud == GOOGLE_CLIENT_ID`. If the Core and BFF are configured with
> **different** clients, every authenticated request fails with **401** — keep the Client ID
> identical across both services.

**Never commit these values.** They belong in a git-ignored `.env`, your shell environment, or a
secrets manager — never in the repository.

---

## Getting started

Local dev needs just two tools — **JDK 21** and **Docker** — plus a Google OAuth Client ID.
Follow the steps in order: **install → verify → run**.

### 1. Install the toolchain

**macOS** (Homebrew):

```bash
brew install --cask temurin@21   # JDK 21 (Adoptium Temurin)
brew install --cask docker       # Docker Desktop
```

**Windows** (winget):

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
winget install Docker.DockerDesktop
```

**Linux / other:** install [JDK 21](https://adoptium.net/temurin/releases/?version=21) and
[Docker Desktop / Engine](https://www.docker.com/products/docker-desktop/) from their sites.

Then **open Docker Desktop once** so the daemon starts (it stays running afterwards). Maven is
**not** needed separately — the bundled wrapper (`./mvnw`, or `mvnw.cmd` on Windows) downloads it
on first run.

### 2. Verify the toolchain

```bash
java -version     # must show 21.x
docker info       # no error = the Docker daemon is running
./mvnw -v         # in backend/ (Windows: .\mvnw.cmd -v) — shows Maven + "Java version: 21"
```

- `java -version` not 21?
  - macOS: `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`, then retry.
  - Windows (PowerShell): set `JAVA_HOME` to the JDK 21 path (e.g. `$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-21..."`), or via _System Properties → Environment Variables_, then reopen the terminal.
- `docker info` says _"Cannot connect to the Docker daemon"_? → start Docker Desktop, wait for green.
- `./mvnw` _permission denied_? (macOS/Linux) → `chmod +x mvnw`. On Windows just use `mvnw.cmd` (no chmod).

### 3. Run

This repo is self-contained: its `docker-compose.yml` provides the only infra dependency (Postgres).

```bash
docker compose up -d     # start Postgres (this repo's docker-compose.yml, on :5432)
docker compose ps        # wait until ctl-core-postgres is "healthy"
```

Then run the Core. `./mvnw spring-boot:run` **compiles and launches in one step** (no separate build
needed); Flyway applies the schema on startup and the server listens on **:8080**. `GOOGLE_CLIENT_ID`
is the `id_token` audience the Core enforces — see
[Configuration](#configuration-environment-variables). It is required; the app will not start
without it.

**macOS / Linux:**

```bash
GOOGLE_CLIENT_ID=<your-google-client-id> ./mvnw spring-boot:run
```

**Windows (PowerShell):**

```powershell
$env:GOOGLE_CLIENT_ID="<your-google-client-id>"; .\mvnw.cmd spring-boot:run
```

> **`spring-boot:run` defaults to the `nodb` profile** (set in `pom.xml`), so it starts **without
> Postgres** — Swagger UI, `/v3/api-docs` and `/actuator/health` work, but any endpoint that touches
> the database returns `500`. To run against the real database (after `docker compose up -d`), pass
> a different profile: `-Dspring-boot.run.profiles=db` (e.g.
> `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=db"`). Tests and the packaged jar are
> unaffected.
>
> With the `db` run, the default `DB_URL` already points at `localhost:5432`, matching the bundled
> compose — no override needed. Set `DB_URL` only if you run Postgres elsewhere.

**Hot reload (Spring Boot DevTools).** While `spring-boot:run` is running, **DevTools auto-restarts**
the app whenever the compiled classes change (a fast two-classloader restart, ~1–2s — much quicker
than a cold boot). DevTools watches `target/classes`, so you just need something to recompile on save:

- **In an IDE** (IntelliJ / VS Code with the Java extension) — enable build/compile on save
  (IntelliJ: _Settings → Build, Execution, Deployment → Compiler → Build project automatically_).
  Save a `.java` file → the IDE recompiles → DevTools restarts.
- **Plain terminal** — keep `spring-boot:run` in one terminal and run `./mvnw compile` in another
  after edits to trigger the restart.

DevTools is dev-only: it's excluded from a packaged/`java -jar` run, so it never ships to production.

### 4. Verify it's up

```bash
curl http://localhost:8080/actuator/health           # {"status":"UP"}
curl -s -o /dev/null -w '%{http_code}\n' \
     http://localhost:8080/users/me                  # 401 — security chain is up (unauthenticated)
```

Then explore the API interactively at **<http://localhost:8080/swagger-ui.html>** (Swagger UI) — see
[API documentation](#api-documentation-openapi--swagger).

---

## Configuration (environment variables)

The Core reads its settings from the **process environment** — Spring resolves the `${VAR:default}`
placeholders in `application.properties` from OS env vars / system properties. **Spring Boot does
not auto-load a `.env` file** (unlike the Node BFF).

Almost every variable has a sensible default. `GOOGLE_CLIENT_ID` is the one you must supply:
`.env.example` seeds a placeholder so the app boots, but it validates every `id_token`'s `aud`
against that value, so **sign-in fails (401) until you set your real Client ID**. Note the code
still fails fast on an _explicitly empty_ audience — running `./mvnw spring-boot:run` with nothing
set, no `.env`, gives you a clean startup error rather than a service that trusts any caller.

To override a value, choose one of:

- pass it inline for a single run — `GOOGLE_CLIENT_ID=... ./mvnw spring-boot:run`;
- export it in your shell, or set it in your IDE's run configuration;
- keep a git-ignored `.env` and load it before running — `set -a; source .env; set +a` (macOS/Linux);
- or just use the dev launcher (`npm run start:backend` / `start:all` from `campus-tours-live`): it
  seeds `backend/.env` from `.env.example` on first run and injects it into the Spring Boot process
  for you (an explicitly-exported shell variable still wins over the `.env` value).

The full set of variables (optional for local dev unless marked otherwise; some required in prod):

> **Secrets policy:** never commit real secrets. A local `.env`, if you keep one, is git-ignored.
> In production, inject `DB_PASSWORD` / `GOOGLE_CLIENT_ID` from the platform's env config or a
> secrets manager.

| Variable             | Purpose                                                                                                                                                                                                                                                              | Default                                                                  | Secret?         |
| -------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------ | --------------- |
| `DB_URL`             | Postgres JDBC URL                                                                                                                                                                                                                                                    | `jdbc:postgresql://localhost:5432/campustours`                           | no              |
| `DB_USERNAME`        | DB user                                                                                                                                                                                                                                                              | `ctl`                                                                    | no (local)      |
| `DB_PASSWORD`        | DB password                                                                                                                                                                                                                                                          | `ctl`                                                                    | **yes in prod** |
| `OIDC_ISSUER_URI`    | OIDC issuer whose JWKS validates the `id_token`                                                                                                                                                                                                                      | `https://accounts.google.com`                                            | no              |
| `GOOGLE_CLIENT_ID`   | Google OAuth Client ID; enforced as the `id_token` `aud` claim. `.env.example` ships a placeholder → boots but every signed-in request `401`s until it's real. An _explicitly empty_ value **fails startup** (see [Authentication & roles](#authentication--roles)). | _(placeholder in `.env.example`; property default is empty → fail-fast)_ | no (public)     |
| `SCORECARD_API_KEY`  | College Scorecard key for the live university/major directory (guide onboarding). Each dev uses their **own free** key ([sign up](https://api.data.gov/signup/)). Blank → `/meta/universities` & `/meta/majors` return an empty list.                                | _(blank)_                                                                | **yes**         |
| `SCORECARD_BASE_URL` | Override the Scorecard API base URL.                                                                                                                                                                                                                                 | `https://api.data.gov/ed/collegescorecard/v1`                            | no              |
| `CAMPUS_IMAGE_BASE_URL` | Public Cloudflare R2 base URL prefixed onto each university's `image_url`. Ships a baked default, so images resolve out of the box; must stay in sync with the frontend's `next.config` `images.remotePatterns`.                                                     | `https://pub-3225b84a9a0b4728b11f261ee52251ba.r2.dev/`                   | no (public)     |
| `CORE_PORT`          | HTTP port                                                                                                                                                                                                                                                            | `8080`                                                                   | no              |

---

## Testing

```bash
./mvnw test          # unit + slice + repository tests (Surefire)
./mvnw verify        # the above + JaCoCo coverage report + Spotless check (Recommended)
```

- **Docker must be running** — 18 test classes use **Testcontainers** to spin up a real Postgres
  (the schema relies on PG enums, `jsonb`, and exclusion constraints, none of which H2 can
  emulate), so this is not optional for a full `verify`.
- Coverage report: `target/site/jacoco/index.html` (written by `verify`).
- Test layers: pure **Mockito** unit tests (services / `CurrentUser`), `@WebMvcTest` slice tests
  (controllers + problem+json mapping), and `@DataJpaTest` + Testcontainers (Flyway + repositories).

---

## Database & migrations

- **Flyway owns the schema** (`spring.jpa.hibernate.ddl-auto=none`); Hibernate never alters it.
- Migrations live in `src/main/resources/db/migration/`:

  | File                     | Purpose                                                                                                       |
  | ------------------------ | -------------------------------------------------------------------------------------------------------------- |
  | `V1__schema.sql`         | The complete baseline schema (tables, enums, constraints, indexes — includes the availability engine, `guide_universities`, etc.). |
  | `V2__seed_demo_data.sql` | Seeds the university catalog (~1,900 rows) plus demo guides + tour offerings for the marketplace/local MVP.  |

- **Conventions:** `V<n>__<snake_case>.sql`, applied in ascending order. Migrations are
  **immutable history** — once a version is applied anywhere you do **not** edit or delete it
  (this includes reformatting or adding data to it); you add a new `V<n+1>`.
- **Reset a local DB** (after a schema change, or a Flyway checksum error):

  ```bash
  docker compose down -v && docker compose up -d   # drops the volume + flyway_schema_history
  ```

- **Drifted checksum (a `V<n>` file's bytes changed after it was already applied somewhere).**
  Pick the path by what the DB holds:
  - **dev / CI (disposable data) → rebuild, don't repair:** `docker compose down -v && docker compose up -d`.
    This re-runs every migration from scratch, so the DB gets both the corrected file **and** its
    data. Cleanest, and it's what CI does.
  - **staging / prod (real data you can't drop) → `./mvnw flyway:repair`, then rely on a forward
    migration for the data.** Be aware of the boundary: **`flyway:repair` only re-aligns the
    `flyway_schema_history` checksum — it does NOT re-run the migration**, so a drifted DB never
    receives any data the edit added (e.g. the `image_url`/`name` values). Repair fixes the
    _checksum_, not the _data_; a new forward migration (an idempotent `UPDATE` keyed by a stable
    unique column, e.g. `slug`) is what reconciles the data. Never set
    `spring.flyway.validate-on-migrate=false` to paper over a mismatch.

---

## Architecture

**Layered**, with the `domain` layer organized **package-by-feature** (controllers live in `web/`,
DTOs in `web/dto/`). Rooted at `com.CampusToursLive`:

```
src/main/java/com/CampusToursLive/
├── BackendApplication.java        # Spring Boot entry point
├── config/                        # WebConfig, CacheConfig (Caffeine), OpenApiConfig
├── security/                      # SecurityConfig, JWT/audience validation, CurrentUser, provisioning
├── domain/                        # business logic, by feature
│   ├── user/                      #   users, user_roles, RoleGrantService
│   ├── guide/                     #   guide profiles, verification, approval
│   ├── participant/               #   participant profiles
│   ├── tour/                      #   tour offerings (supply side)
│   ├── university/                #   university catalog + campus image URLs
│   ├── availability/              #   guide availability: rules, exceptions, materialized occurrences
│   └── booking/                   #   bookings, cart, slot generation
├── integration/                   # outbound third-party clients
│   └── scorecard/                 #   College Scorecard (cached + rate-limited)
├── web/                           # @RestControllers
│   ├── dto/                       #   request/response records + ApiEnvelope
│   ├── idempotency/               #   Idempotency-Key filter (replay / in-flight / misuse)
│   └── doc/                       #   OpenAPI doc-only helpers
└── error/                         # framework-agnostic domain exceptions
```

Key principles:

- **Layering:** `web` (controllers) → `domain` (services + repositories + entities); `security`
  is a cross-cut. Controllers are thin and delegate to services.
- **Errors:** the domain throws framework-agnostic exceptions (`ValidationException`,
  `NotFoundException`, `ForbiddenException`, `UnauthorizedException`); `GlobalExceptionHandler`
  is the single place that maps them to **RFC 7807 `application/problem+json`** — 422/404/403/401,
  plus 409 for a conflict (an unhandled unique/exclusion violation carries the code
  `CONFLICT_CONSTRAINT`; other integrity errors stay 500) and 500 as the catch-all. (One deliberate exception: the
  `Idempotency-Key` filter runs before the handler and emits its own 409/422, so those do not pass
  through the handler and do not appear in the generated spec.)
- **DTOs:** responses are immutable `record`s (e.g. `CurrentUserResponse`, `TourOfferingResponse`)
  — no stringly-typed maps on the wire.
- The deeper multi-role / role-switching design is captured in the project's design docs; the role
  model is summarized under [Authentication & roles](#authentication--roles).

---

## External integration: College Scorecard

The Core is the only service that talks to the **US Department of Education College Scorecard API**
(`api.data.gov`). It backs the university typeahead and the major list a guide picks from during
onboarding, exposed as `/meta/universities` and `/meta/majors`.

It is worth knowing about even if you never touch it, because it is the one dependency with an
**external quota on a key shared by every request the service makes**. `SCORECARD_API_KEY` is
per-developer and free ([sign up](https://api.data.gov/signup/)); the default quota is **1000
requests/hour per key**.

**Two layers keep the service inside that quota** (`ScorecardClient` → `ScorecardApi`):

| Layer               | Where                            | What                                                                                                                                                                  |
| ------------------- | -------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Cache               | `ScorecardClient` (`@Cacheable`) | Caffeine, three caches — `scorecardUniversities` (5000 entries, 30 min), `scorecardMajors` and `scorecardSchools` (5000, 24 h). Names are constants in `CacheConfig`. |
| Outbound rate limit | `ScorecardApi` (`@RateLimiter`)  | Resilience4j, **800 calls/hour** shared across all three call sites, `timeout-duration=0`.                                                                            |

Two details in that split are load-bearing and easy to undo by accident:

- **They live on different beans on purpose.** Both annotations are proxy-based Spring AOP, so a
  limiter on a private helper of the same class would be a self-invocation that silently never
  applies. The split is also what makes a **cache hit cost no rate-limit permit**.
- **Nothing here throws.** A blank key, an HTTP failure, or an exhausted limiter all degrade to an
  empty list (or `null` from `getSchool`), so a Scorecard outage cannot fail a request outright.
  The visible symptom is an empty university/major list, and a guide's university showing as
  `Unknown university` during onboarding. `unless` keeps those degraded results out of the cache —
  otherwise one outage would be pinned for the whole TTL.

> ### ⚠️ Before running more than one instance
>
> The rate limiter is **per-JVM**, not distributed, so 800/hour is a **per-instance** budget. At two
> instances the real outbound rate is 1600/hour — past the 1000/hour key quota — while each
> limiter still reports healthy and `api.data.gov` throttles the shared key. Before scaling out,
> divide the budget by the instance count or move to a distributed (e.g. Redis-backed) limiter.
> The current setting assumes a single instance.

---

## Idempotent writes (`Idempotency-Key`)

Any mutation (`POST` / `PATCH` / `PUT` / `DELETE`) may carry an **`Idempotency-Key`** header. It is
**opt-in**: without the header the request runs normally with no deduplication. The BFF forwards the
client's key when one was sent and never invents one — a fresh key per request would be unique every
time, so nothing would ever dedupe.

With a key, a servlet filter records the attempt before the handler runs and keys it on
`(operation, key)`, where `operation` includes the method, path, query string **and the
authenticated subject** — so two users sending the same key cannot collide. The request is also
fingerprinted as `sha256(method + path + query + body)`. A repeat of the same key then resolves to
one of three outcomes:

| Outcome    | Meaning                                                                                                 |
| ---------- | ------------------------------------------------------------------------------------------------------- |
| **replay** | The first attempt finished. The stored status and body are returned again; the handler does not re-run. |
| **`409`**  | The first attempt is still **in flight** (a double-submit). Retry shortly.                              |
| **`422`**  | Same key, **different request body** — a client bug, not a retry.                                       |

A failed attempt (5xx, a thrown exception, or a `409` with code `CONFLICT_CONSTRAINT`) **deletes**
its own reservation, so an honest retry of the same key runs again instead of being wedged behind the
`409` branch or replaying a lost race; a scheduled hourly sweep reaps anything left after the 24-hour
TTL.

> These three responses are produced by a filter that runs **before** `GlobalExceptionHandler`, so
> they are not part of the springdoc-generated spec. This section is their contract.

---

## API overview

The BFF maps `/v1/*` → these Core paths. Every successful response uses the `{ data, meta }`
envelope; errors are `application/problem+json`.

> **The authoritative list is the generated spec**, not this table — `/v3/api-docs` (or
> [Swagger UI](http://localhost:8080/swagger-ui.html)) is produced from the annotations, so it
> cannot drift. The table below is a hand-kept orientation map of the main resources; it omits the
> availability module (`/availability` (resolved slots read), `/availability/rules*`,
> `/availability/exceptions*`, `/availability/preview`, `/availability/settings`,
> `/availability/overrides/replace`), `/offerings/{id}/slots`, and the
> reference vocabularies under `/meta/*`. Consult the spec before assuming an endpoint does not
> exist.

| Method        | Path                              | Purpose                                                   |
| ------------- | --------------------------------- | --------------------------------------------------------- |
| `GET`         | `/actuator/health`                | Liveness/readiness (Actuator)                             |
| `GET`         | `/users/me`                       | Current principal, read-only (`CurrentUserResponse`)       |
| `GET`         | `/users/me/role-eligibility`      | Can the caller acquire the given role (`?role=`)           |
| `POST`        | `/session`                        | Resolve/provision the account by intent (signin / signup) |
| `GET` `PATCH` | `/participant/profile`            | Read / upsert the participant profile                     |
| `GET`         | `/participant/saved-tours`        | Saved tours, newest first (hidden tours left out)         |
| `GET`         | `/participant/saved-tours/ids`    | All saved tour ids (for heart icons on catalog cards)     |
| `PUT` `DELETE`| `/participant/saved-tours/{id}`   | Save (idempotent) / unsave a tour                         |
| `GET` `PATCH` | `/guide/profile`                  | Read / upsert the guide profile (+ submit application)    |
| `GET` `POST`  | `/guide/offerings`                | List / create a guide's tour offerings                    |
| `POST`        | `/guide/offerings/{id}/activate`  | Publish a draft offering (requires an APPROVED guide)     |
| `PATCH`       | `/guide/offerings/{id}`           | Edit an owned DRAFT or PAUSED offering                    |
| `POST`        | `/guide/offerings/{id}/pause`     | Unpublish an owned ACTIVE offering                       |
| `POST`        | `/guide/offerings/{id}/retire`    | Archive an owned offering                                |
| `POST`        | `/guide/offerings/{id}/duplicate` | Copy an owned offering into a new draft                  |
| `GET`         | `/guide/bookings`                 | Guide inbox (`?filter=pending\|upcoming\|past\|all`)      |
| `GET`         | `/guide/bookings/pending-actions` | Pending acceptance count for the guide dashboard          |
| `GET`         | `/guide/bookings/{id}`            | One booking with status history                           |
| `POST`        | `/guide/bookings/{id}/accept`     | Accept a pending booking request                          |
| `POST`        | `/guide/bookings/{id}/decline`    | Decline a pending booking request (optional reason)       |
| `POST`        | `/guide/bookings/{id}/cancel`     | Cancel a confirmed tour before start (optional reason)    |
| `POST`        | `/guide/bookings/{id}/complete`   | Mark a started confirmed tour completed                   |
| `POST`        | `/guide/bookings/{id}/no-show`    | Mark participant no-show (optional reason)                |
| `GET`         | `/tours`                          | Public marketplace catalog (ACTIVE offerings only)        |
| `GET`         | `/tours/{tourId}`                 | Single discoverable tour detail                           |
| `GET`         | `/bookings/next-tour`             | Soonest upcoming CONFIRMED booking (dashboard card)       |
| `GET`         | `/bookings/upcoming`              | Upcoming active-lifecycle bookings, chronological         |
| `GET`         | `/bookings/pending-actions`       | Outstanding-action counts (payments, guide, reviews)      |
| `POST`        | `/bookings`                       | Create a booking for a bookable offering                  |
| `POST`        | `/bookings/{id}/reschedule-proposals` | Propose a new time for a CONFIRMED booking (CTL-50)   |
| `POST`        | `/bookings/{id}/cancel`           | Cancel the participant's own upcoming booking             |
| `GET`         | `/cart`                           | The booking cart (DRAFT bookings — hold no slot)          |
| `POST`        | `/cart/items`                     | Validate + add a cart item                                |
| `DELETE`      | `/cart/items/{id}`                | Remove a cart item                                        |
| `POST`        | `/cart/checkout`                  | Submit the whole cart atomically (all-or-nothing)         |
| `GET`         | `/universities/state-summary`     | Browse-by-state counts (Scorecard directory)              |
| `GET`         | `/universities?state=`            | One state's universities (Scorecard directory)            |
| `GET`         | `/universities/{slug}`            | Platform university profile + live-tour stats            |
| `GET`         | `/meta/tour-topics`               | Controlled vocabulary for tour topics                     |
| `GET`         | `/admin/guides?status=`           | List guide applications, PENDING by default (ADMIN)       |
| `POST`        | `/admin/guides/{userId}/decision` | Approve / reject a PENDING guide application (ADMIN)      |

### Expired guide booking requests

Guide mutations use `/guide/bookings/{id}/...` (BFF prefix `/v1`), matching the
frontend guide inbox and detail page. `/bookings/{id}/cancel` remains participant-only;
the alternative guide paths proposed in draft PR #46 are not part of this contract.
The guide pending list and badge exclude elapsed response deadlines immediately, without
waiting for the expiry sweep. Both accept and decline reject expired requests; successful
responses clear the deadline. Legacy null deadlines remain actionable.
Guide cancellation and decline retain the existing display status `CANCELLED`; detail
status history identifies the GUIDE actor and `GUIDE_CANCELLED` / `GUIDE_DECLINED` event.

Pending guide-acceptance requests are expired using their stored response deadline. A scheduled
transaction claims at most 100 due requests with `FOR UPDATE SKIP LOCKED`, changes their status
to `EXPIRED`, clears the response deadline, and writes a `SYSTEM` audit event. This releases the
guide and participant overlap holds without changing payment fields. Optimistic versions prevent
stale guide actions from overwriting expiry. The job runs every 60 seconds after an initial
60-second delay; override `booking.expiry.delay-ms` and `booking.expiry.initial-delay-ms` as needed.

> **Role scoping is by authorization, not by path.** Booking and cart live at generic resource
> paths (`/bookings*`, `/cart*`), _not_ under a `/participant/` prefix. The **PARTICIPANT** role is
> enforced inside the controller (`requireRole(PARTICIPANT)`), so the Core owns one canonical path
> per resource and the BFF exposes it verbatim under `/v1` (`/v1/bookings*`, `/v1/cart*`). This
> mirrors how `/tours` and the other cross-role resources are already modelled — role is a
> property of the token, not the URL. Active-role/session context (which role a browser session is
> currently using) is owned by the BFF session, not Core — Core exposes identity + held roles only.

### Tour catalog (`GET /tours`)

Public browse endpoint for **available** tour offerings. BFF: `GET /v1/tours` (passthrough — no
custom BFF handler). Returns only offerings that are **ACTIVE**, owned by an **APPROVED** guide, at
an **ACTIVE** university. Draft / paused / archived offerings are excluded.

This is **not** `GET /guide/offerings`, which lists the signed-in guide's **own** products (all
statuses) and requires the **GUIDE** role.

**Query parameters** (`GET /tours`):

| Param          | Default       | Description                                               |
| -------------- | ------------- | --------------------------------------------------------- |
| `universityId` | —             | Filter by university UUID                                 |
| `topic`        | —             | Filter by one or more tour topic codes (repeatable or comma-separated; see `/meta/tour-topics`) |
| `q`            | `""`          | Search title, description, university name, or short name |
| `sort`         | `RECOMMENDED` | `RECOMMENDED` \| `PRICE_ASC` \| `PRICE_DESC` \| `RATING`  |
| `page`         | `0`           | Zero-based page index                                     |
| `limit`        | `20`          | Page size (max **50**)                                    |

**Responses:** `TourSummaryResponse[]` (list) or `TourDetailResponse` (by id). Invalid `sort` or
`topic` → `422`; a malformed `tourId` (not a UUID) → `422`. Unknown or non-discoverable id → `404`.

**Manual test (via BFF, signed in):**

```bash
curl -s "http://localhost:4000/v1/tours?sort=RECOMMENDED&limit=20" \
  -H "Cookie: ctl_sess=<session-cookie>" | jq .
```

See the endpoint tables above for the full request/response contract. Cross-repo integration (BFF
`/v1` passthrough, frontend) is described in the PR that introduced this endpoint.

### Guide application list (`GET /admin/guides`)

An **ADMIN** lists guide applications, oldest first (ties broken by guide profile id).

- `status` is `PENDING` (default), `VERIFIED` or `REJECTED`. `page` starts at 0; `limit` is 20 by
  default and is kept between 1 and 50.
- `guide_status` defaults to `PENDING`, so the PENDING list also requires a PENDING school row. The
  decision endpoint needs one too, so a guide without one is not listed.
- Each item has the `userId` for the decision endpoint, the applicant's name and email, `status`,
  `submittedAt`, and the universities they submitted (school email, degree, major and verification
  status). Schools that were never submitted and deleted accounts are left out.
- `submittedAt` is the guide profile's `created_at`: onboarding creates the profile and submits the
  application in one transaction, and a guide can onboard only once. If resubmitting is ever
  allowed, it will need its own column.

**Responses:** `200` a page of applications · `401` no token · `403` not an ADMIN · `422` unknown
`status`, or a `page` or `limit` that is not a number.

### Guide application decision (`POST /admin/guides/{userId}/decision`)

An **ADMIN** approves or rejects a guide whose application is **PENDING**. `{userId}` is the
guide's **user** id (not the guide profile id).

```json
{ "decision": "REJECT", "reason": "Student ID photo is unreadable" }
```

- `decision` is `APPROVE` or `REJECT`. `reason` (≤ 500 chars) is optional for `APPROVE` and
  required (non-blank) for `REJECT`.
- **APPROVE** sets the guide to `VERIFIED` (stamping `approved_at`) and marks their PENDING school
  rows `VERIFIED`. The guide can then publish offerings, and those appear in `GET /tours`.
- **REJECT** sets the guide and their PENDING school rows to `REJECTED`. There is no API path back
  to `PENDING` from `REJECTED` yet: `PATCH /guide/profile` forces `submit=false`, and
  `POST /users/me/roles/guide` rejects accounts that already hold GUIDE (`ROLE_ALREADY_GRANTED`).
- Every decision writes one `audit_log` row (`GUIDE_APPLICATION_DECIDED`, the admin as actor, the
  decision and trimmed reason in metadata).
- The decision is a conditional update on `guide_status = PENDING`, so two admins deciding at once
  cannot both win — the second gets `409`.

**Responses:** `200` `{ "userId", "status" }` · `401` no token · `403` not an ADMIN · `404` no guide
profile for that user · `409` `GUIDE_APPLICATION_NOT_PENDING` (already decided; `currentStatus` in
the body), `GUIDE_SELF_DECISION` (an admin deciding their own application), or
`GUIDE_UNIVERSITY_NOT_PENDING` (no PENDING school row to verify) · `422` invalid body or a reject
without a reason.

---

## API documentation (OpenAPI / Swagger)

Contract B is documented as an **OpenAPI 3.1** spec, **auto-generated at runtime by springdoc** from
the `@RestController` methods and DTO records — so it never drifts from the code. It is served by the
app itself:

- **Swagger UI** — <http://localhost:8080/swagger-ui.html> (interactive; browse + _Try it out_).
- **Raw spec** — <http://localhost:8080/v3/api-docs>.

You never edit a spec file — you annotate the Java (`@Operation` / `@Schema` / `@Parameter` /
`@ApiResponse`). A **CI gate** (Spectral, folded into the required `Unit & Integration` job) fails the
build if any operation or field is undocumented, so the docs stay complete. Full contributor guide:
[`docs/openapi-conventions.md`](./docs/openapi-conventions.md).

### Authorizing in Swagger — getting a `bearerAuth` token

Every business endpoint needs a **Google OIDC `id_token`** as a Bearer JWT (see
[Authentication & roles](#authentication--roles)). Swagger UI's **Authorize** → `bearerAuth` box wants
that token. The BFF session cookie can't be reused here (it's encrypted, httpOnly, server-side), so
mint a token directly with the [OAuth 2.0 Playground](https://developers.google.com/oauthplayground).

**One-time setup** — let the Playground use our OAuth client:

1. Open [Google Cloud Console → Credentials](https://console.cloud.google.com/apis/credentials) → the
   OAuth 2.0 **Web** client (the `GOOGLE_CLIENT_ID` in `bff/.env`).
2. Under **Authorized redirect URIs**, add `https://developers.google.com/oauthplayground` → **Save**.
   This is additive — it does not affect the BFF's own `localhost` callback.

**Each time you need a token:**

1. Open the [OAuth 2.0 Playground](https://developers.google.com/oauthplayground).
2. **⚙️ (top-right) → tick "Use your own OAuth credentials"** → paste the `GOOGLE_CLIENT_ID` and
   `GOOGLE_CLIENT_SECRET` from `bff/.env`. (This makes the token's `aud` match what the Core enforces —
   skip it and the Core rejects the token.)
3. **Step 1** → in the **"Input your own scopes"** field type `openid email profile` → **Authorize
   APIs** → sign in / consent.
4. **Step 2** → click **"Exchange authorization code for tokens"**.
5. In the **Response** JSON, copy the **`id_token`** value (the `eyJ…` string — **not** `access_token`;
   the Core validates the `id_token`).
6. In [Swagger UI](http://localhost:8080/swagger-ui.html) → **Authorize** → paste it into `bearerAuth`
   **without** a `Bearer ` prefix (Swagger adds it) → **Authorize**. Requests now send the token.

The `id_token` expires after **~1 hour** — repeat steps 4–6 for a fresh one. (The token must carry your
`GOOGLE_CLIENT_ID` as its `aud`, so generate it with the same OAuth client the Core is configured
with.)

> **One token ≠ access to every endpoint.** The `id_token` identifies a **Google account**, not a
> role — the Core reads _that account's_ roles from `user_roles` (never from the token; see
> [Authentication & roles](#authentication--roles)). So a token minted from a PARTICIPANT-only account
> gets **403 Forbidden** on guide/admin paths. To exercise a role-restricted endpoint (`/admin/*`, a
> guide's offering activation, …) sign in — in step 3 above — with an account that actually holds the
> required role (`PARTICIPANT` / `GUIDE` / `ADMIN` / `SUPPORT`), then use _that_ account's `id_token`.

---

## Authentication & roles

- **AuthN:** every request carries a Google OIDC `id_token` as a Bearer JWT (forwarded by the BFF).
  The Core validates it against Google's JWKS (signature + issuer + expiry) plus the `aud` claim
  (see `AudienceValidator`), and **refuses to start** if `GOOGLE_CLIENT_ID` is blank. There is
  **no local auth stub and no opt-out** — not even for local dev. Without an audience the Core
  would accept any validly-signed Google `id_token`: signature, issuer and expiry would still
  hold, so the token would be real and current, but it would no longer have to have been issued
  for _this_ application. Anyone with a Google account could mint one from their own OAuth client
  and be provisioned here as a user. That is an authentication bypass rather than a convenience,
  so it is not reachable by omitting a variable.
- **Identity:** the token's `sub` claim maps to `users.oidc_subject`. Accounts are provisioned
  just-in-time on first sign-up (a "bare" account with no role).
- **AuthZ:** authorization always reads the authoritative `user_roles` set (via
  `CurrentUser.requireRole(...)`). Roles: `PARTICIPANT`, `GUIDE`, `ADMIN`, `SUPPORT`.
- **Active role / session context** (which role a browser session is currently using) is **not**
  Core state at all — it is owned entirely by the BFF's server-side session. Core has no
  `last_active_role` column and no active-role endpoint; it exposes identity + held roles
  (`GET /users/me`) and an eligibility check (`GET /users/me/role-eligibility`) only.

---

## Code quality (format & coverage)

```bash
./mvnw spotless:apply     # auto-format (google-java-format, AOSP / 4-space) — run before committing
./mvnw spotless:check     # CI-style check (also bound to `verify`)
./mvnw verify             # runs tests + JaCoCo coverage gate
```

- **Spotless** enforces formatting; run `spotless:apply` once before your first `verify`.
- **JaCoCo** enforces a coverage gate on the in-scope code — bundle **line, branch, and method
  coverage each ≥ 90%** (the Spring bootstrap, config/security wiring, DTO records, and JPA
  entities are excluded; see the `<excludes>` in `pom.xml`). Actual coverage is 100%.

---

## Agent skills (Codex & Claude)

This repo commits a `.claude/settings.json` (plugin marketplace + the skills this stack needs) and
a self-contained `.claude/hooks/ensure-plugins.mjs` that installs and keeps them updated for
**whichever agent CLI you have** — `claude` and/or `codex`. The `wshobson/agents` marketplace ships
dual Codex + Claude plugin manifests, so the same plugin ids work for both.

Auto-install (no extra command):

- **Claude Code** — opening the repo installs them (a `SessionStart` hook that emits `reloadSkills`,
  so a first-time install is usable in the same session). `pom.xml` / the Maven build are
  intentionally untouched — no `node` step is injected into the Java build.
- **Codex** — running the launcher (`npm run start:backend` / `start:all`) or `codex plugin add`.

Manual, **this repo only** (no npm here): `./skills` (install missing) or `./skills --force-update`
(update to latest); `skills.cmd` on Windows. It's a no-op when neither CLI is present.

**Cursor (2.5+):** no plugin CLI or auto-install — install once **in the editor** (add the
`wshobson/agents` marketplace, then `/plugin install <name>` for the skills below). A committed
`.cursor/rules/agent-skills.mdc` gives Cursor the per-repo guidance automatically; Cursor doesn't
honor a skill's `tools:` allowlist.

Skills this repo enables (both agents unless noted):

| Skill / plugin         | Used for                                                                           |
| ---------------------- | ---------------------------------------------------------------------------------- |
| `jvm-languages`        | Spring Boot / Java 21 / layered architecture                                       |
| `database-design`      | schema, queries, indexes, performance                                              |
| `database-migrations`  | Flyway migrations                                                                  |
| `api-scaffolding`      | REST endpoints / DTO contracts                                                     |
| `backend-api-security` | Spring Security / OAuth2 resource server / JWT                                     |
| `security-scanning`    | authz, injection, dependency CVEs, OWASP                                           |
| `qa-orchestra`         | QA / test automation — **Codex: use `unit-testing` + `api-testing-observability`** |
| `comprehensive-review` | multi-perspective code review                                                      |

> Process skills — `superpowers:*` (plan / TDD / debug) and `doc-coauthoring` — are **Claude-only**
> user-level installs (see `../campus-tours-live/README.md`). In Codex, follow the same discipline
> with its built-in flow.

Which skill for which situation, and the cross-repo rules (this repo owns the REST/DTO and OAuth2
token contracts), are in `AGENTS.md` (Codex) and `CLAUDE.md` (Claude).

---

## Git hooks & commit conventions

The repo enforces formatting, tests, and a commit-message convention through **git hooks**, kept in
sync with Maven so every contributor gets them automatically (the parallel of the BFF's husky
setup). The `git-build-hook-maven-plugin` points git's `core.hooksPath` at the version-controlled
`.githooks/` directory on any build.

**Enable once** (after cloning) — run any Maven goal, or explicitly:

```bash
./mvnw validate            # runs the plugin's `configure` goal → sets core.hooksPath=.githooks/
```

The hooks (`.githooks/`, all POSIX `sh`):

| Hook         | Runs                    | Purpose                                                            |
| ------------ | ----------------------- | ------------------------------------------------------------------ |
| `pre-commit` | `./mvnw spotless:check` | Blocks the commit if code isn't formatted (fix: `spotless:apply`). |
| `commit-msg` | message-format check    | Enforces the commit convention below.                              |
| `pre-push`   | `./mvnw verify`         | Runs the full test suite + coverage gate before pushing.           |

**Commit message format** (identical to the BFF):

```
<type>: <BOARD>-<NUMBER> <description>
```

- `<type>` — one of `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `build`, `ci`,
  `chore`, `revert` (an optional scope is allowed: `fix(security): …`).
- `<BOARD>` — the Jira board key, uppercase (e.g. `CTL`).
- `<NUMBER>` — the Jira ticket number.

Examples: `feat: CTL-1234 validate id_token audience`, `fix(security): CTL-987 reject expired JWT`.
Commits missing the type or the `<BOARD>-<NUMBER>` ticket are rejected.

> **Monorepo note:** `core.hooksPath` resolves relative to the git repo root. While this Core lives
> inside the umbrella monorepo (single `.git` at the root), the hooks bind to the repo root, not
> `backend/`. Once the Core is its own repository (its root = this directory), the hooks apply
> exactly as described. To bypass a hook in an emergency, use `git commit --no-verify` /
> `git push --no-verify`.

---

## Pull requests

Open a PR against `main` (direct pushes are blocked by a branch ruleset). The gate requires:

- **A filled-in `.github/pull_request_template.md`** — a real **Summary** (>= 100 characters / 15 words) and **Testing** (>= 40 characters / 7 words), and at least one **Type of change** box checked. Placeholder / junk / gibberish text and an identical Summary and Testing are rejected; an AI step in the same check also verifies the description matches the diff.
- **Screenshots are optional** for this repo — attach API responses, logs, or before/after captures if they help review.
- All required checks green + **1 approving review**.

## Build & package

```bash
./mvnw clean package                          # → target/backend-0.0.1-SNAPSHOT.jar
java -jar target/backend-0.0.1-SNAPSHOT.jar   # run the fat jar
```

(Container images are not built yet — Jib / buildpacks are a planned addition.)

---

## Troubleshooting

| Symptom                                                                        | Cause & fix                                                                                                                                                                                      |
| ------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `Connection to localhost:5432 refused` / Hikari timeout                        | Postgres isn't up. `docker compose up -d`, wait for healthy (`docker compose ps`), then (re)start the Core.                                                                                      |
| Flyway `Detected applied migration not resolved locally` / `checksum mismatch` | The DB has migration history that no longer matches local files (e.g. after a schema change). Reset: `docker compose down -v && docker compose up -d`.                                           |
| `/session` returns **500** on login                                            | Usually the Core can't reach the DB, or the schema is stale. Check the console where `./mvnw spring-boot:run` is running for the real exception; reset the DB if it's a schema/connection error. |
| Testcontainers: _"Could not find a valid Docker environment"_                  | Docker daemon not running, or a Docker-Desktop API-version mismatch. The pom pins `docker.api.version=1.44` for docker-java; ensure Docker Desktop is running and the default socket is enabled. |
| `./mvnw verify` fails on **Spotless**                                          | Code isn't formatted. Run `./mvnw spotless:apply`, then re-run.                                                                                                                                  |
| 401 on every authenticated call                                                | Expected when unauthenticated. Real calls come from the BFF (a separate service) forwarding a valid Google `id_token`; check that the BFF's `GOOGLE_CLIENT_ID` matches this service's.           |

---

> **Principle:** _"it runs" beats "it looks nice."_ If you only read one section, read
> [Getting started](#getting-started).
