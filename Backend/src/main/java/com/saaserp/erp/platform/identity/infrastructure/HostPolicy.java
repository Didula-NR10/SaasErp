package com.saaserp.erp.platform.identity.infrastructure;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.stream.Collectors;

/** Canonical external origins are operator configuration, never inferred from forwarded headers. */
public final class HostPolicy {
    private final Map<String, String> origins;
    private final com.saaserp.erp.platform.identity.application.PublishedTenantHosts published;
    public HostPolicy(String configuredOrigins) { this(configuredOrigins, host -> false); }
    public HostPolicy(String configuredOrigins, com.saaserp.erp.platform.identity.application.PublishedTenantHosts published) {
        this.published=java.util.Objects.requireNonNull(published);
        origins = Arrays.stream(configuredOrigins.split(",")).filter(s -> !s.isBlank()).map(String::strip)
            .collect(Collectors.toUnmodifiableMap(HostPolicy::hostname, s -> s));
    }
    private static String hostname(String origin) {
        URI uri = URI.create(origin);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getPort() != -1
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !uri.getRawPath().isEmpty() || !origin.equals("https://" + uri.getHost())
                || !validHostname(uri.getHost())) {
            throw new IllegalArgumentException("Only canonical HTTPS origins without ports are allowed");
        }
        return uri.getHost();
    }
    private static boolean validHostname(String host) {
        boolean previousSeparator = true;
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') previousSeparator = false;
            else if ((c == '.' || c == '-') && !previousSeparator) previousSeparator = true;
            else return false;
        }
        return !previousSeparator;
    }
    public String requireHost(HttpServletRequest request) {
        var headers = Collections.list(request.getHeaders("Host"));
        if (headers.size() != 1 || !request.isSecure()) {
            throw new IllegalArgumentException("Invalid host");
        }
        // Forwarded headers have no authority. The connector itself must see TLS and canonical Host.
        String host = headers.getFirst();
        String expectedOrigin=origins.get(host);
        if(expectedOrigin==null) {
            try {
                if(host.length()>253 || !validHostname(host) || Arrays.stream(host.split("\\.")).anyMatch(label -> label.length()>63) || !published.approved(host)) throw new IllegalArgumentException("Invalid host");
                expectedOrigin="https://"+host;
            } catch(RuntimeException unavailable) { throw new IllegalArgumentException("Invalid host"); }
        }
        var origin = Collections.list(request.getHeaders("Origin"));
        boolean safe = request.getMethod().equals("GET") || request.getMethod().equals("HEAD")
            || request.getMethod().equals("OPTIONS");
        if (origin.size() > 1 || (!safe && origin.size() != 1)
                || (!origin.isEmpty() && !expectedOrigin.equals(origin.getFirst()))) {
            throw new IllegalArgumentException("Invalid origin");
        }
        return host;
    }
}
