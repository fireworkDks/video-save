$ErrorActionPreference = 'Stop'

function Resolve-JavaHome([string]$Requested) {
    $homePath = $Requested
    if (-not $homePath) { $homePath = $env:JAVA_HOME }
    if (-not $homePath) {
        $compiler = Get-Command javac.exe -ErrorAction SilentlyContinue
        if ($compiler) { $homePath = Split-Path (Split-Path $compiler.Source -Parent) -Parent }
    }
    if (-not $homePath -or -not (Test-Path -LiteralPath (Join-Path $homePath 'bin\javac.exe'))) {
        throw 'JDK not found. Install JDK 17+ and set JAVA_HOME, or pass -JavaHome.'
    }
    $versionOutput = & (Join-Path $homePath 'bin\javac.exe') -version 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'Unable to inspect JDK version.' }
    $versionText = $versionOutput -join ' '
    if ($versionText -notmatch 'javac\s+(\d+)') { throw "Unrecognized javac version: $versionText" }
    if ([int]$Matches[1] -lt 17) { throw 'JDK 17 or newer is required. Set JAVA_HOME or pass -JavaHome.' }
    return (Resolve-Path -LiteralPath $homePath).Path
}

function Resolve-AndroidTools([string]$Root, [string]$Requested) {
    if ($Requested) { return $Requested }
    $sdk = $env:ANDROID_SDK_ROOT
    if (-not $sdk) { $sdk = $env:ANDROID_HOME }
    if ($sdk) { return (Join-Path $sdk 'build-tools\35.0.0') }
    return (Join-Path $Root '.android-build\tools\android-15')
}

function Resolve-AndroidJar([string]$Root, [string]$Requested) {
    if ($Requested) { return $Requested }
    $sdk = $env:ANDROID_SDK_ROOT
    if (-not $sdk) { $sdk = $env:ANDROID_HOME }
    if ($sdk) { return (Join-Path $sdk 'platforms\android-35\android.jar') }
    return (Join-Path $Root '.android-build\platform\android-35\android.jar')
}
