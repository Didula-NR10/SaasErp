package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.ByteBuffer;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding.Purpose;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import static org.junit.jupiter.api.Assertions.*;

class TenantCredentialCipherTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    static final class Keys implements CredentialKeys {
        final Map<String,SecretKey> material = new ConcurrentHashMap<>();
        final AtomicLong counter = new AtomicLong();
        final String database; final Purpose purpose; volatile String active="v1";
        Keys(String database,Purpose purpose) throws Exception {this.database=database;this.purpose=purpose;rotate("v1");}
        void rotate(String version) throws Exception {var generator=KeyGenerator.getInstance("AES");generator.init(256);material.put(version,generator.generateKey());active=version;}
        public String database(){return database;} public Purpose purpose(){return purpose;}
        public String activeVersion(){return active;}
        public SecretKey resolve(String version){var key=material.get(version);if(key==null)throw new IllegalStateException("Key unavailable");return key;}
        public byte[] reserveNonce(String version){return ByteBuffer.allocate(12).putInt(0).putLong(counter.incrementAndGet()).array();}
    }
    private CredentialBinding binding(Purpose purpose,long generation,Instant expiry){return new CredentialBinding(new TenantId(UUID.randomUUID()),"hich_erp_test",purpose,generation,expiry);}
    private static void rejected(Runnable action){var failure=assertThrows(IllegalStateException.class,action::run);assertTrue("Tenant credential unavailable".equals(failure.getMessage()),"Failure must be sanitized");assertNull(failure.getCause());}

    @Test void issuedCredentialIs256BitsScramCompatibleAndRoundTrips() throws Exception {
        var keys=new Keys("hich_erp_test",Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,clock);
        var b=binding(Purpose.RUNTIME,1,NOW.plusSeconds(60));
        var issued=new TenantCredentialIssuer(cipher).issue(b);
        try(var clear=cipher.open(issued.envelope(),b)){
            char[] value=clear.copy();try{assertEquals(43,value.length);assertTrue(new String(value).matches("[A-Za-z0-9_-]{43}"));}finally{Arrays.fill(value,'\0');}
        }
        assertTrue(issued.verifierForDatabase().startsWith("SCRAM-SHA-256$4096:"),"Supported driver SCRAM expected");
        assertEquals("IssuedCredential[REDACTED]",issued.toString());
        assertEquals("EncryptedCredential[REDACTED]",issued.envelope().toString());
    }
    @Test void cipherRejectsCiphertextNonceAndTagChanges() throws Exception {
        var cipher=new TenantCredentialCipher(new Keys("hich_erp_test",Purpose.RUNTIME),clock);
        var b=binding(Purpose.RUNTIME,1,NOW.plusSeconds(60));var e=new TenantCredentialIssuer(cipher).issue(b).envelope();
        byte[] changed=e.ciphertext();changed[0]^=1;rejected(()->cipher.open(new EncryptedCredential(b,e.keyVersion(),e.nonce(),changed),b));
        byte[] tag=e.ciphertext();tag[tag.length-1]^=1;rejected(()->cipher.open(new EncryptedCredential(b,e.keyVersion(),e.nonce(),tag),b));
        byte[] nonce=e.nonce();nonce[0]^=1;rejected(()->cipher.open(new EncryptedCredential(b,e.keyVersion(),nonce,e.ciphertext()),b));
    }
    @Test void authenticatedBindingPreventsTenantDatabasePurposeGenerationAndExpirySubstitution() throws Exception {
        var cipher=new TenantCredentialCipher(new Keys("hich_erp_test",Purpose.RUNTIME),clock);
        var b=binding(Purpose.RUNTIME,1,NOW.plusSeconds(60));var e=new TenantCredentialIssuer(cipher).issue(b).envelope();
        for(var changed:List.of(new CredentialBinding(new TenantId(UUID.randomUUID()),b.database(),b.purpose(),b.generation(),b.expiresAt()),new CredentialBinding(b.tenant(),"hich_erp",b.purpose(),b.generation(),b.expiresAt()),new CredentialBinding(b.tenant(),b.database(),Purpose.MIGRATION,b.generation(),b.expiresAt()),new CredentialBinding(b.tenant(),b.database(),b.purpose(),2,b.expiresAt()),new CredentialBinding(b.tenant(),b.database(),b.purpose(),b.generation(),b.expiresAt().plusSeconds(1)))){
            rejected(()->cipher.open(e,changed));
            rejected(()->cipher.open(new EncryptedCredential(changed,e.keyVersion(),e.nonce(),e.ciphertext()),changed));
        }
    }
    @Test void keyRotationKeepsExplicitLiveVersionsAndRevocationRejectsOldKeys() throws Exception {
        var keys=new Keys("hich_erp_test",Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,clock);var b=binding(Purpose.RUNTIME,1,NOW.plusSeconds(60));
        var old=new TenantCredentialIssuer(cipher).issue(b).envelope();keys.rotate("v2");var fresh=new TenantCredentialIssuer(cipher).issue(b).envelope();
        assertEquals("v2",fresh.keyVersion());try(var ignored=cipher.open(old,b)){}keys.material.remove("v1");rejected(()->cipher.open(old,b));
        try(var ignored=cipher.open(fresh,b)){}rejected(()->cipher.open(new EncryptedCredential(b,"unknown",old.nonce(),old.ciphertext()),b));
    }
    @Test void expiredAndWrongPurposeKeysFailClosed() throws Exception {
        var runtime=new TenantCredentialCipher(new Keys("hich_erp_test",Purpose.RUNTIME),clock);
        var migration=new TenantCredentialCipher(new Keys("hich_erp_test",Purpose.MIGRATION),clock);
        var b=binding(Purpose.MIGRATION,1,NOW.plusSeconds(60));var encrypted=new TenantCredentialIssuer(migration).issue(b).envelope();
        rejected(()->runtime.open(encrypted,b));rejected(()->runtime.open(null,b));
        var expired=binding(Purpose.RUNTIME,1,NOW);try(var clear=new CredentialSecret(new char[]{'x'})){rejected(()->runtime.seal(expired,clear));}
    }
    @Test void concurrentEncryptionReservesDistinctNoncesAndDefendsEnvelopeArrays() throws Exception {
        var keys=new Keys("hich_erp_test",Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,clock);var b=binding(Purpose.RUNTIME,1,NOW.plusSeconds(60));
        Set<String> nonces=ConcurrentHashMap.newKeySet();try(var executor=Executors.newFixedThreadPool(8)){
            List<Callable<Void>> work=new ArrayList<>();for(int i=0;i<100;i++)work.add(()->{try(var clear=new CredentialSecret(new char[]{'x'})){var e=cipher.seal(b,clear);assertTrue(nonces.add(Base64.getEncoder().encodeToString(e.nonce())));byte[] copy=e.nonce();copy[0]^=1;try(var ignored=cipher.open(e,b)){}return null;}});
            for(var future:executor.invokeAll(work))future.get();
        }assertEquals(100,nonces.size());
    }
    @Test void secretCopiesAndDiagnosticsDoNotDiscloseAndCloseWipesAccess() {
        char[] supplied={'x','y'};var secret=new CredentialSecret(supplied);supplied[0]='z';char[] copy=secret.copy();assertTrue(copy[0]=='x');Arrays.fill(copy,'\0');assertEquals("CredentialSecret[REDACTED]",secret.toString());secret.close();secret.close();assertThrows(IllegalStateException.class,secret::copy);
    }
    @Test void namesRetainFullUuidEnvironmentPurposeAndMaximumGeneration() {
        var tenant=TenantId.parse("abcdefab-cdef-abcd-efab-cdefabcdefab");
        var b=new CredentialBinding(tenant,"hich_erp_test",Purpose.RUNTIME,Long.MAX_VALUE,NOW.plusSeconds(60));
        assertEquals(62,b.login().length());assertEquals("hich_t_r_abcdefabcdefabcdefabcdefabcdefab_g9223372036854775807",b.login());
        assertTrue(new CredentialBinding(tenant,"hich_erp",Purpose.MIGRATION,1,NOW.plusSeconds(60)).login().startsWith("hich_d_m_"));
        assertThrows(IllegalArgumentException.class,()->new CredentialBinding(tenant,"other",Purpose.RUNTIME,1,NOW));assertThrows(IllegalArgumentException.class,()->new CredentialBinding(tenant,"hich_erp",Purpose.RUNTIME,0,NOW));
    }
}
