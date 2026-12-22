#!/usr/bin/env bash
# Read-only TEST login probe. No administrator credential enters this process.
set -euo pipefail
set +x
umask 077
case "${1:---pre}" in --pre|--post) mode=${1:---pre};; *) exit 64;; esac
for file in /tmp/stage02fg/environment /tmp/saas2-sonar-verification/environment; do
  [[ -f $file && ! -L $file && -O $file && $(stat -c %a "$file") = 600 ]]
done
source /tmp/stage02fg/environment
[[ $TEST_DB_HOST = saas2-sonar-verification-db && $TEST_DB_NAME = hich_erp_test && $TEST_DB_PORT = 5432 ]]
[[ $SONAR_PG_IP = 172.18.0.5 && $SONAR_PG_CLUSTER = sonar-6276bd6cbde1477fadc6df7bd80546c3 ]]
[[ $TEST_DB_MIGRATION_USER = hich_migrator_test && $TEST_DB_RUNTIME_USER = hich_runtime_test ]]
[[ $HICH_TENANT_TEST_DIRECTORY = /tmp/stage02d-verification/fixture ]]
[[ -d $HICH_TENANT_TEST_DIRECTORY && ! -L $HICH_TENANT_TEST_DIRECTORY && -O $HICH_TENANT_TEST_DIRECTORY && $(stat -c %a "$HICH_TENANT_TEST_DIRECTORY") = 700 ]]
for name in control.properties provisioner.properties keys/runtime.key keys/migration.key; do
  file=$HICH_TENANT_TEST_DIRECTORY/$name
  [[ -f $file && ! -L $file && -O $file && $(stat -c %a "$file") = 600 ]]
done
# An orphaned run requires separate investigation, never automatic broad recovery here.
[[ ! -e $HICH_TENANT_TEST_DIRECTORY/phase07-catalog-before.properties ]]
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS CLASSPATH
jdbc=/home/vscode/.m2/repository/org/postgresql/postgresql/42.7.14/postgresql-42.7.14.jar
[[ -x $JAVA_HOME/bin/java && -r $jdbc ]]
probe=$(mktemp -d /tmp/phase08-host-probe.XXXXXX)
trap 'rm -rf -- "$probe"' EXIT
cat > "$probe/Phase08HostProbe.java" <<'JAVA'
import java.nio.file.*;
import java.net.*;
import java.sql.*;
import java.util.*;
class Phase08HostProbe {
  static void require(boolean ok) { if(!ok) throw new IllegalStateException("TEST preflight rejected"); }
  public static void main(String[] args) {
    try {
      String host=System.getenv("TEST_DB_HOST"), ip=System.getenv("SONAR_PG_IP"), cluster=System.getenv("SONAR_PG_CLUSTER");
      for(var address:InetAddress.getAllByName(host)) require(address.getHostAddress().equals(ip));
      Path dir=Path.of(System.getenv("HICH_TENANT_TEST_DIRECTORY"));
      var fixture=new Properties();try(var in=Files.newInputStream(dir.resolve("control.properties"))){fixture.load(in);}
      var provisioner=new Properties();try(var in=Files.newInputStream(dir.resolve("provisioner.properties"))){provisioner.load(in);}
      require("hich_erp_test".equals(fixture.getProperty("database"))&&cluster.equals(fixture.getProperty("cluster"))&&ip.equals(fixture.getProperty("serverAddress")));
      require("hich_issuer_test".equals(fixture.getProperty("issuerUser"))&&"hich_tenant_credential_test_control".equals(fixture.getProperty("fixtureUser"))&&"hich_provisioner_test".equals(provisioner.getProperty("username")));
      String[][] accounts={
        {System.getenv("TEST_DB_MIGRATION_USER"),System.getenv("TEST_DB_MIGRATION_PASSWORD")},
        {System.getenv("TEST_DB_RUNTIME_USER"),System.getenv("TEST_DB_RUNTIME_PASSWORD")},
        {fixture.getProperty("issuerUser"),fixture.getProperty("issuerPassword")},
        {fixture.getProperty("fixtureUser"),fixture.getProperty("fixturePassword")},
        {provisioner.getProperty("username"),provisioner.getProperty("password")}};
      for(var account:accounts) {
        require(account[1]!=null&&account[1].matches("[a-f0-9]{64}"));
        var properties=new Properties();properties.setProperty("user",account[0]);properties.setProperty("password",account[1]);
        properties.setProperty("connectTimeout","5");properties.setProperty("socketTimeout","10");
        try(var c=DriverManager.getConnection("jdbc:postgresql://"+host+":5432/hich_erp_test",properties)) {
          c.setReadOnly(true);c.setAutoCommit(false);
          try(var q=c.createStatement();var r=q.executeQuery("SELECT current_database(),session_user,current_user,current_setting('cluster_name'),host(inet_server_addr()),rolsuper,rolcreaterole,rolcreatedb,rolreplication,rolbypassrls,rolinherit FROM pg_roles WHERE rolname=session_user")) {
            require(r.next()&&"hich_erp_test".equals(r.getString(1))&&account[0].equals(r.getString(2))&&account[0].equals(r.getString(3))&&cluster.equals(r.getString(4))&&ip.equals(r.getString(5)));
            for(int col=6;col<=10;col++)require(!r.getBoolean(col));
            require(r.getBoolean(11)==account[0].equals("hich_runtime_test"));
          }
          c.rollback();
          if(args.length==1&&args[0].equals("--post")&&account[0].equals("hich_migrator_test")) {
            String sql=Files.readString(Path.of("/workspace/infrastructure/postgres/tests/22_assert_ci_postflight.sql"))
              .replaceAll("(?m)^\\\\set[^\\n]*\\n", "").replace(":'expected_platform'","'48'");
            try(var q=c.createStatement()){q.execute(sql);}
          }
        }
      }
      System.out.println("PASS protected configuration, pinned TEST transport and five real restricted logins");
    } catch(Exception failure) {
      // Avoid JDBC URLs, properties, server details or credentials in exception output.
      System.err.println("FAIL restricted TEST preflight: "+failure.getClass().getSimpleName());System.exit(1);
    }
  }
}
JAVA
"$JAVA_HOME/bin/java" --class-path "$jdbc" "$probe/Phase08HostProbe.java" "$mode"
