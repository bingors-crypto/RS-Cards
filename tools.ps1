# Bingo R.S. | SPDX-License-Identifier: MIT
$ErrorActionPreference = 'Stop'
if (!$env:JAVA_HOME -or !$env:ANDROID_HOME) {
    throw 'Set JAVA_HOME and ANDROID_HOME before building.'
}
$b = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0'
$api = Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'
if ($env:RS_BUILD_TOOLS) { $b = $env:RS_BUILD_TOOLS }
if ($env:RS_ANDROID_JAR) { $api = $env:RS_ANDROID_JAR }
if (!(Test-Path $api) -or !(Test-Path "$b/lib/d8.jar")) { throw 'Android SDK 36 required' }
$env:Path = "$env:JAVA_HOME/bin;$b;$env:Path"
