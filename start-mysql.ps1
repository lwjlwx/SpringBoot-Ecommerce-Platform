param(
    [ValidateRange(1024,65535)][int]$Port = 8080,
    [ValidateRange(1024,65535)][int]$DbPort = 3307,
    [string]$MysqlBin,
    [switch]$NoBrowser
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'scripts\mysql-local.ps1')
$paths = Get-LocalMysqlPaths -ProjectRoot $PSScriptRoot
$settings = Read-LocalMysqlSettings -Paths $paths
if ($settings -and [int]$settings.Port -ne $DbPort) {
    throw "This instance was created on port $($settings.Port). Pass -DbPort $($settings.Port); existing settings will not be overwritten."
}
$existingApp = Get-ProjectMysqlApp -Paths $paths -DbPort $DbPort
if (-not $existingApp -and (Test-LocalTcpPort -Port $Port)) {
    throw "Application port $Port is already in use. Close its owner or choose -Port 8081."
}
if (-not $MysqlBin -and $settings) { $MysqlBin = $settings.MysqlBin }
$resolvedBin = Find-LocalMysqlBin -MysqlBin $MysqlBin
if ($settings -and -not $settings.MysqlBin.Equals($resolvedBin, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'This data directory belongs to a different MySQL installation. A server-version migration requires a separate backup and upgrade procedure.'
}
$mysqlProcess = Get-ProjectMysqlProcess -Paths $paths -MysqlBin $resolvedBin
if (-not $mysqlProcess -and (Test-LocalTcpPort -Port $DbPort)) {
    throw "MySQL port $DbPort is occupied by an unowned process. No service was stopped. Choose -DbPort before the first initialization."
}
if (-not $settings) {
    if ((Test-Path -LiteralPath $paths.Data) -and (Get-ChildItem -LiteralPath $paths.Data -Force | Select-Object -First 1)) {
        throw 'An existing data directory has no matching credentials. Refusing to initialize or adopt it.'
    }
    New-Item -ItemType Directory -Path $paths.Local -Force | Out-Null
    # Restrict inherited access before writing passwords. Only this Windows user and SYSTEM retain access.
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent().User
    $systemSid = New-Object Security.Principal.SecurityIdentifier('S-1-5-18')
    $acl = New-Object Security.AccessControl.DirectorySecurity
    $acl.SetOwner($identity)
    $acl.SetAccessRuleProtection($true, $false)
    foreach ($sid in @($identity, $systemSid)) {
        $rule = New-Object Security.AccessControl.FileSystemAccessRule($sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow')
        $acl.AddAccessRule($rule)
    }
    Set-Acl -LiteralPath $paths.Local -AclObject $acl
    $settings = [pscustomobject]@{
        Version = 1; MysqlBin = $resolvedBin; Port = $DbPort; Database = 'yunji'; AppUser = 'yunji_app'
        RootPassword = (New-LocalMysqlPassword); AppPassword = (New-LocalMysqlPassword); Bootstrapped = $false
    }
    Write-Utf8File -Path $paths.Settings -Text ($settings | ConvertTo-Json)
}
Write-LocalMysqlConfiguration -Paths $paths -Settings $settings
$mysqld = Join-Path $resolvedBin 'mysqld.exe'
if (-not $mysqlProcess) {
    $hasFiles = (Test-Path -LiteralPath $paths.Data) -and (Get-ChildItem -LiteralPath $paths.Data -Force | Select-Object -First 1)
    if ($settings.Bootstrapped -and -not $hasFiles) {
        throw 'The configured database directory is missing or empty. Refusing to recreate it silently; restore the saved database from a backup.'
    }
    if (-not $hasFiles) {
        New-Item -ItemType Directory -Path $paths.Data -Force | Out-Null
        Write-Host 'Initializing an isolated MySQL data directory. Existing Windows services and databases are not modified.'
        $initProcess = Start-Process -FilePath $mysqld -ArgumentList @(
            ('--defaults-file="' + $paths.Config + '"'), '--initialize-insecure', '--console'
        ) -WindowStyle Hidden -WorkingDirectory $paths.Local -PassThru -RedirectStandardOutput (Join-Path $paths.Local 'initialize.log') -RedirectStandardError (Join-Path $paths.Local 'initialize-error.log')
        # Retain the native process handle before waiting so Windows PowerShell 5 can read ExitCode reliably.
        $null = $initProcess.Handle
        if (-not $initProcess.WaitForExit(120000)) {
            throw "Initialization is still running (PID $($initProcess.Id)). Wait for it to finish and inspect .mysql-local/initialize-error.log before retrying."
        }
        if ($initProcess.ExitCode -ne 0) { throw 'MySQL initialization failed. Inspect .mysql-local/initialize-error.log. The data directory was preserved.' }
    } elseif (-not (Test-Path -LiteralPath (Join-Path $paths.Data 'mysql.ibd'))) {
        throw 'The nonempty data directory does not look initialized. It was preserved; inspect the initialization log before proceeding.'
    }
    # Avoid the Windows guardian re-launch losing non-ASCII path arguments. This launcher manages restarts.
    $serverArguments = @(('--defaults-file="' + $paths.Config + '"'), '--console', '--no-monitor')
    if (-not $settings.Bootstrapped) {
        $sql = @"
ALTER USER 'root'@'localhost' IDENTIFIED BY '$($settings.RootPassword)';
CREATE DATABASE IF NOT EXISTS yunji CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE USER IF NOT EXISTS 'yunji_app'@'localhost' IDENTIFIED BY '$($settings.AppPassword)';
ALTER USER 'yunji_app'@'localhost' IDENTIFIED BY '$($settings.AppPassword)';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON yunji.* TO 'yunji_app'@'localhost';
"@
        Write-Utf8File -Path $paths.Init -Text $sql
        $serverArguments += ('--init-file="' + $paths.Init + '"')
    }
    $launcher = Start-Process -FilePath $mysqld -ArgumentList $serverArguments -WindowStyle Hidden -WorkingDirectory $paths.Local -PassThru -RedirectStandardOutput (Join-Path $paths.Local 'server.log') -RedirectStandardError (Join-Path $paths.Local 'server-error.log')
    Set-Content -LiteralPath $paths.LauncherPid -Value $launcher.Id -Encoding ascii
}
Write-Host "Waiting for authenticated MySQL TLS connection on 127.0.0.1:$DbPort ..."
$ready = $false
for ($attempt = 0; $attempt -lt 90; $attempt++) {
    if (Test-LocalMysqlReady -Paths $paths -Settings $settings) { $ready = $true; break }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw 'MySQL did not become ready. Inspect .mysql-local/mysql-error.log and server-error.log. No unrelated service was changed.' }
$verifiedMysql = Get-ProjectMysqlProcess -Paths $paths -MysqlBin $resolvedBin
if (-not $verifiedMysql) { throw 'MySQL answered but its project-owned PID could not be verified. The application was not started.' }
if (-not $settings.Bootstrapped) {
    $settings.Bootstrapped = $true
    Write-Utf8File -Path $paths.Settings -Text ($settings | ConvertTo-Json)
}
if (Test-Path -LiteralPath $paths.Init) { Remove-Item -LiteralPath $paths.Init -Force }
if ($existingApp) {
    $appPort = $Port
    if ($existingApp.CommandLine -match '--server.port=(\d+)') { $appPort = [int]$Matches[1] }
    Write-Host "YUNJI already uses the local MySQL instance: http://127.0.0.1:$appPort"
    if (-not $NoBrowser) { Start-Process "http://127.0.0.1:$appPort" }
    exit 0
}
$url = "jdbc:mysql://127.0.0.1:$DbPort/yunji?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&sslMode=REQUIRED"
$environment = @{
    DB_HOST = '127.0.0.1'; DB_PORT = [string]$DbPort; DB_NAME = 'yunji'
    DB_USERNAME = $settings.AppUser; DB_PASSWORD = $settings.AppPassword; DB_URL = $url
    SPRING_DATASOURCE_URL = $url; SPRING_DATASOURCE_USERNAME = $settings.AppUser; SPRING_DATASOURCE_PASSWORD = $settings.AppPassword
}
$previous = @{}
try {
    foreach ($name in $environment.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $environment[$name], 'Process')
    }
    $shell = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $appArguments = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $PSScriptRoot 'start.ps1'), '-Port', $Port, '-Profile', 'mysql')
    if ($NoBrowser) { $appArguments += '-NoBrowser' }
    & $shell @appArguments
    $applicationExitCode = $LASTEXITCODE
} finally {
    foreach ($name in $previous.Keys) { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
    $appPidPath = Join-Path $PSScriptRoot '.runtime\server.pid'
    if (Test-Path -LiteralPath $appPidPath) {
        $appProcessId = [int]((Get-Content -LiteralPath $appPidPath -Raw).Trim())
        $info = Get-VerifiedProcessInfo -ProcessId $appProcessId
        if ($info -and $info.CommandLine.Contains((Join-Path $PSScriptRoot 'release\commerce-platform.jar')) -and $info.CommandLine -match '--spring\.profiles\.active=mysql(?:\s|$|\")') {
            $state = @{ ProcessId = $appProcessId; DbPort = $DbPort; AppPort = $Port; ProjectRoot = $paths.Root }
            Write-Utf8File -Path $paths.AppState -Text ($state | ConvertTo-Json)
        }
    }
}
if ($applicationExitCode -ne 0) { throw 'The MySQL instance is running, but the application failed to start. Check logs/server.log. STOP-MYSQL.bat can stop this owned instance.' }
Write-Host 'MySQL data and credentials are saved in .mysql-local/. Use STOP-MYSQL.bat to stop this instance safely.'
