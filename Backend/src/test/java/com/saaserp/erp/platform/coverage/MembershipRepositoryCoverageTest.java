package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;import static org.mockito.Mockito.*;import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.membership.infrastructure.JdbcMembershipRepository;import com.saaserp.erp.platform.membership.domain.MembershipStatus;import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.time.*;import java.util.*;import org.junit.jupiter.api.Test;import org.springframework.jdbc.core.*;
class MembershipRepositoryCoverageTest {
 @Test void filteredReadsBindCompanyAndMapStatusAndCounts()throws Exception{
  var db=mock(JdbcTemplate.class);var rs=mock(java.sql.ResultSet.class);var repo=new JdbcMembershipRepository(db);UUID company=UUID.randomUUID(),id=UUID.randomUUID();
  when(rs.getObject(anyString(),eq(UUID.class))).thenReturn(id);when(rs.getString(anyString())).thenReturn("text");when(rs.getString("membership_status")).thenReturn("ACTIVE");when(rs.getString(1)).thenReturn("ACTIVE");when(rs.getTimestamp(anyString())).thenReturn(java.sql.Timestamp.from(Instant.EPOCH));when(rs.getLong(anyInt())).thenReturn(2L);
  doAnswer(i->{RowMapper<?> mapper=i.getArgument(1);return List.of(mapper.mapRow(rs,0));}).when(db).query(anyString(),any(RowMapper.class),any(Object[].class));
  doAnswer(i->{RowMapper<?> mapper=i.getArgument(1);return mapper.mapRow(rs,0);}).when(db).queryForObject(anyString(),any(RowMapper.class),any(Object[].class));
  assertThat(repo.members(company,"Alice",MembershipStatus.ACTIVE,"EMPLOYEE",1,10).items().getFirst().status()).isEqualTo(MembershipStatus.ACTIVE);
  verify(db).queryForObject(contains("count(*) FROM platform.company_memberships m"),eq(Long.class),eq(company),eq("ACTIVE"),eq("EMPLOYEE"),eq("%alice%"));
  when(db.queryForObject(anyString(),eq(Long.class),any(Object[].class))).thenReturn(3L);
  assertThat(repo.members(company,null,null,null,0,10).counts().active()).isEqualTo(2);assertThat(repo.members(company," ",null,null,0,10).totalElements()).isEqualTo(3);
  assertThat(repo.invitations(company,null,0,10).items().getFirst().id()).isEqualTo(id);assertThat(repo.invitations(company,"Alice",0,10).totalElements()).isEqualTo(3);
  assertThat(repo.findInvitationByIdempotency(company,id,"digest").orElseThrow().expiresAt()).isEqualTo(Instant.EPOCH);assertThat(repo.status(company,id)).contains(MembershipStatus.ACTIVE);
 }
 @Test void mutationsPreserveSessionCompanyHostAndDenyNullResults()throws Exception{
  var db=mock(JdbcTemplate.class);var repo=new JdbcMembershipRepository(db);UUID id=UUID.randomUUID();var actor=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);
  var rs=mock(java.sql.ResultSet.class);when(rs.getObject(1,UUID.class)).thenReturn(id);
  doAnswer(i->{ResultSetExtractor<?> extractor=i.getArgument(1);return extractor.extractData(rs);}).when(db).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
  assertThat(repo.createInvitation(actor,id,"user@example.test","digest","idempotency","encrypted")).isNull();when(rs.next()).thenReturn(true);assertThat(repo.createInvitation(actor,id,"user@example.test","digest","idempotency","encrypted")).isEqualTo(id);
  for(Boolean result:Arrays.asList(null,false,true)){when(db.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(result);assertThat(repo.revokeInvitation(actor,id)).isEqualTo(Boolean.TRUE.equals(result));assertThat(repo.acceptInvitation("digest",id,1,"tenant.example.test")).isEqualTo(Boolean.TRUE.equals(result));assertThat(repo.transition(actor,id,"ACTIVE","SUSPENDED","SUSPEND",id,"digest")).isEqualTo(Boolean.TRUE.equals(result));}
  verify(db,times(3)).queryForObject(contains("transition_company_membership"),eq(Boolean.class),eq(actor.id()),eq(actor.accountId()),eq(actor.companyId()),eq(actor.hostname()),eq(id),eq("ACTIVE"),eq("SUSPENDED"),eq("SUSPEND"),eq(id),eq("digest"),any());
 }
}
