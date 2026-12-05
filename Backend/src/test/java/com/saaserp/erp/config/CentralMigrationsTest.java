package com.saaserp.erp.config;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.flywaydb.core.api.*;
import org.junit.jupiter.api.Test;
class CentralMigrationsTest {
 private static final String MIGRATOR="hich_migrator_test";
 MigrationInfo info(MigrationState state,String version){var i=mock(MigrationInfo.class);when(i.getState()).thenReturn(state);when(i.getVersion()).thenReturn(version==null?null:MigrationVersion.fromVersion(version));when(i.getType()).thenReturn(CoreMigrationType.SQL);return i;}
 MigrationInfo baseline(){var i=info(MigrationState.BASELINE,"1");when(i.getType()).thenReturn(CoreMigrationType.BASELINE);when(i.getInstalledBy()).thenReturn(MIGRATOR);when(i.getDescription()).thenReturn(CentralSchemaBootstrap.DESCRIPTION);when(i.getChecksum()).thenReturn(null);return i;}
 @Test void approvedBootstrapAndIgnoredV1CanAttest(){CentralMigrations.verifyMigrationStates(new MigrationInfo[]{baseline(),info(MigrationState.BASELINE_IGNORED,"1"),info(MigrationState.SUCCESS,"38")},MIGRATOR);}
 @Test void legacySqlV1RemainsAccepted(){CentralMigrations.verifyMigrationStates(new MigrationInfo[]{info(MigrationState.SUCCESS,"1"),info(MigrationState.SUCCESS,"38")},MIGRATOR);}
 @Test void ignoredV1RequiresExactExistingBootstrapContract(){
  var ignored=info(MigrationState.BASELINE_IGNORED,"1");assertThatIllegalStateException().isThrownBy(()->CentralMigrations.verifyMigrationStates(new MigrationInfo[]{ignored},MIGRATOR));
  for(String change:new String[]{"version","type","installer","description","checksum"}){var b=baseline();switch(change){case "version"->when(b.getVersion()).thenReturn(MigrationVersion.fromVersion("2"));case "type"->when(b.getType()).thenReturn(CoreMigrationType.SQL);case "installer"->when(b.getInstalledBy()).thenReturn("other");case "description"->when(b.getDescription()).thenReturn("other");case "checksum"->when(b.getChecksum()).thenReturn(1);default->throw new AssertionError();}assertThatIllegalStateException().isThrownBy(()->CentralMigrations.verifyMigrationStates(new MigrationInfo[]{b,ignored},MIGRATOR));}
 }
 @Test void noOtherUnappliedStateOrVersionIsAllowed(){
  for(var state:MigrationState.values())if(!state.isApplied()&&state!=MigrationState.BASELINE_IGNORED)assertThatIllegalStateException().isThrownBy(()->CentralMigrations.verifyMigrationStates(new MigrationInfo[]{baseline(),info(state,"2")},MIGRATOR));
  for(String version:new String[]{null,"0","2"})assertThatIllegalStateException().isThrownBy(()->CentralMigrations.verifyMigrationStates(new MigrationInfo[]{baseline(),info(MigrationState.BASELINE_IGNORED,version)},MIGRATOR));
 }
}
