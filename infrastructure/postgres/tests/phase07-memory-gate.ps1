param([string]$WorkspaceContainer = '')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$reportDir = Join-Path $root '.phase07-memory-gate'
$reportPath = Join-Path $reportDir 'report.json'
New-Item -ItemType Directory -Force -Path $reportDir | Out-Null
$samples = New-Object System.Collections.ArrayList
$reasons = New-Object System.Collections.ArrayList
$reserve = [long]536870912
$started = [DateTimeOffset]::UtcNow
$pgName = 'saas2-sonar-verification-db'
$workspace = $WorkspaceContainer
$runId = [Guid]::NewGuid().ToString('N')
$workloadDir = '/workspace/.phase07-memory-gate/' + $runId + '/phase07-memory-gate'
$markerEpoch = [long]0
$companyCount = 0

function Invoke-Docker([string[]]$Arguments) {
    $output = & docker.exe @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "docker $($Arguments[0]) failed: $output" }
    return ,@($output)
}
function Bytes([string]$value) {
    if ($value -notmatch '^\s*([0-9]+(?:\.[0-9]+)?)\s*([KMGTP]?i?B|B)\s*$') { throw "Unrecognized Docker memory value: $value" }
    $factor = switch ($Matches[2]) { 'B' { 1 } 'kB' { 1000 } 'KB' { 1000 } 'KiB' { 1024 } 'MB' { 1000000 } 'MiB' { 1048576 } 'GB' { 1000000000 } 'GiB' { 1073741824 } 'TB' { 1000000000000 } 'TiB' { 1099511627776 } default { throw "Unknown unit" } }
    return [long]([double]$Matches[1] * $factor)
}
$pgScriptPath = '/tmp/phase07-memory-probe-' + $runId + '.sh'
$probeCopied = $false
function Sample([string]$phase) {
    $raw = Invoke-Docker @('exec',$pgName,'sh',$pgScriptPath)
        $values = @{}; $backends = New-Object System.Collections.ArrayList
    foreach ($line in $raw) {
        $line = [string]$line
        if ($line -match '^tenant_pid=([0-9]+)$') {
            [void]$backends.Add(@{pid=[int]$Matches[1];kind='tenant'})
        } elseif ($line -match '^([a-z_]+)=([0-9]+)$') { $values[$Matches[1]]=[long]$Matches[2] }
    }
    foreach ($key in @('cgroup_current','cgroup_peak','swap_current','event_oom','event_oom_kill','stat_anon','stat_file','stat_shmem','engine_available')) { if (-not $values.ContainsKey($key)) { throw "Missing PostgreSQL $key" } }
    $stats = Invoke-Docker @('stats','--no-stream','--format','{{.Name}}|{{.MemUsage}}')
    [long]$dockerUsed=0
    $containers=@{}
    foreach ($line in $stats) {
        if ([string]$line -match '^([^|]+)\|([^/]+)\s*/') {
            $used=Bytes $Matches[2]; $containers[$Matches[1]]=$used; $dockerUsed+=$used
        }
    }
    if ($containers.Count -lt 2) { throw 'Docker memory stats incomplete' }
    [long]$workspaceMemory=0
    $wsReading=Invoke-Docker @('exec',$workspace,'cat','/sys/fs/cgroup/memory.current')
    $workspaceMemory=[long](($wsReading -join '').Trim())
    $wsName=((Invoke-Docker @('inspect','--format','{{.Name}}',$workspace)) -join '').Trim().TrimStart('/')
    if (-not $containers.ContainsKey($pgName) -or -not $containers.ContainsKey($wsName)) { throw 'PostgreSQL or workspace container absent from Docker stats' }
    $dockerUsed += [Math]::Max(0,$values.cgroup_current-$containers[$pgName])
    $dockerUsed += [Math]::Max(0,$workspaceMemory-$containers[$wsName])
    $os=Get-CimInstance Win32_OperatingSystem
    $tenant=@($backends | Where-Object { $_.kind -eq 'tenant' })
    $record=@{
        epoch_ms=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds(); phase=$phase; workload_marker_epoch_ms=$markerEpoch
        workload_elapsed_ms=($(if($markerEpoch -gt 0){[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()-$markerEpoch}else{0}))
        companies=$companyCount; postgres=$values; backends=@($backends); tenant_backend_count=$tenant.Count
        docker_used_bytes=$dockerUsed; docker_available_bytes=([Math]::Min(($engineBytes-$dockerUsed),$values.engine_available))
        containers=$containers; workspace_cgroup_bytes=$workspaceMemory
        windows_free_bytes=([long]$os.FreePhysicalMemory * 1024)
    }
    [void]$samples.Add($record)
}
try {
    Invoke-Docker @('version','--format','{{.Server.Version}}') | Out-Null
    $pg = (Invoke-Docker @('inspect','--format','{{.State.Running}}',$pgName)) -join ''
    if ($pg.Trim() -ne 'true') { throw "Pinned verification PostgreSQL is not running (inspect=$pg)" }
    if (-not $workspace) {
        $candidates=@()
        foreach ($id in (Invoke-Docker @('ps','-q'))) {
            & docker.exe exec ([string]$id) test -f /workspace/infrastructure/postgres/tests/phase07-memory-workload.sh 2>$null | Out-Null
            if ($LASTEXITCODE -eq 0) { $candidates+=([string]$id) }
        }
        if ($candidates.Count -ne 1) { throw "Expected one running workspace container; found $($candidates.Count). Pass -WorkspaceContainer explicitly." }
        $workspace=$candidates[0]
    }
    $engineBytes=[long](((Invoke-Docker @('info','--format','{{.MemTotal}}')) -join '').Trim())
    if ($engineBytes -le $reserve) { throw 'Docker engine memory is below the mandatory reserve' }
    Invoke-Docker @('exec',$workspace,'sh','-n','/workspace/infrastructure/postgres/tests/phase07-memory-status.sh') | Out-Null
    Invoke-Docker @('exec',$workspace,'bash','-n','/workspace/infrastructure/postgres/tests/phase07-memory-workload.sh') | Out-Null
    Invoke-Docker @('exec',$workspace,'sh','/workspace/infrastructure/postgres/tests/phase07-memory-status.sh',$runId,'preflight') | Out-Null
    Invoke-Docker @('exec',$workspace,'bash','/workspace/infrastructure/postgres/tests/phase07-memory-workload.sh','--preflight') | Out-Null
    $probeHostPath=Join-Path $PSScriptRoot 'phase07-memory-probe.sh'
    Invoke-Docker @('cp',$probeHostPath,($pgName + ':' + $pgScriptPath)) | Out-Null
    $probeCopied=$true
    Invoke-Docker @('exec',$pgName,'sh','-n',$pgScriptPath) | Out-Null
    Sample 'baseline'
    Invoke-Docker @('exec','-d','-e',('PHASE07_MEMORY_RUN_ID=' + $runId),$workspace,'bash','/workspace/infrastructure/postgres/tests/phase07-memory-workload.sh') | Out-Null
    $deadline=[DateTimeOffset]::UtcNow.AddSeconds(360)
    $activeCount=0
    while ([DateTimeOffset]::UtcNow -lt $deadline) {
        $state=((Invoke-Docker @('exec',$workspace,'sh','/workspace/infrastructure/postgres/tests/phase07-memory-status.sh',$runId,'state')) -join '').Trim()
        if ($state -eq 'done') { break }
        if ($state -eq 'active') {
            $markerText=(Invoke-Docker @('exec',$workspace,'cat',"$workloadDir/active.marker")) -join "`n"
            if ($markerText -notmatch 'start_epoch_ms=([0-9]+)') { throw 'Workload active marker missing timestamp' }
            $markerEpoch=[long]$Matches[1]
            if ($markerText -notmatch 'companies=([0-9]+)') { throw 'Workload company count absent' }
            $companyCount=[int]$Matches[1]
            Sample 'active'; $activeCount++
        }
        Start-Sleep -Milliseconds 800
    }
    if ([DateTimeOffset]::UtcNow -ge $deadline) { throw 'Host runner exceeded six-minute bound; workload has its own 240-second termination and cleanup fallback' }
    Sample 'after'
    $exitText=(Invoke-Docker @('exec',$workspace,'cat',"$workloadDir/exit.marker")) -join "`n"
    $cleanupText=(Invoke-Docker @('exec',$workspace,'cat',"$workloadDir/cleanup.marker")) -join ''
    $capacityText=(Invoke-Docker @('exec',$workspace,'cat',"$workloadDir/companies-25.txt")) -join "`n"
    $resourceCsv=(Invoke-Docker @('exec',$workspace,'cat',"$workloadDir/companies-25-resources.csv")) -join "`n"
    if ($activeCount -lt 2) { [void]$reasons.Add('Fewer than two active memory samples') }
    if ($cleanupText -notmatch 'fixture_close_completed=true|PASS exact Phase07 TEST fixture cleanup') { [void]$reasons.Add('Exact TEST fixture cleanup not confirmed') }
    if ($exitText -notmatch 'cleanup_exit=0') { [void]$reasons.Add('TEST fixture cleanup process failed') }
    if ($exitText -notmatch 'workload_exit=(0|1)(\s|$)') { [void]$reasons.Add('Workload did not complete within its bound') }
    if ($capacityText -notmatch 'companies=25' -or $capacityText -notmatch 'users=100' -or $capacityText -notmatch 'samples=1000' -or $capacityText -notmatch 'scheduled_throughput=100\.0') { [void]$reasons.Add('Representative workload shape was not sustained') }
    if ($capacityText -notmatch 'peak_connections=([0-9]+)') { [void]$reasons.Add('Workload connection count absent') } else { $peakConnections=[int]$Matches[1] }
    if ($capacityText -notmatch 'peak_physical=([0-9]+)') { [void]$reasons.Add('Workload physical count absent') } else { $peakPhysical=[int]$Matches[1] }
    if ($peakPhysical -lt 20 -or $peakConnections -lt 25) { [void]$reasons.Add('Representative physical backend load not reached') }
    if ($capacityText -notmatch 'successful_writes=([0-9]+)') { [void]$reasons.Add('Write reconciliation absent') } else { $writes=[int]$Matches[1] }
    if ($capacityText -notmatch 'observed_writes=([0-9]+)' -or $writes -ne [int]$Matches[1]) { [void]$reasons.Add('Write reconciliation failed') }
    if ($capacityText -notmatch 'leakage_or_corruption=0' -or $capacityText -notmatch 'deadlocks=0') { [void]$reasons.Add('Isolation or deadlock guard failed') }
    $oneCompanyText=(Invoke-Docker @('exec',$workspace,'cat',"$workloadDir/companies-1.txt")) -join "`n"
    if ($oneCompanyText -notmatch 'samples=1000' -or $oneCompanyText -notmatch 'peak_physical=2') { [void]$reasons.Add('Controlled two-backend stage not reached') }
    $active=@($samples | Where-Object { $_.phase -eq 'active' })
    $qualified=@($active | Where-Object { $_.tenant_backend_count -ge 20 })
    if ($qualified.Count -lt 2) { [void]$reasons.Add('No correlated cgroup samples with 20 tenant backends') }
    [long]$baselinePg=$samples[0].postgres.cgroup_current
    [long]$peakPg=0
    foreach ($s in $samples) { $peakPg=[Math]::Max($peakPg,[long]$s.postgres.cgroup_current) }
    $low=@($active | Where-Object { $_.companies -eq 1 -and $_.tenant_backend_count -eq 2 })
    if ($low.Count -lt 2) { [void]$reasons.Add('Controlled two-backend memory plateau absent') }
    [long]$lowPeak=0
    foreach ($s in $low) { $lowPeak=[Math]::Max($lowPeak,[long]$s.postgres.cgroup_current) }
    [long]$growthPerBackend=0
    foreach ($s in $qualified) {
        $fromBaseline=[Math]::Ceiling([Math]::Max(0,$s.postgres.cgroup_current-$baselinePg)/$s.tenant_backend_count)
        $fromLow=[Math]::Ceiling([Math]::Max(0,$s.postgres.cgroup_current-$lowPeak)/($s.tenant_backend_count-2))
        $growthPerBackend=[Math]::Max($growthPerBackend,[Math]::Max($fromBaseline,$fromLow))
    }
    # Double measured aggregate growth; retain a 4 MiB floor per extra backend.
    # Aggregate growth includes cache/shared pages once; it is not private RSS.
    [long]$perBackend=[Math]::Max(4194304,2*$growthPerBackend)
    # 32 tenant backends plus the one additional runtime control backend.
    [long]$projected=33*$perBackend
    [long]$minEngineHeadroom=[long]::MaxValue
    [long]$minWindowsFree=[long]::MaxValue
    foreach ($s in $samples) { $minEngineHeadroom=[Math]::Min($minEngineHeadroom,[long]$s.docker_available_bytes); $minWindowsFree=[Math]::Min($minWindowsFree,[long]$s.windows_free_bytes) }
    if ($growthPerBackend -le 0) { [void]$reasons.Add('Incremental cgroup growth was not measurable') }
    [long]$baselineSwap=$samples[0].postgres.swap_current
    if (@($samples | Where-Object { $_.postgres.swap_current -gt $baselineSwap }).Count -gt 0) { [void]$reasons.Add('PostgreSQL swap grew during measurement') }
    if ($minEngineHeadroom -lt $projected+$reserve) { [void]$reasons.Add('Docker engine cannot retain 512 MiB after projected 33 backends') }
    if ($minWindowsFree -lt $projected+$reserve) { [void]$reasons.Add('Windows host cannot retain 512 MiB after projected 33 backends') }
    if (@($samples | Where-Object { $_.postgres.event_oom -gt 0 -or $_.postgres.event_oom_kill -gt 0 }).Count -gt 0) { [void]$reasons.Add('PostgreSQL OOM event observed') }
    $failureKind='none'
    if ($reasons.Count -gt 0) {
        $memoryReasons=@($reasons | Where-Object { $_ -match 'cannot retain 512 MiB|swap grew|OOM event' })
        $failureKind=if($memoryReasons.Count -eq $reasons.Count){'memory_safety'}else{'measurement_incomplete'}
    }
    $summary=@{ workload_exit=$exitText; cleanup=$cleanupText; workload=$capacityText; workload_resources_csv=$resourceCsv; peak_connections=$peakConnections; peak_physical=$peakPhysical; baseline_postgres_bytes=$baselinePg; peak_postgres_bytes=$peakPg; memory_method='aggregate_cgroup_two_levels_2x_margin'; private_backend_bytes=$null; private_memory_measured=$false; low_stage_postgres_bytes=$lowPeak; one_company_workload=$oneCompanyText; measured_growth_per_backend_bytes=$growthPerBackend; conservative_per_backend_bytes=$perBackend; projected_33_backend_bytes=$projected; min_engine_available_bytes=$minEngineHeadroom; min_windows_free_bytes=$minWindowsFree; mandatory_reserve_bytes=$reserve; minimum_engine_total_bytes=($engineBytes+[Math]::Max(0,$projected+$reserve-$minEngineHeadroom)); minimum_windows_total_bytes=([long](Get-CimInstance Win32_OperatingSystem).TotalVisibleMemorySize*1024+[Math]::Max(0,$projected+$reserve-$minWindowsFree)) }
} catch { $failureKind='runner_execution'; [void]$reasons.Add($_.Exception.Message) } finally {
    if ($probeCopied) { & docker.exe exec $pgName rm -f $pgScriptPath 2>$null | Out-Null; if ($LASTEXITCODE -ne 0) { [void]$reasons.Add('PostgreSQL probe cleanup failed') } }
}
$status=if($reasons.Count -eq 0){'PASS'}else{'FAIL'}
$report=@{ schema='phase07.memory_gate.v2'; failure_kind=$failureKind; status=$status; started_utc=$started.ToString('o'); finished_utc=([DateTimeOffset]::UtcNow).ToString('o'); postgres_container=$pgName; workspace_container=$workspace; engine_total_bytes=$engineBytes; reasons=@($reasons); summary=$summary; samples=@($samples) }
$report | ConvertTo-Json -Depth 12 | Set-Content -Encoding UTF8 $reportPath
Write-Host "Phase 07 memory gate: $status - $reportPath"
if($status -ne 'PASS'){ exit 1 }
