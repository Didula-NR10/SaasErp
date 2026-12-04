package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.PaymentReconciliationRepository;
import com.saaserp.erp.platform.billing.application.PaymentRetrieval;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import tools.jackson.databind.ObjectMapper;

/** Test-only loopback routing; production destinations/TLS/configuration remain unchanged. */
public final class PayHereMerchantHttpFixture implements AutoCloseable {
    private static final String APP="stage04d-synthetic-app",SECRET="stage04d-synthetic-secret";
    private static final String TOKEN="stage04d-synthetic-access-token";
    private final HttpServer server;
    private final ObjectMapper json=new ObjectMapper();
    private final AtomicInteger tokenCalls=new AtomicInteger(),searchCalls=new AtomicInteger();
    private final AtomicBoolean contractValid=new AtomicBoolean(true);
    private final MutableClock clock=new MutableClock();
    private final PaymentRetrieval provider;
    private volatile int searchStatus=200;
    private volatile byte[] searchBody;

    public PayHereMerchantHttpFixture(PaymentReconciliationRepository repository,String reference) throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        payments(List.of());
        server.createContext("/merchant/v1/",exchange->{
            boolean oauth=exchange.getRequestURI().getPath().equals("/merchant/v1/oauth/token");
            String authorization=exchange.getRequestHeaders().getFirst("Authorization");
            boolean valid;
            if(oauth) {
                tokenCalls.incrementAndGet();
                valid="POST".equals(exchange.getRequestMethod())
                    &&("Basic "+Base64.getEncoder().encodeToString((APP+":"+SECRET).getBytes(StandardCharsets.UTF_8))).equals(authorization)
                    &&"grant_type=client_credentials".equals(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            } else {
                searchCalls.incrementAndGet();
                valid="GET".equals(exchange.getRequestMethod())
                    &&exchange.getRequestURI().getPath().equals("/merchant/v1/payment/search")
                    &&("order_id="+reference).equals(exchange.getRequestURI().getRawQuery())
                    &&("Bearer "+TOKEN).equals(authorization);
            }
            if(!valid)contractValid.set(false);
            byte[] bytes=oauth?json.writeValueAsBytes(Map.of("access_token",TOKEN,"token_type","bearer","scope","SANDBOX","expires_in",60)):searchBody;
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(valid?(oauth?200:searchStatus):400,bytes.length);
            exchange.getResponseBody().write(bytes);exchange.close();
        });
        server.start();
        var http=new PayHereMerchantClient.JdkTransport();
        provider=new PayHereMerchantClient(new PayHereMerchantProperties(true,"1000000",APP,SECRET),repository,clock,
            (uri,method,authorization,body,max)->{
                if(!"https".equals(uri.getScheme()) || !"sandbox.payhere.lk".equals(uri.getHost()))
                    throw new IllegalStateException("Unexpected provider destination");
                URI loopback=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+uri.getRawPath()
                    +(uri.getRawQuery()==null?"":"?"+uri.getRawQuery()));
                return http.exchange(loopback,method,authorization,body,max);
            });
    }
    public PaymentRetrieval provider(){return provider;}
    public void payments(List<Map<String,Object>> records){searchStatus=200;searchBody=json.writeValueAsBytes(Map.of("status",1,"data",records));}
    public void httpStatus(int status){searchStatus=status;searchBody="{}".getBytes(StandardCharsets.UTF_8);}
    public void expireToken(){clock.now=clock.now.plusSeconds(56);}
    public int tokenCalls(){return tokenCalls.get();}
    public int searchCalls(){return searchCalls.get();}
    public boolean contractValid(){return contractValid.get();}
    public static Map<String,Object> payment(String reference,long id){
        return Map.of("payment_id",id,"order_id",reference,"amount",new java.math.BigDecimal("123.45"),
            "currency","LKR","status","RECEIVED","customer",Map.of("email","private-http@example.invalid"));
    }
    @Override public void close(){server.stop(0);}
    private static final class MutableClock extends Clock {
        private volatile Instant now=Instant.parse("2026-12-03T00:00:00Z");
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;} public Instant instant(){return now;}
    }
}
