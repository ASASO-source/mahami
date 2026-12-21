package io.github.asaso.mahami;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * تنسيق نصوص الشاشة الرئيسية: وقت نسبي، تواريخ استحقاق/تذكير، عدّادات وسطر حالة ونص القائمة الفارغة
 * (نُقل حرفياً من MainActivity في 6.2-beta؛ منطق نقي قابل لاختبار JVM، والوقت الحالي يُمرَّر).
 */
public final class MainTaskFormat {
    private MainTaskFormat() {}

    /** توافق قديم: إنجليزي/عربي فقط؛ للغات الست استخدم الصيغة التالية. */
    public static String relativeTime(long atMs, long nowMs, boolean english) {
        return RelativeTime.relative(atMs, nowMs, english ? "en" : "ar");
    }

    /** وقت نسبي بلغة الواجهة (ar/en/fr/es/tr/ur) عبر RelativeTime. */
    public static String relativeTime(long atMs, long nowMs, String lang) {
        return RelativeTime.relative(atMs, nowMs, lang);
    }

    public static String todayString(long nowMs) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(nowMs));
    }

    public static String tomorrowString(long nowMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMs);
        cal.add(Calendar.DAY_OF_YEAR, 1);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    public static String dueLabel(Task task, String today, String tomorrow, boolean english) {
        return dueLabel(task, today, tomorrow, english ? "en" : "ar");
    }

    /** تسمية الاستحقاق بلغة الواجهة (ar/en/fr/es/tr/ur). */
    public static String dueLabel(Task task, String today, String tomorrow, String lang) {
        if (task.dueDate == null || task.dueDate.trim().isEmpty()) return null;
        String prefix;
        if (task.dueDate.equals(today)) prefix = I18n.translate(lang, "اليوم");
        else if (task.dueDate.equals(tomorrow)) {
            prefix = I18n.translate(lang, "غداً");
        } else if (TodayLogic.isValidDueDate(task.dueDate)
                && task.dueDate.compareTo(today) < 0
                && !task.done) {
            prefix = I18n.translate(lang, "متأخرة");
        } else prefix = null;
        String formatted = task.dueDate;
        try {
            Date parsed = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(task.dueDate);
            formatted =
                    new SimpleDateFormat(datePattern(lang), I18n.localeFor(lang)).format(parsed);
        } catch (ParseException ignored) {
            // نبقي النص كما هو إن تعذّر تحليله.
        }
        return prefix == null ? formatted : prefix + " • " + formatted;
    }

    private static String datePattern(String lang) {
        return I18n.isRtlLanguage(lang) ? "EEEE، d MMMM yyyy" : "EEEE, d MMMM yyyy";
    }

    public static String cardDueLabel(Task task, String today, String tomorrow, boolean english) {
        return cardDueLabel(task, today, tomorrow, english ? "en" : "ar");
    }

    public static String cardDueLabel(Task task, String today, String tomorrow, String lang) {
        if (task.dueDate == null || task.dueDate.trim().isEmpty()) return null;
        if (task.dueDate.equals(today)) return I18n.translate(lang, "اليوم");
        if (task.dueDate.equals(tomorrow)) {
            return I18n.translate(lang, "غداً");
        }
        boolean overdue =
                TodayLogic.isValidDueDate(task.dueDate)
                        && task.dueDate.compareTo(today) < 0
                        && !task.done;
        String formatted = task.dueDate;
        try {
            Date parsed = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(task.dueDate);
            formatted = new SimpleDateFormat("d MMM", I18n.localeFor(lang)).format(parsed);
        } catch (ParseException ignored) {
        }
        return overdue ? I18n.translate(lang, "متأخرة") + " • " + formatted : formatted;
    }

    public static String reminderLabel(Task task, String today, String tomorrow, boolean english) {
        return reminderLabel(task, today, tomorrow, english ? "en" : "ar");
    }

    public static String reminderLabel(Task task, String today, String tomorrow, String lang) {
        if (task.reminderAt <= 0) return null;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(task.reminderAt);
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
        String time = new SimpleDateFormat("HH:mm", Locale.US).format(cal.getTime());
        if (day.equals(today)) {
            return "🔔 " + I18n.translate(lang, "اليوم") + " " + time;
        }
        if (day.equals(tomorrow)) {
            return "🔔 " + I18n.translate(lang, "غداً") + " " + time;
        }
        String date = new SimpleDateFormat("d MMM", I18n.localeFor(lang)).format(cal.getTime());
        return "🔔 " + date + " " + time;
    }

    /**
     * سبب ظهور التذكير في البطاقة: «🔔 تذكير اليوم HH:mm» بلحظة العرض من تقييم TodayLogic نفسه
     * (الأساسي إن كان اليوم، وإلا المبكر/الغفوة/ التكرار/المؤجل الذي أظهرها)، أو null إن لا سبب
     * تذكير اليوم موسوماً على المهمة.
     */
    public static String todayReminderLabel(Task task, String lang) {
        return todayReminderLabel(task, lang, java.util.TimeZone.getDefault());
    }

    public static String todayReminderLabel(Task task, String lang, java.util.TimeZone zone) {
        if (task == null
                || task.done
                || task.deleted
                || (task.todayReasons & TodayLogic.REASON_REMINDER_TODAY) == 0
                || task.todayReminderLabelAt <= 0) {
            return null;
        }
        SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.US);
        time.setTimeZone(zone == null ? java.util.TimeZone.getDefault() : zone);
        return "🔔 "
                + I18n.translate(lang, "تذكير اليوم")
                + " "
                + time.format(new Date(task.todayReminderLabelAt));
    }

    /** سطر العدّادات أعلى الشاشة. */
    public static String countersText(int[] counts, boolean english) {
        return countersText(counts, english ? "en" : "ar");
    }

    public static String countersText(int[] counts, String lang) {
        return String.format(
                I18n.localeFor(lang),
                I18n.translate(lang, "متبقية %s • مكتملة %s • اليوم %s"),
                counts[0],
                counts[1],
                counts[2]);
    }

    /** دمج العدّادات وحالة المزامنة في سطر الحالة الواحد. */
    public static String statusLine(String counters, String sync) {
        if (sync == null || sync.isEmpty()) return counters;
        return counters == null || counters.isEmpty() ? sync : counters + "  •  " + sync;
    }

    /** نص شارة غير المقروء، أو null لإخفائها. */
    public static String badgeText(int unread) {
        if (unread <= 0) return null;
        return unread > 9 ? "9+" : String.valueOf(unread);
    }

    /** نص القائمة الفارغة بحسب البحث/التصنيف/الفلتر الحالي. */
    public static String emptyListText(
            String searchText,
            String selectedCategory,
            boolean filterToday,
            boolean filterDone,
            boolean filterUpcoming) {
        return emptyListText(
                searchText, selectedCategory, filterToday, filterDone, filterUpcoming, "ar");
    }

    public static String emptyListText(
            String searchText,
            String selectedCategory,
            boolean filterToday,
            boolean filterDone,
            boolean filterUpcoming,
            String lang) {
        if (searchText != null && !searchText.trim().isEmpty()) {
            return I18n.translate(lang, "لا توجد نتائج مطابقة لبحثك.\nجرّب كلمة أخرى.");
        }
        if (selectedCategory != null && !selectedCategory.isEmpty()) {
            return String.format(
                    I18n.localeFor(lang),
                    I18n.translate(lang, "لا مهام في تصنيف «%s» هنا."),
                    I18n.translate(lang, selectedCategory));
        }
        if (filterToday) {
            // «اليوم» يشمل التذكير اليوم أيضاً، فالنص
            // لا يقصره على الاستحقاق وحده.
            return I18n.translate(lang, "لا شيء لليوم.\nيومك خفيف، استمتع به.");
        }
        if (filterDone) {
            return I18n.translate(lang, "لا توجد مهام مكتملة بعد.\nأنجز أول مهمة وستظهر هنا.");
        }
        if (filterUpcoming) {
            return I18n.translate(lang, "لا توجد مهام قادمة.\nأضف مهمة جديدة من الزر بالأسفل.");
        }
        return I18n.translate(lang, "قائمتك فارغة.\nاكتب أول مهمة في الإضافة السريعة بالأعلى.");
    }
}
