package com.saaserp.erp.platform.identity.infrastructure.session;

import java.util.*;
import java.time.Instant;
import java.security.SecureRandom;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import static org.assertj.core.api.Assertions.*;

class AuthenticatedSessionCodecTest {
    final byte[] key=random();
    final AuthenticatedSessionCodec codec=codec("current",Map.of("current",key));
    static AuthenticatedSessionCodec codec(String active,Map<String,byte[]> keys){
        return new AuthenticatedSessionCodec(active,keys,PlatformSessionContext.class,PlatformSessionContext::new);
    }
    static byte[] random(){byte[] k=new byte[32];new SecureRandom().nextBytes(k);return k;}
    Object round(Object value){return codec.decode("epoch","session","attribute",codec.encode("epoch","session","attribute",value));}
    @Test void closedScalarTypesRoundTrip(){
        for(Object v:List.of("茶",UUID.randomUUID(),42L,7,true,false))assertThat(round(v)).isEqualTo(v);
        assertThat(round(null)).isNull();
    }
    @Test void csrfRoundTripsExactly(){
        var token=(DefaultCsrfToken)round(new DefaultCsrfToken("X-CSRF-TOKEN","_csrf","token"));
        assertThat(token.getHeaderName()).isEqualTo("X-CSRF-TOKEN");assertThat(token.getParameterName()).isEqualTo("_csrf");assertThat(token.getToken()).isEqualTo("token");
    }
    @Test void companyAssuranceAndCurrentAuthorityIdentifiersRoundTrip(){
        for(String assurance:List.of("PASSWORD","TOTP","WEBAUTHN")) {
            var grant=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"a.test",1,2,3,Instant.now(),true,assurance);
            assertThat(round(grant)).isEqualTo(grant);
            context(grant,"COMPANY_SESSION");
            var auth=UsernamePasswordAuthenticationToken.authenticated(grant,null,List.of(new SimpleGrantedAuthority("COMPANY_SESSION")));
            auth.setDetails(grant.hostname());
            assertThat(((SecurityContextImpl)round(new SecurityContextImpl(auth))).getAuthentication().getDetails()).isEqualTo(grant.hostname());
            auth.setDetails("another.test");
            assertThatThrownBy(()->round(new SecurityContextImpl(auth))).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void platformPrincipalAndContextRoundTrip(){
        var principal=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"admin.hich.com");
        assertThat(round(principal)).isEqualTo(principal);context(principal,"PLATFORM_SESSION");
        assertThat(((SecurityContextImpl)round(new SecurityContextImpl())).getAuthentication()).isNull();
    }
    void context(Object principal,String authority){
        var auth=UsernamePasswordAuthenticationToken.authenticated(principal,null,List.of(new SimpleGrantedAuthority(authority)));
        auth.setDetails(new WebAuthenticationDetails("127.0.0.1",null));
        var restored=((SecurityContextImpl)round(new SecurityContextImpl(auth))).getAuthentication();
        assertThat(restored.getPrincipal()).isEqualTo(principal);assertThat(restored.getCredentials()).isNull();
        assertThat(restored.getAuthorities()).extracting(a->a.getAuthority()).containsExactly(authority);
        assertThat(restored.getDetails()).isEqualTo(auth.getDetails());
    }
    @Test void namespaceSessionAttributeAndVersionCannotBeSwapped(){
        byte[] encoded=codec.encode("epoch","session","attribute","value");
        for(String[] c:List.of(new String[]{"other","session","attribute"},new String[]{"epoch","other","attribute"},new String[]{"epoch","session","other"}))
            assertThatThrownBy(()->codec.decode(c[0],c[1],c[2],encoded)).isInstanceOf(IllegalArgumentException.class);
        encoded[0]=1;assertThatThrownBy(()->codec.decode("epoch","session","attribute",encoded)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void tagsTruncationPoisonAndOversizeFailClosed(){
        byte[] bytes=codec.encode("epoch","session","attribute","value");bytes[bytes.length-1]^=1;
        for(byte[] bad:List.of(bytes,new byte[]{(byte)0xac,(byte)0xed,0,5},new byte[0],new byte[20000]))
            assertThatThrownBy(()->codec.decode("epoch","session","attribute",bad)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->round("a".repeat(17000))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void rotationAcceptsRetainedKeyAndRejectsRevokedOrUnknownKey(){
        byte[] next=random();var rotated=codec("next",Map.of("next",next,"current",key));
        byte[] old=codec.encode("epoch","session","attribute","value");
        assertThat(rotated.decode("epoch","session","attribute",old)).isEqualTo("value");
        var revoked=codec("next",Map.of("next",next));
        assertThatThrownBy(()->revoked.decode("epoch","session","attribute",old)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->codec.decode("epoch","session","attribute",rotated.encode("epoch","session","attribute","value"))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void arbitraryObjectsCredentialsAndInventedAuthoritiesAreRejected(){
        for(Object value:List.of(new HashMap<>(),new java.util.Date(),new byte[1],new Object()))
            assertThatThrownBy(()->round(value)).isInstanceOf(IllegalArgumentException.class);
        for(var token:List.of(UsernamePasswordAuthenticationToken.unauthenticated("user","password"),
                UsernamePasswordAuthenticationToken.authenticated("user",null,List.of(new SimpleGrantedAuthority("ADMIN")))))
            assertThatThrownBy(()->round(new SecurityContextImpl(token))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void invalidKeyringsRejected(){
        assertThatThrownBy(()->codec("missing",Map.of("current",key))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->codec("current",Map.of("current",new byte[8]))).isInstanceOf(IllegalArgumentException.class);
    }
    byte[] authenticatedPayload(java.util.function.Consumer<java.io.DataOutputStream> payload) throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();var output=new java.io.DataOutputStream(bytes);
        output.writeByte(2);output.writeUTF("current");payload.accept(output);output.flush();
        var mac=javax.crypto.Mac.getInstance("HmacSHA256");mac.init(new javax.crypto.spec.SecretKeySpec(key,"HmacSHA256"));
        for(String context:List.of("hich.session.v2","epoch","session","attribute")){
            var value=context.getBytes(java.nio.charset.StandardCharsets.UTF_8);mac.update(java.nio.ByteBuffer.allocate(4).putInt(value.length).array());mac.update(value);
        }
        bytes.write(mac.doFinal(bytes.toByteArray()));return bytes.toByteArray();
    }
    static void put(java.io.DataOutputStream out,int... values){try{for(int value:values)out.writeByte(value);}catch(java.io.IOException failure){throw new AssertionError(failure);}}
    static void text(java.io.DataOutputStream out,String value){try{out.writeUTF(value);}catch(java.io.IOException failure){throw new AssertionError(failure);}}
    byte[] principalPayload(Object value)throws Exception{
        var encoded=codec.encode("epoch","session","attribute",value);var in=new java.io.DataInputStream(new java.io.ByteArrayInputStream(encoded,0,encoded.length-32));in.readByte();in.readUTF();return in.readAllBytes();
    }
    @Test void authenticatedMalformedPayloadsStillRejectInvalidTagsTruncationTrailingBytesAndDepth()throws Exception{
        for(int[] values:new int[][]{{99},{0,0},{9,1,4,0,0,0,1},{9,1,9,1,9,1,9,1,9,1,0},{1}}){
            var envelope=authenticatedPayload(out->put(out,values));
            assertThatThrownBy(()->codec.decode("epoch","session","attribute",envelope)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(()->codec.decode("epoch","session","attribute",null)).isInstanceOf(IllegalArgumentException.class);
        var valid=codec.encode("epoch","session","attribute","value");valid[1]=127;valid[2]=127;
        assertThatThrownBy(()->codec.decode("epoch","session","attribute",valid)).isInstanceOf(IllegalArgumentException.class);
        var invalidId=authenticatedPayload(out->put(out,0));invalidId[3]='!';
        assertThatThrownBy(()->codec.decode("epoch","session","attribute",invalidId)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void authenticatedContextsRejectWrongDetailsTypesAndHostnameBindings()throws Exception{
        var grant=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"a.test",1,1,1,Instant.now(),false,"PASSWORD");
        byte[] principal=principalPayload(grant);
        for(int mode:new int[]{1,2,3}){
            var envelope=authenticatedPayload(out->{put(out,9,1);try{out.write(principal);}catch(java.io.IOException failure){throw new AssertionError(failure);}
                if(mode==1)put(out,1,0,0);else if(mode==2){put(out,2);text(out,"other.test");}else put(out,127);});
            assertThatThrownBy(()->codec.decode("epoch","session","attribute",envelope)).isInstanceOf(IllegalArgumentException.class);
        }
        var invalidSession=authenticatedPayload(out->{put(out,9,1);try{out.write(principal);}catch(java.io.IOException failure){throw new AssertionError(failure);}put(out,1,1);text(out,"127.0.0.1");put(out,4,0,0,0,1);});
        assertThatThrownBy(()->codec.decode("epoch","session","attribute",invalidSession)).isInstanceOf(IllegalArgumentException.class);
        var platform=principalPayload(new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"b".repeat(64),"admin.hich.com"));
        var wrongDetails=authenticatedPayload(out->{put(out,9,1);try{out.write(platform);}catch(java.io.IOException failure){throw new AssertionError(failure);}put(out,2);text(out,"admin.hich.com");});
        assertThatThrownBy(()->codec.decode("epoch","session","attribute",wrongDetails)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void authenticatedPlatformPayloadMustReconstructTheExactTrustedType(){
        var principal=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"c".repeat(64),"admin.hich.com");
        var envelope=codec.encode("epoch","session","attribute",principal);
        var rejecting=new AuthenticatedSessionCodec("current",Map.of("current",key),PlatformSessionContext.class,(s,a,b,h)->null);
        assertThatThrownBy(()->rejecting.decode("epoch","session","attribute",envelope)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void contextEncoderRejectsCredentialBearingMultiAuthorityAndUnsupportedDetails(){
        var grant=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"a.test",1,1,1,Instant.now(),false,"PASSWORD");
        for(var auth:List.of(UsernamePasswordAuthenticationToken.authenticated(grant,"retained",List.of(new SimpleGrantedAuthority("COMPANY_SESSION"))),
            UsernamePasswordAuthenticationToken.authenticated(grant,null,List.of()),
            UsernamePasswordAuthenticationToken.authenticated(grant,null,List.of(new SimpleGrantedAuthority("COMPANY_SESSION"),new SimpleGrantedAuthority("ADMIN"))),
            UsernamePasswordAuthenticationToken.authenticated(grant,null,List.of(new SimpleGrantedAuthority("PLATFORM_SESSION"))),
            UsernamePasswordAuthenticationToken.authenticated(null,null,List.of(new SimpleGrantedAuthority("COMPANY_SESSION"))))){
            assertThatThrownBy(()->round(new SecurityContextImpl(auth))).isInstanceOf(IllegalArgumentException.class);
        }
        var auth=UsernamePasswordAuthenticationToken.authenticated(grant,null,List.of(new SimpleGrantedAuthority("COMPANY_SESSION")));
        auth.setDetails(new Object());assertThatThrownBy(()->round(new SecurityContextImpl(auth))).isInstanceOf(IllegalArgumentException.class);
        auth.setDetails(null);assertThat(((SecurityContextImpl)round(new SecurityContextImpl(auth))).getAuthentication().getDetails()).isNull();
        assertThatThrownBy(()->codec(null,Map.of("current",key))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->codec("!",Map.of("!",key))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->codec("current",Map.of("current",key,"!",random()))).isInstanceOf(IllegalArgumentException.class);
    }

}
