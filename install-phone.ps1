param(
    [Parameter(Mandatory=$true)][string]$Serial,
    [Parameter(Mandatory=$true)][string]$Apk,
    [ValidateSet('RuStore','Test')][string]$Edition = 'RuStore'
)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$manifest = [xml][IO.File]::ReadAllText((Join-Path $PSScriptRoot 'AndroidManifest.xml'), [Text.Encoding]::UTF8)
$package = [string]$manifest.manifest.package
if ($package -ne 'ru.esi.cashback.free') { throw 'Unexpected package; installation stopped.' }
$expectedPackage = if ($Edition -eq 'Test') { 'ru.esi.cashback.test' } else { $package }
$apkPath = (Resolve-Path -LiteralPath $Apk).Path
$aapt = Join-Path $env:LOCALAPPDATA 'Android\Sdk\build-tools\36.1.0\aapt2.exe'
$metadata = & $aapt dump badging $apkPath
$expectedPattern = "^package: name='" + [regex]::Escape($expectedPackage) + "' "
if ($LASTEXITCODE -ne 0 -or -not ($metadata -match $expectedPattern)) { throw "APK is not the requested $Edition edition ($expectedPackage)." }
$users = & $adb -s $Serial shell pm list users
if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect device profiles.' }
foreach ($line in $users) {
    if ($line -match 'UserInfo\{(\d+):') {
        $profileId = $Matches[1]
        $packages = @(& $adb -s $Serial shell pm list packages --user $profileId)
        if ($LASTEXITCODE -ne 0) { throw "Cannot inspect profile $profileId." }
        $duplicate = if ($Edition -eq 'Test') { $packages -contains 'package:ru.esi.cashback.test' } else { ($packages -contains 'package:ru.local.lentacashback') -or ($packages -contains 'package:ru.esi.cashback.free') }
        if ($profileId -ne '0' -and $duplicate) {
            throw "A duplicate exists in profile $profileId. Resolve it before updating."
        }
    }
}
& $adb -s $Serial install --user 0 -r $apkPath
if ($LASTEXITCODE -ne 0) { throw 'Update failed. No app data was cleared.' }
