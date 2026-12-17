\set ON_ERROR_STOP on
-- Disposable CI only. Exact previously captured role helpers, synthetic rows.
CREATE ROLE stability_fixture_authenticator LOGIN NOINHERIT PASSWORD 'fixture_http_only';
GRANT anon,authenticated TO stability_fixture_authenticator;
CREATE OR REPLACE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$
 SELECT nullif(coalesce(nullif(current_setting('request.jwt.claims',true),'')::jsonb->>'sub',current_setting('fixture.uid',true)),'')::uuid
$$;
-- The SQL observation test rolls back its installation, but retains setup rows.
BEGIN;
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/session_duty_observations.sql
UPDATE halaqati_stability_private.session_duty_rollout SET enabled=true WHERE singleton;
COMMIT;
