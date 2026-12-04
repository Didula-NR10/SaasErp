package com.saaserp.erp.platform.catalog;

import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationRepository;
import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.audit.application.SecurityAudit;
import com.saaserp.erp.platform.catalog.application.CatalogRepository;
import com.saaserp.erp.platform.catalog.application.CatalogService;
import com.saaserp.erp.platform.audit.application.SecurityAuditEvent;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogServiceTest {
    private static final PlatformSessionContext SESSION = new PlatformSessionContext(
        UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64), "admin.hich.com");

    @Test
    void publicListingBoundsAreValidatedBeforeQuerying() {
        CatalogRepository repository = mock(CatalogRepository.class);
        CatalogService service = service(repository, mock(PlatformAuthorizationRepository.class));

        assertThatIllegalArgumentException().isThrownBy(() -> service.publicProducts(1002, 10));
        assertThatIllegalArgumentException().isThrownBy(() -> service.publicProducts(1, 101));
        verifyNoInteractions(repository);
    }

    @Test
    void publicProductCodesAreAllowlistedAndUnknownProductsFailExplicitly() {
        CatalogRepository repository = mock(CatalogRepository.class);
        CatalogService service = service(repository, mock(PlatformAuthorizationRepository.class));

        assertThatIllegalArgumentException().isThrownBy(() -> service.publicProduct("../mobile_shop"));
        assertThatThrownBy(() -> service.publicProduct("mobile_shop"))
            .isInstanceOf(CatalogService.CatalogProductNotFound.class);
        verify(repository, times(1)).publicProduct("mobile_shop");
    }

    @Test
    void currentPlatformPermissionIsRequiredBeforeAnyCatalogueMutation() {
        CatalogRepository repository = mock(CatalogRepository.class);
        PlatformAuthorizationRepository permissions = mock(PlatformAuthorizationRepository.class);
        when(permissions.permitsPlatform(SESSION,
            new com.saaserp.erp.platform.authorization.domain.Permission("platform.catalog.manage")))
            .thenReturn(false);
        CatalogService service = service(repository, permissions);

        assertThatThrownBy(() -> service.createDraftVersion(SESSION, UUID.randomUUID(), 1, "b".repeat(64)))
            .isInstanceOf(PlatformAuthorizationService.PlatformAuthorizationDenied.class);
        verifyNoInteractions(repository);
    }

    @Test
    void supportedCurrencyIsRequiredWhenDraftPriceIsConfigured() {
        CatalogRepository repository = mock(CatalogRepository.class);
        PlatformAuthorizationRepository permissions = mock(PlatformAuthorizationRepository.class);
        when(permissions.permitsPlatform(eq(SESSION), any())).thenReturn(true);
        CatalogService service = service(repository, permissions);

        assertThatIllegalArgumentException().isThrownBy(() -> service.updateDraftVersion(
            SESSION, UUID.randomUUID(), 1, 100L, "ZZZ", 30, null, false,
            null, false, "standard", "[]"));
        verifyNoInteractions(repository);
    }

    @Test
    void rejectedPublicationStepUpIsAuditedAndDoesNotMutateTheCatalogue() {
        CatalogRepository repository = mock(CatalogRepository.class);
        PlatformAuthorizationRepository permissions = mock(PlatformAuthorizationRepository.class);
        when(permissions.permitsPlatform(eq(SESSION), any())).thenReturn(true);
        when(repository.transitionPlanVersion(eq(SESSION), any(), eq("PUBLISH"), any())).thenReturn(false);
        SecurityAudit audit = mock(SecurityAudit.class);
        CatalogService service = new CatalogService(repository,
            new PlatformAuthorizationService(permissions, audit), audit);
        UUID versionId = UUID.randomUUID();

        assertThatThrownBy(() -> service.publishVersion(SESSION, versionId, UUID.randomUUID()))
            .isInstanceOf(CatalogService.PlatformStepUpRequired.class);
        verify(repository).transitionPlanVersion(eq(SESSION), eq(versionId), eq("PUBLISH"), any());
        verify(audit).record(argThat(event ->
            event.action() == SecurityAuditEvent.Action.STEP_UP_DENIED
                && event.targetId().equals(versionId.toString())
                && event.outcome() == SecurityAuditEvent.Outcome.DENIED));
    }

    private static CatalogService service(CatalogRepository repository,
            PlatformAuthorizationRepository permissions) {
        var audit = mock(SecurityAudit.class);
        return new CatalogService(repository, new PlatformAuthorizationService(permissions, audit), audit);
    }
}
