# Thin Windows PowerShell 5.1 host bridge. All program logic runs from files in containers.
param([switch]$AuthorizedIsolatedTestAcceptance)
$ErrorActionPreference = 'Stop'
if (!$AuthorizedIsolatedTestAcceptance) { throw 'Explicit isolated TEST authorization required' }
$workspace = 'saas2-workspace-1'
$database = 'saas2-sonar-verification-db'
function Invoke-OwnerDocker([string[]]$A) {
    & docker.exe @A
    if ($LASTEXITCODE -ne 0) { throw ('Docker exit=' + $LASTEXITCODE + ': ' + ($A -join ' ')) }
}
# No embedded shell/program source, text pipelines, JSON payload arguments or custom marshaller.
$db = @(Invoke-OwnerDocker -A @('inspect',$database) | ConvertFrom-Json)[0]
$ws = @(Invoke-OwnerDocker -A @('inspect',$workspace) | ConvertFrom-Json)[0]
$run = '6276bd6cbde1477fadc6df7bd80546c3'
if (!$db.State.Running -or !$ws.State.Running -or $db.Name -ne ('/' + $database) -or $ws.Name -ne ('/' + $workspace)) { throw 'Original running containers required' }
if ($db.Config.Labels.'verification.run' -ne $run -or $db.Config.Labels.'verification.purpose' -ne 'saas2-sonar-verification' -or $db.Config.Cmd[-1] -ne ('sonar-' + $run)) { throw 'Original isolated cluster required' }
$original = $db.Config.Labels.'verification.workspace'
if ($original -notmatch '^[a-f0-9]{12,64}$' -or !$ws.Id.StartsWith($original)) { throw 'Original workspace required' }
$mount = @($db.Mounts | Where-Object { $_.Destination -eq '/var/lib/postgresql/data' -and $_.Type -eq 'volume' })
if ($mount.Count -ne 1 -or $mount[0].Name -ne ('saas2-sonar-verification-data-' + $run)) { throw 'Original volume required' }
$volume = @(Invoke-OwnerDocker -A @('volume','inspect',$mount[0].Name) | ConvertFrom-Json)[0]
if ($volume.Labels.'verification.run' -ne $run -or $volume.Labels.'verification.purpose' -ne 'saas2-sonar-verification') { throw 'Original volume labels required' }
$net = @($db.NetworkSettings.Networks.PSObject.Properties | Where-Object { $_.Value.IPAddress -eq '172.18.0.5' })
if ($net.Count -ne 1 -or $null -eq $ws.NetworkSettings.Networks.PSObject.Properties[$net[0].Name] -or $ws.NetworkSettings.Networks.PSObject.Properties[$net[0].Name].Value.NetworkID -ne $net[0].Value.NetworkID) { throw 'Pinned shared network required' }
$finish = (Invoke-OwnerDocker -A @('exec','--user','vscode',$workspace,'sha256sum','/workspace/infrastructure/phase08/native/finish-native.sh')) -join ''
if ($finish.Split(' ')[0] -ne 'cc0fe5f58d03e027ffca38de581d848115c04e9dc7f917f606691f95cc51787c') { throw 'Workspace verifier changed' }
$sum = (Invoke-OwnerDocker -A @('exec','--user','vscode',$workspace,'sha256sum','/tmp/phase08-stage02-owner/bundle.sha256')) -join ''
if ($sum.Split(' ')[0] -ne 'e0cc10db92a9be293ddf13b77763543fb6d52075adf6b75aad4a57e8ae72109e') { throw 'Owner SQL bundle changed' }
$network = @(Invoke-OwnerDocker -A @('network','inspect',$net[0].Name) | ConvertFrom-Json)[0]
if ($network.Id -ne $net[0].Value.NetworkID -or $db.Id -notin @($network.Containers.PSObject.Properties.Name) -or $ws.Id -notin @($network.Containers.PSObject.Properties.Name)) { throw 'Original network membership required' }
$local = Join-Path ([IO.Path]::GetTempPath()) ('phase08-' + [Guid]::NewGuid().ToString('N'))
$remote = '/tmp/phase08-stabilized.' + [Guid]::NewGuid().ToString('N')
$failure = $null
$cleanup = @()
try {
    Invoke-OwnerDocker -A @('cp',($workspace + ':/tmp/phase08-stage02-owner'),$local)
    Invoke-OwnerDocker -A @('cp',$local,($database + ':' + $remote))
    Invoke-OwnerDocker -A @('exec','--user','root',$database,'chown','-R','postgres:postgres',$remote)
    $copied = (Invoke-OwnerDocker -A @('exec','--user','postgres',$database,'sha256sum',($remote + '/bundle.sha256'))) -join ''
    if ($copied.Split(' ')[0] -ne 'e0cc10db92a9be293ddf13b77763543fb6d52075adf6b75aad4a57e8ae72109e') { throw 'Copied SQL bundle changed' }
    # BusyBox supports -c; the pinned manifest above enforces its exact strict contents.
    Invoke-OwnerDocker -A @('exec','--user','postgres','-w',$remote,$database,'sha256sum','-c','bundle.sha256')
    Invoke-OwnerDocker -A @('exec','--user','postgres',$database,'bash',($remote + '/postgres-acceptance.sh'),'--scope')
    Invoke-OwnerDocker -A @('exec','--user','postgres',$database,'bash',($remote + '/postgres-acceptance.sh'),'--fixture')
    Invoke-OwnerDocker -A @('exec','--user','vscode',$workspace,'bash','/workspace/infrastructure/phase08/native/finish-native.sh','--recover')
    Invoke-OwnerDocker -A @('exec','--user','postgres',$database,'bash',($remote + '/postgres-acceptance.sh'),'--repair')
    Invoke-OwnerDocker -A @('exec','--user','vscode',$workspace,'bash','/workspace/infrastructure/phase08/native/finish-native.sh','--verify')
    Invoke-OwnerDocker -A @('exec','--user','postgres',$database,'bash',($remote + '/postgres-acceptance.sh'),'--postflight')
} catch { $failure = $_ } finally {
    try { Invoke-OwnerDocker -A @('exec','--user','postgres',$database,'rm','-rf','--',$remote) } catch { $cleanup += $_.Exception.Message }
    try { if (Test-Path -LiteralPath $local) { Remove-Item -LiteralPath $local -Recurse -Force } } catch { $cleanup += $_.Exception.Message }
}
if ($null -ne $failure) { throw ($failure.Exception.Message + '; cleanup: ' + ($cleanup -join '; ')) }
if ($cleanup.Count -gt 0) { throw ($cleanup -join '; ') }
Invoke-OwnerDocker -A @('exec','--user','vscode',$workspace,'bash','/workspace/infrastructure/phase08/native/finish-native.sh','--accept')
