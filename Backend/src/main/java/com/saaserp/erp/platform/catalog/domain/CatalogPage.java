package com.saaserp.erp.platform.catalog.domain;

import java.util.List;

public record CatalogPage<T>(List<T> items, int page, int size, long totalElements) {
    public CatalogPage {
        items = List.copyOf(items);
        if (page < 1 || size < 1 || totalElements < 0) {
            throw new IllegalArgumentException("Invalid catalogue page");
        }
    }
}
