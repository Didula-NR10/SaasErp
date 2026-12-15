package com.saaserp.erp.platform.tenancy.infrastructure;

import com.saaserp.erp.platform.identity.application.PublishedTenantHosts;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcPublishedTenantHosts implements PublishedTenantHosts {
    private final JdbcTemplate central;
    public JdbcPublishedTenantHosts(JdbcTemplate central) { this.central=java.util.Objects.requireNonNull(central); }
    @Override public boolean approved(String hostname) {
        return Boolean.TRUE.equals(central.queryForObject("SELECT platform.published_tenant_host(?)",Boolean.class,hostname));
    }
}
