-- Stage 06 mutations are transactionally controlled by database functions.

REVOKE INSERT,UPDATE ON platform.support_tickets FROM hich_runtime;
REVOKE INSERT,UPDATE,DELETE ON platform.support_ticket_replies FROM hich_runtime;
REVOKE INSERT,UPDATE,DELETE ON platform.announcements FROM hich_runtime;
REVOKE INSERT,UPDATE,DELETE ON platform.notification_deliveries FROM hich_runtime;

CREATE FUNCTION platform.create_support_ticket(
 p_account uuid,p_company uuid,p_subject text,p_category text,p_description text,p_priority text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF p_account IS NULL OR length(p_subject) NOT BETWEEN 3 AND 160
    OR length(btrim(p_description)) NOT BETWEEN 1 AND 5000
    OR p_category NOT IN ('ACCOUNT','BILLING','CATALOGUE','MEMBERSHIP','SECURITY','TECHNICAL')
    OR p_priority NOT IN ('LOW','NORMAL','HIGH','URGENT') THEN
   RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid support ticket';
 END IF;
 IF p_company IS NOT NULL AND NOT EXISTS(
   SELECT 1 FROM platform.company_memberships m
   WHERE m.account_id=p_account AND m.company_id=p_company AND m.membership_status='ACTIVE'
 ) THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Invalid company ticket scope'; END IF;
 INSERT INTO platform.support_tickets(id,account_id,company_id,subject,category,description,priority)
 VALUES(v_id,p_account,p_company,btrim(p_subject),p_category,btrim(p_description),p_priority);
 PERFORM platform.record_security_audit(p_account,p_company,'SUPPORT_TICKET_CREATED','SUPPORT_TICKET',
   v_id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN v_id;
END;
$$;

CREATE FUNCTION platform.assign_support_ticket(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_ticket uuid,p_version bigint,p_assignee uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.support.manage')
    OR NOT EXISTS(
      SELECT 1 FROM platform.platform_account_roles par
      JOIN platform.authorization_role_permissions rp
       ON rp.scope='PLATFORM' AND rp.role_code=par.role_code
      WHERE par.account_id=p_assignee AND par.active=true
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

CREATE FUNCTION platform.add_support_reply(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_ticket uuid,p_version bigint,
 p_visibility text,p_message text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.support.manage')
    OR p_visibility NOT IN ('CUSTOMER','INTERNAL')
    OR length(btrim(p_message)) NOT BETWEEN 1 AND 5000
 THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Support reply denied'; END IF;
 IF p_visibility='INTERNAL' AND NOT platform.authorize_platform_session(
    p_session,p_account,p_binding,p_hostname,'platform.support.notes')
 THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Internal notes denied'; END IF;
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

CREATE FUNCTION platform.customer_support_reply(
 p_account uuid,p_ticket uuid,p_version bigint,p_message text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF length(btrim(p_message)) NOT BETWEEN 1 AND 5000 THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid reply';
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

CREATE FUNCTION platform.create_stage06_announcement(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_title text,p_message text,
 p_severity text,p_audience_type text,p_audience_key text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.announcements.manage')
    OR length(btrim(p_title)) NOT BETWEEN 3 AND 160
    OR length(btrim(p_message)) NOT BETWEEN 1 AND 5000
    OR p_severity NOT IN ('INFO','WARNING','MAINTENANCE','CRITICAL')
    OR p_audience_type NOT IN ('ALL_CUSTOMERS','CUSTOMER_ACCOUNT','COMPANY','PRODUCT')
    OR (p_audience_type<>'ALL_CUSTOMERS' AND (p_audience_key IS NULL OR length(p_audience_key)>128))
 THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Announcement denied'; END IF;
 INSERT INTO platform.announcements(id,title,message,severity,audience_type,audience_key,author_id,state)
 VALUES(v_id,btrim(p_title),btrim(p_message),p_severity,p_audience_type,p_audience_key,p_account,'DRAFT');
 PERFORM platform.record_security_audit(p_account,NULL,'ANNOUNCEMENT_CREATED','ANNOUNCEMENT',
   v_id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN v_id;
END;
$$;

CREATE FUNCTION platform.publish_stage06_announcement(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_id uuid,p_version bigint,p_expires_at timestamptz)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.announcements.publish')
    OR (p_expires_at IS NOT NULL AND p_expires_at<=clock_timestamp())
 THEN RETURN false; END IF;
 UPDATE platform.announcements
 SET state='PUBLISHED',published_at=clock_timestamp(),expires_at=p_expires_at,
     version=version+1,updated_at=clock_timestamp()
 WHERE id=p_id AND version=p_version AND state='DRAFT';
 IF NOT FOUND THEN RETURN false; END IF;
 PERFORM platform.record_security_audit(p_account,NULL,'ANNOUNCEMENT_PUBLISHED','ANNOUNCEMENT',
   p_id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN true;
END;
$$;

CREATE FUNCTION platform.withdraw_stage06_announcement(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_id uuid,p_version bigint)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.announcements.manage')
 THEN RETURN false; END IF;
 UPDATE platform.announcements SET state='WITHDRAWN',version=version+1,updated_at=clock_timestamp()
 WHERE id=p_id AND version=p_version AND state='PUBLISHED';
 IF NOT FOUND THEN RETURN false; END IF;
 PERFORM platform.record_security_audit(p_account,NULL,'ANNOUNCEMENT_WITHDRAWN','ANNOUNCEMENT',
   p_id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN true;
END;
$$;

CREATE FUNCTION platform.enqueue_stage06_notification(
 p_event uuid,p_kind text,p_account uuid,p_company uuid,p_template text,p_parameters jsonb)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF p_event IS NULL OR p_kind IS NULL OR p_template IS NULL OR p_parameters IS NULL
    OR length(p_kind)>64 OR length(p_template)>96 THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid notification';
 END IF;
 INSERT INTO platform.notification_deliveries(
   id,event_id,kind,account_id,company_id,template_key,template_parameters)
 VALUES(v_id,p_event,p_kind,p_account,p_company,p_template,p_parameters)
 ON CONFLICT(event_id) DO NOTHING
 RETURNING id INTO v_id;
 IF v_id IS NULL THEN
   SELECT id INTO v_id FROM platform.notification_deliveries WHERE event_id=p_event;
 END IF;
 PERFORM platform.record_security_audit(p_account,p_company,'NOTIFICATION_CREATED','NOTIFICATION',
   v_id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN v_id;
END;
$$;

REVOKE ALL ON FUNCTION platform.create_support_ticket(uuid,uuid,text,text,text,text),
 platform.assign_support_ticket(uuid,uuid,text,text,uuid,bigint,uuid),
 platform.add_support_reply(uuid,uuid,text,text,uuid,bigint,text,text),
 platform.customer_support_reply(uuid,uuid,bigint,text),
 platform.create_stage06_announcement(uuid,uuid,text,text,text,text,text,text,text),
 platform.publish_stage06_announcement(uuid,uuid,text,text,uuid,bigint,timestamptz),
 platform.withdraw_stage06_announcement(uuid,uuid,text,text,uuid,bigint),
 platform.enqueue_stage06_notification(uuid,text,uuid,uuid,text,jsonb) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.create_support_ticket(uuid,uuid,text,text,text,text),
 platform.assign_support_ticket(uuid,uuid,text,text,uuid,bigint,uuid),
 platform.add_support_reply(uuid,uuid,text,text,uuid,bigint,text,text),
 platform.customer_support_reply(uuid,uuid,bigint,text),
 platform.create_stage06_announcement(uuid,uuid,text,text,text,text,text,text,text),
 platform.publish_stage06_announcement(uuid,uuid,text,text,uuid,bigint,timestamptz),
 platform.withdraw_stage06_announcement(uuid,uuid,text,text,uuid,bigint),
 platform.enqueue_stage06_notification(uuid,text,uuid,uuid,text,jsonb) TO hich_runtime;
