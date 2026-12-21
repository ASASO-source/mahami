#!/usr/bin/env bash
# اختبارات JVM للمنطق النقي: يجمّع كود التطبيق + tests/ مقابل android.jar
# (للتجميع فقط) ثم يشغّل كل صنف *Test له main على JVM عادية.
# المتطلبات مثل build.sh: JDK 17+ و Android SDK (ANDROID_SDK_ROOT/ANDROID_HOME).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
BUILD="$ROOT/build/test-classes"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
PLATFORM="${ANDROID_PLATFORM:-android-36}"
if [ -z "$SDK" ] || [ ! -f "$SDK/platforms/$PLATFORM/android.jar" ]; then
  echo "عيّن ANDROID_SDK_ROOT لمجلد SDK فيه platforms/$PLATFORM/android.jar" >&2; exit 1
fi
ANDROID_JAR="$SDK/platforms/$PLATFORM/android.jar"
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; JAVAC="$JAVA_HOME/bin/javac"; JAVA="$JAVA_HOME/bin/java";
else JAVAC="$(command -v javac)"; JAVA="$(command -v java)"; fi

rm -rf "$BUILD"; mkdir -p "$BUILD"
find "$ROOT/app/src" "$ROOT/tests" -name '*.java' | sort > "$ROOT/build/test-sources.txt"
# R.java المولّدة من build.sh (بعض الأصناف تشير إليها): ولّدها إن غابت
if [ ! -d "$ROOT/build/gen" ] || [ -z "$(find "$ROOT/build/gen" -name '*.java' -print -quit)" ]; then
  "$ROOT/build.sh" --unsigned >/dev/null
fi
find "$ROOT/build/gen" -name '*.java' >> "$ROOT/build/test-sources.txt"
"$JAVAC" -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" -cp "$ANDROID_JAR" \
  -d "$BUILD" @"$ROOT/build/test-sources.txt"

fail=0
for t in $(cd "$ROOT/tests" && ls *Test.java | sed 's/\.java$//' | sort); do
  echo "== $t"
  "$JAVA" -cp "$BUILD:$ANDROID_JAR" "$t" || fail=1
done
[ "$fail" = "0" ] && echo "كل الاختبارات ناجحة." || { echo "فشل بعض الاختبارات." >&2; exit 1; }
