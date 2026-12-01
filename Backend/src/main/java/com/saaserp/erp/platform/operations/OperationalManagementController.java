package com.saaserp.erp.platform.operations;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform")
public class OperationalManagementController {
    private final OperationalManagementService operations;
    public OperationalManagementController(OperationalManagementService operations){this.operations=operations;}

    @GetMapping("/dashboard")
    public tools.jackson.databind.JsonNode dashboard(Authentication authentication){return operations.dashboard(session(authentication));}
    @GetMapping("/audit-events")
    public OperationalManagementService.AuditPage audit(Authentication authentication,
            @RequestParam(required=false) String actor,@RequestParam(required=false) String action,
            @RequestParam(required=false) String outcome,@RequestParam(required=false) String correlationId,
            @RequestParam(required=false) UUID companyId,@RequestParam(required=false) Instant from,
            @RequestParam(required=false) Instant to,@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size) {
        return operations.audit(session(authentication),actor,action,outcome,correlationId,companyId,from,to,page,size);
    }
    @GetMapping("/operations/health")
    public OperationalManagementService.HealthSummary health(Authentication authentication){
        return operations.health(session(authentication));
    }
    @PostMapping("/announcements")
    public java.util.Map<String,UUID> createAnnouncement(Authentication authentication,@Valid @RequestBody AnnouncementRequest request) {
        UUID id=operations.createAnnouncement(session(authentication),request.title(),request.message(),request.severity(),
            request.audienceType(),request.audienceKey());
        return java.util.Map.of("announcementId",id);
    }
    @PostMapping("/announcements/{id}/publish")
    public void publish(Authentication authentication,@PathVariable UUID id,@Valid @RequestBody PublishRequest request) {
        operations.publishAnnouncement(session(authentication),id,request.expectedVersion(),request.expiresAt());
    }
    @PostMapping("/announcements/{id}/withdraw")
    public void withdraw(Authentication authentication,@PathVariable UUID id,@Valid @RequestBody VersionRequest request) {
        operations.withdrawAnnouncement(session(authentication),id,request.expectedVersion());
    }
    private static PlatformSessionContext session(Authentication authentication){
        if(authentication==null||!(authentication.getPrincipal() instanceof PlatformSessionContext principal)) throw new IllegalStateException("Platform session required");
        return principal;
    }
    public record AnnouncementRequest(@Size(min=3,max=160) String title,@Size(min=1,max=5000) String message,
        String severity,String audienceType,String audienceKey){}
    public record PublishRequest(long expectedVersion,Instant expiresAt){}
    public record VersionRequest(long expectedVersion){}
}