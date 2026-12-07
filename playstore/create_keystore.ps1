param(
    [string]$KeystoreFile = "upload-keystore.jks",
    [string]$KeyAlias = "fuelauto_upload",
    [string]$CommonName = "FuelAuto",
    [string]$Organization = "FuelAuto",
    [string]$Country = "IT"
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location $ProjectRoot

if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME", "User")
}
$keytool = if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\keytool.exe")) {
    "$env:JAVA_HOME\bin\keytool.exe"
} else {
    "keytool"
}

$keystorePath = Join-Path $ProjectRoot $KeystoreFile
if (Test-Path $keystorePath) {
    throw "Il file keystore '$keystorePath' esiste gia'. Non lo sovrascrivo per sicurezza."
}

$secPass = Read-Host "Inserisci la password per il nuovo keystore (min 6 caratteri)" -AsSecureString
$bstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($secPass)
try {
    $plainPass = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
} finally {
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
}

if ($plainPass.Length -lt 6) {
    throw "La password deve contenere almeno 6 caratteri."
}

& $keytool -genkeypair -v `
    -keystore $keystorePath `
    -keyalg RSA `
    -keysize 2048 `
    -validity 10000 `
    -alias $KeyAlias `
    -storepass $plainPass `
    -keypass $plainPass `
    -dname "CN=$CommonName, O=$Organization, C=$Country"

if ($LASTEXITCODE -ne 0) {
    throw "Errore durante la creazione del keystore con keytool."
}

$propsPath = Join-Path $ProjectRoot "keystore.properties"
$propsContent = @"
storeFile=$KeystoreFile
storePassword=$plainPass
keyAlias=$KeyAlias
keyPassword=$plainPass
"@
[System.IO.File]::WriteAllText($propsPath, $propsContent, (New-Object System.Text.UTF8Encoding($false)))

Write-Host ""
Write-Host "Keystore creato in: $keystorePath" -ForegroundColor Green
Write-Host "Configurazione salvata in: $propsPath" -ForegroundColor Green
Write-Host "IMPORTANTE: conserva una copia di backup sicura di '$KeystoreFile' e delle password." -ForegroundColor Yellow
Write-Host "Ora puoi generare il bundle firmato con: .\gradlew.bat bundleRelease" -ForegroundColor Cyan
