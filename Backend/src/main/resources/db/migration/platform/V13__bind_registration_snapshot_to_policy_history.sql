ALTER TABLE platform.registration_policy_history
    ADD CONSTRAINT registration_policy_history_version_value_unique
    UNIQUE (version,manual_approval_required);

ALTER TABLE platform.registration_policy
    ADD CONSTRAINT registration_policy_version_value_fk
    FOREIGN KEY (version,manual_approval_required)
    REFERENCES platform.registration_policy_history(version,manual_approval_required);

ALTER TABLE platform.account_registrations
    ADD CONSTRAINT account_registrations_version_value_fk
    FOREIGN KEY (policy_version,manual_approval_required)
    REFERENCES platform.registration_policy_history(version,manual_approval_required);
