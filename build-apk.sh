#!/usr/bin/env bash
# Builds a signed debug APK without Gradle, using the Debian/Ubuntu Android tools:
#   sudo apt-get install android-sdk-platform-23 aapt dalvik-exchange zipalign apksigner
# Output: build/poker-cards-debug.apk
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
SRC=app/src/main
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes"

# Package, version and SDK levels live in app/build.gradle for Gradle builds;
# inject them into a copy of the manifest for this Gradle-free build.
MANIFEST="$OUT/AndroidManifest.xml"
sed -e 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="de.hakenadu.pokercards" android:versionCode="1" android:versionName="1.0">\n    <uses-sdk android:minSdkVersion="21" android:targetSdkVersion="34" />#' \
    "$SRC/AndroidManifest.xml" > "$MANIFEST"

aapt package -f -m -J "$OUT/gen" -M "$MANIFEST" -S "$SRC/res" -I "$ANDROID_JAR"
javac --release 8 -nowarn -classpath "$ANDROID_JAR" -d "$OUT/classes" \
    $(find "$SRC/java" "$OUT/gen" -name '*.java')
dalvik-exchange --dex --output="$OUT/classes.dex" "$OUT/classes"
ASSETS=()
[ -d "$SRC/assets" ] && ASSETS=(-A "$SRC/assets")
aapt package -f -M "$MANIFEST" -S "$SRC/res" "${ASSETS[@]}" -I "$ANDROID_JAR" -F "$OUT/unsigned.apk"
(cd "$OUT" && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE=${KEYSTORE:-$HOME/.android/debug.keystore}
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey --out "$OUT/poker-cards-debug.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/poker-cards-debug.apk"
echo "APK: $OUT/poker-cards-debug.apk"
