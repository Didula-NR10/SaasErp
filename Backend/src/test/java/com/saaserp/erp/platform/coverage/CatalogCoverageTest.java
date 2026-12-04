package com.saaserp.erp.platform.coverage;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.saaserp.erp.platform.catalog.application.*;
import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.*;
import com.saaserp.erp.platform.audit.application.SecurityAudit;
import java.util.*;
import org.junit.jupiter.api.Test;
class CatalogCoverageTest {
 CatalogRepository repo=mock(CatalogRepository.class);PlatformAuthorizationService auth=mock(PlatformAuthorizationService.class);SecurityAudit audit=mock(SecurityAudit.class);
 CatalogService service=new CatalogService(repo,auth,audit);
 PlatformSessionContext session=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"platform.example.test");UUID id=UUID.randomUUID();
 @Test void paginationAndProductIdentifiersRejectAmbiguousRequests(){
  for(int[] p:new int[][]{{0,10},{1,0},{1,101},{102,100}})assertThatIllegalArgumentException().isThrownBy(()->service.publicProducts(p[0],p[1]));
  for(String code:Arrays.asList(null,"","UPPER","a-b","x".repeat(41)))assertThatIllegalArgumentException().isThrownBy(()->service.publicProduct(code));
  assertThatThrownBy(()->service.publicProduct("erp")).isInstanceOf(CatalogService.CatalogProductNotFound.class);
  assertThatThrownBy(()->service.publicPlans("erp",1,10)).isInstanceOf(CatalogService.CatalogProductNotFound.class);
  service.publicProducts(1,100);service.adminProducts(session,1,10);service.adminPlanVersions(session,null,1,10);service.adminPlanVersions(session,"erp",1,10);
  verify(auth,times(3)).require(session,new Permission("platform.catalog.read"));
 }
 @Test void draftsRequireValidIdentityVersionAndIdempotency(){
  assertThatIllegalArgumentException().isThrownBy(()->service.createDraftVersion(session,null,1,"a".repeat(64)));
  assertThatIllegalArgumentException().isThrownBy(()->service.createDraftVersion(session,id,0,"a".repeat(64)));
  for(String digest:Arrays.asList(null,"short","G".repeat(64)))assertThatIllegalArgumentException().isThrownBy(()->service.createDraftVersion(session,id,1,digest));
  when(repo.createDraftVersion(session,id,1,"a".repeat(64))).thenReturn(id);assertThat(service.createDraftVersion(session,id,1,"a".repeat(64))).isEqualTo(id);
 }
 @Test void metadataBoundsRejectBeforeRepositoryWrites(){
  for(Object[] c:new Object[][]{{null,1L,"name","",0},{id,0L,"name","",0},{id,1L,null,"",0},{id,1L," ","",0},{id,1L,"x".repeat(101),"",0},{id,1L,"name",null,0},{id,1L,"name","x".repeat(1001),0},{id,1L,"name","",-1}})assertThatIllegalArgumentException().isThrownBy(()->service.updateProductMetadata(session,(UUID)c[0],(Long)c[1],(String)c[2],(String)c[3],(Integer)c[4]));
  verifyNoInteractions(repo);when(repo.updateProductMetadata(session,id,1,"name","description",0)).thenReturn(2L);assertThat(service.updateProductMetadata(session,id,1,"name","description",0)).isEqualTo(2);
 }
 void draft(Long price,String currency,Integer days,Long employees,boolean unlimited,Long storage,boolean storageUnlimited){service.updateDraftVersion(session,id,1,price,currency,days,employees,unlimited,storage,storageUnlimited,"STANDARD","{}");}
 @Test void priceCurrencyAndQuotaPairsAreValidated(){
  for(Object[] c:new Object[][]{{-1L,"USD",30,1L,false,1L,false},{1L,null,30,1L,false,1L,false},{null,"USD",30,1L,false,1L,false},{1L,"usd",30,1L,false,1L,false},{1L,"ZZZ",30,1L,false,1L,false},{1L,"XXX",30,1L,false,1L,false},{1L,"USD",0,1L,false,1L,false},{1L,"USD",3651,1L,false,1L,false},{1L,"USD",30,-1L,false,1L,false},{1L,"USD",30,1L,true,1L,false},{1L,"USD",30,1L,false,-1L,false},{1L,"USD",30,1L,false,1L,true}})assertThatIllegalArgumentException().isThrownBy(()->draft((Long)c[0],(String)c[1],(Integer)c[2],(Long)c[3],(Boolean)c[4],(Long)c[5],(Boolean)c[6]));
  verifyNoInteractions(repo);draft(0L,"USD",1,0L,false,0L,false);draft(null,null,null,null,true,null,true);
  verify(repo,times(2)).updateDraftVersion(eq(session),eq(id),eq(1),any(),any(),any(),any(),anyBoolean(),any(),anyBoolean(),eq("STANDARD"),eq("{}"));
 }
 @Test void publishAndRetireRequireBoundStepUpAndAuditDenial(){
  assertThatIllegalArgumentException().isThrownBy(()->service.publishVersion(session,id,null));
  assertThatIllegalArgumentException().isThrownBy(()->service.retireVersion(session,null,id));
  assertThatThrownBy(()->service.publishVersion(session,id,id)).isInstanceOf(CatalogService.PlatformStepUpRequired.class);verify(audit).record(any());
  when(repo.transitionPlanVersion(session,id,"PUBLISH",id)).thenReturn(true);when(repo.transitionPlanVersion(session,id,"RETIRE",id)).thenReturn(true);
  service.publishVersion(session,id,id);service.retireVersion(session,id,id);verify(repo).transitionPlanVersion(session,id,"RETIRE",id);
 }
}
