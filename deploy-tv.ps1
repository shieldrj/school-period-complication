<#
.SYNOPSIS
    Tests, builds and installs the Los Angeles panel on Robert's Google TV.

.DESCRIPTION
    Turn the TV's wireless debugging on first, and off again after:
        ..\random-projects\google-tv\tv.cmd on   and   tv.cmd off
    It refuses anything that is not the Sony TV. Installing keeps the learned remote button.
#>
[CmdletBinding()]
param([switch]$SkipBuild)

$ErrorActionPreference = 'Stop'
$Package = 'com.shieldrj.tvhome.debug'
$Service = "$Package/com.shieldrj.tvhome.HomeService"
$Apk = Join-Path $PSScriptRoot 'tvhome\build\outputs\apk\debug\tvhome-debug.apk'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'

if (-not $SkipBuild) {
    & (Join-Path $PSScriptRoot 'gradlew.bat') ':tvhome:testDebugUnitTest' ':tvhome:assembleDebug' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Tests or build failed. Nothing was installed.' }
}

$tv = $null
foreach ($line in (& $adb devices)) {
    if ($line -match '^(\S+)\s+device$') {
        $id = $Matches[1]
        if ((& $adb -s $id shell getprop ro.product.model) -match 'BRAVIA') { $tv = $id; break }
    }
}
if (-not $tv) { throw 'The TV is not connected. Run random-projects\google-tv\tv.cmd on. Nothing was installed.' }

& $adb -s $tv install -r $Apk
if ($LASTEXITCODE -ne 0) { throw 'The install failed.' }
& $adb -s $tv shell pm grant $Package android.permission.READ_CALENDAR
# Turn the service on beside any other that is on, never instead of it.
$on = "$(& $adb -s $tv shell settings get secure enabled_accessibility_services)".Trim()
if ($on -eq 'null') { $on = '' }
if ($on -notlike "*$Package/*") {
    $all = (@($on -split ':') + $Service | Where-Object { $_ }) -join ':'
    & $adb -s $tv shell settings put secure enabled_accessibility_services $all
}
& $adb -s $tv shell settings put secure accessibility_enabled 1
(& $adb -s $tv shell dumpsys package $Package) | Select-String 'versionName|lastUpdateTime' | Select-Object -First 2
