function Find-ProjectJava {
    param([switch]$RequireJdk)
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME 'bin\java.exe') }
    $candidates += (Join-Path $PSScriptRoot '..\runtime\bin\java.exe')
    $candidates += 'D:\javasoft\jdk-23.0.2\bin\java.exe'
    foreach ($base in @('C:\Program Files\Java', 'C:\Program Files\Eclipse Adoptium', 'D:\javasoft')) {
        if (Test-Path -LiteralPath $base) {
            $candidates += Get-ChildItem -LiteralPath $base -Directory | Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName 'bin\java.exe' }
        }
    }
    $command = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($command) { $candidates += $command.Source }
    foreach ($candidate in ($candidates | Select-Object -Unique)) {
        if (Test-Path -LiteralPath $candidate) {
            if ($RequireJdk -and -not (Test-Path -LiteralPath (Join-Path (Split-Path $candidate -Parent) 'javac.exe'))) { continue }
            $previousPreference = $ErrorActionPreference
            $ErrorActionPreference = 'Continue'
            $version = & $candidate -version 2>&1 | Out-String
            $ErrorActionPreference = $previousPreference
            if ($version -match 'version "(\d+)') {
                if ([int]$Matches[1] -ge 17) { return (Resolve-Path -LiteralPath $candidate).Path }
            }
        }
    }
    throw 'Java 17 or newer was not found. Set JAVA_HOME to a JDK 17+ folder and try again.'
}

