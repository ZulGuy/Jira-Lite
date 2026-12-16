-- 1. Create a new user (for the second datasource)
CREATE USER public_user WITH PASSWORD 'public';

-- 2. Pin it to the default public schema
ALTER USER public_user SET search_path TO public;
GRANT CREATE ON DATABASE jira_lite TO public_user;

-- 3. Protect future tenant schemas:
-- By default new schemas in Postgres are accessible to the PUBLIC role (which includes every user).
-- Change the default privileges:
-- any schema created in the future by the main user (for example user1 / liquibase)
-- will be denied to public_user.
ALTER DEFAULT PRIVILEGES FOR ROLE postgres REVOKE ALL ON SCHEMAS FROM public_user;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres REVOKE ALL ON TABLES FROM public_user;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres REVOKE ALL ON SEQUENCES FROM public_user;

-- 4. Protect existing schemas (if any exist in the database besides public)
-- Revoke privileges on the schema first, in case any were granted by accident
REVOKE ALL PRIVILEGES ON SCHEMA public FROM public_user;
-- Grant back only what is needed to read and write in public
GRANT USAGE, CREATE ON SCHEMA public TO public_user;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO public_user;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
GRANT USAGE, SELECT ON SEQUENCES TO public_user;
