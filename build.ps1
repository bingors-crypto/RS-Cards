# Bingo R.S. | SPDX-License-Identifier: MIT
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
. ./tools.ps1
$z="lib/zxing-core-3.5.4.jar"
function Check-Result {if($LASTEXITCODE){throw "Build error $LASTEXITCODE"}}
$dir="build/"+[guid]::NewGuid().ToString("N").Substring(0,8)
New-Item -ItemType Directory -Force "$dir/dex","$dir/classes","keys" | Out-Null
aapt2 compile --dir res -o "$dir/res.zip"
Check-Result
aapt2 link -I $api --manifest AndroidManifest.xml --java $dir -o "$dir/base.apk" "$dir/res.zip"
Check-Result
javac -encoding UTF-8 --release 11 -cp "$api;$z;lib/modern/classes.jar" -d "$dir/classes" "$dir/kz/rs/cards/R.java" src/Receipt.java src/LiveScan.java src/Main.java src/Core.java src/Share.java src/Sync.java src/BluetoothSync.java src/CardCrop.java
Check-Result
javac -encoding UTF-8 -cp "$dir/classes;$z" -d "$dir/tests" tests/Check.java
Check-Result
java -cp "$dir/classes;$dir/tests;$z" kz.rs.cards.Check
Check-Result
jar cf "$dir/app.jar" -C "$dir/classes" .
Check-Result
java -cp "$b/lib/d8.jar" com.android.tools.r8.D8 --min-api 30 --release --lib $api --output "$dir/dex" "$dir/app.jar" $z lib/modern/classes.jar
Check-Result
New-Item -ItemType Directory "$dir/native/lib" | Out-Null
Copy-Item lib/modern/jni/arm64-v8a "$dir/native/lib" -Recurse
jar uf "$dir/base.apk" -C "$dir/dex" classes.dex -C "$dir/native" lib -C . assets
Check-Result
$entries=jar tf "$dir/base.apk"
foreach($asset in Get-ChildItem assets -File -Recurse){
 $entry=$asset.FullName.Substring($PWD.Path.Length+1).Replace('\','/')
 if($entries -cnotcontains $entry){throw "Missing APK asset $entry"}
}
zipalign -P 16 4 "$dir/base.apk" "$dir/aligned.apk"
Check-Result
if(!(Test-Path keys/rs.p12)){
 $env:RS_STORE=[guid]::NewGuid().ToString('N')
 Set-Content keys/rs.pass $env:RS_STORE -Encoding ascii
 keytool -genkeypair -keystore keys/rs.p12 -storepass:env RS_STORE -alias rs -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=RS Cards"
 Check-Result
}
$version=([xml](Get-Content AndroidManifest.xml -Raw)).manifest.versionName
$out="RS-Cards-$version.apk"
java -jar "$b/lib/apksigner.jar" sign --ks keys/rs.p12 --ks-pass file:keys/rs.pass --v4-signing-enabled false --out $out "$dir/aligned.apk"
Check-Result
java -jar "$b/lib/apksigner.jar" verify --verbose $out
Check-Result
zipalign -c -P 16 4 $out
Check-Result
dexdump -c "$dir/dex/classes.dex"
Check-Result
aapt2 dump badging $out | Select-String 'package:|native-code|launchable|application-label|sdkVersion|permission:'
Check-Result
Get-FileHash $out | Format-List
((Get-FileHash $out).Hash.ToLowerInvariant()+"  "+$out) | Set-Content "$out.sha256" -Encoding ascii
Set-Content build/latest.txt $dir
