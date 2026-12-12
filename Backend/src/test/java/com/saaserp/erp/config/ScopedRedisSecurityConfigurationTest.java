package com.saaserp.erp.config;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.redis.core.RedisTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ScopedRedisSecurityConfigurationTest {
    @TempDir Path directory;
    Path file(String name,String content)throws Exception {
        var p=directory.resolve(name);Files.writeString(p,content);
        Files.setPosixFilePermissions(p,PosixFilePermissions.fromString("rw-------"));return p;
    }
    @Test void readableByOtherUsersAndSymbolicLinksAreRejected()throws Exception {
        Path secret=file("private.properties","username=restricted\n");
        assertThat(ScopedRedisConnections.readPrivate(secret).getProperty("username")).isEqualTo("restricted");
        Files.setPosixFilePermissions(secret,PosixFilePermissions.fromString("rw-r--r--"));
        assertThatThrownBy(()->ScopedRedisConnections.readPrivate(secret)).isInstanceOf(IllegalStateException.class);
        Files.setPosixFilePermissions(secret,PosixFilePermissions.fromString("rw-------"));
        Path link=directory.resolve("link");Files.createSymbolicLink(link,secret);
        assertThatThrownBy(()->ScopedRedisConnections.readPrivate(link)).isInstanceOf(IllegalStateException.class);
    }
    @Test void missingTenantCredentialsAndPrivilegedPurposeHaveNoSharedFallback(){
        try(var scoped=new ScopedRedisConnections(directory,"localhost",6380,directory.resolve("ca.crt"))) {
            assertThatThrownBy(()->scoped.connection("tenant_00000000-0000-0000-0000-000000000503")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(()->scoped.connection("acl_ops")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(()->scoped.connection("default")).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void wrongIdentityOrMissingSecretCannotCreateAConnection()throws Exception {
        file("auth.properties","username=default\npassword="+"x".repeat(40)+"\n");
        try(var scoped=new ScopedRedisConnections(directory,"localhost",6380,directory.resolve("ca.crt"))) {
            assertThatThrownBy(()->scoped.connection("auth")).isInstanceOf(IllegalStateException.class);
            file("auth.properties","username=hich_auth\npassword=\n");
            assertThatThrownBy(()->scoped.connection("auth")).isInstanceOf(IllegalStateException.class);
        }
    }
    @Test void changingOrRemovingTrustedManifestRetiresExistingProcessBeforeRedisAccess()throws Exception {
        byte[] key=new byte[32];new java.security.SecureRandom().nextBytes(key);
        String material="active=current\nkey.current="+Base64.getEncoder().encodeToString(key)+"\n";
        Path manifest=file("keyring.properties",material+"epoch=first_epoch_000001\n");
        var config=new RedisSecurityConfig();var codec=config.authenticatedSessionCodec(manifest);
        @SuppressWarnings("unchecked") RedisTemplate<String,Object> redis=mock(RedisTemplate.class);
        var sessions=new HttpSessionConfig().sessionRepository(redis,"hich:auth:sessions",config.sessionSecurityEpoch(manifest),codec,manifest);
        file("keyring.properties",material+"epoch=second_epoch_00002\n");
        assertThatThrownBy(()->sessions.findById(UUID.randomUUID().toString())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(sessions::createSession).isInstanceOf(IllegalStateException.class);
        Files.delete(manifest);
        assertThatThrownBy(()->sessions.deleteById(UUID.randomUUID().toString())).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(redis);
    }
}
