# Shared functions for the isolated, project-owned MySQL instance. PowerShell 5.1 compatible.
$ErrorActionPreference = 'Stop'

function Get-LocalMysqlPaths {
    param([string]$ProjectRoot)
    $root = [IO.Path]::GetFullPath($ProjectRoot)
    $local = Join-Path $root '.mysql-local'
    return @{
        Root = $root; Local = $local; Data = (Join-Path $local 'data')
        Settings = (Join-Path $local 'local.json'); Config = (Join-Path $local 'my.ini')
        Client = (Join-Path $local 'root-client.ini'); AppClient = (Join-Path $local 'app-client.ini')
        Init = (Join-Path $local 'bootstrap.sql'); Pid = (Join-Path $local 'mysql.pid')
        LauncherPid = (Join-Path $local 'launcher.pid'); AppState = (Join-Path $local 'app.json')
        ErrorLog = (Join-Path $local 'mysql-error.log')
    }
}

function Write-Utf8File {
    param([string]$Path, [string]$Text)
    [IO.File]::WriteAllText($Path, $Text, [Text.UTF8Encoding]::new($false))
}

function Write-LocalMysqlOptionFile {
    param([string]$Path, [string]$Text)
    # Windows MySQL reads native paths in the system ANSI code page, not UTF-8.
    # Encoding.Default is UTF-8 in PowerShell 7, so obtain the Windows code page explicitly.
    if (-not ('YunjiMysql.NativeCodePage' -as [type])) {
        Add-Type -TypeDefinition @'
using System.Runtime.InteropServices;
namespace YunjiMysql {
    public static class NativeCodePage {
        [DllImport("kernel32.dll")]
        public static extern uint GetACP();
    }
}
'@
    }
    $codePage = [int][YunjiMysql.NativeCodePage]::GetACP()
    $encoding = [Text.Encoding]::GetEncoding(
        $codePage,
        [Text.EncoderExceptionFallback]::new(),
        [Text.DecoderExceptionFallback]::new()
    )
    try {
        # Validate the option-file path too: native MySQL must be able to open it.
        $null = $encoding.GetBytes($Path)
        $bytes = $encoding.GetBytes($Text)
    } catch [Text.EncoderFallbackException] {
        throw "The MySQL configuration or project path contains characters unavailable in Windows ANSI code page $codePage. Close the project, copy it to an ASCII-only path, and retry; the original database will not be changed."
    }
    [IO.File]::WriteAllBytes($Path, $bytes)
}

function New-LocalMysqlPassword {
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    return ([BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant()
}

function Find-LocalMysqlBin {
    param([string]$MysqlBin)
    $candidates = @($MysqlBin, $env:MYSQL_BIN, 'C:\Program Files\MySQL\MySQL Server 8.0\bin', 'C:\Program Files\MySQL\MySQL Server 8.4\bin')
    $command = Get-Command mysqld.exe -ErrorAction SilentlyContinue
    if ($command) { $candidates += Split-Path -Parent $command.Source }
    foreach ($candidate in $candidates) {
        if (-not $candidate) { continue }
        if ((Test-Path -LiteralPath (Join-Path $candidate 'mysqld.exe')) -and
            (Test-Path -LiteralPath (Join-Path $candidate 'mysql.exe')) -and
            (Test-Path -LiteralPath (Join-Path $candidate 'mysqladmin.exe'))) {
            return (Resolve-Path -LiteralPath $candidate).Path
        }
    }
    throw 'MySQL Server 8.0/8.4 binaries were not found. Install MySQL, set MYSQL_BIN, or pass -MysqlBin. Existing Windows services are never changed.'
}

function Test-LocalTcpPort {
    param([int]$Port)
    $client = New-Object Net.Sockets.TcpClient
    try { $client.Connect([Net.IPAddress]::Loopback, $Port); return $true }
    catch { return $false }
    finally { $client.Dispose() }
}

function Get-VerifiedProcessInfo {
    param([int]$ProcessId)
    $info = Get-CimInstance Win32_Process -Filter "ProcessId = $ProcessId" -ErrorAction SilentlyContinue
    if (-not $info -and (Get-Process -Id $ProcessId -ErrorAction SilentlyContinue)) {
        throw "Cannot verify process $ProcessId. Use your normal Windows account. No process will be stopped."
    }
    return $info
}

function Get-ProjectMysqlProcess {
    param([hashtable]$Paths, [string]$MysqlBin)
    foreach ($pidPath in @($Paths.Pid, $Paths.LauncherPid)) {
        if (-not (Test-Path -LiteralPath $pidPath)) { continue }
        $savedProcessId = [int]((Get-Content -LiteralPath $pidPath -Raw).Trim())
        $info = Get-VerifiedProcessInfo -ProcessId $savedProcessId
        if (-not $info) { continue }
        $expectedExecutable = Join-Path $MysqlBin 'mysqld.exe'
        if (-not $info.ExecutablePath -or
            -not $info.ExecutablePath.Equals($expectedExecutable, [StringComparison]::OrdinalIgnoreCase) -or
            -not $info.CommandLine -or -not $info.CommandLine.Contains($Paths.Config)) {
            throw "Saved MySQL PID $savedProcessId belongs to another process or cannot be verified. No process will be stopped."
        }
        return $info
    }
    return $null
}

function Get-ProjectMysqlApp {
    param([hashtable]$Paths, [int]$DbPort)
    $pidPath = Join-Path $Paths.Root '.runtime\server.pid'
    if (-not (Test-Path -LiteralPath $pidPath)) { return $null }
    $appProcessId = [int]((Get-Content -LiteralPath $pidPath -Raw).Trim())
    $info = Get-VerifiedProcessInfo -ProcessId $appProcessId
    if (-not $info) { return $null }
    $jar = Join-Path $Paths.Root 'release\commerce-platform.jar'
    if (-not $info.CommandLine -or -not $info.CommandLine.Contains($jar)) {
        throw 'The saved application PID belongs to another process. No action was taken.'
    }
    if ($info.CommandLine -notmatch '--spring\.profiles\.active=mysql(?:\s|$|\")') {
        throw 'This project is running in H2/demo mode. Close it with STOP.bat before using the MySQL launcher. Its process and data were not changed.'
    }
    if (-not (Test-Path -LiteralPath $Paths.AppState)) {
        throw 'A MySQL application is running without this launcher ownership record. Close it with its original launcher first.'
    }
    $state = Get-Content -LiteralPath $Paths.AppState -Raw -Encoding UTF8 | ConvertFrom-Json
    if ([int]$state.ProcessId -ne $appProcessId -or [int]$state.DbPort -ne $DbPort -or $state.ProjectRoot -ne $Paths.Root) {
        throw 'The application ownership record does not match this local MySQL instance. No action was taken.'
    }
    return $info
}

function Write-LocalMysqlConfiguration {
    param([hashtable]$Paths, $Settings)
    $dataPath = $Paths.Data.Replace('\', '/')
    $pidPath = $Paths.Pid.Replace('\', '/')
    $errorPath = $Paths.ErrorLog.Replace('\', '/')
    $basePath = (Split-Path -Parent $Settings.MysqlBin).Replace('\', '/')
    $serverConfig = @"
[mysqld]
basedir="$basePath"
datadir="$dataPath"
port=$($Settings.Port)
bind-address=127.0.0.1
mysqlx=0
pid-file="$pidPath"
log-error="$errorPath"
character-set-server=utf8mb4
collation-server=utf8mb4_bin
require_secure_transport=ON
max-connections=100
"@
    Write-LocalMysqlOptionFile -Path $Paths.Config -Text $serverConfig
    foreach ($entry in @(
        @{ Path = $Paths.Client; User = 'root'; Password = $Settings.RootPassword },
        @{ Path = $Paths.AppClient; User = $Settings.AppUser; Password = $Settings.AppPassword }
    )) {
        $clientConfig = @"
[client]
protocol=TCP
host=127.0.0.1
port=$($Settings.Port)
user=$($entry.User)
password=$($entry.Password)
ssl-mode=REQUIRED
default-character-set=utf8mb4
"@
        Write-Utf8File -Path $entry.Path -Text $clientConfig
    }
}

function Test-LocalMysqlReady {
    param([hashtable]$Paths, $Settings)
    # mysqladmin ping can succeed even when access is denied; SELECT verifies authentication.
    $mysql = Join-Path $Settings.MysqlBin 'mysql.exe'
    $previousPreference = $ErrorActionPreference
    Push-Location -LiteralPath $Paths.Local
    try {
        $ErrorActionPreference = 'Continue'
        # MySQL native clients may truncate non-ASCII option-file arguments on Windows.
        $result = & $mysql '--defaults-extra-file=root-client.ini' --connect-timeout=2 --batch --skip-column-names '--execute=SELECT 1' 2>$null
        return ($LASTEXITCODE -eq 0 -and (($result | Out-String).Trim() -eq '1'))
    } finally { $ErrorActionPreference = $previousPreference; Pop-Location }
}

function Read-LocalMysqlSettings {
    param([hashtable]$Paths)
    if (-not (Test-Path -LiteralPath $Paths.Settings)) { return $null }
    $settings = Get-Content -LiteralPath $Paths.Settings -Raw -Encoding UTF8 | ConvertFrom-Json
    if ($settings.Database -ne 'yunji' -or $settings.AppUser -ne 'yunji_app' -or
        $settings.RootPassword -notmatch '^[a-f0-9]{64}$' -or $settings.AppPassword -notmatch '^[a-f0-9]{64}$' -or
        [int]$settings.Port -lt 1024 -or [int]$settings.Port -gt 65535) {
        throw 'Invalid .mysql-local/local.json. Do not edit or replace credentials for an existing data directory.'
    }
    return $settings
}
