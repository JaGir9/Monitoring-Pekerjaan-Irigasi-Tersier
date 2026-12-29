#!/usr/bin/env bash
# Monitoring Pekerjaan Irigasi Tersier — build manual tanpa Gradle:
#   aapt2 -> javac -> d8 -> zipalign -> apksigner
# Prasyarat: JDK 17+ dan Android SDK platform 35 + build-tools 35.0.0.
# Default toolchain di ~/workspace/.tools (bisa dioverride JAVA_HOME/ANDROID_HOME).
# Tanda tangan: debug.keystore lokal proyek ini, dipakai ulang tiap build
# agar APK baru bisa update tanpa uninstall. Jangan dibagikan/di-commit.
set -euo pipefail
cd "$(dirname "$0")"

VERSION_CODE=29
VERSION_NAME=3.8

export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/.tools/jdk}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/workspace/.tools/android-sdk}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$ANDROID_HOME/build-tools/35.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$ANDROID_JAR" "$JAVA_HOME/bin/javac"; do
  [ -e "$f" ] || { echo "Tidak ditemukan: $f" >&2; exit 1; }
done

OUT="${1:-$HOME/workspace/your_files/Monitoring-Pekerjaan-Irigasi-Tersier.apk}"
BUILD=build
rm -rf "$BUILD"
mkdir -p "$BUILD/compiled" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/test-classes" "$(dirname "$OUT")"

echo "== tes logika JVM =="
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$BUILD/test-classes" \
  src/id/nexcore/stripmap/Logic.java \
  src/id/nexcore/stripmap/Model.java \
  src/id/nexcore/stripmap/Workspace.java \
  src/id/nexcore/stripmap/XlsxExport.java \
  src/id/nexcore/stripmap/ExportPlan.java \
  src/id/nexcore/stripmap/Volume.java \
  test/id/nexcore/stripmap/LogicTest.java
"$JAVA_HOME/bin/java" -cp "$BUILD/test-classes" id.nexcore.stripmap.LogicTest

echo "== aapt2 compile resources =="
"$BT/aapt2" compile --dir res -o "$BUILD/compiled/resources.zip"

echo "== aapt2 link =="
"$BT/aapt2" link -o "$BUILD/app-unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 24 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --java "$BUILD/gen" \
  "$BUILD/compiled/resources.zip"

echo "== javac =="
find src "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 17 -target 17 \
  -classpath "$ANDROID_JAR" -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "== d8 =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class')

echo "== masukkan classes.dex ke APK =="
cp "$BUILD/app-unsigned.apk" "$BUILD/app-with-dex.apk"
"$JAVA_HOME/bin/jar" uf "$BUILD/app-with-dex.apk" -C "$BUILD/dex" classes.dex

echo "== zipalign =="
"$BT/zipalign" -f -p 4 "$BUILD/app-with-dex.apk" "$BUILD/app-aligned.apk"

echo "== keystore debug lokal =="
KS=debug.keystore
if [ ! -f "$KS" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Monitoring Pekerjaan Irigasi Tersier,C=ID" >/dev/null 2>&1
  echo "debug.keystore baru dibuat (lokal, jangan dibagikan/di-commit)."
fi

echo "== apksigner sign (debug) =="
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" "$BUILD/app-aligned.apk"

echo "== verifikasi =="
"$BT/apksigner" verify --verbose "$OUT" > "$BUILD/verify.txt"
head -5 "$BUILD/verify.txt"
"$BT/aapt2" dump badging "$OUT" > "$BUILD/badging.txt"
head -8 "$BUILD/badging.txt"
grep -i "uses-permission" "$BUILD/badging.txt" || echo "uses-permission: (tidak ada)"
ls -lh "$OUT"
sha256sum "$OUT"
echo "Selesai: $OUT"
