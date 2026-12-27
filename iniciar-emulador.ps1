$ErrorActionPreference = "Continue"
$t = "C:\Users\regisba\.gemini\antigravity\brain\7968d3ab-789c-4712-ac07-e49b3f6b5760\scratch\android_tools"
$env:JAVA_HOME = "$t\jdk\jdk-17.0.21.1+2"
$env:ANDROID_HOME = "$t\sdk"
$env:ANDROID_SDK_ROOT = "$t\sdk"
$env:ANDROID_AVD_HOME = "$t\avd"
New-Item -ItemType Directory -Force -Path $env:ANDROID_AVD_HOME | Out-Null

$avdmgr = "$t\sdk\cmdline-tools\latest\bin\avdmanager.bat"
$emu = "$t\sdk\emulator\emulator.exe"
$adb = "$t\sdk\platform-tools\adb.exe"
$avdName = "Lelong_LE6321"

function Set-IniKey {
    param([string]$Path, [string]$Key, [string]$Value)
    $lines = @()
    if (Test-Path $Path) { $lines = Get-Content $Path }
    $found = $false
    $out = foreach ($line in $lines) {
        if ($line -match "^$([regex]::Escape($Key))\s*=") {
            $found = $true
            "$Key=$Value"
        } else {
            $line
        }
    }
    if (-not $found) { $out += "$Key=$Value" }
    Set-Content -Path $Path -Value $out -Encoding ASCII
}

if (!(Test-Path "$env:ANDROID_AVD_HOME\$avdName.avd")) {
    Write-Host "=== Criando AVD $avdName (Android 10, 1280x720 paisagem) ==="
    "no`n" | & $avdmgr create avd -n $avdName -k "system-images;android-29;default;x86_64" --force
}

$cfg = "$env:ANDROID_AVD_HOME\$avdName.avd\config.ini"
if (Test-Path $cfg) {
    $props = @{
        "hw.lcd.width" = "1280"
        "hw.lcd.height" = "720"
        "hw.lcd.density" = "160"
        "hw.initialOrientation" = "landscape"
        "hw.ramSize" = "2048"
        "hw.keyboard" = "yes"
        "hw.gpu.enabled" = "yes"
        "hw.gpu.mode" = "auto"
        "skin.name" = "1280x720"
        "skin.path" = "_no_skin"
        "showDeviceFrame" = "no"
        "hw.dPad" = "no"
        "hw.mainKeys" = "no"
        "hw.trackBall" = "no"
    }
    foreach ($k in $props.Keys) {
        Set-IniKey -Path $cfg -Key $k -Value $props[$k]
    }
}

$existing = (& $adb devices 2>$null | Select-String "emulator-\d+\s+device")
if (-not $existing) {
    Write-Host "=== Iniciando Emulador $avdName (Lelong LE-6321 1280x720) ==="
    Start-Process -FilePath $emu -ArgumentList "-avd", $avdName, "-no-snapshot-load", "-no-boot-anim", "-gpu", "auto"
} else {
    Write-Host "=== Emulador ja esta em execucao ==="
}

Write-Host "Aguardando emulador inicializar..."
& $adb wait-for-device
for ($i = 0; $i -lt 120; $i++) {
    $boot = (& $adb shell getprop sys.boot_completed 2>$null)
    if ($boot -and $boot.Trim() -eq "1") { break }
    Start-Sleep -Seconds 2
}

Write-Host "=== Emulador pronto! Ajustando tela paisagem e instalando APKs ==="
& $adb shell settings put system accelerometer_rotation 0
& $adb shell settings put system user_rotation 0
& $adb shell wm size 1280x720
& $adb shell wm density 160

$launcherApk = (Get-ChildItem "c:\Users\regisba\Documents\antigravity\regis-launcher\RegisCar-Launcher-*.apk" | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
if (Test-Path $launcherApk) {
    & $adb install -r $launcherApk
    & $adb shell pm grant com.regiscar.launcher android.permission.READ_EXTERNAL_STORAGE 2>$null
    & $adb shell pm grant com.regiscar.launcher android.permission.WRITE_EXTERNAL_STORAGE 2>$null
    & $adb shell pm grant com.regiscar.launcher android.permission.ACCESS_FINE_LOCATION 2>$null
    & $adb shell pm grant com.regiscar.launcher android.permission.ACCESS_COARSE_LOCATION 2>$null
}

$radioApk = "c:\Users\regisba\Documents\antigravity\k4811-radio\K4811-Radio-Logos-v1.1.0.apk"
if (Test-Path $radioApk) {
    & $adb install -r $radioApk
    & $adb shell pm grant com.lelong.k4811.radio android.permission.READ_EXTERNAL_STORAGE 2>$null
    & $adb shell pm grant com.lelong.k4811.radio android.permission.WRITE_EXTERNAL_STORAGE 2>$null
}

& $adb shell am start -n com.regiscar.launcher/.MainActivity
Write-Host "=== RegisCar Launcher aberto no emulador! ==="
