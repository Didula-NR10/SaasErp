package com.saaserp.erp.platform.catalog.domain;

import java.util.List;
import java.util.UUID;

public record CatalogPlanVersion(UUID planId, String productCode, String planCode, String planName,
        String planDescription, String planAvailability, UUID versionId, int versionNumber,
        int revision, String state, Long priceMinorUnits, String currencyCode, Integer billingPeriodDays,
        Long employeeLimit, boolean employeeUnlimited, Long storageLimitBytes, boolean storageUnlimited,
        String supportTierCode, List<CatalogFeatureValue> features) {
    public CatalogPlanVersion {
        features = List.copyOf(features);
    }
}
