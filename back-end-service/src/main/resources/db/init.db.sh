#!/usr/bin/env bash
set -euo pipefail

: "${POSTGRES_USER}"
: "${POSTGRES_DB}"
: "${SPRING_PUBLIC_DATASOURCE_PASSWORD:?is not set}"
: "${SPRING_PUBLIC_DATASOURCE_USERNAME:?is not set}"
psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -v ON_ERROR_STOP=1 \
  -v spring_public_datasource_password="$SPRING_PUBLIC_DATASOURCE_PASSWORD" \
  -v spring_public_datasource_username="$SPRING_PUBLIC_DATASOURCE_USERNAME" \
  -v postgres_db="$POSTGRES_DB" \
  --single-transaction <<'EOSQL'
  -- 1. Create a new user (for the second datasource)
CREATE USER :"spring_public_datasource_username" WITH PASSWORD :'spring_public_datasource_password';

-- 2. Pin it to the default public schema
ALTER USER :"spring_public_datasource_username" SET search_path TO public;
GRANT CREATE ON DATABASE :"postgres_db" TO :"spring_public_datasource_username";

-- 3. Protect future tenant schemas:
-- By default new schemas in Postgres are accessible to the PUBLIC role (which includes every user).
-- Change the default privileges:
-- any schema created in the future by the main user (for example user1 / liquibase)
-- will be denied to :"spring_public_datasource_username".
ALTER DEFAULT PRIVILEGES FOR ROLE postgres REVOKE ALL ON SCHEMAS FROM :"spring_public_datasource_username";
ALTER DEFAULT PRIVILEGES FOR ROLE postgres REVOKE ALL ON TABLES FROM :"spring_public_datasource_username";
ALTER DEFAULT PRIVILEGES FOR ROLE postgres REVOKE ALL ON SEQUENCES FROM :"spring_public_datasource_username";

-- 4. Protect existing schemas (if any exist in the database besides public)
-- Revoke privileges on the schema first, in case any were granted by accident
REVOKE ALL PRIVILEGES ON SCHEMA public FROM :"spring_public_datasource_username";
-- Grant back only what is needed to read and write in public
GRANT USAGE, CREATE ON SCHEMA public TO :"spring_public_datasource_username";
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"spring_public_datasource_username";
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
GRANT USAGE, SELECT ON SEQUENCES TO :"spring_public_datasource_username";
EOSQL
