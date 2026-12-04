package com.saaserp.erp.platform.billing.api;

import com.saaserp.erp.platform.billing.application.BillingRepository;
import com.saaserp.erp.platform.billing.application.BillingService;
import com.saaserp.erp.platform.billing.application.BillingPaymentService;
import com.saaserp.erp.platform.billing.domain.BillingOrder;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {
    private final BillingService billing;
    private final BillingPaymentService payments;

    public BillingController(BillingService billing, BillingPaymentService payments) {
        this.billing = billing;
        this.payments = payments;
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public BillingDtos.Order create(
            @AuthenticationPrincipal SessionGrant grant,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody BillingDtos.CreateOrderRequest request) {
        return BillingDtos.Order.from(billing.createOrder(
            grant, request.companyId(), request.planVersionId(), idempotencyKey));
    }

    @GetMapping("/orders/{orderId}")
    public BillingDtos.Order get(
            @AuthenticationPrincipal SessionGrant grant,
            @PathVariable UUID orderId) {
        return BillingDtos.Order.from(billing.getOrder(grant, grant.companyId(), orderId));
    }

    @GetMapping("/companies/{companyId}/orders")
    public BillingDtos.Page<BillingDtos.Order> list(
            @AuthenticationPrincipal SessionGrant grant,
            @PathVariable UUID companyId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        BillingRepository.Page<BillingOrder> result =
            billing.listOrders(grant, companyId, page, size);
        return new BillingDtos.Page<>(
            result.items().stream().map(BillingDtos.Order::from).toList(),
            result.page(), result.size(), result.totalElements());
    }

    @PostMapping("/orders/{orderId}/cancel")
    public BillingDtos.Order cancel(
            @AuthenticationPrincipal SessionGrant grant,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @PathVariable UUID orderId,
            @Valid @RequestBody BillingDtos.CancelOrderRequest request) {
        return BillingDtos.Order.from(billing.cancelOrder(
            grant, grant.companyId(), orderId, request.expectedVersion(), idempotencyKey));
    }

    @PostMapping("/orders/{orderId}/payment-attempts")
    @ResponseStatus(HttpStatus.CREATED)
    public BillingDtos.PaymentAttempt initiatePayment(
            @AuthenticationPrincipal SessionGrant grant,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @PathVariable UUID orderId) {
        return BillingDtos.PaymentAttempt.from(payments.initiate(
            grant, grant.companyId(), orderId, idempotencyKey));
    }

    @GetMapping("/orders/{orderId}/payment-attempts/{attemptId}")
    public BillingDtos.PaymentAttempt getPaymentAttempt(
            @AuthenticationPrincipal SessionGrant grant,
            @PathVariable UUID orderId,
            @PathVariable UUID attemptId) {
        return BillingDtos.PaymentAttempt.from(
            payments.getAttempt(grant, grant.companyId(), orderId, attemptId));
    }
}
