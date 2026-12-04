package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SubscriptionService {
    private final SubscriptionRepository repository;
    private final AuthorizationService authorization;
    public SubscriptionService(SubscriptionRepository repository,AuthorizationService authorization) {
        this.repository=repository;this.authorization=authorization;
    }
    public SubscriptionRepository.Status allocate(SessionGrant actor,UUID order) {
        authorization.requireCompany(actor,actor.companyId(),new Permission("company.billing.purchase"));
        repository.allocate(actor,order);return status(actor,order);
    }
    public SubscriptionRepository.Status status(SessionGrant actor,UUID order) {
        authorization.requireCompany(actor,actor.companyId(),new Permission("company.billing.read"));
        return repository.status(actor,order).orElseThrow(BillingService.BillingOrderNotFound::new);
    }
    public boolean permitsLimit(SessionGrant actor,Permission operation,String product,SubscriptionRepository.Limit limit,long requestedTotal) {
        if(actor==null||operation==null||product==null||limit==null||requestedTotal<0)return false;
        if(!authorization.permitsCompany(actor,actor.companyId(),operation))return false;
        return repository.permitsLimit(actor,operation.value(),product,limit,requestedTotal);
    }
    /** requestedTotal is trusted resulting usage from a server-side domain operation, never a browser claim. */
    public boolean permits(SessionGrant actor,Permission operation,String product,String feature,long requestedTotal) {
        if(actor==null||operation==null||product==null||feature==null||requestedTotal<0)return false;
        if(!authorization.permitsCompany(actor,actor.companyId(),operation))return false;
        return repository.permits(actor,operation.value(),product,feature,requestedTotal);
    }
}
