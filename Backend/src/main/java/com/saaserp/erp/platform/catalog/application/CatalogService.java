package com.saaserp.erp.platform.catalog.application;

import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.audit.application.SecurityAudit;
import com.saaserp.erp.platform.audit.application.SecurityAuditEvent;
import com.saaserp.erp.platform.catalog.domain.CatalogPage;
import com.saaserp.erp.platform.catalog.domain.CatalogPlanVersion;
import com.saaserp.erp.platform.catalog.domain.CatalogProduct;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class CatalogService {
    private static final Pattern PRODUCT_CODE = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    private static final Permission CATALOG_READ = new Permission("platform.catalog.read");
    private static final Permission CATALOG_MANAGE = new Permission("platform.catalog.manage");
    private static final Permission CATALOG_PUBLISH = new Permission("platform.catalog.publish");

    private final CatalogRepository repository;
    private final PlatformAuthorizationService authorization;
    private final SecurityAudit audit;

    public CatalogService(CatalogRepository repository, PlatformAuthorizationService authorization,
            SecurityAudit audit) {
        this.repository = Objects.requireNonNull(repository);
        this.authorization = Objects.requireNonNull(authorization);
        this.audit = Objects.requireNonNull(audit);
    }

    public CatalogPage<CatalogProduct> publicProducts(int page, int size) {
        validatePage(page, size);
        return repository.publicProducts(page, size);
    }

    public CatalogProduct publicProduct(String code) {
        validateProductCode(code);
        return repository.publicProduct(code)
            .orElseThrow(() -> new CatalogProductNotFound());
    }

    public CatalogPage<CatalogPlanVersion> publicPlans(String productCode, int page, int size) {
        validateProductCode(productCode);
        validatePage(page, size);
        repository.publicProduct(productCode).orElseThrow(() -> new CatalogProductNotFound());
        return repository.publicPlans(productCode, page, size);
    }

    public CatalogPage<CatalogProduct> adminProducts(
            PlatformSessionContext session, int page, int size) {
        validatePage(page, size);
        authorization.require(Objects.requireNonNull(session), CATALOG_READ);
        return repository.adminProducts(session, page, size);
    }

    public CatalogPage<CatalogPlanVersion> adminPlanVersions(
            PlatformSessionContext session, String productCode, int page, int size) {
        if (productCode != null) validateProductCode(productCode);
        validatePage(page, size);
        authorization.require(Objects.requireNonNull(session), CATALOG_READ);
        return repository.adminPlanVersions(session, productCode, page, size);
    }

    public UUID createDraftVersion(PlatformSessionContext session, UUID planId,
            int expectedLatestVersion, String idempotencyDigest) {
        authorization.require(Objects.requireNonNull(session), CATALOG_MANAGE);
        if (planId == null || expectedLatestVersion < 1
                || idempotencyDigest == null || !idempotencyDigest.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid catalogue draft request");
        }
        return repository.createDraftVersion(session, planId, expectedLatestVersion, idempotencyDigest);
    }

    public long updateProductMetadata(PlatformSessionContext session, UUID productId, long expectedVersion,
            String displayName, String description, int displayOrder) {
        authorization.require(Objects.requireNonNull(session), CATALOG_MANAGE);
        if (productId == null || expectedVersion < 1 || displayName == null
                || displayName.isBlank() || displayName.length() > 100
                || description == null || description.length() > 1000 || displayOrder < 0) {
            throw new IllegalArgumentException("Invalid catalogue product metadata");
        }
        return repository.updateProductMetadata(session, productId, expectedVersion,
            displayName, description, displayOrder);
    }

    public int updateDraftVersion(PlatformSessionContext session, UUID versionId, int expectedRevision,
            Long priceMinorUnits, String currencyCode, Integer billingPeriodDays, Long employeeLimit,
            boolean employeeUnlimited, Long storageLimitBytes, boolean storageUnlimited,
            String supportTierCode, String featureConfigurationJson) {
        authorization.require(Objects.requireNonNull(session), CATALOG_MANAGE);
        if (versionId == null || expectedRevision < 1 || featureConfigurationJson == null) {
            throw new IllegalArgumentException("Invalid catalogue draft request");
        }
        if (priceMinorUnits != null && priceMinorUnits < 0) {
            throw new IllegalArgumentException("Price cannot be negative");
        }
        if ((priceMinorUnits == null) != (currencyCode == null)) {
            throw new IllegalArgumentException("Price and currency must be configured together");
        }
        if (currencyCode != null) {
            if (!currencyCode.matches("[A-Z]{3}")) {
                throw new IllegalArgumentException("Currency must be an uppercase ISO code");
            }
            try {
                if (Currency.getInstance(currencyCode).getDefaultFractionDigits() < 0) {
                    throw new IllegalArgumentException("Unsupported ISO currency");
                }
            } catch (IllegalArgumentException unknownCurrency) {
                throw new IllegalArgumentException("Unsupported ISO currency", unknownCurrency);
            }
        }
        if (billingPeriodDays != null && (billingPeriodDays < 1 || billingPeriodDays > 3650)) {
            throw new IllegalArgumentException("Invalid billing period");
        }
        if (employeeLimit != null && (employeeLimit < 0 || employeeUnlimited)) {
            throw new IllegalArgumentException("Invalid employee limit");
        }
        if (storageLimitBytes != null && (storageLimitBytes < 0 || storageUnlimited)) {
            throw new IllegalArgumentException("Invalid storage limit");
        }
        return repository.updateDraftVersion(session, versionId, expectedRevision, priceMinorUnits,
            currencyCode, billingPeriodDays, employeeLimit, employeeUnlimited, storageLimitBytes,
            storageUnlimited, supportTierCode, featureConfigurationJson);
    }

    public void publishVersion(PlatformSessionContext session, UUID versionId, UUID stepUpId) {
        transitionPlanVersion(session, versionId, stepUpId, "PUBLISH");
    }

    public void retireVersion(PlatformSessionContext session, UUID versionId, UUID stepUpId) {
        transitionPlanVersion(session, versionId, stepUpId, "RETIRE");
    }

    private void transitionPlanVersion(PlatformSessionContext session, UUID versionId, UUID stepUpId,
            String operation) {
        Objects.requireNonNull(session);
        authorization.require(session, CATALOG_PUBLISH);
        if (versionId == null || stepUpId == null) {
            throw new IllegalArgumentException("Catalogue publication step-up is required");
        }
        if (!repository.transitionPlanVersion(session, versionId, operation, stepUpId)) {
            audit.record(new SecurityAuditEvent(session.accountId(), null,
                SecurityAuditEvent.Action.STEP_UP_DENIED, SecurityAuditEvent.Target.STEP_UP,
                versionId.toString(), SecurityAuditEvent.Outcome.DENIED));
            throw new PlatformStepUpRequired();
        }
    }

    private static void validateProductCode(String code) {
        if (code == null || !PRODUCT_CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("Invalid product code");
        }
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100 || ((long) page - 1) * size > 10000) {
            throw new IllegalArgumentException("Invalid catalogue page");
        }
    }

    public static final class CatalogProductNotFound extends RuntimeException {
        public CatalogProductNotFound() { super("Catalogue product not found"); }
    }

    public static final class PlatformStepUpRequired extends RuntimeException {
        public PlatformStepUpRequired() { super("Verified operation-bound platform step-up is required"); }
    }
}
