<#
.SYNOPSIS
    Tests, builds and installs the My Day card on Robert's phone.

.DESCRIPTION
    The opposite of deploy.ps1, which is for the watch. This one refuses a watch, and finds the phone by
    its serial, because its address changes. Installing keeps the card where it is on the home screen.
#>
[CmdletBinding()]
param([switch]$SkipBuild)

$ErrorActionPreference = 'Stop'
$PhoneSerial = 'R3GL107C32X'
$Package = 'com.shieldrj.myday.debug'
$Apk = Join-Path $PSScriptRoot 'myday\build\outputs\apk\debug\myday-debug.apk'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'

if (-not $SkipBuild) {
    & (Join-Path $PSScriptRoot 'gradlew.bat') ':myday:testDebugUnitTest' ':myday:assembleDebug' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Tests or build failed. Nothing was installed.' }
}

function Find-Phone {
    foreach ($line in (& $adb devices)) {
        if ($line -notmatch '^(\S+)\s+device$') { continue }
        $id = $Matches[1]
        if ((& $adb -s $id shell getprop ro.serialno).Trim() -ne $PhoneSerial) { continue }
        if ((& $adb -s $id shell getprop ro.build.characteristics) -match 'watch') { throw 'That is a watch.' }
        return $id
    }
}

$phone = Find-Phone
for ($try = 0; -not $phone -and $try -lt 5; $try++) {
    $service = (& $adb mdns services) | Where-Object { $_ -match $PhoneSerial } | Select-Object -First 1
    if ($service -match '(\d+\.\d+\.\d+\.\d+:\d+)') { & $adb connect $Matches[1] | Out-Null }
    Start-Sleep -Seconds 2
    $phone = Find-Phone
}
if (-not $phone) { throw 'The phone was not found. Is wireless debugging on? Nothing was installed.' }

& $adb -s $phone install -r $Apk
if ($LASTEXITCODE -ne 0) { throw 'The install failed.' }
# Samsung puts apps that are never opened to sleep, and nobody opens a card.
& $adb -s $phone shell dumpsys deviceidle whitelist "+$Package" | Out-Null
(& $adb -s $phone shell dumpsys package $Package) | Select-String 'versionName|lastUpdateTime' | Select-Object -First 2
