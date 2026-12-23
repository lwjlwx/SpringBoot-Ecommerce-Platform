$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'scripts\mysql-local.ps1')
$paths = Get-LocalMysqlPaths -ProjectRoot $PSScriptRoot
$settings = Read-LocalMysqlSettings -Paths $paths
if (-not $settings) { Write-Host 'No local MySQL instance has been initialized in this project.'; exit 0 }
# Verify both owners before stopping either component. H2 mode is explicitly refused.
$app = Get-ProjectMysqlApp -Paths $paths -DbPort ([int]$settings.Port)
$mysqlProcess = Get-ProjectMysqlProcess -Paths $paths -MysqlBin $settings.MysqlBin
if ($app) {
    $shell = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    & $shell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'stop.ps1')
    if ($LASTEXITCODE -ne 0) { throw 'Application shutdown failed. MySQL was left running.' }
}
if (Test-Path -LiteralPath $paths.AppState) { Remove-Item -LiteralPath $paths.AppState -Force }
if ($mysqlProcess) {
    $mysqladmin = Join-Path $settings.MysqlBin 'mysqladmin.exe'
    Push-Location -LiteralPath $paths.Local
    try {
        & $mysqladmin '--defaults-extra-file=root-client.ini' --connect-timeout=5 shutdown
        if ($LASTEXITCODE -ne 0) { throw 'MySQL did not accept graceful shutdown. Inspect its log; no process was killed.' }
    } finally { Pop-Location }
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        if (-not (Get-ProjectMysqlProcess -Paths $paths -MysqlBin $settings.MysqlBin)) { break }
        Start-Sleep -Seconds 1
    }
    if (Get-ProjectMysqlProcess -Paths $paths -MysqlBin $settings.MysqlBin) {
        throw 'MySQL is still shutting down after 60 seconds. No process was killed and the data was preserved.'
    }
}
foreach ($pidPath in @($paths.Pid, $paths.LauncherPid)) {
    if (Test-Path -LiteralPath $pidPath) { Remove-Item -LiteralPath $pidPath -Force }
}
Write-Host 'The project-owned MySQL instance is stopped. Its database and credentials remain in .mysql-local/. Existing MySQL Windows services were not changed.'
