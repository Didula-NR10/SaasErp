package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import com.saaserp.erp.shared.tenant.application.TenantContext;
import com.saaserp.erp.shared.tenant.application.credential.*;

/** Explicit dormant assembly. Production transaction fencing must be supplied; context alone never suffices. */
public final class FencedRuntimeCredentialAuthority implements TenantRuntimeAuthority {
    private final TenantOperationFence fences;
    private final RuntimeCredentialRepository repository;
    private final TenantCredentialCipher cipher;
    public FencedRuntimeCredentialAuthority(TenantOperationFence fences,RuntimeCredentialRepository repository,TenantCredentialCipher cipher){
        if(cipher.purpose()!=CredentialBinding.Purpose.RUNTIME)throw new IllegalArgumentException("Runtime key authority required");
        this.fences=Objects.requireNonNull(fences);this.repository=Objects.requireNonNull(repository);this.cipher=cipher;
    }
    @Override public Preparation prepare(TenantContext context){
        try{TenantOperationFence.Preparation prepared=fences.prepare(context);if(prepared==null)throw rejected();return remaining->authorizePrepared(context,prepared,remaining);}
        catch(Exception unavailable){throw rejected();}
    }
    private Lease authorizePrepared(TenantContext context,TenantOperationFence.Preparation prepared,Duration remaining){
        TenantOperationFence.Lease fence=acquire(prepared,remaining);
        try{
            if(fence==null||!fence.current())throw rejected();
            EncryptedCredential credential=repository.active(context.tenantId()).orElseThrow(FencedRuntimeCredentialAuthority::rejected);
            if(!credential.binding().tenant().equals(context.tenantId()))throw rejected();
            // Authenticate on every acquisition, even when a physical session is already cached.
            try(CredentialSecret ignored=cipher.open(credential,credential.binding())){}
            AtomicBoolean closed=new AtomicBoolean();
            return new Lease(){
                public EncryptedCredential credential(){return credential;}
                public boolean active(){return valid(true);}
                public boolean activeAndCurrent(){return valid(true);}
                public boolean current(){return valid(false);}
                private boolean valid(boolean active){
                    if(closed.get()||!fence.current())return false;
                    try(CredentialSecret ignored=cipher.open(credential,credential.binding())){return repository.usable(credential,active);}
                    catch(Exception unavailable){return false;}
                }
                public void close(){if(closed.compareAndSet(false,true))try{fence.close();}catch(RuntimeException failure){closed.set(false);throw rejected();}}
            };
        }catch(Exception failure){if(fence!=null)try{fence.close();}catch(Exception ignored){}throw rejected();}
    }
    private static TenantOperationFence.Lease acquire(TenantOperationFence.Preparation prepared,Duration remaining){
        try{TenantOperationFence.Lease lease=prepared.acquire(remaining);if(lease==null)throw rejected();return lease;}
        catch(Exception unavailable){throw rejected();}
    }
    private static IllegalStateException rejected(){return new IllegalStateException("Verified tenant authority unavailable");}
}
