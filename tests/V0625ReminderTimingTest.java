import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.QuietHoursLogic;
import io.github.asaso.mahami.RecurrenceLogic;
import io.github.asaso.mahami.ReminderTimingLogic;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * اختبارات JVM لمنطق توقيت التذكير 0.6.25: تنبيه مبكر إضافي قبل الموعد (اختيار مهمة أو افتراضي
 * عام)، سلسلة تكرار محدودة تتوقف بالاستجابة/الحد، وساعات هدوء عابرة منتصف الليل بحدود دقيقة
 * واستثناء العالية والتأجيل/الصمت وإيقاف التكرار مؤقتاً، وحقل مزامنة اختياري متوافق رجعياً وترجمات
 * النصوص الجديدة بست لغات. الجدولة والعرض الفعليان (AlarmManager/إشعارات) على الجهاز.
 */
public class V0625ReminderTimingTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static long at(TimeZone zone, int day, int hour, int minute, int second) {
        Calendar cal = Calendar.getInstance(zone);
        cal.set(2026, Calendar.DECEMBER, day, hour, minute, second);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    public static void main(String[] args) {
        // ---------- تنبيه مبكر: اختيار المهمة والافتراضي العام ----------
        check(
                ReminderTimingLogic.effectiveAdvanceMinutes(-1, 0) == 0,
                "غياب الاختيار وافتراضي صفري = عند الموعد فقط");
        check(
                ReminderTimingLogic.effectiveAdvanceMinutes(-1, 10) == 10,
                "غياب الاختيار يتبع الافتراضي العام");
        check(
                ReminderTimingLogic.effectiveAdvanceMinutes(0, 60) == 0,
                "اختيار المهمة عند الموعد يلغي الافتراضي العام");
        check(
                ReminderTimingLogic.effectiveAdvanceMinutes(1440, 10) == 1440,
                "اختيار المهمة يتقدم على الافتراضي العام");
        check(ReminderTimingLogic.sanitizeTaskAdvance(-5) == -1, "قيمة سالبة واردة = اتباع العام");
        check(
                ReminderTimingLogic.sanitizeTaskAdvance(999999)
                        == ReminderTimingLogic.MAX_ADVANCE_MINUTES,
                "سقف أسبوع لمدة واردة ضخمة");
        check(ReminderTimingLogic.sanitizeDefaultAdvance(-1) == 0, "لا سالب في الافتراضي العام");

        long due = 1800000000000L;
        check(ReminderTimingLogic.earlyFireAt(due, 0) == 0, "لا مبكر عند الموعد فقط");
        check(ReminderTimingLogic.earlyFireAt(0, 60) == 0, "لا مبكر بلا موعد");
        check(ReminderTimingLogic.earlyFireAt(due, 10) == due - 600000L, "مبكر قبل 10 دقائق");
        check(ReminderTimingLogic.earlyFireAt(due, 60) == due - 3600000L, "مبكر قبل ساعة");
        check(ReminderTimingLogic.earlyFireAt(due, 1440) == due - 86400000L, "مبكر قبل يوم");

        // ---------- تكرار: سلسلة وحد أقصى وتوقف ----------
        check(ReminderTimingLogic.sanitizeRepeatInterval(15) == 15, "فاصل 15 صالح");
        check(ReminderTimingLogic.sanitizeRepeatInterval(7) == 0, "فاصل غير معروض = متوقف");
        check(
                ReminderTimingLogic.sanitizeRepeatMax(99) == ReminderTimingLogic.MAX_REPEAT_COUNT,
                "سقف صارم لعدد المرات");
        long t0 = due;
        check(ReminderTimingLogic.nextRepeatAt(t0, 0, 0, 3) == 0, "تكرار متوقف لا سلسلة");
        check(ReminderTimingLogic.nextRepeatAt(t0, 15, 0, 0) == 0, "حد صفري لا سلسلة");
        // سلسلة كاملة: 3 مرات إضافية ثم توقف نهائي
        long cursor = t0;
        for (int done = 0; done < 3; done++) {
            long next = ReminderTimingLogic.nextRepeatAt(cursor, 15, done, 3);
            check(next == cursor + 900000L, "تكرار " + (done + 1) + " بعد 15د");
            cursor = next;
        }
        check(cursor == t0 + 3 * 900000L, "مجموع السلسلة 45 دقيقة");
        check(
                ReminderTimingLogic.nextRepeatAt(cursor, 15, 3, 3) == 0,
                "استنفاد الحد يوقف السلسلة نهائياً");
        check(
                !ReminderTimingLogic.shouldRepeat(true, false, false, 15, 0, 3),
                "الإكمال يوقف التكرار");
        check(
                !ReminderTimingLogic.shouldRepeat(false, true, false, 15, 0, 3),
                "الحذف يوقف التكرار");
        check(
                !ReminderTimingLogic.shouldRepeat(false, false, true, 15, 0, 3),
                "الاستجابة (فتح/غفوة) توقف التكرار");
        check(
                ReminderTimingLogic.shouldRepeat(false, false, false, 30, 1, 3),
                "بلا استجابة تستمر السلسلة ضمن الحد");

        // ---------- ساعات هدوء عابرة منتصف الليل وحدودها ----------
        int start = 22 * 60;
        int end = 7 * 60;
        check(!QuietHoursLogic.isQuietMinute(21 * 60 + 59, start, end), "21:59 خارج الهدوء");
        check(QuietHoursLogic.isQuietMinute(22 * 60, start, end), "22:00 تماماً بداية شاملة");
        check(QuietHoursLogic.isQuietMinute(23 * 60 + 59, start, end), "23:59 داخل الهدوء");
        check(QuietHoursLogic.isQuietMinute(0, start, end), "00:00 داخل الهدوء العابر");
        check(QuietHoursLogic.isQuietMinute(6 * 60 + 59, start, end), "06:59 داخل الهدوء");
        check(!QuietHoursLogic.isQuietMinute(7 * 60, start, end), "07:00 تماماً نهاية غير شاملة");
        check(!QuietHoursLogic.isQuietMinute(12 * 60, start, end), "الظهر خارج الهدوء");
        // نافذة نهارية لا تعبر منتصف الليل
        check(QuietHoursLogic.isQuietMinute(13 * 60, 13 * 60, 14 * 60), "بداية نهارية شاملة");
        check(!QuietHoursLogic.isQuietMinute(14 * 60, 13 * 60, 14 * 60), "نهاية نهارية غير شاملة");
        check(
                !QuietHoursLogic.isQuietMinute(12 * 60, 13 * 60, 14 * 60),
                "قبل النافذة النهارية خارج");
        // تساوي البداية والنهاية = لا هدوء أبداً
        for (int m = 0; m < 1440; m += 137) {
            check(
                    !QuietHoursLogic.isQuietMinute(m, 22 * 60, 22 * 60),
                    "بداية=نهاية لا هدوء عند " + m);
        }

        // قرار: العالية مستثناة، وغيرها تأجيل أو صمت
        check(
                QuietHoursLogic.decision(true, 2, true, QuietHoursLogic.MODE_DEFER)
                        == QuietHoursLogic.DECISION_NORMAL,
                "عالية تنبّه طبيعياً داخل الهدوء (تأجيل)");
        check(
                QuietHoursLogic.decision(true, 2, true, QuietHoursLogic.MODE_SILENT)
                        == QuietHoursLogic.DECISION_NORMAL,
                "عالية تنبّه طبيعياً داخل الهدوء (صمت)");
        check(
                QuietHoursLogic.decision(true, 1, true, QuietHoursLogic.MODE_DEFER)
                        == QuietHoursLogic.DECISION_DEFER,
                "متوسطة تُؤجل لنهاية الهدوء");
        check(
                QuietHoursLogic.decision(true, 0, true, QuietHoursLogic.MODE_SILENT)
                        == QuietHoursLogic.DECISION_SILENT,
                "منخفضة إشعار صامت فوري");
        check(
                QuietHoursLogic.decision(true, 0, false, QuietHoursLogic.MODE_DEFER)
                        == QuietHoursLogic.DECISION_NORMAL,
                "خارج الهدوء طبيعي");
        check(
                QuietHoursLogic.decision(false, 0, true, QuietHoursLogic.MODE_DEFER)
                        == QuietHoursLogic.DECISION_NORMAL,
                "هدوء متوقف طبيعي دائماً");

        // لحظة نهاية الهدوء والتأجيل إليها
        TimeZone zone = TimeZone.getTimeZone("Asia/Aden");
        long lateEvening = at(zone, 19, 23, 30, 0);
        check(
                QuietHoursLogic.quietEndAt(lateEvening, start, end, zone) == at(zone, 20, 7, 0, 0),
                "تأجيل مسائي لنهاية هدوء الغد 07:00");
        long earlyMorning = at(zone, 20, 3, 15, 0);
        check(
                QuietHoursLogic.quietEndAt(earlyMorning, start, end, zone) == at(zone, 20, 7, 0, 0),
                "تأجيل فجري لنهاية هدوء اليوم نفسه");
        check(
                QuietHoursLogic.quietEndAt(at(zone, 20, 7, 0, 0), start, end, zone) == 0,
                "عند النهاية تماماً لا تأجيل");
        check(
                QuietHoursLogic.quietEndAt(at(zone, 20, 12, 0, 0), start, end, zone) == 0,
                "خارج الهدوء لا تأجيل");
        check(
                QuietHoursLogic.isQuietAt(at(zone, 19, 22, 0, 30), start, end, zone),
                "22:00:30 داخل الهدوء");
        check(
                QuietHoursLogic.isQuietAt(at(zone, 20, 6, 59, 59), start, end, zone),
                "06:59:59 داخل الهدوء");

        // تكرار يقع داخل الهدوء: إيقاف مؤقت لنهايتها، والعالية لا تتأثر
        long repeatInQuiet = at(zone, 19, 22, 10, 0);
        check(
                QuietHoursLogic.adjustRepeatAt(repeatInQuiet, true, 1, start, end, zone)
                        == at(zone, 20, 7, 0, 0),
                "تكرار داخل الهدوء يُرحَّل لنهايتها");
        check(
                QuietHoursLogic.adjustRepeatAt(repeatInQuiet, true, 2, start, end, zone)
                        == repeatInQuiet,
                "تكرار العالية لا يُرحَّل");
        check(
                QuietHoursLogic.adjustRepeatAt(repeatInQuiet, false, 1, start, end, zone)
                        == repeatInQuiet,
                "هدوء متوقف لا ترحيل");
        long repeatOutside = at(zone, 19, 20, 0, 0);
        check(
                QuietHoursLogic.adjustRepeatAt(repeatOutside, true, 1, start, end, zone)
                        == repeatOutside,
                "تكرار خارج الهدوء في وقته");

        // ---------- حقل المهمة: نسخ وتكرار مهام ومزامنة ----------
        Task task = new Task();
        task.uuid = "11111111-1111-4000-8000-000000000001";
        task.title = "اختبار";
        task.priority = 1;
        task.dueDate = "2026-12-20";
        task.reminderAt = due;
        task.reminderAdvanceMinutes = 60;
        task.createdAt = due - 1000;
        task.updatedAt = due - 1000;
        Task copy = task.copy();
        check(copy.reminderAdvanceMinutes == 60, "النسخ يحمل التنبيه المبكر");
        check(task.sameContent(copy), "تطابق محتوى مع المبكر");
        copy.reminderAdvanceMinutes = 10;
        check(!task.sameContent(copy), "اختلاف المبكر اختلاف محتوى");

        Task recurring = task.copy();
        recurring.recurrence = "daily";
        recurring.recurrenceInterval = 1;
        Task next = RecurrenceLogic.nextOccurrence(recurring, at(zone, 19, 12, 0, 0));
        check(
                next != null && next.reminderAdvanceMinutes == 60,
                "النسخة التالية من المتكررة تحمل التنبيه المبكر");

        List<Task> tasks = new ArrayList<>();
        tasks.add(task);
        String json = SyncJson.exportJson(tasks, due);
        check(
                json.contains("\"reminder_advance_minutes\": 60"),
                "تصدير المزامنة يحمل الحقل الاختياري");
        List<Task> parsed = SyncJson.parseTasks(json, due);
        check(
                parsed.size() == 1 && parsed.get(0).reminderAdvanceMinutes == 60,
                "قراءة المزامنة تستعيد التنبيه المبكر");
        // ملف قديم بلا الحقل: اتباع العام، لا كسر
        String legacy =
                "{\"app\":\"mahami\",\"version\":3,\"tasks\":[{"
                        + "\"id\":\"11111111-1111-4000-8000-000000000002\","
                        + "\"title\":\"قديمة\",\"priority\":1,\"completed\":false,"
                        + "\"deleted\":false,\"focus_minutes\":0,"
                        + "\"created_at\":1,\"updated_at\":1,"
                        + "\"reminder_at\":"
                        + due
                        + "}]}";
        List<Task> legacyParsed = SyncJson.parseTasks(legacy, due);
        check(
                legacyParsed.size() == 1 && legacyParsed.get(0).reminderAdvanceMinutes == -1,
                "ملف قديم بلا الحقل = حسب الإعداد العام");
        // اتباع العام لا يُكتب في الملف أصلاً (توافق رجعي أنظف)
        Task inherit = task.copy();
        inherit.reminderAdvanceMinutes = -1;
        List<Task> inheritList = new ArrayList<>();
        inheritList.add(inherit);
        check(
                !SyncJson.exportJson(inheritList, due).contains("reminder_advance_minutes"),
                "اتباع العام غائب من ملف المزامنة");
        // قيمة واردة شاذة تُطبَّع لا تُسقط التحليل
        String weird =
                legacy.replace(
                        "\"reminder_at\":" + due,
                        "\"reminder_at\":" + due + ",\"reminder_advance_minutes\":999999");
        check(
                SyncJson.parseTasks(weird, due).get(0).reminderAdvanceMinutes
                        == ReminderTimingLogic.MAX_ADVANCE_MINUTES,
                "قيمة مزامنة ضخمة تُسقَّف");

        // ---------- ترجمات النصوص الجديدة بست لغات ----------
        String[] keys = {
            "التنبيه المبكر الافتراضي",
            "تنبيه مبكر إضافي قبل الموعد",
            "حسب الإعداد العام",
            "عند الموعد فقط",
            "قبل 10 دقائق من الموعد",
            "قبل ساعة من الموعد",
            "قبل يوم من الموعد",
            "قبل %s دقيقة من الموعد",
            "تكرار التذكير إن لم تستجب",
            "متوقف",
            "كل 15 دقيقة",
            "كل 30 دقيقة",
            "كل ساعة",
            "كل %s دقيقة",
            "أقصى مرات التكرار",
            "مرة إضافية واحدة",
            "3 مرات إضافية",
            "5 مرات إضافية",
            "10 مرات إضافية",
            "ساعات هدوء",
            "بداية الهدوء",
            "نهاية الهدوء",
            "أثناء الهدوء (غير العالية)",
            "تأجيل لنهاية الهدوء",
            "إشعار صامت فوراً",
            "تذكيرات صامتة (ساعات الهدوء)",
            "تنبيه بلا صوت ولا اهتزاز أثناء ساعات الهدوء",
            "تذكير مبكر: الموعد بعد 10 دقائق",
            "تذكير مبكر: الموعد بعد ساعة",
            "تذكير مبكر: الموعد بعد يوم",
            "تذكير مبكر: الموعد بعد %s دقيقة",
            "تذكير متكرر (%s من %s)",
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            for (String lang : langs) {
                String translated = I18n.translate(lang, key);
                check(
                        translated != null && !translated.equals(key),
                        "ترجمة " + lang + " لـ: " + key);
            }
        }
        check(
                I18n.format("en", "تذكير متكرر (%s من %s)", 2, 3).contains("2"),
                "قالب التكرار يُصاغ بالأرقام");

        System.out.println("V0625ReminderTimingTest: نجح " + passed + " فحصاً");
    }
}
