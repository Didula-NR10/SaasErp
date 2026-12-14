package com.saaserp.erp.shared.tenant.application.credential;

import java.time.Duration;
import com.saaserp.erp.shared.tenant.application.TenantContext;

/** Trusted server-side admission; a caller-bound tenant ID alone is never authority. */
public interface TenantRuntimeAuthority {
    /** Capture immutable server-established principal locally; no I/O or ThreadLocal propagation. */
    Preparation prepare(TenantContext context);
    interface Preparation { Lease authorize(Duration remaining); }
    default Lease authorize(TenantContext context, Duration remaining) { return prepare(context).authorize(remaining); }
    interface Lease extends AutoCloseable {
        EncryptedCredential credential();
        /** Held fence must remain valid through transaction completion; revocation must coordinate it. */
        boolean current();
        /** New borrowing requires ACTIVE; existing DRAINING work may complete under its fence. */
        boolean active();
        /** A fresh borrow must satisfy both checks; implementations may check them together. */
        default boolean activeAndCurrent(){return current()&&active();}
        @Override void close();
    }
}
