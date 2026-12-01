package com.saaserp.erp.platform.identity.infrastructure;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.session.MapSession;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.data.redis.RedisSessionMapper;

/** Immediate Spring Session persistence: a stale request may never recreate a rotated/deleted key. */
public final class AtomicRedisSessionRepository implements SessionRepository<AtomicRedisSessionRepository.RedisSession> {
    // Creation, rotation, delta application and expiry are a single Redis operation. In particular,
    // the existence check and HSET cannot straddle another request's RENAME or DEL.
    private static final byte[] SAVE = """
        local exists = redis.call('EXISTS', KEYS[1])
        if ARGV[1] == 'CREATE' then
            if exists == 1 then return -1 end
        elseif exists == 0 then
            return 0
        end
        if KEYS[1] ~= KEYS[2] then
            if redis.call('EXISTS', KEYS[2]) == 1 then return -1 end
            redis.call('RENAME', KEYS[1], KEYS[2])
        end
        if #ARGV > 2 then redis.call('HSET', KEYS[2], unpack(ARGV, 3)) end
        if ARGV[2] == '-1' then
            redis.call('PERSIST', KEYS[2])
        else
            redis.call('PEXPIREAT', KEYS[2], ARGV[2])
        end
        return 1
        """.getBytes(StandardCharsets.UTF_8);
    private final RedisTemplate<String,Object> redis;
    private final String prefix;
    private final RedisSessionMapper mapper = new RedisSessionMapper();

    public AtomicRedisSessionRepository(RedisTemplate<String,Object> redis, String namespace) {
        this.redis = redis;
        this.prefix = namespace + ":sessions:";
    }

    @Override public RedisSession createSession() {
        var cached = new MapSession();
        cached.setMaxInactiveInterval(Duration.ofSeconds(1800));
        var session = new RedisSession(cached, true);
        save(session);
        return session;
    }

    @Override public RedisSession findById(String id) {
        Map<String,Object> fields = redis.<String,Object>opsForHash().entries(prefix + id);
        if (fields.isEmpty()) return null;
        // Malformed data is an unexpected storage error and must propagate, never be hidden.
        MapSession cached = mapper.apply(id, fields);
        if (cached.isExpired()) return null;
        return new RedisSession(cached, false);
    }

    @Override public void deleteById(String id) { redis.delete(prefix + id); }

    @Override public void save(RedisSession session) {
        if (session.stale) return; // Explicit result of an atomic missing-key check, not an exception.
        var arguments = new ArrayList<byte[]>();
        arguments.add(bytes(prefix + session.persistedId));
        arguments.add(bytes(prefix + session.getId()));
        arguments.add(bytes(session.isNew ? "CREATE" : "UPDATE"));
        long deadline = session.getMaxInactiveInterval().isNegative() ? -1
            : session.getLastAccessedTime().plus(session.getMaxInactiveInterval()).toEpochMilli();
        arguments.add(bytes(Long.toString(deadline)));
        session.delta.forEach((key,value) -> {
            arguments.add(bytes(key));
            arguments.add(valueSerializer().serialize(value));
        });
        Long result = redis.execute((RedisCallback<Long>) connection -> connection.scriptingCommands()
            .eval(SAVE, ReturnType.INTEGER, 2, arguments.toArray(byte[][]::new)));
        if (result == null || result < 0) throw new IllegalStateException("Unable to persist session identity");
        session.stale = result == 0;
        session.isNew = false;
        session.persistedId = session.getId();
        session.delta.clear();
    }

    @SuppressWarnings("unchecked")
    private RedisSerializer<Object> valueSerializer() {
        return (RedisSerializer<Object>) redis.getHashValueSerializer();
    }
    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }

    public final class RedisSession implements Session {
        private final MapSession cached;
        private final Map<String,Object> delta = new HashMap<>();
        private String persistedId;
        private boolean isNew;
        private boolean stale;

        private RedisSession(MapSession cached, boolean isNew) {
            this.cached = cached;
            this.persistedId = cached.getId();
            this.isNew = isNew;
            if (isNew) {
                delta.put("creationTime", cached.getCreationTime().toEpochMilli());
                delta.put("lastAccessedTime", cached.getLastAccessedTime().toEpochMilli());
                delta.put("maxInactiveInterval", (int) cached.getMaxInactiveInterval().toSeconds());
            }
        }
        @Override public String getId() { return cached.getId(); }
        @Override public String changeSessionId() {
            cached.changeSessionId();
            save(this);
            if (stale) throw new IllegalStateException("Cannot rotate an invalidated session");
            return getId();
        }
        @Override public <T> T getAttribute(String name) { return cached.getAttribute(name); }
        @Override public Set<String> getAttributeNames() { return cached.getAttributeNames(); }
        @Override public void setAttribute(String name, Object value) {
            cached.setAttribute(name, value);
            delta.put("sessionAttr:" + name, value);
            save(this);
        }
        @Override public void removeAttribute(String name) { setAttribute(name, null); }
        @Override public Instant getCreationTime() { return cached.getCreationTime(); }
        @Override public Instant getLastAccessedTime() { return cached.getLastAccessedTime(); }
        @Override public void setLastAccessedTime(Instant value) {
            cached.setLastAccessedTime(value);
            delta.put("lastAccessedTime", value.toEpochMilli());
            save(this);
        }
        @Override public Duration getMaxInactiveInterval() { return cached.getMaxInactiveInterval(); }
        @Override public void setMaxInactiveInterval(Duration value) {
            cached.setMaxInactiveInterval(value);
            delta.put("maxInactiveInterval", (int) value.toSeconds());
            save(this);
        }
        @Override public boolean isExpired() { return cached.isExpired(); }
    }
}
