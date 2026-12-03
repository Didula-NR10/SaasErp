package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.PaymentReconciliationRepository;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PayHereMerchantClientTest {
    private static final String REF="ph-"+UUID.randomUUID();
    private static final String TOKEN="synthetic-access-token";
    private final PaymentReconciliationRepository repository=mock(PaymentReconciliationRepository.class);
    private final MutableClock clock=new MutableClock();
    private final ArrayDeque<PayHereMerchantClient.Response> responses=new ArrayDeque<>();
    private final List<URI> uris=new ArrayList<>();
    private final List<String> headers=new ArrayList<>();
    private final PayHereMerchantProperties properties=new PayHereMerchantProperties(true,"1000000","synthetic-app-id","synthetic-app-secret");
    private PayHereMerchantClient client() {
        when(repository.acquireMerchantRequest("1000000")).thenReturn(true);
        return new PayHereMerchantClient(properties,repository,clock,(uri,method,auth,body,max)->{
            uris.add(uri);headers.add(auth);
            if(uri.equals(PayHereMerchantClient.TOKEN)) {
                assertThat(method).isEqualTo("POST");assertThat(body).isEqualTo("grant_type=client_credentials");
            } else {assertThat(method).isEqualTo("GET");assertThat(body).isNull();}
            return responses.remove();
        });
    }
    private void response(int code,String body){responses.add(new PayHereMerchantClient.Response(code,body.getBytes(StandardCharsets.UTF_8)));}
    private void token(){response(200,"{\"access_token\":\""+TOKEN+"\",\"token_type\":\"bearer\",\"scope\":\"SANDBOX\",\"expires_in\":60}");}
    private String transaction(String id,String state){return "{\"payment_id\":"+id+",\"order_id\":\""+REF+"\",\"amount\":123.45,\"currency\":\"LKR\",\"status\":\""+state+"\",\"customer\":{\"email\":\"private@example.invalid\"}}";}
    private String found(String records){return "{\"status\":1,\"data\":["+records+"]}";}

    @Test void oauthUsesClientCredentialsAndCachesUntilSafeExpiry() {
        var client=client();token();response(200,found(transaction("1001","RECEIVED")));response(200,found(transaction("1001","RECEIVED")));
        assertThat(client.retrieve(REF).outcome()).isEqualTo("FOUND");assertThat(client.retrieve(REF).transactions()).hasSize(1);
        assertThat(uris).containsExactly(PayHereMerchantClient.TOKEN,URI.create(PayHereMerchantClient.SEARCH+REF),URI.create(PayHereMerchantClient.SEARCH+REF));
        assertThat(new String(Base64.getDecoder().decode(headers.getFirst().substring(6)),StandardCharsets.UTF_8)).isEqualTo("synthetic-app-id:synthetic-app-secret");assertThat(headers.get(1)).isEqualTo("Bearer "+TOKEN);
        clock.now=clock.now.plusSeconds(56);token();response(200,found(transaction("1001","RECEIVED")));client.retrieve(REF);
        assertThat(uris.stream().filter(PayHereMerchantClient.TOKEN::equals).count()).isEqualTo(2);
        verify(repository,times(5)).acquireMerchantRequest("1000000");
    }
    @Test void invalidTokenIsEvictedWithoutImmediateAuthenticationRetry() {
        var client=client();token();response(401,"{}");assertThat(client.retrieve(REF).outcome()).isEqualTo("AUTHENTICATION");
        assertThat(uris).hasSize(2);token();response(200,found(transaction("1001","RECEIVED")));
        assertThat(client.retrieve(REF).outcome()).isEqualTo("FOUND");assertThat(uris).hasSize(4);
    }
    @Test void envelopeStatusesNeverBecomeDeclinedPaymentOrCapture() {
        var client=client();token();
        for(int status:new int[]{0,-1,-2,2}) {
            response(200,"{\"status\":"+status+",\"data\":null}");
            var result=client.retrieve(REF);assertThat(result.outcome()).isEqualTo(status==0?"PENDING":status==-1?"NOT_FOUND":status==-2?"AUTHENTICATION":"MALFORMED");
            assertThat(result.transactions()).isEmpty();
        }
    }
    @Test void allTransactionsAndDocumentedRefundStatusesAreRetainedWithoutCustomerData() {
        var client=client();token();
        String[] states={"RECEIVED","REFUND REQUESTED","REFUND PROCESSING","REFUNDED","CHARGEBACKED"};
        response(200,found(java.util.stream.IntStream.range(0,states.length).mapToObj(i->transaction("100"+i,states[i])).collect(java.util.stream.Collectors.joining(","))));
        var result=client.retrieve(REF);assertThat(result.transactions()).hasSize(5);
        assertThat(result.transactions()).extracting(t->t.status()).containsExactly(states);
        assertThat(result.toString()).doesNotContain("private@example.invalid",TOKEN);
    }
    @Test void malformedDuplicateAmbiguousAndUnboundedResponsesFailClosed() {
        String record=transaction("1001","RECEIVED");
        for(String body:List.of("{",found(record)+"{}",found(record).replace("\"status\":1","\"status\":1,\"status\":1"),
                found(record+","+record),found(record.replace("123.45","123.456")),found(record.replace("123.45","123.450000000000000001")),found(record.replace("RECEIVED","PENDING")),
                found(record).replace("\"status\":1","\"status\":4294967297"),"x".repeat(1_048_577))) {
            var client=client();token();response(200,body);
            assertThat(client.retrieve(REF).outcome()).isIn("MALFORMED","UNAVAILABLE");
        }
    }
    @Test void accountEnvironmentAndTokenLifetimeFailClosed() {
        for(String tokenJson:List.of(
            "{\"access_token\":\"synthetic-token\",\"scope\":\"LIVE\",\"token_type\":\"bearer\",\"expires_in\":60}",
            "{\"access_token\":\"synthetic-token\",\"scope\":\"SANDBOX\",\"token_type\":\"bearer\",\"expires_in\":0}")) {
            var client=client();response(200,tokenJson);assertThat(client.retrieve(REF).outcome()).isEqualTo("UNAVAILABLE");
        }
        assertThatThrownBy(()->new PayHereMerchantProperties(true,"bad","synthetic-app-id","synthetic-app-secret")).isInstanceOf(IllegalStateException.class);
        assertThat(properties.toString()).doesNotContain("synthetic-app-id","synthetic-app-secret");
    }
    @Test void rateLimitDenialConsumesNoNetworkAndProvider429RemainsUnresolved() {
        var client=client();when(repository.acquireMerchantRequest("1000000")).thenReturn(false);
        assertThat(client.retrieve(REF).outcome()).isEqualTo("RATE_LIMITED");assertThat(uris).isEmpty();
        when(repository.acquireMerchantRequest("1000000")).thenReturn(true);token();response(429,"{}");
        assertThat(client.retrieve(REF).outcome()).isEqualTo("RATE_LIMITED");
    }
    @Test void networkFailureAndRedirectNeverBecomeDefinitiveFailure() {
        var client=new PayHereMerchantClient(properties,repository,clock,(u,m,a,b,max)->{throw new java.net.http.HttpTimeoutException("synthetic");});
        when(repository.acquireMerchantRequest("1000000")).thenReturn(true);
        assertThat(client.retrieve(REF).outcome()).isEqualTo("UNAVAILABLE");
        var redirects=client();response(302,"{}");assertThat(redirects.retrieve(REF).outcome()).isEqualTo("UNAVAILABLE");
        assertThat(uris).hasSize(1);
        assertThatThrownBy(()->client.retrieve("browser-payment-id")).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void concurrentRequestsUseSingleFlightTokenRefresh() throws Exception {
        when(repository.acquireMerchantRequest("1000000")).thenReturn(true);
        var tokenCalls=new java.util.concurrent.atomic.AtomicInteger();
        var client=new PayHereMerchantClient(properties,repository,clock,(u,m,a,b,max)->{
            if(u.equals(PayHereMerchantClient.TOKEN)){tokenCalls.incrementAndGet();return new PayHereMerchantClient.Response(200,
                ("{\"access_token\":\""+TOKEN+"\",\"token_type\":\"bearer\",\"scope\":\"SANDBOX\",\"expires_in\":60}").getBytes(StandardCharsets.UTF_8));}
            return new PayHereMerchantClient.Response(200,found(transaction("1001","RECEIVED")).getBytes(StandardCharsets.UTF_8));
        });
        try(var workers=Executors.newFixedThreadPool(4)) {
            var results=workers.invokeAll(java.util.stream.IntStream.range(0,4).<Callable<String>>mapToObj(i->()->client.retrieve(REF).outcome()).toList());
            for(var result:results)assertThat(result.get(10,TimeUnit.SECONDS)).isEqualTo("FOUND");
        }
        assertThat(tokenCalls.get()).isOne();
    }
    @Test void realHttpTransportRefusesRedirectsAndCapsResponseBody() throws Exception {
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/redirect",exchange->{exchange.getResponseHeaders().add("Location","/secret");exchange.sendResponseHeaders(302,-1);exchange.close();});
        server.createContext("/large",exchange->{byte[] bytes=new byte[2048];exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();});
        server.start();
        try {
            var transport=new PayHereMerchantClient.JdkTransport();String base="http://127.0.0.1:"+server.getAddress().getPort();
            assertThat(transport.exchange(URI.create(base+"/redirect"),"GET","Bearer synthetic-token",null,1024).status()).isEqualTo(302);
            assertThatThrownBy(()->transport.exchange(URI.create(base+"/large"),"GET","Bearer synthetic-token",null,1024)).isInstanceOf(Exception.class);
        } finally {server.stop(0);}
    }
    @Test void merchantConfigurationRequiresMatchingSandboxFoundationAndIndependentCredentials() {
        var runner=new org.springframework.boot.test.context.runner.ApplicationContextRunner()
            .withUserConfiguration(PayHereFoundationConfiguration.class)
            .withBean(java.time.Clock.class,()->clock)
            .withBean(PaymentReconciliationRepository.class,()->repository)
            .withPropertyValues("app.billing.payhere.enabled=true","app.runtime.environment=test",
                "app.billing.payhere.merchant-id=1000000","app.billing.payhere.merchant-secret=synthetic-checkout-secret",
                "app.billing.payhere.retrieval.enabled=true","app.billing.payhere.retrieval.merchant-id=1000000",
                "app.billing.payhere.retrieval.app-id=synthetic-app-id","app.billing.payhere.retrieval.app-secret=synthetic-app-secret");
        runner.run(context->assertThat(context).hasSingleBean(PayHereMerchantClient.class));
        runner.withPropertyValues("app.billing.payhere.retrieval.merchant-id=1000001").run(context->assertThat(context).hasFailed());
        runner.withPropertyValues("app.billing.payhere.mode=LIVE").run(context->assertThat(context).hasFailed());
        runner.withPropertyValues("app.runtime.environment=production").run(context->assertThat(context).hasFailed());
        runner.withPropertyValues("app.billing.payhere.retrieval.app-secret=").run(context->assertThat(context).hasFailed());
    }
    private static final class MutableClock extends Clock {
        Instant now=Instant.parse("2026-12-03T00:00:00Z");
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;} public Instant instant(){return now;}
    }
}
