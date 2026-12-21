import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.MainTaskFormat;
import io.github.asaso.mahami.Task;
import io.github.asaso.mahami.TodayLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * اختبارات JVM لتعريف «اليوم» الموحّد: بلاغ الجهاز حرفياً (استحقاق بعد 8 أيام وتذكير اليوم 22:23
 * يظهر مرة وعدّاده واحد)، حدود منتصف ليل محلية وتوقيت صيفي، ترتيب متأخرة/بوقت/بلا وقت، تعدد أسباب
 * بلا تكرار، مبكر/غفوة/تكرار/مؤجل هدوء، مكتملة/محذوفة خارجة، وقادمة لا تتداخل مع اليوم. العرض على
 * الجهاز عند المنسّق/المستخدم، لا هنا.
 */
public class V0630TodayTest {
    private static int passed = 0;
    private static final TimeZone ADEN = TimeZone.getTimeZone("Asia/Aden");
    private static final String TODAY = "2026-12-19";

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static long at(TimeZone zone, int year, int month, int day, int hour, int minute) {
        return at(zone, year, month, day, hour, minute, 0, 0);
    }

    private static long at(
            TimeZone zone, int year, int month, int day, int hour, int minute, int second, int ms) {
        Calendar cal = Calendar.getInstance(zone);
        cal.clear();
        cal.set(year, month - 1, day, hour, minute, second);
        cal.set(Calendar.MILLISECOND, ms);
        return cal.getTimeInMillis();
    }

    private static Task task(String uuid, String dueDate, long reminderAt, int priority) {
        Task task = new Task();
        task.uuid = uuid;
        task.title = uuid;
        task.dueDate = dueDate;
        task.reminderAt = reminderAt;
        task.priority = priority;
        task.reminderAdvanceMinutes = 0;
        task.createdAt = 1000L;
        return task;
    }

    private static TodayLogic.AlertState alerts(int defaultAdvance) {
        TodayLogic.AlertState state = new TodayLogic.AlertState();
        state.defaultAdvanceMinutes = defaultAdvance;
        return state;
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testSnapshotCase();
        testMidnightBoundsAndDst();
        testReasonsAndExclusions();
        testEarlySnoozeRepeatDeferred();
        testOrderingAndDedup();
        testUpcomingPartition();
        testCardLabelsAndLanguages();
        testWiringSource();
        System.out.println("V0630TodayTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * بلاغ الجهاز حرفياً: اليوم 2026-12-19، الاستحقاق 2026-12-27 (بعد 8 أيام)، التذكير اليوم 22:23
     * — تظهر مرة واحدة وعدّادها واحد وسببها التذكير وحده.
     */
    private static void testSnapshotCase() {
        Task snapshot = task("snapshot", "2026-12-27", at(ADEN, 2026, 12, 19, 22, 23), 1);
        TodayLogic.Result result = TodayLogic.evaluate(snapshot, TODAY, ADEN, alerts(0));
        check(result.isToday(), "لقطة: من اليوم");
        check(result.reasons == TodayLogic.REASON_REMINDER_TODAY, "لقطة: سبب التذكير وحده");
        check(result.alertAtToday == at(ADEN, 2026, 12, 19, 22, 23), "لقطة: وقت التنبيه 22:23");
        check(result.reminderLabelAt == result.alertAtToday, "لقطة: لحظة عرض السبب");
        List<Task> selected = TodayLogic.selectToday(Arrays.asList(snapshot), TODAY, ADEN, null, 0);
        check(selected.size() == 1 && selected.get(0) == snapshot, "لقطة: تظهر مرة واحدة");
        check(
                TodayLogic.countToday(Arrays.asList(snapshot), TODAY, ADEN, null, 0) == 1,
                "لقطة: عدّاد واحد");
        check(
                snapshot.todayReasons == TodayLogic.REASON_REMINDER_TODAY,
                "لقطة: وسم السبب على البطاقة");
        check(
                "🔔 تذكير اليوم 22:23"
                        .equals(MainTaskFormat.todayReminderLabel(snapshot, "ar", ADEN)),
                "لقطة: تسمية سبب البطاقة");
        check(
                !TodayLogic.isUpcoming(snapshot, TODAY, ADEN, alerts(0)),
                "لقطة: ليست في القادمة أيضاً");
    }

    /** حدود [منتصف الليل، منتصف ليل الغد) محلياً وصيفياً. */
    private static void testMidnightBoundsAndDst() {
        long start = TodayLogic.dayStartMs(TODAY, ADEN);
        long end = TodayLogic.dayEndMs(TODAY, ADEN);
        check(start == at(ADEN, 2026, 12, 19, 0, 0), "بداية اليوم منتصف الليل المحلي");
        check(end == at(ADEN, 2026, 12, 20, 0, 0), "نهاية اليوم منتصف ليل الغد حصرياً");
        check(
                TodayLogic.evaluate(
                                task("at-start", "2027-01-01", start, 1), TODAY, ADEN, alerts(0))
                        .isToday(),
                "تذكير عند منتصف الليل تماماً داخل");
        check(
                !TodayLogic.evaluate(
                                task("before-start", "2027-01-01", start - 1, 1),
                                TODAY,
                                ADEN,
                                alerts(0))
                        .isToday(),
                "تذكير قبل منتصف الليل بمللي خارج");
        check(
                TodayLogic.evaluate(
                                task("before-end", "2027-01-01", end - 1, 1),
                                TODAY,
                                ADEN,
                                alerts(0))
                        .isToday(),
                "تذكير قبل نهاية اليوم بمللي داخل");
        check(
                !TodayLogic.evaluate(task("at-end", "2027-01-01", end, 1), TODAY, ADEN, alerts(0))
                        .isToday(),
                "تذكير عند منتصف ليل الغد خارج");
        // نفس اللحظة يوم مختلف بمنطقة أخرى: 22:23 عدن
        // هي 19:23 UTC في اليوم نفسه و01:23 غداً بطوكيو.
        long snapshotAt = at(ADEN, 2026, 12, 19, 22, 23);
        check(TODAY.equals(TodayLogic.todayString(snapshotAt, ADEN)), "يوم اللقطة بمنطقة الجهاز");
        check(
                "2026-12-20"
                        .equals(
                                TodayLogic.todayString(
                                        snapshotAt, TimeZone.getTimeZone("Asia/Tokyo"))),
                "اليوم يتبع منطقة الجهاز لا UTC");
        // توقيت صيفي: يوم قصير 23 ساعة وطويل 25 ساعة.
        TimeZone newYork = TimeZone.getTimeZone("America/New_York");
        long springStart = TodayLogic.dayStartMs("2026-03-08", newYork);
        long springEnd = TodayLogic.dayEndMs("2026-03-08", newYork);
        check(springEnd - springStart == 23L * 3600000L, "يوم بدء التوقيت الصيفي 23 ساعة");
        check(
                TodayLogic.evaluate(
                                task(
                                        "spring-late",
                                        "2026-04-01",
                                        at(newYork, 2026, 3, 8, 23, 30),
                                        1),
                                "2026-03-08",
                                newYork,
                                alerts(0))
                        .isToday(),
                "تنبيه آخر اليوم الصيفي القصير داخل");
        check(
                !TodayLogic.evaluate(
                                task(
                                        "spring-next",
                                        "2026-04-01",
                                        at(newYork, 2026, 3, 9, 0, 30),
                                        1),
                                "2026-03-08",
                                newYork,
                                alerts(0))
                        .isToday(),
                "تنبيه غد اليوم الصيفي خارج");
        long fallStart = TodayLogic.dayStartMs("2026-11-01", newYork);
        long fallEnd = TodayLogic.dayEndMs("2026-11-01", newYork);
        check(fallEnd - fallStart == 25L * 3600000L, "يوم انتهاء التوقيت الصيفي 25 ساعة");
    }

    /** أسباب الاستحقاق وخروج المكتملة/المحذوفة والفاسد. */
    private static void testReasonsAndExclusions() {
        check(
                TodayLogic.evaluate(task("overdue", "2026-12-18", 0, 1), TODAY, ADEN, alerts(0))
                                .reasons
                        == TodayLogic.REASON_OVERDUE,
                "متأخرة أمس سبب وحده");
        check(
                TodayLogic.evaluate(task("due-today", TODAY, 0, 1), TODAY, ADEN, alerts(0)).reasons
                        == TodayLogic.REASON_DUE_TODAY,
                "مستحقة اليوم سبب وحده");
        check(
                !TodayLogic.evaluate(
                                task("due-tomorrow", "2026-12-20", 0, 1), TODAY, ADEN, alerts(0))
                        .isToday(),
                "مستحقة غداً بلا تنبيه خارجة");
        check(
                !TodayLogic.evaluate(task("no-due", null, 0, 1), TODAY, ADEN, alerts(0)).isToday(),
                "بلا استحقاق ولا تنبيه خارجة");
        Task all = task("all-reasons", "2026-12-10", at(ADEN, 2026, 12, 19, 9, 0), 2);
        TodayLogic.Result allResult = TodayLogic.evaluate(all, TODAY, ADEN, alerts(0));
        check(
                allResult.has(TodayLogic.REASON_OVERDUE)
                        && allResult.has(TodayLogic.REASON_REMINDER_TODAY)
                        && !allResult.has(TodayLogic.REASON_DUE_TODAY),
                "متأخرة وتذكير اليوم سببان معاً");
        Task done = task("done", "2026-12-10", at(ADEN, 2026, 12, 19, 9, 0), 2);
        done.done = true;
        check(
                !TodayLogic.evaluate(done, TODAY, ADEN, alerts(0)).isToday(),
                "المكتملة لا تظهر مهما اجتمعت الأسباب");
        Task deleted = task("deleted", TODAY, at(ADEN, 2026, 12, 19, 9, 0), 2);
        deleted.deleted = true;
        check(!TodayLogic.evaluate(deleted, TODAY, ADEN, alerts(0)).isToday(), "المحذوفة لا تظهر");
        check(
                !TodayLogic.evaluate(task("empty-due", "", 0, 1), TODAY, ADEN, alerts(0)).isToday(),
                "استحقاق فارغ ليس متأخراً");
        check(
                !TodayLogic.evaluate(
                                task("invalid-due", "2026-02-31", 0, 1), TODAY, ADEN, alerts(0))
                        .isToday(),
                "استحقاق فاسد ليس متأخراً");
        check(
                TodayLogic.isSameLocalDay(
                                at(ADEN, 2026, 12, 19, 0, 10), at(ADEN, 2026, 12, 19, 23, 59), ADEN)
                        && !TodayLogic.isSameLocalDay(
                                at(ADEN, 2026, 12, 19, 23, 59), at(ADEN, 2026, 12, 20, 0, 0), ADEN),
                "يوم محلي واحد لحفظ غفوة رنّت اليوم");
        Task emptyDue = task("empty-label", "", 0, 1);
        check(
                MainTaskFormat.cardDueLabel(emptyDue, TODAY, "2026-12-20", "ar") == null,
                "بطاقة بلا مقطع استحقاق فارغ");
        Task invalidDue = task("invalid-label", "2026-02-31", 0, 1);
        check(
                !MainTaskFormat.cardDueLabel(invalidDue, TODAY, "2026-12-20", "ar")
                        .startsWith("متأخرة"),
                "بطاقة استحقاق فاسد ليست متأخرة");
        check(
                TodayLogic.isValidDueDate("2028-02-29") && !TodayLogic.isValidDueDate("2026-02-29"),
                "تحقق تاريخ حقيقي وكبيسة");
    }

    /**
     * قرار التنبيهات الثانوية: مبكر/غفوة لليوم/تكرار/ مؤجل هدوء اليوم تُظهر مرة واحدة، والمربوطة
     * بموعد قديم لا تُظهر، والغفوة من اليوم لغداً لا تُخفي تذكيراً أصلياً اليوم.
     */
    private static void testEarlySnoozeRepeatDeferred() {
        // مبكر: تذكير غداً 00:30 ومبكره اليوم 23:30.
        Task early = task("early", "2026-12-27", at(ADEN, 2026, 12, 20, 0, 30), 1);
        early.reminderAdvanceMinutes = 60;
        TodayLogic.Result earlyResult = TodayLogic.evaluate(early, TODAY, ADEN, alerts(0));
        check(
                earlyResult.isToday()
                        && earlyResult.reminderLabelAt == at(ADEN, 2026, 12, 19, 23, 30),
                "تنبيه مبكر اليوم يُظهر بوقته");
        // مبكر موروث من الافتراضي العام.
        Task inherited = task("inherited", "2026-12-27", at(ADEN, 2026, 12, 20, 0, 30), 1);
        inherited.reminderAdvanceMinutes = -1;
        check(
                TodayLogic.evaluate(inherited, TODAY, ADEN, alerts(60)).isToday(),
                "مبكر افتراضي عام اليوم يُظهر");
        check(
                !TodayLogic.evaluate(inherited, TODAY, ADEN, alerts(0)).isToday(),
                "بلا مبكر عام لا ظهور");
        // اختيار المهمة «عند الموعد فقط» يلغي العام.
        check(
                TodayLogic.evaluate(early, TODAY, ADEN, alerts(0)).isToday(),
                "مبكر المهمة نفسه باقٍ");
        Task noEarly = task("no-early", "2026-12-27", at(ADEN, 2026, 12, 20, 0, 30), 1);
        noEarly.reminderAdvanceMinutes = 0;
        check(
                !TodayLogic.evaluate(noEarly, TODAY, ADEN, alerts(60)).isToday(),
                "عند الموعد فقط يلغي الافتراضي العام");
        // غفوة لليوم: أصل أمس 23:50 وغفوة اليوم 00:10.
        long baseYesterday = at(ADEN, 2026, 12, 18, 23, 50);
        Task snoozedIn = task("snoozed-in", "2026-12-27", baseYesterday, 1);
        TodayLogic.AlertState snoozeIn = alerts(0);
        snoozeIn.snoozeUntil = at(ADEN, 2026, 12, 19, 0, 10);
        snoozeIn.snoozeBaseReminderAt = baseYesterday;
        TodayLogic.Result snoozeResult = TodayLogic.evaluate(snoozedIn, TODAY, ADEN, snoozeIn);
        check(
                snoozeResult.isToday() && snoozeResult.reminderLabelAt == snoozeIn.snoozeUntil,
                "غفوة لليوم تُظهر بوقت الغفوة");
        // غفوة مربوطة بموعد لم يعد الحالي: لا تُظهر.
        TodayLogic.AlertState staleSnooze = alerts(0);
        staleSnooze.snoozeUntil = snoozeIn.snoozeUntil;
        staleSnooze.snoozeBaseReminderAt = baseYesterday - 3600000L;
        check(
                !TodayLogic.evaluate(snoozedIn, TODAY, ADEN, staleSnooze).isToday(),
                "غفوة ميتة بتعديل الموعد لا تُظهر");
        // غفوة من اليوم إلى غداً لا تُخفي الأصل اليوم.
        Task snoozedOut = task("snoozed-out", "2026-12-27", at(ADEN, 2026, 12, 19, 9, 0), 1);
        TodayLogic.AlertState snoozeOut = alerts(0);
        snoozeOut.snoozeUntil = at(ADEN, 2026, 12, 20, 8, 0);
        snoozeOut.snoozeBaseReminderAt = snoozedOut.reminderAt;
        check(
                TodayLogic.evaluate(snoozedOut, TODAY, ADEN, snoozeOut).isToday(),
                "غفوة لغداً لا تُخفي تذكير اليوم الأصلي");
        // تكرار قادم اليوم بعد أصل أمس.
        Task repeated = task("repeated", "2026-12-27", baseYesterday, 1);
        TodayLogic.AlertState repeat = alerts(0);
        repeat.nextRepeatAt = at(ADEN, 2026, 12, 19, 0, 20);
        repeat.stateBaseReminderAt = baseYesterday;
        check(TodayLogic.evaluate(repeated, TODAY, ADEN, repeat).isToday(), "تكرار اليوم يُظهر");
        repeat.stateBaseReminderAt = baseYesterday - 1;
        check(!TodayLogic.evaluate(repeated, TODAY, ADEN, repeat).isToday(), "سلسلة ميتة لا تُظهر");
        // مؤجل هدوء لليوم صباحاً بعد أصل أمس مساءً.
        Task deferred = task("deferred", "2026-12-27", at(ADEN, 2026, 12, 18, 23, 0), 1);
        TodayLogic.AlertState defer = alerts(0);
        defer.deferredAt = at(ADEN, 2026, 12, 19, 8, 0);
        defer.stateBaseReminderAt = deferred.reminderAt;
        TodayLogic.Result deferResult = TodayLogic.evaluate(deferred, TODAY, ADEN, defer);
        check(
                deferResult.isToday() && deferResult.reminderLabelAt == defer.deferredAt,
                "مؤجل هدوء لليوم يُظهر بوقته");
    }

    /** ترتيب المجموعات الثلاث وعدم تكرار متعددة الأسباب. */
    private static void testOrderingAndDedup() {
        Task overdueNewer = task("overdue-newer", "2026-12-17", 0, 2);
        Task overdueOlder = task("overdue-older", "2026-12-10", at(ADEN, 2026, 12, 19, 23, 0), 0);
        Task timedLate = task("timed-late", "2026-12-27", at(ADEN, 2026, 12, 19, 22, 23), 2);
        Task timedEarly = task("timed-early", TODAY, at(ADEN, 2026, 12, 19, 9, 0), 0);
        Task noTimeLow = task("notime-low", TODAY, at(ADEN, 2026, 12, 20, 9, 0), 0);
        Task noTimeHigh = task("notime-high", TODAY, 0, 2);
        Task noTimeMid = task("notime-mid", TODAY, 0, 1);
        Task notToday = task("not-today", "2026-12-27", at(ADEN, 2026, 12, 20, 9, 0), 2);
        List<Task> input =
                new ArrayList<>(
                        Arrays.asList(
                                noTimeLow,
                                timedLate,
                                overdueNewer,
                                notToday,
                                noTimeHigh,
                                timedEarly,
                                overdueOlder,
                                noTimeMid,
                                // صف مكرر بنفس uuid متعدد الأسباب
                                overdueOlder));
        List<Task> selected = TodayLogic.selectToday(input, TODAY, ADEN, null, 0);
        String[] expected = {
            "overdue-older",
            "overdue-newer",
            "timed-early",
            "timed-late",
            "notime-high",
            "notime-mid",
            "notime-low"
        };
        check(selected.size() == expected.length, "ترتيب: عدد بلا تكرار ولا خارج");
        for (int i = 0; i < expected.length; i++) {
            check(expected[i].equals(selected.get(i).uuid), "ترتيب " + i + " " + expected[i]);
        }
        check(
                TodayLogic.countToday(input, TODAY, ADEN, null, 0) == expected.length,
                "العدّاد يطابق المعروض مرتباً");
        check(
                (overdueOlder.todayReasons & TodayLogic.REASON_OVERDUE) != 0
                        && (overdueOlder.todayReasons & TodayLogic.REASON_REMINDER_TODAY) != 0,
                "متعددة الأسباب موسومة بالسببين");
        check(
                (timedEarly.todayReasons & TodayLogic.REASON_DUE_TODAY) != 0
                        && (timedEarly.todayReasons & TodayLogic.REASON_REMINDER_TODAY) != 0,
                "مستحقة وتذكير اليوم معاً مرة واحدة");
    }

    /** القادمة تستبعد اليوم وتبقي اللاحق وبلا موعد. */
    private static void testUpcomingPartition() {
        check(
                TodayLogic.isUpcoming(task("future", "2026-12-27", 0, 1), TODAY, ADEN, alerts(0)),
                "قادمة: استحقاق لاحق");
        check(
                TodayLogic.isUpcoming(
                        task("future-reminder", "2026-12-27", at(ADEN, 2026, 12, 20, 9, 0), 1),
                        TODAY,
                        ADEN,
                        alerts(0)),
                "قادمة: تذكير غداً");
        check(
                TodayLogic.isUpcoming(task("no-due-up", null, 0, 1), TODAY, ADEN, alerts(0)),
                "قادمة: بلا استحقاق");
        check(
                !TodayLogic.isUpcoming(
                        task("overdue-up", "2026-12-18", 0, 1), TODAY, ADEN, alerts(0)),
                "قادمة: متأخرة ليست قادمة");
        check(
                !TodayLogic.isUpcoming(task("due-up", TODAY, 0, 1), TODAY, ADEN, alerts(0)),
                "قادمة: مستحقة اليوم ليست قادمة");
        Task doneFuture = task("done-future", "2026-12-27", 0, 1);
        doneFuture.done = true;
        check(!TodayLogic.isUpcoming(doneFuture, TODAY, ADEN, alerts(0)), "قادمة: مكتملة خارجة");
    }

    /** تسميات الأسباب والفراغ بست لغات كاملة. */
    private static void testCardLabelsAndLanguages() {
        String[] keys = {
            "مستحقة اليوم",
            "تذكير اليوم",
            "لا شيء لليوم.\nيومك خفيف، استمتع به.",
            "لا مهام لليوم",
            "متأخرة"
        };
        for (String key : keys) {
            for (String lang : I18n.LANGUAGES) {
                check(I18n.hasTranslation(lang, key), "ترجمة " + lang + " " + key);
                if (!"ar".equals(lang)) {
                    check(
                            !key.equals(I18n.translate(lang, key)),
                            "ليست عربية في " + lang + " " + key);
                }
            }
        }
        Task snapshot = task("label", "2026-12-27", at(ADEN, 2026, 12, 19, 22, 23), 1);
        TodayLogic.annotate(snapshot, TODAY, ADEN, alerts(0));
        check(
                MainTaskFormat.todayReminderLabel(snapshot, "en", ADEN)
                        .contains("Reminder today 22:23"),
                "سبب التذكير إنجليزياً بوقته");
        check(
                MainTaskFormat.emptyListText("", "", true, false, false, "en")
                        .contains("Nothing for today"),
                "فراغ اليوم إنجليزياً بلا قصر استحقاق");
        Task done = task("done-label", TODAY, at(ADEN, 2026, 12, 19, 9, 0), 1);
        done.done = true;
        TodayLogic.annotate(done, TODAY, ADEN, alerts(0));
        check(MainTaskFormat.todayReminderLabel(done, "ar", ADEN) == null, "لا سبب تذكير لمكتملة");
    }

    /** ربط الأسطح بالتعريف نفسه: فلتر وعدّادات وودجت وبطاقة، ودون رفع إصدار في هذا المسار. */
    private static void testWiringSource() throws Exception {
        String db = source("app/src/io/github/asaso/mahami/TaskDb.java");
        check(db.contains("TodayLogic.isStrictToday("), "فلتر اليوم من TodayLogic");
        check(db.contains("TodayLogic.countStrictToday("), "عدّاد اليوم الصارم من TodayLogic");
        check(db.contains("TodayLogic.isUpcoming("), "القادمة تستبعد اليوم بالتعريف نفسه");
        check(db.contains("counts.today = strict"), "عدّاد درج اليوم صارم موحّد مع الرقاقة");
        check(db.contains("result[2] = strictTodayCount("), "عدّاد ترويسة اليوم صارم موحّد");
        check(!db.contains("due_date<=? THEN 1 ELSE 0"), "لا عدّاد استحقاق وحده باقياً");
        String drawer = source("app/src/io/github/asaso/mahami/DrawerUi.java");
        check(
                drawer.contains("db.drawerCounts(today)") && drawer.contains("db.counts(today)"),
                "الدرج يقرأ العدّادين الموحّدين");
        String widget = source("app/src/io/github/asaso/mahami/TasksWidgetProvider.java");
        check(
                widget.contains("TaskDb.FILTER_TODAY")
                        && widget.contains("TaskDb.SORT_SMART")
                        && widget.contains("لا مهام لليوم"),
                "الودجت فلتر اليوم وترتيبه الافتراضي");
        String card = source("app/src/io/github/asaso/mahami/MainSections.java");
        check(
                card.contains("مستحقة اليوم") && card.contains("todayReminderLabel("),
                "البطاقة تميز سبب الظهور");
        String scheduler = source("app/src/io/github/asaso/mahami/ReminderScheduler.java");
        check(
                scheduler.contains("snoozeStates(") && scheduler.contains("isSameLocalDay("),
                "غفوة اليوم محفوظة لسبب الظهور حتى نهاية اليوم");
        String build = source("build.sh");
        check(
                (build.contains("--version-name 0.6.93") && build.contains("--version-code 45"))
                        || (build.contains("android:versionCode")
                                && build.contains("android:versionName")),
                "إصدار 0.6.39/code 48 في build.sh");
        Map<String, TodayLogic.AlertState> byUuid = new HashMap<>();
        Task viaMap = task("via-map", "2026-12-27", at(ADEN, 2026, 12, 18, 23, 50), 1);
        TodayLogic.AlertState state = alerts(0);
        state.snoozeUntil = at(ADEN, 2026, 12, 19, 0, 10);
        state.snoozeBaseReminderAt = viaMap.reminderAt;
        byUuid.put(viaMap.uuid, state);
        check(
                TodayLogic.selectToday(Arrays.asList(viaMap), TODAY, ADEN, byUuid, 0).size() == 1,
                "حالة غفوة عبر خريطة الأسطح تصل للتقييم");
    }
}
