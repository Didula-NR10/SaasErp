package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;import static org.mockito.Mockito.*;import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.support.*;import com.saaserp.erp.platform.operations.*;import com.saaserp.erp.platform.administration.PlatformCustomerAdminController;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.time.*;import java.util.*;import org.junit.jupiter.api.Test;import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;import org.springframework.jdbc.core.JdbcTemplate;
class ManagementApiCoverageTest {
 PlatformSessionContext session=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"platform.example.test");
 org.springframework.security.core.Authentication auth=UsernamePasswordAuthenticationToken.authenticated(session,null,List.of());UUID id=UUID.randomUUID();
 @Test void supportRoutesKeepCustomerAndPlatformActorsSeparate(){
  var service=mock(SupportService.class);var controller=new SupportController(service);var actor=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);
  for(var invalid:Arrays.asList(null,UsernamePasswordAuthenticationToken.authenticated(actor,null,List.of())))assertThatIllegalStateException().isThrownBy(()->controller.platformList(invalid,null,null,null,0,10));verifyNoInteractions(service);
  when(service.create(actor,"subject","ACCOUNT","body",null)).thenReturn(id);assertThat(controller.create(actor,new SupportController.CreateRequest("subject","ACCOUNT","body",null))).containsEntry("ticketId",id);
  controller.customerList(actor,1,10);controller.customerReplies(actor,id);verify(service).customerList(actor,1,10);verify(service).customerReplies(actor,id);
  when(service.customerReply(actor,id,2,"body")).thenReturn(id);assertThat(controller.customerReply(actor,id,new SupportController.CustomerReplyRequest(2,"body"))).containsEntry("replyId",id);
  controller.platformList(auth,"OPEN","HIGH",id,0,10);verify(service).platformList(session,"OPEN","HIGH",id,0,10);
  controller.assign(auth,id,new SupportController.AssignRequest(2,id));verify(service).assign(session,id,2,id);
  controller.status(auth,id,new SupportController.StatusRequest(2,"CLOSED",id));verify(service).updateStatus(session,id,2,"CLOSED",id);
  when(service.reply(session,id,2,"INTERNAL","note")).thenReturn(id);assertThat(controller.reply(auth,id,new SupportController.ReplyRequest(2,"INTERNAL","note"))).containsEntry("replyId",id);controller.replies(auth,id);verify(service).replies(session,id);
 }
 @Test void operationsRoutesRequirePlatformSessionAndPreserveVersions(){
  var service=mock(OperationalManagementService.class);var controller=new OperationalManagementController(service);
  for(var invalid:Arrays.asList(null,UsernamePasswordAuthenticationToken.authenticated("customer",null,List.of())))assertThatIllegalStateException().isThrownBy(()->controller.dashboard(invalid));verifyNoInteractions(service);
  controller.dashboard(auth);controller.health(auth);verify(service).dashboard(session);verify(service).health(session);
  controller.audit(auth,id.toString(),"action","outcome",id.toString(),id,null,null,1,20);verify(service).audit(session,id.toString(),"action","outcome",id.toString(),id,null,null,1,20);
  when(service.createAnnouncement(session,"title","body","INFO","COMPANY","key")).thenReturn(id);assertThat(controller.createAnnouncement(auth,new OperationalManagementController.AnnouncementRequest("title","body","INFO","COMPANY","key"))).containsEntry("announcementId",id);
  controller.publish(auth,id,new OperationalManagementController.PublishRequest(3,null));controller.withdraw(auth,id,new OperationalManagementController.VersionRequest(3));verify(service).publishAnnouncement(session,id,3,null);verify(service).withdrawAnnouncement(session,id,3);
 }
 @Test void registrationDecisionsRequirePlatformPrincipalValidReasonAndDigest(){
  var db=mock(JdbcTemplate.class);var controller=new PlatformCustomerAdminController(new com.saaserp.erp.platform.administration.application.CustomerDecisionService(new com.saaserp.erp.platform.administration.infrastructure.JdbcCustomerDecisionRepository(db)));var valid=new PlatformCustomerAdminController.DecisionRequest(1,"APPROVED","a".repeat(64));
  for(var invalid:Arrays.asList(null,UsernamePasswordAuthenticationToken.authenticated("customer",null,List.of())))assertThatIllegalStateException().isThrownBy(()->controller.approve(invalid,id,valid));
  for(String digest:Arrays.asList(null,"short"))assertThatIllegalArgumentException().isThrownBy(()->controller.approve(auth,id,new PlatformCustomerAdminController.DecisionRequest(1,"APPROVED",digest)));
  for(String reason:Arrays.asList(null,"bad reason"))assertThatIllegalArgumentException().isThrownBy(()->controller.approve(auth,id,new PlatformCustomerAdminController.DecisionRequest(1,reason,"a".repeat(64))));verifyNoInteractions(db);
  for(Boolean result:Arrays.asList(null,false,true)){when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(result);if(Boolean.TRUE.equals(result)){controller.approve(auth,id,valid);controller.reject(auth,id,valid);}else assertThatIllegalStateException().isThrownBy(()->controller.approve(auth,id,valid));}
  verify(db).queryForObject(contains("decide_customer_registration"),eq(Boolean.class),eq(session.sessionId()),eq(session.accountId()),eq(session.sessionBindingDigest()),eq(session.hostname()),eq(id),eq(1L),eq("REJECT"),eq("APPROVED"),eq("a".repeat(64)),any());
 }
}
