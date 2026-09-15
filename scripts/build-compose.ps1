param(
    [string]$AndroidSdk = "$env:LOCALAPPDATA\Android\Sdk",
    [string]$JavaHome = 'C:\Program Files\Java\jdk-17',
    [string]$GradleHome = '',
    [switch]$DownloadGradle
)
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$toolsDirectory = Join-Path $project 'build\tools'
$version = '8.11.1'
if (!$GradleHome) { $GradleHome = Join-Path $toolsDirectory "gradle-$version" }
$gradle = Join-Path $GradleHome 'bin\gradle.bat'
if (!(Test-Path -LiteralPath $gradle)) {
    if (!$DownloadGradle) { throw 'Gradle 8.11.1 is needed. Pass -GradleHome with its folder, or run this script with -DownloadGradle to download it from Gradle.org.' }
    New-Item -ItemType Directory -Force -Path $toolsDirectory | Out-Null
    $archive = Join-Path $toolsDirectory "gradle-$version-bin.zip"
    $url = "https://services.gradle.org/distributions/gradle-$version-bin.zip"
    Invoke-WebRequest -Uri $url -OutFile $archive
    $expected = (Invoke-RestMethod -Uri "$url.sha256").ToString().Trim()
    $actual = (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash
    if ($expected -notmatch '^[a-fA-F0-9]{64}$' -or $actual -ine $expected) { throw 'Gradle download checksum did not match.' }
    Expand-Archive -LiteralPath $archive -DestinationPath $toolsDirectory -Force
}
if (!(Test-Path -LiteralPath (Join-Path $JavaHome 'bin\java.exe'))) { throw 'Set -JavaHome to a JDK 17 installation.' }
if (!(Test-Path -LiteralPath (Join-Path $AndroidSdk 'platforms\android-35\android.jar'))) {
    throw 'Install Android SDK Platform 35 and Build-Tools 35.0.0 using Android Studio > SDK Manager, then retry.'
}
$env:JAVA_HOME = $JavaHome
$env:GRADLE_USER_HOME = Join-Path $project 'build\gradle-user-home'
$sdkProperty = 'sdk.dir=' + $AndroidSdk.Replace('\', '/')
Set-Content -LiteralPath (Join-Path $project 'local.properties') -Value $sdkProperty -Encoding ASCII
& $gradle '-p' $project '--no-daemon' 'wrapper' '--gradle-version' $version '--distribution-type' 'bin'
if ($LASTEXITCODE -ne 0) { throw 'Gradle wrapper setup failed.' }
& $gradle '-p' $project '--no-daemon' 'assembleDebug' 'lintDebug'
if ($LASTEXITCODE -ne 0) { throw 'Compose build or Android lint failed.' }
Write-Output "Compose APK: $(Join-Path $project 'app\build\outputs\apk\debug\app-debug.apk')"
