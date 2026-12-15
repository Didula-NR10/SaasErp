package com.saaserp.erp.config;

import java.nio.file.*;
import java.time.Duration;
import java.util.Properties;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SslOptions;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/** One immutable authenticated factory per purpose; connections never change AUTH identity. */
public final class ScopedRedisConnections implements AutoCloseable {
    private final Path directory;
    private final Map<String,LettuceConnectionFactory> factories=new ConcurrentHashMap<>();
    private final String host;
    private final int port;
    private final Path ca;

    public ScopedRedisConnections(Path directory,String host,int port,Path ca) {
        this.directory=directory; this.host=host; this.port=port; this.ca=ca;
    }
    public LettuceConnectionFactory connection(String purpose) {
        if (!purpose.matches("auth|limiter|tenant_[0-9a-f-]{36}")) throw new IllegalArgumentException("Redis purpose rejected");
        return factories.computeIfAbsent(purpose,this::create);
    }
    private LettuceConnectionFactory create(String purpose) {
        Properties secret=readPrivate(directory.resolve(purpose+".properties"));
        String user=secret.getProperty("username"), password=secret.getProperty("password");
        if (user==null || !user.equals("hich_"+purpose) || password==null || password.length()<32)
            throw new IllegalStateException("Restricted Redis credential unavailable");
        var server=new RedisStandaloneConfiguration(host,port);
        server.setUsername(user); server.setPassword(password);
        var ssl=SslOptions.builder().trustManager(ca.toFile()).build();
        var client=LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(5))
            .clientOptions(ClientOptions.builder().sslOptions(ssl).build()).useSsl().and().build();
        var factory=new LettuceConnectionFactory(server,client);
        factory.afterPropertiesSet(); factory.start();
        return factory;
    }
    public static Properties readPrivate(Path path) {
        try {
            if (Files.isSymbolicLink(path) || !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw new java.io.IOException();
            var permissions=Files.getPosixFilePermissions(path);
            if (permissions.stream().anyMatch(p->p.name().startsWith("GROUP_")||p.name().startsWith("OTHERS_"))) throw new java.io.IOException();
            var properties=new Properties();
            try(var in=Files.newInputStream(path)){properties.load(in);}
            return properties;
        } catch(java.io.IOException failure) { throw new IllegalStateException("Protected Redis configuration unavailable"); }
    }
    @Override public void close() { factories.values().forEach(LettuceConnectionFactory::destroy); }
}
