param(
    [string]$AvdName = "FuelAuto_Demo",
    [switch]$SkipDhu
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $ProjectRoot

# Refresh environment variables
if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME", "User")
}
if (-not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = [Environment]::GetEnvironmentVariable("ANDROID_HOME", "User")
}
if (-not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
}

$sdkPaths = @(
    "$env:ANDROID_HOME\platform-tools",
    "$env:ANDROID_HOME\emulator",
    "$env:ANDROID_HOME\cmdline-tools\latest\bin",
    "$env:ANDROID_HOME\extras\google\auto"
)
foreach ($p in $sdkPaths) {
    if ((Test-Path $p) -and ($env:Path -notlike "*$p*")) {
        $env:Path = "$p;$env:Path"
    }
}
if ($env:JAVA_HOME -and ($env:Path -notlike "*$env:JAVA_HOME\bin*")) {
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
}

$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
$emulator = "$env:ANDROID_HOME\emulator\emulator.exe"
$dhu = "$env:ANDROID_HOME\extras\google\auto\desktop-head-unit.exe"
$apkPath = Join-Path $ProjectRoot "app\build\outputs\apk\debug\app-debug.apk"

if (-not (Test-Path $apkPath)) {
    Write-Host "[FuelAuto] APK debug non trovato. Compilazione in corso..." -ForegroundColor Yellow
    & "$ProjectRoot\gradlew.bat" assembleDebug
    if ($LASTEXITCODE -ne 0) { throw "Compilazione APK fallita." }
}

# Check if an emulator is already connected
$existingDevices = (& $adb devices) | Select-String -Pattern "emulator-\d+\s+device"
if (-not $existingDevices) {
    Write-Host "[FuelAuto] Verifica accelerazione hardware emulatore..." -ForegroundColor Cyan
    $accelOut = & $emulator -accel-check 2>&1 | Out-String
    Write-Host $accelOut.Trim()

    $emuArgs = @("-avd", $AvdName, "-no-boot-anim", "-gpu", "swiftshader")
    if ($accelOut -match "is not installed|not usable|disabled") {
        Write-Warning "Accelerazione hardware non rilevata/attiva; aggiungo -no-accel (avvio più lento)."
        $emuArgs += "-no-accel"
    }

    # Clean stale AVD lock files/folders if no emulator is actually running
    $runningQemu = Get-Process -Name "qemu-system-*" -ErrorAction SilentlyContinue
    if (-not $runningQemu) {
        $avdDir = "$env:USERPROFILE\.android\avd\$AvdName.avd"
        if (Test-Path $avdDir) {
            Get-ChildItem $avdDir -Filter "*.lock" -ErrorAction SilentlyContinue |
                Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
        }
    }

    Write-Host "[FuelAuto] Avvio emulatore '$AvdName' in background..." -ForegroundColor Cyan
    $emuProc = Start-Process -FilePath $emulator -ArgumentList $emuArgs -WindowStyle Normal -PassThru
    Start-Sleep -Seconds 3
    if ($emuProc.HasExited) {
        throw "L'emulatore e' terminato prematuramente (exit code $($emuProc.ExitCode))."
    }
} else {
    Write-Host "[FuelAuto] Emulatore gia' attivo: $($existingDevices -join ', ')" -ForegroundColor Green
}

Write-Host "[FuelAuto] Attesa connessione ADB..." -ForegroundColor Cyan
& $adb wait-for-device

Write-Host "[FuelAuto] Attesa boot completo di Android..." -ForegroundColor Cyan
$maxAttempts = 120
$booted = $false
$prevEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
for ($i = 0; $i -lt $maxAttempts; $i++) {
    $bootCompleted = (& $adb shell getprop sys.boot_completed 2>$null | Out-String).Trim()
    if ($LASTEXITCODE -eq 0 -and $bootCompleted -eq "1") {
        $pmReady = (& $adb shell pm path android 2>$null | Out-String).Trim()
        if ($LASTEXITCODE -eq 0 -and $pmReady -like "package:*") {
            $booted = $true
            break
        }
    }
    Start-Sleep -Seconds 2
}
$ErrorActionPreference = $prevEap
if (-not $booted) {
    throw "Timeout durante l'attesa del boot dell'emulatore."
}
Write-Host "[FuelAuto] Emulatore pronto!" -ForegroundColor Green

Write-Host "[FuelAuto] Impostazione GPS simulato su Legnano/Milano (lon=8.9150, lat=45.5950)..." -ForegroundColor Cyan
& $adb emu geo fix 8.9150 45.5950

Write-Host "[FuelAuto] Installazione APK FuelAuto..." -ForegroundColor Cyan
& $adb install -r $apkPath
if ($LASTEXITCODE -ne 0) { throw "Installazione APK fallita." }

# Grant runtime location permissions for immediate demo experience
$prevEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
& $adb shell pm grant it.fuelauto.app android.permission.ACCESS_FINE_LOCATION 2>$null | Out-Null
& $adb shell pm grant it.fuelauto.app android.permission.ACCESS_COARSE_LOCATION 2>$null | Out-Null
$ErrorActionPreference = $prevEap

Write-Host "[FuelAuto] Avvio app Smartphone..." -ForegroundColor Cyan
& $adb shell am start -n it.fuelauto.app/.ui.MainActivity | Out-Null

Write-Host "[FuelAuto] Configurazione port forwarding Android Auto (tcp:5277)..." -ForegroundColor Cyan
& $adb forward tcp:5277 tcp:5277

Write-Host ""
Write-Host "==================================================================" -ForegroundColor Green
Write-Host " PRONTO PER ANDROID AUTO DESKTOP HEAD UNIT (DHU)" -ForegroundColor Green
Write-Host "==================================================================" -ForegroundColor Green
Write-Host " Al primo avvio sull'emulatore:"
Write-Host "  1. Apri Impostazioni -> App -> Android Auto (o Cerca 'Android Auto')."
Write-Host "  2. Scorri fino a 'Versione' e tocca 10 volte per attivare la Modalita' Sviluppatore."
Write-Host "  3. Menu in alto a destra (3 puntini) -> 'Avvia server unita' principale'."
Write-Host "==================================================================" -ForegroundColor Green
Write-Host ""

if (-not $SkipDhu) {
    if (-not (Test-Path $dhu)) {
        throw "Desktop Head Unit non trovato in: $dhu"
    }
    Write-Host "[FuelAuto] Avvio Desktop Head Unit..." -ForegroundColor Cyan
    & $dhu
}
