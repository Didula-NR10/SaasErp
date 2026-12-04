package com.saaserp.erp.platform.catalog.api;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.catalog.application.CatalogService;
import com.saaserp.erp.platform.catalog.domain.CatalogPage;
import com.saaserp.erp.platform.catalog.domain.CatalogPlanVersion;
import com.saaserp.erp.platform.catalog.domain.CatalogProduct;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

@RestController
@Validated
@RequestMapping("/api/v1/platform/catalog")
public class PlatformCatalogController {
    private final CatalogService catalog;
    private final ObjectMapper objectMapper;

    public PlatformCatalogController(CatalogService catalog, ObjectMapper objectMapper) {
        this.catalog = catalog;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/products")
    public CatalogDtos.Page<CatalogDtos.AdminProduct> products(Authentication authentication,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return productPage(catalog.adminProducts(platformSession(authentication), page, size));
    }

    @GetMapping("/plans")
    public CatalogDtos.Page<CatalogDtos.AdminPlanVersion> plans(Authentication authentication,
            @RequestParam(required = false) String productCode,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return planPage(catalog.adminPlanVersions(platformSession(authentication), productCode, page, size));
    }

    @PostMapping("/plans/{planId}/versions")
    public java.util.Map<String, UUID> createDraft(Authentication authentication,
            @PathVariable UUID planId, @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CatalogDtos.CreateDraftRequest request) {
        return java.util.Map.of("versionId", catalog.createDraftVersion(platformSession(authentication),
            planId, request.expectedLatestVersion(), digestIdempotencyKey(idempotencyKey)));
    }

    @PatchMapping("/products/{productId}")
    public java.util.Map<String, Long> updateProductMetadata(Authentication authentication,
            @PathVariable UUID productId,
            @Valid @RequestBody CatalogDtos.UpdateProductMetadataRequest request) {
        long version = catalog.updateProductMetadata(platformSession(authentication), productId,
            request.expectedVersion(), request.displayName(), request.description(), request.displayOrder());
        return java.util.Map.of("version", version);
    }

    @PatchMapping("/plans/versions/{versionId}")
    public java.util.Map<String, Integer> updateDraft(Authentication authentication,
            @PathVariable UUID versionId, @Valid @RequestBody CatalogDtos.UpdateDraftRequest request) {
        if (request.features() == null) {
            throw new IllegalArgumentException("Feature configuration is required");
        }
        try {
            String features = objectMapper.writeValueAsString(request.features().stream()
                .map(PlatformCatalogController::featureValue).toList());
            int revision = catalog.updateDraftVersion(platformSession(authentication), versionId,
                request.expectedRevision(), request.priceMinorUnits(), request.currencyCode(),
                request.billingPeriodDays(), request.employeeLimit(),
                Boolean.TRUE.equals(request.employeeUnlimited()), request.storageLimitBytes(),
                Boolean.TRUE.equals(request.storageUnlimited()), request.supportTierCode(), features);
            return java.util.Map.of("revision", revision);
        } catch (JacksonException invalidDtoEncoding) {
            throw new IllegalStateException("Unable to encode catalogue draft", invalidDtoEncoding);
        }
    }

    @PostMapping("/plans/versions/{versionId}/publish")
    public void publish(Authentication authentication, @PathVariable UUID versionId,
            @Valid @RequestBody CatalogDtos.StepUpRequest request) {
        catalog.publishVersion(platformSession(authentication), versionId, request.stepUpId());
    }

    @PostMapping("/plans/versions/{versionId}/retire")
    public void retire(Authentication authentication, @PathVariable UUID versionId,
            @Valid @RequestBody CatalogDtos.StepUpRequest request) {
        catalog.retireVersion(platformSession(authentication), versionId, request.stepUpId());
    }

    private static CatalogDtos.FeatureValue featureValue(CatalogDtos.FeatureValue input) {
        return input;
    }

    private static String digestIdempotencyKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{16,128}")) {
            throw new IllegalArgumentException("Invalid idempotency key");
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable", unavailable);
        }
    }

    private static PlatformSessionContext platformSession(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof PlatformSessionContext session)) {
            throw new PlatformSessionRequired();
        }
        return session;
    }

    private static CatalogDtos.Page<CatalogDtos.AdminProduct> productPage(
            CatalogPage<CatalogProduct> page) {
        return new CatalogDtos.Page<>(page.items().stream().map(CatalogDtos.AdminProduct::from).toList(),
            page.page(), page.size(), page.totalElements());
    }

    private static CatalogDtos.Page<CatalogDtos.AdminPlanVersion> planPage(
            CatalogPage<CatalogPlanVersion> page) {
        return new CatalogDtos.Page<>(page.items().stream().map(CatalogDtos.AdminPlanVersion::from).toList(),
            page.page(), page.size(), page.totalElements());
    }

    public static final class PlatformSessionRequired extends RuntimeException {
        public PlatformSessionRequired() { super("Platform administrator session required"); }
    }
}
