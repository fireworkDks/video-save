param(
    [string]$JavaHome = '',
    [string]$SdkTools = '',
    [string]$AndroidJar = '',
    [string]$SigningDirectory = ''
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
. (Join-Path $PSScriptRoot 'toolchain.ps1')
$JavaHome = Resolve-JavaHome $JavaHome
$SdkTools = Resolve-AndroidTools $root $SdkTools
$AndroidJar = Resolve-AndroidJar $root $AndroidJar
$java = Join-Path $JavaHome 'bin\java.exe'
$javac = Join-Path $JavaHome 'bin\javac.exe'
$keytool = Join-Path $JavaHome 'bin\keytool.exe'
$aapt = Join-Path $SdkTools 'aapt2.exe'
foreach ($required in @($java, $javac, $keytool, $aapt, $AndroidJar, (Join-Path $SdkTools 'lib\d8.jar'), (Join-Path $SdkTools 'lib\apksigner.jar'), (Join-Path $SdkTools 'zipalign.exe'))) {
    if (-not (Test-Path -LiteralPath $required)) { throw "Missing build prerequisite: $required" }
}
function Run-Checked([string]$program, [string[]]$arguments) {
    & $program @arguments
    if ($LASTEXITCODE -ne 0) { throw "Build step failed: $program" }
}
$build = Join-Path $root ('.android-build\output-' + [guid]::NewGuid().ToString('N'))
$classes = Join-Path $build 'classes'
$dex = Join-Path $build 'dex'
$generated = Join-Path $build 'generated'
foreach ($folder in @($build, $classes, $dex, $generated, (Join-Path $root 'dist'))) { New-Item -ItemType Directory -Force -Path $folder | Out-Null }
$resources = Join-Path $build 'resources.zip'
$unsigned = Join-Path $build 'unsigned.apk'
$aligned = Join-Path $build 'aligned.apk'
$apk = Join-Path $root 'dist\video-save-android.apk'
Run-Checked $aapt @('compile', '--dir', (Join-Path $PSScriptRoot 'res'), '-o', $resources)
Run-Checked $aapt @('link', '-o', $unsigned, '-I', $AndroidJar, '--manifest', (Join-Path $PSScriptRoot 'AndroidManifest.xml'), '--java', $generated, '--min-sdk-version', '29', '--target-sdk-version', '35', $resources)
$sources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src'),$generated -Filter '*.java' -Recurse | ForEach-Object { $_.FullName })
Run-Checked $javac (@('-encoding', 'UTF-8', '-source', '8', '-target', '8', '-classpath', $AndroidJar, '-d', $classes) + $sources)
$classFiles = @(Get-ChildItem -LiteralPath $classes -Filter '*.class' -Recurse | ForEach-Object { $_.FullName })
Run-Checked $java (@('-cp', (Join-Path $SdkTools 'lib\d8.jar'), 'com.android.tools.r8.D8', '--lib', $AndroidJar, '--min-api', '29', '--output', $dex) + $classFiles)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::Open($unsigned, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    Get-ChildItem -LiteralPath $dex -Filter '*.dex' | ForEach-Object { [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $_.FullName, $_.Name) | Out-Null }
} finally { $archive.Dispose() }
Run-Checked (Join-Path $SdkTools 'zipalign.exe') @('-f', '-p', '4', $unsigned, $aligned)
$signing = $SigningDirectory
if (-not $signing) { $signing = Join-Path $root '.android-signing' }
New-Item -ItemType Directory -Force -Path $signing | Out-Null
$keystore = Join-Path $signing 'release.jks'
$passwordFile = Join-Path $signing 'password.txt'
if ((Test-Path -LiteralPath $keystore) -and -not (Test-Path -LiteralPath $passwordFile)) {
    throw 'Existing signing key has no password file. Restore password.txt; do not replace the key.'
}
if (-not (Test-Path -LiteralPath $keystore)) {
    $password = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
    [System.IO.File]::WriteAllText($passwordFile, $password, [System.Text.Encoding]::ASCII)
    Run-Checked $keytool @('-genkeypair', '-keystore', $keystore, '-storetype', 'JKS', '-storepass:file', $passwordFile, '-keypass:file', $passwordFile, '-alias', 'video-save', '-keyalg', 'RSA', '-keysize', '3072', '-validity', '10000', '-dname', 'CN=Video Save Local, O=Local Tools, C=CN')
}
Run-Checked $java @('-jar', (Join-Path $SdkTools 'lib\apksigner.jar'), 'sign', '--ks', $keystore, '--ks-key-alias', 'video-save', '--ks-pass', "file:$passwordFile", '--out', $apk, $aligned)
Run-Checked $java @('-jar', (Join-Path $SdkTools 'lib\apksigner.jar'), 'verify', '--verbose', '--print-certs', $apk)
Run-Checked $aapt @('dump', 'badging', $apk)
Get-FileHash -LiteralPath $apk -Algorithm SHA256
Write-Host "APK: $apk"
