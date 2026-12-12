package com.saaserp.erp.shared.cache.infrastructure.redis;

import com.saaserp.erp.config.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import static org.assertj.core.api.Assertions.*;

/** Actual restricted TLS logins, not SET ROLE, prefix inspection or administrator proxies. */
@SpringJUnitConfig(RedisSecurityConfig.class)
@TestPropertySource(properties={"spring.data.redis.host=${REDIS_HOST}","app.redis.runtime-directory=${REDIS_RUNTIME_DIRECTORY}",
    "app.redis.ca-file=${REDIS_CA_FILE}","app.security.session-keyring-file=${SESSION_KEYRING_FILE}"})
class RedisAclIntegrationTest {
    static final String A="00000000-0000-0000-0000-000000000501",B="00000000-0000-0000-0000-000000000502";
    @Autowired ScopedRedisConnections connections;
    final String suffix="acl_"+UUID.randomUUID().toString().replace("-","");
    byte[] b(String value){return value.getBytes(StandardCharsets.UTF_8);}
    Object command(RedisConnection c,String command,String...args){return c.execute(command,Arrays.stream(args).map(this::b).toArray(byte[][]::new));}
    void deny(RedisConnection c,String cmd,String...args){
        assertThatThrownBy(()->command(c,cmd,args)).hasStackTraceContaining("NOPERM");
    }
    @Test void tenantCredentialsCannotReadWriteOtherTenantsSessionsOrLimiter(){
        for(String id:List.of(A,B))try(var c=connections.connection("tenant_"+id).getConnection()) {
            String own="hich:tenant:"+id+":"+suffix+":key";
            assertThat(command(c,"ACL","WHOAMI")).isEqualTo(b("hich_tenant_"+id));
            command(c,"SET",own,"utf8-茶","PX","60000");
            assertThat(command(c,"GET",own)).isEqualTo(b("utf8-茶"));
            for(String foreign:List.of("hich:tenant:"+(id.equals(A)?B:A)+":"+suffix+":key",
                    "hich:auth:sessions:v2:epoch:sessions:protected","hich:auth:sessions:limits:source:test")) {
                deny(c,"GET",foreign);deny(c,"SET",foreign,"forbidden");deny(c,"DEL",foreign);
            }
            command(c,"DEL",own);
        }
    }
    @Test void applicationUsersCannotAdministerFlushScanLoadScriptsOrUseChannels(){
        for(String purpose:List.of("auth","limiter","tenant_"+A,"tenant_"+B))
            try(var c=connections.connection(purpose).getConnection()) {
                deny(c,"FLUSHALL");deny(c,"FLUSHDB");deny(c,"CONFIG","GET","*");
                deny(c,"ACL","SETUSER","never_created");deny(c,"SCAN","0");deny(c,"KEYS","*");
                deny(c,"EVAL","return 1","0");deny(c,"SCRIPT","LOAD","return 1");deny(c,"SCRIPT","FLUSH");
                deny(c,"PUBLISH","hich:tenant:"+A+":events","value");
                deny(c,"SUBSCRIBE","hich:tenant:"+B+":events");
                deny(c,"PSUBSCRIBE","*");deny(c,"SPUBLISH","hich:auth:events","value");
            }
    }
    @Test void authenticationAndLimiterCannotAccessEachOtherOrTenantCaches(){
        try(var auth=connections.connection("auth").getConnection();var limiter=connections.connection("limiter").getConnection()) {
            deny(auth,"GET","hich:auth:sessions:limits:source:test");deny(auth,"GET","hich:tenant:"+A+":x:y");
            deny(limiter,"GET","hich:auth:sessions:v2:epoch:sessions:protected");
            deny(limiter,"GET","hich:tenant:"+B+":x:y");
        }
    }
    @Test void loadedScriptsCannotBypassCommandOrKeyAcl(){
        String source=com.saaserp.erp.platform.identity.infrastructure.AuthenticationThrottle.SCRIPT_SOURCE;
        String sha=new org.springframework.data.redis.core.script.DefaultRedisScript<Long>(source,Long.class).getSha1();
        try(var c=connections.connection("auth").getConnection()) {
            // Even a known preloaded script is subject to the caller's command ACL inside Lua.
            assertThatThrownBy(()->command(c,"EVALSHA",sha,"1","hich:test:secure:test:v2:epoch:sessions:"+suffix))
                .hasStackTraceContaining("has no permissions to run the 'incr' command");
        }
        try(var c=connections.connection("limiter").getConnection()) {
            deny(c,"EVALSHA",sha,"1","hich:tenant:"+A+":x:y");
        }
    }
    @Test void missingPinnedScriptFailsClosedWithoutRuntimeReload(){
        try(var c=connections.connection("auth").getConnection()) {
            assertThatThrownBy(()->command(c,"EVALSHA","0".repeat(40),"1","hich:test:secure:test:v2:epoch:sessions:"+suffix))
                .hasStackTraceContaining("NOSCRIPT");
            deny(c,"SCRIPT","LOAD","return 1");deny(c,"EVAL","return 1","0");
        }
    }
    @Test void everyRuntimeFactoryUsesTlsAndDistinctImmutableIdentities(){
        var identities=new HashSet<String>();
        for(String role:List.of("auth","limiter","tenant_"+A,"tenant_"+B)) {
            var factory=connections.connection(role);assertThat(factory.getClientConfiguration().isUseSsl()).isTrue();
            assertThat(factory.getStandaloneConfiguration().getUsername()).isEqualTo("hich_"+role);
            identities.add(factory.getStandaloneConfiguration().getUsername());
            assertThat(connections.connection(role)).isSameAs(factory);
        }
        assertThat(identities).hasSize(4);
        assertThatThrownBy(()->connections.connection("acl_ops")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->connections.connection("monitor")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->connections.connection("tenant_../../control")).isInstanceOf(IllegalArgumentException.class);
    }
}
