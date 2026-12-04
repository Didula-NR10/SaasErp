package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.support.SupportService;
import com.saaserp.erp.platform.operations.OperationalManagementService;
import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.*;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

class ManagementCoverageTest {
 JdbcTemplate db=mock(JdbcTemplate.class);
 PlatformAuthorizationService auth=mock(PlatformAuthorizationService.class);
 PlatformSessionContext session=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"platform.example.test");
 SessionGrant actor=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);
 SupportService support=new SupportService(db,auth);
 OperationalManagementService operations=new OperationalManagementService(db,mock(StringRedisTemplate.class),auth,new ObjectMapper());
 @Test void supportRejectsInvalidInputsBeforeDatabaseWrites(){
  for(String subject:Arrays.asList(null," ","ab","x".repeat(161)))assertThatIllegalArgumentException().isThrownBy(()->support.create(actor,subject,"ACCOUNT","details",null));
  for(String description:Arrays.asList(null," ","x".repeat(5001)))assertThatIllegalArgumentException().isThrownBy(()->support.create(actor,"subject","ACCOUNT",description,null));
  for(String category:Arrays.asList(null,"not-a-category"))assertThatIllegalArgumentException().isThrownBy(()->support.create(actor,"subject",category,"details",null));
  assertThatIllegalArgumentException().isThrownBy(()->support.create(actor,"subject","ACCOUNT","details","bad"));
  for(int[] p:new int[][]{{-1,10},{0,0},{0,101}}){assertThatIllegalArgumentException().isThrownBy(()->support.customerList(actor,p[0],p[1]));assertThatIllegalArgumentException().isThrownBy(()->support.platformList(session,null,null,null,p[0],p[1]));}
  assertThatIllegalArgumentException().isThrownBy(()->support.platformList(session,"BAD",null,null,0,10));
  assertThatIllegalArgumentException().isThrownBy(()->support.platformList(session,null,"BAD",null,0,10));
  assertThatIllegalArgumentException().isThrownBy(()->support.updateStatus(session,UUID.randomUUID(),1,"OPEN",null));
  assertThatIllegalArgumentException().isThrownBy(()->support.reply(session,UUID.randomUUID(),1,"OTHER","message"));
  assertThatIllegalArgumentException().isThrownBy(()->support.reply(session,UUID.randomUUID(),1,"CUSTOMER"," "));
  verifyNoInteractions(db);
 }
 @Test void supportScopesReadsAndBindsActorForMutations(){
  UUID id=UUID.randomUUID();when(db.queryForObject(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(id);
  assertThat(support.create(actor," subject ","account"," details ",null)).isEqualTo(id);
  assertThat(support.customerReply(actor,id,3," reply ")).isEqualTo(id);
  assertThat(support.reply(session,id,3,"INTERNAL"," note ")).isEqualTo(id);
  verify(auth).require(session,new Permission("platform.support.notes"));
  when(db.queryForObject(anyString(),eq(Long.class),any(Object[].class))).thenReturn(0L);
  when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(true);
  assertThat(support.customerList(actor,0,10).totalElements()).isZero();
  assertThat(support.platformList(session,null,null,UUID.randomUUID(),0,10).size()).isEqualTo(10);
  assertThat(support.customerReplies(actor,id)).isEmpty();
  assertThatThrownBy(()->support.replies(session,id)).isInstanceOf(com.saaserp.erp.platform.authorization.application.AuthorizationService.AuthorizationDenied.class);
  when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);
  assertThat(support.replies(session,id)).isEmpty();
  assertThatIllegalArgumentException().isThrownBy(()->support.assign(session,id,1,UUID.randomUUID()));
  when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(true,false);
  assertThatIllegalStateException().isThrownBy(()->support.assign(session,id,1,UUID.randomUUID()));
  when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(true);
  support.assign(session,id,1,UUID.randomUUID());support.updateStatus(session,id,1,"OPEN",UUID.randomUUID());
  when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);
  assertThatIllegalStateException().isThrownBy(()->support.updateStatus(session,id,1,"OPEN",UUID.randomUUID()));
 }
 @Test void permissionsDenyBeforeReadsOrMutations(){
  doThrow(new com.saaserp.erp.platform.authorization.application.AuthorizationService.AuthorizationDenied()).when(auth).require(any(),any());
  assertThatThrownBy(()->support.platformList(session,null,null,null,0,10)).isInstanceOf(RuntimeException.class);
  assertThatThrownBy(()->operations.health(session)).isInstanceOf(RuntimeException.class);
  assertThatThrownBy(()->operations.createAnnouncement(session,"title","body","INFO","ALL_CUSTOMERS",null)).isInstanceOf(RuntimeException.class);
  verifyNoInteractions(db);
 }
 @Test void auditBoundsPreventUnboundedOrReversedQueries(){
  Instant now=Instant.now();
  for(int[] p:new int[][]{{-1,10},{0,0},{0,101}})assertThatIllegalArgumentException().isThrownBy(()->operations.audit(session,null,null,null,null,null,null,null,p[0],p[1]));
  assertThatIllegalArgumentException().isThrownBy(()->operations.audit(session,null,null,null,null,null,now,now.minusSeconds(1),0,10));
  assertThatIllegalArgumentException().isThrownBy(()->operations.audit(session,null,null,null,null,null,now.minus(Duration.ofDays(367)),now,0,10));
  assertThatIllegalArgumentException().isThrownBy(()->operations.audit(session,"invalid",null,null,null,null,null,null,0,10));
  verifyNoInteractions(db);
 }
 @Test void dashboardAndAuditReadModelsAndHealthDegradation(){
  when(db.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("{\"active\":2}");
  assertThat(operations.dashboard(session).get("active").asInt()).isEqualTo(2);
  when(db.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn("{");
  assertThatIllegalStateException().isThrownBy(()->operations.dashboard(session));
  when(db.queryForObject(anyString(),eq(Long.class),any(Object[].class))).thenReturn(4L);
  assertThat(operations.audit(session,null,null,null,null,null,null,null,0,10).totalElements()).isEqualTo(4);
  UUID id=UUID.randomUUID();assertThat(operations.audit(session,id.toString(),"LOGIN","DENIED",id.toString(),id,Instant.now().minusSeconds(60),Instant.now(),1,10).page()).isEqualTo(1);
  when(db.queryForObject("SELECT 1",Integer.class)).thenThrow(new IllegalStateException());
  when(db.queryForObject(anyString(),eq(Long.class))).thenReturn(2L);
  var health=operations.health(session);assertThat(health.database()).isEqualTo("DOWN");assertThat(health.redis()).isEqualTo("DOWN");assertThat(health.notificationQueue()).isEqualTo(2);
  doReturn(1).when(db).queryForObject("SELECT 1",Integer.class);assertThat(operations.health(session).database()).isEqualTo("UP");
 }
 @Test void announcementsValidateAudienceAndOptimisticConcurrency(){
  for(String title:Arrays.asList(null," ","ab","x".repeat(161)))assertThatIllegalArgumentException().isThrownBy(()->operations.createAnnouncement(session,title,"body","INFO","ALL_CUSTOMERS",null));
  for(String body:Arrays.asList(null," ","x".repeat(5001)))assertThatIllegalArgumentException().isThrownBy(()->operations.createAnnouncement(session,"title",body,"INFO","ALL_CUSTOMERS",null));
  assertThatIllegalArgumentException().isThrownBy(()->operations.createAnnouncement(session,"title","body","OTHER","ALL_CUSTOMERS",null));
  assertThatIllegalArgumentException().isThrownBy(()->operations.createAnnouncement(session,"title","body","INFO","OTHER",null));
  for(String key:Arrays.asList(null,"x".repeat(129)))assertThatIllegalArgumentException().isThrownBy(()->operations.createAnnouncement(session,"title","body","INFO","COMPANY",key));
  verifyNoInteractions(db);
  UUID id=UUID.randomUUID();when(db.queryForObject(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(id);
  assertThat(operations.createAnnouncement(session," title "," body ","INFO","ALL_CUSTOMERS",null)).isEqualTo(id);
  assertThat(operations.createAnnouncement(session,"title","body","WARNING","COMPANY","company-id")).isEqualTo(id);
  assertThatIllegalArgumentException().isThrownBy(()->operations.publishAnnouncement(session,id,1,Instant.now().minusSeconds(60)));
  for(Boolean result:Arrays.asList(false,null,true)){
   when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(result);
   if(Boolean.TRUE.equals(result)){operations.publishAnnouncement(session,id,1,null);operations.withdrawAnnouncement(session,id,1);}
   else{assertThatIllegalStateException().isThrownBy(()->operations.publishAnnouncement(session,id,1,Instant.now().plusSeconds(60)));assertThatIllegalStateException().isThrownBy(()->operations.withdrawAnnouncement(session,id,1));}
  }
  assertThat(operations.publicAnnouncements()).isEmpty();
 }
 @Test void listReadModelsMapIdentifiersTimestampsAndCustomerVisibility() throws Exception {
  UUID id=UUID.randomUUID();var rs=mock(java.sql.ResultSet.class);
  when(rs.getObject(anyString(),eq(UUID.class))).thenReturn(id);when(rs.getString(anyString())).thenReturn("text");when(rs.getTimestamp(anyString())).thenReturn(java.sql.Timestamp.from(Instant.EPOCH));
  when(db.queryForObject(anyString(),eq(Long.class),any(Object[].class))).thenReturn(1L);
  doAnswer(invocation->{org.springframework.jdbc.core.RowMapper<?> mapper=invocation.getArgument(1);return List.of(mapper.mapRow(rs,0));}).when(db).query(anyString(),any(org.springframework.jdbc.core.RowMapper.class),any(Object[].class));
  doAnswer(invocation->{org.springframework.jdbc.core.RowMapper<?> mapper=invocation.getArgument(1);return List.of(mapper.mapRow(rs,0));}).when(db).query(anyString(),any(org.springframework.jdbc.core.RowMapper.class));
  assertThat(support.customerList(actor,0,10).items().getFirst().accountId()).isEqualTo(id);
  assertThat(support.platformList(session,"OPEN","NORMAL",null,0,10).items().getFirst().createdAt()).isEqualTo(Instant.EPOCH);
  assertThat(support.customerReplies(actor,id).getFirst().message()).isEqualTo("text");assertThat(support.replies(session,id).getFirst().authorId()).isEqualTo(id);
  assertThat(operations.audit(session,null,null,null,null,null,null,null,0,10).items().getFirst().correlationId()).isEqualTo(id);
  assertThat(operations.publicAnnouncements().getFirst().expiresAt()).isEqualTo(Instant.EPOCH);
  when(rs.getTimestamp("expires_at")).thenReturn(null);assertThat(operations.publicAnnouncements().getFirst().expiresAt()).isNull();
 }
}
