# Windows PowerShell 5.1 owner-host route. No Docker socket or admin secret enters workspace.
param([switch]$SeparatelyAuthorizedTestInstall, [switch]$ResumeAfterPredecessorCorrection, [switch]$ResumeNativeAfterInstalledPrerequisites)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if (!$SeparatelyAuthorizedTestInstall) { throw 'Explicit isolated TEST installation acknowledgement required' }
if ($ResumeAfterPredecessorCorrection -and $ResumeNativeAfterInstalledPrerequisites) { throw 'Select one resume checkpoint' }
$workspace = 'saas2-workspace-1'
$database = 'saas2-sonar-verification-db'
$environment = '/tmp/stage02fg/environment'
$run = '6276bd6cbde1477fadc6df7bd80546c3'
$remote = $null
$local = $null
$previousEncoding = $OutputEncoding
$OutputEncoding = New-Object Text.UTF8Encoding $false
function Invoke-Phase08Docker([string[]]$A) {
    $result = @(& docker @A)
    $operationExit = $LASTEXITCODE
    if ($operationExit -ne 0) { throw ('Docker exit=' + $operationExit + ': docker ' + ($A -join ' ') + '; native stderr: /workspace/Backend/target/phase08-native/native.log') }
    return $result
}
function Read-Source([string]$Path, [string]$Hash) {
    $sum = (Invoke-Phase08Docker -A @('exec','--user','vscode',$workspace,'sha256sum',$Path)) -join ''
    if ($sum.Split(' ')[0] -ne $Hash) { throw ('Reviewed source digest changed: ' + $Path) }
    return ((Invoke-Phase08Docker -A @('exec','--user','vscode',$workspace,'cat',$Path)) -join "`n") + "`n"
}
function Send-Sql([string]$Sql) {
    $Sql.Replace("`r",'') | & docker exec -i --user postgres $database psql -X -w -q -h /var/run/postgresql -U hich_dev --dbname=hich_erp_test -v ON_ERROR_STOP=1
    if ($LASTEXITCODE -ne 0) { throw 'TEST SQL authority or acceptance check failed; stop, preserve private evidence' }
}
function Workspace([string]$Mode) {
    Invoke-Phase08Docker -A @('exec','--user','vscode','-e',('PHASE08_TEST_ENV_FILE=' + $environment),'-e','PHASE08_NATIVE_VERIFICATION_APPROVED=true',
        $workspace,'env','-u','JAVA_TOOL_OPTIONS','-u','_JAVA_OPTIONS','-u','JDK_JAVA_OPTIONS','-u','CLASSPATH',
        'bash','/workspace/infrastructure/phase08/native/verify-core.sh',$Mode)
}
try {
    $db = @((Invoke-Phase08Docker -A @('inspect',$database)) | ConvertFrom-Json)[0]
    $ws = @((Invoke-Phase08Docker -A @('inspect',$workspace)) | ConvertFrom-Json)[0]
    if ($db.Name -ne ('/' + $database) -or !$db.State.Running -or !$ws.State.Running -or $ws.Name -ne ('/' + $workspace)) { throw 'Original containers must already exist and be running; no recreation or restart' }
    if ($db.Config.Labels.'verification.purpose' -ne 'saas2-sonar-verification' -or $db.Config.Labels.'verification.run' -ne $run -or $db.Config.Cmd[-1] -ne ('sonar-' + $run)) { throw 'Original isolated container identity changed' }
    $originalWorkspace = $db.Config.Labels.'verification.workspace'
    if ($originalWorkspace -notmatch '^[a-f0-9]{12,64}$' -or !$ws.Id.StartsWith($originalWorkspace)) { throw 'Original workspace identity changed' }
    $mounts = @($db.Mounts | Where-Object { $_.Destination -eq '/var/lib/postgresql/data' -and $_.Type -eq 'volume' })
    if ($mounts.Count -ne 1 -or $mounts[0].Name -ne ('saas2-sonar-verification-data-' + $run)) { throw 'Original database volume changed' }
    $volume = @((Invoke-Phase08Docker -A @('volume','inspect',$mounts[0].Name)) | ConvertFrom-Json)[0]
    if ($volume.Labels.'verification.run' -ne $run -or $volume.Labels.'verification.purpose' -ne 'saas2-sonar-verification') { throw 'Original volume labels changed' }
    $networks = @($db.NetworkSettings.Networks.PSObject.Properties | Where-Object { $_.Value.IPAddress -eq '172.18.0.5' })
    if ($networks.Count -ne 1) { throw 'Accepted database endpoint changed; no automatic repinning' }
    $network = @((Invoke-Phase08Docker -A @('network','inspect',$networks[0].Name)) | ConvertFrom-Json)[0]
    $wsNetwork = $ws.NetworkSettings.Networks.PSObject.Properties[$networks[0].Name]
    if ($null -eq $wsNetwork -or $network.Id -ne $networks[0].Value.NetworkID -or $wsNetwork.Value.NetworkID -ne $network.Id) { throw 'Original workspace/database network mismatch' }
    $members = @($network.Containers.PSObject.Properties.Name)
    if ($db.Id -notin $members -or $ws.Id -notin $members) { throw 'Original containers missing from shared network' }
    Write-Host 'PASS original container, volume, workspace and pinned shared network'

    # Reuse only the approved missing startup-gate recovery if PostgreSQL is down.
    & docker exec $database pg_isready -q -h /var/run/postgresql -U hich_dev -d hich_erp_test
    if ($LASTEXITCODE -ne 0) {
        $recovery = Read-Source '/tmp/stage02c-verification/Restore-IsolatedPostgres.ps1' '8459f27f4d4910b7862c8bc5a338f52fef161feb6efbe0e58ff2f09c4a0c4f2f'
        & ([scriptblock]::Create($recovery))
        if (!$?) { throw 'Accepted startup recovery failed' }
    }
    $null = Read-Source '/workspace/infrastructure/phase08/native/host-workspace-preflight.sh' 'dc124525a5918ebd5e2c7f00c0afd4cc7a91d655699259b4c8644324551a4383'
    # Protected files stay inside the workspace; only nonsecret PASS text leaves it.
    if (!$ResumeAfterPredecessorCorrection -and !$ResumeNativeAfterInstalledPrerequisites) {
    Invoke-Phase08Docker -A @('exec','--user','vscode',$workspace,'env','-u','JAVA_TOOL_OPTIONS','-u','_JAVA_OPTIONS','-u','JDK_JAVA_OPTIONS','-u','CLASSPATH',
        'bash','/workspace/infrastructure/phase08/native/host-workspace-preflight.sh')
    } else {
        Write-Host 'REUSED owner-confirmed protected configuration, TEST transport and five restricted login PASS'
    }

    $installer = Read-Source '/workspace/infrastructure/postgres/21_configure_erp_core.sql' '57c07d0a9b7c7fae2cd56eb58cac90414d19596bc1900e2850b290d61599d81b'
    $helper = Read-Source '/workspace/infrastructure/postgres/erp_core_upgrade_capabilities.sql' 'eb43987a1da7533f135e43c079870df007e8f0f3d5a6ee42c61321b8778ca330'
    $fixture = Read-Source '/workspace/infrastructure/postgres/tests/21_configure_erp_core_fixture.sql' '62fa56c027a384c9a806d0a82d50b3b74a0229675122d13c55a475c9c0b1247a'
    # Extract only reviewed catalog predicates, excluding all definition rewrites and grants.
    $start = $installer.IndexOf('DO $install$')
    $end = $installer.IndexOf(' IF actual=entry.successor THEN CONTINUE;END IF;')
    if ($start -lt 0 -or $end -le $start) { throw 'Reviewed predecessor block unavailable' }
    $authority = $installer.Substring($start,$end-$start) + @'
 IF actual IS NULL OR actual NOT IN (entry.predecessor,entry.successor) THEN RAISE EXCEPTION 'Core predecessor definition changed';END IF;
 END LOOP;
END;$install$;
'@
    $start = $installer.IndexOf('DO $helpers$')
    $end = $installer.IndexOf('\ir erp_core_upgrade_capabilities.sql')
    if ($start -lt 0 -or $end -le $start) { throw 'Reviewed helper validation unavailable' }
    $authority += $installer.Substring($start,$end-$start)
    $start = $fixture.IndexOf('DO $fixture$')
    $end = $fixture.IndexOf(' definition:=pg_get_functiondef')
    if ($start -lt 0 -or $end -le $start) { throw 'Reviewed cleanup predecessor validation unavailable' }
    $authority += $fixture.Substring($start,$end-$start) + 'END;$fixture$;'
    $identity = @'
BEGIN READ ONLY;
SET LOCAL statement_timeout='15s'; SET LOCAL lock_timeout='1s';
DO $$ BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user<>'hich_dev'
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=session_user)
 OR current_setting('cluster_name')<>'sonar-6276bd6cbde1477fadc6df7bd80546c3'
 OR current_setting('server_version_num')::integer NOT BETWEEN 170000 AND 179999
 OR current_setting('data_directory')<>'/var/lib/postgresql/data' THEN RAISE EXCEPTION 'Original TEST database identity rejected';END IF;
 IF (SELECT max(version::integer) FROM platform.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 48
 OR (SELECT max(version::integer) FROM billing.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 35
 OR EXISTS(SELECT FROM platform.flyway_schema_history WHERE NOT success)
 OR EXISTS(SELECT FROM billing.flyway_schema_history WHERE NOT success)
 OR to_regprocedure('platform.try_reserve_tenant_physical(uuid,uuid)') IS NOT NULL
 OR to_regprocedure('platform.next_tenant_idle_reclaim(uuid)') IS NOT NULL THEN RAISE EXCEPTION 'V48/V35 or inactive V49 policy changed';END IF;
 IF (SELECT count(*) FROM (VALUES
 ('hich_migrator_test',true,false,false),('hich_runtime_test',true,true,false),
 ('hich_issuer_test',true,false,false),('hich_provisioner_test',true,false,false),
 ('hich_tenant_credential_test_control',true,false,false),('hich_security_owner_test',false,false,true)) expected(name,login,inherit,createrole)
 JOIN pg_roles r ON r.rolname=expected.name WHERE r.rolcanlogin=expected.login AND r.rolinherit=expected.inherit AND r.rolcreaterole=expected.createrole
 AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolreplication AND NOT r.rolbypassrls)<>6
 OR has_schema_privilege('hich_security_owner_test','provisioning_security','CREATE') THEN RAISE EXCEPTION 'Restricted role authority changed';END IF;
 IF EXISTS(SELECT FROM pg_auth_members m JOIN pg_roles r ON r.oid=m.roleid JOIN pg_roles s ON s.oid=m.member
 WHERE s.rolname='hich_security_owner_test' AND r.rolname ~ '^hich_t_o_' AND (m.inherit_option OR m.set_option)) THEN RAISE EXCEPTION 'Temporary tenant owner authority remains';END IF;
 IF EXISTS(SELECT FROM platform.company_profiles WHERE business_name='Phase07 native fixture')
 OR EXISTS(SELECT FROM platform.tenant_workers w WHERE tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name)) THEN RAISE EXCEPTION 'Native fixtures or workers already exist; inspect before recovery';END IF;
END;$$;
'@
    $granted = @'
BEGIN READ ONLY;
SET LOCAL statement_timeout='15s'; SET LOCAL lock_timeout='1s';
DO $$ DECLARE entry record;p record; BEGIN
 FOR entry IN SELECT * FROM (VALUES
 ('platform.lock_erp_core_upgrade(uuid,uuid)','hich_security_owner_test'),
 ('platform.prepare_erp_core_upgrade(uuid,uuid,uuid,bigint)','hich_security_owner_test'),
 ('platform.erp_core_upgrade_ready(uuid,uuid)','hich_security_owner_test'),
 ('platform.finish_erp_core_upgrade(uuid,uuid,text)','hich_security_owner_test'),
 ('platform.grant_erp_core_runtime(uuid)','hich_security_owner_test'),
 ('platform.attest_erp_core_readiness(uuid,boolean)','hich_security_owner_test'),
 ('platform.quarantine_erp_core_integrity(uuid,uuid)','hich_security_owner_test'),
 ('platform.erp_core_attempt_ready(uuid)','hich_issuer_test'),
 ('platform.invalidate_erp_core_attempt(uuid)','hich_issuer_test'),
 ('platform.erp_core_upgrade_receipt(uuid,uuid)','hich_issuer_test'),
 ('platform.start_erp_core_upgrade(uuid,uuid,integer)','hich_issuer_test'),
 ('platform.reserve_erp_core_nonce(uuid,text)','hich_issuer_test'),
 ('platform.claim_erp_core_upgrade(uuid)','hich_provisioner_test')) approved(signature,grantee) LOOP
 SELECT * INTO p FROM pg_proc WHERE oid=to_regprocedure(entry.signature);
 IF NOT FOUND OR pg_get_userbyid(p.proowner)<>'hich_migrator_test' OR NOT p.prosecdef
 OR NOT has_function_privilege(entry.grantee,entry.signature,'EXECUTE')
 OR EXISTS(SELECT FROM aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) a
 WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE' OR (a.grantee<>p.proowner AND (a.is_grantable OR a.grantee<>(SELECT oid FROM pg_roles WHERE rolname=entry.grantee))))
 THEN RAISE EXCEPTION 'Installed core function ACL differs from reviewed grant rationale';END IF;
 END LOOP;
 IF EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 CROSS JOIN LATERAL aclexplode(COALESCE(c.relacl,acldefault('r',c.relowner))) a
 WHERE n.nspname='platform' AND c.relname IN ('erp_core_feature_bindings','erp_core_readiness','erp_core_upgrade_jobs','erp_core_upgrade_receipts','erp_core_upgrade_audit')
 AND a.grantee<>c.relowner) THEN RAISE EXCEPTION 'Unexpected raw core table grant';END IF;
END;$$;
COMMIT;
'@
    Send-Sql ($identity + "`n" + $authority + "`nCOMMIT;")
    Write-Host 'PASS TEST identity, V48/V35, inactive V49, restricted roles and exact predecessor ACLs'
    if ($ResumeAfterPredecessorCorrection) {
        $uninstalled = $authority.Replace(' IF actual IS NULL OR actual NOT IN (entry.predecessor,entry.successor)', ' IF actual IS NULL OR actual<>entry.predecessor')
        $residual = @'
DO $$ BEGIN
 IF platform.central_history_fingerprint()<>'b17aed2818d055084943717e7839614e'
 OR billing.central_history_fingerprint()<>'e0c1598c8ae4259280c4a94851fc4d17'
 OR to_regclass('platform.erp_core_schema_history') IS NOT NULL
 OR to_regclass('platform.erp_core_feature_bindings') IS NOT NULL
 OR to_regclass('platform.erp_core_readiness') IS NOT NULL
 OR to_regclass('platform.erp_core_upgrade_jobs') IS NOT NULL
 OR to_regclass('platform.erp_core_upgrade_receipts') IS NOT NULL
 OR to_regclass('platform.erp_core_upgrade_audit') IS NOT NULL
 OR to_regprocedure('tenant_admission.authorize_erp_core_operation(text,text)') IS NOT NULL
 OR to_regprocedure('platform.authorize_erp_core_operation(text,text)') IS NOT NULL
 OR EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='provisioning_security'
 AND p.proname IN ('prepare_core_upgrade','configure_core_upgrade','inspect_core_upgrade','finish_core_upgrade'))
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure)
 IS DISTINCT FROM 'cf8ac3372a3747c556778b8f054e0c9e93d54603a2d5496ef10d8b2a0758637c'
 THEN RAISE EXCEPTION 'Residual installation state differs from verified failed-preflight boundary; stop';END IF;
END;$$;
'@
        Send-Sql ($identity + "`n" + $uninstalled + "`n" + $residual + "`nCOMMIT;")
        Write-Host 'PASS failed-preflight rollback boundary: exact original histories and predecessors; no core installation residue'
    }
    if ($ResumeNativeAfterInstalledPrerequisites) {
        $checkpoint = @'
DO $$ BEGIN
 IF (SELECT count(*) FROM platform.erp_core_schema_history)<>3
 OR (SELECT array_agg(version ORDER BY installed_rank) FROM platform.erp_core_schema_history WHERE success) IS DISTINCT FROM ARRAY['0','1','2']::varchar[]
 OR EXISTS(SELECT FROM platform.erp_core_schema_history WHERE NOT success OR installed_by<>'hich_migrator_test'
  OR (version='1' AND script<>'V1__erp_core_control.sql') OR (version='2' AND script<>'V2__independent_core_upgrades.sql'))
 OR platform.central_history_fingerprint()<>'b17aed2818d055084943717e7839614e'
 OR billing.central_history_fingerprint()<>'e0c1598c8ae4259280c4a94851fc4d17'
 OR EXISTS(SELECT FROM platform.erp_core_upgrade_jobs)
 OR EXISTS(SELECT FROM platform.erp_core_readiness)
 OR EXISTS(SELECT FROM platform.erp_core_upgrade_receipts)
 OR has_table_privilege('hich_security_owner_test','platform.erp_core_upgrade_jobs','SELECT')
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure)
 IS DISTINCT FROM '047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7'
 THEN RAISE EXCEPTION 'Installed native resume checkpoint changed; inspect before retry';END IF;
END;$$;
'@
        Invoke-Phase08Docker -A @('exec','--user','vscode',$workspace,'test','!','-e','/tmp/stage02d-verification/fixture/phase07-catalog-before.properties') | Out-Null
        Send-Sql ($identity + "`n" + $checkpoint + "`nCOMMIT;")
        Send-Sql $granted
        $null = Read-Source '/workspace/infrastructure/phase08/native/verify-core.sh' 'f9da3ceb141db0842673f90e674165b45b5e922a6fea14701e1166f3e96198e2'
        $null = Read-Source '/workspace/Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantCoreManifest.java' '7a917b18c5d6415552c45e3d48eda3d046652126f693d08a56831948045e9b13'
        $artifacts = @(
            @('/workspace/Backend/target/classes/com/saaserp/erp/platform/tenancy/infrastructure/TenantCoreManifest.class','95cd4a36595893b7089575855bba80f8f981f7b1825104d28efe14fe4fc5cf6a'),
            @('/workspace/Backend/target/phase08-native/classes/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase08CoreNativeAcceptance.class','629cfadf398923844cc89f44c4883bfa68ded92a24c3323d30cc561f12820718'),
            @('/workspace/Backend/target/phase08-native/classpath','e2d1b4dc1862ee57d0f80261ac0d1f419c802de9fec467393eb7838023721426')
        )
        foreach ($artifact in $artifacts) {
            $sum = (Invoke-Phase08Docker -A @('exec','--user','vscode',$workspace,'sha256sum',$artifact[0])) -join ''
            if ($sum.Split(' ')[0] -ne $artifact[1]) { throw 'Verified native artifact changed; stop instead of rebuilding or migrating' }
        }
        Write-Host 'PASS installed V1/V2/helpers/cleanup checkpoint and absent fixture journal; completed installation reused'
        $repair = Read-Source '/workspace/infrastructure/postgres/22_relocate_core_preparation_fence.sql' '12d9bd979c999c1dfe2605dc463a2130c329462a8f50003afff1ef31a3c16c27'
        $local = Join-Path ([IO.Path]::GetTempPath()) ('phase08-core-' + [Guid]::NewGuid().ToString('N'))
        [void][IO.Directory]::CreateDirectory($local)
        $remote = ((Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'mktemp','-d','/tmp/phase08-core.XXXXXXXX')) -join '').Trim()
        if ($remote -notmatch '^/tmp/phase08-core\.[A-Za-z0-9]{8}$') { throw 'Unexpected repair temporary directory' }
        $path = Join-Path $local '22_relocate_core_preparation_fence.sql'
        [IO.File]::WriteAllText($path,$repair,(New-Object Text.UTF8Encoding $false))
        $destination = $remote + '/22_relocate_core_preparation_fence.sql'
        Invoke-Phase08Docker -A @('cp',$path,($database + ':' + $destination)) | Out-Null
        Invoke-Phase08Docker -A @('exec','--user','root',$database,'chown','postgres:postgres',$destination) | Out-Null
        Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'chmod','600',$destination) | Out-Null
        $sum = (Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'sha256sum',$destination)) -join ''
        if ($sum.Split(' ')[0] -ne '12d9bd979c999c1dfe2605dc463a2130c329462a8f50003afff1ef31a3c16c27') { throw 'Copied repair digest changed; stop' }
        Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'psql','-X','-w','-q','-h','/var/run/postgresql','-U','hich_dev','--dbname=hich_erp_test','-v','ON_ERROR_STOP=1','-f',$destination)
        Write-Host 'PASS additive preparation fence relocation; no grants or historical migrations changed'
    } else {
    Workspace '--prepare'
    Write-Host 'PASS restricted control V1/V2 migration and cached compilation'
    # Recheck immediately after preparation; no privileged source is changed.
    Send-Sql ($identity + "`n" + $authority + "`nCOMMIT;")
    $local = Join-Path ([IO.Path]::GetTempPath()) ('phase08-core-' + [Guid]::NewGuid().ToString('N'))
    [void][IO.Directory]::CreateDirectory($local)
    $remote = ((Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'mktemp','-d','/tmp/phase08-core.XXXXXXXX')) -join '').Trim()
    if ($remote -notmatch '^/tmp/phase08-core\.[A-Za-z0-9]{8}$') { throw 'Unexpected temporary SQL directory; stop' }
    $files = @(
        @('21_configure_erp_core.sql',$installer,'57c07d0a9b7c7fae2cd56eb58cac90414d19596bc1900e2850b290d61599d81b'),
        @('erp_core_upgrade_capabilities.sql',$helper,'eb43987a1da7533f135e43c079870df007e8f0f3d5a6ee42c61321b8778ca330'),
        @('21_configure_erp_core_fixture.sql',$fixture,'62fa56c027a384c9a806d0a82d50b3b74a0229675122d13c55a475c9c0b1247a')
    )
    foreach ($file in $files) {
        $path = Join-Path $local $file[0]
        [IO.File]::WriteAllText($path,$file[1],(New-Object Text.UTF8Encoding $false))
        Invoke-Phase08Docker -A @('cp',$path,($database + ':' + $remote + '/' + $file[0])) | Out-Null
        Invoke-Phase08Docker -A @('exec','--user','root',$database,'chown','postgres:postgres',($remote + '/' + $file[0])) | Out-Null
        Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'chmod','600',($remote + '/' + $file[0])) | Out-Null
        $sum = (Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'sha256sum',($remote + '/' + $file[0]))) -join ''
        if ($sum.Split(' ')[0] -ne $file[2]) { throw 'Copied installer bytes changed; stop before installation' }
    }
    Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'psql','-X','-w','-q','-h','/var/run/postgresql','-U','hich_dev','--dbname=hich_erp_test','-v','ON_ERROR_STOP=1',
        '-f',($remote + '/21_configure_erp_core.sql'),'-f',($remote + '/21_configure_erp_core_fixture.sql'))
    }
    Send-Sql ($identity + "`n" + $authority + "`nCOMMIT;")
    Write-Host 'PASS installed exact core helpers and cleanup extension; temporary CREATE and owner authority absent'
    Send-Sql $granted
    if ($ResumeNativeAfterInstalledPrerequisites) {
        $repairPost = @'
DO $$ BEGIN
 IF (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.prepare_tenant_attempt(uuid,uuid)'::regprocedure)
 IS DISTINCT FROM 'f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5'
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='platform.reserve_tenant_resource(uuid,uuid,uuid)'::regprocedure)
 IS DISTINCT FROM '091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe'
 THEN RAISE EXCEPTION 'Relocated preparation fence not verified';END IF;
END;$$;
'@
        Send-Sql ($identity + "`n" + $checkpoint + "`n" + $repairPost + "`nCOMMIT;")
    }
    Workspace '--verify'
    $receipt = ((Invoke-Phase08Docker -A @('exec','--user','vscode',$workspace,'cat','/workspace/Backend/target/phase08-native/report.json')) -join "`n") | ConvertFrom-Json
    $expected = @('legacy-upgrade-no-billing-effects','committed-migration-recovery','stale-token-and-wrong-identity-denial','fresh-v3-activation','renewal','cross-tenant-denial','rollback','feature-fail-closed','exact-cleanup')
    if ($receipt.status -ne 'PASS' -or @(Compare-Object $expected @($receipt.cases)).Count -ne 0) { throw 'Native report missing mandatory cases or cleanup PASS' }
    Send-Sql ($identity + "`n" + $authority + "`nCOMMIT;")
    Send-Sql $granted
    if ($ResumeNativeAfterInstalledPrerequisites) { Send-Sql ($identity + "`n" + $checkpoint + "`n" + $repairPost + "`nCOMMIT;") }
    Invoke-Phase08Docker -A @('exec','--user','vscode',$workspace,'bash','/workspace/infrastructure/phase08/native/host-workspace-preflight.sh','--post')
} finally {
    try {
        if ($null -ne $remote -and $remote -match '^/tmp/phase08-core\.[A-Za-z0-9]{8}$') {
            Invoke-Phase08Docker -A @('exec','--user','postgres',$database,'rm','-rf','--',$remote) | Out-Null
        }
    } finally {
        try {
            if ($null -ne $local -and (Test-Path -LiteralPath $local)) { Remove-Item -LiteralPath $local -Recurse -Force }
        } finally { $OutputEncoding = $previousEncoding }
    }
}
Write-Host 'PASS Phase08 Stage02 native acceptance, owned-fixture cleanup, V48/V49 preservation and temporary SQL cleanup'
