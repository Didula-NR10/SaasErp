-- Preserve V34; the explicit SUBSCRIPTION_PERIOD target needs more than 16 characters.
ALTER TABLE platform.security_audit_events ALTER COLUMN target_type TYPE varchar(32);
