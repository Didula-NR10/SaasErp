package com.saaserp.erp.platform.identity.infrastructure;

import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** Atomic bounded windows on security keys, independent of disposable tenant cache keys. */
public final class AuthenticationThrottle {
    public static final String SCRIPT_SOURCE = """
        local n = redis.call('INCR', KEYS[1])
        if n == 1 then redis.call('EXPIRE', KEYS[1], 60) end
        return n
        """;
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>(SCRIPT_SOURCE, Long.class);
    private final StringRedisTemplate redis;
    private final String namespace;
    public AuthenticationThrottle(StringRedisTemplate redis, String namespace) {
        this.redis = redis; this.namespace = namespace;
    }
    public boolean allow(String source, String identity) {
        return within("source", source, 30) && within("account", identity, 10);
    }
    public boolean allowApiRequest(String source, String accountScope) {
        return within("api-source", source, 300)
            && (accountScope == null || within("api-account", accountScope, 120));
    }
    private boolean within(String kind, String value, long maximum) {
        String key = namespace + ":limits:" + kind + ":" + CompromisedPasswordPolicy.digest(value);
        Long count = redis.execute((org.springframework.data.redis.core.RedisCallback<Long>) connection ->
            connection.scriptingCommands().evalSha(SCRIPT.getSha1().getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                org.springframework.data.redis.connection.ReturnType.INTEGER,1,key.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        if (count == null) throw new IllegalStateException("Security limiter unavailable");
        return count <= maximum;
    }
}
