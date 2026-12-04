package com.saaserp.erp.platform.catalog.application;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.catalog.domain.CatalogPage;
import com.saaserp.erp.platform.catalog.domain.CatalogPlanVersion;
import com.saaserp.erp.platform.catalog.domain.CatalogProduct;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CatalogRepository {
    CatalogPage<CatalogProduct> publicProducts(int page, int size);
    Optional<CatalogProduct> publicProduct(String code);
    CatalogPage<CatalogPlanVersion> publicPlans(String productCode, int page, int size);
    CatalogPage<CatalogProduct> adminProducts(PlatformSessionContext session, int page, int size);
    CatalogPage<CatalogPlanVersion> adminPlanVersions(
        PlatformSessionContext session, String productCode, int page, int size);
    long updateProductMetadata(PlatformSessionContext session, UUID productId, long expectedVersion,
        String displayName, String description, int displayOrder);
    UUID createDraftVersion(PlatformSessionContext session, UUID planId, int expectedLatestVersion,
        String idempotencyDigest);
    int updateDraftVersion(PlatformSessionContext session, UUID versionId, int expectedRevision,
        Long priceMinorUnits, String currencyCode, Integer billingPeriodDays, Long employeeLimit,
        boolean employeeUnlimited, Long storageLimitBytes, boolean storageUnlimited,
        String supportTierCode, String featureConfigurationJson);
    boolean transitionPlanVersion(PlatformSessionContext session, UUID versionId, String operation,
        UUID stepUpId);
}
