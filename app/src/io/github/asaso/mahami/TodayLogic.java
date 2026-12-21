package io.github.asaso.mahami;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * تعريف موحّد لقسم «اليوم» (إصلاح بلاغ: مهمة استحقاقها بعد 8 أيام وتذكيرها اليوم 22:23 لم تظهر في
 * فلتر «اليوم» الفارغ لأن الشرط كان الاستحقاق وحده).
 *
 * <p>«اليوم» = مهمة مفتوحة غير محذوفة تحقق سبباً واحداً على الأقل: - متأخرة: استحقاقها قبل اليوم
 * المحلي، أو - مستحقة اليوم: استحقاقها اليوم المحلي، أو - تذكير اليوم: يقع لها تنبيه اليوم المحلي
 * ولو كان استحقاقها لاحقاً أو بلا استحقاق. المكتملة والمحذوفة لا تظهر أبداً مهما اجتمعت الأسباب،
 * ومن تجمع أسباباً تظهر مرة واحدة وتُعدّ مرة واحدة.
 *
 * <p>قرار التنبيهات الثانوية (موثّق قصداً): «تذكير اليوم» يشمل أي لحظة تنبيه تقع اليوم: التذكير
 * الأساسي، أو التنبيه المبكر قبله (اختيار المهمة أو الافتراضي العام)، أو غفوة مربوطة بموعدها الأصلي
 * لحظتها اليوم، أو تكرار قادم اليوم، أو تنبيه مؤجل لنهاية ساعات الهدوء اليوم. كلها أسباب إضافية لا
 * إقصائية: الغفوة لليوم تُظهر المهمة، والغفوة من اليوم إلى غداً لا تُخفيها ما دام تذكيرها الأصلي
 * اليوم (الغفوة تؤجل التنبيه، لا تنقل انتماء اليوم)، ومثلها تأجيل الهدوء. الغفوة/حالة التكرار
 * المربوطة بموعد لم يعد موعد المهمة الحالي تُتجاهل، فتعديل التذكير يبطلها كما في الجدولة نفسها.
 *
 * <p>حدود اليوم محلية بمنطقة الجهاز: [منتصف الليل، منتصف ليل اليوم التالي) بتقويم المنطقة، فيصحّ
 * يوم التوقيت الصيفي القصير/الطويل ولا يُفترض 24 ساعة أبداً.
 *
 * <p>الترتيب الافتراضي (الذكي): المتأخرة أولاً بالأقدم استحقاقاً، ثم ذوات وقت اليوم (تنبيه اليوم)
 * بوقت أبكر تنبيه اليوم، ثم مستحقة اليوم بلا وقت تنبيه بالأولوية. فرز صريح اختاره المستخدم
 * (أولوية/تاريخ/ أحدث/يدوي) يبقى كما اختاره في TaskDb.
 *
 * <p>منطق نقي بلا Android قابل لاختبار JVM (V0630TodayTest)؛ TaskDb يجمع حالة الغفوة/التكرار من
 * مخازنها ويمررها هنا، فالفلتر وعدّاد الدرج وعدّادات الترويسة والودجت كلها من هذا التعريف وحده.
 */
public final class TodayLogic {
    private TodayLogic() {}

    /**
     * «اليوم» الصارم لرقاقة القائمة (طلب المستخدم 0.6.59): مهمة
     * اليوم فقط — استحقاقها اليوم أو تذكيرها اليوم — مكتملة أو
     * لا، ولا تظهر متأخرات أمس.
     */
    public static boolean isStrictToday(Task task, String today, TimeZone zone) {
        if (task == null || today == null) return false;
        if (today.equals(task.dueDate)) return true;
        if (task.reminderAt <= 0) return false;
        java.util.Calendar cal = java.util.Calendar.getInstance(zone);
        cal.setTimeInMillis(task.reminderAt);
        String reminderDay =
                String.format(
                        java.util.Locale.US,
                        "%04d-%02d-%02d",
                        cal.get(java.util.Calendar.YEAR),
                        cal.get(java.util.Calendar.MONTH) + 1,
                        cal.get(java.util.Calendar.DAY_OF_MONTH));
        return today.equals(reminderDay);
    }

    /** عدّ «اليوم» الصارم: نفس مهام رقاقة اليوم حرفياً، مكتملة أو لا، بلا متأخرات. */
    public static int countStrictToday(java.util.List<Task> tasks, String today, TimeZone zone) {
        if (tasks == null) return 0;
        int count = 0;
        for (Task task : tasks) {
            if (task != null && !task.deleted && isStrictToday(task, today, zone)) count++;
        }
        return count;
    }

    /** سبب ظهور: استحقاق قبل اليوم. */
    public static final int REASON_OVERDUE = 1;

    /** سبب ظهور: استحقاق اليوم. */
    public static final int REASON_DUE_TODAY = 2;

    /** سبب ظهور: تنبيه يقع اليوم. */
    public static final int REASON_REMINDER_TODAY = 4;

    /**
     * حالة تنبيهات مهمة خارج حقولها: الافتراضي العام للتنبيه المبكر، وغفوة محلية مربوطة بأصلها،
     * وحالة سلسلة تكرار/تأجيل هدوء مربوطة بأصلها. الصفر يعني غياب العنصر. يملؤها TaskDb من
     * ReminderScheduler/ ReminderTimingStore؛ الاختبارات تملؤها مباشرة.
     */
    public static final class AlertState {
        public int defaultAdvanceMinutes;
        public long snoozeUntil;
        public long snoozeBaseReminderAt;
        public long nextRepeatAt;
        public long deferredAt;
        public long stateBaseReminderAt;
    }

    /** نتيجة تقييم مهمة ليوم واحد. */
    public static final class Result {
        /** بتات REASON_*؛ صفر يعني ليست من «اليوم». */
        public int reasons;

        /** أبكر لحظة تنبيه اليوم، أو 0 إن لا تنبيه اليوم. */
        public long alertAtToday;

        /**
         * لحظة عرض سبب التذكير في البطاقة: التذكير الأساسي إن كان اليوم، وإلا أبكر تنبيه ثانوي
         * اليوم (مبكر/غفوة/تكرار/مؤجل) حتى يفسّر الظهور بوقته الحقيقي لا بموعد آخر.
         */
        public long reminderLabelAt;

        public boolean isToday() {
            return reasons != 0;
        }

        public boolean has(int reason) {
            return (reasons & reason) != 0;
        }
    }

    // ---------- حدود اليوم المحلي ----------

    /** تاريخ اليوم المحلي yyyy-MM-dd للحظة في منطقة. */
    public static String todayString(long nowMs, TimeZone zone) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        format.setTimeZone(zone == null ? TimeZone.getDefault() : zone);
        return format.format(new java.util.Date(nowMs));
    }

    /**
     * منتصف ليل يوم yyyy-MM-dd في المنطقة، أو Long.MIN_VALUE لتاريخ غير صالح. يُبنى بالتقويم لا
     * بإضافة ثابتة، فمنتصف الليل نفسه يصحّ في أيام التوقيت الصيفي.
     */
    public static long dayStartMs(String day, TimeZone zone) {
        int[] parts = parseDay(day);
        if (parts == null) return Long.MIN_VALUE;
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.clear();
        cal.set(parts[0], parts[1] - 1, parts[2], 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /**
     * منتصف ليل اليوم التالي (حدّ نهاية حصري)، أو Long.MIN_VALUE لتاريخ غير صالح. إضافة يوم تقويمي
     * فالفرق 23/24/25 ساعة بحسب التوقيت الصيفي.
     */
    public static long dayEndMs(String day, TimeZone zone) {
        long start = dayStartMs(day, zone);
        if (start == Long.MIN_VALUE) return Long.MIN_VALUE;
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(start);
        cal.add(Calendar.DAY_OF_MONTH, 1);
        return cal.getTimeInMillis();
    }

    /** هل النص تاريخ استحقاق صالح yyyy-MM-dd حقيقي؟ */
    public static boolean isValidDueDate(String dueDate) {
        return parseDay(dueDate) != null;
    }

    /** تحليل صارم yyyy-MM-dd إلى {سنة، شهر، يوم} أو null. */
    private static int[] parseDay(String day) {
        if (day == null || day.length() != 10 || day.charAt(4) != '-' || day.charAt(7) != '-') {
            return null;
        }
        for (int i = 0; i < 10; i++) {
            if (i == 4 || i == 7) continue;
            char c = day.charAt(i);
            if (c < '0' || c > '9') return null;
        }
        int year = Integer.parseInt(day.substring(0, 4));
        int month = Integer.parseInt(day.substring(5, 7));
        int date = Integer.parseInt(day.substring(8, 10));
        if (month < 1 || month > 12 || date < 1 || date > daysInMonth(year, month)) {
            return null;
        }
        return new int[] {year, month, date};
    }

    private static int daysInMonth(int year, int month) {
        switch (month) {
            case 2:
                boolean leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
                return leap ? 29 : 28;
            case 4:
            case 6:
            case 9:
            case 11:
                return 30;
            default:
                return 31;
        }
    }

    /** هل لحظتان في اليوم المحلي نفسه بمنطقة؟ */
    public static boolean isSameLocalDay(long firstMs, long secondMs, TimeZone zone) {
        return firstMs > 0
                && secondMs > 0
                && todayString(firstMs, zone).equals(todayString(secondMs, zone));
    }

    private static boolean inDay(long atMs, long startMs, long endMs) {
        return atMs >= startMs && atMs < endMs;
    }

    // ---------- التقييم ----------

    /**
     * تقييم مهمة ليوم محلي بعينه. alerts قد تكون null (لا غفوة/تكرار/افتراضي مبكر معروف) فيبقى
     * الأساسي ومبكر المهمة نفسها محسوبين من حقولها.
     */
    public static Result evaluate(Task task, String today, TimeZone zone, AlertState alerts) {
        Result result = new Result();
        if (task == null || task.done || task.deleted || !isValidDueDate(today)) {
            return result;
        }
        if (isValidDueDate(task.dueDate)) {
            int cmp = task.dueDate.compareTo(today);
            if (cmp < 0) result.reasons |= REASON_OVERDUE;
            else if (cmp == 0) result.reasons |= REASON_DUE_TODAY;
        }
        long start = dayStartMs(today, zone);
        long end = dayEndMs(today, zone);
        long earliest = 0;
        long secondaryEarliest = 0;
        boolean baseToday = task.reminderAt > 0 && inDay(task.reminderAt, start, end);
        if (baseToday) earliest = task.reminderAt;
        if (task.reminderAt > 0) {
            int advance =
                    ReminderTimingLogic.effectiveAdvanceMinutes(
                            task.reminderAdvanceMinutes,
                            alerts == null ? 0 : alerts.defaultAdvanceMinutes);
            long earlyAt = ReminderTimingLogic.earlyFireAt(task.reminderAt, advance);
            if (earlyAt > 0 && inDay(earlyAt, start, end)) {
                secondaryEarliest = earlyAt;
            }
        }
        if (alerts != null && task.reminderAt > 0) {
            // غفوة مربوطة بالموعد الحالي وحده؛ لحظتها
            // اليوم سبب ولو مضت (رنّت اليوم) أو قادمة.
            if (alerts.snoozeUntil > 0
                    && alerts.snoozeBaseReminderAt == task.reminderAt
                    && inDay(alerts.snoozeUntil, start, end)
                    && (secondaryEarliest == 0 || alerts.snoozeUntil < secondaryEarliest)) {
                secondaryEarliest = alerts.snoozeUntil;
            }
            // سلسلة تكرار/تأجيل هدوء مربوطة بالموعد
            // الحالي وحده، بنفس قاعدة إبطال الجدولة.
            if (alerts.stateBaseReminderAt == task.reminderAt) {
                long[] pending = {alerts.nextRepeatAt, alerts.deferredAt};
                for (long at : pending) {
                    if (at > 0
                            && inDay(at, start, end)
                            && (secondaryEarliest == 0 || at < secondaryEarliest)) {
                        secondaryEarliest = at;
                    }
                }
            }
        }
        if (secondaryEarliest > 0 && (earliest == 0 || secondaryEarliest < earliest)) {
            earliest = secondaryEarliest;
        }
        if (earliest > 0) {
            result.reasons |= REASON_REMINDER_TODAY;
            result.alertAtToday = earliest;
            result.reminderLabelAt = baseToday ? task.reminderAt : secondaryEarliest;
        }
        return result;
    }

    /** تقييم للحظة الآن في منطقة الجهاز/الممررة. */
    public static Result evaluateNow(Task task, long nowMs, TimeZone zone, AlertState alerts) {
        return evaluate(task, todayString(nowMs, zone), zone, alerts);
    }

    /**
     * هل المهمة «قادمة» بمعنى رقاقة القادمة؟ مفتوحة غير محذوفة ليست من «اليوم» واستحقاقها لاحق أو
     * بلا استحقاق صالح، فلا تظهر مهمة التذكير اليوم في «اليوم» و«القادمة» معاً.
     */
    public static boolean isUpcoming(Task task, String today, TimeZone zone, AlertState alerts) {
        if (task == null || task.done || task.deleted) {
            return false;
        }
        if (evaluate(task, today, zone, alerts).isToday()) {
            return false;
        }
        return !isValidDueDate(task.dueDate) || task.dueDate.compareTo(today) > 0;
    }

    // ---------- الاختيار والعدّ والترتيب ----------

    /** حالة تنبيهات مهمة من خريطة الحالات مع الافتراضي العام، نسخة لا تعدّل خريطة المستدعي. */
    public static AlertState alertStateFor(
            Task task, Map<String, AlertState> alertsByUuid, int defaultAdvanceMinutes) {
        AlertState state =
                task.uuid == null || alertsByUuid == null ? null : alertsByUuid.get(task.uuid);
        if (state == null) {
            state = new AlertState();
        }
        AlertState copy = new AlertState();
        copy.defaultAdvanceMinutes = defaultAdvanceMinutes;
        copy.snoozeUntil = state.snoozeUntil;
        copy.snoozeBaseReminderAt = state.snoozeBaseReminderAt;
        copy.nextRepeatAt = state.nextRepeatAt;
        copy.deferredAt = state.deferredAt;
        copy.stateBaseReminderAt = state.stateBaseReminderAt;
        return copy;
    }

    /**
     * كتابة نتيجة التقييم في حقول المهمة العابرة (todayReasons/todayAlertAt/todayReminderLabelAt)
     * لتعرض البطاقة سبب الظهور من التقييم نفسه الذي اختارها وعدّها، لا من حساب ثانٍ قد ينحرف.
     */
    public static Result annotate(Task task, String today, TimeZone zone, AlertState alerts) {
        Result result = evaluate(task, today, zone, alerts);
        if (task != null) {
            task.todayReasons = result.reasons;
            task.todayAlertAt = result.alertAtToday;
            task.todayReminderLabelAt = result.reminderLabelAt;
        }
        return result;
    }

    /**
     * مهام «اليوم» من قائمة مرشحين: مرة واحدة لكل مهمة مهما تعددت أسبابها أو تكرر صفها بنفس uuid،
     * مرتبة بالترتيب الافتراضي، وموسومة بأسبابها للبطاقة.
     */
    public static List<Task> selectToday(
            List<Task> candidates,
            String today,
            TimeZone zone,
            Map<String, AlertState> alertsByUuid,
            int defaultAdvanceMinutes) {
        List<Task> out = new ArrayList<>();
        Map<Task, Result> results = new HashMap<>();
        Set<String> seenUuids = new HashSet<>();
        if (candidates != null) {
            for (Task task : candidates) {
                if (task == null) continue;
                if (task.uuid != null && !task.uuid.isEmpty() && !seenUuids.add(task.uuid)) {
                    continue;
                }
                Result result =
                        annotate(
                                task,
                                today,
                                zone,
                                alertStateFor(task, alertsByUuid, defaultAdvanceMinutes));
                if (result.isToday()) {
                    out.add(task);
                    results.put(task, result);
                }
            }
        }
        sortToday(out, results);
        return out;
    }

    /**
     * عدّاد «اليوم» من المرشحين أنفسهم وبالتعريف نفسه، فلا يختلف عن عدد المعروض في الفلتر/الودجت
     * أبداً.
     */
    public static int countToday(
            List<Task> candidates,
            String today,
            TimeZone zone,
            Map<String, AlertState> alertsByUuid,
            int defaultAdvanceMinutes) {
        return selectToday(candidates, today, zone, alertsByUuid, defaultAdvanceMinutes).size();
    }

    /** مجموعة الترتيب: متأخرة، ثم بوقت اليوم، ثم بلا وقت. */
    private static int groupOf(Result result) {
        if (result.has(REASON_OVERDUE)) return 0;
        if (result.alertAtToday > 0) return 1;
        return 2;
    }

    /**
     * ترتيب قائمة «اليوم» في مكانها: متأخرة بالأقدم استحقاقاً، ثم تنبيه اليوم بوقته، ثم بلا وقت
     * بالأولوية؛ وكسر التعادل أولوية ثم أحدث إنشاء ثم uuid حتى لا يهتز الترتيب بين تحديثين.
     */
    public static void sortToday(List<Task> tasks, final Map<Task, Result> results) {
        Collections.sort(
                tasks,
                new Comparator<Task>() {
                    @Override
                    public int compare(Task a, Task b) {
                        Result ra = results.get(a);
                        Result rb = results.get(b);
                        if (ra == null) ra = new Result();
                        if (rb == null) rb = new Result();
                        int group = groupOf(ra) - groupOf(rb);
                        if (group != 0) return group;
                        if (groupOf(ra) == 0) {
                            int due =
                                    String.valueOf(a.dueDate).compareTo(String.valueOf(b.dueDate));
                            if (due != 0) return due;
                        } else if (groupOf(ra) == 1) {
                            int at = Long.compare(ra.alertAtToday, rb.alertAtToday);
                            if (at != 0) return at;
                        }
                        int priority = b.priority - a.priority;
                        if (priority != 0) return priority;
                        int created = Long.compare(b.createdAt, a.createdAt);
                        if (created != 0) return created;
                        return String.valueOf(a.uuid).compareTo(String.valueOf(b.uuid));
                    }
                });
    }
}
