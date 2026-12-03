-- Preserve applied V20. Dedicated audit, bounded evidence and adverse-transaction checks.
CREATE OR REPLACE FUNCTION billing.record_administration_evidence(p_session uuid,p_actor uuid,p_order uuid,p_target uuid,p_operation text,
 p_before text,p_after text,p_reason text,p_digest text,p_correlation uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_audit uuid;
BEGIN
 v_audit:=platform.record_billing_administration_audit(p_actor,p_target,p_correlation);
 INSERT INTO billing.administration_evidence(security_audit_event_id,actor_id,session_id,order_id,target_id,
 operation,previous_state,resulting_state,reason,operation_digest)
 VALUES(v_audit,p_actor,p_session,p_order,p_target,p_operation,p_before,p_after,p_reason,p_digest);
END;$$;
CREATE OR REPLACE FUNCTION billing.admin_billing_read(p_session uuid,p_actor uuid,p_binding text,p_host text,p_kind text,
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
 FROM (SELECT e0.* FROM billing.payhere_retrieval_evidence e0 JOIN billing.payment_attempts a ON a.id=e0.attempt_id
 WHERE a.order_id=o.id ORDER BY e0.received_at DESC,e0.id LIMIT 20) e) AS evidence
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
CREATE OR REPLACE FUNCTION billing.apply_admin_billing_command(p_session uuid,p_actor uuid,p_binding text,p_host text,p_operation text,p_target uuid,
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

 IF EXISTS(SELECT 1 FROM billing.payhere_retrieval_evidence e CROSS JOIN LATERAL jsonb_array_elements(e.records) record
 WHERE e.attempt_id=v_tx.attempt_id AND e.environment='SANDBOX' AND e.outcome='FOUND'
 AND record->>'id'=v_tx.provider_transaction_reference AND record->>'status' IN ('REFUND REQUESTED','REFUND PROCESSING','REFUNDED','CHARGEBACKED')) THEN
 RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Conflicting financial evidence requires investigation'; END IF;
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

 IF EXISTS(SELECT 1 FROM billing.payhere_retrieval_evidence e CROSS JOIN LATERAL jsonb_array_elements(e.records) record
 WHERE e.attempt_id=v_tx.attempt_id AND e.environment='SANDBOX' AND e.outcome='FOUND'
 AND record->>'id'=v_tx.provider_transaction_reference AND record->>'status' IN ('REFUND REQUESTED','REFUND PROCESSING','REFUNDED','CHARGEBACKED')) THEN
 RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Conflicting financial evidence requires investigation'; END IF;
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
