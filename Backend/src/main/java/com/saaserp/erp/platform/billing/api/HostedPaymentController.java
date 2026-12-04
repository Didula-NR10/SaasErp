package com.saaserp.erp.platform.billing.api;

import com.saaserp.erp.platform.billing.application.HostedPaymentProvider;
import com.saaserp.erp.platform.billing.application.HostedPaymentService;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name="app.billing.payhere.checkout-enabled",havingValue="true")
public class HostedPaymentController {
    private final HostedPaymentService service;
    public HostedPaymentController(HostedPaymentService service) { this.service=service; }
    @PostMapping("/api/v1/billing/orders/{orderId}/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public CheckoutResponse checkout(@AuthenticationPrincipal SessionGrant actor,@PathVariable UUID orderId,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody ContactRequest request) {
        var checkout=service.initiate(actor,orderId,key,request.contact());
        return new CheckoutResponse(BillingDtos.PaymentAttempt.from(checkout.attempt()),checkout.form().action(),
            "POST",checkout.form().fields());
    }
    @PostMapping(value=HostedPaymentProvider.NOTIFY_PATH,consumes=MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public void notification(HttpServletRequest request) throws IOException {
        // Avoid parameter-map parsing and message-converter diagnostics of raw provider/PII bodies.
        service.accept(request.getInputStream().readNBytes(HostedPaymentProvider.MAX_CALLBACK_BYTES+1));
    }
    public record ContactRequest(@NotBlank @Size(max=100) String firstName,@NotBlank @Size(max=100) String lastName,
            @NotBlank @Email @Size(max=254) String email,@NotBlank @Size(max=32) String phone,
            @NotBlank @Size(max=250) String address,@NotBlank @Size(max=100) String city,
            @NotBlank @Size(max=100) String country) {
        HostedPaymentProvider.Contact contact() {
            return new HostedPaymentProvider.Contact(firstName,lastName,email,phone,address,city,country);
        }
        @Override public String toString() { return "CheckoutContact[REDACTED]"; }
    }
    public record CheckoutResponse(BillingDtos.PaymentAttempt attempt,String action,String method,Map<String,String> fields) {
        @Override public String toString() { return "CheckoutResponse[REDACTED]"; }
    }
}
