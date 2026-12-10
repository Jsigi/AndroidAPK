param(
    [string]$PlatformJar = "$env:LOCALAPPDATA\RandomPhotoAndroidTools\platform-37.0_r02\android-37.0\android.jar",
    [string]$BuildTools = "$env:LOCALAPPDATA\RandomPhotoAndroidTools\build-tools_r37_windows\android-37.0"
)

$ErrorActionPreference = 'Stop'

function Invoke-BuildTool {
    param([string]$Executable, [string[]]$Arguments)
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Executable exited with code $LASTEXITCODE."
    }
}

$toolCache = Join-Path $env:LOCALAPPDATA 'RandomPhotoAndroidTools'
$tempRoot = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
$staging = Join-Path $tempRoot ('random-photo-apk-' + [Guid]::NewGuid().ToString('N'))
$output = Join-Path $PSScriptRoot 'RNGPhotoShare.apk'
$key = Join-Path $toolCache 'random-photo-share-debug.jks'

New-Item -ItemType Directory -Force $toolCache, $staging | Out-Null
try {
    $classes = Join-Path $staging 'classes'
    New-Item -ItemType Directory $classes | Out-Null
    $resources = Join-Path $staging 'resources.zip'
    $classJar = Join-Path $staging 'classes.jar'
    $unsigned = Join-Path $staging 'unsigned.apk'
    $aligned = Join-Path $staging 'aligned.apk'
    $signed = Join-Path $staging 'signed.apk'
    $manifest = Join-Path $PSScriptRoot 'AndroidManifest.xml'
    $sources = @(Get-ChildItem -LiteralPath "$PSScriptRoot\src\app\randomphotoshare" -Filter '*.java' -File |
        ForEach-Object FullName)

    Invoke-BuildTool "$BuildTools\aapt2.exe" @('compile', '--dir', "$PSScriptRoot\res", '-o', $resources)
    Invoke-BuildTool "$BuildTools\aapt2.exe" @('link', '-I', $PlatformJar, '--manifest', $manifest,
        '-o', $unsigned, $resources)
    Invoke-BuildTool 'javac' (@('--release', '17', '-classpath', $PlatformJar, '-d', $classes) + $sources)
    Invoke-BuildTool 'jar' @('--create', '--file', $classJar, '-C', $classes, '.')
    Invoke-BuildTool 'java' @('-cp', "$BuildTools\lib\d8.jar", 'com.android.tools.r8.D8',
        '--lib', $PlatformJar, '--min-api', '29', '--output', $staging, $classJar)
    Invoke-BuildTool 'jar' @('--update', '--file', $unsigned, '-C', $staging, 'classes.dex')
    Invoke-BuildTool "$BuildTools\zipalign.exe" @('-f', '4', $unsigned, $aligned)

    if (-not (Test-Path -LiteralPath $key)) {
        Invoke-BuildTool 'keytool' @('-genkeypair', '-keystore', $key, '-storetype', 'JKS',
            '-storepass', 'android', '-keypass', 'android', '-alias', 'androiddebugkey',
            '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000',
            '-dname', 'CN=Random Photo Share Debug,O=Local Development')
    }
    Invoke-BuildTool 'java' @('-jar', "$BuildTools\lib\apksigner.jar", 'sign', '--ks', $key,
        '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
        '--v4-signing-enabled', 'false', '--out', $signed, $aligned)
    Invoke-BuildTool 'java' @('-jar', "$BuildTools\lib\apksigner.jar", 'verify', '--verbose', $signed)
    Invoke-BuildTool "$BuildTools\zipalign.exe" @('-c', '4', $signed)
    Copy-Item -LiteralPath $signed -Destination $output -Force
    Get-Item -LiteralPath $output
}
finally {
    $resolvedStaging = (Resolve-Path -LiteralPath $staging).ProviderPath
    $expectedPrefix = Join-Path $tempRoot 'random-photo-apk-'
    if ($resolvedStaging.StartsWith($expectedPrefix, [StringComparison]::OrdinalIgnoreCase) -and
            (Split-Path -Parent $resolvedStaging) -eq $tempRoot.TrimEnd('\')) {
        Remove-Item -LiteralPath $resolvedStaging -Recurse -Force
    }
}
