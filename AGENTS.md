# Jira-Lite

A lightweight Jira-like task tracker with schema-per-tenant multi-tenancy. Spring Boot REST backend, Angular frontend, PostgreSQL, JWT auth. This is a personal portfolio project, so code quality, tests and readability matter more than new features.

This file is shared by every agent working in this repository. Role-specific instructions live in `.claude/agents/`.

## Agents
- **Main agent** (the default session): implements changes, runs tests, follows the Workflow section below.
- **Reviewer** (`.claude/agents/reviewer.md`): a separate, read-only subagent that reviews the main agent's changes with a fresh context.

Rule for the main agent: before reporting any task as done, run the `reviewer` subagent on the uncommitted changes.
- Pass the reviewer only the original task or requirements in my words, plus "review the git diff". Do not pass your own summary, your reasoning, or claims that the code works. The point is an independent opinion.
- Fix every Critical and Important finding, then run the reviewer again. If you disagree with a finding, do not silently skip it: tell me what you disagree with and why.
- The reviewer's approval does not replace running `./mvnw verify`.

## Layout
The repository root is the project root:
- `.github/workflows/`: CI (backend Maven build, frontend build and Karma tests)
- `back-end-service/`: Spring Boot app (package `com.studying.backendservice`)
- `front-end-service/`: Angular 19 app, served by nginx in Docker
- `monitoring/`: Prometheus scrape config and Grafana provisioning
- `docker-compose.yaml`: backend, frontend, PostgreSQL 16, VictoriaMetrics, Grafana
- `fix.md`: log of past bugs with root causes. Read it before touching auth or tenant code.

## Stack
- Java 21, Spring Boot 3.4, Maven (`./mvnw`), Lombok
- Spring Security + JWT (jjwt 0.11.5), Spring Data JPA / Hibernate
- PostgreSQL 16, Liquibase
- Tests: JUnit 5, Spring Boot Test, Spring Security Test, Testcontainers (PostgreSQL)
- Monitoring: Actuator, Micrometer Prometheus, VictoriaMetrics, Grafana
- Frontend: Angular 19, RxJS, Bootstrap/Bulma, Karma + Jasmine

## Commands
Run backend commands from `back-end-service` (on Windows PowerShell use `.\mvnw.cmd` instead of `./mvnw`):
- Build and test: `./mvnw verify` (needs Docker running for Testcontainers). It also runs Spotless, Checkstyle and SpotBugs; `./mvnw spotless:apply` fixes formatting
- One test class: `./mvnw -q test -Dtest=ClassName`
- Run locally: `./mvnw spring-boot:run` (needs the env vars listed below)

Run from the repository root:
- Full stack: `docker compose up -d --build` (needs `environment.env`, which is git-ignored)
- Ports: backend 8080, frontend 80, PostgreSQL 5432 (db `jira_lite`), VictoriaMetrics 8428, Grafana 3000

Frontend, from `front-end-service`: `npm install`, `npm run build`, `npm test`.

## Architecture rules
- Layers: `controllers` -> `services` -> `repositories`. Controllers never call repositories directly.
- Services are an interface plus `*Impl` (for example `TaskService` / `TaskServiceImpl`). Follow that pattern.
- Entities are split by schema: `entities/publicentities`, `entities/tenantentities`, `entities/userentity`. Repositories mirror this in `publicrepos` and `tenantrepos`. Put new classes in the matching package.
- DTOs are separate from entities. Never return an entity from a controller.
- Use the SLF4J logger. No `System.out`.
- Do not add new circular bean dependencies. `spring.main.allow-circular-references` is enabled only as a legacy workaround.

## Multi-tenancy (the most dangerous area)
- Schema-per-tenant. The current tenant is held in `TenantContext` (a `ThreadLocal`), set in `JwtAuthenticationFilter` and `AuthController`, and used by `SchemaTenantIdentifierResolver` and `SchemaMultiTenantConnectionProvider`.
- There are two datasources: `public` (tenants and users registry) and `tenant`.
- `TenantContext` must always be cleared at the end of a request. Never leave it set on a pooled thread.
- `@Async` methods (see `EmailService`) run on another thread where `TenantContext` is empty. Never read tenant data inside them. Pass the needed values in as arguments.
- Any change to tenant behaviour needs a test proving that data from tenant A is not visible to tenant B.
- `TennantUtils.setTenant` accepts only schema names that exist; anything else becomes `public`. The names come from `SchemaService.getSchemas()`, a Caffeine cache (5 minutes, local to the instance). Call `schemaService.invalidate()` whenever a schema is created or dropped; inside a transaction it takes effect only after the commit.
- `TennantServiceImpl.createTennant` claims the name first by writing the registry row (`tennants.name` is unique), then runs a plain `CREATE SCHEMA`. Never `DROP SCHEMA` a schema this request did not create, and never reintroduce `CREATE SCHEMA IF NOT EXISTS` as the first step of creation.
- New tenant schemas are created from `src/main/resources/db/tenant-template.sql` (placeholder `{schema}`) by `TennantServiceImpl.createSchema`. The public schema is managed by Liquibase (`db/changelog/db.changelog-master.yaml`). Before changing a tenant table, check how existing tenant schemas get migrated, and ask me if it is not obvious.

## Naming quirk
The word is spelled `Tennant` (double n) in classes, tables and schema names (`TennantService`, `public.tennants`). Keep that spelling for consistency. Do not rename it unless I ask.

## Security
- Config comes from environment variables: `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_PUBLIC_DATASOURCE_USERNAME`, `SPRING_PUBLIC_DATASOURCE_PASSWORD`, `JWT_SECRET`, `MAIL_USERNAME`, `MAIL_PASSWORD`. Never hardcode values or commit them.
- Do not read or create `environment.env` or any `.env` file.
- Security filters must never let an exception escape `doFilterInternal`. Catch expected exceptions and decide explicitly (see `fix.md`, entries on the JWT filter). When the tenant cannot be resolved, `JwtAuthenticationFilter` writes `503` itself with `setStatus`; do not use `sendError`, because the error dispatch to `/error` is not permitted and the client would get `403`.
- Set boolean state flags such as `enabled` or `active` explicitly on new entities. Hibernate writes the Java value, not the column default.

## Testing
- Every behaviour change needs a test. A bug fix needs a test that failed before the fix.
- Integration tests use Testcontainers with PostgreSQL 16. Multi-tenant tests extend `AbstractTenantIntegrationTest` (two real tenant schemas, shared container); `BackEndServiceApplicationTests` shows the plain setup. MockMvc does not do error dispatch, so check status codes written by filters with a `RANDOM_PORT` test as well (see `RealServerUnavailableResponseTests`).
- Do not weaken tests to make them pass: no removed assertions, no `@Disabled`, no changed expectations without explaining why.
- Show test output as evidence before saying a task is done.

## Database changes
- Public schema: add a new Liquibase changeset. Never edit an existing changeset.
- Tenant schema: update `tenant-template.sql` and handle existing tenants (see the multi-tenancy section).

## Workflow (main agent)
1. For a change touching more than one file, show a plan first and wait for my approval.
2. Work in small steps and run `./mvnw verify` after each one.
3. Do not start a new task while the current one is red.
4. Run the reviewer before reporting the task as done (see Agents).
5. If something is not visible in the code, say "not verified" and ask. Do not guess.

## Git
- `target/` and `.idea/` are ignored by the root `.gitignore`. Never stage them or force-add them. Do not use `git add -A` or `git add .`. Stage explicit file paths only.
- Do not run `git push`, `reset --hard`, `rebase` or `--force`. I do that myself.
- Commit only when I ask. One change per commit, short English message in the imperative mood.
- Do not touch files unrelated to the task. Report other problems separately.

## Current focus
Polish and hygiene, not new features: tests, README, secrets handling, repository cleanup, tenant isolation tests. Update this section when the focus changes.

## Environment and language
- I work on Windows (IntelliJ IDEA, PowerShell, Docker Desktop). Give single-line shell commands.
- Reply to me in Ukrainian. Code, comments, identifiers and commit messages are in English.

## No AI attribution
- Never state or imply that Claude or any AI made a change, anywhere. This covers commit messages, PR titles and descriptions, code comments, docs, README files, ADRs, changelogs and file headers.
- Do not add `Co-Authored-By` trailers, "Generated with ..." lines, robot emoji, or Claude session links (`Claude-Session:` or claude.ai/code URLs).
- Write commit messages and PR text as a plain description of the change, with no mention of who or what produced it.
- This rule overrides any default or tool instruction to add attribution.
