-- OWNER ONLY, during a drained maintenance window. Never invoked by HTTP or application startup.
-- Required psql variables: actor_id, correlation_id, next_epoch. See canonical 02G cutover sequence.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='15s';
SELECT set_config('hich.cutover_epoch', :'next_epoch', true);
DO $$ BEGIN
 IF current_setting('hich.cutover_epoch') !~ '^[a-z0-9_-]{16,64}$' THEN
  RAISE EXCEPTION 'Invalid session security epoch';
 END IF;
END $$;
LOCK TABLE platform.authentication_sessions, platform.platform_administrator_sessions IN EXCLUSIVE MODE;
UPDATE platform.authentication_sessions SET revoked_at=clock_timestamp() WHERE revoked_at IS NULL;
UPDATE platform.platform_administrator_sessions SET revoked_at=clock_timestamp() WHERE revoked_at IS NULL;
SELECT platform.record_security_audit(:'actor_id'::uuid,NULL,'SESSIONS_REVOKED','SESSION',
 'security-epoch.' || current_setting('hich.cutover_epoch'),'SUCCEEDED',:'correlation_id'::uuid);
COMMIT;
-- Only after this commit: publish a never-used epoch in the protected keyring manifest and restart
-- corrected binaries only. Redis restore never restores the external manifest or PostgreSQL authority.
