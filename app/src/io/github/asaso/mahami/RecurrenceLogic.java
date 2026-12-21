package io.github.asaso.mahami;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.UUID;

/** منطق التكرار الخالص (قابل للاختبار على JVM). */
public final class RecurrenceLogic {
    private RecurrenceLogic() {}

    public static final String NONE = "none";
    public static final String DAILY = "daily";
    public static final String WEEKLY = "weekly";
    public static final String MONTHLY = "monthly";
    public static final String EVERY_N = "every_n";

    public static String labelAr(String recurrence, int interval) {
        return label(recurrence, interval, "ar");
    }

    /** تسمية التكرار بلغة الواجهة (ar/en/fr/es/tr/ur). */
    public static String label(String recurrence, int interval, String lang) {
        if (DAILY.equals(recurrence)) return I18n.translate(lang, "يومياً");
        if (WEEKLY.equals(recurrence)) {
            return I18n.translate(lang, "أسبوعياً");
        }
        if (MONTHLY.equals(recurrence)) {
            return I18n.translate(lang, "شهرياً");
        }
        if (EVERY_N.equals(recurrence)) {
            return String.format(
                    I18n.localeFor(lang),
                    I18n.translate(lang, "كل %s أيام"),
                    Math.max(1, interval));
        }
        return I18n.translate(lang, "بدون تكرار");
    }

    /** يزيح تاريخ yyyy-MM-dd بمقدار خطوة تكرار واحدة؛ يعيد null عند الفشل. */
    public static String advanceDate(String dueDate, String recurrence, int interval) {
        Calendar cal = parseDate(dueDate);
        if (cal == null) return null;
        advance(cal, recurrence, interval);
        return formatDate(cal);
    }

    public static long advanceTime(long epochMs, String recurrence, int interval) {
        if (epochMs <= 0) return 0;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(epochMs);
        advance(cal, recurrence, interval);
        return cal.getTimeInMillis();
    }

    private static void advance(Calendar cal, String recurrence, int interval) {
        if (DAILY.equals(recurrence)) cal.add(Calendar.DAY_OF_MONTH, 1);
        else if (WEEKLY.equals(recurrence)) cal.add(Calendar.DAY_OF_MONTH, 7);
        else if (MONTHLY.equals(recurrence)) cal.add(Calendar.MONTH, 1);
        else if (EVERY_N.equals(recurrence)) cal.add(Calendar.DAY_OF_MONTH, Math.max(1, interval));
    }

    public static Calendar parseDate(String dueDate) {
        if (dueDate == null) return null;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setLenient(false);
            Calendar cal = Calendar.getInstance();
            cal.setTime(f.parse(dueDate));
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal;
        } catch (ParseException e) {
            return null;
        }
    }

    public static String formatDate(Calendar cal) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    public static String todayString(long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        return formatDate(cal);
    }

    /**
     * يبني النسخة التالية من مهمة متكررة عند إكمالها، أو null إن لم تكن متكررة. المعرّف حتمي (مشتق
     * من معرّف الأصل وتاريخ الاستحقاق) حتى لا تتكرر النسخة عند إكمالها على جهازين أو إعادة
     * المزامنة. التاريخ يتقدم حتى يصبح مستقبلياً (اليوم أو بعده) حتى لا تولد نسخة متأخرة فوراً.
     */
    public static Task nextOccurrence(Task doneTask, long now) {
        if (doneTask == null || !doneTask.isRecurring()) return null;
        Task next = doneTask.copy();
        next.id = 0;
        String baseDue = doneTask.dueDate != null ? doneTask.dueDate : todayString(now);
        String today = todayString(now);
        String due = advanceDate(baseDue, doneTask.recurrence, doneTask.recurrenceInterval);
        int guard = 0;
        while (due != null && due.compareTo(today) < 0 && guard++ < 400) {
            due = advanceDate(due, doneTask.recurrence, doneTask.recurrenceInterval);
        }
        if (due == null) return null;
        long deltaDays = daysBetween(baseDue, due);
        next.dueDate = due;
        if (doneTask.reminderAt > 0) {
            long reminder = doneTask.reminderAt + deltaDays * 86400000L;
            // إن بقي التذكير في الماضي (مهمة متأخرة جداً) قدّمه خطوات حتى المستقبل.
            int g2 = 0;
            while (reminder <= now && g2++ < 400) {
                reminder = advanceTime(reminder, doneTask.recurrence, doneTask.recurrenceInterval);
            }
            next.reminderAt = reminder;
        }
        next.done = false;
        next.deleted = false;
        next.completedAt = 0;
        next.focusMinutes = 0;
        next.createdAt = now;
        next.updatedAt = now;
        if (next.subtasks != null) {
            for (Task.Subtask s : next.subtasks) s.done = false;
        }
        String seed =
                doneTask.uuid
                        + "|"
                        + baseDue
                        + "|"
                        + doneTask.recurrence
                        + "|"
                        + Math.max(1, doneTask.recurrenceInterval);
        next.uuid = UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8)).toString();
        return next;
    }

    public static long daysBetween(String fromDate, String toDate) {
        Calendar a = parseDate(fromDate);
        Calendar b = parseDate(toDate);
        if (a == null || b == null) return 0;
        return Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0);
    }
}
