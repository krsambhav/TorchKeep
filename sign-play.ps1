# Signs the TorchKeep Play bundle with the CaptainTorch upload key.
# Run from this folder:  powershell -ExecutionPolicy Bypass -File .\sign-play.ps1
# The password is typed here, never saved or printed.

$ErrorActionPreference = 'Stop'
$jdk      = "$HOME\.bubblewrap\jdk\jdk-17.0.20.1+1\bin"
$keystore = Join-Path $PSScriptRoot '..\captaintorch-keys\android.keystore'
$unsigned = Join-Path $PSScriptRoot 'app\build\outputs\bundle\release\app-release.aab'
# Name the signed file after the build number in app/build.gradle.kts
$gradle   = Join-Path $PSScriptRoot 'app\build.gradle.kts'
$code     = (Select-String -Path $gradle -Pattern 'versionCode = (\d+)').Matches[0].Groups[1].Value
$name     = (Select-String -Path $gradle -Pattern 'versionName = "([^"]+)"').Matches[0].Groups[1].Value
$signed   = Join-Path $PSScriptRoot "TorchKeep-$name-build$code-play.aab"
$alias    = 'android'

foreach ($f in @($keystore, $unsigned)) { if (-not (Test-Path $f)) { throw "Missing: $f" } }

$secure = Read-Host 'Keystore password' -AsSecureString
$env:CT_STOREPASS = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
try {
    & "$jdk\jarsigner.exe" -keystore $keystore -storepass:env CT_STOREPASS -signedjar $signed $unsigned $alias
    if ($LASTEXITCODE -ne 0) { throw 'Signing failed (wrong password or alias?)' }
    & "$jdk\jarsigner.exe" -verify $signed | Select-Object -Last 1
    if ($LASTEXITCODE -ne 0) { throw 'Verification failed' }
    Write-Host ''
    Write-Host "Signed: $signed" -ForegroundColor Green
    Write-Host 'Upload this file in Play Console > Testing > Internal testing (or Production) > Create new release.'
}
finally {
    Remove-Item Env:CT_STOREPASS -ErrorAction SilentlyContinue
}
