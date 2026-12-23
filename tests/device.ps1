# Bingo R.S. | SPDX-License-Identifier: MIT
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot/..
. ./tools.ps1
$z="lib/zxing-core-3.5.4.jar"
$app=(Get-Content build/latest.txt).Trim()
$dir="build/probe"+[guid]::NewGuid().ToString("N").Substring(0,8)
New-Item -ItemType Directory "$dir/dex" | Out-Null
aapt2 link -I $api --manifest tests/AndroidManifest.xml -o "$dir/test.apk"
if($LASTEXITCODE){throw 'manifest'}
javac -encoding UTF-8 --release 11 -cp "$api;$app/classes;$z" -d "$dir/classes" tests/Probe.java tests/ExchangeTest.java
if($LASTEXITCODE){throw 'javac'}
jar cf "$dir/t.jar" -C "$dir/classes" .
java -cp "$b/lib/d8.jar" com.android.tools.r8.D8 --min-api 30 --lib $api --classpath $app/app.jar --output "$dir/dex" "$dir/t.jar"
if($LASTEXITCODE){throw 'dex'}
jar uf "$dir/test.apk" -C "$dir/dex" classes.dex
zipalign 4 "$dir/test.apk" "$dir/t.apk"
java -jar "$b/lib/apksigner.jar" sign --ks keys/rs.p12 --ks-pass file:keys/rs.pass --v4-signing-enabled false --out build/probe.apk "$dir/t.apk"
if($LASTEXITCODE){throw 'sign'}
java -jar "$b/lib/apksigner.jar" verify build/probe.apk
