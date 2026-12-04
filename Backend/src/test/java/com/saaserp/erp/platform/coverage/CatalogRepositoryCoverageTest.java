package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;import static org.mockito.Mockito.*;import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.catalog.infrastructure.JdbcCatalogRepository;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.util.*;import org.junit.jupiter.api.Test;import org.springframework.jdbc.core.*;import tools.jackson.databind.ObjectMapper;
class CatalogRepositoryCoverageTest {
 @Test void catalogueRowsPreserveNullQuotasAndBindPlatformSession()throws Exception{
  var jdbc=mock(JdbcTemplate.class);var rs=mock(java.sql.ResultSet.class);var repo=new JdbcCatalogRepository(jdbc,new ObjectMapper());UUID id=UUID.randomUUID();var session=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"platform.example.test");
  when(rs.getObject(anyString(),eq(UUID.class))).thenReturn(id);when(rs.getString(anyString())).thenReturn("text");when(rs.getString("features")).thenReturn("[]");when(rs.getLong(anyString())).thenReturn(2L);when(rs.getInt(anyString())).thenReturn(1);
  doAnswer(i->{RowMapper<?> mapper=i.getArgument(1);return List.of(mapper.mapRow(rs,0));}).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
  assertThat(repo.publicProducts(1,10).totalElements()).isEqualTo(2);assertThat(repo.publicProduct("erp").orElseThrow().id()).isEqualTo(id);
  assertThat(repo.publicPlans("erp",1,10).items().getFirst().employeeLimit()).isEqualTo(2);
  assertThat(repo.adminProducts(session,1,10).items().getFirst().purchaseAvailable()).isFalse();
  when(rs.getString("availability")).thenReturn("AVAILABLE");when(rs.getBoolean("provisioning_supported")).thenReturn(true);assertThat(repo.adminProducts(session,2,10).items().getFirst().purchaseAvailable()).isTrue();
  assertThat(repo.adminPlanVersions(session,"erp",1,10).items().getFirst().versionId()).isEqualTo(id);
  when(rs.wasNull()).thenReturn(true);assertThat(repo.publicPlans("erp",1,10).items().getFirst().priceMinorUnits()).isNull();assertThat(repo.publicPlans("erp",1,10).items().getFirst().billingPeriodDays()).isNull();
  when(rs.getString("features")).thenReturn("{");assertThatIllegalStateException().isThrownBy(()->repo.adminPlanVersions(session,null,1,10));
  reset(jdbc);assertThat(repo.publicProducts(1,10).totalElements()).isZero();
  when(jdbc.queryForObject(anyString(),eq(Long.class),any(Object[].class))).thenReturn(3L);assertThat(repo.updateProductMetadata(session,id,2,"name","description",0)).isEqualTo(3);
  when(jdbc.queryForObject(anyString(),eq(UUID.class),any(Object[].class))).thenReturn(id);assertThat(repo.createDraftVersion(session,id,1,"digest")).isEqualTo(id);
  when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(2);assertThat(repo.updateDraftVersion(session,id,1,1L,"USD",30,null,true,null,true,"STANDARD","[]")).isEqualTo(2);
  for(Boolean result:Arrays.asList(null,false,true)){when(jdbc.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(result);assertThat(repo.transitionPlanVersion(session,id,"PUBLISH",id)).isEqualTo(Boolean.TRUE.equals(result));}
  verify(jdbc).queryForObject(contains("catalog_update_product_metadata"),eq(Long.class),eq(session.sessionId()),eq(session.accountId()),eq(session.sessionBindingDigest()),eq(session.hostname()),eq(id),eq(2L),eq("name"),eq("description"),eq(0),any());
 }
}
