package com.saaserp.erp.shared.tenant.application;

import java.util.Objects;
import java.util.Set;

/** Internal application boundary. Actor and company are resolved from server security context. */
public interface TenantUnitOfWork {
    record Operation(String product, String permission, String feature) {
        public Operation {
            if (!Set.of("mobile_shop", "salon").contains(Objects.requireNonNull(product))
                    || permission == null || !permission.matches("erp\\.[a-z]+\\.[a-z]+")
                    || feature == null || !feature.matches("erp\\.[a-z]{1,32}")) {
                throw new IllegalArgumentException("Unsupported tenant operation");
            }
        }
    }

    @FunctionalInterface
    interface Work<T> { T run(); }

    /** Repository ports join one fenced transaction; nesting and asynchronous inheritance are forbidden. */
    <T> T execute(Operation operation, Work<T> work);
}
