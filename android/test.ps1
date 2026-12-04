param([string]$JavaHome = '')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
. (Join-Path $PSScriptRoot 'toolchain.ps1')
$JavaHome = Resolve-JavaHome $JavaHome
$output = Join-Path $root '.android-build\unit-tests'
New-Item -ItemType Directory -Force -Path $output | Out-Null
$sources = @('ParseSession.java', 'TransferSession.java', 'ShareLinks.java', 'BatchQueue.java', 'DownloadHistory.java', 'FileNames.java', 'TaskFilter.java', 'ReleaseUpdates.java') | ForEach-Object { Join-Path $PSScriptRoot "src\com\local\douyindownloader\$_" }
$tests = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'tests') -Filter '*.java' -Recurse | ForEach-Object { $_.FullName }
& (Join-Path $JavaHome 'bin\javac.exe') -encoding UTF-8 -d $output @sources @tests
if ($LASTEXITCODE -ne 0) { throw 'Java unit test compilation failed' }
foreach ($name in @('ParseSessionTest', 'TransferSessionTest', 'BatchQueueTest', 'DownloadHistoryTest', 'FileNamesTest', 'TaskFilterTest', 'ReleaseUpdatesTest')) {
    & (Join-Path $JavaHome 'bin\java.exe') -cp $output "com.local.douyindownloader.$name"
    if ($LASTEXITCODE -ne 0) { throw "Test failed: $name" }
}
