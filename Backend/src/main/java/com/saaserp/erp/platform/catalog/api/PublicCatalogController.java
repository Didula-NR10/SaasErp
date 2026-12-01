package com.saaserp.erp.platform.catalog.api;

import com.saaserp.erp.platform.catalog.application.CatalogService;
import com.saaserp.erp.platform.catalog.domain.CatalogPage;
import com.saaserp.erp.platform.catalog.domain.CatalogPlanVersion;
import com.saaserp.erp.platform.catalog.domain.CatalogProduct;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/catalog")
public final class PublicCatalogController {
    private final CatalogService catalog;

    public PublicCatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/products")
    public CatalogDtos.Page<CatalogDtos.Product> products(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return productPage(catalog.publicProducts(page, size));
    }

    @GetMapping("/products/{code}")
    public CatalogDtos.Product product(@PathVariable String code) {
        return CatalogDtos.Product.from(catalog.publicProduct(code));
    }

    @GetMapping("/products/{code}/plans")
    public CatalogDtos.Page<CatalogDtos.Plan> plans(@PathVariable String code,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return planPage(catalog.publicPlans(code, page, size));
    }

    @GetMapping("/products/{code}/plans/comparison")
    public CatalogDtos.Page<CatalogDtos.Plan> comparison(@PathVariable String code,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return planPage(catalog.publicPlans(code, page, size));
    }

    private static CatalogDtos.Page<CatalogDtos.Product> productPage(
            CatalogPage<CatalogProduct> page) {
        return new CatalogDtos.Page<>(page.items().stream().map(CatalogDtos.Product::from).toList(),
            page.page(), page.size(), page.totalElements());
    }

    private static CatalogDtos.Page<CatalogDtos.Plan> planPage(
            CatalogPage<CatalogPlanVersion> page) {
        return new CatalogDtos.Page<>(page.items().stream().map(CatalogDtos.Plan::from).toList(),
            page.page(), page.size(), page.totalElements());
    }
}
