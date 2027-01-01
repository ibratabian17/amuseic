#!/usr/bin/env pwsh
<#
.SYNOPSIS
    Amuseic build helper for Windows.
    Auto-discovers Rust, Qt 6 (qmake / qmake6), and optional Android SDK/NDK/ADB
    so contributors can build, test, run, and bundle desktop or Android targets.

.EXAMPLE
    .\build.ps1 doctor
    .\build.ps1 build --release
    .\build.ps1 run
    .\build.ps1 run --target=android --benchmark --layout=tv
    .\build.ps1 test
    .\build.ps1 bundle --release
    .\build.ps1 android
#>

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $RootDir

$env:CARGO_INCREMENTAL = "0"

$Profile = "debug"
$Cmd = "build"
$RunTarget = "desktop"
$AndroidDevice = ""
$AndroidLayout = "phone"
$AndroidLayoutSet = $false
$AndroidSize = ""
$AndroidDpi = ""
$AndroidMirror = $false
$AndroidApkOnly = $false
$AndroidNoBuild = $false
$ExtraArgs = [System.Collections.Generic.List[string]]::new()

function Write-Info([string]$Msg) { Write-Host "==> $Msg" -ForegroundColor Cyan }
function Write-Ok([string]$Msg)   { Write-Host "[ok] $Msg" -ForegroundColor Green }
function Write-Warn([string]$Msg) { Write-Host "[warn] $Msg" -ForegroundColor Yellow }
function Stop-WithError([string]$Msg) {
    Write-Host "[error] $Msg" -ForegroundColor Red
    exit 1
}

$parsingPassthrough = $false
for ($i = 0; $i -lt $args.Count; $i++) {
    $arg = [string]$args[$i]
    if ($parsingPassthrough) {
        $ExtraArgs.Add($arg)
        continue
    }
    if ($arg -in @("build", "run", "test", "check", "bundle", "android", "android-rust", "android-assets", "android-apk", "doctor", "help")) {
        $Cmd = $arg
    } elseif ($arg -eq "--release") {
        $Profile = "release"
    } elseif ($arg -eq "--benchmark") {
        $Profile = "benchmark"
    } elseif ($arg -eq "--debug") {
        $Profile = "debug"
    } elseif ($arg -like "--target=*") {
        $RunTarget = $arg.Substring("--target=".Length)
    } elseif ($arg -eq "--target") {
        if ($i + 1 -ge $args.Count) { Stop-WithError "--target requires a value (desktop or android)" }
        $i++
        $RunTarget = [string]$args[$i]
    } elseif ($arg -like "--device=*") {
        $AndroidDevice = $arg.Substring("--device=".Length)
    } elseif ($arg -eq "--device" -or $arg -eq "-s") {
        if ($i + 1 -ge $args.Count) { Stop-WithError "$arg requires an ADB device serial" }
        $i++
        $AndroidDevice = [string]$args[$i]
    } elseif ($arg -like "--layout=*") {
        $AndroidLayout = $arg.Substring("--layout=".Length)
        $AndroidLayoutSet = $true
    } elseif ($arg -eq "--layout") {
        if ($i + 1 -ge $args.Count) { Stop-WithError "--layout requires a value (phone, tablet, or tv)" }
        $i++
        $AndroidLayout = [string]$args[$i]
        $AndroidLayoutSet = $true
    } elseif ($arg -like "--size=*") {
        $AndroidSize = $arg.Substring("--size=".Length)
    } elseif ($arg -eq "--size") {
        if ($i + 1 -ge $args.Count) { Stop-WithError "--size requires a value (e.g. 1920x1080 or 1920x1080/320)" }
        $i++
        $AndroidSize = [string]$args[$i]
    } elseif ($arg -like "--dpi=*") {
        $AndroidDpi = $arg.Substring("--dpi=".Length)
    } elseif ($arg -eq "--dpi") {
        if ($i + 1 -ge $args.Count) { Stop-WithError "--dpi requires a numeric DPI value" }
        $i++
        $AndroidDpi = [string]$args[$i]
    } elseif ($arg -eq "--mirror") {
        $AndroidMirror = $true
    } elseif ($arg -eq "--apk-only") {
        $AndroidApkOnly = $true
    } elseif ($arg -eq "--no-build") {
        $AndroidNoBuild = $true
    } elseif ($arg -eq "-h" -or $arg -eq "--help") {
        $Cmd = "help"
    } elseif ($arg -eq "--") {
        $parsingPassthrough = $true
    } else {
        $ExtraArgs.Add($arg)
    }
}

function Show-Usage {
    @"
AMuseic Build Helper (Windows)

Usage:
  .\build.ps1 [command] [options] [-- <app-args>...]

Commands:
  build          Build amuseic-app and amuseic-auth-helper (default)
  run            Build and launch amuseic-app (or Android via --target=android)
  test           Run Rust unit tests (amuseic-app only when Qt 6 is found)
  check          Run cargo check (and qmllint if installed)
  bundle         Build a distributable Windows bundle (via scripts/bundle-windows.ps1)
  android        Build Android Rust JNI libraries and APK (debug by default, --benchmark, or --release)
  android-rust   Build Android Rust JNI libraries (.so) only
  android-assets Sync desktop locales and SVG icons into Android generated resources
  android-apk    Build Android APK via Gradle without rebuilding Rust JNI libraries
  doctor         Verify Rust, Qt 6 (qmake), C++ toolchain, and optional Android prerequisites
  help           Show this help message

Options:
  --release                  Build with --release optimizations (Android requires release keystore)
  --benchmark                Build with --release optimizations + R8 minification, signed with debug key
  --debug                    Build with debug profile (default)
  --target=<desktop|android> Target platform for 'run' (default: desktop)
  --device=<serial>          Target ADB device/emulator serial for 'run --target=android'
  --layout=<phone|tablet|tv> Android display preset (default: phone; tv sends amuseic_ui_mode=tv)
  --size=<WxH[/DPI]>         Override Android display resolution (e.g. 1920x1080 or 1920x1080/320)
  --dpi=<N>                  Override Android display DPI (e.g. 320)
  --mirror                   Mirror the physical Android screen instead of creating a virtual display
  --apk-only                 Skip Rust JNI rebuild during 'run --target=android'
  --no-build                 Skip building and only install/launch the existing APK
  -h, --help                 Show this help message

Environment:
  QMAKE                     Override path to Qt 6 qmake.exe / qmake6.exe (auto-detected if unset)
  QSB_PATH                  Override path to Qt Shader Baker qsb.exe (auto-detected if unset)
  AMUSEIC_ANDROID_ABIS      Comma-separated Android ABIs (default: arm64-v8a,armeabi-v7a,x86_64)
  AMUSEIC_KEYSTORE_PATH     Android release keystore path (required for android --release)
  AMUSEIC_KEYSTORE_PASSWORD Android release keystore password
  AMUSEIC_KEY_ALIAS         Android release key alias
  AMUSEIC_KEY_PASSWORD      Android release key password

Examples:
  .\build.ps1 doctor
  .\build.ps1 build --release
  .\build.ps1 run
  .\build.ps1 run --target=android --benchmark --layout=tv
  .\build.ps1 run --target=android --benchmark --layout=tablet --size=2560x1600 --dpi=320
  .\build.ps1 run --target=android --benchmark --mirror
  .\build.ps1 test
  .\build.ps1 bundle --release
  .\build.ps1 android-rust --release
  .\build.ps1 android-assets
  .\build.ps1 android-apk
  .\build.ps1 android
"@
}

if ($Cmd -eq "help") {
    Show-Usage
    exit 0
}

function Test-Qt6Qmake([string]$Candidate) {
    if ([string]::IsNullOrWhiteSpace($Candidate) -or -not (Test-Path -LiteralPath $Candidate -PathType Leaf)) {
        return $false
    }
    try {
        $ver = & $Candidate --version 2>$null | Out-String
        return ($ver -match "Qt version 6\.")
    } catch {
        return $false
    }
}

function Find-Qmake6 {
    if (-not [string]::IsNullOrWhiteSpace($env:QMAKE)) {
        if (Test-Qt6Qmake $env:QMAKE) {
            return $env:QMAKE
        }
        Stop-WithError "QMAKE is set to '$($env:QMAKE)', but it is not a valid Qt 6 qmake executable."
    }

    $candidates = [System.Collections.Generic.List[string]]::new()
    foreach ($name in @("qmake6.exe", "qmake.exe")) {
        $cmdInfo = Get-Command $name -ErrorAction SilentlyContinue
        if ($cmdInfo) { $candidates.Add($cmdInfo.Source) }
    }

    foreach ($qtRoot in @("C:\Qt", (Join-Path $env:USERPROFILE "Qt"))) {
        if (Test-Path -LiteralPath $qtRoot -PathType Container) {
            $found = Get-ChildItem -Path $qtRoot -Directory -Filter "6.*" -ErrorAction SilentlyContinue |
                Sort-Object Name -Descending
            foreach ($verDir in $found) {
                $kits = Get-ChildItem -Path $verDir.FullName -Directory -ErrorAction SilentlyContinue |
                    Where-Object { $_.Name -match "msvc|mingw|llvm" } |
                    Sort-Object Name -Descending
                foreach ($kit in $kits) {
                    foreach ($exe in @("qmake6.exe", "qmake.exe")) {
                        $p = Join-Path (Join-Path $kit.FullName "bin") $exe
                        if (Test-Path -LiteralPath $p -PathType Leaf) {
                            $candidates.Add($p)
                        }
                    }
                }
            }
        }
    }

    foreach ($extra in @(
        "C:\msys64\ucrt64\bin\qmake6.exe",
        "C:\msys64\mingw64\bin\qmake6.exe",
        "C:\msys64\clang64\bin\qmake6.exe"
    )) {
        if (Test-Path -LiteralPath $extra -PathType Leaf) {
            $candidates.Add($extra)
        }
    }

    foreach ($c in $candidates) {
        if (Test-Qt6Qmake $c) {
            return $c
        }
    }
    return $null
}

function Show-QtInstallHint {
    Write-Host ""
    Write-Host "Qt 6 (qmake.exe) was not found. Install Qt 6.7+ for Windows:" -ForegroundColor Yellow
    Write-Host "  1. Use the Qt Online Installer (or aqtinstall) with Qt 6.7+ (MSVC 2022 64-bit),"
    Write-Host "     including Qt Multimedia, Qt SVG, and Qt Shader Tools."
    Write-Host "  2. Or set `$env:QMAKE = 'C:\Qt\6.8.x\msvc2022_64\bin\qmake.exe' and re-run."
}

function Require-Rust {
    if (-not (Get-Command cargo -ErrorAction SilentlyContinue)) {
        Stop-WithError "cargo not found. Install Rust via https://rustup.rs"
    }
    if (-not (Get-Command rustc -ErrorAction SilentlyContinue)) {
        Stop-WithError "rustc not found. Install Rust via https://rustup.rs"
    }
}

function Require-Qt {
    $qmake = Find-Qmake6
    if (-not $qmake) {
        Show-QtInstallHint
        exit 1
    }
    $env:QMAKE = $qmake
    $qtBinDir = Split-Path -Parent $qmake
    if ($env:PATH -notlike "*$qtBinDir*") {
        $env:PATH = "$qtBinDir;$env:PATH"
    }
}

function Find-AndroidSdk {
    $candidates = @(
        $env:ANDROID_HOME,
        $env:ANDROID_SDK_ROOT
    )
    if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA "Android\Sdk") }
    if ($env:USERPROFILE)  { $candidates += (Join-Path $env:USERPROFILE "Android\Sdk") }
    foreach ($c in $candidates) {
        if (-not [string]::IsNullOrWhiteSpace($c) -and (Test-Path -LiteralPath $c -PathType Container)) {
            return $c
        }
    }
    return $null
}

function Find-AndroidNdk {
    foreach ($c in @($env:ANDROID_NDK_HOME, $env:NDK_HOME, $env:ANDROID_NDK_ROOT)) {
        if (-not [string]::IsNullOrWhiteSpace($c) -and (Test-Path -LiteralPath $c -PathType Container)) {
            return $c
        }
    }
    $sdk = Find-AndroidSdk
    if ($sdk) {
        $ndkRoot = Join-Path $sdk "ndk"
        if (Test-Path -LiteralPath $ndkRoot -PathType Container) {
            $latest = Get-ChildItem -LiteralPath $ndkRoot -Directory -ErrorAction SilentlyContinue |
                Sort-Object Name -Descending |
                Select-Object -First 1
            if ($latest) { return $latest.FullName }
        }
    }
    return $null
}

function Find-Adb {
    foreach ($name in @("adb.exe", "adb")) {
        $cmdInfo = Get-Command $name -ErrorAction SilentlyContinue
        if ($cmdInfo) { return $cmdInfo.Source }
    }
    $sdk = Find-AndroidSdk
    if ($sdk) {
        foreach ($exe in @("adb.exe", "adb")) {
            $candidate = Join-Path $sdk (Join-Path "platform-tools" $exe)
            if (Test-Path -LiteralPath $candidate -PathType Leaf) {
                return $candidate
            }
        }
    }
    return $null
}

function Find-Python {
    foreach ($name in @("python3", "python", "py")) {
        $cmdInfo = Get-Command $name -ErrorAction SilentlyContinue
        if ($cmdInfo) { return $cmdInfo.Source }
    }
    return $null
}

function Get-AndroidAbis {
    $raw = if (-not [string]::IsNullOrWhiteSpace($env:AMUSEIC_ANDROID_ABIS)) {
        $env:AMUSEIC_ANDROID_ABIS
    } else {
        "arm64-v8a,armeabi-v7a,x86_64"
    }
    $list = @()
    foreach ($part in ($raw -split ",")) {
        $trimmed = $part.Trim()
        if ($trimmed) { $list += $trimmed }
    }
    return $list
}

function Get-AndroidRustTargetForAbi([string]$Abi) {
    switch ($Abi) {
        "arm64-v8a"   { return "aarch64-linux-android" }
        "armeabi-v7a" { return "armv7-linux-androideabi" }
        "x86_64"      { return "x86_64-linux-android" }
        default       { Stop-WithError "Unsupported Android ABI: $Abi (expected arm64-v8a, armeabi-v7a, or x86_64)" }
    }
}

function Get-AndroidSysrootTripleForAbi([string]$Abi) {
    switch ($Abi) {
        "arm64-v8a"   { return "aarch64-linux-android" }
        "armeabi-v7a" { return "arm-linux-androideabi" }
        "x86_64"      { return "x86_64-linux-android" }
        default       { Stop-WithError "Unsupported Android ABI: $Abi" }
    }
}

function Copy-AndroidLibcxx([string]$OutDir, [string[]]$Abis) {
    $ndk = Find-AndroidNdk
    if (-not $ndk) {
        Write-Warn "Android NDK not found; skipping libc++_shared.so copy."
        return
    }
    $prebuiltRoot = Join-Path $ndk "toolchains\llvm\prebuilt"
    if (-not (Test-Path -LiteralPath $prebuiltRoot -PathType Container)) { return }
    $sysroot = Get-ChildItem -LiteralPath $prebuiltRoot -Directory -ErrorAction SilentlyContinue |
        ForEach-Object { Join-Path $_.FullName "sysroot" } |
        Where-Object { Test-Path -LiteralPath $_ -PathType Container } |
        Select-Object -First 1
    if (-not $sysroot) { return }

    foreach ($abi in $Abis) {
        $triple = Get-AndroidSysrootTripleForAbi $abi
        $src = Join-Path $sysroot (Join-Path "usr\lib" (Join-Path $triple "libc++_shared.so"))
        if (Test-Path -LiteralPath $src -PathType Leaf) {
            $destDir = Join-Path $OutDir $abi
            New-Item -ItemType Directory -Path $destDir -Force | Out-Null
            Copy-Item -LiteralPath $src -Destination (Join-Path $destDir "libc++_shared.so") -Force
        }
    }
}

function Get-AndroidApkPath {
    switch ($Profile) {
        "release"   { return Join-Path $RootDir "android\app\build\outputs\apk\release\app-release.apk" }
        "benchmark" { return Join-Path $RootDir "android\app\build\outputs\apk\benchmark\app-benchmark.apk" }
        default     { return Join-Path $RootDir "android\app\build\outputs\apk\debug\app-debug.apk" }
    }
}

function Resolve-AndroidDevice([string]$AdbBin) {
    if (-not [string]::IsNullOrWhiteSpace($AndroidDevice)) {
        return $AndroidDevice
    }
    $devices = @()
    $lines = & $AdbBin devices 2>$null
    foreach ($line in ($lines | Select-Object -Skip 1)) {
        if ($line -match '^(\S+)\s+device\b') {
            $devices += $Matches[1]
        }
    }
    if ($devices.Count -eq 0) {
        Stop-WithError "No online Android device found via adb. Connect a device or start an emulator."
    }
    if ($devices.Count -gt 1) {
        Stop-WithError "Multiple Android devices connected ($($devices -join ', ')). Re-run with --device=<serial>."
    }
    return $devices[0]
}

function Get-AndroidDisplayIds([string]$AdbBin, [string]$Serial) {
    $ids = [System.Collections.Generic.HashSet[string]]::new()
    $lines = & $AdbBin -s $Serial shell dumpsys display 2>$null
    foreach ($line in $lines) {
        if ($line -match 'mDisplayId=(\d+)') {
            [void]$ids.Add($Matches[1])
        }
    }
    return $ids
}

function Invoke-Doctor {
    Write-Info "Checking AMuseic build prerequisites (Windows)..."
    if (Get-Command rustc -ErrorAction SilentlyContinue) {
        Write-Ok "rustc: $(& rustc --version)"
    } else {
        Write-Warn "rustc not found (install from https://rustup.rs)"
    }
    if (Get-Command cargo -ErrorAction SilentlyContinue) {
        Write-Ok "cargo: $(& cargo --version)"
    } else {
        Write-Warn "cargo not found"
    }

    $qmake = Find-Qmake6
    if ($qmake) {
        $qver = ((& $qmake --version) -join " ") -replace "\s+", " "
        Write-Ok "Qt 6 qmake: $qmake ($qver)"
        $qtBin = Split-Path -Parent $qmake
        $qsb = Join-Path $qtBin "qsb.exe"
        if (Test-Path -LiteralPath $qsb -PathType Leaf) {
            Write-Ok "qsb: $qsb"
        } else {
            Write-Warn "qsb.exe not found in $qtBin (install Qt Shader Tools or set QSB_PATH)"
        }
        $windeploy = Join-Path $qtBin "windeployqt.exe"
        if (Test-Path -LiteralPath $windeploy -PathType Leaf) {
            Write-Ok "windeployqt: $windeploy"
        } else {
            Write-Warn "windeployqt.exe not found in $qtBin (needed for .\build.ps1 bundle)"
        }
    } else {
        Write-Warn "Qt 6 qmake not found"
        Show-QtInstallHint
    }

    if (Get-Command cl.exe -ErrorAction SilentlyContinue) {
        Write-Ok "C++ compiler: cl.exe (MSVC)"
    } elseif (Get-Command clang++ -ErrorAction SilentlyContinue) {
        Write-Ok "C++ compiler: $((& clang++ --version)[0])"
    } elseif (Get-Command g++ -ErrorAction SilentlyContinue) {
        Write-Ok "C++ compiler: $((& g++ --version)[0])"
    } else {
        Write-Warn "No C++ compiler found on PATH (launch from 'Developer PowerShell for VS' or install Visual Studio Build Tools)"
    }

    $sdk = Find-AndroidSdk
    if ($sdk) {
        Write-Ok "Android SDK: $sdk"
        $ndk = Find-AndroidNdk
        if ($ndk) {
            Write-Ok "Android NDK: $ndk"
        } else {
            Write-Warn "Android NDK not found under $sdk\ndk (optional, needed for .\build.ps1 android)"
        }
    } else {
        Write-Warn "Android SDK not found (optional, set ANDROID_HOME for .\build.ps1 android)"
    }

    try {
        $ndkVer = & cargo ndk --version 2>$null
        if ($LASTEXITCODE -eq 0 -and $ndkVer) {
            Write-Ok "cargo-ndk: $ndkVer"
        } else {
            Write-Warn "cargo-ndk not found (optional, install with: cargo install cargo-ndk)"
        }
    } catch {
        Write-Warn "cargo-ndk not found (optional, install with: cargo install cargo-ndk)"
    }

    if (Get-Command rustup -ErrorAction SilentlyContinue) {
        $installed = @(& rustup target list --installed 2>$null)
        if (($installed -contains "aarch64-linux-android") -and ($installed -contains "armv7-linux-androideabi") -and ($installed -contains "x86_64-linux-android")) {
            Write-Ok "Android Rust targets: aarch64-linux-android, armv7-linux-androideabi, x86_64-linux-android"
        } else {
            Write-Warn "Android Rust targets missing (optional, run: rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android)"
        }
    }

    $adbBin = Find-Adb
    if ($adbBin) {
        Write-Ok "adb: $adbBin"
    } else {
        Write-Warn "adb not found (optional, needed for .\build.ps1 run --target=android)"
    }

    $scrcpyCmd = Get-Command scrcpy -ErrorAction SilentlyContinue
    if ($scrcpyCmd) {
        $scrcpyVer = (& $scrcpyCmd.Source --version 2>$null | Select-Object -First 1)
        Write-Ok "scrcpy: $scrcpyVer"
    } else {
        Write-Warn "scrcpy not found (optional, used by .\build.ps1 run --target=android)"
    }
}

function Invoke-Test {
    Require-Rust
    $env:AMUSEIC_NO_KEYCHAIN = "1"
    $packages = @(
        "-p", "amuseic-core",
        "-p", "amuseic-api",
        "-p", "amuseic-lyrics",
        "-p", "amuseic-musickit",
        "-p", "amuseic-playback",
        "-p", "amuseic-engine",
        "-p", "amuseic-android",
        "-p", "amuseic-auth-helper"
    )
    if (Find-Qmake6) {
        Require-Qt
        $packages += @("-p", "amuseic-app")
    } else {
        Write-Warn "Qt 6 not found, skipping amuseic-app tests. Set QMAKE to include them."
    }
    Write-Info "Running workspace unit tests..."
    $cargoArgs = @("test") + $packages + $ExtraArgs
    & cargo @cargoArgs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    Write-Ok "All workspace unit tests passed."
}

function Invoke-Check {
    Require-Rust
    Require-Qt
    Write-Info "Running cargo check (QMAKE=$($env:QMAKE))..."
    & cargo check -p amuseic-app -p amuseic-auth-helper -p amuseic-engine -p amuseic-android
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    if (Get-Command qmllint -ErrorAction SilentlyContinue) {
        Write-Info "Running qmllint on QML files..."
        & qmllint crates/amuseic-app/qml/Main.qml (Get-ChildItem crates/amuseic-app/qml/pages/*.qml) (Get-ChildItem crates/amuseic-app/qml/components/*.qml) 2>$null
    }
    Write-Ok "Check completed."
}

function Invoke-Build {
    Require-Rust
    Require-Qt
    $cargoArgs = @("build")
    if ($Profile -eq "release" -or $Profile -eq "benchmark") { $cargoArgs += "--release" }
    $cargoArgs += @("-p", "amuseic-app", "-p", "amuseic-auth-helper")
    $cargoArgs += $ExtraArgs
    Write-Info "Building AMuseic ($Profile, QMAKE=$($env:QMAKE))..."
    & cargo @cargoArgs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    Write-Ok "Build succeeded -> target\$Profile\AMuseic.exe"
}

function Invoke-AndroidRust {
    Require-Rust
    & cargo ndk --version *> $null
    if ($LASTEXITCODE -ne 0) {
        Stop-WithError "cargo-ndk not found. Install with: cargo install cargo-ndk"
    }

    $abis = Get-AndroidAbis
    if ($abis.Count -eq 0) {
        Stop-WithError "AMUSEIC_ANDROID_ABIS resolved to an empty ABI list."
    }

    if (Get-Command rustup -ErrorAction SilentlyContinue) {
        $installed = @(& rustup target list --installed 2>$null)
        $missing = @()
        foreach ($abi in $abis) {
            $target = Get-AndroidRustTargetForAbi $abi
            if ($installed -notcontains $target) {
                $missing += $target
            }
        }
        if ($missing.Count -gt 0) {
            Stop-WithError "Missing Android Rust targets. Run: rustup target add $($missing -join ' ')"
        }
    }

    if ([string]::IsNullOrWhiteSpace($env:ANDROID_HOME) -and [string]::IsNullOrWhiteSpace($env:ANDROID_SDK_ROOT)) {
        $sdk = Find-AndroidSdk
        if ($sdk) { $env:ANDROID_HOME = $sdk }
    }

    $outDir = Join-Path $RootDir "android\app\src\main\jniLibs"
    $ndkArgs = [System.Collections.Generic.List[string]]::new()
    $ndkArgs.Add("ndk")
    $ndkArgs.Add("--platform")
    $ndkArgs.Add("26")
    foreach ($abi in $abis) {
        $ndkArgs.Add("-t")
        $ndkArgs.Add($abi)
    }
    $ndkArgs.Add("-o")
    $ndkArgs.Add($outDir)
    $ndkArgs.Add("build")
    if ($Profile -eq "release" -or $Profile -eq "benchmark") {
        $ndkArgs.Add("--release")
    }
    $ndkArgs.Add("-p")
    $ndkArgs.Add("amuseic-android")
    foreach ($extra in $ExtraArgs) { $ndkArgs.Add($extra) }

    Write-Info "Building Android Rust JNI libraries ($Profile`: $($abis -join ' '))..."
    & cargo @ndkArgs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    Copy-AndroidLibcxx -OutDir $outDir -Abis $abis
    Write-Ok "Built JNI libraries -> $outDir"
}

function Invoke-AndroidAssets {
    $pythonBin = Find-Python
    if (-not $pythonBin) {
        Stop-WithError "python3 / python not found (required to sync Android locales and SVG icons)."
    }
    Write-Info "Syncing desktop locales and SVG icons into Android resources..."
    & $pythonBin (Join-Path $RootDir "scripts\sync-android-assets.py")
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

function Invoke-AndroidApk {
    Invoke-AndroidAssets
    if ([string]::IsNullOrWhiteSpace($env:ANDROID_HOME) -and [string]::IsNullOrWhiteSpace($env:ANDROID_SDK_ROOT)) {
        $sdk = Find-AndroidSdk
        if (-not $sdk) {
            Stop-WithError "Android SDK not found. Set ANDROID_HOME or install Android Studio."
        }
        $env:ANDROID_HOME = $sdk
    }

    $task = switch ($Profile) {
        "release"   { "assembleRelease" }
        "benchmark" { "assembleBenchmark" }
        default     { "assembleDebug" }
    }
    $apkPath = Get-AndroidApkPath
    $androidDir = Join-Path $RootDir "android"
    $gradlewBat = Join-Path $androidDir "gradlew.bat"

    Push-Location $androidDir
    try {
        if (Test-Path -LiteralPath $gradlewBat -PathType Leaf) {
            Write-Info "Running Gradle $task (ANDROID_HOME=$($env:ANDROID_HOME))..."
            & $gradlewBat $task
        } elseif (Get-Command gradle -ErrorAction SilentlyContinue) {
            Write-Info "Running gradle $task (ANDROID_HOME=$($env:ANDROID_HOME))..."
            & gradle $task
        } else {
            Stop-WithError "Gradle wrapper (android\gradlew.bat) and gradle CLI not found."
        }
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    } finally {
        Pop-Location
    }

    if (Test-Path -LiteralPath $apkPath -PathType Leaf) {
        Write-Ok "Built Android APK -> $apkPath"
    } else {
        Write-Ok "Android build completed ($task)."
    }
}

function Invoke-Android {
    Invoke-AndroidRust
    Invoke-AndroidApk
}

function Invoke-RunAndroid {
    $adbBin = Find-Adb
    if (-not $adbBin) {
        Stop-WithError "adb not found. Install Android platform-tools or set ANDROID_HOME."
    }
    $serial = Resolve-AndroidDevice $adbBin

    $size = ""
    $dpi = ""
    switch ($AndroidLayout) {
        "phone"  { $size = "1080x2400"; $dpi = "420" }
        "tablet" { $size = "2560x1600"; $dpi = "320" }
        "tv"     { $size = "1920x1080"; $dpi = "320" }
        default  { Stop-WithError "Unsupported --layout '$AndroidLayout' (expected phone, tablet, or tv)." }
    }

    if (-not [string]::IsNullOrWhiteSpace($AndroidSize)) {
        if ($AndroidSize -match '^(\d+x\d+)/(\d+)$') {
            $size = $Matches[1]
            if ([string]::IsNullOrWhiteSpace($AndroidDpi)) {
                $dpi = $Matches[2]
            }
        } elseif ($AndroidSize -match '^\d+x\d+$') {
            $size = $AndroidSize
        } else {
            Stop-WithError "Invalid --size '$AndroidSize' (expected WxH or WxH/DPI, e.g. 1920x1080/320)."
        }
    }
    if (-not [string]::IsNullOrWhiteSpace($AndroidDpi)) {
        if ($AndroidDpi -notmatch '^\d+$') {
            Stop-WithError "Invalid --dpi '$AndroidDpi' (expected integer)."
        }
        $dpi = $AndroidDpi
    }

    if (-not $AndroidNoBuild) {
        if ([string]::IsNullOrWhiteSpace($env:AMUSEIC_ANDROID_ABIS)) {
            $deviceAbi = ((& $adbBin -s $serial shell getprop ro.product.cpu.abi 2>$null) | Out-String).Trim()
            if ($deviceAbi -in @("arm64-v8a", "armeabi-v7a", "x86_64")) {
                $env:AMUSEIC_ANDROID_ABIS = $deviceAbi
                Write-Info "Detected device ABI ($serial): $deviceAbi"
            }
        }
        if ($AndroidApkOnly) {
            Invoke-AndroidApk
        } else {
            Invoke-Android
        }
    }

    $apkPath = Get-AndroidApkPath
    if (-not (Test-Path -LiteralPath $apkPath -PathType Leaf)) {
        Stop-WithError "APK not found at $apkPath. Re-run without --no-build."
    }

    Write-Info "Installing $apkPath on $serial..."
    & $adbBin -s $serial install -r $apkPath
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $pkg = "com.amuseic.app"
    $activity = "$pkg/.MainActivity"
    $displaySpec = "$size/$dpi"

    $scrcpyCmd = Get-Command scrcpy -ErrorAction SilentlyContinue
    if (-not $scrcpyCmd) {
        Write-Warn "scrcpy not found; launching directly on $serial (install via winget/scoop/choco)."
        & $adbBin -s $serial shell am start -W -n $activity --es amuseic_ui_mode $AndroidLayout
        return
    }
    $scrcpyBin = $scrcpyCmd.Source

    $scrcpyProc = $null
    $overrideWm = $false

    try {
        if ($AndroidMirror) {
            if (-not [string]::IsNullOrWhiteSpace($AndroidSize) -or -not [string]::IsNullOrWhiteSpace($AndroidDpi) -or $AndroidLayoutSet) {
                $overrideWm = $true
                Write-Info "Applying temporary display override on ${serial}: $displaySpec"
                & $adbBin -s $serial shell wm size $size
                & $adbBin -s $serial shell wm density $dpi
            }
            Write-Info "Launching AMuseic ($AndroidLayout) and mirroring $serial..."
            & $adbBin -s $serial shell am start -W -n $activity --es amuseic_ui_mode $AndroidLayout
            $scrcpyArgs = @("-s", $serial, "--window-title", "AMuseic ($AndroidLayout)") + $ExtraArgs
            $scrcpyProc = Start-Process -FilePath $scrcpyBin -ArgumentList $scrcpyArgs -NoNewWindow -PassThru
            while (-not $scrcpyProc.HasExited) {
                Start-Sleep -Milliseconds 200
            }
            return
        }

        if ($AndroidLayout -eq "tv") {
            $beforeIds = Get-AndroidDisplayIds -AdbBin $adbBin -Serial $serial
            Write-Info "Starting scrcpy virtual display ($displaySpec) for TV layout on $serial..."
            $scrcpyArgs = @("-s", $serial, "--new-display=$displaySpec", "--window-title", "AMuseic (tv $displaySpec)") + $ExtraArgs
            $scrcpyProc = Start-Process -FilePath $scrcpyBin -ArgumentList $scrcpyArgs -NoNewWindow -PassThru

            $newId = $null
            for ($attempt = 0; $attempt -lt 40; $attempt++) {
                if ($scrcpyProc.HasExited) {
                    if ($scrcpyProc.ExitCode -ne 0) {
                        Stop-WithError "scrcpy exited before virtual display started (requires scrcpy 3.0+, or use --mirror)."
                    }
                    return
                }
                $afterIds = Get-AndroidDisplayIds -AdbBin $adbBin -Serial $serial
                foreach ($id in $afterIds) {
                    if (-not $beforeIds.Contains($id)) {
                        $newId = $id
                    }
                }
                if ($newId) { break }
                Start-Sleep -Milliseconds 250
            }

            if ($newId) {
                Write-Info "Launching AMuseic on virtual display #$newId (amuseic_ui_mode=tv)..."
                & $adbBin -s $serial shell am start -W --display $newId -n $activity --es amuseic_ui_mode tv
            } else {
                Write-Warn "Could not detect virtual display ID; launching AMuseic on default display (amuseic_ui_mode=tv)."
                & $adbBin -s $serial shell am start -W -n $activity --es amuseic_ui_mode tv
            }

            while (-not $scrcpyProc.HasExited) {
                Start-Sleep -Milliseconds 200
            }
            return
        }

        Write-Info "Launching AMuseic on scrcpy virtual display ($AndroidLayout $displaySpec) on $serial..."
        $scrcpyArgs = @("-s", $serial, "--new-display=$displaySpec", "--start-app=$pkg", "--window-title", "AMuseic ($AndroidLayout $displaySpec)") + $ExtraArgs
        $scrcpyProc = Start-Process -FilePath $scrcpyBin -ArgumentList $scrcpyArgs -NoNewWindow -PassThru
        while (-not $scrcpyProc.HasExited) {
            Start-Sleep -Milliseconds 200
        }
    } finally {
        if ($scrcpyProc -and -not $scrcpyProc.HasExited) {
            try {
                $scrcpyProc.Kill()
                [void]$scrcpyProc.WaitForExit(3000)
            } catch {
                # Process may already have exited.
            }
        }
        Write-Info "Stopping $pkg on $serial..."
        & $adbBin -s $serial shell am force-stop $pkg 2>$null | Out-Null
        if ($overrideWm) {
            & $adbBin -s $serial shell wm size reset 2>$null | Out-Null
            & $adbBin -s $serial shell wm density reset 2>$null | Out-Null
        }
    }
}

function Invoke-Run {
    switch ($RunTarget) {
        "android" {
            Invoke-RunAndroid
            return
        }
        "desktop" { }
        default {
            Stop-WithError "Unsupported --target '$RunTarget' (expected desktop or android)."
        }
    }

    Require-Rust
    Require-Qt
    $helperArgs = @("build")
    $runArgs = @("run")
    if ($Profile -eq "release" -or $Profile -eq "benchmark") {
        $helperArgs += "--release"
        $runArgs += "--release"
    }
    $helperArgs += @("-p", "amuseic-auth-helper")
    $runArgs += @("-p", "amuseic-app", "--")
    $runArgs += $ExtraArgs

    Write-Info "Building auth helper and running AMuseic ($Profile, QMAKE=$($env:QMAKE))..."
    & cargo @helperArgs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    & cargo @runArgs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

function Invoke-Bundle {
    Require-Rust
    Require-Qt
    Write-Info "Running scripts\bundle-windows.ps1 ($Profile)..."
    & (Join-Path $RootDir "scripts\bundle-windows.ps1") -Profile $Profile
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

switch ($Cmd) {
    "doctor"         { Invoke-Doctor }
    "test"           { Invoke-Test }
    "check"          { Invoke-Check }
    "build"          { Invoke-Build }
    "run"            { Invoke-Run }
    "bundle"         { Invoke-Bundle }
    "android"        { Invoke-Android }
    "android-rust"   { Invoke-AndroidRust }
    "android-assets" { Invoke-AndroidAssets }
    "android-apk"    { Invoke-AndroidApk }
}
