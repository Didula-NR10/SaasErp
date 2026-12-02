package com.saaserp.erp.platform.catalog.infrastructure;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.catalog.application.CatalogRepository;
import com.saaserp.erp.platform.catalog.domain.CatalogFeatureValue;
import com.saaserp.erp.platform.catalog.domain.CatalogPage;
import com.saaserp.erp.platform.catalog.domain.CatalogPlanVersion;
import com.saaserp.erp.platform.catalog.domain.CatalogProduct;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCatalogRepository implements CatalogRepository {
    private static final TypeReference<List<CatalogFeatureValue>> FEATURE_LIST = new TypeReference<>() { };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcCatalogRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override public CatalogPage<CatalogProduct> publicProducts(int page, int size) {
        int offset = offset(page, size);
        var rows = jdbc.query("SELECT * FROM platform.catalog_public_products(?,?)",
            productRow(false), size, offset);
        return page(rows, page, size,
            firstCount("SELECT * FROM platform.catalog_public_products(?,?)", 1, 0));
    }

    @Override public Optional<CatalogProduct> publicProduct(String code) {
        return jdbc.query("""
            SELECT product_id,product_code,display_name,description,purchase_available
            FROM platform.catalog_public_product(?)
            """,
            (rs, row) -> new CatalogProduct(rs.getObject("product_id", UUID.class),
                rs.getString("product_code"), rs.getString("display_name"), rs.getString("description"),
                "AVAILABLE", false, 0, 1, rs.getBoolean("purchase_available")), code)
            .stream().findFirst();
    }

    @Override public CatalogPage<CatalogPlanVersion> publicPlans(String productCode, int page, int size) {
        int offset = offset(page, size);
        var rows = jdbc.query("""
            SELECT plan_id,product_code,plan_code,plan_name,plan_description,version_id,version_number,
                price_minor_units,currency_code,billing_period_days,employee_limit,employee_unlimited,
                storage_limit_bytes,storage_unlimited,support_tier_code,features,total_count
            FROM platform.catalog_public_plans(?,?,?)
            """,
            publicPlanRow(), productCode, size, offset);
        long total = firstCount("""
            SELECT total_count FROM platform.catalog_public_plans(?,?,?)
            """, productCode, 1, 0);
        return page(rows, page, size, total);
    }

    @Override public CatalogPage<CatalogProduct> adminProducts(
            PlatformSessionContext session, int page, int size) {
        int offset = offset(page, size);
        var rows = jdbc.query("""
            SELECT * FROM platform.catalog_admin_products(?,?,?,?,?,?)
            """, productRow(true), session.sessionId(), session.accountId(),
            session.sessionBindingDigest(), session.hostname(), size, offset);
        long total = firstCount("SELECT * FROM platform.catalog_admin_products(?,?,?,?,?,?)",
            session.sessionId(), session.accountId(), session.sessionBindingDigest(),
            session.hostname(), 1, 0);
        return page(rows, page, size, total);
    }

    @Override public CatalogPage<CatalogPlanVersion> adminPlanVersions(
            PlatformSessionContext session, String productCode, int page, int size) {
        int offset = offset(page, size);
        var rows = jdbc.query("""
            SELECT * FROM platform.catalog_admin_plan_versions(?,?,?,?,?,?,?)
            """, adminPlanRow(), session.sessionId(), session.accountId(),
            session.sessionBindingDigest(), session.hostname(), productCode, size, offset);
        long total = firstCount("SELECT * FROM platform.catalog_admin_plan_versions(?,?,?,?,?,?,?)",
            session.sessionId(), session.accountId(), session.sessionBindingDigest(),
            session.hostname(), productCode, 1, 0);
        return page(rows, page, size, total);
    }

    @Override public long updateProductMetadata(PlatformSessionContext session, UUID productId,
            long expectedVersion, String displayName, String description, int displayOrder) {
        return jdbc.queryForObject("""
            SELECT platform.catalog_update_product_metadata(?,?,?,?,?,?,?,?,?,?)
            """, Long.class, session.sessionId(), session.accountId(), session.sessionBindingDigest(),
            session.hostname(), productId, expectedVersion, displayName, description, displayOrder,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current());
    }

    @Override public UUID createDraftVersion(PlatformSessionContext session, UUID planId,
            int expectedLatestVersion, String idempotencyDigest) {
        return jdbc.queryForObject("""
            SELECT platform.catalog_create_draft_version(?,?,?,?,?,?,?,?)
            """, UUID.class, session.sessionId(), session.accountId(), session.sessionBindingDigest(),
            session.hostname(), planId, expectedLatestVersion, idempotencyDigest,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current());
    }

    @Override public int updateDraftVersion(PlatformSessionContext session, UUID versionId,
            int expectedRevision, Long priceMinorUnits, String currencyCode, Integer billingPeriodDays,
            Long employeeLimit, boolean employeeUnlimited, Long storageLimitBytes,
            boolean storageUnlimited, String supportTierCode, String featureConfigurationJson) {
        return jdbc.queryForObject("""
            SELECT platform.catalog_update_draft_version(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """, Integer.class, session.sessionId(), session.accountId(), session.sessionBindingDigest(),
            session.hostname(), versionId, expectedRevision, priceMinorUnits, currencyCode,
            billingPeriodDays, employeeLimit, employeeUnlimited, storageLimitBytes, storageUnlimited,
            supportTierCode, featureConfigurationJson,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current());
    }

    @Override public boolean transitionPlanVersion(PlatformSessionContext session, UUID versionId,
            String operation, UUID stepUpId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.catalog_transition_plan_version(?,?,?,?,?,?,?,?)
            """, Boolean.class, session.sessionId(), session.accountId(), session.sessionBindingDigest(),
            session.hostname(), versionId, operation, stepUpId,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current()));
    }

    private RowMapper<CatalogProduct> productRow(boolean admin) {
        return (rs, row) -> new CatalogProduct(
            rs.getObject("product_id", UUID.class), rs.getString("product_code"),
            rs.getString("display_name"), rs.getString("description"),
            admin ? rs.getString("availability") : "AVAILABLE",
            admin && rs.getBoolean("provisioning_supported"),
            admin ? rs.getInt("display_order") : 0,
            admin ? rs.getLong("version") : 1,
            admin ? "AVAILABLE".equals(rs.getString("availability"))
                && rs.getBoolean("provisioning_supported") : rs.getBoolean("purchase_available"));
    }

    private RowMapper<CatalogPlanVersion> publicPlanRow() {
        return (rs, row) -> new CatalogPlanVersion(
            rs.getObject("plan_id", UUID.class), rs.getString("product_code"), rs.getString("plan_code"),
            rs.getString("plan_name"), rs.getString("plan_description"), "ACTIVE",
            rs.getObject("version_id", UUID.class), rs.getInt("version_number"), 1, "PUBLISHED",
            nullableLong(rs, "price_minor_units"), rs.getString("currency_code"),
            nullableInteger(rs, "billing_period_days"), nullableLong(rs, "employee_limit"),
            rs.getBoolean("employee_unlimited"), nullableLong(rs, "storage_limit_bytes"),
            rs.getBoolean("storage_unlimited"), rs.getString("support_tier_code"),
            readFeatures(rs.getString("features")));
    }

    private RowMapper<CatalogPlanVersion> adminPlanRow() {
        return (rs, row) -> new CatalogPlanVersion(
            rs.getObject("plan_id", UUID.class), rs.getString("product_code"), rs.getString("plan_code"),
            rs.getString("plan_name"), rs.getString("plan_description"), rs.getString("plan_availability"),
            rs.getObject("version_id", UUID.class), rs.getInt("version_number"), rs.getInt("revision"),
            rs.getString("state"), nullableLong(rs, "price_minor_units"), rs.getString("currency_code"),
            nullableInteger(rs, "billing_period_days"), nullableLong(rs, "employee_limit"),
            rs.getBoolean("employee_unlimited"), nullableLong(rs, "storage_limit_bytes"),
            rs.getBoolean("storage_unlimited"), rs.getString("support_tier_code"),
            readFeatures(rs.getString("features")));
    }

    private List<CatalogFeatureValue> readFeatures(String json) {
        try {
            return objectMapper.readValue(json, FEATURE_LIST);
        } catch (JacksonException invalidDatabaseValue) {
            throw new IllegalStateException("Invalid catalogue feature configuration", invalidDatabaseValue);
        }
    }

    private long firstCount(String sql, Object... args) {
        var counts = jdbc.query(sql, (rs, row) -> rs.getLong("total_count"), args);
        return counts.isEmpty() ? 0 : counts.getFirst();
    }

    private static Long nullableLong(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer nullableInteger(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static int offset(int page, int size) {
        return Math.multiplyExact(page - 1, size);
    }

    private static <T> CatalogPage<T> page(List<T> rows, int page, int size, long total) {
        return new CatalogPage<>(rows, page, size, total);
    }
}
