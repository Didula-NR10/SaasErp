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
import com.saaserp.erp.platform.identity.infrastructure.session.AuthenticatedSessionCodec;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.session.MapSession;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.data.redis.RedisSessionMapper;

/** Immediate Spring Session persistence: a stale request may never recreate a rotated/deleted key. */
public final class AtomicRedisSessionRepository implements SessionRepository<AtomicRedisSessionRepository.RedisSession> {
    // Creation, rotation, delta application and expiry are a single Redis operation. In particular,
    // the existence check and HSET cannot straddle another request's RENAME or DEL.
    public static final String SAVE_SCRIPT = """
        local exists = redis.call('EXISTS', KEYS[1])
        if ARGV[1] == 'CREATE' then
            if exists == 1 then return -1 end
        elseif exists == 0 then return 0 end
        local revision = redis.call('HGET', KEYS[1], '__rev') or '0'
        if #revision > 15 or (revision ~= '0' and not string.match(revision, '^[1-9][0-9]*$')) then return -3 end
        if (#ARGV - 3) % 3 ~= 0 then return -3 end
        for i=4,#ARGV,3 do
            if ARGV[i] == '__rev' or #ARGV[i] > 256 or
                (ARGV[i+1] ~= 'SET' and ARGV[i+1] ~= 'DELETE') then return -3 end
        end
        if ARGV[3] ~= '*' and ARGV[3] ~= revision then return 2 end
        if KEYS[1] ~= KEYS[2] and redis.call('EXISTS', KEYS[2]) == 1 then return -1 end
        local values = redis.call('HGETALL', KEYS[1])
        local merged = {}
        if KEYS[1] == KEYS[2] then
            for i=1,#values,2 do if values[i] ~= '__rev' then merged[values[i]]=values[i+1] end end
        end
        for i=4,#ARGV,3 do
            if ARGV[i+1] == 'DELETE' then merged[ARGV[i]]=nil else merged[ARGV[i]]=ARGV[i+2] end
        end
        local size=0
        local count=0
        for k,v in pairs(merged) do size=size+#k+#v count=count+1 end
        if count > 64 or size > 131072 then return -2 end
        if KEYS[1] ~= KEYS[2] then redis.call('RENAME', KEYS[1], KEYS[2]) end
        for i=4,#ARGV,3 do
            if ARGV[i+1] == 'DELETE' then redis.call('HDEL', KEYS[2], ARGV[i])
            else redis.call('HSET', KEYS[2], ARGV[i], ARGV[i+2]) end
        end
        redis.call('HINCRBY', KEYS[2], '__rev', 1)
        if ARGV[2] == '-1' then redis.call('PERSIST', KEYS[2])
        else redis.call('PEXPIREAT', KEYS[2], ARGV[2]) end
        return 1
        """;
    private static final byte[] SAVE_SHA = sha(SAVE_SCRIPT);
    private final RedisTemplate<String,Object> redis;
    private final String prefix;
    private final AuthenticatedSessionCodec codec;
    private final java.util.function.BooleanSupplier currentEpoch;
    private final RedisSessionMapper mapper = new RedisSessionMapper();

    public AtomicRedisSessionRepository(RedisTemplate<String,Object> redis, String namespace,
            AuthenticatedSessionCodec codec, java.util.function.BooleanSupplier currentEpoch) {
        this.redis = redis;
        this.prefix = namespace + ":sessions:";
        this.codec = codec;
        this.currentEpoch = currentEpoch;
    }

    private void requireCurrentEpoch() {
        if (!currentEpoch.getAsBoolean()) throw new IllegalStateException("Retired session security epoch");
    }

    @Override public RedisSession createSession() {
        requireCurrentEpoch();
        var cached = new MapSession();
        cached.setMaxInactiveInterval(Duration.ofSeconds(1800));
        var session = new RedisSession(cached, true);
        save(session);
        return session;
    }

    @Override public RedisSession findById(String id) {
        requireCurrentEpoch();
        Map<String,Object> raw = redis.<String,Object>opsForHash().entries(prefix + id);
        if (raw.isEmpty()) return null;
        Map<String,Object> fields = decode(id, raw);
        // Malformed data is an unexpected storage error and must propagate, never be hidden.
        MapSession cached = mapper.apply(id, fields);
        if (cached.isExpired()) return null;
        return new RedisSession(cached, false);
    }

    @Override public void deleteById(String id) { requireCurrentEpoch(); redis.delete(prefix + id); }

    @Override public void save(RedisSession session) {
        requireCurrentEpoch();
        if (session.stale) return;
        for (int attempt=0; attempt<8; attempt++) {
            var arguments = new ArrayList<byte[]>();
            arguments.add(bytes(prefix + session.persistedId));
            arguments.add(bytes(prefix + session.getId()));
            arguments.add(bytes(session.isNew ? "CREATE" : "UPDATE"));
            long deadline = session.getMaxInactiveInterval().isNegative() ? -1
                : session.getLastAccessedTime().plus(session.getMaxInactiveInterval()).toEpochMilli();
            arguments.add(bytes(Long.toString(deadline)));
            Map<String,Object> changes = new HashMap<>(session.delta);
            boolean rotate = !session.persistedId.equals(session.getId());
            String revision = "*";
            if (rotate) {
                Map<String,Object> old = redis.<String,Object>opsForHash().entries(prefix + session.persistedId);
                if (old.isEmpty()) { session.stale=true; return; }
                revision = new String((byte[])old.get("__rev"),StandardCharsets.UTF_8);
                var merged = decode(session.persistedId, old);
                merged.putAll(changes);
                changes=merged;
            }
            arguments.add(bytes(revision));
            for (var entry: changes.entrySet()) {
                String field=entry.getKey();
                if (field.length()>256 || field.equals("__rev")) throw new IllegalArgumentException("Session field rejected");
                arguments.add(bytes(field));
                arguments.add(bytes(entry.getValue()==null ? "DELETE" : "SET"));
                arguments.add(entry.getValue()==null ? new byte[0] : codec.encode(prefix,session.getId(),field,entry.getValue()));
            }
            Long result = redis.execute((RedisCallback<Long>) connection -> connection.scriptingCommands()
                .evalSha(SAVE_SHA, ReturnType.INTEGER, 2, arguments.toArray(byte[][]::new)));
            if (result != null && result == 2) continue;
            if (result == null || result < 0) throw new IllegalStateException("Unable to persist bounded session identity");
            session.stale = result == 0;
            session.isNew = false;
            session.persistedId = session.getId();
            session.delta.clear();
            return;
        }
        throw new IllegalStateException("Session rotation contention");
    }

    private Map<String,Object> decode(String id, Map<String,Object> raw) {
        Object revision=raw.get("__rev");
        if (!(revision instanceof byte[] encodedRevision) ||
                !new String(encodedRevision,StandardCharsets.US_ASCII).matches("0|[1-9][0-9]{0,14}"))
            throw new IllegalArgumentException("Session revision rejected");
        if (raw.size()>AuthenticatedSessionCodec.MAX_FIELDS+1) throw new IllegalArgumentException("Session size rejected");
        int size=0;
        Map<String,Object> decoded=new HashMap<>();
        for (var entry:raw.entrySet()) {
            if (entry.getKey().equals("__rev")) continue;
            byte[] value=(byte[])entry.getValue();
            size+=bytes(entry.getKey()).length+value.length;
            if (size>AuthenticatedSessionCodec.MAX_SESSION_BYTES) throw new IllegalArgumentException("Session size rejected");
            decoded.put(entry.getKey(),codec.decode(prefix,id,entry.getKey(),value));
        }
        return decoded;
    }
    private static byte[] sha(String script) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes(script))).getBytes(StandardCharsets.US_ASCII); }
        catch (java.security.NoSuchAlgorithmException failure) { throw new ExceptionInInitializerError(failure); }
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
