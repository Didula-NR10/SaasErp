package com.saaserp.erp.config;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.flywaydb.core.api.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
 @ParameterizedTest @ValueSource(strings={"none","1","40","41","48"})
 void migrationOrderSupportsFreshInterruptedAndAcceptedDatabases(String version){
  var platform=mock(Flyway.class);var billing=mock(Flyway.class);var foundation=mock(Flyway.class);
  var history=mock(MigrationInfoService.class);when(platform.info()).thenReturn(history);
  if(!version.equals("none")){var current=info(MigrationState.SUCCESS,version);when(history.current()).thenReturn(current);}
  CentralMigrations.migrateInDependencyOrder(platform,billing,foundation);
  var order=inOrder(foundation,billing,platform);
  if(version.equals("none")||Integer.parseInt(version)<41)order.verify(foundation).migrate();
  else verifyNoInteractions(foundation);
  order.verify(billing).migrate();order.verify(platform).migrate();
 }
 @ParameterizedTest @ValueSource(strings={"foundation","billing"})
 void migrationFailureStopsDependentStream(String failing){
  var platform=mock(Flyway.class);var billing=mock(Flyway.class);var foundation=mock(Flyway.class);
  var history=mock(MigrationInfoService.class);when(platform.info()).thenReturn(history);
  when((failing.equals("foundation")?foundation:billing).migrate()).thenThrow(new IllegalStateException("failed"));
  assertThatIllegalStateException().isThrownBy(()->CentralMigrations.migrateInDependencyOrder(platform,billing,foundation));
  verify(platform,never()).migrate();
  if(failing.equals("foundation"))verifyNoInteractions(billing);
 }
 @Test void foundationRetainsRestrictedConfigurationAndChangesOnlyTarget(){
  var source=mock(javax.sql.DataSource.class);
  var platform=CentralSchemaBootstrap.migration(source,"platform");
  var original=platform.getConfiguration();var limited=CentralMigrations.platformFoundation(platform).getConfiguration();
  assertThat(limited.getTarget()).isEqualTo(MigrationVersion.fromVersion("41"));
  assertThat(original.getTarget()).isNotEqualTo(limited.getTarget());
  assertThat(limited.getDataSource()).isSameAs(source);
  assertThat(limited.getLocations()).containsExactly(original.getLocations());
  assertThat(limited.getSchemas()).containsExactly("platform");
  assertThat(limited.getDefaultSchema()).isEqualTo("platform");
  assertThat(limited.isBaselineOnMigrate()).isFalse();assertThat(limited.isCreateSchemas()).isFalse();
  assertThat(limited.isCleanDisabled()).isTrue();assertThat(limited.isValidateOnMigrate()).isTrue();
  assertThat(limited.isFailOnMissingLocations()).isTrue();
  assertThat(limited.getCallbacks()).containsExactly(original.getCallbacks());
  assertThat(limited.getIgnoreMigrationPatterns()).containsExactly(original.getIgnoreMigrationPatterns());
 }
}
