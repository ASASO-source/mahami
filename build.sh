#!/usr/bin/env bash
# بناء «مهامي» (Mahami) يدوياً دون Gradle: aapt2 + javac + d8 + zipalign + apksigner
#
# المتطلبات: JDK 17+ (JAVA_HOME أو javac في PATH) و Android SDK فيه
# platforms;android-36 و build-tools;36.0.0 (ANDROID_SDK_ROOT أو ANDROID_HOME).
#
# الاستخدام:
#   ./build.sh              بناء + توقيع بمفتاح debug مؤقت محلي (يُولَّد عند الحاجة
#                           داخل build/ ولا يُحفظ في المستودع) -> build/mahami-debug.apk
#   ./build.sh --unsigned   بناء APK غير موقّع فقط -> build/mahami-unsigned.apk
#                           (لـ F-Droid/إعادة الإنتاج: التوقيع يتم خارجياً)
#   KEYSTORE=... KEYSTORE_PASS=... KEY_ALIAS=... KEY_PASS=... ./build.sh
#                           توقيع إصدار بمفتاحك الخاص (لا تضعه داخل المستودع أبداً)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
BUILD="$ROOT/build"
UNSIGNED=0
[ "${1:-}" = "--unsigned" ] && UNSIGNED=1

# --- JDK ---
if [ -n "${JAVA_HOME:-}" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"  # أدوات SDK (d8/apksigner) تستدعي java من PATH
  JAVAC="$JAVA_HOME/bin/javac"; KEYTOOL="$JAVA_HOME/bin/keytool"
else
  JAVAC="$(command -v javac || true)"; KEYTOOL="$(command -v keytool || true)"
fi
# --- Android SDK ---
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-36.0.0}"
PLATFORM="${ANDROID_PLATFORM:-android-36}"
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  echo "عيّن ANDROID_SDK_ROOT (أو ANDROID_HOME) لمجلد Android SDK." >&2; exit 1
fi
BUILD_TOOLS="$SDK/build-tools/$BUILD_TOOLS_VERSION"
ANDROID_JAR="$SDK/platforms/$PLATFORM/android.jar"
for f in "$JAVAC" "$BUILD_TOOLS/aapt2" "$BUILD_TOOLS/d8" \
         "$BUILD_TOOLS/zipalign" "$BUILD_TOOLS/apksigner" "$ANDROID_JAR"; do
  if [ -z "$f" ] || [ ! -e "$f" ]; then
    echo "مفقود: ${f:-javac}" >&2
    echo "ثبّت JDK 17 و Android SDK (platform 36 + build-tools 36) وعرّف JAVA_HOME و ANDROID_SDK_ROOT." >&2
    exit 1
  fi
done

# الإصدار من المانيفست (مصدر الحقيقة الوحيد)
VERSION_CODE="$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' "$APP/AndroidManifest.xml" | head -1)"
VERSION_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$APP/AndroidManifest.xml" | head -1)"
: "${VERSION_CODE:=1}" "${VERSION_NAME:=1.0}"
echo "الإصدار: $VERSION_NAME (versionCode $VERSION_CODE)"

rm -rf "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "1) تجميع الموارد"
"$BUILD_TOOLS/aapt2" compile --dir "$APP/res" -o "$BUILD/res.zip"

echo "2) ربط الموارد والمانيفست"
"$BUILD_TOOLS/aapt2" link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  -A "$APP/assets" \
  --min-sdk-version 26 \
  --target-sdk-version 36 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  "$BUILD/res.zip"

echo "3) تجميع كود Java"
find "$APP/src" "$BUILD/gen" -name '*.java' | sort > "$BUILD/sources.txt"
"$JAVAC" -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "4) تحويل إلى DEX"
# shellcheck disable=SC2046
"$BUILD_TOOLS/d8" --min-api 26 --lib "$ANDROID_JAR" \
  --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class' | sort)

echo "5) حزم APK ومحاذاته"
cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
# طابع زمني ثابت لملف dex حتى يكون البناء قابلاً لإعادة الإنتاج (F-Droid):
# بدونه يختلف APK في كل بناء رغم تطابق المحتوى.
TZ=UTC touch -t 198001010000 "$BUILD/dex/classes.dex"
if command -v zip >/dev/null 2>&1; then
  (cd "$BUILD/dex" && TZ=UTC zip -q -X "$BUILD/unsigned.apk" classes.dex)
else
  python3 - "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex" <<'PY'
import sys, zipfile
info = zipfile.ZipInfo("classes.dex", date_time=(1980, 1, 1, 0, 0, 0))
info.compress_type = zipfile.ZIP_DEFLATED
info.external_attr = 0o644 << 16
with zipfile.ZipFile(sys.argv[1], "a", zipfile.ZIP_DEFLATED) as z:
    z.writestr(info, open(sys.argv[2], "rb").read())
PY
fi
"$BUILD_TOOLS/zipalign" -f -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
cp "$BUILD/aligned.apk" "$BUILD/mahami-unsigned.apk"

if [ "$UNSIGNED" = "1" ]; then
  echo "تم (غير موقّع): $BUILD/mahami-unsigned.apk"
  echo "ملاحظة: APK غير الموقّع لا يُثبَّت؛ وقّعه بمفتاحك أو شغّل ./build.sh لتوقيع debug مؤقت."
  exit 0
fi

echo "6) التوقيع"
if [ -n "${KEYSTORE:-}" ]; then
  OUT_APK="$BUILD/mahami-release.apk"
  "$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" --ks-pass "pass:${KEYSTORE_PASS:?عيّن KEYSTORE_PASS}" \
    --ks-key-alias "${KEY_ALIAS:?عيّن KEY_ALIAS}" \
    --key-pass "pass:${KEY_PASS:-$KEYSTORE_PASS}" \
    --min-sdk-version 21 --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --out "$OUT_APK" "$BUILD/aligned.apk"
else
  # مفتاح debug مؤقت محلي داخل build/ (مستبعد من Git) — للتجربة فقط، لا للنشر.
  OUT_APK="$BUILD/mahami-debug.apk"
  DEBUG_KS="$BUILD/debug.keystore"
  if [ ! -f "$DEBUG_KS" ]; then
    "$KEYTOOL" -genkeypair -v \
      -keystore "$DEBUG_KS" -storepass android -keypass android \
      -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
      -dname "CN=Mahami Debug, O=Mahami, C=US" >/dev/null
  fi
  "$BUILD_TOOLS/apksigner" sign \
    --ks "$DEBUG_KS" --ks-pass pass:android --key-pass pass:android \
    --min-sdk-version 21 --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --out "$OUT_APK" "$BUILD/aligned.apk"
fi
rm -f "$OUT_APK.idsig"

echo "7) التحقق"
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT_APK"
"$BUILD_TOOLS/aapt2" dump badging "$OUT_APK" | head -5
ls -lh "$OUT_APK"
echo "تم: $OUT_APK"
