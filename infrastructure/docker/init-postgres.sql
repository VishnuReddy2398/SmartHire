-- =============================================================================
-- SmartHire AI — PostgreSQL Initialization Script
-- Runs once when the PostgreSQL container starts for the first time.
-- Creates all service databases and grants privileges to the smarthire user.
--
-- The POSTGRES_DB env var creates smarthire_auth automatically.
-- This script creates the remaining 5 databases.
-- =============================================================================

-- ---------------------------------------------------------------------------
-- Ensure we are connected as the superuser (postgres or POSTGRES_USER)
-- ---------------------------------------------------------------------------
\connect postgres

-- ---------------------------------------------------------------------------
-- Create the smarthire role if it does not already exist
-- (the POSTGRES_USER env var creates it, but this guard prevents errors
--  if the script is re-run manually)
-- ---------------------------------------------------------------------------
DO
$$
BEGIN
    IF NOT EXISTS (
        SELECT FROM pg_catalog.pg_roles WHERE rolname = 'smarthire'
    ) THEN
        CREATE ROLE smarthire
            WITH LOGIN
            PASSWORD 'smarthire_secret_change_me'
            NOSUPERUSER
            INHERIT
            NOCREATEDB
            NOCREATEROLE
            NOREPLICATION;
        RAISE NOTICE 'Role smarthire created.';
    ELSE
        RAISE NOTICE 'Role smarthire already exists, skipping creation.';
    END IF;
END
$$;

-- ---------------------------------------------------------------------------
-- Database: smarthire_auth  (Auth Service)
-- Created automatically by POSTGRES_DB env var, but we ensure ownership.
-- ---------------------------------------------------------------------------
DO
$$
BEGIN
    IF NOT EXISTS (
        SELECT FROM pg_database WHERE datname = 'smarthire_auth'
    ) THEN
        PERFORM dblink_exec('dbname=postgres', 'CREATE DATABASE smarthire_auth OWNER smarthire ENCODING ''UTF8'' LC_COLLATE ''en_US.utf8'' LC_CTYPE ''en_US.utf8'' TEMPLATE template0');
        RAISE NOTICE 'Database smarthire_auth created.';
    ELSE
        RAISE NOTICE 'Database smarthire_auth already exists.';
    END IF;
END
$$;

-- If POSTGRES_DB=smarthire_auth was used, just ensure owner:
ALTER DATABASE smarthire_auth OWNER TO smarthire;

-- ---------------------------------------------------------------------------
-- Database: smarthire_job  (Job Service)
-- ---------------------------------------------------------------------------
SELECT 'CREATE DATABASE smarthire_job
    OWNER smarthire
    ENCODING ''UTF8''
    LC_COLLATE ''en_US.utf8''
    LC_CTYPE ''en_US.utf8''
    TEMPLATE template0'
WHERE NOT EXISTS (
    SELECT FROM pg_database WHERE datname = 'smarthire_job'
)\gexec

-- ---------------------------------------------------------------------------
-- Database: smarthire_candidate  (Candidate Service)
-- ---------------------------------------------------------------------------
SELECT 'CREATE DATABASE smarthire_candidate
    OWNER smarthire
    ENCODING ''UTF8''
    LC_COLLATE ''en_US.utf8''
    LC_CTYPE ''en_US.utf8''
    TEMPLATE template0'
WHERE NOT EXISTS (
    SELECT FROM pg_database WHERE datname = 'smarthire_candidate'
)\gexec

-- ---------------------------------------------------------------------------
-- Database: smarthire_pipeline  (Pipeline Service)
-- ---------------------------------------------------------------------------
SELECT 'CREATE DATABASE smarthire_pipeline
    OWNER smarthire
    ENCODING ''UTF8''
    LC_COLLATE ''en_US.utf8''
    LC_CTYPE ''en_US.utf8''
    TEMPLATE template0'
WHERE NOT EXISTS (
    SELECT FROM pg_database WHERE datname = 'smarthire_pipeline'
)\gexec

-- ---------------------------------------------------------------------------
-- Database: smarthire_notification  (Notification Service)
-- ---------------------------------------------------------------------------
SELECT 'CREATE DATABASE smarthire_notification
    OWNER smarthire
    ENCODING ''UTF8''
    LC_COLLATE ''en_US.utf8''
    LC_CTYPE ''en_US.utf8''
    TEMPLATE template0'
WHERE NOT EXISTS (
    SELECT FROM pg_database WHERE datname = 'smarthire_notification'
)\gexec

-- ---------------------------------------------------------------------------
-- Database: smarthire_search_meta  (Search Service metadata)
-- ---------------------------------------------------------------------------
SELECT 'CREATE DATABASE smarthire_search_meta
    OWNER smarthire
    ENCODING ''UTF8''
    LC_COLLATE ''en_US.utf8''
    LC_CTYPE ''en_US.utf8''
    TEMPLATE template0'
WHERE NOT EXISTS (
    SELECT FROM pg_database WHERE datname = 'smarthire_search_meta'
)\gexec

-- ---------------------------------------------------------------------------
-- Grant connect privileges to smarthire on all databases
-- (Flyway migrations run as smarthire and need CONNECT + schema privileges)
-- ---------------------------------------------------------------------------
GRANT CONNECT ON DATABASE smarthire_auth       TO smarthire;
GRANT CONNECT ON DATABASE smarthire_job        TO smarthire;
GRANT CONNECT ON DATABASE smarthire_candidate  TO smarthire;
GRANT CONNECT ON DATABASE smarthire_pipeline   TO smarthire;
GRANT CONNECT ON DATABASE smarthire_notification TO smarthire;
GRANT CONNECT ON DATABASE smarthire_search_meta TO smarthire;

-- =============================================================================
-- Connect to smarthire_auth and configure schema
-- =============================================================================
\connect smarthire_auth

-- Enable UUID generation (used as primary keys throughout)
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Grant full schema privileges
GRANT ALL PRIVILEGES ON SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO smarthire;

-- =============================================================================
-- Connect to smarthire_job and configure schema
-- =============================================================================
\connect smarthire_job

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

GRANT ALL PRIVILEGES ON SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO smarthire;

-- =============================================================================
-- Connect to smarthire_candidate and configure schema
-- =============================================================================
\connect smarthire_candidate

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

GRANT ALL PRIVILEGES ON SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO smarthire;

-- =============================================================================
-- Connect to smarthire_pipeline and configure schema
-- =============================================================================
\connect smarthire_pipeline

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

GRANT ALL PRIVILEGES ON SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO smarthire;

-- =============================================================================
-- Connect to smarthire_notification and configure schema
-- =============================================================================
\connect smarthire_notification

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

GRANT ALL PRIVILEGES ON SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO smarthire;

-- =============================================================================
-- Connect to smarthire_search_meta and configure schema
-- =============================================================================
\connect smarthire_search_meta

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

GRANT ALL PRIVILEGES ON SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO smarthire;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO smarthire;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO smarthire;

-- =============================================================================
-- Verification: list all databases
-- =============================================================================
\connect postgres

SELECT
    datname AS database_name,
    pg_catalog.pg_get_userbyid(datdba) AS owner,
    pg_encoding_to_char(encoding) AS encoding
FROM
    pg_catalog.pg_database
WHERE
    datname LIKE 'smarthire_%'
ORDER BY
    datname;

-- =============================================================================
-- END OF INITIALIZATION
-- =============================================================================
-- Expected output: 6 databases listed
--   smarthire_auth
--   smarthire_candidate
--   smarthire_job
--   smarthire_notification
--   smarthire_pipeline
--   smarthire_search_meta
-- All owned by: smarthire
-- =============================================================================
