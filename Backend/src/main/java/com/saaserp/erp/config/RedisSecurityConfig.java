package com.saaserp.erp.config;

import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import com.saaserp.erp.platform.identity.infrastructure.session.AuthenticatedSessionCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.*;
import org.springframework.data.redis.serializer.RedisSerializer;

@Configuration(proxyBeanMethods=false)
public class RedisSecurityConfig {
    @Bean ScopedRedisConnections scopedRedisConnections(@Value("${app.redis.runtime-directory}") Path directory,
            @Value("${spring.data.redis.host}") String host,@Value("${app.redis.tls-port:6380}") int port,
            @Value("${app.redis.ca-file}") Path ca) {
        return new ScopedRedisConnections(directory,host,port,ca);
    }
    @Bean @Primary RedisConnectionFactory redisConnectionFactory(ScopedRedisConnections connections) {
        return connections.connection("auth");
    }
    @Bean StringRedisTemplate stringRedisTemplate(ScopedRedisConnections connections) {
        return new StringRedisTemplate(connections.connection("limiter"));
    }
    @Bean RedisTemplate<String,Object> redisTemplate(RedisConnectionFactory connections) {
        var template=new RedisTemplate<String,Object>();
        template.setConnectionFactory(connections);
        template.setKeySerializer(RedisSerializer.string()); template.setHashKeySerializer(RedisSerializer.string());
        template.setDefaultSerializer(RedisSerializer.byteArray()); template.afterPropertiesSet();
        return template;
    }
    @Bean AuthenticatedSessionCodec authenticatedSessionCodec(@Value("${app.security.session-keyring-file}") Path file) {
        var manifest=ScopedRedisConnections.readPrivate(file);
        var keys=new HashMap<String,byte[]>();
        manifest.stringPropertyNames().stream().filter(n->n.startsWith("key.")).forEach(n->
            keys.put(n.substring(4),Base64.getDecoder().decode(manifest.getProperty(n))));
        return new AuthenticatedSessionCodec(manifest.getProperty("active"),keys,
            com.saaserp.erp.platform.authorization.domain.PlatformSessionContext.class,
            com.saaserp.erp.platform.authorization.domain.PlatformSessionContext::new);
    }
    @Bean("sessionSecurityEpoch") String sessionSecurityEpoch(@Value("${app.security.session-keyring-file}") Path file) {
        String epoch=ScopedRedisConnections.readPrivate(file).getProperty("epoch");
        if(epoch==null || !epoch.matches("[a-z0-9_-]{16,64}")) throw new IllegalStateException("Session cutover epoch unavailable");
        return epoch;
    }
}
