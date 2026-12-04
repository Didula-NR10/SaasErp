package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public final class BillingAdministrationService {
    private final BillingAdministrationRepository repository;
    private final PaymentRefund provider;
    public BillingAdministrationService(BillingAdministrationRepository repository,PaymentRefund provider) {
        this.repository=repository;this.provider=provider;
    }
    public Map<String,Object> read(PlatformSessionContext actor,String kind,UUID company,String state,int page,int size) {
        Objects.requireNonNull(actor);
        if(!Set.of("ORDERS","SUBSCRIPTIONS","CASES","REFUNDS","AUDIT").contains(kind)
            ||page<1||page>10000||size<1||size>100||(state!=null&&!state.matches("[A-Z_]{1,32}")))
            throw new IllegalArgumentException("Invalid billing query");
        return repository.read(actor,kind,company,state,page,size);
    }
    public Map<String,Object> command(PlatformSessionContext actor,String operation,UUID target,long version,
            String reason,UUID stepUp,String key) {
        Objects.requireNonNull(actor);Objects.requireNonNull(target);
        if(!Set.of("OPEN_CASE","ASSIGN_CASE","RECONCILE","RESOLVE_CASE","REQUEST_REFUND","APPROVE_REFUND","EXECUTE_REFUND").contains(operation)
            ||version<1||key==null||!key.matches("[A-Za-z0-9._:-]{16,128}"))throw new IllegalArgumentException("Invalid billing operation");
        if(!operation.equals("EXECUTE_REFUND"))return repository.command(actor,operation,target,version,reason,stepUp,digest(key));
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Refund network work cannot share a database transaction");
        boolean enabled=provider.executionEnabled();
        Map<String,Object> claim=repository.command(actor,enabled?"EXECUTE_REFUND":"BLOCK_REFUND",target,version,reason,stepUp,digest(key));
        if(!enabled||Boolean.TRUE.equals(claim.get("replay")))return publicResult(claim);
        UUID attempt=UUID.fromString(claim.get("attemptId").toString()),token=UUID.fromString(claim.get("leaseToken").toString());
        PaymentRefund.Result result;
        try {
            result=provider.refund(new PaymentRefund.Command(claim.get("merchantId").toString(),claim.get("paymentReference").toString(),
                new BigDecimal(claim.get("amount").toString()),claim.get("currency").toString()));
        } catch(RuntimeException unavailable) {result=new PaymentRefund.Result("UNKNOWN",null);}
        String state=repository.complete(attempt,token,result);
        return Map.of("id",target,"attemptId",attempt,"state",state);
    }
    @Scheduled(fixedDelayString="${app.billing.refund-recovery-delay-ms:10000}")
    public void recover(){repository.recover();}
    private static Map<String,Object> publicResult(Map<String,Object> claim) {
        Map<String,Object> result=new LinkedHashMap<>();
        for(String key:List.of("id","attemptId","state","version","replay"))if(claim.containsKey(key))result.put(key,claim.get(key));
        return result;
    }
    private static String digest(String text) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException unavailable){throw new IllegalStateException("SHA-256 unavailable",unavailable);}
    }
}
