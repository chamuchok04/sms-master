#!/bin/bash
# SMS Master build script (framework-only Android app, no Android Gradle Plugin).
# Needs: JDK 17+, Gradle 8.x, aapt, dalvik-exchange (dx), zipalign, apksigner,
# an android.jar with API 36 classes (ANDROID_JAR) and an API 34 resources.arsc for aapt (AAPT_JAR).
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR=${ANDROID_JAR:-$(sed -n 's/^androidJar=//p' gradle.properties)}
# aapt v1 can't read the API 36 resource table, so resources link against the API 34 one (same attribute ids).
AAPT_JAR=${AAPT_JAR:-$(sed -n 's/^aaptJar=//p' gradle.properties)}
KEYSTORE=${KEYSTORE:-/mnt/project-files/sms-master/keys/sms-master-test.keystore}
OUT=build/apk
# Play Console package name. Code and R stay in in.acmpro.smsmaster; aapt renames the app id at packaging.
APP_ID=${APP_ID:-in.acmpro.labs.smsmaster}
VERSION_NAME=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' app/AndroidManifest.xml)
rm -rf build/gen build/apk build/dex && mkdir -p build/gen $OUT build/dex

echo "== resources"
aapt package -f -m -J build/gen -M app/AndroidManifest.xml -S app/res -I "$AAPT_JAR" --min-sdk-version 26 --target-sdk-version 36

echo "== compile + unit tests"
gradle -q --no-daemon --max-workers=1 jar copyRuntime test

echo "== dex"
rm -rf build/stdlib && mkdir build/stdlib
for j in build/runtime-libs/*.jar; do (cd build/stdlib && unzip -qo "../../$j" -x 'META-INF/*'); done
(cd build/stdlib && zip -qr ../stdlib-clean.jar .)
python3 -I tools/check_indy.py build/libs/sms-master.jar
dalvik-exchange --dex --min-sdk-version=26 --output=build/dex/classes.dex build/libs/sms-master.jar build/stdlib-clean.jar

echo "== package"
aapt package -f -M app/AndroidManifest.xml -S app/res -I "$AAPT_JAR" --min-sdk-version 26 --target-sdk-version 36 --rename-manifest-package "$APP_ID" -F build/apk/unsigned.apk
(cd build/dex && aapt add -f ../apk/unsigned.apk classes.dex >/dev/null)
zipalign -f -p 4 build/apk/unsigned.apk build/apk/aligned.apk

echo "== sign"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias smsm \
    -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=SMS Master Test, O=ACMPro, C=IN" >/dev/null
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android --ks-key-alias smsm \
  --min-sdk-version 26 --out "$OUT/SMS-Master-$VERSION_NAME.apk" build/apk/aligned.apk
apksigner verify --min-sdk-version 26 "$OUT/SMS-Master-$VERSION_NAME.apk"
rm -f build/apk/unsigned.apk build/apk/aligned.apk
ls -la $OUT
