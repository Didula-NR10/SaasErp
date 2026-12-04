package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.membership.application.*;
import com.saaserp.erp.platform.membership.domain.*;
import com.saaserp.erp.platform.authorization.application.*;
import com.saaserp.erp.platform.identity.application.*;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.audit.application.SecurityAudit;
import java.time.*;import java.util.*;import org.junit.jupiter.api.Test;
class MembershipCoverageTest {
 AuthorizationService auth=mock(AuthorizationService.class);MembershipRepository repo=mock(MembershipRepository.class);FactorCryptography crypto=mock(FactorCryptography.class);PasswordVerification passwords=mock(PasswordVerification.class);ProtectionRateLimit rate=mock(ProtectionRateLimit.class);StepUpAuthorizationService step=mock(StepUpAuthorizationService.class);DualApprovalService dual=mock(DualApprovalService.class);SecurityAudit audit=mock(SecurityAudit.class);
 MembershipService service=new MembershipService(auth,repo,crypto,passwords,rate,step,dual,audit);
 SessionGrant actor=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);
 @Test void searchAndPaginationRejectWildcardsAndOverflow(){
  for(int[] p:new int[][]{{-1,10},{0,0},{0,101},{Integer.MAX_VALUE,100}}){assertThatIllegalArgumentException().isThrownBy(()->service.members(actor,null,null,null,p[0],p[1]));assertThatIllegalArgumentException().isThrownBy(()->service.invitations(actor,null,p[0],p[1]));}
  for(String query:List.of("%","_","\\","x".repeat(81)))assertThatIllegalArgumentException().isThrownBy(()->service.members(actor,query,null,null,0,10));
  assertThatIllegalArgumentException().isThrownBy(()->service.members(actor,null,null,"INVALID",0,10));verifyNoInteractions(repo);
  service.members(actor," Alice ",MembershipStatus.ACTIVE,"EMPLOYEE",0,10);verify(repo).members(actor.companyId(),"alice",MembershipStatus.ACTIVE,"EMPLOYEE",0,10);
  service.invitations(actor," ",0,10);service.invitations(actor,null,0,10);verify(repo,times(2)).invitations(actor.companyId(),null,0,10);
 }
 @Test void invitationIdempotencyConflictsAndRevocationAreAudited(){
  String key=UUID.randomUUID().toString();when(crypto.digest(anyString())).thenReturn("digest");
  UUID id=UUID.randomUUID();var invitation=new MembershipRepository.Invitation(id,"user@example.test","PENDING",Instant.now().plusSeconds(100));
  when(repo.findInvitationByIdempotency(any(),any(),any())).thenReturn(Optional.of(invitation));assertThat(service.invite(actor," USER@example.test ",key)).isSameAs(invitation);
  assertThatThrownBy(()->service.invite(actor,"other@example.test",key)).isInstanceOf(MembershipService.MembershipConflict.class);
  for(String bad:Arrays.asList(null,"short","!".repeat(16),"x".repeat(129)))assertThatIllegalArgumentException().isThrownBy(()->service.invite(actor,"user@example.test",bad));
  assertThatThrownBy(()->service.revokeInvitation(actor,id)).isInstanceOf(AuthorizationService.AuthorizationDenied.class);verify(audit).record(any());
  when(repo.revokeInvitation(actor,id)).thenReturn(true);service.revokeInvitation(actor,id);
  when(repo.findInvitationByIdempotency(any(),any(),any())).thenReturn(Optional.empty());assertThatThrownBy(()->service.invite(actor,"user@example.test",key)).isInstanceOf(AuthorizationService.AuthorizationDenied.class);
 }
 @Test void invitationAcceptanceRejectsRateLimitsInvalidProofAndWrongTenant(){
  assertThatThrownBy(()->service.acceptInvitation("user@example.test","synthetic-password","x".repeat(43),"tenant.example.test","source")).isInstanceOf(ProtectionRateLimit.Exceeded.class);
  when(rate.allow(anyString(),anyString())).thenReturn(true);
  for(String token:Arrays.asList(null,"short","!".repeat(43)))assertThatThrownBy(()->service.acceptInvitation("user@example.test","synthetic-password",token,"tenant.example.test","source")).isInstanceOf(MembershipService.InvitationDenied.class);
  when(passwords.verify(anyString(),anyString())).thenThrow(new org.springframework.security.authentication.BadCredentialsException("denied"));
  assertThatThrownBy(()->service.acceptInvitation("user@example.test","synthetic-password","x".repeat(43),"tenant.example.test","source")).isInstanceOf(MembershipService.InvitationDenied.class);
  doReturn(new PasswordVerification.Verified(actor.accountId(),1)).when(passwords).verify(anyString(),anyString());
  assertThatThrownBy(()->service.acceptInvitation("user@example.test","synthetic-password","x".repeat(43),"tenant.example.test","source")).isInstanceOf(MembershipService.InvitationDenied.class);
  when(repo.acceptInvitation(any(),eq(actor.accountId()),eq(1L),eq("tenant.example.test"))).thenReturn(true);service.acceptInvitation("user@example.test","synthetic-password","x".repeat(43),"tenant.example.test","source");
 }
 @Test void transitionsBindTargetStatusAndCompanyAndNeverAllowSelfChange(){
  UUID target=UUID.randomUUID(),approval=UUID.randomUUID();
  assertThatThrownBy(()->service.beginTransition(actor,actor.accountId(),MembershipOperation.SUSPEND,MembershipStatus.ACTIVE)).isInstanceOf(AuthorizationService.AuthorizationDenied.class);
  assertThatThrownBy(()->service.beginTransition(actor,target,MembershipOperation.SUSPEND,MembershipStatus.SUSPENDED)).isInstanceOf(AuthorizationService.AuthorizationDenied.class);
  assertThatThrownBy(()->service.beginTransition(actor,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE)).isInstanceOf(AuthorizationService.AuthorizationDenied.class);
  when(repo.status(actor.companyId(),target)).thenReturn(Optional.of(MembershipStatus.SUSPENDED));assertThatThrownBy(()->service.beginTransition(actor,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE)).isInstanceOf(AuthorizationService.AuthorizationDenied.class);
  when(repo.status(actor.companyId(),target)).thenReturn(Optional.of(MembershipStatus.ACTIVE));
  service.beginTransition(actor,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE);verify(step).begin(eq(actor),argThat(i->i.targetId().equals(target.toString())));
  service.verifyTransition(actor,approval,"synthetic-proof");verify(step).verify(actor,approval,"synthetic-proof");
  service.requestTransition(actor,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE,"synthetic-idempotency",approval);verify(dual).request(eq(actor),any(),eq("synthetic-idempotency"),eq(approval));
  service.approveTransition(actor,approval,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE,approval);verify(dual).approve(eq(actor),eq(approval),any(),eq(approval));
  assertThatThrownBy(()->service.applyTransition(actor,approval,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE)).isInstanceOf(AuthorizationService.AuthorizationDenied.class);
  when(repo.transition(eq(actor),eq(target),eq("ACTIVE"),eq("SUSPENDED"),eq("SUSPEND"),eq(approval),any())).thenReturn(true);service.applyTransition(actor,approval,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE);
 }
}
