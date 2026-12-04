package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;import static org.mockito.Mockito.*;import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.identity.api.AccountProtectionController;
import com.saaserp.erp.platform.identity.application.*;import com.saaserp.erp.platform.identity.domain.SessionGrant;import com.saaserp.erp.platform.audit.application.SecurityAudit;
import java.time.*;import java.util.*;import org.junit.jupiter.api.*;import org.springframework.mock.web.*;import org.springframework.security.core.context.SecurityContextHolder;import tools.jackson.databind.ObjectMapper;
class ProtectionApiCoverageTest {
 AccountProtectionService service=mock(AccountProtectionService.class);FactorCryptography crypto=mock(FactorCryptography.class);ProtectionRateLimit rate=mock(ProtectionRateLimit.class);IdentityRepository identities=mock(IdentityRepository.class);
 AccountProtectionController controller=new AccountProtectionController(service,crypto,rate,identities,new ObjectMapper(),mock(SecurityAudit.class));MockHttpServletRequest request=new MockHttpServletRequest();MockHttpServletResponse response=new MockHttpServletResponse();UUID transaction=UUID.randomUUID();
 @BeforeEach void setup(){request.addHeader("Host","tenant.example.test");when(rate.allow(any(),any())).thenReturn(true);when(crypto.randomToken()).thenReturn("synthetic-binding");when(service.start(any(),any(),any(),any())).thenReturn(transaction);}
 @AfterEach void clear(){SecurityContextHolder.clearContext();}
 void start(){controller.start(new AccountProtectionController.PasswordStart("user@example.test","synthetic-password"),request,response);}
 @Test void transactionBindingIsRequiredAndRateLimitsPrecedeProofVerification(){
  assertThatThrownBy(()->controller.authenticationOptions(request)).isInstanceOf(ProtectionFailure.class);start();
  when(service.options(transaction,"synthetic-binding","tenant.example.test",false)).thenReturn(new AccountProtectionService.Challenge(transaction,"{}"));assertThat(controller.authenticationOptions(request).challengeId()).isEqualTo(transaction);
  when(rate.allow(any(),any())).thenReturn(false);assertThatThrownBy(()->controller.verify(new AccountProtectionController.Code("123456"),request)).isInstanceOf(ProtectionRateLimit.Exceeded.class);verify(service,never()).totp(any(),any(),any(),any(),anyBoolean());
 }
 @Test void factorOperationsBindTransactionHostAndRotateOrClearSessionState(){
  start();String initial=request.getSession().getId();
  when(service.options(transaction,"synthetic-binding","tenant.example.test",true)).thenReturn(new AccountProtectionService.Challenge(transaction,"{}"));assertThat(controller.registrationOptions(request).publicKey().isObject()).isTrue();
  controller.register(new AccountProtectionController.WebAuthnReply(transaction,"synthetic-proof"),request);assertThat(request.getSession().getId()).isNotEqualTo(initial);
  controller.authenticate(new AccountProtectionController.WebAuthnReply(transaction,"synthetic-proof"),request);verify(service).webauthn(transaction,"synthetic-binding","tenant.example.test",transaction,"synthetic-proof",false);
  controller.confirm(new AccountProtectionController.Code("123456"),request);controller.verify(new AccountProtectionController.Code("123456"),request);verify(service).totp(transaction,"synthetic-binding","tenant.example.test","123456",true);verify(service).totp(transaction,"synthetic-binding","tenant.example.test","123456",false);
  when(service.enrollTotp(any(),any(),any())).thenReturn("synthetic-provisioning");assertThat(controller.enroll(request).toString()).doesNotContain("synthetic-provisioning");
  when(service.recoveryCodes(any(),any(),any())).thenReturn(List.of("synthetic-recovery"));assertThat(controller.codes(request).toString()).doesNotContain("synthetic-recovery");
  controller.recover(new AccountProtectionController.Code("synthetic-recovery"),request);controller.factors(request);controller.remove(new AccountProtectionController.CredentialRemoval("credential-id"),request);controller.password(new AccountProtectionController.PasswordChange("old","new"),request);controller.revoke(request);
  verify(service).changePassword(transaction,"synthetic-binding","tenant.example.test","old","new");controller.cancel(request);assertThatThrownBy(()->controller.factors(request)).isInstanceOf(ProtectionFailure.class);
 }
 @Test void emailTokenPurposesAreSeparateAndFinishInstallsNativeSession(){
  controller.requestEmail(new AccountProtectionController.Email("user@example.test"),request);controller.requestReset(new AccountProtectionController.Email("user@example.test"),request);controller.requestEnrollment(new AccountProtectionController.Email("user@example.test"),request);
  for(String purpose:List.of("EMAIL_VERIFY","PASSWORD_RESET","MFA_ENROLL"))verify(service).requestToken("user@example.test","tenant.example.test",purpose);
  controller.approveEnrollment(new AccountProtectionController.Code("synthetic-code"),request);controller.email(new AccountProtectionController.Code("synthetic-code"),request);controller.reset(new AccountProtectionController.PasswordReset("synthetic-code","new"),request);verify(service).resetPassword("synthetic-code","tenant.example.test","new");
  start();var grant=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);when(service.finish(transaction,"synthetic-binding","tenant.example.test")).thenReturn(grant);controller.finish(request,response);assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isSameAs(grant);assertThat(request.getSession().getMaxInactiveInterval()).isEqualTo(1800);assertThatThrownBy(()->controller.factors(request)).isInstanceOf(ProtectionFailure.class);
 }
}
