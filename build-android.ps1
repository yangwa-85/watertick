$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$env:JAVA_HOME = Join-Path $root '.tools/jdk-17'
$env:ANDROID_HOME = Join-Path $root '.tools/android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $root '.tools/gradle-home'
& (Join-Path $root 'gradlew.bat') :composeApp:assembleDebug
