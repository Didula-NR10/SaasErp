package com.saaserp.erp.config;

import org.junit.jupiter.api.Test;
import org.flywaydb.core.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoreSchemaMigrationsTest {
    @Test void separateHistoryCannotConsumeReservedV49OrExpandLocations() {
        var config=CoreSchemaMigrations.migration(mock(javax.sql.DataSource.class)).getConfiguration();
        assertEquals("erp_core_schema_history",config.getTable());assertEquals("platform",config.getDefaultSchema());
        assertArrayEquals(new String[]{"platform"},config.getSchemas());
        assertEquals(1,config.getLocations().length);assertEquals("classpath:db/core-control",config.getLocations()[0].getDescriptor());
        assertFalse(config.isOutOfOrder());assertFalse(config.isBaselineOnMigrate());assertFalse(config.isCreateSchemas());
        assertTrue(config.isCleanDisabled());assertTrue(config.isValidateOnMigrate());assertTrue(config.isFailOnMissingLocations());
    }
    private MigrationInfo baseline(){var row=mock(MigrationInfo.class);when(row.getState()).thenReturn(MigrationState.BASELINE);when(row.getVersion()).thenReturn(MigrationVersion.fromVersion("0"));when(row.getDescription()).thenReturn("Verified ERP core control");when(row.getInstalledBy()).thenReturn("hich_migrator_test");when(row.getChecksum()).thenReturn(null);return row;}
    private MigrationInfo sql(){var row=mock(MigrationInfo.class);when(row.getState()).thenReturn(MigrationState.SUCCESS);when(row.getVersion()).thenReturn(MigrationVersion.fromVersion("1"));when(row.getScript()).thenReturn("V1__erp_core_control.sql");when(row.getInstalledBy()).thenReturn("hich_migrator_test");return row;}
    private MigrationInfo independent(){var row=sql();when(row.getVersion()).thenReturn(MigrationVersion.fromVersion("2"));when(row.getScript()).thenReturn("V2__independent_core_upgrades.sql");return row;}
    @Test void exactFreshAndReusedHistoryCanAttest(){CoreSchemaMigrations.verify(new MigrationInfo[]{baseline(),sql(),independent()},"hich_migrator_test");}
    @Test void wrongInstallerMissingOrFutureRowsCannotAttest(){
        var row=sql();when(row.getInstalledBy()).thenReturn("hich_dev");
        assertThrows(IllegalStateException.class,()->CoreSchemaMigrations.verify(new MigrationInfo[]{baseline(),row},"hich_migrator_test"));
        assertThrows(IllegalStateException.class,()->CoreSchemaMigrations.verify(new MigrationInfo[]{baseline()},"hich_migrator_test"));
        assertThrows(IllegalStateException.class,()->CoreSchemaMigrations.verify(new MigrationInfo[]{sql(),baseline()},"hich_migrator_test"));
        var future=sql();when(future.getVersion()).thenReturn(MigrationVersion.fromVersion("49"));
        assertThrows(IllegalStateException.class,()->CoreSchemaMigrations.verify(new MigrationInfo[]{baseline(),future},"hich_migrator_test"));
    }
}
