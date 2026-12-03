-- Permissions are deliberately unassigned. Financial staffing remains an owner/security action.
INSERT INTO platform.authorization_permissions(scope,code) VALUES
 ('PLATFORM','platform.billing.orders.read'),('PLATFORM','platform.billing.subscriptions.read'),
 ('PLATFORM','platform.billing.reconcile.read'),('PLATFORM','platform.billing.reconcile'),
 ('PLATFORM','platform.billing.reconcile.resolve'),('PLATFORM','platform.billing.refund.request'),
 ('PLATFORM','platform.billing.refund.approve'),('PLATFORM','platform.billing.refund.execute'),
 ('PLATFORM','platform.billing.audit.read');
