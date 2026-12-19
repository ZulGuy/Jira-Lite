# ADR-0001: multi-tenancy

- Status: accepted
- Date: 2026-12-19

## Context

Data isolation is required for a SaaS application as there will be hundreds of users with their
private data. For instance, organizations with projects and tasks. Different organizations should
not see each other's data as it may contain confidential corporate information.

## Options

To solve this, we need multi-tenancy to isolate each organization’s data.
There are 3 options:

1) tenant_id column for each table + Row-Level Security;
2) Separate schema per tenant;
3) Separate database per tenant.

### Option 1: tenant_id column for each table + Row-Level Security

- Pros: easy to implement and migrate; scales to many tenants; RLS enforces isolation
  at the DB level;
- Cons: shared tables and resources; hard to back up or delete a single tenant;
  tenant must be set on every connection (`SET app.tenant_id`);
- Cost / risk: a missed `SET` or a wrong policy can expose data across tenants.

### Option 2: Separate schema per tenant

- Pros: strong data isolation; easy to back up, create, delete specific tenant; low risk of data
  leak;
- Cons: harder to implement and need to migrate each schema separately;
- Cost / risk: can degrade database performance at 1000+ schemas (estimated, needs to be verified);
  a migration can fail on some schemas and leave tenants on different versions.

### Option 3: Separate database per tenant

- Pros: the best data isolation; separated resources;
- Cons: the hardest implementation; hard to migrate tables or create or delete tenant during
  runtime;
- Cost / risk: high infrastructure cost to maintain more than 100 tenants.

## Decision

Option 2 was chosen: it keeps each tenant's data structurally separated and makes
per-tenant backup and deletion simple. The price is more complex migrations and
tenant provisioning, which is acceptable for a small number of tenants.

## Consequences

+ Strong isolation at the DB level; no per-query tenant filter in application code.
+ Per-tenant backup and deletion are simple (pg_dump -n, DROP SCHEMA).

- Every Liquibase migration must run across all schemas; partial failure is possible.
- Tenant provisioning (create schema + migrate) must be handled at runtime.
- Cross-tenant reporting requires a separate approach.
- Connection pooling must be tuned (search_path switching; PgBouncer transaction mode is
  incompatible).

Revisit if: tenants > ~1000, migration time per deploy becomes unacceptable,
or cross-tenant analytics becomes a requirement.
