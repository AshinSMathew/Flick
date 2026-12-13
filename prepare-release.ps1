[CmdletBinding()]
param(
    [string]$Keystore = "$HOME\ScrollMeterSigning\scroll-meter.p12",
    [string]$Notes,
    [switch]$Publish
)

$ErrorActionPreference = "Stop"
if ($Publish) {
    . "$PSScriptRoot\publish-assets.ps1"
    if (!(Get-Command gh -ErrorAction SilentlyContinue)) { throw "Install GitHub CLI and reopen PowerShell." }
    gh auth status --hostname github.com
    if ($LASTEXITCODE) { throw "Run gh auth login --hostname github.com first." }
}
if (!$PSBoundParameters.ContainsKey("Notes")) {
    $Notes = [IO.File]::ReadAllText((Join-Path $PSScriptRoot "release-notes.txt"))
}
$Notes = $Notes.Trim()
if (!$Notes -or $Notes.Length -gt 4000) {
    throw "Enter 1 to 4000 characters in release-notes.txt or -Notes. Received $($Notes.Length)."
}
if (!(Test-Path -LiteralPath $Keystore -PathType Leaf)) { throw "Release keystore missing at $Keystore. Use -Keystore to specify your signing key file." }
$Keystore = (Resolve-Path -LiteralPath $Keystore).Path
if ($Keystore.StartsWith("$PSScriptRoot\", [StringComparison]::OrdinalIgnoreCase)) {
    throw "Keep the signing key outside this repository."
}

function Write-ReleaseAssets([string]$OutputRoot, [string]$Signer, [string]$Changelog) {
    $source = Join-Path $OutputRoot "apk\release"
    $metadata = Get-Content -LiteralPath "$source\output-metadata.json" -Raw | ConvertFrom-Json
    $entry = $metadata.elements[0]
    $version = $entry.versionName
    if ($metadata.applicationId -cne "com.anonymous.scrollmeter" -or $metadata.variantName -ne "release" -or
        $metadata.elements.Count -ne 1 -or $entry.outputFile -ne "app-release.apk" -or
        $version -notmatch '^[0-9]+\.[0-9]+\.[0-9]+$' -or $entry.versionCode -lt 1 -or $entry.versionCode -gt 2100000000) {
        throw "Unexpected APK metadata. Check the release build and version."
    }
    $apk = Get-Item -LiteralPath "$source\app-release.apk"
    if ($apk.Length -gt 256MB) { throw "APK exceeds the updater size limit." }
    & $Signer verify --print-certs $apk.FullName
    if ($LASTEXITCODE) { throw "APK signature verification failed." }

    $dest = Join-Path $OutputRoot "github\v$version"
    New-Item -ItemType Directory -Force -Path $dest | Out-Null
    Copy-Item -LiteralPath $apk.FullName -Destination "$dest\ScrollMeter.apk" -Force
    $release = [ordered]@{
        versionCode = $entry.versionCode
        versionName = $version
        apkUrl = "https://github.com/AshinSMathew/ScrollMeter/releases/download/v$version/ScrollMeter.apk"
        sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath "$dest\ScrollMeter.apk").Hash.ToLowerInvariant()
        changelog = $Changelog
        fileSizeBytes = $apk.Length
    }
    [IO.File]::WriteAllText("$dest\update.json", ($release | ConvertTo-Json), [Text.UTF8Encoding]::new($false))
    if ($Publish) {
        Publish-ReleaseAssets $dest
    } else {
        Write-Host "Prepared files in $dest. Run with -Publish to upload."
    }
}

Push-Location "$PSScriptRoot\android"
try {
    $local = "$PWD\.gradle\toolchain"
    if (Test-Path "$local\jdk-17.0.21.1+2\bin\java.exe") {
        $env:JAVA_HOME = "$local\jdk-17.0.21.1+2"
        $env:GRADLE_USER_HOME = "$local\gradle-home"
        $env:ANDROID_USER_HOME = "$local\android-user"
    }
    if (!$env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
    $signer = "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat"
    if (!(Test-Path $signer)) { throw "Install Android SDK Build Tools 35.0.0." }
    $env:SCROLL_STORE_FILE = $Keystore
    $env:SCROLL_KEY_ALIAS = "scrollmeter"
    $env:SCROLL_STORE_PASSWORD = [Net.NetworkCredential]::new("", (Read-Host "Keystore password" -AsSecureString)).Password
    $env:SCROLL_KEY_PASSWORD = $env:SCROLL_STORE_PASSWORD
    .\gradlew.bat --no-daemon "-Pkotlin.compiler.execution.strategy=in-process" :app:testReleaseUnitTest :app:assembleRelease
    if ($LASTEXITCODE) { throw "Build failed. Do not upload previously generated files." }
    $env:SCROLL_STORE_PASSWORD = $null
    $env:SCROLL_KEY_PASSWORD = $null
    Write-ReleaseAssets "$PWD\app\build\outputs" $signer $Notes
} finally {
    $env:SCROLL_STORE_PASSWORD = $null
    $env:SCROLL_KEY_PASSWORD = $null
    Pop-Location
}
