package com.saaserp.erp.platform.catalog.api;

import com.saaserp.erp.platform.catalog.domain.CatalogFeatureValue;
import com.saaserp.erp.platform.catalog.domain.CatalogPlanVersion;
import com.saaserp.erp.platform.catalog.domain.CatalogProduct;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public final class CatalogDtos {
    private CatalogDtos() { }

    public record Page<T>(List<T> items, int page, int size, long totalElements) {
        public Page { items = List.copyOf(items); }
    }

    public record Product(String code, String displayName, String description, boolean purchaseAvailable) {
        public static Product from(CatalogProduct product) {
            return new Product(product.code(), product.displayName(), product.description(),
                product.purchaseAvailable());
        }
    }

    public record AdminProduct(UUID id, String code, String displayName, String description,
            String availability, boolean provisioningSupported, int displayOrder, long version) {
        public static AdminProduct from(CatalogProduct product) {
            return new AdminProduct(product.id(), product.code(), product.displayName(), product.description(),
                product.availability(), product.provisioningSupported(), product.displayOrder(), product.version());
        }
    }

    public record Plan(UUID planId, String productCode, String planCode, String planName, String planDescription,
            UUID versionId, int versionNumber, Long priceMinorUnits, String currencyCode,
            Integer billingPeriodDays, Long employeeLimit, boolean employeeUnlimited,
            Long storageLimitBytes, boolean storageUnlimited, String supportTierCode,
            List<CatalogFeatureValue> features) {
        public Plan { features = List.copyOf(features); }

        public static Plan from(CatalogPlanVersion plan) {
            return new Plan(plan.planId(), plan.productCode(), plan.planCode(), plan.planName(), plan.planDescription(),
                plan.versionId(), plan.versionNumber(), plan.priceMinorUnits(), plan.currencyCode(),
                plan.billingPeriodDays(), plan.employeeLimit(), plan.employeeUnlimited(),
                plan.storageLimitBytes(), plan.storageUnlimited(), plan.supportTierCode(), plan.features());
        }
    }

    public record AdminPlanVersion(UUID planId, String productCode, String planCode, String planName,
            String planDescription, String planAvailability, UUID versionId, int versionNumber,
            int revision, String state, Long priceMinorUnits, String currencyCode,
            Integer billingPeriodDays, Long employeeLimit, boolean employeeUnlimited,
            Long storageLimitBytes, boolean storageUnlimited, String supportTierCode,
            List<CatalogFeatureValue> features) {
        public AdminPlanVersion { features = List.copyOf(features); }

        public static AdminPlanVersion from(CatalogPlanVersion plan) {
            return new AdminPlanVersion(plan.planId(), plan.productCode(), plan.planCode(),
                plan.planName(), plan.planDescription(), plan.planAvailability(), plan.versionId(),
                plan.versionNumber(), plan.revision(), plan.state(), plan.priceMinorUnits(),
                plan.currencyCode(), plan.billingPeriodDays(), plan.employeeLimit(),
                plan.employeeUnlimited(), plan.storageLimitBytes(), plan.storageUnlimited(),
                plan.supportTierCode(), plan.features());
        }
    }

    public record CreateDraftRequest(@NotNull @Positive Integer expectedLatestVersion) { }
    public record StepUpRequest(@NotNull UUID stepUpId) { }

    public record UpdateProductMetadataRequest(@NotNull @Positive Long expectedVersion,
            @NotNull @Size(min = 1, max = 100) String displayName,
            @NotNull @Size(max = 1000) String description, @NotNull Integer displayOrder) { }

    public record FeatureValue(@NotNull @Size(max = 80) String featureCode,
            Boolean booleanValue, Long quantityValue, Boolean unlimited) { }

    public record UpdateDraftRequest(@NotNull @Positive Integer expectedRevision,
            Long priceMinorUnits, @Size(min = 3, max = 3) String currencyCode,
            Integer billingPeriodDays, Long employeeLimit, Boolean employeeUnlimited,
            Long storageLimitBytes, Boolean storageUnlimited, @Size(max = 48) String supportTierCode,
            @NotNull List<@Valid FeatureValue> features) {
        public UpdateDraftRequest { features = features == null ? null : List.copyOf(features); }
    }
}
