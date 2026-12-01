package com.saaserp.erp.config;

import com.saaserp.erp.platform.audit.application.SecurityAudit;
import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.authorization.application.DualApprovalService;
import com.saaserp.erp.platform.authorization.application.StepUpAuthorizationService;
import com.saaserp.erp.platform.identity.application.FactorCryptography;
import com.saaserp.erp.platform.identity.application.PasswordVerification;
import com.saaserp.erp.platform.identity.application.ProtectionRateLimit;
import com.saaserp.erp.platform.membership.application.MembershipRepository;
import com.saaserp.erp.platform.membership.application.MembershipService;
import com.saaserp.erp.platform.membership.infrastructure.JdbcMembershipRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods=false)
public class MembershipConfig {
    @Bean MembershipRepository membershipRepository(JdbcTemplate jdbc) {
        return new JdbcMembershipRepository(jdbc);
    }

    @Bean MembershipService membershipService(AuthorizationService authorization,
            MembershipRepository repository, FactorCryptography crypto, PasswordVerification passwords,
            ProtectionRateLimit rateLimit, StepUpAuthorizationService stepUp,
            DualApprovalService dualApprovals, SecurityAudit audit) {
        return new MembershipService(authorization, repository, crypto, passwords, rateLimit,
            stepUp, dualApprovals, audit);
    }
}
