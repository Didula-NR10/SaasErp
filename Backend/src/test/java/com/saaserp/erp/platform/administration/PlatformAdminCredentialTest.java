package com.saaserp.erp.platform.administration;
import com.saaserp.erp.platform.administration.PlatformAdminLoginService.Credential;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class PlatformAdminCredentialTest {
    private Credential create(byte[] raw,byte[] key,byte[] attestation,byte[] client) { return new Credential(raw, "diagnostic-marker", key, null, 1, attestation, client); }
    @Test void contentEqualityHashAndRedaction() {
        var a=create(new byte[]{1},new byte[]{2},new byte[]{3},new byte[]{4});
        var b=create(new byte[]{1},new byte[]{2},new byte[]{3},new byte[]{4});
        assertThat(a).isEqualTo(b);assertThat(a.hashCode()).isEqualTo(b.hashCode());
        assertThat(a).isNotEqualTo(create(new byte[]{9},new byte[]{2},new byte[]{3},new byte[]{4}));
        assertThat(a.toString()).isEqualTo("Credential[REDACTED]");
        assertThat(a).isNotEqualTo(null).isNotEqualTo("other");
    }
    @Test void everyArrayIsDefensivelyCopiedAndNullRemainsNull() {
        byte[] raw={1},key={2},attestation={3},client={4};
        var c=create(raw,key,attestation,client);
        raw[0]=9;key[0]=9;attestation[0]=9;client[0]=9;
        assertThat(c.rawId()).containsExactly((byte)1);assertThat(c.publicKey()).containsExactly((byte)2);
        assertThat(c.attestation()).containsExactly((byte)3);assertThat(c.clientData()).containsExactly((byte)4);
        c.rawId()[0]=8;c.publicKey()[0]=8;c.attestation()[0]=8;c.clientData()[0]=8;
        assertThat(c).isEqualTo(create(new byte[]{1},new byte[]{2},new byte[]{3},new byte[]{4}));
        var empty=create(null,null,null,null);
        assertThat(empty.rawId()).isNull();assertThat(empty.publicKey()).isNull();
        assertThat(empty.attestation()).isNull();assertThat(empty.clientData()).isNull();
        assertThat(empty).isEqualTo(create(null,null,null,null));
    }
}
