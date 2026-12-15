package com.saaserp.erp.shared.cache.infrastructure.redis;

import com.saaserp.erp.config.ScopedRedisConnections;
import java.nio.file.Path;
import java.time.Duration;
import io.lettuce.core.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

/** The trusted harness alone receives control credentials; application configuration cannot request these factories. */
class RedisControlAclIntegrationTest {
    @Test void unauthenticatedDefaultCannotBypassRestrictedIdentities(){
        var client=RedisClient.create(RedisURI.Builder.redis(System.getenv("REDIS_HOST"),6380).withSsl(true)
            .withTimeout(Duration.ofSeconds(5)).build());
        client.setOptions(ClientOptions.builder().sslOptions(SslOptions.builder().trustManager(Path.of(System.getenv("REDIS_CA_FILE")).toFile()).build()).build());
        try {
            try(var c=client.connect()) {
                assertThatThrownBy(()->c.sync().get("hich:auth:sessions:v2:epoch:sessions:protected")).hasMessageContaining("NOPERM");
                assertThatThrownBy(()->c.sync().hgetall("hich:auth:sessions:sessions:legacy")).hasMessageContaining("NOPERM");
                assertThatThrownBy(()->c.sync().aclSetuser("never_created",new AclSetuserArgs().on())).hasMessageContaining("NOPERM");
                assertThatThrownBy(()->c.sync().scriptLoad("return 1")).hasMessageContaining("NOPERM");
            } catch(RedisConnectionException denied) {
                assertThat(denied).hasStackTraceContaining("NOAUTH");
            }
        } finally {client.shutdown();}
    }
    @Test void monitoringIsReadOnlyAclOperationsAreSeparateAndExecutionIsDormant(){
        Path runtime=Path.of(System.getenv("REDIS_RUNTIME_DIRECTORY"));
        for(String role:java.util.List.of("monitor","acl_ops","execution")) {
            assertThat(runtime.resolve(role+".properties")).doesNotExist();
            var p=ScopedRedisConnections.readPrivate(runtime.resolve("../control/"+role+".properties"));
            var uri=RedisURI.Builder.redis(System.getenv("REDIS_HOST"),6380).withSsl(true)
                .withAuthentication(p.getProperty("username"),p.getProperty("password").toCharArray())
                .withTimeout(Duration.ofSeconds(5)).build();
            var client=RedisClient.create(uri);
            client.setOptions(ClientOptions.builder().sslOptions(SslOptions.builder().trustManager(Path.of(System.getenv("REDIS_CA_FILE")).toFile()).build()).build());
            try(var c=client.connect()) {
                assertThat(c.sync().ping()).isEqualTo("PONG");
                assertThat(c.sync().aclWhoami()).isEqualTo("hich_"+role);
                for(String key:java.util.List.of("hich:auth:sessions:v2:epoch:sessions:protected","hich:tenant:00000000-0000-0000-0000-000000000501:test:key")) {
                    assertThatThrownBy(()->c.sync().get(key)).hasMessageContaining("NOPERM");
                    assertThatThrownBy(()->c.sync().set(key,"forbidden")).hasMessageContaining("NOPERM");
                }
                assertThatThrownBy(()->c.sync().flushall()).hasMessageContaining("NOPERM");
                assertThatThrownBy(()->c.sync().publish("hich:auth:events","value")).hasMessageContaining("NOPERM");
                if(role.equals("monitor")) {
                    assertThat(c.sync().info("memory")).contains("used_memory:", "maxmemory:268435456\r\n", "maxmemory_policy:noeviction");
                    assertThatThrownBy(()->c.sync().aclSetuser("never_created",new AclSetuserArgs().on())).hasMessageContaining("NOPERM");
                } else if(role.equals("acl_ops")) {
                    assertThat(c.sync().aclGetuser("hich_auth")).isNotEmpty();
                    assertThatThrownBy(()->c.sync().info("memory")).hasMessageContaining("NOPERM");
                } else assertThatThrownBy(()->c.sync().info("memory")).hasMessageContaining("NOPERM");
            } finally {client.shutdown();}
        }
    }
}
