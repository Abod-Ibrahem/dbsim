-- Creates dbsim_app, the user the app connects as, and gives it its permissions.
-- Run as postgres, after files 01, 02 and 03. Run it again whenever file 01 is run again.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'dbsim_app') THEN
        CREATE ROLE dbsim_app LOGIN;
    END IF;
END $$;

GRANT USAGE ON SCHEMA dbsim TO dbsim_app;

-- ALL TABLES includes the views.
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA dbsim TO dbsim_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA dbsim TO dbsim_app;
GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA dbsim TO dbsim_app;
