# Build universal non-root TvCleaner.apk & MytvLiveUpdater.apk on Windows (requires JDK 17+ & Android SDK build-tools)
param(
    [string]$JdkBin = '',
    [string]$BuildToolsDir = '',
    [string]$AndroidJar = '',
    [string]$OutDir = ''
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($OutDir)) {
    $OutDir = Join-Path (Split-Path -Parent $root) 'apks'
}
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

if ([string]::IsNullOrWhiteSpace($JdkBin)) {
    $javac = Get-Command javac -ErrorAction SilentlyContinue
    if ($javac) {
        $JdkBin = Split-Path -Parent $javac.Source
    } elseif ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
        $JdkBin = Join-Path $env:JAVA_HOME 'bin'
    } else {
        throw 'javac not found. Pass -JdkBin or set JAVA_HOME.'
    }
}

$sdkRoot = if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { $env:ANDROID_HOME }
if ([string]::IsNullOrWhiteSpace($BuildToolsDir)) {
    if (-not $sdkRoot) { throw 'Pass -BuildToolsDir and -AndroidJar, or set ANDROID_SDK_ROOT.' }
    $BuildToolsDir = (Get-ChildItem "$sdkRoot\build-tools" -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName
}
if ([string]::IsNullOrWhiteSpace($AndroidJar)) {
    if (-not $sdkRoot) { throw 'Pass -AndroidJar or set ANDROID_SDK_ROOT.' }
    $AndroidJar = (Get-ChildItem "$sdkRoot\platforms" -Recurse -Filter 'android.jar' | Sort-Object FullName -Descending | Select-Object -First 1).FullName
}

$ks = Join-Path $root '.local_tvoptimizer.jks'
$alias = 'tvoptimizer'
$pass = 'tvoptimizer2026'
if (-not (Test-Path $ks)) {
    & "$JdkBin\keytool.exe" -genkeypair -noprompt -keystore $ks -alias $alias `
        -keyalg RSA -keysize 2048 -validity 10000 -storepass $pass -keypass $pass `
        -dname 'CN=TVOptimizer, O=OpenSource, C=CN'
}

function Build-Apk {
    param([string]$AppFolder, [string]$ApkName)
    $appDir = Join-Path $root $AppFolder
    $build = Join-Path $root ".build\$AppFolder"
    if (Test-Path $build) { Remove-Item -Recurse -Force $build }
    New-Item -ItemType Directory -Force -Path "$build\gen", "$build\classes", "$build\dex" | Out-Null

    Write-Host "=== Building $ApkName ===" -ForegroundColor Cyan
    & "$BuildToolsDir\aapt2.exe" compile --dir "$appDir\res" -o "$build\res_compiled.zip"
    if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed for $AppFolder" }

    & "$BuildToolsDir\aapt2.exe" link -I $AndroidJar --manifest "$appDir\AndroidManifest.xml" `
        --java "$build\gen" -o "$build\unsigned.apk" "$build\res_compiled.zip"
    if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed for $AppFolder" }

    $javaFiles = @(Get-ChildItem "$appDir\src", "$build\gen" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
    & "$JdkBin\javac.exe" -encoding UTF-8 --release 8 -cp $AndroidJar -d "$build\classes" $javaFiles
    if ($LASTEXITCODE -ne 0) { throw "javac failed for $AppFolder" }

    $classFiles = @(Get-ChildItem "$build\classes" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName)
    & "$JdkBin\java.exe" -cp "$BuildToolsDir\lib\d8.jar" com.android.tools.r8.D8 `
        --min-api 21 --lib $AndroidJar --output "$build\dex" $classFiles
    if ($LASTEXITCODE -ne 0) { throw "d8 failed for $AppFolder" }

    Copy-Item "$build\unsigned.apk" "$build\with_dex.apk" -Force
    Push-Location "$build\dex"
    & "$JdkBin\jar.exe" -uf "$build\with_dex.apk" 'classes.dex'
    Pop-Location
    if ($LASTEXITCODE -ne 0) { throw "jar add dex failed for $AppFolder" }

    & "$BuildToolsDir\zipalign.exe" -f -p 4 "$build\with_dex.apk" "$build\aligned.apk"
    if ($LASTEXITCODE -ne 0) { throw "zipalign failed for $AppFolder" }

    $outApk = Join-Path $OutDir $ApkName
    & "$JdkBin\java.exe" -jar "$BuildToolsDir\lib\apksigner.jar" sign `
        --ks $ks --ks-key-alias $alias --ks-pass "pass:$pass" --key-pass "pass:$pass" `
        --out $outApk "$build\aligned.apk"
    if ($LASTEXITCODE -ne 0) { throw "apksigner failed for $AppFolder" }

    & "$JdkBin\java.exe" -jar "$BuildToolsDir\lib\apksigner.jar" verify $outApk
    if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed for $AppFolder" }

    Write-Host "BUILT_OK: $outApk" -ForegroundColor Green
}

try {
    Build-Apk -AppFolder 'tv-cleaner' -ApkName 'TvCleaner.apk'
    Build-Apk -AppFolder 'mytv-live-updater' -ApkName 'MytvLiveUpdater.apk'
} finally {
    $bRoot = Join-Path $root '.build'
    if (Test-Path $bRoot) { Remove-Item -Recurse -Force $bRoot }
}
