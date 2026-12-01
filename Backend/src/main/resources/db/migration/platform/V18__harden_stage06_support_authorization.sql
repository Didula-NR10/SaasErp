-- Harden Stage 06 support mutations so they are bound to the current session.

CREATE FUNCTION platform.authorize_customer_session(
 p_session uuid,p_account uuid,p_hostname text,p_company uuid)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_session IS NULL OR p_account IS NULL OR p_hostname IS NULL THEN RETURN false; END IF;
 PERFORM 1
 FROM platform.authentication_sessions s
 JOIN platform.accounts a ON a.id=s.account_id
 JOIN platform.auth_companies c ON c.id=s.company_id
 WHERE s.id=p_session AND s.account_id=p_account
   AND s.hostname=p_hostname AND s.revoked_at IS NULL
   AND s.created_at+CASE WHEN s.privileged_session THEN INTERVAL '8 hours' ELSE INTERVAL '12 hours' END>clock_timestamp()
   AND a.status='ACTIVE' AND a.email_verified AND NOT a.privileged
   AND a.security_version=s.account_version
   AND c.hostname=s.hostname
   AND (p_company IS NULL OR s.company_id=p_company);
 RETURN FOUND;
END;
$$;

DROP FUNCTION platform.create_support_ticket(uuid,uuid,text,text,text,text);
CREATE FUNCTION platform.create_support_ticket(
 p_session uuid,p_account uuid,p_hostname text,p_company uuid,
 p_subject text,p_category text,p_description text,p_priority text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF NOT platform.authorize_customer_session(p_session,p_account,p_hostname,p_company)
    OR p_subject IS NULL OR length(btrim(p_subject)) NOT BETWEEN 3 AND 160
    OR p_description IS NULL OR length(btrim(p_description)) NOT BETWEEN 1 AND 5000
    OR p_category NOT IN ('ACCOUNT','BILLING','CATALOGUE','MEMBERSHIP','SECURITY','TECHNICAL')
    OR p_priority NOT IN ('LOW','NORMAL','HIGH','URGENT') THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Support ticket denied';
 END IF;
 INSERT INTO platform.support_tickets(id,account_id,company_id,subject,category,description,priority)
 VALUES(v_id,p_account,p_company,btrim(p_subject),p_category,btrim(p_description),p_priority);
 PERFORM platform.record_security_audit(p_account,p_company,'SUPPORT_TICKET_CREATED','SUPPORT_TICKET',
   v_id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN v_id;
END;
$$;

DROP FUNCTION platform.customer_support_reply(uuid,uuid,bigint,text);
CREATE FUNCTION platform.customer_support_reply(
 p_session uuid,p_account uuid,p_hostname text,p_ticket uuid,p_version bigint,p_message text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF NOT platform.authorize_customer_session(p_session,p_account,p_hostname,NULL)
    OR p_message IS NULL OR length(btrim(p_message)) NOT BETWEEN 1 AND 5000 THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Support reply denied';
 END IF;
 PERFORM 1 FROM platform.support_tickets
 WHERE id=p_ticket AND account_id=p_account AND version=p_version AND status<> 'CLOSED';
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Support ticket changed concurrently'; END IF;
 INSERT INTO platform.support_ticket_replies(id,ticket_id,author_id,visibility,message)
 VALUES(v_id,p_ticket,p_account,'CUSTOMER',btrim(p_message));
 UPDATE platform.support_tickets SET updated_at=clock_timestamp(),version=version+1
 WHERE id=p_ticket AND version=p_version;
 PERFORM platform.record_security_audit(p_account,NULL,'SUPPORT_TICKET_REPLIED','SUPPORT_TICKET',
   p_ticket::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN v_id;
END;
$$;

CREATE OR REPLACE FUNCTION platform.assign_support_ticket(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_ticket uuid,p_version bigint,p_assignee uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.support.manage')
    OR EXISTS(
      SELECT 1 FROM platform.platform_account_roles par
      WHERE par.account_id=p_account AND par.active
        AND par.role_code='PLATFORM_SUPPORT_OFFICER')
       AND NOT EXISTS(
         SELECT 1 FROM platform.platform_account_roles par
         WHERE par.account_id=p_account AND par.active
           AND par.role_code IN ('PLATFORM_SUPER_ADMIN','PLATFORM_ADMIN'))
 THEN RETURN false; END IF;
 IF NOT EXISTS(
      SELECT 1 FROM platform.platform_account_roles par
      JOIN platform.authorization_role_permissions rp
       ON rp.scope='PLATFORM' AND rp.role_code=par.role_code
      WHERE par.account_id=p_assignee AND par.active
        AND rp.permission_code='platform.support.manage')
 THEN RETURN false; END IF;
 UPDATE platform.support_tickets
 SET assigned_admin_id=p_assignee,version=version+1,updated_at=clock_timestamp()
 WHERE id=p_ticket AND version=p_version AND status<> 'CLOSED';
 IF NOT FOUND THEN RETURN false; END IF;
 PERFORM platform.record_security_audit(p_account,NULL,'SUPPORT_TICKET_ASSIGNED','SUPPORT_TICKET',
   p_ticket::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION platform.add_support_reply(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_ticket uuid,p_version bigint,
 p_visibility text,p_message text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.support.manage')
    OR p_visibility NOT IN ('CUSTOMER','INTERNAL')
    OR p_message IS NULL OR length(btrim(p_message)) NOT BETWEEN 1 AND 5000 THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Support reply denied';
 END IF;
 IF p_visibility='INTERNAL' AND NOT platform.authorize_platform_session(
    p_session,p_account,p_binding,p_hostname,'platform.support.notes') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Internal notes denied';
 END IF;
 IF EXISTS(
    SELECT 1 FROM platform.platform_account_roles par
    WHERE par.account_id=p_account AND par.active AND par.role_code='PLATFORM_SUPPORT_OFFICER'
      AND NOT EXISTS(
        SELECT 1 FROM platform.platform_account_roles privileged
        WHERE privileged.account_id=p_account AND privileged.active
          AND privileged.role_code IN ('PLATFORM_SUPER_ADMIN','PLATFORM_ADMIN'))
 ) AND NOT EXISTS(
    SELECT 1 FROM platform.support_tickets t
    WHERE t.id=p_ticket AND t.assigned_admin_id=p_account
 ) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Ticket outside assigned support scope';
 END IF;
 PERFORM 1 FROM platform.support_tickets WHERE id=p_ticket AND version=p_version;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Support ticket changed concurrently'; END IF;
 INSERT INTO platform.support_ticket_replies(id,ticket_id,author_id,visibility,message)
 VALUES(v_id,p_ticket,p_account,p_visibility,btrim(p_message));
 UPDATE platform.support_tickets SET updated_at=clock_timestamp(),version=version+1
 WHERE id=p_ticket AND version=p_version;
 PERFORM platform.record_security_audit(p_account,NULL,'SUPPORT_TICKET_REPLIED','SUPPORT_TICKET',
   p_ticket::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN v_id;
END;
$$;

REVOKE ALL ON FUNCTION platform.authorize_customer_session(uuid,uuid,text,uuid),
 platform.create_support_ticket(uuid,uuid,text,uuid,text,text,text,text),
 platform.customer_support_reply(uuid,uuid,text,uuid,bigint,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.authorize_customer_session(uuid,uuid,text,uuid),
 platform.create_support_ticket(uuid,uuid,text,uuid,text,text,text,text),
 platform.customer_support_reply(uuid,uuid,text,uuid,bigint,text) TO hich_runtime;

REVOKE ALL ON FUNCTION platform.assign_support_ticket(uuid,uuid,text,text,uuid,bigint,uuid),
 platform.add_support_reply(uuid,uuid,text,text,uuid,bigint,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.assign_support_ticket(uuid,uuid,text,text,uuid,bigint,uuid),
 platform.add_support_reply(uuid,uuid,text,text,uuid,bigint,text,text) TO hich_runtime;
