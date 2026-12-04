package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PayHereRefundProviderTest {
    final PaymentReconciliationRepository repository=mock(PaymentReconciliationRepository.class);
    final PayHereMerchantProperties properties=new PayHereMerchantProperties(true,"1000000","synthetic-app-id","synthetic-app-secret");
    final PaymentRefund.Command command=new PaymentRefund.Command("1000000","10001",new BigDecimal("100.00"),"LKR");
    @Test void productionConstructionAndRealTransportCannotExecuteEvenInSandbox() {
        var provider=new PayHereRefundProvider();assertThat(provider.executionEnabled()).isFalse();
        assertThat(provider.refund(command).outcome()).isEqualTo("BLOCKED");
        assertThat(new PayHereMerchantClient(properties,repository,Clock.systemUTC()).refundSandbox(command).outcome()).isEqualTo("BLOCKED");
        verifyNoInteractions(repository);
    }
    @Test void controlledFullRefundReusesOAuthBudgetAndIgnoresMessagesAndCustomerData() {
        when(repository.acquireMerchantRequest("1000000")).thenReturn(true);
        List<String> requests=new ArrayList<>();
        var client=new PayHereMerchantClient(properties,repository,Clock.systemUTC(),(uri,method,auth,body,max)->{
            requests.add(body);assertThat(method).isEqualTo("POST");
            return response(uri.equals(PayHereMerchantClient.TOKEN)?token():"{\"status\":1,\"data\":61001,\"msg\":\"private customer message\"}");
        });
        var provider=new PayHereRefundProvider(client);assertThat(provider.refund(command)).isEqualTo(new PaymentRefund.Result("SUCCEEDED","61001"));
        assertThat(provider.refund(command).outcome()).isEqualTo("SUCCEEDED");
        assertThat(requests).hasSize(3);assertThat(requests.get(1)).contains("\"payment_id\":\"10001\"").doesNotContain("amount","authorization_token","customer");
        verify(repository,times(3)).acquireMerchantRequest("1000000");
    }
    @Test void malformedAuthenticationAndFailureResponsesRemainUnknownWithoutRetry() {
        for(String body:List.of("{","{}","{\"status\":1,\"status\":1,\"data\":10001}","{\"status\":1,\"data\":null}","{\"status\":-1,\"data\":null}","{\"status\":1,\"data\":61001}{}")) {
            when(repository.acquireMerchantRequest("1000000")).thenReturn(true);int[] calls={0};
            var client=new PayHereMerchantClient(properties,repository,Clock.systemUTC(),(uri,method,auth,payload,max)->{calls[0]++;return response(uri.equals(PayHereMerchantClient.TOKEN)?token():body);});
            assertThat(new PayHereRefundProvider(client).refund(command).outcome()).isEqualTo("UNKNOWN");assertThat(calls[0]).isEqualTo(2);
        }
    }
    @Test void rateLimitAndMerchantMismatchPreventRefundNetworkCalls() {
        when(repository.acquireMerchantRequest("1000000")).thenReturn(false);
        var client=new PayHereMerchantClient(properties,repository,Clock.systemUTC(),(uri,method,auth,body,max)->{throw new AssertionError("No network allowed");});
        assertThat(new PayHereRefundProvider(client).refund(command).outcome()).isEqualTo("UNKNOWN");
        assertThatThrownBy(()->new PayHereRefundProvider(client).refund(new PaymentRefund.Command("2000000","10001",new BigDecimal("100.00"),"LKR"))).isInstanceOf(IllegalArgumentException.class);
    }
    static String token(){return "{\"access_token\":\"synthetic-access-token\",\"token_type\":\"bearer\",\"scope\":\"SANDBOX\",\"expires_in\":60}";}
    static PayHereMerchantClient.Response response(String body){return new PayHereMerchantClient.Response(200,body.getBytes(StandardCharsets.UTF_8));}
}
