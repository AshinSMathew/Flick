function Invoke-ReleaseCli {
    & gh release @args --repo github.com/AshinSMathew/ScrollMeter
    if ($LASTEXITCODE) { throw "GitHub release $($args[0]) failed. Check the release assets before retrying." }
}

function Get-LatestRelease {
    $result = gh api --hostname github.com repos/AshinSMathew/ScrollMeter/releases/latest
    if ($LASTEXITCODE) { throw "Cannot read the latest GitHub release." }
    $result | ConvertFrom-Json
}

function Publish-ReleaseAssets([string]$Directory) {
    $json = Join-Path $Directory 'update.json'
    $apk = Join-Path $Directory 'ScrollMeter.apk'
    $next = Get-Content -LiteralPath $json -Encoding UTF8 -Raw | ConvertFrom-Json
    $tag = "v$($next.versionName)"
    $latest = Get-LatestRelease
    $current = Invoke-ReleaseCli download $latest.tag_name --pattern update.json --output - | Out-String | ConvertFrom-Json
    if (!$current.versionCode -or $latest.tag_name -cne "v$($current.versionName)") {
        throw "Cannot verify the latest release and update.json. No files uploaded."
    }
    if ([long]$next.versionCode -le [long]$current.versionCode) {
        throw "Set versionCode above $($current.versionCode) in android/app/build.gradle.kts. No files uploaded."
    }
    if ([version]$next.versionName -lt [version]$current.versionName) {
        throw "The chosen versionName is older than the latest release."
    }
    Write-Host "Publishing $tag build $($next.versionCode) to AshinSMathew/ScrollMeter"
    if ($latest.tag_name -ceq $tag) {
        if ($latest.immutable) { throw "This release is immutable. Choose a new versionName." }
        # Publish the update notification only after the APK is available.
        Invoke-ReleaseCli upload $tag $apk --clobber
        Invoke-ReleaseCli upload $tag $json --clobber
    } else {
        $commit = git rev-parse HEAD
        if ($LASTEXITCODE) { throw "Cannot identify the commit for the new release." }
        Invoke-ReleaseCli create $tag $apk $json --target $commit --title $tag "--notes=$($next.changelog)" --latest
    }
    $live = Get-LatestRelease
    if ($live.tag_name -cne $tag) { throw "Upload finished but $tag is not the latest release." }
    foreach ($file in @($apk, $json)) {
        $name = Split-Path $file -Leaf
        $asset = $live.assets | Where-Object { $_.name -ceq $name }
        $hash = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
        if ($asset.digest -ne "sha256:$hash") { throw "Could not verify the uploaded $name. Check GitHub before retrying." }
    }
    Write-Host "Verified $tag build $($next.versionCode) on GitHub."
}
