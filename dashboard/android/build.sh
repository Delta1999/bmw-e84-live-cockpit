#!/usr/bin/env bash
# Compila dash.apk (no lo instala). Los assets se copian del prototipo: una sola fuente de verdad.
set -euo pipefail
cd "$(dirname "$0")"
BT=~/Android/Sdk/build-tools/36.0.0; JAR=~/Android/Sdk/platforms/android-36/android.jar
rm -rf out assets && mkdir -p out/cls assets
cp ../web/index.html assets/index.html
javac --release 11 -cp "$JAR" -d out/cls src/miracle/dash/*.java 2>&1 | grep -v '^warning\|^Note' || true
"$BT/d8" --min-api 28 --lib "$JAR" --output out $(find out/cls -name '*.class')
"$BT/aapt2" link -o out/base.apk --manifest AndroidManifest.xml -I "$JAR" -A assets --min-sdk-version 28 --target-sdk-version 28
cp out/base.apk out/unsigned.apk && (cd out && zip -q -j unsigned.apk classes.dex)
[ -f debug.jks ] || keytool -genkeypair -keystore debug.jks -storepass android -keypass android -alias k -keyalg RSA -keysize 2048 -validity 3650 -dname "CN=dash" >/dev/null 2>&1
"$BT/zipalign" -f 4 out/unsigned.apk out/aligned.apk
"$BT/apksigner" sign --ks debug.jks --ks-pass pass:android --out dash.apk out/aligned.apk
"$BT/apksigner" verify dash.apk && ls -l dash.apk
