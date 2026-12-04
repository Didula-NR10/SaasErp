package com.saaserp.erp.platform.billing.infrastructure;
import static org.assertj.core.api.Assertions.*;
import java.time.*;import java.util.*;import org.junit.jupiter.api.Test;import tools.jackson.databind.ObjectMapper;
class HmacCoverageTest {
 Instant now=Instant.parse("2026-12-01T00:00:00Z");Clock clock=Clock.fixed(now,ZoneOffset.UTC);ObjectMapper json=new ObjectMapper();
 String key(){byte[] bytes=new byte[32];new java.security.SecureRandom().nextBytes(bytes);return Base64.getEncoder().encodeToString(bytes);}
 HmacPaymentEventAuthenticator auth(){return new HmacPaymentEventAuthenticator(key(),"test-key","TEST","test",clock,json);}
 Map<String,Object> payload(Instant time){var p=new HashMap<String,Object>();p.put("eventId","event-1");p.put("issuedAt",time.toString());p.put("providerOrderReference","order-1");p.put("providerTransactionReference","transaction-1");p.put("amount",new java.math.BigDecimal("12.30"));p.put("currency","LKR");p.put("state","SUCCEEDED");return p;}
 @Test void simulatorCannotRunInProductionOrWithMismatchedEnvironmentAndWeakKeys(){
  for(String runtime:List.of("production","staging"))assertThatIllegalStateException().isThrownBy(()->new HmacPaymentEventAuthenticator(key(),"test-key","TEST",runtime,clock,json));
  assertThatIllegalStateException().isThrownBy(()->new HmacPaymentEventAuthenticator(key(),"test-key","TEST","development",clock,json));
  assertThatIllegalStateException().isThrownBy(()->new HmacPaymentEventAuthenticator(key(),"!","TEST","test",clock,json));
  for(String invalid:List.of("?",Base64.getEncoder().encodeToString(new byte[16])))assertThatIllegalStateException().isThrownBy(()->new HmacPaymentEventAuthenticator(invalid,"test-key","TEST","test",clock,json));
  var development=new HmacPaymentEventAuthenticator(key(),"dev-key","DEVELOPMENT","development",clock,json);assertThat(development.environment()).isEqualTo("DEVELOPMENT");assertThat(development.keyId()).isEqualTo("dev-key");
 }
 @Test void validSignaturesDoNotBypassBusinessPayloadValidation()throws Exception{
  var a=auth();
  for(Object[] c:new Object[][]{{"eventId",null},{"eventId","!"},{"issuedAt",now.minusSeconds(1).toString()},{"providerOrderReference",null},{"providerOrderReference","!"},{"providerTransactionReference","!"},{"amount",null},{"amount",0},{"amount",-1},{"amount",new java.math.BigDecimal("1.001")},{"currency","USD"},{"state","UNKNOWN"},{"providerTransactionReference",null}}){var p=payload(now);p.put((String)c[0],c[1]);byte[] bytes=json.writeValueAsBytes(p);assertThatThrownBy(()->a.verify(bytes,"test-key",now,a.signForSimulator(bytes,now))).isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);}
  for(String state:List.of("PENDING","FAILED","CANCELLED","SUCCEEDED")){var p=payload(now);p.put("state",state);if(!state.equals("SUCCEEDED"))p.put("providerTransactionReference",null);byte[] b=json.writeValueAsBytes(p);assertThat(a.verify(b,"test-key",now,a.signForSimulator(b,now)).state()).isEqualTo(state);}
  byte[] malformed="{".getBytes(java.nio.charset.StandardCharsets.UTF_8);assertThatThrownBy(()->a.verify(malformed,"test-key",now,a.signForSimulator(malformed,now))).isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);
 }
 @Test void timestampWindowAndEnvelopeChecksRejectReplayAndSubstitution()throws Exception{
  var a=auth();byte[] b=json.writeValueAsBytes(payload(now));String signature=a.signForSimulator(b,now);
  for(byte[] invalid:Arrays.asList(null,new byte[0],new byte[16385]))assertThatThrownBy(()->a.verify(invalid,"test-key",now,signature)).isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);
  for(String id:Arrays.asList(null,"other-key"))assertThatThrownBy(()->a.verify(b,id,now,signature)).isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);
  for(String invalid:Arrays.asList(null,"short","G".repeat(64),"0".repeat(64)))assertThatThrownBy(()->a.verify(b,"test-key",now,invalid)).isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);
  assertThatThrownBy(()->a.verify(b,"test-key",null,signature)).isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);
  for(int seconds:new int[]{-301,-300,300,301}){Instant time=now.plusSeconds(seconds);byte[] raw=json.writeValueAsBytes(payload(time));String signed=a.signForSimulator(raw,time);if(Math.abs(seconds)>300)assertThatThrownBy(()->a.verify(raw,"test-key",time,signed)).isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);else assertThat(a.verify(raw,"test-key",time,signed).eventId()).isEqualTo("event-1");}
 }
}
