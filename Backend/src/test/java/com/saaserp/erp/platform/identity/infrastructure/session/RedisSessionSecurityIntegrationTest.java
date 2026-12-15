package com.saaserp.erp.platform.identity.infrastructure.session;

import com.saaserp.erp.config.RedisSecurityConfig;
import com.saaserp.erp.platform.identity.infrastructure.AtomicRedisSessionRepository;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import static org.assertj.core.api.Assertions.*;

@SpringJUnitConfig(RedisSecurityConfig.class)
@TestPropertySource(properties={"spring.data.redis.host=${REDIS_HOST}","app.redis.runtime-directory=${REDIS_RUNTIME_DIRECTORY}",
    "app.redis.ca-file=${REDIS_CA_FILE}","app.security.session-keyring-file=${SESSION_KEYRING_FILE}"})
class RedisSessionSecurityIntegrationTest {
    @Autowired RedisTemplate<String,Object> redis;
    @Autowired AuthenticatedSessionCodec codec;
    final String ns="hich:test:secure:"+UUID.randomUUID()+":v2:integrationepoch";
    final Set<String> owned=ConcurrentHashMap.newKeySet();
    AtomicRedisSessionRepository repository;
    @BeforeEach void initialize(){repository=new AtomicRedisSessionRepository(redis,ns,codec,()->true);}
    String key(String id){return ns+":sessions:"+id;}
    AtomicRedisSessionRepository.RedisSession create(){var s=repository.createSession();owned.add(key(s.getId()));return s;}
    @AfterEach void cleanup(){owned.forEach(redis::delete);}
    @Test void identityRotationRebindsEveryAttributeAndRetiresOldIdentifier(){
        var s=create();s.setAttribute("first","one");s.setAttribute("second",UUID.randomUUID());
        String old=s.getId();byte[] before=(byte[])redis.opsForHash().get(key(old),"sessionAttr:first");
        String next=s.changeSessionId();owned.add(key(next));
        assertThat(repository.findById(old)).isNull();assertThat(repository.findById(next).<String>getAttribute("first")).isEqualTo("one");
        assertThat((byte[])redis.opsForHash().get(key(next),"sessionAttr:first")).isNotEqualTo(before);
    }
    @Test void concurrentDeltasSurviveAndStaleWritesCannotResurrectRetiredId() throws Exception {
        var s=create();var a=repository.findById(s.getId());var b=repository.findById(s.getId());
        var barrier=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var x=pool.submit(()->{barrier.await();a.setAttribute("a","A");return null;});
            var y=pool.submit(()->{barrier.await();b.setAttribute("b","B");return null;});
            x.get(10,TimeUnit.SECONDS);y.get(10,TimeUnit.SECONDS);
        }
        String old=s.getId(),next=s.changeSessionId();owned.add(key(next));
        a.setAttribute("late","forbidden");
        var found=repository.findById(next);assertThat(found.<String>getAttribute("a")).isEqualTo("A");
        assertThat(found.<String>getAttribute("b")).isEqualTo("B");assertThat(found.<String>getAttribute("late")).isNull();
        assertThat(repository.findById(old)).isNull();
    }
    @Test void rotationRacingAttributeSavePreservesEveryAcknowledgedDelta() throws Exception {
        for(int iteration=0;iteration<12;iteration++) {
            var original=create();var writer=repository.findById(original.getId());
            var barrier=new CyclicBarrier(2);
            try(var pool=Executors.newFixedThreadPool(2)) {
                var rotation=pool.submit(()->{barrier.await();return original.changeSessionId();});
                var write=pool.submit(()->{barrier.await();writer.setAttribute("concurrent","value");return null;});
                String next=rotation.get(10,TimeUnit.SECONDS);owned.add(key(next));write.get(10,TimeUnit.SECONDS);
                assertThat(repository.findById(writer.getId())).isNull();
                // If the writer lost to RENAME it is stale; if acknowledged before RENAME its delta survives.
                assertThat(repository.findById(next)).isNotNull();
                Object persisted=repository.findById(next).getAttribute("concurrent");
                if (Boolean.FALSE.equals(org.springframework.test.util.ReflectionTestUtils.getField(writer,"stale")))
                    assertThat(persisted).isEqualTo("value");
                else assertThat(persisted).isNull();
                repository.deleteById(next);
                original.setAttribute("post_logout","forbidden");
                writer.setAttribute("post_logout","forbidden");
                assertThat(repository.findById(next)).isNull();
            }
        }
    }
    @Test void logoutDeletionCannotBeUndoneByAnInFlightSave(){
        var s=create();var stale=repository.findById(s.getId());repository.deleteById(s.getId());
        stale.setAttribute("late","value");assertThat(repository.findById(s.getId())).isNull();
        assertThatThrownBy(stale::changeSessionId).isInstanceOf(IllegalStateException.class);
    }
    @Test void removalDoesNotLeaveNullOrOldAttributes(){
        var s=create();s.setAttribute("remove","value");s.removeAttribute("remove");s.changeSessionId();owned.add(key(s.getId()));
        assertThat(repository.findById(s.getId()).getAttributeNames()).doesNotContain("remove");
    }
    @Test void swappedPayloadsAndPoisonedJavaBytesAreRejected(){
        var a=create();var b=create();a.setAttribute("value","one");
        Object blob=redis.opsForHash().get(key(a.getId()),"sessionAttr:value");
        redis.opsForHash().put(key(b.getId()),"sessionAttr:value",blob);
        assertThatThrownBy(()->repository.findById(b.getId())).isInstanceOf(IllegalArgumentException.class);
        redis.opsForHash().put(key(a.getId()),"sessionAttr:value",new byte[]{(byte)0xac,(byte)0xed,0,5});
        assertThatThrownBy(()->repository.findById(a.getId())).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void unsupportedTypesAndWholeSessionOverflowLeavePersistedStateUnchanged(){
        var original=create();assertThatThrownBy(()->original.setAttribute("unsupported",new java.util.Date())).isInstanceOf(IllegalArgumentException.class);
        assertThat(repository.findById(original.getId()).getAttributeNames()).isEmpty();
        var s=repository.findById(original.getId());
        for(int i=0;i<8;i++)s.setAttribute("large"+i,"x".repeat(15000));
        var bounded=s;
        assertThatThrownBy(()->bounded.setAttribute("overflow","x".repeat(15000))).isInstanceOf(IllegalStateException.class);
        assertThat(repository.findById(s.getId()).getAttributeNames()).hasSize(8);
    }
    @Test void malformedRevisionCannotCausePartialDeltaWritesOrPartialRotation(){
        var s=create();String old=s.getId();
        redis.opsForHash().put(key(old),"__rev","not-an-integer".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        assertThatThrownBy(()->repository.findById(old)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->s.setAttribute("partial","forbidden")).isInstanceOf(IllegalStateException.class);
        assertThat(redis.opsForHash().entries(key(old)).containsKey("sessionAttr:partial")).isFalse();
        assertThatThrownBy(s::changeSessionId).isInstanceOf(IllegalArgumentException.class);
        assertThat(redis.hasKey(key(old))).isTrue();
    }
    @Test void freshEpochRejectsOldCookiesRestoredSnapshotsAndRetiredProcess(){
        var active=new AtomicBoolean(true);
        var prior=new AtomicRedisSessionRepository(redis,ns,codec,active::get);
        var s=prior.createSession();owned.add(key(s.getId()));s.setAttribute("value","prior");
        var snapshot=redis.opsForHash().entries(key(s.getId()));
        var next=new AtomicRedisSessionRepository(redis,ns+"_next",codec,()->true);
        active.set(false);
        assertThatThrownBy(()->prior.findById(s.getId())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(prior::createSession).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->prior.save(s)).isInstanceOf(IllegalStateException.class);
        assertThat(next.findById(s.getId())).isNull();
        // Restoring a prior Redis snapshot does not change the external trusted epoch.
        snapshot.forEach((field,value)->redis.opsForHash().put(key(s.getId()),field,value));
        assertThat(next.findById(s.getId())).isNull();
        String nextKey=ns+"_next:sessions:"+s.getId();owned.add(nextKey);snapshot.forEach((field,value)->redis.opsForHash().put(nextKey,field,value));
        assertThatThrownBy(()->next.findById(s.getId())).isInstanceOf(IllegalArgumentException.class);
    }
}
