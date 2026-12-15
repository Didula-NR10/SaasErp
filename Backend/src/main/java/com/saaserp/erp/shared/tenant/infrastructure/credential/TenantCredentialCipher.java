package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import java.util.Objects;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import com.saaserp.erp.shared.tenant.application.credential.*;

/** JCE authenticated encryption; purpose and key custody are fixed at construction. */
public final class TenantCredentialCipher {
    private final CredentialKeys keys;
    private final Clock clock;
    public TenantCredentialCipher(CredentialKeys keys, Clock clock) {
        this.keys = Objects.requireNonNull(keys); this.clock = Objects.requireNonNull(clock);
    }
    public CredentialBinding.Purpose purpose() { return keys.purpose(); }
    public EncryptedCredential seal(CredentialBinding binding, CredentialSecret secret) {
        byte[] plaintext = null; char[] chars = null;
        try {
            validate(binding); String version = keys.activeVersion();
            byte[] nonce = keys.reserveNonce(version);
            if (nonce == null || nonce.length != 12) throw rejected();
            chars = secret.copy();
            ByteBuffer bytes = StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(chars));
            plaintext = new byte[bytes.remaining()]; bytes.get(plaintext);
            if (bytes.hasArray()) Arrays.fill(bytes.array(), (byte) 0);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(version), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(aad(binding, version));
            return new EncryptedCredential(binding, version, nonce, cipher.doFinal(plaintext));
        } catch (Exception failure) { throw rejected(); }
        finally { if (plaintext != null) Arrays.fill(plaintext, (byte) 0); if (chars != null) Arrays.fill(chars, '\0'); }
    }
    public CredentialSecret open(EncryptedCredential envelope, CredentialBinding expected) {
        byte[] plaintext = null; char[] chars = null;
        try {
            validate(expected);
            if (envelope == null || !expected.equals(envelope.binding())) throw rejected();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(envelope.keyVersion()), new GCMParameterSpec(128, envelope.nonce()));
            cipher.updateAAD(aad(expected, envelope.keyVersion()));
            plaintext = cipher.doFinal(envelope.ciphertext());
            CharBuffer decoded = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(plaintext));
            chars = new char[decoded.remaining()]; decoded.get(chars);
            if (decoded.hasArray()) Arrays.fill(decoded.array(), '\0');
            return new CredentialSecret(chars);
        } catch (Exception failure) { throw rejected(); }
        finally { if (plaintext != null) Arrays.fill(plaintext, (byte) 0); if (chars != null) Arrays.fill(chars, '\0'); }
    }
    private javax.crypto.SecretKey key(String version) {
        javax.crypto.SecretKey key=keys.resolve(version);
        if(key==null||!"AES".equals(key.getAlgorithm()))throw rejected();
        byte[] encoded=key.getEncoded();
        try{if(encoded!=null&&encoded.length!=32)throw rejected();}
        finally{if(encoded!=null)Arrays.fill(encoded,(byte)0);}
        return key;
    }
    private void validate(CredentialBinding binding) {
        if (binding == null || !binding.database().equals(keys.database()) || binding.purpose() != keys.purpose()
                || !clock.instant().isBefore(binding.expiresAt())) throw rejected();
    }
    private static byte[] aad(CredentialBinding b, String version) throws IOException {
        try (var bytes = new ByteArrayOutputStream(); var out = new DataOutputStream(bytes)) {
            out.writeInt(1); out.writeUTF(b.database()); out.writeUTF(b.tenant().toString());
            out.writeUTF(b.purpose().name()); out.writeUTF(b.login()); out.writeLong(b.generation());
            out.writeLong(b.expiresAt().getEpochSecond()); out.writeInt(b.expiresAt().getNano());
            out.writeUTF(version); out.flush(); return bytes.toByteArray();
        }
    }
    private static IllegalStateException rejected() { return new IllegalStateException("Tenant credential unavailable"); }
}
