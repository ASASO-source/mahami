import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.MissedReminderLogic;
import io.github.asaso.mahami.ReminderGroupLogic;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/**
 * اختبارات JVM لتجميع إشعارات التذكير وتنبيه فواتها (0.6.25): نافذة التجميع وعدّ الملخص وتحديثه بعد
 * الخروج، وعتبة الفوات وسقف عمره ومنع التكرار بعد التجاهل واستثناء المكتمل/المحذوف/ المسلّم، وموعدا
 * إعادة الجدولة، واكتمال نصوص الميزة بست لغات. النشر الفعلي (NotificationManager) والبطاقة على
 * الجهاز.
 */
public class V0625ReminderGroupMissedTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static ReminderGroupLogic.Entry entry(String uuid, long at) {
        return new ReminderGroupLogic.Entry(uuid, at);
    }

    private static Task task(String uuid, long reminderAt, boolean done, boolean deleted) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = uuid;
        t.reminderAt = reminderAt;
        t.done = done;
        t.deleted = deleted;
        return t;
    }

    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    public static void main(String[] args) {
        long now = 1_800_000_000_000L;
        long min = 60_000L;

        // ---------- تجميع: النافذة ----------
        check(ReminderGroupLogic.GROUP_WINDOW_MS == 2 * min, "نافذة التجميع دقيقتان");
        check(ReminderGroupLogic.withinWindow(now, now), "الآن داخل النافذة");
        check(
                ReminderGroupLogic.withinWindow(now - 2 * min, now),
                "دقيقتان بالضبط داخل النافذة (حد شامل)");
        check(
                !ReminderGroupLogic.withinWindow(now - 2 * min - 1, now),
                "أكثر من دقيقتين خارج النافذة");
        check(
                ReminderGroupLogic.withinWindow(now + 5 * min, now),
                "طابع مستقبلي (ساعة رجعت) داخل النافذة");
        check(!ReminderGroupLogic.withinWindow(0, now), "طابع صفر خارج النافذة");

        // وحيد يبقى وحيداً بلا ملخص
        check(
                !ReminderGroupLogic.shouldGroupArrival(
                        new ArrayList<ReminderGroupLogic.Entry>(), "a", now),
                "أول إشعار وحيد بلا تجميع");
        check(
                ReminderGroupLogic.memberUuids(null, "a", now).equals(Arrays.asList("a")),
                "أعضاء الوحيد هو نفسه");
        check(!ReminderGroupLogic.shouldSummarize(0), "صفر بلا ملخص");
        check(!ReminderGroupLogic.shouldSummarize(1), "واحد بلا ملخص زائد");
        check(ReminderGroupLogic.shouldSummarize(2), "اثنان بملخص");
        check(ReminderGroupLogic.shouldSummarize(5), "خمسة بملخص");

        // وصول متقارب يُجمَع، ومتباعد لا يُجمَع رجعياً
        List<ReminderGroupLogic.Entry> prev = Arrays.asList(entry("a", now - min));
        check(ReminderGroupLogic.shouldGroupArrival(prev, "b", now), "وصول بعد دقيقة يُجمَع");
        check(
                ReminderGroupLogic.memberUuids(prev, "b", now).equals(Arrays.asList("a", "b")),
                "أعضاء المجموعة بترتيب الوصول");
        check(
                !ReminderGroupLogic.shouldGroupArrival(
                        Arrays.asList(entry("a", now - 10 * min)), "b", now),
                "وصول بعد عشر دقائق مستقل ولو السابق ظاهراً");
        // إعادة نشر نفس المهمة (تكرار) لا تصنع مجموعة مع نفسها
        check(
                !ReminderGroupLogic.shouldGroupArrival(prev, "a", now),
                "تكرار نفس المهمة وحيداً لا يُجمَع مع نفسه");
        check(
                ReminderGroupLogic.memberUuids(
                                Arrays.asList(
                                        entry("a", now - min),
                                        entry("a", now - min / 2),
                                        entry("b", now - min)),
                                "c",
                                now)
                        .equals(Arrays.asList("a", "b", "c")),
                "تكرار السابق لا يضاعف العدد");
        check(
                ReminderGroupLogic.memberUuids(
                                Arrays.asList(
                                        entry(null, now),
                                        entry("", now),
                                        entry("x", now - 60 * min)),
                                "b",
                                now)
                        .equals(Arrays.asList("b")),
                "سجلات تالفة/قديمة تُتخطى");

        // ---------- تجميع: الخروج وتحديث الملخص ----------
        check(
                ReminderGroupLogic.membersAfterRemoval(Arrays.asList("a", "b", "c"), "b")
                        .equals(Arrays.asList("a", "c")),
                "خروج عضو يبقي الباقين");
        check(
                ReminderGroupLogic.membersAfterRemoval(Arrays.asList("a", "b"), "a")
                        .equals(Arrays.asList("b")),
                "بقاء واحدة بعد الخروج");
        check(
                ReminderGroupLogic.membersAfterRemoval(Arrays.asList("a"), "a").isEmpty(),
                "خروج الأخيرة يفرّغ");
        check(
                ReminderGroupLogic.summaryActionAfterRemoval(3, true)
                        == ReminderGroupLogic.SUMMARY_UPDATE,
                "بقي ثلاثة: حدّث الملخص");
        check(
                ReminderGroupLogic.summaryActionAfterRemoval(2, true)
                        == ReminderGroupLogic.SUMMARY_UPDATE,
                "بقي اثنان: حدّث الملخص");
        check(
                ReminderGroupLogic.summaryActionAfterRemoval(1, true)
                        == ReminderGroupLogic.SUMMARY_REMOVE,
                "بقيت واحدة: أزل الملخص");
        check(
                ReminderGroupLogic.summaryActionAfterRemoval(0, true)
                        == ReminderGroupLogic.SUMMARY_REMOVE,
                "لم يبقَ شيء: أزل الملخص");
        check(
                ReminderGroupLogic.summaryActionAfterRemoval(3, false)
                        == ReminderGroupLogic.SUMMARY_REMOVE,
                "ملخص سحبه المستخدم لا يُبعث بتحديث لاحق");

        // تنقية السجل
        List<ReminderGroupLogic.Entry> pruned =
                ReminderGroupLogic.pruneEntries(
                        Arrays.asList(
                                entry("old", now - 60 * min),
                                entry("a", now - min),
                                entry("a", now - min / 2),
                                entry(null, now)),
                        now);
        check(
                pruned.size() == 1
                        && pruned.get(0).uuid.equals("a")
                        && pruned.get(0).postedAt == now - min / 2,
                "تنقية: القديم والتالف يخرجان والأحدث يبقى");

        // ---------- فوات: العتبة والسقف ----------
        check(MissedReminderLogic.MISSED_THRESHOLD_MS == 15 * min, "عتبة الفوات 15 دقيقة");
        check(
                MissedReminderLogic.classify(now + min, false, false, now)
                        == MissedReminderLogic.CLASS_FUTURE,
                "مستقبلي لم يحن");
        check(
                MissedReminderLogic.classify(now, false, false, now)
                        == MissedReminderLogic.CLASS_LATE_NORMAL,
                "في موعده تأخر طبيعي");
        check(
                MissedReminderLogic.classify(now - 15 * min, false, false, now)
                        == MissedReminderLogic.CLASS_LATE_NORMAL,
                "15 دقيقة بالضبط تأخر بسيط طبيعي لا فوات");
        check(
                MissedReminderLogic.classify(now - 15 * min - 1, false, false, now)
                        == MissedReminderLogic.CLASS_MISSED,
                "تجاوز العتبة بملي ثانية فوات حقيقي");
        check(
                MissedReminderLogic.classify(
                                now - MissedReminderLogic.MAX_MISSED_AGE_MS, false, false, now)
                        == MissedReminderLogic.CLASS_MISSED,
                "سقف العمر شامل: 7 أيام تُعرض");
        check(
                MissedReminderLogic.classify(
                                now - MissedReminderLogic.MAX_MISSED_AGE_MS - 1, false, false, now)
                        == MissedReminderLogic.CLASS_STALE,
                "أقدم من 7 أيام لا يُبعث كفائت");
        check(
                MissedReminderLogic.classify(0, false, false, now)
                        == MissedReminderLogic.CLASS_NONE,
                "بلا موعد لا فوات");
        check(
                MissedReminderLogic.classify(now - 60 * min, true, false, now)
                        == MissedReminderLogic.CLASS_NONE,
                "مكتملة لا تُعدّ فائتة");
        check(
                MissedReminderLogic.classify(now - 60 * min, false, true, now)
                        == MissedReminderLogic.CLASS_NONE,
                "محذوفة لا تُعدّ فائتة");

        // ---------- فوات: الكشف والاستثناءات ----------
        long missedAt = now - 60 * min;
        String keyA = MissedReminderLogic.key("a", missedAt);
        check(
                "a".equals(MissedReminderLogic.keyUuid(keyA))
                        && MissedReminderLogic.keyReminderAt(keyA) == missedAt,
                "مفتاح الفائت يفك لuuid وموعد أصلي");
        check(
                MissedReminderLogic.key(null, missedAt) == null
                        && MissedReminderLogic.key("a", 0) == null
                        && !MissedReminderLogic.isValidKey("بلا-موعد")
                        && !MissedReminderLogic.isValidKey("a@xyz")
                        && !MissedReminderLogic.isValidKey(null),
                "مفاتيح تالفة مرفوضة");

        List<Task> candidates =
                Arrays.asList(
                        task("b", now - 30 * min, false, false),
                        task("a", missedAt, false, false),
                        task("done", missedAt, true, false),
                        task("deleted", missedAt, false, true),
                        task("slight", now - 5 * min, false, false),
                        task("future", now + 60 * min, false, false),
                        task("stale", now - 30L * 24 * 60 * min, false, false),
                        task("a", missedAt, false, false));
        List<String> detected = MissedReminderLogic.detectMissedKeys(candidates, now, set(), set());
        check(
                detected.equals(Arrays.asList(keyA, MissedReminderLogic.key("b", now - 30 * min))),
                "كشف مرتب بالموعد الأصلي بلا تكرار ومستثنياً غير الفائت");
        check(
                MissedReminderLogic.detectMissedKeys(candidates, now, set(keyA), set()).size() == 1,
                "مسلّم فعلاً (ولو متأخراً) لا يُكشف فائتاً");
        check(
                MissedReminderLogic.detectMissedKeys(candidates, now, set(), set(keyA)).size() == 1,
                "معالَج بتجاهل/إعادة جدولة لا يعود");
        check(
                MissedReminderLogic.detectMissedKeys(null, now, null, null).isEmpty(),
                "مرشحون فارغون بلا كشف");
        // غفوة غيّرت الموعد: هوية جديدة لا يحجبها تجاهل القديم
        check(
                MissedReminderLogic.isMissed(
                        "a", now - 20 * min, false, false, now, set(), set(keyA)),
                "موعد جديد لنفس المهمة هوية مستقلة عن المتجاهَل");

        // ---------- فوات: الانتظار ومنع التكرار ----------
        String keyB = MissedReminderLogic.key("b", now - 30 * min);
        check(
                MissedReminderLogic.mergePending(
                                Arrays.asList(keyA), Arrays.asList(keyB), set(keyA))
                        .equals(Arrays.asList(keyA, keyB)),
                "منتظر صالح يبقى والجديد يُضاف مرتباً");
        check(
                MissedReminderLogic.mergePending(Arrays.asList(keyA), Arrays.asList(keyB), set())
                        .equals(Arrays.asList(keyB)),
                "منتظر أُكملت/حُذفت/غُفيت مهمته يسقط من البطاقة");
        check(
                MissedReminderLogic.mergePending(
                                Arrays.asList(keyA, keyA), Arrays.asList(keyA), set(keyA))
                        .equals(Arrays.asList(keyA)),
                "انتظار بلا تكرار");
        check(
                MissedReminderLogic.keysToNotify(Arrays.asList(keyA, keyB), set(keyA))
                        .equals(Arrays.asList(keyB)),
                "كل فائت يُشعَر به مرة واحدة فقط");
        check(
                MissedReminderLogic.keysToNotify(Arrays.asList(keyA), set(keyA)).isEmpty(),
                "مُشعَر به سابقاً لا يتكرر عند إقلاع/فتح تالٍ");

        // ---------- فوات: إعادة الجدولة والتنقية ----------
        check(
                MissedReminderLogic.rescheduleAfterOneHour(now) == now + 60 * min,
                "بعد ساعة من لحظة القرار");
        TimeZone utc = TimeZone.getTimeZone("UTC");
        Calendar cal = Calendar.getInstance(utc);
        cal.set(2026, Calendar.DECEMBER, 19, 23, 30, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long tomorrow = MissedReminderLogic.tomorrowMorning(cal.getTimeInMillis(), utc);
        Calendar checkCal = Calendar.getInstance(utc);
        checkCal.setTimeInMillis(tomorrow);
        check(
                checkCal.get(Calendar.DAY_OF_MONTH) == 20
                        && checkCal.get(Calendar.HOUR_OF_DAY) == 9
                        && checkCal.get(Calendar.MINUTE) == 0,
                "غداً صباحاً 09:00 اليوم التالي تقويمياً");
        cal.set(2026, Calendar.DECEMBER, 19, 1, 0, 0);
        tomorrow = MissedReminderLogic.tomorrowMorning(cal.getTimeInMillis(), utc);
        checkCal.setTimeInMillis(tomorrow);
        check(
                checkCal.get(Calendar.DAY_OF_MONTH) == 20
                        && checkCal.get(Calendar.HOUR_OF_DAY) == 9,
                "قبل الفجر أيضاً غداً لا اليوم نفسه");
        // توقيت صيفي: 9 صباحاً محلياً بعد قفزة الربيع
        TimeZone ny = TimeZone.getTimeZone("America/New_York");
        cal = Calendar.getInstance(ny);
        cal.set(2026, Calendar.MARCH, 7, 12, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        tomorrow = MissedReminderLogic.tomorrowMorning(cal.getTimeInMillis(), ny);
        checkCal = Calendar.getInstance(ny);
        checkCal.setTimeInMillis(tomorrow);
        check(
                checkCal.get(Calendar.DAY_OF_MONTH) == 8 && checkCal.get(Calendar.HOUR_OF_DAY) == 9,
                "غداً صباحاً يحترم التوقيت الصيفي");

        Set<String> prunedKeys =
                MissedReminderLogic.pruneKeys(
                        set(
                                keyA,
                                MissedReminderLogic.key(
                                        "old", now - MissedReminderLogic.RETENTION_MS - 1),
                                "تالف"),
                        now);
        check(prunedKeys.equals(set(keyA)), "تنقية السجلات: القديم والتالف يخرجان");

        // ---------- نصوص الميزة بست لغات ----------
        String[] keys = {
            "تذكيرات مهام: %s",
            "تذكيرات فائتة (%s)",
            "فات موعد هذه التذكيرات ولم تصل في وقتها. أعد جدولتها أو تجاهلها.",
            "كان موعده %s",
            "غداً صباحاً",
            "تجاهل",
            "تجاهل الكل",
            "أُعيدت جدولة التذكير",
            "تم تجاهل التذكير الفائت",
            "تم تجاهل التذكيرات الفائتة",
            "بعد ساعة",
        };
        for (String key : keys) {
            check(I18n.keys().contains(key), "مفتاح موجود: " + key);
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String lang = I18n.LANGUAGES[i];
                String translated = I18n.translate(lang, key);
                check(translated != null && !translated.equals(key), "مترجم " + lang + ": " + key);
                if (key.contains("%s")) {
                    check(translated.contains("%s"), "قالب %s محفوظ " + lang + ": " + key);
                }
            }
        }
        check(
                I18n.format("en", "تذكيرات مهام: %s", 3).equals("Task reminders: 3"),
                "تنسيق ملخص المجموعة");
        check(I18n.format("ar", "تذكيرات فائتة (%s)", 2).contains("2"), "تنسيق عدد الفائت عربياً");

        System.out.println("V0625ReminderGroupMissedTest: نجح " + passed + " فحصاً");
    }
}
