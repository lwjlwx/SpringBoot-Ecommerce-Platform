param([int]$Port = 8080, [switch]$NoBrowser, [ValidateSet('demo','mysql')][string]$Profile = 'demo')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'scripts\find-java.ps1')
$java = Find-ProjectJava
$jar = Join-Path $PSScriptRoot 'release\commerce-platform.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw 'Missing release/commerce-platform.jar. Run build.ps1 first.' }
$runtimeDir = Join-Path $PSScriptRoot '.runtime'
$logDir = Join-Path $PSScriptRoot 'logs'
New-Item -ItemType Directory -Path $runtimeDir,$logDir -Force | Out-Null
$pidFile = Join-Path $runtimeDir 'server.pid'
$url = "http://127.0.0.1:$Port"
if (Test-Path -LiteralPath $pidFile) {
    $savedPid = Get-Content -LiteralPath $pidFile -Raw
    $existing = Get-CimInstance Win32_Process -Filter "ProcessId = $([int]$savedPid)" -ErrorAction SilentlyContinue
    if (-not $existing -and (Get-Process -Id ([int]$savedPid) -ErrorAction SilentlyContinue)) {
        throw 'Cannot verify the saved process command line. Run this script from your normal Windows account.'
    }
    if ($existing -and $existing.CommandLine.Contains($jar)) {
        if ($existing.CommandLine -match '--server.port=(\d+)') { $url = "http://127.0.0.1:$($Matches[1])" }
        Write-Host "YUNJI is already running. $url"
        if (-not $NoBrowser) { Start-Process $url }
        exit 0
    }
}
$probe = [System.Net.Sockets.TcpClient]::new()
$occupied = $false
try { $probe.Connect([System.Net.IPAddress]::Loopback, $Port); $occupied = $true } catch { } finally { $probe.Dispose() }
if ($occupied) { throw "Port $Port is in use. Stop the other service or run: ./start.ps1 -Port 8081" }
$stdout = Join-Path $logDir 'server.log'
$stderr = Join-Path $logDir 'server-error.log'
$arguments = @('-Dfile.encoding=UTF-8','-Xms128m','-Xmx768m','-jar',('"' + $jar + '"'),"--server.port=$Port","--spring.profiles.active=$Profile")
$process = Start-Process -FilePath $java -ArgumentList $arguments -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -RedirectStandardOutput $stdout -RedirectStandardError $stderr -PassThru
Set-Content -LiteralPath $pidFile -Value $process.Id -Encoding ascii
Write-Host "Starting YUNJI with Java: $java"
$ready = $false
for ($attempt = 0; $attempt -lt 90; $attempt++) {
    $process.Refresh()
    if ($process.HasExited) { throw "Server exited. Check $stdout and $stderr" }
    try {
        $result = Invoke-WebRequest -Uri "$url/api/health" -UseBasicParsing -TimeoutSec 2
        if ($result.StatusCode -eq 200) { $ready = $true; break }
    } catch { Start-Sleep -Milliseconds 1000 }
}
if (-not $ready) { throw "Startup timed out. Server PID: $($process.Id). See logs/server.log." }
Write-Host "YUNJI is ready: $url"
Write-Host 'Buyer: buyer / buyer123 | Merchant: merchant / merchant123 | Admin: admin / admin123'
if (-not $NoBrowser) { Start-Process $url }

