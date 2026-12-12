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
}
