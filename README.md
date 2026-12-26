# Jira Lite

A lightweight Jira-like task tracker with **schema-per-tenant multi-tenancy**. Every organization
(tenant) gets its own PostgreSQL schema, so its projects, tasks and comments are physically
separated from every other tenant's data.

Built as a portfolio project: Spring Boot REST backend, Angular frontend, JWT authentication,
Liquibase, Docker Compose, and a monitoring stack.

## Features

- Projects with a Kanban board (`TODO`, `IN_PROGRESS`, `DONE`), drag and drop, task details and
  comments
- Per-project roles: `VIEWER`, `EDITOR`, `ADMIN`; tenant-level roles: `ROLE_USER`, `ROLE_ADMIN`
- Tenant creation and switching
- Email invitations and password reset (Gmail SMTP, sent asynchronously)
- Task reports with charts
- Stateless JWT authentication in an `HttpOnly` cookie
- Rate limiting for `/api` and `/api/auth` in nginx
- Health and metrics: Actuator, Micrometer, VictoriaMetrics, Grafana

## Domain

Tenants, users, projects, tasks, comments, roles and the rules that connect them are described in
[docs/domain.md](docs/domain.md).

## Architecture

![Runtime architecture](docs/diagrams/architecture.png)

| Service                            | Port | Notes                                               |
|------------------------------------|------|-----------------------------------------------------|
| Frontend (nginx + Angular 19)      | 80   | Serves the SPA and proxies `/api` to the backend    |
| Backend (Spring Boot 3.4, Java 21) | 8080 | REST API, Actuator; localhost only                  |
| PostgreSQL 16                      | 5432 | Database `jira_lite`; localhost only                |
| VictoriaMetrics                    | 8428 | Scrapes `/actuator/prometheus`; Docker network only |
| Grafana                            | 3000 | JVM dashboard is provisioned; localhost only        |

Backend layers: `controllers` → `services` (interface + `*Impl`) → `repositories`. Entities are
split by schema (`publicentities`, `tenantentities`, `userentity`), and controllers return DTOs,
never entities.

### Multi-tenancy

![How a request reaches its tenant schema](docs/diagrams/multitenancy.png)

- The `public` schema holds the tenant registry and the users registry. It is managed by Liquibase
  (`db/changelog/db.changelog-master.yaml`).
- Each tenant schema is created from `db/tenant-template.sql` when a tenant is created.
- `JwtAuthenticationFilter` reads the `tennantId` claim and stores it in `TenantContext` (a
  `ThreadLocal`). Hibernate asks `SchemaTenantIdentifierResolver` for the current tenant, and
  `SchemaMultiTenantConnectionProvider` switches the connection to that schema.
- The tenant from a token or from the `X-Tenant-Id` header is used only if a schema with that name
  exists. The list of schema names is cached in memory (`SchemaService`, Caffeine, expires after
  5 minutes) and is refreshed right after a tenant is created or deleted. Unknown names fall back to
  `public`. If the list cannot be read, the filter answers `503`.
- `TenantContext` is cleared in a `finally` block, and the connection schema is reset to `public`
  before it returns to the pool, so a tenant never leaks to the next request on the same thread or
  connection.
- Two datasources are used: `public` (a restricted `public_user` role, see `db/init.db.sh`) and
  `tenant`.
- Isolation is covered by integration tests that check data from tenant A is not visible to tenant B
  at the repository and HTTP levels.

## Tech stack

| Area     | Technologies                                                                                  |
|----------|-----------------------------------------------------------------------------------------------|
| Backend  | Java 21, Spring Boot 3.4, Spring Security, JWT (jjwt), Spring Data JPA / Hibernate, Lombok    |
| Database | PostgreSQL 16, Liquibase                                                                      |
| Frontend | Angular 19, RxJS, Bootstrap, Bulma, Chart.js                                                  |
| Tests    | JUnit 5, Spring Boot Test, Spring Security Test, Testcontainers (PostgreSQL), Karma + Jasmine |
| Quality  | Spotless (google-java-format), Checkstyle, SpotBugs, all run in `mvn verify`                  |
| Ops      | Docker, Docker Compose, GitHub Actions, Actuator, Micrometer, VictoriaMetrics, Grafana        |

## Quick start (Docker Compose)

Requirements: Docker with Compose.

1. Create the environment file from the template, then replace every placeholder (at minimum
   `POSTGRES_PASSWORD`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_PUBLIC_DATASOURCE_PASSWORD` and
   `JWT_SECRET`):

   ```bash
   cp environment.env.example environment.env
   ```

   On PowerShell: `Copy-Item environment.env.example environment.env`

2. Start the stack:

   ```bash
   docker compose up -d --build
   ```

3. Open <http://localhost>. Register a user, then create a tenant from the UI.

Mail credentials are optional for a first look: without them the app works, only invitation and
password reset emails are not delivered.

`FRONTEND_URL` is the address under which users open the app. Links in invitation, password reset
and task notification emails start with it. Keep `http://localhost` for the Compose setup, use
`http://localhost:4200` with the Angular dev server, and set the public address on a server, without
a trailing slash: `http://<public IP>` or `https://jira.example.com`. Use a static IP or a domain
name, because links that were already sent stop working when the address changes. The backend does
not start without this variable, so add it to an `environment.env` created earlier.

`environment.env` is git-ignored. Never commit real credentials.

`db/init.db.sh` creates the `public_user` role only when PostgreSQL starts on an empty volume. To
change the password of an existing database, run `\password public_user` in `psql`
(`docker compose exec db-jira-lite psql -U postgres -d jira_lite`) and put the same value in
`environment.env`. If the very first initialization fails, PostgreSQL does not run the script again:
the new volume has to be deleted and created anew, which removes its data.

To stop the stack: `docker compose down`. Data lives in the `postgres_data` volume;
`docker compose down -v` deletes it.

## Local development

Backend (needs the variables from `environment.env` in your shell or IDE run configuration, and a
reachable PostgreSQL; the compose file publishes it on `localhost:5432`, so use
`jdbc:postgresql://localhost:5432/jira_lite` as `SPRING_DATASOURCE_URL`):

```bash
cd back-end-service
./mvnw spring-boot:run
```

Frontend (the dev server uses `http://localhost:8080` as the API URL, see
`src/environments/environment.ts`):

```bash
cd front-end-service
npm install
npm start
```

## Tests and quality checks

Backend tests need Docker running, because integration tests start PostgreSQL through
Testcontainers.

```bash
cd back-end-service
./mvnw verify
```

`verify` also runs Spotless, Checkstyle and SpotBugs. To fix formatting automatically run
`./mvnw spotless:apply`. On Windows PowerShell use `.\mvnw.cmd`.

Frontend:

```bash
cd front-end-service
npm test
```

CI (`.github/workflows`) runs `mvn verify` for the backend, and `npm run build` and the Karma tests
(headless Chrome) for the frontend.

## API overview

All endpoints except those marked public require a valid JWT cookie.

| Prefix                                     | Purpose                                                                                      |
|--------------------------------------------|----------------------------------------------------------------------------------------------|
| `/api/auth`                                | `login`, `logout`, `register`, `forgot-password`, `reset-password` (public), `switch-tenant` |
| `/api/tennants`                            | List, create, get and delete tenants                                                         |
| `/api/users`                               | Users of the current tenant, roles, activation                                               |
| `/api/projects`                            | Project CRUD                                                                                 |
| `/api/projects/{projectId}/users`          | Project members and their roles                                                              |
| `/api/tasks`                               | Task CRUD and project task lists                                                             |
| `/api/comments`                            | Comments on tasks                                                                            |
| `/api/invitations`                         | Send invitations by email, validate an invitation token                                      |
| `/actuator/health`, `/actuator/prometheus` | Public health and metrics endpoints                                                          |

Authorization is enforced with `@PreAuthorize` and a `SecurityService`.

## Repository layout

```
back-end-service/   Spring Boot app (package com.studying.backendservice)
front-end-service/  Angular app, served by nginx in Docker
monitoring/         Prometheus scrape config and Grafana provisioning
docs/domain.md      Domain model, invariants and business rules
docs/diagrams/      draw.io sources and PNG exports of the diagrams above
docker-compose.yaml Full stack
fix.md              Log of notable bugs with their root causes
```

The diagrams are editable in [draw.io](https://www.drawio.com/): open the `.drawio` files in
`docs/diagrams/`.

## Notes and known limitations

- The word *tenant* is spelled `Tennant` in classes, tables and schema names (`TennantService`,
  `public.tennants`). It is kept as is for consistency across the code and database.
- Cookies are issued without the `Secure` flag, so the app is meant to run over plain HTTP locally.
  Put it behind HTTPS before exposing it to the internet.
- Tenant schemas are created from `tenant-template.sql`; the public schema is versioned with
  Liquibase.
- The cache of tenant schema names is local to one backend instance. With several instances a deleted
  tenant could stay accepted on the others for up to 5 minutes. The compose setup runs one instance.
- [`fix.md`](fix.md) documents the multi-tenancy and authentication bugs found along the way and the
  lessons from them.
