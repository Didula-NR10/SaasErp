package com.saaserp.erp.platform.catalog.domain;

import java.util.UUID;

public record CatalogProduct(UUID id, String code, String displayName, String description,
        String availability, boolean provisioningSupported, int displayOrder, long version,
        boolean purchaseAvailable) { }
