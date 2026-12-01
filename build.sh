#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to a Google Android SDK with platform 35 and build-tools 35.0.0}"
B="${ANDROID_BUILD_TOOLS:-$ANDROID_SDK_ROOT/build-tools/35.0.0}"
J="$ANDROID_SDK_ROOT/platforms/android-35/android.jar"
OUT=build
mkdir -p "$OUT"; rm -rf "$OUT/classes" "$OUT/dex"; mkdir -p "$OUT/classes" "$OUT/dex"
"$B/aapt2" compile --dir res -o "$OUT/res.zip"
"$B/aapt2" link -I "$J" --manifest AndroidManifest.xml -A assets --java "$OUT" -o "$OUT/resources.apk" "$OUT/res.zip"
javac --release 8 -classpath "$J" -d "$OUT/classes" $(find src "$OUT/io" -name '*.java' -type f)
"$B/d8" --min-api 26 --lib "$J" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class' -type f)
rm -f "$OUT/unsigned.apk" "$OUT/aligned.apk"
cp "$OUT/resources.apk" "$OUT/unsigned.apk"
jar --update --file "$OUT/unsigned.apk" --no-compress -C "$OUT/dex" classes.dex
"$B/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KEYSTORE=${TAGHAVEN_KEYSTORE:-"$OUT/local-signing.p12"}
if [ ! -f "$KEYSTORE" ]; then
 keytool -genkeypair -storetype PKCS12 -keystore "$KEYSTORE" -storepass "${TAGHAVEN_STOREPASS:-android}" -alias taghaven -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Taghaven Sideload, O=Taghaven' >/dev/null 2>&1
fi
if [ -z "${TAGHAVEN_STOREPASS:-}" ]; then export TAGHAVEN_STOREPASS=android; fi
"$B/apksigner" sign --ks "$KEYSTORE" --ks-pass env:TAGHAVEN_STOREPASS --ks-key-alias taghaven --out "$OUT/Taghaven-0.1.0.apk" "$OUT/aligned.apk"
"$B/apksigner" verify --print-certs "$OUT/Taghaven-0.1.0.apk"
