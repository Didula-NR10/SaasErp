package com.saaserp.erp.platform.catalog.domain;

public record CatalogFeatureValue(String code, String name, String description, String valueType,
        Boolean booleanValue, Long quantityValue, boolean unlimited, String unitCode) { }
