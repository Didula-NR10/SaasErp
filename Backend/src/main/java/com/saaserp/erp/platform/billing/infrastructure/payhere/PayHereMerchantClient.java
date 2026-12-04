package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.PaymentReconciliationRepository;
import com.saaserp.erp.platform.billing.application.PaymentRetrieval;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;

/** Fixed HTTPS destinations, no redirect/proxy override, bounded body and total request duration. */
public final class PayHereMerchantClient implements PaymentRetrieval {
    static final URI TOKEN=URI.create("https://sandbox.payhere.lk/merchant/v1/oauth/token");
    static final String SEARCH="https://sandbox.payhere.lk/merchant/v1/payment/search?order_id=";
    private final PayHereMerchantProperties properties;
    private final PaymentReconciliationRepository repository;
    private final Clock clock;
    private final Transport transport;
    private final ObjectMapper json=tools.jackson.databind.json.JsonMapper.builder(JsonFactory.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
        .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(tools.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private Token cachedToken;
    public PayHereMerchantClient(PayHereMerchantProperties properties, PaymentReconciliationRepository repository,Clock clock) {
        this(properties,repository,clock,new JdkTransport());
    }
    PayHereMerchantClient(PayHereMerchantProperties properties,PaymentReconciliationRepository repository,Clock clock,Transport transport) {
        this.properties=properties;this.repository=repository;this.clock=clock;this.transport=transport;
    }
    @Override public String merchantId() { return properties.merchantId(); }
    @Override public Result retrieve(String reference) {
        if(reference==null || !reference.matches("ph-[a-f0-9-]{36}")) throw new IllegalArgumentException("Invalid retrieval reference");
        try {
            String access=accessToken();
            Response response=request(URI.create(SEARCH+reference),"GET","Bearer "+access,null,1_048_576);
            if(response.status()==401 || response.status()==403) { invalidate(access); return result("AUTHENTICATION",List.of()); }
            if(response.status()==429) return result("RATE_LIMITED",List.of());
            if(response.status()!=200) return result("UNAVAILABLE",List.of());
            JsonNode root=parse(response.body());
            if(root.has("error")) { invalidate(access); return result("AUTHENTICATION",List.of()); }
            if(!root.path("status").isIntegralNumber() || !root.path("status").canConvertToInt()) return result("MALFORMED",List.of());
            int status=root.path("status").intValue();
            // Envelope codes are not transaction codes; -2 can mean API authentication error.
            if(status!=1) return result(status==0?"PENDING":status==-1?"NOT_FOUND":status==-2?"AUTHENTICATION":"MALFORMED",List.of());
            JsonNode data=root.path("data");
            if(!data.isArray() || data.size()>50) return result("MALFORMED",List.of());
            List<Transaction> records=new ArrayList<>();Set<String> identities=new HashSet<>();
            for(JsonNode item:data) {
                String id=textOrInteger(item.path("payment_id"));
                String order=text(item,"order_id"),currency=text(item,"currency"),state=text(item,"status");
                if(!id.matches("[0-9]{1,32}") || !identities.add(id)
                    || !order.matches("[A-Za-z0-9._:-]{1,128}") || !currency.matches("[A-Z]{3}")
                    || !Set.of("RECEIVED","REFUND REQUESTED","REFUND PROCESSING","REFUNDED","CHARGEBACKED").contains(state)
                    || !item.path("amount").isNumber()) return result("MALFORMED",List.of());
                var amount=item.path("amount").decimalValue();
                if(amount.signum()<=0 || amount.compareTo(new java.math.BigDecimal("9999999999.99"))>0
                    || amount.stripTrailingZeros().scale()>2) return result("MALFORMED",List.of());
                records.add(new Transaction(id,order,amount.setScale(2),currency,state));
            }
            return result(records.isEmpty()?"NOT_FOUND":"FOUND",records);
        } catch(Limited limited) { return result("RATE_LIMITED",List.of()); }
        catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); return result("UNAVAILABLE",List.of()); }
        catch(Exception unavailable) { return result("UNAVAILABLE",List.of()); }
    }
    /** Controlled transport verification only. Real network refunds remain blocked. */
    com.saaserp.erp.platform.billing.application.PaymentRefund.Result refundSandbox(
            com.saaserp.erp.platform.billing.application.PaymentRefund.Command command) {
        if(transport instanceof JdkTransport) return new com.saaserp.erp.platform.billing.application.PaymentRefund.Result("BLOCKED",null);
        if(command==null || !merchantId().equals(command.merchantId()) || command.paymentReference()==null || !command.paymentReference().matches("[0-9]{1,32}")
            || command.amount()==null || command.amount().signum()<=0 || command.amount().stripTrailingZeros().scale()>2 || !"LKR".equals(command.currency()))
            throw new IllegalArgumentException("Invalid refund identity");
        try {
            String access=accessToken();
            String body=json.writeValueAsString(Map.of("payment_id",command.paymentReference(),"description","Approved full refund"));
            Response response=request(URI.create("https://sandbox.payhere.lk/merchant/v1/payment/refund"),"POST","Bearer "+access,body,16384);
            if(response.status()==401||response.status()==403)invalidate(access);
            if(response.status()!=200)return refundUnknown();
            JsonNode root=parse(response.body());
            if(root.has("error")){invalidate(access);return refundUnknown();}
            if(!root.path("status").isIntegralNumber()||!root.path("status").canConvertToInt()||root.path("status").intValue()!=1)return refundUnknown();
            String reference=textOrInteger(root.path("data"));
            if(!reference.matches("[0-9]{1,32}"))return refundUnknown();
            return new com.saaserp.erp.platform.billing.application.PaymentRefund.Result("SUCCEEDED",reference);
        } catch(InterruptedException interrupted){Thread.currentThread().interrupt();return refundUnknown();}
        catch(Exception uncertain){return refundUnknown();}
    }
    private static com.saaserp.erp.platform.billing.application.PaymentRefund.Result refundUnknown(){
        return new com.saaserp.erp.platform.billing.application.PaymentRefund.Result("UNKNOWN",null);
    }
    private synchronized String accessToken() throws Exception {
        if(cachedToken!=null && clock.instant().isBefore(cachedToken.expiry())) return cachedToken.value();
        String basic=Base64.getEncoder().encodeToString((properties.appId()+":"+properties.appSecret()).getBytes(StandardCharsets.UTF_8));
        Instant issuedBefore=clock.instant();
        Response response=request(TOKEN,"POST","Basic "+basic,"grant_type=client_credentials",16_384);
        if(response.status()==429) throw new Limited();
        if(response.status()!=200) throw new IllegalStateException("Merchant authentication unavailable");
        JsonNode root=parse(response.body());
        if(!"bearer".equalsIgnoreCase(text(root,"token_type")) || !"SANDBOX".equals(text(root,"scope"))
            || !root.path("expires_in").isIntegralNumber() || !root.path("expires_in").canConvertToInt()) throw new IllegalStateException("Invalid token response");
        int seconds=root.path("expires_in").intValue();String value=text(root,"access_token");
        if(seconds<=5 || seconds>3600 || !value.matches("[A-Za-z0-9._~-]{8,2048}")) throw new IllegalStateException("Invalid token response");
        Instant expiry=issuedBefore.plusSeconds(seconds-5);
        if(!clock.instant().isBefore(expiry)) throw new IllegalStateException("Expired token response");
        cachedToken=new Token(value,expiry);return value;
    }
    private synchronized void invalidate(String value) { if(cachedToken!=null && cachedToken.value().equals(value))cachedToken=null; }
    private Response request(URI uri,String method,String auth,String body,int max) throws Exception {
        if(!repository.acquireMerchantRequest(merchantId())) throw new Limited();
        Response result=transport.exchange(uri,method,auth,body,max);
        if(result.body()==null || result.body().length>max) throw new IllegalStateException("Invalid merchant response");
        return result;
    }
    private JsonNode parse(byte[] body) { return json.readTree(body); }
    private static String text(JsonNode node,String field) {
        if(!node.path(field).isString()) throw new IllegalArgumentException("Invalid merchant field");
        return node.path(field).stringValue();
    }
    private static String textOrInteger(JsonNode node) {
        if(node.isIntegralNumber()) return node.bigIntegerValue().toString();
        if(node.isString()) return node.stringValue();
        throw new IllegalArgumentException("Invalid transaction identity");
    }
    private Result result(String outcome,List<Transaction> records) { return new Result(merchantId(),"SANDBOX",outcome,records); }
    @Override public String toString() { return "PayHereMerchantClient[REDACTED]"; }
    private record Token(String value,Instant expiry) { @Override public String toString(){ return "MerchantToken[REDACTED]"; } }
    record Response(int status,byte[] body) {
        Response { body=body==null?null:body.clone(); }
        @Override public byte[] body(){ return body==null?null:body.clone(); }
        @Override public boolean equals(Object other){ return other instanceof Response response&&status==response.status&&java.util.Arrays.equals(body,response.body); }
        @Override public int hashCode(){ return 31*Integer.hashCode(status)+java.util.Arrays.hashCode(body); }
        @Override public String toString(){ return "MerchantResponse[REDACTED]"; }
    }
    interface Transport { Response exchange(URI uri,String method,String authorization,String body,int max) throws Exception; }
    private static final class Limited extends RuntimeException { }
    static final class JdkTransport implements Transport {
        private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
        @Override public Response exchange(URI uri,String method,String authorization,String body,int max) throws Exception {
            var builder=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).header("Authorization",authorization)
                .header("Accept","application/json");
            if("POST".equals(method)) builder.header("Content-Type",uri.equals(TOKEN)?"application/x-www-form-urlencoded":"application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
            else builder.header("Content-Type","application/json").GET();
            var future=client.sendAsync(builder.build(),info->new BoundedBody(max));
            try { var response=future.get(6,TimeUnit.SECONDS);return new Response(response.statusCode(),response.body()); }
            catch(Exception failed) { future.cancel(true);throw failed; }
        }
    }
    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate=HttpResponse.BodySubscribers.ofByteArray();
        private final int max;private long received;private Flow.Subscription subscription;
        BoundedBody(int max){this.max=max;}
        public CompletionStage<byte[]> getBody(){return delegate.getBody();}
        public void onSubscribe(Flow.Subscription subscription){this.subscription=subscription;delegate.onSubscribe(subscription);}
        public void onNext(List<ByteBuffer> buffers){
            for(var buffer:buffers) received+=buffer.remaining();
            if(received>max){subscription.cancel();delegate.onError(new IllegalStateException("Merchant response too large"));}
            else delegate.onNext(buffers);
        }
        public void onError(Throwable error){delegate.onError(new IllegalStateException("Merchant request unavailable"));}
        public void onComplete(){delegate.onComplete();}
    }
}
