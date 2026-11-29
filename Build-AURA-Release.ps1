<#
  Builds a signed AURA release APK.

  First run: creates a signing key in %USERPROFILE%\aura-release-keys and writes
  android\keystore.properties. Later runs reuse the same key, so each new build installs
  over the previous one.

  BACK UP the key file and keystore.properties somewhere safe. If they are lost, future
  updates cannot install over the installed app.

  Run from the AURA project root:
    powershell -ExecutionPolicy Bypass -File .\Build-AURA-Release.ps1
  Options:
    -SkipTests   build without running the unit tests first
#>
[CmdletBinding()]
param(
    [string]$ProjectRoot = $PSScriptRoot,
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
$androidDir = Join-Path $ProjectRoot 'android'
$gradlew = Join-Path $androidDir 'gradlew.bat'
$keyDir = Join-Path $env:USERPROFILE 'aura-release-keys'
$keystore = Join-Path $keyDir 'aura-release.jks'
$propsFile = Join-Path $androidDir 'keystore.properties'

if (-not (Test-Path $gradlew)) {
    throw "gradlew.bat not found at $gradlew. Run this script from the AURA project root."
}

function Find-Keytool {
    $onPath = Get-Command keytool -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME 'bin\keytool.exe') }
    $candidates += 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'
    $candidates += 'C:\Program Files\Android\Android Studio\jre\bin\keytool.exe'
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) { return $candidate }
    }
    throw 'keytool was not found. Install Android Studio (it includes Java) or set JAVA_HOME.'
}

function New-StrongPassword([int]$length = 24) {
    $chars = (48..57) + (65..90) + (97..122) | ForEach-Object { [char]$_ }
    -join (1..$length | ForEach-Object { $chars | Get-Random })
}

# ---------------------------------------------------------------- signing key (first run only)
if (-not (Test-Path $propsFile)) {
    Write-Host "No signing key yet. Creating one (this happens once)..." -ForegroundColor Cyan
    New-Item -ItemType Directory -Path $keyDir -Force | Out-Null
    if (Test-Path $keystore) {
        throw "A key already exists at $keystore, but android\keystore.properties is missing. Restore that file, or move the key aside."
    }
    $keytool = Find-Keytool
    $password = New-StrongPassword
    & $keytool -genkeypair -v -keystore $keystore -storetype PKCS12 -alias aura -keyalg RSA -keysize 2048 -validity 10950 -storepass $password -keypass $password -dname 'CN=AURA Butler, O=Diganta Chakraborty, C=IN'
    if ($LASTEXITCODE -ne 0) { throw 'keytool failed to create the key.' }
    $storePath = $keystore -replace '\\', '/'
    @(
        "storeFile=$storePath",
        "storePassword=$password",
        'keyAlias=aura',
        "keyPassword=$password"
    ) | Set-Content -Path $propsFile -Encoding ASCII
    Write-Host "Key created:    $keystore" -ForegroundColor Green
    Write-Host "Settings saved: $propsFile" -ForegroundColor Green
    Write-Host "BACK UP both files now." -ForegroundColor Yellow
}

# ---------------------------------------------------------------- tests and build
Push-Location $androidDir
try {
    if (-not $SkipTests) {
        Write-Host "Running unit tests..." -ForegroundColor Cyan
        & $gradlew ':app:testDebugUnitTest'
        if ($LASTEXITCODE -ne 0) {
            throw 'Unit tests failed. Fix them, or run again with -SkipTests to build anyway.'
        }
    }
    Write-Host "Building the signed release APK..." -ForegroundColor Cyan
    & $gradlew ':app:assembleRelease'
    if ($LASTEXITCODE -ne 0) { throw 'The release build failed. Read the first error above.' }
} finally {
    Pop-Location
}

# ---------------------------------------------------------------- collect the APK
$releaseDir = Join-Path $androidDir 'app\build\outputs\apk\release'
$apk = Get-ChildItem $releaseDir -Filter '*.apk' -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime | Select-Object -Last 1
if (-not $apk) { throw "No release APK found in $releaseDir" }

$outDir = Join-Path $ProjectRoot 'release'
New-Item -ItemType Directory -Path $outDir -Force | Out-Null
$target = Join-Path $outDir ('AURA-' + (Get-Date -Format 'yyyyMMdd-HHmm') + '.apk')
Copy-Item $apk.FullName $target -Force
$hash = (Get-FileHash -Path $target -Algorithm SHA256).Hash

Write-Host ""
Write-Host "Release APK: $target" -ForegroundColor Green
Write-Host "SHA-256:     $hash" -ForegroundColor Green
Write-Host "Install it on the phone (it updates the previous build), then work through docs\DEVICE-TEST-CHECKLIST.md."