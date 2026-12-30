# Run from any directory. Isolated worlds, sequential builds to avoid overwriting loaded classes.
[CmdletBinding()]
param([switch]$Offline, [switch]$IncludeDev, [string]$Version)
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $common = @('--console=plain')
    if ($Offline) { $common += '--offline' }
    if ($Version) { $common += "-Pmod_version=$Version" }
    $profiles = @('minimum', 'public')
    if ($IncludeDev) { $profiles += 'devBomd' }
    $profiles += 'publicBomd'
    foreach ($profile in $profiles) {
        & .\gradlew.bat @common "-Pcompat=$profile" runGameTestServer
        if ($LASTEXITCODE -ne 0) { throw "GameTest failed for $profile" }
    }
    & .\gradlew.bat @common '-Pcompat=publicBomd' build
    if ($LASTEXITCODE -ne 0) { throw 'Release build failed' }
} finally {
    Pop-Location
}
