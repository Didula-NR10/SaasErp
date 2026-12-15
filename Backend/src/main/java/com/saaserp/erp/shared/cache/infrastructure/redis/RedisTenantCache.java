package com.saaserp.erp.shared.cache.infrastructure.redis;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

import com.saaserp.erp.shared.cache.application.TenantCache;
import com.saaserp.erp.shared.cache.application.TenantCacheKey;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Infrastructure adapter, wired with a dedicated string template by RedisTenantCacheConfig. */
public final class RedisTenantCache implements TenantCache {

    /** Preloaded by the privileged Redis operator; NOSCRIPT fails closed. Work is bounded by 1024 entries. */
    public static final String QUOTA_SCRIPT = """
            local now = redis.call('TIME')
            now = now[1] * 1000 + math.floor(now[2] / 1000)
            local expired = redis.call('ZRANGEBYSCORE', KEYS[3], '-inf', now, 'LIMIT', 0, 1024)
            for _, key in ipairs(expired) do
                redis.call('HDEL', KEYS[2], key)
                redis.call('ZREM', KEYS[3], key)
            end
            if ARGV[1] == 'delete' then
                local deleted = redis.call('DEL', KEYS[1])
                redis.call('HDEL', KEYS[2], KEYS[1])
                redis.call('ZREM', KEYS[3], KEYS[1])
                return deleted
            end
            local size = string.len(ARGV[2])
            if size > 65536 then return -1 end
            local old = tonumber(redis.call('HGET', KEYS[2], KEYS[1]) or '0')
            local bytes = 0
            for _, n in ipairs(redis.call('HVALS', KEYS[2])) do bytes = bytes + tonumber(n) end
            if (redis.call('HEXISTS', KEYS[2], KEYS[1]) == 0 and
                redis.call('HLEN', KEYS[2]) >= 1024) or bytes - old + size > 8388608 then
                return -1
            end
            -- Reserve before SET: an OOM/command failure can only overcount, never admit uncharged data.
            local previousTtl = math.max(0, redis.call('PTTL', KEYS[1]))
            redis.call('HSET', KEYS[2], KEYS[1], math.max(old, size))
            redis.call('ZADD', KEYS[3], now + math.max(previousTtl, tonumber(ARGV[3])), KEYS[1])
            redis.call('SET', KEYS[1], ARGV[2], 'PX', ARGV[3])
            redis.call('HSET', KEYS[2], KEYS[1], size)
            redis.call('ZADD', KEYS[3], now + tonumber(ARGV[3]), KEYS[1])
            return 1
            """;
    private static final org.springframework.data.redis.core.script.DefaultRedisScript<Long> SCRIPT =
            new org.springframework.data.redis.core.script.DefaultRedisScript<>(QUOTA_SCRIPT, Long.class);

    private final java.util.function.Function<java.util.UUID,StringRedisTemplate> connections;

    public RedisTenantCache(StringRedisTemplate redis) {
        this(tenant -> Objects.requireNonNull(redis, "Redis string template is required"));
    }

    public RedisTenantCache(java.util.function.Function<java.util.UUID,StringRedisTemplate> connections) {
        this.connections=Objects.requireNonNull(connections);
    }
    private StringRedisTemplate redis() {
        return connections.apply(com.saaserp.erp.shared.tenant.application.TenantContextHolder.requireCurrent().tenantId().value());
    }

    @Override
    public Optional<String> get(String namespace, String logicalKey) {
        String key = TenantCacheKey.current(namespace, logicalKey);
        return Optional.ofNullable(redis().opsForValue().get(key));
    }

    @Override
    public void put(String namespace, String logicalKey, String value, Duration ttl) {
        String key = TenantCacheKey.current(namespace, logicalKey);
        if (value == null) {
            throw new IllegalArgumentException("Tenant cache value is required");
        }
        if (ttl == null || ttl.compareTo(MIN_TTL) < 0 || ttl.compareTo(MAX_TTL) > 0
                || ttl.getNano() % 1_000_000 != 0) {
            throw new IllegalArgumentException("Tenant cache TTL must be 1ms to 24h in whole milliseconds");
        }
        if (value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_VALUE_BYTES) {
            throw new IllegalArgumentException("Tenant cache value exceeds 64 KiB UTF-8");
        }
        Long result = mutate(key, "put", value, Long.toString(ttl.toMillis()));
        if (result == -1L) {
            throw new IllegalStateException("Tenant cache capacity exceeded");
        }
        if (result != 1L) throw new IllegalStateException("Redis write was not confirmed");
    }

    @Override
    public boolean delete(String namespace, String logicalKey) {
        String key = TenantCacheKey.current(namespace, logicalKey);
        Long result = mutate(key, "delete", "", "0");
        if (result != 0L && result != 1L) throw new IllegalStateException("Redis deletion was not confirmed");
        return result == 1L;
    }

    private Long mutate(String key, String operation, String value, String ttl) {
        String prefix = "hich:tenant:" + com.saaserp.erp.shared.tenant.application.TenantContextHolder
                .requireCurrent().tenantId().value() + ":_quota:";
        var keys = new String[] {key, prefix + "sizes", prefix + "expiry", operation, value, ttl};
        Long result = redis().execute((org.springframework.data.redis.core.RedisCallback<Long>) connection ->
                connection.scriptingCommands().evalSha(SCRIPT.getSha1().getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                        org.springframework.data.redis.connection.ReturnType.INTEGER, 3,
                        java.util.Arrays.stream(keys).map(v -> v.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                                .toArray(byte[][]::new)));
        if (result == null) throw new IllegalStateException("Redis quota operation was not confirmed");
        return result;
    }
}
