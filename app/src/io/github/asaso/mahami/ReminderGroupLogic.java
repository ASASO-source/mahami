package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * منطق نقي لتجميع إشعارات التذكير (0.6.25): قرار متى تُجمَع الإشعارات في مجموعة أندرويد رسمية
 * (setGroup + ملخص) ومتى يبقى الإشعار وحيداً كما هو، وعدّ الملخص بعد إكمال/غفوة/تجاهل عضو. بلا أي
 * اعتماد على Android حتى يُختبر على JVM؛ النشر الفعلي وإعادة نشر الأعضاء السابقين في
 * ReminderReceiver.
 *
 * <p>نافذة التجميع: دقيقتان. إشعاران وصلا بفارق ≤ دقيقتين يُجمَعان؛ ما وصل بعدها يبقى إشعاراً
 * مستقلاً حتى لو كان السابق ما يزال ظاهراً في الستارة (لا تجميع رجعي لإشعارات متباعدة). الإشعار
 * الوحيد لا يحمل ملخصاً أبداً. عند خروج عضو من مجموعة (إكمال/ غفوة/سحب) يُحدَّث عدّ الملخص، ويُزال
 * الملخص إن بقي عضو واحد أو صفر، ولا يُبعث ملخص سحبه المستخدم بنفسه عند تحديث لاحق.
 */
public final class ReminderGroupLogic {
    private ReminderGroupLogic() {}

    /** نافذة التجميع: دقيقتان من وصول الإشعار السابق. */
    public static final long GROUP_WINDOW_MS = 2L * 60L * 1000L;

    /** أقل عدد أعضاء يستحق ملخصاً (الوحيد بلا ملخص زائد). */
    public static final int SUMMARY_MIN_MEMBERS = 2;

    /** سجل إشعار تذكير منشور: المهمة ووقت النشر. */
    public static final class Entry {
        public final String uuid;
        public final long postedAt;

        public Entry(String uuid, long postedAt) {
            this.uuid = uuid;
            this.postedAt = postedAt;
        }
    }

    /**
     * هل ما يزال إشعار منشور عند postedAt داخل نافذة التجميع بالنسبة لوصول جديد عند now؟ الحد شامل
     * (دقيقتان بالضبط تُجمَع). طابع مستقبلي (تغيّرت ساعة الجهاز للخلف) يُعدّ داخل النافذة: الإشعار
     * حديث الظهور فعلياً مهما قالت الساعة.
     */
    public static boolean withinWindow(long postedAt, long now) {
        if (postedAt <= 0) return false;
        if (postedAt >= now) return true;
        return now - postedAt <= GROUP_WINDOW_MS;
    }

    /**
     * أعضاء المجموعة عند وصول إشعار جديد: السابقون داخل النافذة (بلا تكرار، بترتيب وصولهم) ثم
     * الواصل الجديد أخيراً. إن كان الواصل نفسه مسجلاً سابقاً (إعادة نشر) لا يتكرر ولا يُحتسب مرتين.
     * قائمة فارغة/جديد فارغ تعيد ما يصح فقط.
     */
    public static List<String> memberUuids(List<Entry> previous, String newUuid, long now) {
        Set<String> out = new LinkedHashSet<>();
        if (previous != null) {
            for (Entry e : previous) {
                if (e == null || e.uuid == null || e.uuid.isEmpty()) {
                    continue;
                }
                if (e.uuid.equals(newUuid)) continue;
                if (withinWindow(e.postedAt, now)) out.add(e.uuid);
            }
        }
        if (newUuid != null && !newUuid.isEmpty()) out.add(newUuid);
        return new ArrayList<>(out);
    }

    /** هل يستحق هذا العدد ملخص مجموعة؟ */
    public static boolean shouldSummarize(int memberCount) {
        return memberCount >= SUMMARY_MIN_MEMBERS;
    }

    /**
     * قرار وصول جديد: true يعني اجمعه مع السابقين داخل النافذة وانشر/حدّث الملخص؛ false يعني إشعار
     * وحيد كما هو.
     */
    public static boolean shouldGroupArrival(List<Entry> previous, String newUuid, long now) {
        return shouldSummarize(memberUuids(previous, newUuid, now).size());
    }

    /**
     * الأعضاء الباقون بعد خروج عضو (إكمال/غفوة/سحب): يُحذف الخارج إن وُجد، ويبقى ترتيب الباقين، بلا
     * تكرار.
     */
    public static List<String> membersAfterRemoval(List<String> members, String removedUuid) {
        Set<String> out = new LinkedHashSet<>();
        if (members != null) {
            for (String uuid : members) {
                if (uuid == null || uuid.isEmpty()) continue;
                if (uuid.equals(removedUuid)) continue;
                out.add(uuid);
            }
        }
        return new ArrayList<>(out);
    }

    // حالات الملخص بعد خروج عضو
    public static final int SUMMARY_UPDATE = 0; // حدّث العدّ والأسطر
    public static final int SUMMARY_REMOVE = 1; // أزل الملخص (بقي ≤1)

    /**
     * ماذا نفعل بالملخص بعد خروج عضو وبقاء remainingCount؟ إن لم يكن الملخص ظاهراً أصلاً (سحبه
     * المستخدم) لا يُبعث من جديد بتحديث لاحق: النتيجة إزالة (لا شيء يُنشر).
     */
    public static int summaryActionAfterRemoval(int remainingCount, boolean summaryActive) {
        if (!summaryActive) return SUMMARY_REMOVE;
        return shouldSummarize(remainingCount) ? SUMMARY_UPDATE : SUMMARY_REMOVE;
    }

    /**
     * تنقية سجلات النشر: تُبقى فقط ما يمكن أن يدخل نافذة مستقبلية أو يصف إشعاراً حديثاً (داخل
     * النافذة الآن أو طابعه مستقبلي)، وتُحذف المكررات مبقيةً الأحدث لكل مهمة. تُستخدم لحصر حجم
     * التخزين المحلي لا لقرار التجميع نفسه.
     */
    public static List<Entry> pruneEntries(List<Entry> entries, long now) {
        List<Entry> out = new ArrayList<>();
        if (entries == null) return out;
        for (Entry e : entries) {
            if (e == null || e.uuid == null || e.uuid.isEmpty()) continue;
            if (!withinWindow(e.postedAt, now)) continue;
            boolean replaced = false;
            for (int i = 0; i < out.size(); i++) {
                if (out.get(i).uuid.equals(e.uuid)) {
                    if (e.postedAt > out.get(i).postedAt) out.set(i, e);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) out.add(e);
        }
        return out;
    }
}
