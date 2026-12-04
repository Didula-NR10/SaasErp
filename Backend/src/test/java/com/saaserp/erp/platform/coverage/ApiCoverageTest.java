package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.catalog.api.*;
import com.saaserp.erp.platform.catalog.application.*;
import com.saaserp.erp.platform.authorization.application.*;
import com.saaserp.erp.platform.authorization.domain.*;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.membership.api.*;
import com.saaserp.erp.platform.membership.application.*;
import com.saaserp.erp.platform.membership.domain.*;
import java.time.*;import java.util.*;import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import tools.jackson.databind.ObjectMapper;
class ApiCoverageTest {
 @Test void catalogueErrorsMapSqlStatesWithoutExposingDatabaseDetails(){
  var handler=new CatalogApiExceptionHandler();
  for(Object[] c:new Object[][]{{"40001",409,"CATALOG_CONCURRENT_CHANGE"},{"23505",409,"CATALOG_CONCURRENT_CHANGE"},{"42501",403,"PLATFORM_AUTHORIZATION_REQUIRED"},{"P0002",404,"CATALOG_RESOURCE_NOT_FOUND"},{"22023",400,"INVALID_CATALOG_CONFIGURATION"},{"23514",400,"INVALID_CATALOG_CONFIGURATION"},{"55000",409,"CATALOG_VERSION_IMMUTABLE"},{"08006",503,"CATALOG_UNAVAILABLE"}}){
   var result=handler.databaseFailure(new org.springframework.dao.DataAccessResourceFailureException("private database diagnostic",new RuntimeException(new java.sql.SQLException("private",(String)c[0]))));assertThat(result.getStatusCode().value()).isEqualTo(c[1]);assertThat(result.getBody()).containsExactlyEntriesOf(Map.of("code",(String)c[2]));
  }
  assertThat(handler.databaseFailure(new org.springframework.dao.DataAccessResourceFailureException("private")).getStatusCode().value()).isEqualTo(503);
  assertThat(handler.invalidRequest(new IllegalArgumentException()).getStatusCode().value()).isEqualTo(400);
  assertThat(handler.invalidDto(null).getStatusCode().value()).isEqualTo(400);
  assertThat(handler.forbiddenOrMissing(new CatalogService.CatalogProductNotFound()).getStatusCode().value()).isEqualTo(404);
  assertThat(handler.forbiddenOrMissing(new PlatformCatalogController.PlatformSessionRequired()).getStatusCode().value()).isEqualTo(403);
  assertThat(handler.forbiddenOrMissing(new PlatformAuthorizationService.PlatformAuthorizationDenied()).getStatusCode().value()).isEqualTo(403);
  assertThat(handler.stepUpRequired(new CatalogService.PlatformStepUpRequired()).getStatusCode().value()).isEqualTo(403);
  var unexpected=new IllegalStateException();assertThatThrownBy(()->handler.forbiddenOrMissing(unexpected)).isSameAs(unexpected);
 }
 @Test void catalogueControllerRejectsNonPlatformPrincipalsAndHashesIdempotency(){
  var service=mock(CatalogService.class);var controller=new PlatformCatalogController(service,new ObjectMapper());
  assertThatThrownBy(()->controller.products(null,1,10)).isInstanceOf(PlatformCatalogController.PlatformSessionRequired.class);
  var wrong=UsernamePasswordAuthenticationToken.authenticated("customer",null,List.of());assertThatThrownBy(()->controller.plans(wrong,null,1,10)).isInstanceOf(PlatformCatalogController.PlatformSessionRequired.class);
  var session=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"platform.example.test");var auth=UsernamePasswordAuthenticationToken.authenticated(session,null,List.of());UUID id=UUID.randomUUID();
  for(String key:Arrays.asList(null,"short","!".repeat(20)))assertThatIllegalArgumentException().isThrownBy(()->controller.createDraft(auth,id,key,new CatalogDtos.CreateDraftRequest(1)));
  when(service.createDraftVersion(eq(session),eq(id),eq(1),any())).thenReturn(id);
  assertThat(controller.createDraft(auth,id,"synthetic-idempotency",new CatalogDtos.CreateDraftRequest(1))).containsEntry("versionId",id);
  verify(service).createDraftVersion(eq(session),eq(id),eq(1),argThat(d->d.matches("[a-f0-9]{64}")&&!d.equals("synthetic-idempotency")));
  controller.publish(auth,id,new CatalogDtos.StepUpRequest(id));controller.retire(auth,id,new CatalogDtos.StepUpRequest(id));verify(service).publishVersion(session,id,id);verify(service).retireVersion(session,id,id);
 }
 @Test void membershipControllerKeepsActorTargetAndApprovalBindingsSeparate(){
  var membership=mock(MembershipService.class);var roles=mock(CompanyRoleAssignmentService.class);var controller=new CompanyMembershipController(membership,roles,new ObjectMapper());
  SessionGrant actor=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);UUID target=UUID.randomUUID(),approval=UUID.randomUUID(),proof=UUID.randomUUID();
  var counts=new MembershipRepository.Counts(1,0,0,0,1);
  when(membership.members(actor,null,null,null,0,10)).thenReturn(new MembershipRepository.Page<>(List.of(new MembershipRepository.Member(target,"user@example.test","EMPLOYEE",MembershipStatus.ACTIVE,true,false)),0,10,1,counts));
  assertThat(controller.members(actor,null,null,null,0,10).items().getFirst().accountId()).isEqualTo(target);
  var invitation=new MembershipRepository.Invitation(approval,"user@example.test","PENDING",Instant.now().plusSeconds(60));
  when(membership.invitations(actor,null,0,10)).thenReturn(new MembershipRepository.Page<>(List.of(invitation),0,10,1,counts));
  assertThat(controller.invitations(actor,null,0,10).items().getFirst().invitationId()).isEqualTo(approval);
  when(membership.invite(actor,"user@example.test","synthetic-idempotency")).thenReturn(invitation);
  assertThat(controller.invite(actor,new CompanyMembershipController.InviteRequest("user@example.test"),"synthetic-idempotency").deliveryStatus()).isEqualTo("queued");
  controller.revoke(actor,approval);verify(membership).revokeInvitation(actor,approval);
  var request=new org.springframework.mock.web.MockHttpServletRequest();request.addHeader("Host","tenant.example.test");request.setRemoteAddr("192.0.2.1");
  controller.accept(new CompanyMembershipController.AcceptInvitationRequest("user@example.test","synthetic-password","synthetic-token"),request);verify(membership).acceptInvitation("user@example.test","synthetic-password","synthetic-token","tenant.example.test","192.0.2.1");
  var challenge=new StepUpAuthorizationService.Challenge(proof,"{\"challenge\":\"public-options\"}");
  when(membership.beginTransition(actor,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE)).thenReturn(challenge);
  assertThat(controller.beginTransition(actor,target,new CompanyMembershipController.TransitionRequest(MembershipOperation.SUSPEND,MembershipStatus.ACTIVE)).id()).isEqualTo(proof);
  when(roles.beginRequest(actor,target,CompanyRole.MANAGER)).thenReturn(challenge);when(roles.beginApproval(actor,target,CompanyRole.MANAGER)).thenReturn(challenge);
  assertThat(controller.beginRoleChange(actor,target,new CompanyMembershipController.RoleRequest(CompanyRole.MANAGER)).id()).isEqualTo(proof);
  assertThat(controller.beginRoleApproval(actor,target,approval,new CompanyMembershipController.RoleRequest(CompanyRole.MANAGER)).id()).isEqualTo(proof);
  var role=new CompanyMembershipController.RoleApprovalRequest(CompanyRole.MANAGER,proof);
  when(roles.request(actor,target,CompanyRole.MANAGER,"synthetic-idempotency",proof)).thenReturn(approval);
  assertThat(controller.requestRoleChange(actor,target,role,"synthetic-idempotency").approvalId()).isEqualTo(approval);
  var transition=new CompanyMembershipController.TransitionApprovalRequest(MembershipOperation.SUSPEND,MembershipStatus.ACTIVE,proof);
  when(membership.requestTransition(actor,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE,"synthetic-idempotency",proof)).thenReturn(approval);
  assertThat(controller.requestTransition(actor,target,transition,"synthetic-idempotency").approvalId()).isEqualTo(approval);
  controller.verifyTransition(actor,target,proof,new CompanyMembershipController.CredentialRequest("synthetic-proof"));verify(membership).verifyTransition(actor,proof,"synthetic-proof");
  controller.approveTransition(actor,target,approval,transition);verify(membership).approveTransition(actor,approval,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE,proof);
  controller.applyTransition(actor,target,approval,new CompanyMembershipController.TransitionSelection(MembershipOperation.SUSPEND,MembershipStatus.ACTIVE));verify(membership).applyTransition(actor,approval,target,MembershipOperation.SUSPEND,MembershipStatus.ACTIVE);
  controller.verifyRoleChange(actor,proof,target,new CompanyMembershipController.CredentialRequest("synthetic-proof"));controller.verifyRoleApproval(actor,target,approval,proof,new CompanyMembershipController.CredentialRequest("synthetic-proof"));verify(roles,times(2)).verifyStepUp(actor,proof,"synthetic-proof");
  controller.approveRoleChange(actor,target,approval,role);verify(roles).approve(actor,approval,target,CompanyRole.MANAGER,proof);
  controller.applyRoleChange(actor,target,approval,new CompanyMembershipController.RoleRequest(CompanyRole.MANAGER));verify(roles).assign(actor,approval,target,CompanyRole.MANAGER);
  assertThat(new CompanyMembershipController.CredentialRequest("private").toString()).doesNotContain("private");assertThat(new CompanyMembershipController.AcceptInvitationRequest("email","private","private").toString()).doesNotContain("private");
 }
}
