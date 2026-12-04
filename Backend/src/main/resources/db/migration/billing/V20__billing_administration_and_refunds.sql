-- Stage 06: no grants to users, no entitlement mutation and no production execution enablement.
ALTER TABLE billing.orders ADD CONSTRAINT billing_admin_order_company_unique UNIQUE(id,company_id);
CREATE TABLE billing.investigation_cases (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),order_id uuid NOT NULL REFERENCES billing.orders(id),
 opened_by uuid NOT NULL REFERENCES platform.accounts(id),assigned_to uuid REFERENCES platform.accounts(id),
 reason text NOT NULL CHECK(reason IN ('PAYMENT_DISCREPANCY','REFUND_REVIEW','CHARGEBACK','SUBSCRIPTION_REVIEW')),
 state text NOT NULL DEFAULT 'OPEN' CHECK(state IN ('OPEN','RESOLVED')),version bigint NOT NULL DEFAULT 1,
 resolution text CHECK(resolution IN ('EVIDENCE_CONFIRMED','NO_FINANCIAL_CHANGE','AWAITING_EXTERNAL_RESOLUTION')),
 idempotency_digest char(64) NOT NULL CHECK(idempotency_digest ~ '^[0-9a-f]{64}$'),
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),UNIQUE(opened_by,idempotency_digest),
 CHECK((state='RESOLVED')=(resolution IS NOT NULL))
);
CREATE INDEX billing_cases_order_idx ON billing.investigation_cases(order_id,created_at,id);
CREATE TABLE billing.refund_requests (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),transaction_id uuid NOT NULL UNIQUE,order_id uuid NOT NULL,
 company_id uuid NOT NULL REFERENCES platform.auth_companies(id),amount numeric(12,2) NOT NULL CHECK(amount>0),
 currency char(3) NOT NULL CHECK(currency='LKR'),reason text NOT NULL CHECK(reason IN ('CUSTOMER_REQUEST','DUPLICATE_PAYMENT','SERVICE_UNAVAILABLE')),
 operation_digest char(64) NOT NULL CHECK(operation_digest ~ '^[0-9a-f]{64}$'),
 requester_id uuid NOT NULL REFERENCES platform.accounts(id),requester_session uuid NOT NULL REFERENCES platform.platform_administrator_sessions(id),
 requester_binding char(64) NOT NULL,requester_step_up uuid NOT NULL REFERENCES platform.platform_step_up_authorizations(id),
 approver_id uuid REFERENCES platform.accounts(id),approver_session uuid REFERENCES platform.platform_administrator_sessions(id),
 approver_binding char(64),approval_step_up uuid REFERENCES platform.platform_step_up_authorizations(id),approval_expires_at timestamptz,
 state text NOT NULL DEFAULT 'REQUESTED' CHECK(state IN ('REQUESTED','APPROVED','SUBMITTED','UNKNOWN','SUCCEEDED')),
 version bigint NOT NULL DEFAULT 1 CHECK(version>0),
 idempotency_digest char(64) NOT NULL CHECK(idempotency_digest ~ '^[0-9a-f]{64}$'),
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),UNIQUE(requester_id,idempotency_digest),
 FOREIGN KEY(transaction_id,order_id) REFERENCES billing.payment_transactions(id,order_id),
 FOREIGN KEY(order_id,company_id) REFERENCES billing.orders(id,company_id),
 CHECK(approver_id IS NULL OR approver_id<>requester_id),
 CHECK((approver_id IS NULL)=(approval_step_up IS NULL)),CHECK((approver_id IS NULL)=(approval_expires_at IS NULL))
);
-- Full refund: one permanent reservation per verified transaction, including UNKNOWN outcomes.
CREATE TABLE billing.refund_execution_attempts (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),refund_id uuid NOT NULL REFERENCES billing.refund_requests(id),
 executor_id uuid NOT NULL REFERENCES platform.accounts(id),executor_session uuid NOT NULL REFERENCES platform.platform_administrator_sessions(id),
 step_up_id uuid NOT NULL REFERENCES platform.platform_step_up_authorizations(id),
 idempotency_digest char(64) NOT NULL CHECK(idempotency_digest ~ '^[0-9a-f]{64}$'),
 state text NOT NULL CHECK(state IN ('BLOCKED','SUBMITTED','UNKNOWN','SUCCEEDED')),
 lease_token uuid,lease_until timestamptz,provider_refund_reference varchar(32),
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),UNIQUE(refund_id,idempotency_digest),
 CHECK(provider_refund_reference IS NULL OR provider_refund_reference ~ '^[0-9]{1,32}$'),
 CHECK((state='SUBMITTED')=(lease_token IS NOT NULL AND lease_until IS NOT NULL))
);
CREATE UNIQUE INDEX billing_one_submitted_refund ON billing.refund_execution_attempts(refund_id) WHERE state='SUBMITTED';
CREATE UNIQUE INDEX billing_refund_provider_reference ON billing.refund_execution_attempts(provider_refund_reference) WHERE provider_refund_reference IS NOT NULL;
CREATE TABLE billing.administration_evidence (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),security_audit_event_id uuid NOT NULL UNIQUE REFERENCES platform.security_audit_events(id),
 actor_id uuid NOT NULL REFERENCES platform.accounts(id),session_id uuid NOT NULL REFERENCES platform.platform_administrator_sessions(id),
 order_id uuid REFERENCES billing.orders(id),target_id uuid,operation text NOT NULL CHECK(operation ~ '^[A-Z_]{1,48}$'),
 previous_state text,resulting_state text,reason text,operation_digest char(64),created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE FUNCTION billing.immutable_administration_evidence() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Administration evidence is immutable'; END;$$;
CREATE TRIGGER billing_administration_evidence_immutable BEFORE UPDATE OR DELETE ON billing.administration_evidence
 FOR EACH ROW EXECUTE FUNCTION billing.immutable_administration_evidence();
CREATE FUNCTION billing.record_administration_evidence(p_session uuid,p_actor uuid,p_order uuid,p_target uuid,p_operation text,
 p_before text,p_after text,p_reason text,p_digest text,p_correlation uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_audit uuid;
BEGIN
 v_audit:=platform.record_security_audit(p_actor,NULL,'AUDIT_READ','RESOURCE',COALESCE(p_target::text,'BILLING'), 'SUCCEEDED',p_correlation);
 INSERT INTO billing.administration_evidence(security_audit_event_id,actor_id,session_id,order_id,target_id,
 operation,previous_state,resulting_state,reason,operation_digest)
 VALUES(v_audit,p_actor,p_session,p_order,p_target,p_operation,p_before,p_after,p_reason,p_digest);
END;$$;
CREATE FUNCTION billing.consume_administration_step(p_session uuid,p_actor uuid,p_permission text,p_target uuid,p_digest text,p_step uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 PERFORM 1 FROM platform.platform_step_up_authorizations WHERE id=p_step AND platform_session_id=p_session
  AND account_id=p_actor AND permission_code=p_permission AND target_type='RESOURCE' AND target_id=p_target::text
  AND details_digest=p_digest AND verified_at IS NOT NULL AND consumed_at IS NULL AND expires_at>clock_timestamp() FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Operation-bound step-up required'; END IF;
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp() WHERE id=p_step;
END;$$;
CREATE FUNCTION billing.admin_billing_read(p_session uuid,p_actor uuid,p_binding text,p_host text,p_kind text,
 p_company uuid,p_state text,p_page integer,p_size integer,p_correlation uuid) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_permission text;v_result jsonb;v_total bigint;
BEGIN
 v_permission:=CASE p_kind WHEN 'ORDERS' THEN 'platform.billing.orders.read' WHEN 'SUBSCRIPTIONS' THEN 'platform.billing.subscriptions.read'
 WHEN 'CASES' THEN 'platform.billing.reconcile.read' WHEN 'REFUNDS' THEN 'platform.billing.reconcile.read' WHEN 'AUDIT' THEN 'platform.billing.audit.read' END;
 IF v_permission IS NULL OR p_page IS NULL OR p_page NOT BETWEEN 1 AND 10000 OR p_size IS NULL OR p_size NOT BETWEEN 1 AND 100
 OR p_correlation IS NULL OR (p_state IS NOT NULL AND p_state !~ '^[A-Z_]{1,32}$') THEN
 RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid billing query'; END IF;
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_host,v_permission) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Platform billing permission required'; END IF;
 IF p_kind='ORDERS' THEN
 SELECT count(*) INTO v_total FROM billing.orders o WHERE(p_company IS NULL OR o.company_id=p_company) AND(p_state IS NULL OR o.state=p_state);
 SELECT COALESCE(jsonb_agg(to_jsonb(q)),'[]') INTO v_result FROM(
 SELECT o.id,o.company_id,o.product_code,o.plan_code,o.amount,o.currency,o.state,o.version,o.created_at,
 (SELECT COALESCE(jsonb_agg(jsonb_build_object('id',t.id,'amount',t.amount,'currency',t.currency,'verifiedAt',t.verified_at)),'[]')
 FROM billing.payment_transactions t WHERE t.order_id=o.id) AS payments
 FROM billing.orders o WHERE(p_company IS NULL OR o.company_id=p_company) AND(p_state IS NULL OR o.state=p_state)
 ORDER BY o.created_at DESC,o.id LIMIT p_size OFFSET (p_page-1)*p_size) q;
 ELSIF p_kind='SUBSCRIPTIONS' THEN
 SELECT count(*) INTO v_total FROM billing.subscription_periods s WHERE(p_company IS NULL OR s.company_id=p_company) AND(p_state IS NULL OR s.state=p_state);
 SELECT COALESCE(jsonb_agg(to_jsonb(q)),'[]') INTO v_result FROM(SELECT s.id,s.company_id,s.order_id,s.plan_version_id,s.state,s.valid_from,s.valid_until
 FROM billing.subscription_periods s WHERE(p_company IS NULL OR s.company_id=p_company) AND(p_state IS NULL OR s.state=p_state)
 ORDER BY s.created_at DESC,s.id LIMIT p_size OFFSET (p_page-1)*p_size) q;
 ELSIF p_kind='CASES' THEN
 SELECT count(*) INTO v_total FROM billing.investigation_cases c JOIN billing.orders o ON o.id=c.order_id
 WHERE(p_company IS NULL OR o.company_id=p_company) AND(p_state IS NULL OR c.state=p_state);
 SELECT COALESCE(jsonb_agg(to_jsonb(q)),'[]') INTO v_result FROM(SELECT c.id,c.order_id,o.company_id,c.reason,c.state,c.version,c.assigned_to,c.resolution,
 (SELECT COALESCE(jsonb_agg(jsonb_build_object('attemptId',j.attempt_id,'state',j.state,'outcome',j.outcome,'revision',j.revision)),'[]')
 FROM billing.payhere_reconciliation_jobs j JOIN billing.payment_attempts a ON a.id=j.attempt_id WHERE a.order_id=o.id) AS reconciliation,
 (SELECT COALESCE(jsonb_agg(jsonb_build_object('id',e.id,'outcome',e.outcome,'records',e.records,'observedAt',e.received_at)),'[]')
 FROM billing.payhere_retrieval_evidence e JOIN billing.payment_attempts a ON a.id=e.attempt_id WHERE a.order_id=o.id) AS evidence
 FROM billing.investigation_cases c JOIN billing.orders o ON o.id=c.order_id
 WHERE(p_company IS NULL OR o.company_id=p_company) AND(p_state IS NULL OR c.state=p_state)
 ORDER BY c.created_at DESC,c.id LIMIT p_size OFFSET (p_page-1)*p_size) q;
 ELSIF p_kind='REFUNDS' THEN
 SELECT count(*) INTO v_total FROM billing.refund_requests r WHERE(p_company IS NULL OR r.company_id=p_company) AND(p_state IS NULL OR r.state=p_state);
 SELECT COALESCE(jsonb_agg(to_jsonb(q)),'[]') INTO v_result FROM(SELECT r.id,r.transaction_id,r.order_id,r.company_id,r.amount,r.currency,r.reason,
 r.operation_digest,r.requester_id,r.approver_id,r.state,r.version,r.approval_expires_at,
 (SELECT COALESCE(jsonb_agg(jsonb_build_object('id',a.id,'state',a.state,'createdAt',a.created_at)),'[]') FROM billing.refund_execution_attempts a WHERE a.refund_id=r.id) AS attempts
 FROM billing.refund_requests r WHERE(p_company IS NULL OR r.company_id=p_company) AND(p_state IS NULL OR r.state=p_state)
 ORDER BY r.created_at DESC,r.id LIMIT p_size OFFSET (p_page-1)*p_size) q;
 ELSE
 SELECT count(*) INTO v_total FROM billing.administration_evidence e LEFT JOIN billing.orders o ON o.id=e.order_id
 WHERE(p_company IS NULL OR o.company_id=p_company) AND(p_state IS NULL OR e.resulting_state=p_state);
 SELECT COALESCE(jsonb_agg(to_jsonb(q)),'[]') INTO v_result FROM(SELECT e.id,e.actor_id,e.session_id,e.order_id,e.target_id,e.operation,e.previous_state,e.resulting_state,e.reason,e.operation_digest,e.created_at
 FROM billing.administration_evidence e LEFT JOIN billing.orders o ON o.id=e.order_id
 WHERE(p_company IS NULL OR o.company_id=p_company) AND(p_state IS NULL OR e.resulting_state=p_state)
 ORDER BY e.created_at DESC,e.id LIMIT p_size OFFSET (p_page-1)*p_size) q;
 END IF;
 PERFORM billing.record_administration_evidence(p_session,p_actor,NULL,NULL,'READ_'||p_kind,NULL,NULL,NULL,NULL,p_correlation);
 RETURN jsonb_build_object('items',v_result,'total',v_total,'page',p_page,'size',p_size,'realRefundExecutionEnabled',false);
END;$$;
CREATE FUNCTION billing.apply_admin_billing_command(p_session uuid,p_actor uuid,p_binding text,p_host text,p_operation text,p_target uuid,
 p_version bigint,p_reason text,p_step uuid,p_idempotency text,p_correlation uuid) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_permission text;v_order billing.orders%ROWTYPE;v_tx billing.payment_transactions%ROWTYPE;
 v_refund billing.refund_requests%ROWTYPE;v_case billing.investigation_cases%ROWTYPE;
 v_digest text;v_step_digest text;v_id uuid;v_before text;
BEGIN
 v_permission:=CASE p_operation WHEN 'OPEN_CASE' THEN 'platform.billing.reconcile' WHEN 'ASSIGN_CASE' THEN 'platform.billing.reconcile'
 WHEN 'RECONCILE' THEN 'platform.billing.reconcile' WHEN 'RESOLVE_CASE' THEN 'platform.billing.reconcile.resolve'
 WHEN 'REQUEST_REFUND' THEN 'platform.billing.refund.request' WHEN 'APPROVE_REFUND' THEN 'platform.billing.refund.approve'
 WHEN 'EXECUTE_REFUND' THEN 'platform.billing.refund.execute' WHEN 'BLOCK_REFUND' THEN 'platform.billing.refund.execute' END;
 IF v_permission IS NULL OR p_target IS NULL OR p_version IS NULL OR p_version<1 OR p_correlation IS NULL
 OR p_idempotency IS NULL OR p_idempotency !~ '^[0-9a-f]{64}$' THEN
 RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid billing operation'; END IF;
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_host,v_permission) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Platform billing permission required'; END IF;
 IF p_operation='OPEN_CASE' THEN
  IF p_reason IS NULL OR p_reason NOT IN ('PAYMENT_DISCREPANCY','REFUND_REVIEW','CHARGEBACK','SUBSCRIPTION_REVIEW') THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid investigation reason'; END IF;
  PERFORM pg_advisory_xact_lock(hashtextextended(p_actor::text||p_idempotency,0));
  SELECT * INTO v_case FROM billing.investigation_cases WHERE opened_by=p_actor AND idempotency_digest=p_idempotency;
  IF FOUND THEN
   IF v_case.order_id<>p_target OR v_case.reason<>p_reason THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Conflicting replay'; END IF;
   RETURN jsonb_build_object('id',v_case.id,'state',v_case.state,'version',v_case.version);
  END IF;
  SELECT * INTO v_order FROM billing.orders WHERE id=p_target FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Order not found'; END IF;
  IF v_order.version<>p_version THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Order version changed'; END IF;
  INSERT INTO billing.investigation_cases(order_id,opened_by,reason,idempotency_digest)
  VALUES(p_target,p_actor,p_reason,p_idempotency) RETURNING id INTO v_id;
  PERFORM billing.record_administration_evidence(p_session,p_actor,p_target,v_id,p_operation,NULL,'OPEN',p_reason,NULL,p_correlation);
  RETURN jsonb_build_object('id',v_id,'state','OPEN','version',1);
 ELSIF p_operation IN ('ASSIGN_CASE','RECONCILE','RESOLVE_CASE') THEN
  SELECT * INTO v_case FROM billing.investigation_cases WHERE id=p_target FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Case not found'; END IF;
  IF v_case.version<>p_version OR v_case.state<>'OPEN' THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Case version changed'; END IF;
  SELECT * INTO v_order FROM billing.orders WHERE id=v_case.order_id FOR UPDATE;
  IF p_operation='ASSIGN_CASE' THEN
   UPDATE billing.investigation_cases SET assigned_to=p_actor,version=version+1 WHERE id=p_target;
  ELSIF p_operation='RECONCILE' THEN
   -- Fence old workers; only unresolved PayHere SANDBOX attempts use the existing retrieval path.
   INSERT INTO billing.payhere_reconciliation_jobs(attempt_id) SELECT id FROM billing.payment_attempts
   WHERE order_id=v_case.order_id AND provider_code='PAYHERE' AND provider_environment='SANDBOX' AND state IN ('PENDING','UNKNOWN','REVIEW')
   ON CONFLICT(attempt_id) DO UPDATE SET state='READY',revision=billing.payhere_reconciliation_jobs.revision+1,claim_count=0,
   next_at=clock_timestamp(),lease_owner=NULL,lease_token=NULL,lease_until=NULL,outcome='ADMIN_RECONCILE';
   UPDATE billing.investigation_cases SET version=version+1 WHERE id=p_target;
  ELSE
   IF p_reason IS NULL OR p_reason NOT IN ('EVIDENCE_CONFIRMED','NO_FINANCIAL_CHANGE','AWAITING_EXTERNAL_RESOLUTION') THEN
   RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid resolution'; END IF;
   v_step_digest:=encode(sha256(convert_to('resolution='||p_reason||'&version='||p_version::text,'UTF8')),'hex');
   PERFORM billing.consume_administration_step(p_session,p_actor,v_permission,p_target,v_step_digest,p_step);
   IF p_reason='EVIDENCE_CONFIRMED' AND NOT EXISTS(SELECT 1 FROM billing.payment_transactions WHERE order_id=v_case.order_id AND verification_method='PAYHERE_RETRIEVAL') THEN
   RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Independent financial evidence required'; END IF;
   UPDATE billing.investigation_cases SET state='RESOLVED',resolution=p_reason,version=version+1 WHERE id=p_target;
  END IF;
  PERFORM billing.record_administration_evidence(p_session,p_actor,v_case.order_id,p_target,p_operation,v_case.state,
    CASE WHEN p_operation='RESOLVE_CASE' THEN 'RESOLVED' ELSE 'OPEN' END,p_reason,NULL,p_correlation);
  RETURN jsonb_build_object('id',p_target,'state',CASE WHEN p_operation='RESOLVE_CASE' THEN 'RESOLVED' ELSE 'OPEN' END,'version',p_version+1);
 ELSIF p_operation='REQUEST_REFUND' THEN
  IF p_reason IS NULL OR p_reason NOT IN ('CUSTOMER_REQUEST','DUPLICATE_PAYMENT','SERVICE_UNAVAILABLE') THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid refund reason'; END IF;
  PERFORM pg_advisory_xact_lock(hashtextextended(p_actor::text||p_idempotency,0));
  SELECT * INTO v_refund FROM billing.refund_requests WHERE requester_id=p_actor AND idempotency_digest=p_idempotency;
  IF FOUND THEN
   IF v_refund.transaction_id<>p_target OR v_refund.reason<>p_reason THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Conflicting replay'; END IF;
   RETURN jsonb_build_object('id',v_refund.id,'state',v_refund.state,'version',v_refund.version,'operationDigest',v_refund.operation_digest);
  END IF;
  SELECT * INTO v_tx FROM billing.payment_transactions WHERE id=p_target FOR UPDATE;
  IF NOT FOUND OR v_tx.provider_code<>'PAYHERE' OR v_tx.provider_environment<>'SANDBOX' OR v_tx.verification_method<>'PAYHERE_RETRIEVAL' THEN
   RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Independently verified PayHere payment required'; END IF;
  SELECT * INTO v_order FROM billing.orders WHERE id=v_tx.order_id FOR UPDATE;
  IF v_order.version<>p_version OR v_order.amount<>v_tx.amount OR v_order.currency<>v_tx.currency THEN
   RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Payment ownership or version changed'; END IF;
  IF EXISTS(SELECT 1 FROM billing.refund_requests WHERE transaction_id=p_target) THEN
   RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Full payment already reserved'; END IF;
  -- No client-supplied amount, currency or company can override immutable captured money.
  v_digest:=encode(sha256(convert_to('amount='||v_tx.amount::text||'&companyId='||v_order.company_id::text||'&currency='||v_tx.currency::text||
   '&paymentId='||p_target::text||'&reasonCode='||p_reason||'&version='||p_version::text,'UTF8')),'hex');
  PERFORM billing.consume_administration_step(p_session,p_actor,v_permission,p_target,v_digest,p_step);
  INSERT INTO billing.refund_requests(transaction_id,order_id,company_id,amount,currency,reason,operation_digest,requester_id,requester_session,
   requester_binding,requester_step_up,idempotency_digest)
  VALUES(p_target,v_tx.order_id,v_order.company_id,v_tx.amount,v_tx.currency,p_reason,v_digest,p_actor,p_session,p_binding,p_step,p_idempotency) RETURNING id INTO v_id;
  PERFORM billing.record_administration_evidence(p_session,p_actor,v_tx.order_id,v_id,p_operation,NULL,'REQUESTED',p_reason,v_digest,p_correlation);
  RETURN jsonb_build_object('id',v_id,'state','REQUESTED','version',1,'operationDigest',v_digest);
 END IF;
 SELECT * INTO v_refund FROM billing.refund_requests WHERE id=p_target FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Refund not found'; END IF;
 IF p_actor=v_refund.requester_id THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Independent financial operator required'; END IF;
 -- Recheck requester's live platform authorization, not an approval-time snapshot.
 IF NOT platform.authorize_platform_session(v_refund.requester_session,v_refund.requester_id,v_refund.requester_binding,'admin.hich.com','platform.billing.refund.request') THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Requester authorization revoked'; END IF;
 IF p_operation IN ('EXECUTE_REFUND','BLOCK_REFUND') THEN
  SELECT id INTO v_id FROM billing.refund_execution_attempts WHERE refund_id=p_target AND idempotency_digest=p_idempotency;
  IF FOUND THEN RETURN jsonb_build_object('id',p_target,'state',v_refund.state,'version',v_refund.version,'attemptId',v_id,'replay',true); END IF;
 END IF;
 IF v_refund.version<>p_version THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Refund version changed'; END IF;
 v_step_digest:=encode(sha256(convert_to('operationDigest='||v_refund.operation_digest||'&version='||p_version::text,'UTF8')),'hex');
 IF p_operation='APPROVE_REFUND' THEN
  IF v_refund.state<>'REQUESTED' THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Refund is not awaiting approval'; END IF;
  PERFORM billing.consume_administration_step(p_session,p_actor,v_permission,p_target,v_step_digest,p_step);
  UPDATE billing.refund_requests SET approver_id=p_actor,approver_session=p_session,approver_binding=p_binding,approval_step_up=p_step,
   approval_expires_at=clock_timestamp()+interval '5 minutes',state='APPROVED',version=version+1 WHERE id=p_target;
  PERFORM billing.record_administration_evidence(p_session,p_actor,v_refund.order_id,p_target,p_operation,v_refund.state,'APPROVED',v_refund.reason,v_refund.operation_digest,p_correlation);
  RETURN jsonb_build_object('id',p_target,'state','APPROVED','version',p_version+1);
 END IF;
 IF v_refund.state<>'APPROVED' OR v_refund.approval_expires_at<=clock_timestamp() OR NOT platform.authorize_platform_session(
 v_refund.approver_session,v_refund.approver_id,v_refund.approver_binding,'admin.hich.com','platform.billing.refund.approve') THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Current independent approval required'; END IF;
 -- Immutable transaction and reservation are revalidated under the refund lock.
 SELECT * INTO v_tx FROM billing.payment_transactions WHERE id=v_refund.transaction_id FOR UPDATE;
 SELECT * INTO v_order FROM billing.orders WHERE id=v_refund.order_id FOR UPDATE;
 IF v_tx.order_id<>v_order.id OR v_order.company_id<>v_refund.company_id OR v_tx.amount<>v_refund.amount OR v_tx.currency<>v_refund.currency
 OR v_tx.provider_code<>'PAYHERE' OR v_tx.provider_environment<>'SANDBOX' THEN
 RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Refund financial ownership changed'; END IF;
 PERFORM billing.consume_administration_step(p_session,p_actor,v_permission,p_target,v_step_digest,p_step);
 INSERT INTO billing.refund_execution_attempts(refund_id,executor_id,executor_session,step_up_id,idempotency_digest,state,lease_token,lease_until)
 VALUES(p_target,p_actor,p_session,p_step,p_idempotency,CASE WHEN p_operation='BLOCK_REFUND' THEN 'BLOCKED' ELSE 'SUBMITTED' END,
 CASE WHEN p_operation='EXECUTE_REFUND' THEN gen_random_uuid() END,CASE WHEN p_operation='EXECUTE_REFUND' THEN clock_timestamp()+interval '45 seconds' END)
 RETURNING id INTO v_id;
 IF p_operation='EXECUTE_REFUND' THEN UPDATE billing.refund_requests SET state='SUBMITTED',version=version+1 WHERE id=p_target; END IF;
 PERFORM billing.record_administration_evidence(p_session,p_actor,v_refund.order_id,p_target,p_operation,'APPROVED',
 CASE WHEN p_operation='BLOCK_REFUND' THEN 'BLOCKED' ELSE 'SUBMITTED' END,'PRODUCTION_GATES',v_refund.operation_digest,p_correlation);
 RETURN(SELECT jsonb_build_object('id',p_target,'state',a.state,'version',CASE WHEN p_operation='EXECUTE_REFUND' THEN p_version+1 ELSE p_version END,
 'attemptId',a.id,'leaseToken',a.lease_token,'paymentReference',v_tx.provider_transaction_reference,'merchantId',pa.provider_merchant_id,
 'amount',v_refund.amount,'currency',v_refund.currency,'operationDigest',v_refund.operation_digest)
 FROM billing.refund_execution_attempts a JOIN billing.payment_attempts pa ON pa.id=v_tx.attempt_id WHERE a.id=v_id);
END;$$;
CREATE FUNCTION billing.complete_admin_refund(p_attempt uuid,p_token uuid,p_outcome text,p_provider_reference text,p_correlation uuid)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE a billing.refund_execution_attempts%ROWTYPE;r billing.refund_requests%ROWTYPE;v_outcome text;
BEGIN
 SELECT r0.* INTO r FROM billing.refund_requests r0 JOIN billing.refund_execution_attempts a0 ON a0.refund_id=r0.id WHERE a0.id=p_attempt FOR UPDATE OF r0;
 SELECT * INTO a FROM billing.refund_execution_attempts WHERE id=p_attempt FOR UPDATE;
 IF a.id IS NULL OR a.state<>'SUBMITTED' OR a.lease_token IS DISTINCT FROM p_token OR p_token IS NULL THEN RETURN 'STALE'; END IF;
 v_outcome:=CASE WHEN p_outcome='SUCCEEDED' AND p_provider_reference ~ '^[0-9]{1,32}$' AND a.lease_until>clock_timestamp()
  AND NOT EXISTS(SELECT 1 FROM billing.refund_execution_attempts WHERE provider_refund_reference=p_provider_reference AND id<>p_attempt)
 THEN 'SUCCEEDED' ELSE 'UNKNOWN' END;
 UPDATE billing.refund_execution_attempts SET state=v_outcome,lease_token=NULL,lease_until=NULL,
 provider_refund_reference=CASE WHEN v_outcome='SUCCEEDED' THEN p_provider_reference END WHERE id=p_attempt;
 UPDATE billing.refund_requests SET state=v_outcome,version=version+1 WHERE id=r.id;
 PERFORM billing.record_administration_evidence(a.executor_session,a.executor_id,r.order_id,r.id,'REFUND_RESULT','SUBMITTED',v_outcome,
 'PROVIDER_RESULT',r.operation_digest,p_correlation);
 RETURN v_outcome;
END;$$;
CREATE FUNCTION billing.recover_admin_refunds(p_correlation uuid) RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE a record;v_count integer:=0;
BEGIN
 FOR a IN SELECT id,lease_token FROM billing.refund_execution_attempts WHERE state='SUBMITTED' AND lease_until<=clock_timestamp() ORDER BY lease_until LIMIT 25 LOOP
 PERFORM billing.complete_admin_refund(a.id,a.lease_token,'UNKNOWN',NULL,p_correlation);v_count:=v_count+1;
 END LOOP;RETURN v_count;
END;$$;
CREATE TABLE billing.administration_commands (
 actor_id uuid NOT NULL REFERENCES platform.accounts(id),operation text NOT NULL,idempotency_digest char(64) NOT NULL,
 request_digest char(64) NOT NULL,response jsonb NOT NULL,PRIMARY KEY(actor_id,operation,idempotency_digest)
);
CREATE TRIGGER billing_administration_commands_immutable BEFORE UPDATE OR DELETE ON billing.administration_commands
 FOR EACH ROW EXECUTE FUNCTION billing.immutable_administration_evidence();
CREATE FUNCTION billing.admin_billing_command(p_session uuid,p_actor uuid,p_binding text,p_host text,p_operation text,p_target uuid,
 p_version bigint,p_reason text,p_step uuid,p_idempotency text,p_correlation uuid) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_permission text;v_digest text;v_existing billing.administration_commands%ROWTYPE;v_response jsonb;
BEGIN
 v_permission:=CASE p_operation WHEN 'OPEN_CASE' THEN 'platform.billing.reconcile' WHEN 'ASSIGN_CASE' THEN 'platform.billing.reconcile'
 WHEN 'RECONCILE' THEN 'platform.billing.reconcile' WHEN 'RESOLVE_CASE' THEN 'platform.billing.reconcile.resolve'
 WHEN 'REQUEST_REFUND' THEN 'platform.billing.refund.request' WHEN 'APPROVE_REFUND' THEN 'platform.billing.refund.approve'
 WHEN 'EXECUTE_REFUND' THEN 'platform.billing.refund.execute' WHEN 'BLOCK_REFUND' THEN 'platform.billing.refund.execute' END;
 IF v_permission IS NULL OR p_idempotency IS NULL OR p_idempotency !~ '^[0-9a-f]{64}$' OR p_target IS NULL OR p_version IS NULL THEN
 RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid administration operation'; END IF;
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_host,v_permission) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Platform billing permission required'; END IF;
 v_digest:=encode(sha256(convert_to(p_target::text||'|'||p_version::text||'|'||COALESCE(p_reason,''),'UTF8')),'hex');
 PERFORM pg_advisory_xact_lock(hashtextextended(p_actor::text||p_operation||p_idempotency,0));
 SELECT * INTO v_existing FROM billing.administration_commands WHERE actor_id=p_actor AND operation=p_operation AND idempotency_digest=p_idempotency;
 IF FOUND THEN
  IF v_existing.request_digest<>v_digest THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Conflicting replay'; END IF;
  RETURN v_existing.response||jsonb_build_object('replay',true);
 END IF;
 v_response:=billing.apply_admin_billing_command(p_session,p_actor,p_binding,p_host,p_operation,p_target,p_version,p_reason,p_step,p_idempotency,p_correlation);
 INSERT INTO billing.administration_commands VALUES(p_actor,p_operation,p_idempotency,v_digest,v_response);
 RETURN v_response;
END;$$;
CREATE FUNCTION billing.guard_refund_terms() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
 IF TG_OP='DELETE' OR (to_jsonb(NEW)-ARRAY['approver_id','approver_session','approver_binding','approval_step_up','approval_expires_at','state','version'])
 IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['approver_id','approver_session','approver_binding','approval_step_up','approval_expires_at','state','version'])
 THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Refund terms are immutable'; END IF;
 IF OLD.approver_id IS NOT NULL AND (NEW.approver_id,NEW.approver_session,NEW.approver_binding,NEW.approval_step_up,NEW.approval_expires_at)
 IS DISTINCT FROM (OLD.approver_id,OLD.approver_session,OLD.approver_binding,OLD.approval_step_up,OLD.approval_expires_at)
 THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Approval evidence is immutable'; END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER billing_refund_terms_immutable BEFORE UPDATE OR DELETE ON billing.refund_requests FOR EACH ROW EXECUTE FUNCTION billing.guard_refund_terms();
REVOKE ALL ON billing.administration_commands FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
REVOKE ALL ON FUNCTION billing.guard_refund_terms(),billing.apply_admin_billing_command(uuid,uuid,text,text,text,uuid,bigint,text,uuid,text,uuid)
 FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
REVOKE ALL ON billing.investigation_cases,billing.refund_requests,billing.refund_execution_attempts,billing.administration_evidence FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
REVOKE ALL ON FUNCTION billing.immutable_administration_evidence(),billing.record_administration_evidence(uuid,uuid,uuid,uuid,text,text,text,text,text,uuid),
 billing.consume_administration_step(uuid,uuid,text,uuid,text,uuid),
 billing.admin_billing_read(uuid,uuid,text,text,text,uuid,text,integer,integer,uuid),
 billing.admin_billing_command(uuid,uuid,text,text,text,uuid,bigint,text,uuid,text,uuid),
 billing.complete_admin_refund(uuid,uuid,text,text,uuid),billing.recover_admin_refunds(uuid) FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.admin_billing_read(uuid,uuid,text,text,text,uuid,text,integer,integer,uuid),
 billing.admin_billing_command(uuid,uuid,text,text,text,uuid,bigint,text,uuid,text,uuid),
 billing.complete_admin_refund(uuid,uuid,text,text,uuid),billing.recover_admin_refunds(uuid) TO hich_runtime,hich_runtime_dev,hich_runtime_test;
