param([switch]$Release, [switch]$TestBuild, [string]$Gradle = 'gradle')

$ErrorActionPreference = 'Stop'

$projectDir = (Resolve-Path -LiteralPath $PSScriptRoot).Path
$sdkDir = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$toolsDir = Join-Path $sdkDir 'build-tools\36.1.0'
$androidJar = Join-Path $sdkDir 'platforms\android-36\android.jar'
$buildName = if ($TestBuild) { 'build-test' } else { 'build' }
$buildDir = Join-Path $projectDir $buildName
$releaseSigning = $Release -or $TestBuild
$signingDir = Join-Path $env:USERPROFILE '.android'
$debugKeyStore = Join-Path $signingDir 'debug.keystore'
$releaseKeyStore = Join-Path $signingDir 'esi-lenta-release.p12'
$releasePasswordFile = Join-Path $signingDir 'esi-lenta-release.password'
$releaseAlias = 'esi-lenta-release'
$manifestText = [System.IO.File]::ReadAllText((Join-Path $projectDir 'AndroidManifest.xml'), [System.Text.Encoding]::UTF8)
$versionMatch = [regex]::Match($manifestText, 'android:versionName="([^"]+)"')
if (-not $versionMatch.Success) { throw 'Missing Android versionName in manifest' }
$versionName = $versionMatch.Groups[1].Value
$versionCode = [regex]::Match($manifestText, 'android:versionCode="([0-9]+)"').Groups[1].Value
if (-not $versionCode) { throw 'Missing Android versionCode in manifest' }
$revision = (& git -C $projectDir rev-parse --short HEAD 2>$null)
if ($LASTEXITCODE -ne 0 -or -not $revision) { $revision = 'local' }
$buildId = (Get-Date).ToUniversalTime().ToString('yyyyMMddTHHmmssZ') + '-' + $revision.Trim()

foreach ($required in @($androidJar, (Join-Path $toolsDir 'apksigner.bat'))) {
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
New-Item -ItemType Directory -Path $buildDir -Force | Out-Null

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
$manifestText = $manifestText -replace ' package="ru\.esi\.cashback\.(free|test)"', ''
$manifestText = $manifestText -replace '(?m)^\s*<uses-sdk [^>]+/>\r?\n', ''
[IO.File]::WriteAllText($manifestPath, $manifestText, [Text.UTF8Encoding]::new($false))
New-Item -ItemType Directory -Path (Join-Path $buildDir 'edition') -Force | Out-Null
$editionSource = Join-Path $buildDir 'edition/BuildEdition.java'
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

$applicationId = if ($TestBuild) { 'ru.esi.cashback.test' } else { 'ru.esi.cashback.free' }
$env:ANDROID_HOME = $sdkDir
& $Gradle -p $projectDir --console=plain assembleRelease "-PcashbackBuildDir=$buildDir" `
    "-PcashbackPackage=$applicationId" "-PcashbackTest=$isTest" `
    "-PcashbackVersionCode=$versionCode" "-PcashbackVersionName=$versionName$(if ($TestBuild) { '-test' })"
if ($LASTEXITCODE -ne 0) { throw 'Gradle APK build failed' }
$unsignedApk = Join-Path $buildDir 'gradle\outputs\apk\release\cashback-release-unsigned.apk'
if ($releaseSigning) {
    $distDir = Join-Path $env:USERPROFILE $(if ($TestBuild) { 'Yandex.Disk\Distrib\Cashback\Test' } else { 'Yandex.Disk\Distrib\Cashback\Rustore' })
    New-Item -ItemType Directory -Path $distDir -Force | Out-Null
    $outputName = if ($TestBuild) { "cashback-categories-test-$versionName-$buildId.apk" } else { "cashback-categories-free-$versionName.apk" }
    foreach ($existing in Get-ChildItem -LiteralPath $distDir -File -Filter '*.apk') {
        if ($existing.Name -match '^(?:cashback-categories-(?:free|test)|lenta-cashback)-(\d+\.\d+\.\d+)(?:-|\.apk$)' -and [version]$Matches[1] -gt [version]$versionName) {
            throw 'A newer APK already exists in this release directory.'
        }
    }
    $outputApk = Join-Path $distDir $outputName
    try {
        $env:LENTA_RELEASE_SIGNING_PASSWORD = [System.IO.File]::ReadAllText($releasePasswordFile, [System.Text.Encoding]::UTF8).Trim()
        & (Join-Path $toolsDir 'apksigner.bat') sign `
            --ks $releaseKeyStore --ks-type PKCS12 --ks-key-alias $releaseAlias --ks-pass 'env:LENTA_RELEASE_SIGNING_PASSWORD' --key-pass 'env:LENTA_RELEASE_SIGNING_PASSWORD' `
            --out $outputApk $unsignedApk
        if ($LASTEXITCODE -ne 0) { throw 'Release APK signing failed' }
    } finally {
        [System.Environment]::SetEnvironmentVariable('LENTA_RELEASE_SIGNING_PASSWORD', $null, 'Process')
    }
} else {
    $outputApk = Join-Path $buildDir 'lenta-cashback-debug.apk'
    & (Join-Path $toolsDir 'apksigner.bat') sign --ks $debugKeyStore --ks-pass 'pass:android' --key-pass 'pass:android' --out $outputApk $unsignedApk
    if ($LASTEXITCODE -ne 0) { throw 'Debug APK signing failed' }
}
& (Join-Path $toolsDir 'apksigner.bat') verify $outputApk
if ($LASTEXITCODE -ne 0) { throw 'APK verification failed' }

if ($releaseSigning) {
    $sha256 = (Get-FileHash -LiteralPath $outputApk -Algorithm SHA256).Hash.ToLowerInvariant()
    $checksumPath = "$outputApk.sha256"
    [System.IO.File]::WriteAllText($checksumPath, "$sha256  $([System.IO.Path]::GetFileName($outputApk))`n", [System.Text.UTF8Encoding]::new($false))
    # Keep the newest verified release of this edition only.
    if ((Get-FileHash -LiteralPath $outputApk).Hash -ne $sha256) { throw 'APK changed during release' }
    $prefix = [IO.Path]::GetFileName($outputApk).Split([string[]]@($versionName), [StringSplitOptions]::None)[0]
    $pattern = '^' + [regex]::Escape($prefix) + '(\d+\.\d+\.\d+)(?:-(\d{8}T\d{6}Z)-[a-f0-9]+)?\.apk$'
    foreach ($previous in Get-ChildItem -LiteralPath $distDir -File -Filter '*.apk') {
        if ($previous.FullName -eq $outputApk -or $previous.Name -notmatch $pattern) { continue }
        $older = [version]$Matches[1] -lt [version]$versionName
        $priorTest = $prefix -eq 'cashback-categories-test-' -and $Matches[1] -eq $versionName -and $previous.Name -lt [IO.Path]::GetFileName($outputApk)
        if ($older -or $priorTest) {
            foreach ($suffix in '', '.sha256', '.idsig') {
                $obsolete = $previous.FullName + $suffix
                if (Test-Path -LiteralPath $obsolete -PathType Leaf) { Remove-Item -LiteralPath $obsolete }
            }
        }
    }
}

Write-Output $outputApk
