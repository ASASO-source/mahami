#!/bin/bash
# اختبارات حماية البيانات 6.13-beta: ترحيل قاعدة بيانات حقيقي
# (SQLite) + نسخة احتياطية/مكررات/قائمة جهاز على JVM + انحدار
# DataIntegrityTest وV4BackupTest القائمين. لا يبني APK.
set -euo pipefail
cd "$(dirname "$0")/.."

python3 tests/db_migration_test.py

JAR=toolchain/android-sdk/platforms/android-36/android.jar
OUT="$(mktemp -d /tmp/mahami-v613-test.XXXXXX)"
trap 'rm -rf "$OUT"' EXIT
toolchain/jdk/bin/javac -encoding UTF-8 -cp "$JAR" -d "$OUT" \
  $(find app/src build/gen -name '*.java') \
  tests/V613DataProtectionTest.java \
  tests/DataIntegrityTest.java \
  tests/V4BackupTest.java
for t in V613DataProtectionTest DataIntegrityTest V4BackupTest; do
  toolchain/jdk/bin/java -Dfile.encoding=UTF-8 -cp "$OUT:$JAR" "$t"
done
echo "run-v613-data-protection: OK"
