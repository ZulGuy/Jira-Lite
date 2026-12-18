# Domain: multi-tenant task tracker

A small Jira-like tracker where every organization (tenant) lives in its own PostgreSQL schema.
Users plan work in projects, move tasks across a Kanban board (`TODO`, `IN_PROGRESS`, `DONE`) and
discuss them in comments. The domain is simple on purpose: the interesting part is **who may see and
change what**, and making sure data from one tenant can never reach another.

Identifiers are database sequences (`SERIAL`) unless stated otherwise. Tenant data tables are
created per tenant from `db/tenant-template.sql`; the registry tables live in the `public` schema
and are managed by Liquibase.

## Public schema (shared by all tenants)

### Tenant (table `public.tennants`)

| Field    | Type          | Notes                                                                                                   |
|----------|---------------|---------------------------------------------------------------------------------------------------------|
| id       | integer       |                                                                                                         |
| name     | text, unique  | Also the schema name. 3 to 30 characters: lowercase letter first, then lowercase letters, digits or `_` |
| status   | boolean       | Default `true`                                                                                          |
| admin_id | integer, null | References `public.users.id`; the user who created the tenant                                           |

A sentinel row named `public` represents users who do not belong to any tenant yet. The names
`public` and `pg_*` are reserved and cannot be used for a tenant. A name is also rejected if a
tenant or any schema with that name already exists (`409`), so a creation can never reuse or
overwrite an existing schema.

### User registry (table `public.users`)

| Field       | Type         | Notes                                                                                    |
|-------------|--------------|------------------------------------------------------------------------------------------|
| id          | integer      |                                                                                          |
| email       | text, unique |                                                                                          |
| username    | text, unique | Same value as the email for self-registered users; this is what the user types to log in |
| password    | text         | BCrypt hash, never returned by the API                                                   |
| role        | text         | `ROLE_USER` or `ROLE_ADMIN`                                                              |
| tenant_name | text         | References `tennants.name`; `public` until the user joins or creates a tenant            |
| active      | boolean      | Inactive users cannot log in                                                             |

The registry is how the login finds the user's tenant: the username is looked up in `public`, then
the request continues in the tenant stored in `tenant_name`.

### Invitation token (table `public.invitation_token`)

| Field      | Type         | Notes                                 |
|------------|--------------|---------------------------------------|
| id         | integer      |                                       |
| email      | text         | The invited address                   |
| token      | text, unique | Random UUID                           |
| tennant    | text         | The tenant the invited user will join |
| used       | boolean      |                                       |
| expires_at | timestamp    | Two days after creation               |

## Tenant schema (one copy per tenant)

### User (table `users`)

The same shape as the registry, with `tenant_name` required. A user is copied into the tenant schema
when they create or join the tenant. Inside a tenant the role decides what the user may do (see
Business rules).

### Project (table `projects`)

| Field       | Type               | Notes |
|-------------|--------------------|-------|
| id          | integer            |       |
| name        | text, unique       |       |
| description | text, unique, null |       |

### Task (table `tasks`)

| Field        | Type          | Notes                                                     |
|--------------|---------------|-----------------------------------------------------------|
| id           | integer       |                                                           |
| project_id   | integer       | References `projects.id`, cascade delete                  |
| summary      | text          |                                                           |
| description  | text          |                                                           |
| assignee_id  | integer, null | References `users.id`; set to null if the user is deleted |
| initiator_id | integer, null | The creator; set to null if the user is deleted           |
| status       | text          | `TODO` (default), `IN_PROGRESS`, `DONE`                   |
| created_at   | timestamp     |                                                           |

### Project membership (tables `project_users` and `project_user_roles`)

A user joins a project through one `project_users` row (unique per user and project). The row owns a
set of roles stored in `project_user_roles`: `VIEWER`, `EDITOR`, `ADMIN`. Updating the roles
replaces the whole set.

### Comment (table `comments`)

| Field       | Type    | Notes                                 |
|-------------|---------|---------------------------------------|
| id          | integer |                                       |
| task_id     | integer | References `tasks.id`, cascade delete |
| description | text    |                                       |
| author_id   | integer | References `users.id`, cascade delete |

### Password reset token (table `password_reset_tokens`)

| Field       | Type            | Notes                                                         |
|-------------|-----------------|---------------------------------------------------------------|
| id          | integer         |                                                               |
| user_id     | integer, unique | One token per user; requesting a new one replaces the old one |
| token       | text, unique    | Random UUID                                                   |
| expiry_date | timestamp       | Two hours after creation                                      |

## Ground truth

These statements must hold at all times. Several of them are covered by the tenant isolation tests.

- **Isolation.** Data in a tenant schema is visible only to requests that run in that tenant. A
  tenant A user can never read or change tenant B data, through the API or through a shared pooled
  connection or thread.
- **One tenant per user.** `users.tenant_name` in the registry is the single source of truth for
  where a user lives. The tenant copy of the user must match it.
- **Schema equals tenant.** Every row in `public.tennants` (except `public`) has exactly one schema
  with the same name, and the other way round.
- **No leaked secrets.** Password hashes never leave the backend.
- **Membership is unique.** A user has at most one membership per project, and roles are a set (no
  duplicates).
- **Deleting is contained.** Deleting a project removes its tasks, comments and memberships.
  Deleting a user keeps their tasks (assignee and initiator become null) and removes their comments
  and memberships.

## Business rules

### Accounts and tenants

- A self-registered user starts in the `public` tenant with `ROLE_USER`. They have no projects and
  cannot list users.
- Only a user who is still in `public` may create a tenant. The creator becomes `ROLE_ADMIN` of the
  new tenant. The registry row is written first and claims the name, so two simultaneous requests
  for the same name cannot both build the schema; the loser gets `409`. Creation is
  all-or-nothing: if building the schema or copying the admin into it fails, the schema this
  request created and the registry row are removed again, and the creator goes back to `public`.
- A tenant is deleted only by a `ROLE_ADMIN` while working inside that very tenant. Deleting it
  removes its invitations, its registry row and its whole schema.
- Listing users is allowed only inside a tenant, never in `public`, because the registry contains
  the accounts of every tenant.

### Invitations and password reset

- Only a tenant admin can invite. An email that already belongs to a tenant cannot be invited, and
  an unused invitation blocks sending another one to the same address.
- An invitation is valid for two days and can be used once. The invited user registers through the
  link and joins the inviting tenant.
- A password reset token is valid for two hours and is deleted after use.

### Projects and tasks

- Only a tenant `ROLE_ADMIN` creates, edits or deletes projects.
- Project members are managed by a tenant admin or a project `ADMIN`.
- Any project role (`VIEWER`, `EDITOR`, `ADMIN`) can see the tasks of the project. A tenant admin
  can see all projects.
- Only a tenant admin, a project `ADMIN` or a project `EDITOR` can update or delete a task, or add,
  edit and delete comments. A `VIEWER` is read-only.
- A new task without a status starts as `TODO`.

### Users

- Only a tenant admin can activate or deactivate, edit or delete users.

## Writers

| Writer                      | What it changes                                                   |
|-----------------------------|-------------------------------------------------------------------|
| Visitor                     | Registers an account in `public`; requests a password reset       |
| Tenant admin (`ROLE_ADMIN`) | Projects, project members, users, invitations; deletes the tenant |
| Project admin / editor      | Tasks and comments of their projects                              |
| Project viewer              | Nothing, read-only                                                |
| Async mail sender           | Writes nothing; sends emails on another thread                    |

## Notifications

There is no message broker. Side effects are emails sent asynchronously (`@Async`) through Gmail
SMTP. The async thread has no tenant context, so every address and value is resolved on the request
thread and passed in as an argument.

| Trigger                  | Email                                                                       |
|--------------------------|-----------------------------------------------------------------------------|
| Task created             | Notification to the task initiator                                          |
| Comment added            | Notification to the task initiator (skipped when the initiator was deleted) |
| Invitation sent          | Registration link, valid for two days                                       |
| Password reset requested | Link to set a new password                                                  |

## Not modeled yet

Task priorities, due dates, labels, sprints, attachments, per-tenant settings and an audit log
belong to a task tracker but are out of scope for now.
