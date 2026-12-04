package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;import static org.mockito.Mockito.*;
import com.saaserp.erp.platform.identity.infrastructure.PlatformAuthenticatorTrustConfiguration;
import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorMetadataState;
import java.io.*;import java.nio.file.*;import java.time.*;import java.util.*;import org.junit.jupiter.api.Test;import org.junit.jupiter.api.io.TempDir;
class TrustCoverageTest {
 @TempDir Path temp;
 InputStream bounded(InputStream input)throws Exception{var type=Class.forName("com.saaserp.erp.platform.identity.infrastructure.PlatformAuthenticatorTrustConfiguration$BoundedInputStream");var constructor=type.getDeclaredConstructor(InputStream.class);constructor.setAccessible(true);return (InputStream)constructor.newInstance(input);}
 @Test void metadataStreamsEnforceExactSizeLimitAndCloseAtEnd()throws Exception{
  int limit=16*1024*1024;
  try(var input=bounded(new ByteArrayInputStream(new byte[limit]))){byte[] block=new byte[8192];assertThat(input.read(block,0,0)).isZero();long read=0;for(int n;(n=input.read(block))>=0;)read+=n;assertThat(read).isEqualTo(limit);}
  try(var input=bounded(new ByteArrayInputStream(new byte[limit+1]))){assertThat(input.readNBytes(limit)).hasSize(limit);assertThatIOException().isThrownBy(input::read);}
  try(var input=bounded(new ByteArrayInputStream(new byte[limit+1]))){assertThat(input.readNBytes(limit)).hasSize(limit);assertThatIOException().isThrownBy(()->input.read(new byte[1]));}
  try(var input=bounded(new ByteArrayInputStream(new byte[]{7}))){assertThat(input.read()).isEqualTo(7);assertThat(input.read()).isEqualTo(-1);}
  var source=mock(InputStream.class);when(source.read(org.mockito.ArgumentMatchers.any(byte[].class),org.mockito.ArgumentMatchers.anyInt(),org.mockito.ArgumentMatchers.anyInt())).thenReturn(-1);
  try(var input=bounded(source)){assertThat(input.read(new byte[4])).isEqualTo(-1);verify(source).close();}
 }
 @Test void trustConfigurationFailsClosedForMissingOrMalformedRoot()throws Exception{
  var state=mock(PlatformAuthenticatorMetadataState.class);
  var unavailable=PlatformAuthenticatorTrustConfiguration.create(null,state,Clock.systemUTC());
  assertThat(unavailable.trustAnchors().find(new byte[]{1})).isEmpty();assertThat(unavailable.webAuthnManager()).isNotNull();
  assertThatIllegalStateException().isThrownBy(()->PlatformAuthenticatorTrustConfiguration.create(temp.resolve("missing").toString(),state,Clock.systemUTC()));
  Path invalid=temp.resolve("invalid.pem");Files.writeString(invalid,"not a certificate");assertThatIllegalStateException().isThrownBy(()->PlatformAuthenticatorTrustConfiguration.create(invalid.toString(),state,Clock.systemUTC()));
  Path empty=temp.resolve("empty.pem");Files.writeString(empty,"");assertThatIllegalArgumentException().isThrownBy(()->PlatformAuthenticatorTrustConfiguration.create(empty.toString(),state,Clock.systemUTC()));
  var configured=PlatformAuthenticatorTrustConfiguration.create("target/generated-test-resources/administrator-authenticator/root.pem",state,Clock.systemUTC());assertThat(configured.policy()).isSameAs(configured.trustAnchors());assertThat(configured.webAuthnManager()).isNotNull();
 }
 @Test void metadataClientRejectsUnexpectedOriginWithoutNetwork()throws Exception{
  var type=Class.forName("com.saaserp.erp.platform.identity.infrastructure.PlatformAuthenticatorTrustConfiguration$BoundedMdsHttpClient");var constructor=type.getDeclaredConstructor();constructor.setAccessible(true);var client=(com.webauthn4j.metadata.HttpClient)constructor.newInstance();
  assertThatThrownBy(()->client.fetch("https://attacker.example.test/")).isInstanceOf(com.webauthn4j.metadata.exception.MDSException.class);
 }
}
