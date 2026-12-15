package com.saaserp.erp.security;

import io.lettuce.core.*;
import io.lettuce.core.protocol.CommandType;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.security.SecureRandom;
import com.saaserp.erp.platform.identity.infrastructure.AtomicRedisSessionRepository;
import com.saaserp.erp.platform.identity.infrastructure.AuthenticationThrottle;

/** Trusted isolated-verification setup; never loaded by the HTTP application. No secrets on stdout. */
public class RedisSecurityFixtureInstaller {
    enum Keyword implements io.lettuce.core.protocol.ProtocolKeyword {
        SETUSER, GETUSER, LOAD, EXISTS, WHOAMI, SETINFO;
        public byte[] getBytes(){return name().getBytes(java.nio.charset.StandardCharsets.US_ASCII);}
    }
    static final SecureRandom RANDOM=new SecureRandom();
    public static void main(String[] args) throws Exception {
        if(args.length!=0 || !"isolated-verification".equals(System.getenv("HICH_REDIS_SETUP"))) throw new IllegalArgumentException("Isolated setup required");
        Path root=Path.of(required("HICH_REDIS_FIXTURE_DIRECTORY"));
        Files.createDirectories(root); Files.setPosixFilePermissions(root,PosixFilePermissions.fromString("rwx------"));
        Path runtime=root.resolve("runtime"),control=root.resolve("control");
        for(Path p:List.of(runtime,control)){Files.createDirectories(p);Files.setPosixFilePermissions(p,PosixFilePermissions.fromString("rwx------"));}
        var uri=RedisURI.Builder.redis(required("REDIS_HOST"),Integer.parseInt(required("REDIS_PORT")));
        String password=System.getenv("REDIS_PASSWORD"); if(password!=null&&!password.isEmpty())uri.withPassword(password.toCharArray());
        var client=RedisClient.create(uri.build());
        try(var connection=client.connect()) {
            var redis=connection.sync();
            redis.configSet("tls-cert-file","/tmp/hich-stage02fg-tls/redis.crt");
            redis.configSet("tls-key-file","/tmp/hich-stage02fg-tls/redis.key");
            redis.configSet("tls-ca-cert-file","/tmp/hich-stage02fg-tls/ca.crt");
            redis.configSet("tls-auth-clients","no"); redis.configSet("tls-port","6380");
            redis.configSet("maxmemory", "268435456");
            redis.configSet("maxmemory-policy", "noeviction");
            redis.scriptLoad(com.saaserp.erp.shared.cache.infrastructure.redis.RedisTenantCache.QUOTA_SCRIPT);
            redis.scriptLoad(AtomicRedisSessionRepository.SAVE_SCRIPT); redis.scriptLoad(AuthenticationThrottle.SCRIPT_SOURCE);
            var auth=base();
            for(String ns:List.of("hich:auth:sessions","hich:test:auth:*","hich:test:mfa:*","hich:test:platform:*","hich:test:secure:*"))
                auth.keyPattern(ns+":v2:*:sessions:*");
            add(auth,"HGET","HGETALL","HSET","HDEL","HINCRBY","EXISTS","RENAME","PERSIST","PEXPIREAT","DEL","EVALSHA");
            install(redis,runtime,"auth",auth);
            var limiter=base();
            for(String ns:List.of("hich:auth:sessions","hich:test:auth:*","hich:test:mfa:*","hich:test:platform:*","hich:test:secure:*"))
                for(String suffix:List.of(":limits:*",":requests:limits:*",":protection:limits:*"))limiter.keyPattern(ns+suffix);
            add(limiter,"INCR","EXPIRE","GET","DEL","EVALSHA"); install(redis,runtime,"limiter",limiter);
            for(String id:List.of("00000000-0000-0000-0000-000000000501","00000000-0000-0000-0000-000000000502",
                    "00000000-0000-0000-0000-000000000503","00000000-0000-0000-0000-000000000504")) {
                var cache=base().keyPattern("hich:tenant:"+id+":*"); add(cache,"GET","SET","DEL","PTTL","TTL","EVALSHA","TIME","ZRANGEBYSCORE","HDEL","ZREM","HGET","HVALS","HEXISTS","HLEN","HSET","ZADD");
                install(redis,runtime,"tenant_"+id,cache);
            }
            var monitor=base();add(monitor,"INFO");install(redis,control,"monitor",monitor);
            var ops=base().addCommand(CommandType.ACL,Keyword.SETUSER).addCommand(CommandType.ACL,Keyword.GETUSER)
                .addCommand(CommandType.SCRIPT,Keyword.LOAD).addCommand(CommandType.SCRIPT,Keyword.EXISTS);
            install(redis,control,"acl_ops",ops);
            install(redis,control,"execution",base());
            Path keyring=runtime.resolve("session-keyring.properties");
            if(!Files.exists(keyring)) {
                var manifest=new Properties();manifest.setProperty("active","k1");
                manifest.setProperty("key.k1",Base64.getEncoder().encodeToString(random()));
                manifest.setProperty("epoch",HexFormat.of().formatHex(random()).substring(0,32));write(keyring,manifest);
            }
            // CI starts an ephemeral passwordless service. Retain its health PING, remove every
            // data/admin capability after separate ACL operations credentials have been delivered.
            // Existing password-protected development identities/credentials are never changed.
            if(password==null || password.isEmpty()) {
                redis.aclSetuser("default",new AclSetuserArgs().reset().on().nopass().noCommands()
                    .resetKeys().resetChannels().addCommand(CommandType.PING).addCommand(CommandType.HELLO)
                    .addCommand(CommandType.CLIENT,Keyword.SETINFO));
            }
            System.out.println("PASS isolated TLS listener, separate ACL identities, pinned scripts and protected runtime/control credentials installed; legacy data preserved");
        } finally {client.shutdown();}
    }
    static AclSetuserArgs base(){return new AclSetuserArgs().reset().on().noCommands().resetKeys().resetChannels()
        .addCommand(CommandType.PING).addCommand(CommandType.HELLO).addCommand(CommandType.ACL,Keyword.WHOAMI)
        .addCommand(CommandType.CLIENT,Keyword.SETINFO);}
    static void add(AclSetuserArgs args,String...commands){for(String cmd:commands)args.addCommand(CommandType.valueOf(cmd));}
    static void install(io.lettuce.core.api.sync.RedisCommands<String,String> redis,Path dir,String purpose,AclSetuserArgs acl)throws Exception {
        Path file=dir.resolve(purpose+".properties");Properties credentials=new Properties();
        if(Files.exists(file)){try(var in=Files.newInputStream(file)){credentials.load(in);}}
        else {
            if(redis.aclUsers().contains("hich_"+purpose))throw new IllegalStateException("Unowned Redis identity exists; no credential replacement");
            credentials.setProperty("username","hich_"+purpose);credentials.setProperty("password",HexFormat.of().formatHex(random()));write(file,credentials);
        }
        redis.aclSetuser(credentials.getProperty("username"),acl.addPassword(credentials.getProperty("password")));
    }
    static byte[] random(){byte[] value=new byte[32];RANDOM.nextBytes(value);return value;}
    static void write(Path file,Properties p)throws Exception {
        Files.createFile(file,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        try(var out=Files.newOutputStream(file)){p.store(out,"Isolated Redis verification only");}
    }
    static String required(String name){String value=System.getenv(name);if(value==null||value.isBlank())throw new IllegalArgumentException("Missing setup configuration");return value;}
}
