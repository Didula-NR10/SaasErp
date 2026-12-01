package com.saaserp.erp.platform.support;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SupportController {
    private final SupportService support;
    public SupportController(SupportService support){this.support=support;}

    @PostMapping("/support/tickets")
    public java.util.Map<String,UUID> create(@AuthenticationPrincipal SessionGrant actor,@Valid @RequestBody CreateRequest request) {
        return java.util.Map.of("ticketId",support.create(actor,request.subject(),request.category(),request.description(),request.priority()));
    }
    @GetMapping("/support/tickets")
    public SupportService.TicketPage customerList(@AuthenticationPrincipal SessionGrant actor,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size) {
        return support.customerList(actor,page,size);
    }
    @PostMapping("/support/tickets/{ticketId}/replies")
    public java.util.Map<String,UUID> customerReply(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID ticketId,@Valid @RequestBody CustomerReplyRequest request) {
        return java.util.Map.of("replyId",support.customerReply(actor,ticketId,request.expectedVersion(),request.message()));
    }
    @GetMapping("/support/tickets/{ticketId}/replies")
    public List<SupportService.Reply> customerReplies(@AuthenticationPrincipal SessionGrant actor,@PathVariable UUID ticketId) {
        return support.customerReplies(actor,ticketId);
    }
    @GetMapping("/platform/support/tickets")
    public SupportService.TicketPage platformList(Authentication authentication,
            @RequestParam(required=false) String status,@RequestParam(required=false) String priority,
            @RequestParam(required=false) UUID assignedAdmin,@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size) {
        return support.platformList(platformSession(authentication),status,priority,assignedAdmin,page,size);
    }
    @PostMapping("/platform/support/tickets/{ticketId}/assign")
    public void assign(Authentication authentication,@PathVariable UUID ticketId,@Valid @RequestBody AssignRequest request) {
        support.assign(platformSession(authentication),ticketId,request.expectedVersion(),request.assignedAdminId());
    }
    @PostMapping("/platform/support/tickets/{ticketId}/status")
    public void status(Authentication authentication,@PathVariable UUID ticketId,@Valid @RequestBody StatusRequest request) {
        support.updateStatus(platformSession(authentication),ticketId,request.expectedVersion(),request.status(),request.stepUpId());
    }
    @PostMapping("/platform/support/tickets/{ticketId}/replies")
    public java.util.Map<String,UUID> reply(Authentication authentication,@PathVariable UUID ticketId,@Valid @RequestBody ReplyRequest request) {
        return java.util.Map.of("replyId",support.reply(platformSession(authentication),ticketId,request.expectedVersion(),request.visibility(),request.message()));
    }
    @GetMapping("/platform/support/tickets/{ticketId}/replies")
    public List<SupportService.Reply> replies(Authentication authentication,@PathVariable UUID ticketId) {
        return support.replies(platformSession(authentication),ticketId);
    }
    private static PlatformSessionContext platformSession(Authentication authentication) {
        if(authentication==null||!(authentication.getPrincipal() instanceof PlatformSessionContext session)) throw new IllegalStateException("Platform session required");
        return session;
    }
    public record CreateRequest(@Size(min=3,max=160) String subject,@Size(min=3,max=32) String category,
        @Size(min=1,max=5000) String description,@Size(max=16) String priority){}
    public record AssignRequest(long expectedVersion,UUID assignedAdminId){}
    public record StatusRequest(long expectedVersion,String status,UUID stepUpId){}
    public record ReplyRequest(long expectedVersion,String visibility,@Size(min=1,max=5000) String message){}
    public record CustomerReplyRequest(long expectedVersion,@Size(min=1,max=5000) String message){}
}
