#!/usr/bin/env bash
# فحص نظافة النسخة المنشورة: لا أسرار، لا ملفات شخصية، لا علامة عرضية.
# الاستخدام: scripts/check-clean.sh [مجلد]  (الافتراضي: جذر المستودع)
# الاستثناءات الموثقة (قيم بروتوكول تاريخية/معرّفات نماذج رسمية/بيانات اختبار):
#   - "muse" كقيمة دور في ملف المزامنة وقيمة إعداد مزوّد (توافق خلفي)
#   - "claude" كقيمة مزوّد محادثة في قاعدة البيانات المحلية (توافق خلفي)
#   - muse-spark-* / muse-ember-* : معرّفات نماذج Meta الرسمية في API
#   - مفاتيح اختبار وهمية صريحة (FAKE/SECRET/test/012345...) وتعبيرات تنقيح
#     المفاتيح في الكود (replaceAll) — تُستبعد من أنماط الأسرار أدناه.
set -uo pipefail
ROOT="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
fail=0
note() { echo "✗ $1"; fail=1; }
GREP_EX=(--exclude-dir=.git --exclude-dir=build --exclude='check-clean.sh')

# 1) ملفات/مجلدات ممنوعة أصلاً (build/ مخرجات محلية مستبعدة بـ .gitignore)
for p in signing sync toolchain; do
  [ -e "$ROOT/$p" ] && note "موجود مجلد ممنوع: $p/"
done
found="$(find "$ROOT" -path "$ROOT/build" -prune -o \( -name '*.keystore' \
  -o -name '*.jks' -o -name '*.apk' -o -name '*.aab' -o -name '.env' \
  -o -name '.env.*' -o -name '*secret*' -o -name 'credentials*' \
  -o -name 'mahami-tasks.json' \) -print)"
[ -n "$found" ] && note "ملفات ممنوعة:
$found"

# 2) أنماط مفاتيح حقيقية الشكل (طول كافٍ)، مع استبعاد الوهمي/التنقيح.
#    نطبع ملف:سطر فقط، لا القيمة أبداً.
FAKE='FAKE|SECRET|INJECTED|012345|abcdefgh|replaceAll|Pattern\.compile|example|placeholder'
for pat in 'sk-(proj-|or-v1-)?[A-Za-z0-9_-]{20,}' 'AIza[0-9A-Za-z_-]{30,}' \
           'LLM_[A-Za-z0-9_-]{16,}' 'ghp_[A-Za-z0-9]{30,}' \
           'BEGIN [A-Z ]*PRIVATE KEY' 'xox[baprs]-[A-Za-z0-9-]{10,}' \
           'AKIA[0-9A-Z]{16}'; do
  hits="$(grep -rnE "${GREP_EX[@]}" "$pat" "$ROOT" 2>/dev/null \
          | grep -vE "$FAKE" | cut -d: -f1,2 | sort -u || true)"
  [ -n "$hits" ] && note "نمط سرّي ($pat) في:
$hits"
done

# 3) معرّفات طويلة مشبوهة بشكل معرّف ملف Drive (28+ حرفاً، أرقام وحروف
#    كبيرة وصغيرة معاً) — تحذير للمراجعة اليدوية، ملف:سطر فقط دون القيمة.
susp="$(grep -rnP "${GREP_EX[@]}" --exclude='*.png' --exclude='*.ttf' \
        --exclude='LICENSE' --exclude='OFL.txt' \
        '(?=[A-Za-z0-9_-]*[0-9])(?=[A-Za-z0-9_-]*[a-z])(?=[A-Za-z0-9_-]*[A-Z])[A-Za-z0-9_-]{28,}' \
        "$ROOT" 2>/dev/null \
        | grep -vE 'muse-(spark|ember)|apache\.org|schemas\.android\.com|www\.w3\.org|keepachangelog|semver\.org|android-actions|actions/' \
        | cut -d: -f1,2 | sort -u || true)"
[ -n "$susp" ] && echo "⚠ معرّفات طويلة تستحق مراجعة يدوية (ملف:سطر):
$susp"

# 4) علامة عرضية: Muse ككلمة (لا قيم البروتوكول الصغيرة ولا معرّفات النماذج)
brand="$(grep -rnw "${GREP_EX[@]}" 'Muse' "$ROOT" 2>/dev/null | cut -d: -f1,2 || true)"
[ -n "$brand" ] && note "إشارات عرضية متبقية للعلامة (ملف:سطر):
$brand"

if [ "$fail" = "0" ]; then
  echo "✓ فحص النظافة نظيف: لا أسرار ولا ملفات شخصية ولا علامة عرضية."
  echo "  (الاستثناءات البروتوكولية الموثقة في رأس هذا السكربت وفي README/PRIVACY.)"
else
  echo "فحص النظافة فشل — أصلح ما سبق قبل النشر." >&2
fi
exit "$fail"
