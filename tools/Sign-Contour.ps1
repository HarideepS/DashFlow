# Run separately from the Gradle build, only on a trusted Windows release host.
[CmdletBinding()]
param(
    [string]$Sdk = "$env:LOCALAPPDATA/Android/Sdk",
    [string]$KeyDirectory = "$env:LOCALAPPDATA/DashFlow/Signing",
    [int]$PreviousCode = 10
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$unsigned = Join-Path $root 'app/build/outputs/apk/release/app-release-unsigned.apk'
$tools = Join-Path $Sdk 'build-tools/34.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$expected = 'dee8dcbab37903225da9a42a6b302e6537093e617b522579d1b6ba6a15a4ff3c'
$info = & "$tools/aapt.exe" dump badging $unsigned
if ($LASTEXITCODE -or $info -match '^application-debuggable' -or
    $info[0] -notmatch "^package: name='com\.automotive\.swiftlauncher\.contour' versionCode='(\d+)' versionName='([\d.]+)'") {
    throw 'Expected a non-debuggable Contour release with the original package ID'
}
if ([int]$Matches[1] -le $PreviousCode) { throw 'Increase versionCode before shipping' }
$version = $Matches[2]
$dir = Join-Path $root 'app/build/verified'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$stage = Join-Path $dir ("candidate-" + [guid]::NewGuid() + ".apk")
$secure = Get-Content -LiteralPath "$KeyDirectory/password.dpapi" | ConvertTo-SecureString
try {
    $env:DF_SIGN_PASSWORD = [Net.NetworkCredential]::new('', $secure).Password
    & $signer sign --ks "$KeyDirectory/contour.p12" --ks-key-alias contour --ks-pass env:DF_SIGN_PASSWORD --key-pass env:DF_SIGN_PASSWORD --v4-signing-enabled false --out $stage $unsigned
    if ($LASTEXITCODE) { throw 'Signing failed' }
} finally {
    Remove-Item Env:DF_SIGN_PASSWORD -ErrorAction SilentlyContinue
    $secure.Dispose()
}
$proof = & $signer verify --verbose --print-certs $stage
if ($LASTEXITCODE -or !($proof -contains "Signer #1 certificate SHA-256 digest: $expected") -or
    !($proof -contains 'Number of signers: 1') -or !($proof -match 'Verified using v2 scheme .*: true')) {
    throw 'Incompatible signer or invalid signature. Do not publish.'
}
$names = @("DashFlow-$version.apk", 'DashFlow-latest.apk')
$checks = foreach ($name in $names) {
    $out = Join-Path $dir $name
    Copy-Item -LiteralPath $stage -Destination $out -Force
    (Get-FileHash -Algorithm SHA256 $out).Hash.ToLowerInvariant() + "  " + $name
}
$checks | Set-Content -Encoding ascii "$dir/SHA256SUMS.txt"
$checks
