param([string]$MavenCommand = '', [string]$MavenRepository = '')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'scripts\find-java.ps1')
$java = Find-ProjectJava -RequireJdk
$env:JAVA_HOME = Split-Path (Split-Path $java -Parent) -Parent
$env:Path = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:Path
if (-not $MavenCommand) {
    $found = Get-Command mvn.cmd -ErrorAction SilentlyContinue
    if ($found) { $MavenCommand = $found.Source }
    else {
        $wrapperRoot = Join-Path ([Environment]::GetFolderPath('UserProfile')) '.m2\wrapper\dists'
        $candidate = Get-ChildItem -LiteralPath $wrapperRoot -Recurse -Filter mvn.cmd -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($candidate) { $MavenCommand = $candidate.FullName }
    }
}
if (-not $MavenCommand) { throw 'Install Maven 3.6.3+ or pass -MavenCommand C:\path\to\mvn.cmd' }
if (-not (Get-Command npm.cmd -ErrorAction SilentlyContinue)) { throw 'Node.js 18.19+ with npm is required to rebuild.' }
Push-Location (Join-Path $PSScriptRoot 'frontend')
try {
    & npm.cmd ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
    & npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
} finally { Pop-Location }
$staticPath = Join-Path $PSScriptRoot 'backend\src\main\resources\static'
New-Item -ItemType Directory -Path $staticPath -Force | Out-Null
Copy-Item -Path (Join-Path $PSScriptRoot 'frontend\dist\*') -Destination $staticPath -Recurse -Force
Push-Location (Join-Path $PSScriptRoot 'backend')
try {
    $mavenArgs = @('-B','clean','verify')
    if ($MavenRepository) { $mavenArgs += "-Dmaven.repo.local=$MavenRepository" }
    & $MavenCommand @mavenArgs
    if ($LASTEXITCODE -ne 0) { throw 'Backend verification failed.' }
} finally { Pop-Location }
$builtJar = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'backend\target') -Filter '*.jar' | Where-Object { $_.Name -notmatch 'sources|javadoc' } | Select-Object -First 1
if (-not $builtJar) { throw 'No executable JAR produced.' }
$releaseDir = Join-Path $PSScriptRoot 'release'
New-Item -ItemType Directory -Path $releaseDir -Force | Out-Null
Copy-Item -LiteralPath $builtJar.FullName -Destination (Join-Path $releaseDir 'commerce-platform.jar') -Force
Write-Host 'Build passed. Run start.ps1 or double-click START.bat.'

