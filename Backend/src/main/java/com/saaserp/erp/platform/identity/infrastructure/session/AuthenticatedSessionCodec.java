package com.saaserp.erp.platform.identity.infrastructure.session;

import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.identity.domain.PlatformSessionPrincipal;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.security.web.csrf.DefaultCsrfToken;

/** Closed binary format: authenticated envelopes never invoke Java or polymorphic deserialization. */
public final class AuthenticatedSessionCodec {
    public static final int MAX_ATTRIBUTE_BYTES = 16 * 1024;
    public static final int MAX_SESSION_BYTES = 128 * 1024;
    public static final int MAX_FIELDS = 64;
    private static final int VERSION = 2;
    private final Map<String, byte[]> keys;
    private final String active;
    private final Class<? extends PlatformSessionPrincipal> platformType;
    private final PlatformPrincipalFactory platformFactory;
    @FunctionalInterface public interface PlatformPrincipalFactory {
        PlatformSessionPrincipal create(UUID sessionId,UUID accountId,String binding,String hostname);
    }

    public AuthenticatedSessionCodec(String active, Map<String, byte[]> keys,
            Class<? extends PlatformSessionPrincipal> platformType, PlatformPrincipalFactory platformFactory) {
        this.platformType=Objects.requireNonNull(platformType);
        this.platformFactory=Objects.requireNonNull(platformFactory);
        if (active == null || !active.matches("[a-zA-Z0-9_-]{1,32}") || !keys.containsKey(active))
            throw invalid();
        Map<String,byte[]> copy = new HashMap<>();
        keys.forEach((id,key) -> {
            if (!id.matches("[a-zA-Z0-9_-]{1,32}") || key.length != 32) throw invalid();
            copy.put(id, key.clone());
        });
        this.keys = Collections.unmodifiableMap(copy);
        this.active = active;
    }

    public byte[] encode(String namespace, String session, String attribute, Object value) {
        try {
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            out.writeByte(VERSION); out.writeUTF(active);
            write(out, value, 0); out.flush();
            byte[] body = bytes.toByteArray();
            if (body.length + 32 > MAX_ATTRIBUTE_BYTES) throw invalid();
            bytes.write(tag(keys.get(active), namespace, session, attribute, body));
            return bytes.toByteArray();
        } catch (IOException failure) { throw invalid(); }
    }

    public Object decode(String namespace, String session, String attribute, byte[] envelope) {
        if (envelope == null || envelope.length < 36 || envelope.length > MAX_ATTRIBUTE_BYTES) throw invalid();
        try {
            byte[] body = Arrays.copyOf(envelope, envelope.length - 32);
            var in = new DataInputStream(new ByteArrayInputStream(body));
            if (in.readUnsignedByte() != VERSION) throw invalid();
            // Only the bounded fixed envelope header is inspected before authentication.
            String id = in.readUTF();
            if (!id.matches("[a-zA-Z0-9_-]{1,32}")) throw invalid();
            byte[] key = keys.get(id);
            if (key == null || !MessageDigest.isEqual(tag(key,namespace,session,attribute,body),
                    Arrays.copyOfRange(envelope, body.length, envelope.length))) throw invalid();
            Object value = read(in, 0);
            if (in.available() != 0) throw invalid();
            return value;
        } catch (IOException | IllegalArgumentException failure) { throw invalid(); }
    }

    private static byte[] tag(byte[] key, String namespace, String session, String attribute, byte[] body) {
        try {
            var mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key,"HmacSHA256"));
            for (String context : List.of("hich.session.v2",namespace,session,attribute)) {
                byte[] text = context.getBytes(StandardCharsets.UTF_8);
                mac.update(java.nio.ByteBuffer.allocate(4).putInt(text.length).array()); mac.update(text);
            }
            return mac.doFinal(body);
        } catch (java.security.GeneralSecurityException failure) { throw new IllegalStateException("Session authentication unavailable"); }
    }

    private void write(DataOutputStream out, Object v, int depth) throws IOException {
        if (depth > 3) throw invalid();
        if (v == null) { out.writeByte(0); }
        else if (v.getClass() == String.class) { out.writeByte(1); out.writeUTF((String)v); }
        else if (v.getClass() == UUID.class) { out.writeByte(2); uuid(out,(UUID)v); }
        else if (v.getClass() == Long.class) { out.writeByte(3); out.writeLong((Long)v); }
        else if (v.getClass() == Integer.class) { out.writeByte(4); out.writeInt((Integer)v); }
        else if (v.getClass() == Boolean.class) { out.writeByte(5); out.writeBoolean((Boolean)v); }
        else if (v.getClass() == DefaultCsrfToken.class) {
            var csrf=(DefaultCsrfToken)v; out.writeByte(6); out.writeUTF(csrf.getHeaderName());
            out.writeUTF(csrf.getParameterName()); out.writeUTF(csrf.getToken());
        } else if (v.getClass() == SessionGrant.class) {
            var g=(SessionGrant)v; out.writeByte(7); uuid(out,g.id()); uuid(out,g.accountId()); uuid(out,g.companyId());
            out.writeUTF(g.hostname()); out.writeLong(g.accountVersion()); out.writeLong(g.membershipVersion());
            out.writeLong(g.companyVersion()); out.writeLong(g.issuedAt().getEpochSecond()); out.writeInt(g.issuedAt().getNano());
            out.writeBoolean(g.privileged()); out.writeUTF(g.assurance());
        } else if (v.getClass() == platformType) {
            var p=(PlatformSessionPrincipal)v; out.writeByte(8); uuid(out,p.sessionId()); uuid(out,p.accountId());
            out.writeUTF(p.sessionBindingDigest()); out.writeUTF(p.hostname());
        } else if (v.getClass() == SecurityContextImpl.class) {
            var auth=((SecurityContextImpl)v).getAuthentication(); out.writeByte(9);
            out.writeBoolean(auth != null);
            if (auth != null) {
                if (auth.getClass() != UsernamePasswordAuthenticationToken.class || !auth.isAuthenticated()
                        || auth.getCredentials() != null || auth.getAuthorities().size() != 1) throw invalid();
                Object principal=auth.getPrincipal();
                String role = principal instanceof SessionGrant ? "COMPANY_SESSION"
                    : principal != null && principal.getClass() == platformType ? "PLATFORM_SESSION" : "";
                if (role.isEmpty() || !auth.getAuthorities().iterator().next().getAuthority().equals(role)) throw invalid();
                write(out,principal,depth+1);
                Object details=auth.getDetails();
                if (details==null) out.writeByte(0);
                else if (details.getClass()==WebAuthenticationDetails.class) {
                    out.writeByte(1);var d=(WebAuthenticationDetails)details;
                    write(out,d.getRemoteAddress(),depth+1);write(out,d.getSessionId(),depth+1);
                } else if (details.getClass()==String.class && principal instanceof SessionGrant grant
                        && details.equals(grant.hostname())) {
                    out.writeByte(2);out.writeUTF((String)details);
                } else throw invalid();
            }
        } else throw invalid();
    }

    private Object read(DataInputStream in, int depth) throws IOException {
        if (depth > 3) throw invalid();
        return switch(in.readUnsignedByte()) {
            case 0 -> null;
            case 1 -> in.readUTF();
            case 2 -> uuid(in);
            case 3 -> in.readLong();
            case 4 -> in.readInt();
            case 5 -> in.readBoolean();
            case 6 -> new DefaultCsrfToken(in.readUTF(),in.readUTF(),in.readUTF());
            case 7 -> new SessionGrant(uuid(in),uuid(in),uuid(in),in.readUTF(),in.readLong(),in.readLong(),in.readLong(),
                java.time.Instant.ofEpochSecond(in.readLong(),in.readInt()),in.readBoolean(),in.readUTF());
            case 8 -> {
                var principal=platformFactory.create(uuid(in),uuid(in),in.readUTF(),in.readUTF());
                if(principal==null || principal.getClass()!=platformType) throw invalid();
                yield principal;
            }
            case 9 -> {
                var context = new SecurityContextImpl();
                if (in.readBoolean()) {
                    Object principal=read(in,depth+1);
                    String role=principal instanceof SessionGrant ? "COMPANY_SESSION"
                        : principal != null && principal.getClass() == platformType ? "PLATFORM_SESSION" : "";
                    if (role.isEmpty()) throw invalid();
                    var auth=UsernamePasswordAuthenticationToken.authenticated(principal,null,List.of(new SimpleGrantedAuthority(role)));
                    switch(in.readUnsignedByte()) {
                        case 0 -> { }
                        case 1 -> {
                            Object remote=read(in,depth+1), session=read(in,depth+1);
                            if (!(remote instanceof String) || (session != null && !(session instanceof String))) throw invalid();
                            auth.setDetails(new WebAuthenticationDetails((String)remote,(String)session));
                        }
                        case 2 -> {
                            String hostname=in.readUTF();
                            if (!(principal instanceof SessionGrant grant) || !hostname.equals(grant.hostname())) throw invalid();
                            auth.setDetails(hostname);
                        }
                        default -> throw invalid();
                    }
                    context.setAuthentication(auth);
                }
                yield context;
            }
            default -> throw invalid();
        };
    }
    private static void uuid(DataOutputStream out,UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits());
    }
    private static UUID uuid(DataInputStream in) throws IOException { return new UUID(in.readLong(),in.readLong()); }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Session payload rejected"); }
}
