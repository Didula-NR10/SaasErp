package com.saaserp.erp.config;

import com.saaserp.erp.shared.cache.application.TenantCache;
import com.saaserp.erp.shared.cache.infrastructure.redis.RedisTenantCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Infrastructure wiring only; this does not enable Spring caching or cache business data. */
@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import(RedisSecurityConfig.class)
public class RedisTenantCacheConfig {

    @Bean
    TenantCache tenantCache(ScopedRedisConnections connections) {
        return new RedisTenantCache(tenant -> {
            var template=new StringRedisTemplate(connections.connection("tenant_"+tenant));
            template.setEnableTransactionSupport(false);
            return template;
        });
    }
}
