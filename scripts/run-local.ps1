<#
.SYNOPSIS
    Starts PostgreSQL, RabbitMQ, the backend and the worker on this machine.
.DESCRIPTION
    Uses Docker from Windows if it is installed, otherwise Docker inside the default WSL distribution.
    Logs and process ids are written to .run/, which Git ignores.
.EXAMPLE
    .\scripts\run-local.ps1
.EXAMPLE
    .\scripts\run-local.ps1 -Stop
#>
param([switch]$Stop)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Backend = Join-Path $Root 'core-backend'
$Worker = Join-Path $Root 'ai-service'
$RunDir = Join-Path $Root '.run'
$PidFile = Join-Path $RunDir 'processes.csv'
$HealthUrl = 'http://localhost:8081/actuator/health/readiness'
$UseWsl = -not (Get-Command docker -ErrorAction SilentlyContinue)

function Assert-Success([string]$Step) {
    if ($LASTEXITCODE -ne 0) { throw "$Step failed with exit code $LASTEXITCODE." }
}

function Invoke-Compose {
    if ($UseWsl) { wsl.exe --cd $Root -- docker compose @args }
    else { docker compose --project-directory $Root @args }
    Assert-Success "docker compose $args"
}

# Remembers the start time too, because Windows reuses process ids.
function Save-Process($Process) {
    [pscustomobject]@{ Id = $Process.Id; Started = $Process.StartTime.Ticks } |
        Export-Csv $PidFile -Append -NoTypeInformation
}

function Get-SavedProcess {
    if (-not (Test-Path $PidFile)) { return }
    foreach ($entry in Import-Csv $PidFile) {
        $process = Get-Process -Id $entry.Id -ErrorAction SilentlyContinue
        if ($process -and $process.StartTime.Ticks -eq [long]$entry.Started) { $process }
    }
}

function Stop-SavedProcess {
    foreach ($process in @(Get-SavedProcess)) {
        # /T includes child processes, such as the service behind cmd.exe.
        taskkill.exe /PID $process.Id /T /F | Out-Null
    }
    if (Test-Path $PidFile) { Remove-Item $PidFile }
}

# cmd.exe does the redirection. Start-Process -Redirect* would let the service inherit this script's
# output handles, and a caller that captures the output would wait until the service stops.
function Start-Logged([string]$Name, [string]$Command, [string]$Directory) {
    $log = Join-Path $RunDir $Name
    $process = Start-Process cmd.exe -ArgumentList "/d /c `"$Command > `"$log.out.log`" 2> `"$log.err.log`"`"" `
        -WorkingDirectory $Directory -WindowStyle Hidden -PassThru
    Save-Process $process
    $process
}

function Wait-Until([string]$Name, $Process, [int]$Seconds, [scriptblock]$Ready) {
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $deadline) {
        if (& $Ready) { return }
        if ($Process.HasExited) { throw "The $Name stopped during startup. See $RunDir\$Name.*.log." }
        Start-Sleep -Seconds 1
    }
    throw "The $Name was not ready after $Seconds seconds. See $RunDir\$Name.*.log."
}

if ($Stop) {
    # Containers first: the saved processes include the one that keeps WSL alive.
    Invoke-Compose stop
    Stop-SavedProcess
    Write-Host 'Stopped. Data is kept in Docker volumes.'
    return
}

foreach ($file in '.env', 'core-backend\env.properties', 'ai-service\.env') {
    if (-not (Test-Path (Join-Path $Root $file))) { throw "Missing $file. Copy its example file and fill it in (see README.md)." }
}
if (@(Get-SavedProcess).Count -gt 0) { throw 'Already running. Use -Stop first.' }
if (Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue) { throw 'Port 8081 is already in use.' }
New-Item -ItemType Directory -Force $RunDir | Out-Null
if (Test-Path $PidFile) { Remove-Item $PidFile }

try {
    Write-Host 'Starting PostgreSQL and RabbitMQ...'
    if ($UseWsl) {
        # WSL shuts down, and the containers with it, when no session is open.
        Save-Process (Start-Process wsl.exe -ArgumentList '--', 'sleep', 'infinity' -WindowStyle Hidden -PassThru)
    }
    # The containers of the full Docker setup would compete for the same database and queues.
    Invoke-Compose stop web worker backend
    Invoke-Compose up -d --wait postgres rabbitmq

    Write-Host 'Building the backend...'
    Push-Location $Backend
    try { .\mvnw.cmd -B -q -ntp -DskipTests package; Assert-Success 'Backend build' } finally { Pop-Location }
    $jar = Get-ChildItem (Join-Path $Backend 'target') -Filter 'core-backend-*.jar' | Select-Object -First 1

    Write-Host 'Installing worker requirements...'
    $python = Join-Path $Worker 'venv\Scripts\python.exe'
    if (-not (Test-Path $python)) { python -m venv (Join-Path $Worker 'venv'); Assert-Success 'Creating the venv' }
    & $python -m pip install -q --disable-pip-version-check -r (Join-Path $Worker 'requirements.txt')
    Assert-Success 'pip install'

    Write-Host 'Starting the backend...'
    $process = Start-Logged 'backend' "java -jar `"$($jar.FullName)`"" $Backend
    Wait-Until 'backend' $process 120 {
        try { (Invoke-WebRequest $HealthUrl -UseBasicParsing -TimeoutSec 2).StatusCode -eq 200 } catch { $false }
    }

    Write-Host 'Starting the worker (the first run downloads the OCR models)...'
    $process = Start-Logged 'worker' "`"$python`" -u app.py" $Worker
    Wait-Until 'worker' $process 600 {
        [bool](Select-String -Path (Join-Path $RunDir 'worker.err.log') -Pattern 'Waiting for OCR requests' -Quiet)
    }
} catch {
    Write-Host 'Startup failed, stopping what was started.'
    try { Invoke-Compose stop } catch { Write-Warning $_ }
    Stop-SavedProcess
    throw
}

Write-Host ''
Write-Host 'Ready.'
Write-Host '  API          http://localhost:8081/api/v1'
Write-Host '  RabbitMQ UI  http://localhost:15672 (default port)'
Write-Host "  Logs         $RunDir"
Write-Host '  Stop with    .\scripts\run-local.ps1 -Stop'
