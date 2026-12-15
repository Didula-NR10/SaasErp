package com.saaserp.erp.shared.tenant.application.credential;

import java.time.Duration;
import com.saaserp.erp.shared.tenant.application.TenantContext;

/** Required trusted current-principal/membership/permission/assurance/entitlement fence. No permissive default. */
public interface TenantOperationFence {
    /** Nonblocking capture of trusted principal; all writer/key/network work occurs in bounded acquisition. */
    Preparation prepare(TenantContext context);
    interface Preparation { Lease acquire(Duration remaining); }
    default Lease acquire(TenantContext context, Duration remaining) { return prepare(context).acquire(remaining); }
    interface Lease extends AutoCloseable {
        boolean current();
        @Override void close();
    }
}
