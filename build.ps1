param([switch]$Release, [switch]$TestBuild)

$ErrorActionPreference = 'Stop'

$projectDir = (Resolve-Path -LiteralPath $PSScriptRoot).Path
$sdkDir = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$toolsDir = Join-Path $sdkDir 'build-tools\36.1.0'
$androidJar = Join-Path $sdkDir 'platforms\android-36\android.jar'
$buildName = if ($TestBuild) { 'build-test' } else { 'build' }
$buildDir = Join-Path $projectDir $buildName
$releaseSigning = $Release -or $TestBuild
$classesDir = Join-Path $buildDir 'classes'
$dexDir = Join-Path $buildDir 'dex'
$signingDir = Join-Path $env:USERPROFILE '.android'
$debugKeyStore = Join-Path $signingDir 'debug.keystore'
$releaseKeyStore = Join-Path $signingDir 'esi-lenta-release.p12'
$releasePasswordFile = Join-Path $signingDir 'esi-lenta-release.password'
$releaseAlias = 'esi-lenta-release'
$manifestText = [System.IO.File]::ReadAllText((Join-Path $projectDir 'AndroidManifest.xml'), [System.Text.Encoding]::UTF8)
$versionMatch = [regex]::Match($manifestText, 'android:versionName="([^"]+)"')
if (-not $versionMatch.Success) { throw 'Missing Android versionName in manifest' }
$versionName = $versionMatch.Groups[1].Value
$revision = (& git -C $projectDir rev-parse --short HEAD 2>$null)
if ($LASTEXITCODE -ne 0 -or -not $revision) { $revision = 'local' }
$buildId = (Get-Date).ToUniversalTime().ToString('yyyyMMddTHHmmssZ') + '-' + $revision.Trim()

foreach ($required in @($androidJar, (Join-Path $toolsDir 'aapt2.exe'), (Join-Path $toolsDir 'd8.bat'))) {
    if (-not (Test-Path -LiteralPath $required)) { throw "Missing build dependency: $required" }
}
if ($releaseSigning) {
    foreach ($required in @($releaseKeyStore, $releasePasswordFile)) {
        if (-not (Test-Path -LiteralPath $required)) { throw "Missing release signing file: $required" }
    }
} elseif (-not (Test-Path -LiteralPath $debugKeyStore)) {
    throw "Missing debug keystore: $debugKeyStore"
}

if (Test-Path -LiteralPath $buildDir) {
    $resolvedBuild = (Resolve-Path -LiteralPath $buildDir).Path
    $expectedBuild = [System.IO.Path]::GetFullPath((Join-Path $projectDir $buildName))
    if ($resolvedBuild -ne $expectedBuild -or -not $resolvedBuild.StartsWith($projectDir + [System.IO.Path]::DirectorySeparatorChar)) {
        throw 'Build directory is outside the project.'
    }
    Remove-Item -LiteralPath $resolvedBuild -Recurse -Force
}
New-Item -ItemType Directory -Path $classesDir, $dexDir -Force | Out-Null

$manifestPath = Join-Path $buildDir 'AndroidManifest.xml'
$title = 'Кэшбэк - умный выбор'
$edition = 'Бесплатная версия для RuStore'
$isTest = 'false'
if ($TestBuild) {
    if (-not $manifestText.Contains('package="ru.esi.cashback.free"')) { throw 'Unexpected base application package.' }
    $manifestText = $manifestText.Replace('package="ru.esi.cashback.free"', 'package="ru.esi.cashback.test"')
    $manifestText = $manifestText.Replace('android:label="Кэшбэк - умный выбор"', 'android:label="Кэшбэк — Тест"')
    $manifestText = $manifestText.Replace('android:icon="@drawable/app_icon"', 'android:icon="@drawable/app_icon_test"')
    $manifestText = $manifestText.Replace('android:versionName="' + $versionName + '"', 'android:versionName="' + $versionName + '-test"')
    $title = 'Кэшбэк — Тест'
    $edition = 'Тестовая версия · отдельные данные и входы'
    $isTest = 'true'
}
[IO.File]::WriteAllText($manifestPath, $manifestText, [Text.UTF8Encoding]::new($false))
$editionSource = Join-Path $buildDir 'BuildEdition.java'
[IO.File]::WriteAllText($editionSource, @"
package ru.local.lentacashback;
final class BuildEdition {
    static final boolean TEST = $isTest;
    static final String TITLE = "$title";
    static final String EDITION = "$edition";
    static final String VERSION = "$versionName";
    static final String BUILD_ID = "$buildId";
}
"@, [Text.UTF8Encoding]::new($false))

$sources = @(Get-ChildItem -LiteralPath (Join-Path $projectDir 'src') -Recurse -Filter '*.java' | ForEach-Object FullName)
$sources += $editionSource
& javac -encoding UTF-8 --release 8 -classpath $androidJar -d $classesDir $sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Push-Location $projectDir
try { & (Join-Path $toolsDir 'aapt2.exe') compile --dir res -o (Join-Path $buildName 'resources.zip') }
finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw 'aapt2 resource compilation failed' }

$resourceArgs = @('-R', (Join-Path $buildDir 'resources.zip'))
if ($TestBuild) {
    Push-Location $projectDir
    try { & (Join-Path $toolsDir 'aapt2.exe') compile --dir 'variants\test\res' -o (Join-Path $buildName 'test-resources.zip') }
    finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { throw 'Test resource compilation failed' }
    $resourceArgs += @('-R', (Join-Path $buildDir 'test-resources.zip'))
}
& (Join-Path $toolsDir 'aapt2.exe') link --auto-add-overlay --manifest $manifestPath -I $androidJar @resourceArgs -o (Join-Path $buildDir 'unsigned.apk')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 failed' }

$classFiles = @(Get-ChildItem -LiteralPath $classesDir -Recurse -Filter '*.class' | ForEach-Object FullName)
$d8Args = @('--min-api', '26', '--lib', $androidJar, '--output', $dexDir)
if ($releaseSigning) { $d8Args = @('--release') + $d8Args }
& (Join-Path $toolsDir 'd8.bat') @d8Args $classFiles
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Push-Location $dexDir
try { & jar uf (Join-Path $buildDir 'unsigned.apk') 'classes.dex' }
finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw 'Adding classes.dex failed' }

& (Join-Path $toolsDir 'zipalign.exe') -f 4 (Join-Path $buildDir 'unsigned.apk') (Join-Path $buildDir 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

if ($releaseSigning) {
    $distDir = Join-Path $env:USERPROFILE $(if ($TestBuild) { 'Yandex.Disk\Distrib\Cashback-Test' } else { 'Yandex.Disk\Distrib\RuStore' })
    New-Item -ItemType Directory -Path $distDir -Force | Out-Null
    $outputName = if ($TestBuild) { "cashback-categories-test-$versionName-$buildId.apk" } else { "cashback-categories-free-$versionName.apk" }
    $outputApk = Join-Path $distDir $outputName
    try {
        $env:LENTA_RELEASE_SIGNING_PASSWORD = [System.IO.File]::ReadAllText($releasePasswordFile, [System.Text.Encoding]::UTF8).Trim()
        & (Join-Path $toolsDir 'apksigner.bat') sign `
            --ks $releaseKeyStore --ks-type PKCS12 --ks-key-alias $releaseAlias --ks-pass 'env:LENTA_RELEASE_SIGNING_PASSWORD' --key-pass 'env:LENTA_RELEASE_SIGNING_PASSWORD' `
            --out $outputApk (Join-Path $buildDir 'aligned.apk')
        if ($LASTEXITCODE -ne 0) { throw 'Release APK signing failed' }
    } finally {
        [System.Environment]::SetEnvironmentVariable('LENTA_RELEASE_SIGNING_PASSWORD', $null, 'Process')
    }
} else {
    $outputApk = Join-Path $buildDir 'lenta-cashback-debug.apk'
    & (Join-Path $toolsDir 'apksigner.bat') sign --ks $debugKeyStore --ks-pass 'pass:android' --key-pass 'pass:android' --out $outputApk (Join-Path $buildDir 'aligned.apk')
    if ($LASTEXITCODE -ne 0) { throw 'Debug APK signing failed' }
}
& (Join-Path $toolsDir 'apksigner.bat') verify $outputApk
if ($LASTEXITCODE -ne 0) { throw 'APK verification failed' }

if ($releaseSigning) {
    $sha256 = (Get-FileHash -LiteralPath $outputApk -Algorithm SHA256).Hash.ToLowerInvariant()
    $checksumPath = "$outputApk.sha256"
    [System.IO.File]::WriteAllText($checksumPath, "$sha256  $([System.IO.Path]::GetFileName($outputApk))`n", [System.Text.UTF8Encoding]::new($false))
}

Write-Output $outputApk
