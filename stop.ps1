$ErrorActionPreference = 'Stop'
$pidFile = Join-Path $PSScriptRoot '.runtime\server.pid'
if (-not (Test-Path -LiteralPath $pidFile)) { Write-Host 'No saved server process.'; exit 0 }
$serverProcessId = [int](Get-Content -LiteralPath $pidFile -Raw)
$jar = Join-Path $PSScriptRoot 'release\commerce-platform.jar'
$processInfo = Get-CimInstance Win32_Process -Filter "ProcessId = $serverProcessId" -ErrorAction SilentlyContinue
if (-not $processInfo -and (Get-Process -Id $serverProcessId -ErrorAction SilentlyContinue)) {
    throw 'Cannot verify the saved process command line. Run this script from your normal Windows account. No process was stopped.'
}
if ($processInfo) {
    if (-not $processInfo.CommandLine.Contains($jar)) { throw 'The PID belongs to another application. No process was stopped.' }
    $ownedProcess = [System.Diagnostics.Process]::GetProcessById($serverProcessId)
    $ownedProcess.Kill()
    if (-not $ownedProcess.WaitForExit(20000)) { throw 'The server did not stop within 20 seconds.' }
    $ownedProcess.Dispose()
    Write-Host 'YUNJI stopped. Database files, orders and accounts were preserved.'
} else { Write-Host 'YUNJI is already stopped.' }
Remove-Item -LiteralPath $pidFile -Force

