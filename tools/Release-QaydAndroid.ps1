# Signs a Qayd Android APK release with the shared ECDSA P-256 private key (IEEE P1363)
# ready to upload to https://github.com/qayd-guard/Qayd.app/releases
# Usage:
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\Release-QaydAndroid.ps1 -Version "2.2.0" -VersionCode 4 -ApkPath "app\build\outputs\apk\debug\app-debug.apk" -Notes "تحديثات جديدة"
param(
    [Parameter(Mandatory=$true)][string]$Version,
    [Parameter(Mandatory=$true)][int]$VersionCode,
    [Parameter(Mandatory=$true)][string]$ApkPath,
    [string]$Notes = "تحديثات وتحسينات عامة لتطبيق قَيد للأندرويد.",
    [string]$NotesFile = "",
    [string]$PrivateKeyPath = "C:\Users\aseel\Desktop\برنامج قيد\secrets\qayd_update_private.key"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
if (-not [string]::IsNullOrWhiteSpace($NotesFile) -and (Test-Path $NotesFile)) {
    $Notes = [System.IO.File]::ReadAllText($NotesFile, [System.Text.Encoding]::UTF8)
}
if (-not (Test-Path $PrivateKeyPath)) {
    throw "Missing signing private key: $PrivateKeyPath"
}
if (-not (Test-Path $ApkPath)) {
    throw "Missing APK file: $ApkPath"
}

$cleanVer = $Version.TrimStart('v', 'V')
$releaseDir = Join-Path $root "dist\release"
New-Item -ItemType Directory -Force -Path $releaseDir | Out-Null

$apkDst = Join-Path $releaseDir "Qayd-Android.apk"
Copy-Item -Force $ApkPath $apkDst

$apkBytes = [System.IO.File]::ReadAllBytes($apkDst)
$sha = [System.Security.Cryptography.SHA256]::Create()
$hashBytes = $sha.ComputeHash($apkBytes)
$sha.Dispose()
$hashHex = ([BitConverter]::ToString($hashBytes) -replace '-', '').ToLowerInvariant()

$manifestObj = [ordered]@{
    version = $cleanVer
    versionCode = $VersionCode
    apkName = "Qayd-Android.apk"
    apkSize = [int64]$apkBytes.Length
    apkSha256 = $hashHex
    notes = $Notes
}
$manifestJson = ($manifestObj | ConvertTo-Json -Depth 4)
$manifestPath = Join-Path $releaseDir "qayd-android-manifest.json"
$manifestBytes = (New-Object System.Text.UTF8Encoding($false)).GetBytes($manifestJson)
[System.IO.File]::WriteAllBytes($manifestPath, $manifestBytes)

$privBlob = [Convert]::FromBase64String((Get-Content -Raw $PrivateKeyPath).Trim())
$cngKey = [System.Security.Cryptography.CngKey]::Import($privBlob, [System.Security.Cryptography.CngKeyBlobFormat]::EccPrivateBlob)
$ecdsa = New-Object System.Security.Cryptography.ECDsaCng($cngKey)
$ecdsa.HashAlgorithm = [System.Security.Cryptography.CngAlgorithm]::Sha256
$sigBytes = $ecdsa.SignData($manifestBytes)
$ecdsa.Dispose()
$cngKey.Dispose()

if ($sigBytes.Length -ne 64) {
    throw "Unexpected ECDSA signature length: $($sigBytes.Length)"
}

$sigPath = Join-Path $releaseDir "qayd-android-manifest.sig"
[System.IO.File]::WriteAllText($sigPath, [Convert]::ToBase64String($sigBytes), [System.Text.Encoding]::ASCII)

Write-Host "Android release v$cleanVer ($VersionCode) signed successfully!"
Write-Host "Upload ALL 3 files below to GitHub Release tag v${cleanVer} on qayd-guard/Qayd.app:"
Write-Host "  1. $apkDst"
Write-Host "  2. $manifestPath"
Write-Host "  3. $sigPath"
