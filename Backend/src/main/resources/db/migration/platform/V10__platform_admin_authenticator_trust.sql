INSERT INTO platform.authorization_permissions(scope, code) VALUES
    ('PLATFORM','platform.admins.read'),
    ('PLATFORM','platform.admins.invite'),
    ('PLATFORM','platform.admins.roles.manage'),
    ('PLATFORM','platform.admins.sessions.revoke'),
    ('PLATFORM','platform.admins.credentials.manage'),
    ('PLATFORM','platform.admins.recovery.manage');

-- Keep runtime role/permission changes attributed to a real account while
-- allowing additive migration seed data to be recorded as a system event.
CREATE OR REPLACE FUNCTION platform.audit_authorization_change() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_actor_setting text; v_actor uuid; v_role text; v_permission text;
BEGIN
    v_actor_setting := current_setting('hich.security.actor_id',true);
    IF v_actor_setting IS NULL OR v_actor_setting='' THEN
        RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Role changes require an attributed actor';
    ELSIF v_actor_setting <> '00000000-0000-0000-0000-000000000000' THEN
        BEGIN
            v_actor := v_actor_setting::uuid;
        EXCEPTION WHEN invalid_text_representation THEN
            RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Role changes require an attributed actor';
        END;
    END IF;
    IF TG_TABLE_NAME='platform_account_roles' THEN
        v_role := COALESCE(NEW.role_code,OLD.role_code);
        PERFORM platform.record_security_audit(v_actor,NULL,'ROLE_CHANGED','ACCOUNT',
            COALESCE(NEW.account_id,OLD.account_id)::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
    ELSE
        v_role := COALESCE(NEW.role_code,OLD.role_code);
        v_permission := COALESCE(NEW.permission_code,OLD.permission_code);
        PERFORM platform.record_security_audit(v_actor,NULL,'ROLE_CHANGED','PERMISSION',
            COALESCE(NEW.scope,OLD.scope)||':'||v_role||':'||v_permission,
            'SUCCEEDED',pg_catalog.gen_random_uuid());
    END IF;
    RETURN COALESCE(NEW,OLD);
END;
$$;

-- A reserved zero UUID marks migration-generated audit events; it is not an
-- account and never authorizes runtime changes.
SELECT pg_catalog.set_config('hich.security.actor_id','00000000-0000-0000-0000-000000000000',true);

INSERT INTO platform.authorization_role_permissions(scope, role_code, permission_code) VALUES
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.admins.read'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.admins.invite'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.admins.roles.manage'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.admins.sessions.revoke'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.admins.credentials.manage'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.admins.recovery.manage'),
    ('PLATFORM','PLATFORM_ADMIN','platform.admins.read');

CREATE TABLE platform.platform_authenticator_metadata_state (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    blob_number integer NOT NULL CHECK (blob_number > 0),
    next_update date NOT NULL,
    signature_digest char(64) NOT NULL CHECK (signature_digest ~ '^[0-9a-f]{64}$'),
    trust_anchor_digest char(64) NOT NULL CHECK (trust_anchor_digest ~ '^[0-9a-f]{64}$'),
    fetched_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE FUNCTION platform.accept_platform_authenticator_metadata(
    p_blob_number integer, p_next_update date, p_signature_digest text, p_trust_anchor_digest text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_rows integer;
BEGIN
    IF p_blob_number IS NULL OR p_blob_number <= 0
       OR p_next_update IS NULL
       OR p_next_update <= (clock_timestamp() AT TIME ZONE 'UTC')::date
       OR p_signature_digest IS NULL OR p_signature_digest !~ '^[0-9a-f]{64}$'
       OR p_trust_anchor_digest IS NULL OR p_trust_anchor_digest !~ '^[0-9a-f]{64}$'
    THEN RETURN false; END IF;

    INSERT INTO platform.platform_authenticator_metadata_state(
        singleton, blob_number, next_update, signature_digest, trust_anchor_digest)
    VALUES (true, p_blob_number, p_next_update, p_signature_digest, p_trust_anchor_digest)
    ON CONFLICT (singleton) DO UPDATE SET
        blob_number=EXCLUDED.blob_number,
        next_update=EXCLUDED.next_update,
        signature_digest=EXCLUDED.signature_digest,
        trust_anchor_digest=EXCLUDED.trust_anchor_digest,
        fetched_at=clock_timestamp()
    WHERE platform.platform_authenticator_metadata_state.blob_number < EXCLUDED.blob_number
       OR (platform.platform_authenticator_metadata_state.blob_number = EXCLUDED.blob_number
           AND platform.platform_authenticator_metadata_state.next_update = EXCLUDED.next_update
           AND platform.platform_authenticator_metadata_state.signature_digest = EXCLUDED.signature_digest
           AND platform.platform_authenticator_metadata_state.trust_anchor_digest = EXCLUDED.trust_anchor_digest);
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    RETURN v_rows = 1;
END;
$$;

REVOKE ALL ON platform.platform_authenticator_metadata_state FROM PUBLIC, hich_runtime;
REVOKE ALL ON FUNCTION platform.accept_platform_authenticator_metadata(integer,date,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.accept_platform_authenticator_metadata(integer,date,text,text) TO hich_runtime;
