package com.saaserp.erp.config;

import com.saaserp.erp.platform.identity.infrastructure.AtomicRedisSessionRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.session.config.annotation.web.http.EnableSpringHttpSession;
import org.springframework.session.web.http.CookieHttpSessionIdResolver;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.HttpSessionIdResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration(proxyBeanMethods = false)
@EnableSpringHttpSession
public class HttpSessionConfig {
    @Bean AtomicRedisSessionRepository sessionRepository(RedisConnectionFactory connections,
            @Value("${app.security.session-namespace:hich:auth:sessions}") String namespace,
            @Qualifier("springSessionDefaultRedisSerializer") ObjectProvider<RedisSerializer<Object>> serializer) {
        var redis = new RedisTemplate<String,Object>();
        redis.setConnectionFactory(connections);
        redis.setKeySerializer(RedisSerializer.string());
        redis.setHashKeySerializer(RedisSerializer.string());
        redis.setDefaultSerializer(serializer.getIfAvailable(RedisSerializer::java));
        redis.afterPropertiesSet();
        return new AtomicRedisSessionRepository(redis, namespace);
    }

    @Bean HttpSessionIdResolver httpSessionIdResolver(AtomicRedisSessionRepository sessions, CookieSerializer cookies) {
        var cookiesResolver = new CookieHttpSessionIdResolver();
        cookiesResolver.setCookieSerializer(cookies);
        return new HttpSessionIdResolver() {
            @Override public java.util.List<String> resolveSessionIds(HttpServletRequest request) {
                return cookiesResolver.resolveSessionIds(request);
            }
            @Override public void setSessionId(HttpServletRequest request, HttpServletResponse response, String id) {
                // A concurrent loser must not overwrite the winner's rotated cookie with a retired ID.
                if (sessions.findById(id) != null) cookiesResolver.setSessionId(request, response, id);
            }
            @Override public void expireSession(HttpServletRequest request, HttpServletResponse response) {
                cookiesResolver.expireSession(request, response);
            }
        };
    }
}
