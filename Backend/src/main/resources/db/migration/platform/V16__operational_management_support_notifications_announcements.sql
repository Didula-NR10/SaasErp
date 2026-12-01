-- Stage 06 operational management. Runtime access remains restricted to functions.

INSERT INTO platform.authorization_permissions(scope,code) VALUES
 ('PLATFORM','platform.dashboard.read'),
 ('PLATFORM','platform.support.read'),
 ('PLATFORM','platform.support.manage'),
 ('PLATFORM','platform.support.notes'),
 ('PLATFORM','platform.audit.read'),
 ('PLATFORM','platform.notification.read'),
 ('PLATFORM','platform.notification.manage'),
 ('PLATFORM','platform.announcements.read'),
 ('PLATFORM','platform.announcements.manage'),
 ('PLATFORM','platform.announcements.publish'),
 ('PLATFORM','platform.operations.health.read')
ON CONFLICT (scope,code) DO NOTHING;

INSERT INTO platform.authorization_roles(scope,code) VALUES
 ('PLATFORM','PLATFORM_SUPPORT_OFFICER'),
 ('PLATFORM','PLATFORM_BILLING_OFFICER'),
 ('PLATFORM','PLATFORM_TECHNICAL_OPERATOR'),
 ('PLATFORM','PLATFORM_AUDITOR')
ON CONFLICT DO NOTHING;

SELECT pg_catalog.set_config('hich.security.actor_id','00000000-0000-0000-0000-000000000000',true);
INSERT INTO platform.authorization_role_permissions(scope,role_code,permission_code) VALUES
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.dashboard.read'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.support.read'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.support.manage'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.support.notes'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.audit.read'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.notification.read'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.notification.manage'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.announcements.read'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.announcements.manage'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.announcements.publish'),
 ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.operations.health.read'),
 ('PLATFORM','PLATFORM_ADMIN','platform.dashboard.read'),
 ('PLATFORM','PLATFORM_ADMIN','platform.support.read'),
 ('PLATFORM','PLATFORM_ADMIN','platform.support.manage'),
 ('PLATFORM','PLATFORM_ADMIN','platform.support.notes'),
 ('PLATFORM','PLATFORM_ADMIN','platform.audit.read'),
 ('PLATFORM','PLATFORM_ADMIN','platform.notification.read'),
 ('PLATFORM','PLATFORM_ADMIN','platform.notification.manage'),
 ('PLATFORM','PLATFORM_ADMIN','platform.announcements.read'),
 ('PLATFORM','PLATFORM_ADMIN','platform.announcements.manage'),
 ('PLATFORM','PLATFORM_ADMIN','platform.announcements.publish'),
 ('PLATFORM','PLATFORM_SUPPORT_OFFICER','platform.dashboard.read'),
 ('PLATFORM','PLATFORM_SUPPORT_OFFICER','platform.support.read'),
 ('PLATFORM','PLATFORM_SUPPORT_OFFICER','platform.support.manage'),
 ('PLATFORM','PLATFORM_SUPPORT_OFFICER','platform.support.notes'),
 ('PLATFORM','PLATFORM_SUPPORT_OFFICER','platform.announcements.read'),
 ('PLATFORM','PLATFORM_BILLING_OFFICER','platform.dashboard.read'),
 ('PLATFORM','PLATFORM_AUDITOR','platform.dashboard.read'),
 ('PLATFORM','PLATFORM_AUDITOR','platform.audit.read'),
 ('PLATFORM','PLATFORM_AUDITOR','platform.support.read'),
 ('PLATFORM','PLATFORM_TECHNICAL_OPERATOR','platform.operations.health.read'),
 ('PLATFORM','PLATFORM_TECHNICAL_OPERATOR','platform.notification.read')
ON CONFLICT DO NOTHING;
SELECT pg_catalog.set_config('hich.security.actor_id','',true);

CREATE TABLE platform.support_tickets (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    company_id uuid REFERENCES platform.auth_companies(id),
    subject varchar(160) NOT NULL,
    category varchar(32) NOT NULL,
    description varchar(5000) NOT NULL,
    priority varchar(16) NOT NULL DEFAULT 'NORMAL'
        CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT')),
    status varchar(24) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN','IN_PROGRESS','WAITING_FOR_CUSTOMER','RESOLVED','CLOSED')),
    assigned_admin_id uuid REFERENCES platform.accounts(id),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (pg_catalog.length(pg_catalog.btrim(subject)) BETWEEN 3 AND 160),
    CHECK (pg_catalog.length(pg_catalog.btrim(description)) BETWEEN 1 AND 5000),
    CHECK (category ~ '^[A-Z][A-Z0-9_]{1,31}$')
);
CREATE INDEX support_tickets_account_created_idx ON platform.support_tickets(account_id,created_at DESC);
CREATE INDEX support_tickets_status_priority_idx ON platform.support_tickets(status,priority,updated_at DESC);
CREATE INDEX support_tickets_assigned_idx ON platform.support_tickets(assigned_admin_id,status,updated_at DESC);

CREATE TABLE platform.support_ticket_replies (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    ticket_id uuid NOT NULL REFERENCES platform.support_tickets(id) ON DELETE RESTRICT,
    author_id uuid NOT NULL REFERENCES platform.accounts(id),
    visibility varchar(16) NOT NULL CHECK (visibility IN ('CUSTOMER','INTERNAL')),
    message varchar(5000) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (pg_catalog.length(pg_catalog.btrim(message)) BETWEEN 1 AND 5000)
);
CREATE INDEX support_ticket_replies_ticket_created_idx
    ON platform.support_ticket_replies(ticket_id,created_at,id);
CREATE FUNCTION platform.reject_support_reply_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Support replies are append-only';
END;
$$;
CREATE TRIGGER support_ticket_replies_append_only
    BEFORE UPDATE OR DELETE ON platform.support_ticket_replies
    FOR EACH ROW EXECUTE FUNCTION platform.reject_support_reply_mutation();

CREATE TABLE platform.announcements (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    title varchar(160) NOT NULL,
    message varchar(5000) NOT NULL,
    severity varchar(16) NOT NULL CHECK (severity IN ('INFO','WARNING','MAINTENANCE','CRITICAL')),
    state varchar(16) NOT NULL DEFAULT 'DRAFT'
        CHECK (state IN ('DRAFT','PUBLISHED','WITHDRAWN')),
    audience_type varchar(24) NOT NULL CHECK (audience_type IN ('ALL_CUSTOMERS','CUSTOMER_ACCOUNT','COMPANY','PRODUCT')),
    audience_key varchar(128),
    author_id uuid NOT NULL REFERENCES platform.accounts(id),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    published_at timestamptz,
    expires_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (pg_catalog.length(pg_catalog.btrim(title)) BETWEEN 3 AND 160),
    CHECK (pg_catalog.length(pg_catalog.btrim(message)) BETWEEN 1 AND 5000),
    CHECK ((state='PUBLISHED')=(published_at IS NOT NULL)),
    CHECK (expires_at IS NULL OR expires_at>created_at),
    CHECK ((audience_type='ALL_CUSTOMERS' AND audience_key IS NULL)
        OR (audience_type<>'ALL_CUSTOMERS' AND audience_key IS NOT NULL))
);
CREATE INDEX announcements_active_idx
    ON platform.announcements(state,published_at,expires_at) WHERE state='PUBLISHED';

CREATE TABLE platform.notification_deliveries (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    event_id uuid NOT NULL UNIQUE,
    kind varchar(64) NOT NULL,
    account_id uuid REFERENCES platform.accounts(id),
    company_id uuid REFERENCES platform.auth_companies(id),
    template_key varchar(96) NOT NULL,
    template_parameters jsonb NOT NULL DEFAULT '{}'::jsonb,
    status varchar(16) NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED','IN_PROGRESS','SENT','DELIVERED','PERMANENT_FAILURE','UNAVAILABLE')),
    attempt_count integer NOT NULL DEFAULT 0 CHECK (attempt_count>=0 AND attempt_count<=10),
    next_attempt_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    last_attempt_at timestamptz,
    provider_reference varchar(255),
    confirmed_at timestamptz,
    permanent_failure_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (confirmed_at IS NULL OR status='DELIVERED'),
    CHECK (permanent_failure_at IS NULL OR status='PERMANENT_FAILURE')
);
CREATE UNIQUE INDEX notification_deliveries_event_id_idx ON platform.notification_deliveries(event_id);
CREATE INDEX notification_deliveries_worker_idx
    ON platform.notification_deliveries(status,next_attempt_at,created_at)
    WHERE status IN ('QUEUED','IN_PROGRESS','UNAVAILABLE');

ALTER TABLE platform.security_audit_events DROP CONSTRAINT security_audit_events_action_check;
ALTER TABLE platform.security_audit_events ADD CONSTRAINT security_audit_events_action_check CHECK (action IN (
 'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
 'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
 'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
 'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
 'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED',
 'DUAL_APPROVAL_GRANTED','DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED',
 'DUAL_APPROVAL_CONSUMED','REGISTRATION_POLICY_CHANGED','ACCOUNT_APPROVED',
 'ACCOUNT_REJECTED','ACCOUNT_SUSPENDED','ACCOUNT_REACTIVATED',
 'COMPANY_REGISTERED','COMPANY_SUSPENDED','COMPANY_REACTIVATED',
 'MEMBERSHIP_INVITATION_CREATED','MEMBERSHIP_INVITATION_ACCEPTED',
 'MEMBERSHIP_INVITATION_REVOKED','MEMBERSHIP_SUSPENDED','MEMBERSHIP_REACTIVATED','MEMBERSHIP_REMOVED',
 'CATALOG_PRODUCT_CREATED','CATALOG_PRODUCT_UPDATED','CATALOG_PRODUCT_AVAILABILITY_CHANGED',
 'CATALOG_PLAN_CREATED','CATALOG_PLAN_DRAFT_CREATED','CATALOG_PLAN_DRAFT_UPDATED',
 'CATALOG_PLAN_PUBLISHED','CATALOG_PLAN_RETIRED','CATALOG_FEATURE_UPDATED',
 'SUPPORT_TICKET_CREATED','SUPPORT_TICKET_ASSIGNED','SUPPORT_TICKET_REPLIED',
 'SUPPORT_TICKET_STATUS_CHANGED','SUPPORT_TICKET_PRIORITY_CHANGED',
 'ANNOUNCEMENT_CREATED','ANNOUNCEMENT_PUBLISHED','ANNOUNCEMENT_WITHDRAWN',
 'NOTIFICATION_CREATED','NOTIFICATION_DELIVERY_ATTEMPTED','NOTIFICATION_DELIVERED',
 'NOTIFICATION_PERMANENT_FAILURE','DASHBOARD_READ','AUDIT_READ','OPERATIONAL_HEALTH_READ'));

ALTER TABLE platform.security_audit_events DROP CONSTRAINT security_audit_events_target_type_check;
ALTER TABLE platform.security_audit_events ADD CONSTRAINT security_audit_events_target_type_check
 CHECK (target_type IN ('ACCOUNT','COMPANY','MEMBERSHIP','SESSION','PERMISSION','CREDENTIAL','STEP_UP','APPROVAL','RESOURCE','SUPPORT_TICKET','NOTIFICATION','ANNOUNCEMENT','AUDIT'));

CREATE OR REPLACE FUNCTION platform.record_security_audit(
 p_actor uuid,p_company uuid,p_action text,p_target_type text,p_target_id text,p_outcome text,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid(); v_time timestamptz:=pg_catalog.clock_timestamp();
BEGIN
 IF p_action NOT IN (
 'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
 'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
 'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
 'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
 'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED','DUAL_APPROVAL_GRANTED',
 'DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED','DUAL_APPROVAL_CONSUMED',
 'REGISTRATION_POLICY_CHANGED','ACCOUNT_APPROVED','ACCOUNT_REJECTED','ACCOUNT_SUSPENDED','ACCOUNT_REACTIVATED',
 'COMPANY_REGISTERED','COMPANY_SUSPENDED','COMPANY_REACTIVATED',
 'MEMBERSHIP_INVITATION_CREATED','MEMBERSHIP_INVITATION_ACCEPTED','MEMBERSHIP_INVITATION_REVOKED',
 'MEMBERSHIP_SUSPENDED','MEMBERSHIP_REACTIVATED','MEMBERSHIP_REMOVED',
 'CATALOG_PRODUCT_CREATED','CATALOG_PRODUCT_UPDATED','CATALOG_PRODUCT_AVAILABILITY_CHANGED',
 'CATALOG_PLAN_CREATED','CATALOG_PLAN_DRAFT_CREATED','CATALOG_PLAN_DRAFT_UPDATED',
 'CATALOG_PLAN_PUBLISHED','CATALOG_PLAN_RETIRED','CATALOG_FEATURE_UPDATED',
 'SUPPORT_TICKET_CREATED','SUPPORT_TICKET_ASSIGNED','SUPPORT_TICKET_REPLIED',
 'SUPPORT_TICKET_STATUS_CHANGED','SUPPORT_TICKET_PRIORITY_CHANGED',
 'ANNOUNCEMENT_CREATED','ANNOUNCEMENT_PUBLISHED','ANNOUNCEMENT_WITHDRAWN',
 'NOTIFICATION_CREATED','NOTIFICATION_DELIVERY_ATTEMPTED','NOTIFICATION_DELIVERED',
 'NOTIFICATION_PERMANENT_FAILURE','DASHBOARD_READ','AUDIT_READ','OPERATIONAL_HEALTH_READ')
 OR p_target_type NOT IN ('ACCOUNT','COMPANY','MEMBERSHIP','SESSION','PERMISSION','CREDENTIAL','STEP_UP','APPROVAL','RESOURCE','SUPPORT_TICKET','NOTIFICATION','ANNOUNCEMENT','AUDIT')
 OR p_outcome NOT IN ('SUCCEEDED','DENIED','FAILED','CANCELLED','EXPIRED','CONSUMED')
 OR p_correlation IS NULL
 OR (p_target_id IS NOT NULL AND (length(p_target_id)>128 OR p_target_id !~ '^[A-Za-z0-9._:-]{1,128}$'))
 OR (p_actor IS NOT NULL AND NOT EXISTS(SELECT 1 FROM platform.accounts WHERE id=p_actor))
 OR (p_company IS NOT NULL AND NOT EXISTS(SELECT 1 FROM platform.auth_companies WHERE id=p_company))
 THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid security audit event'; END IF;
 INSERT INTO platform.security_audit_events(id,actor_id,company_id,action,target_type,target_id,outcome,occurred_at,correlation_id,event_digest)
 VALUES(v_id,p_actor,p_company,p_action,p_target_type,p_target_id,p_outcome,v_time,p_correlation,
 pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(pg_catalog.jsonb_build_array(v_id,p_actor,p_company,p_action,p_target_type,p_target_id,p_outcome,v_time,p_correlation)::text,'UTF8')),'hex'));
 RETURN v_id;
END;
$$;

CREATE FUNCTION platform.dashboard_summary(p_session uuid,p_account uuid,p_binding text,p_hostname text)
RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
 SELECT jsonb_build_object(
  'generatedAt',clock_timestamp(),
  'accounts',jsonb_build_object(
   'registered',(SELECT count(*) FROM platform.accounts),
   'active',(SELECT count(*) FROM platform.accounts WHERE status='ACTIVE'),
   'unverified',(SELECT count(*) FROM platform.accounts WHERE email_verified=false),
   'awaitingApproval',(SELECT count(*) FROM platform.accounts WHERE status='PENDING_ADMIN_APPROVAL'),
   'rejected',(SELECT count(*) FROM platform.accounts WHERE status='REJECTED'),
   'suspended',(SELECT count(*) FROM platform.accounts WHERE status='SUSPENDED')),
  'companies',jsonb_build_object(
   'registered',(SELECT count(*) FROM platform.auth_companies),
   'active',(SELECT count(*) FROM platform.company_profiles WHERE administrative_status='ACTIVE'),
   'pending',(SELECT count(*) FROM platform.company_profiles WHERE administrative_status='PENDING'),
   'suspended',(SELECT count(*) FROM platform.company_profiles WHERE administrative_status='SUSPENDED'),
   'closed',(SELECT count(*) FROM platform.company_profiles WHERE administrative_status='CLOSED')),
  'catalogue',jsonb_build_object(
   'availableProducts',(SELECT count(*) FROM platform.catalog_products WHERE availability='AVAILABLE'),
   'publishedPlans',(SELECT count(*) FROM platform.catalog_plan_versions WHERE state='PUBLISHED'),
   'draftPlans',(SELECT count(*) FROM platform.catalog_plan_versions WHERE state='DRAFT')),
  'support',jsonb_build_object(
   'open',(SELECT count(*) FROM platform.support_tickets WHERE status='OPEN'),
   'assigned',(SELECT count(*) FROM platform.support_tickets WHERE assigned_admin_id IS NOT NULL AND status NOT IN ('RESOLVED','CLOSED')),
   'unresolved',(SELECT count(*) FROM platform.support_tickets WHERE status NOT IN ('RESOLVED','CLOSED'))),
  'futureMetrics',jsonb_build_object(
   'billing','UNAVAILABLE_PHASE_06',
   'activePaidSubscriptions','UNAVAILABLE_PHASE_06',
   'expiredSubscriptions','UNAVAILABLE_PHASE_06',
   'expiringSubscriptions','UNAVAILABLE_PHASE_06',
   'monthlyRecurringRevenue','UNAVAILABLE_PHASE_06',
   'paymentTransactions','UNAVAILABLE_PHASE_06',
   'failedPayments','UNAVAILABLE_PHASE_06',
   'refunds','UNAVAILABLE_PHASE_06',
   'provisioningJobs','UNAVAILABLE_PHASE_07',
   'provisionedErps','UNAVAILABLE_PHASE_07',
   'failedProvisioningJobs','UNAVAILABLE_PHASE_07',
   'tenantStorageUsage','UNAVAILABLE_PHASE_07'))
 WHERE platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.dashboard.read');
$$;

REVOKE ALL ON platform.support_tickets,platform.support_ticket_replies,platform.announcements,platform.notification_deliveries FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.dashboard_summary(uuid,uuid,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.dashboard_summary(uuid,uuid,text,text) TO hich_runtime;

GRANT SELECT ON platform.support_tickets,platform.support_ticket_replies,platform.announcements TO hich_runtime;
GRANT SELECT ON platform.notification_deliveries TO hich_runtime;
GRANT INSERT(subject,category,description,priority,account_id,company_id) ON platform.support_tickets TO hich_runtime;
GRANT UPDATE(status,assigned_admin_id,priority,version,updated_at) ON platform.support_tickets TO hich_runtime;
GRANT INSERT(ticket_id,author_id,visibility,message) ON platform.support_ticket_replies TO hich_runtime;
GRANT INSERT(title,message,severity,audience_type,audience_key,author_id,state,published_at,expires_at,version,updated_at) ON platform.announcements TO hich_runtime;
GRANT UPDATE(state,published_at,expires_at,version,updated_at) ON platform.announcements TO hich_runtime;
GRANT INSERT(event_id,kind,account_id,company_id,template_key,template_parameters,status,attempt_count,next_attempt_at,last_attempt_at,provider_reference,confirmed_at,permanent_failure_at,updated_at)
    ON platform.notification_deliveries TO hich_runtime;
GRANT UPDATE(status,attempt_count,next_attempt_at,last_attempt_at,provider_reference,confirmed_at,permanent_failure_at,updated_at)
    ON platform.notification_deliveries TO hich_runtime;
