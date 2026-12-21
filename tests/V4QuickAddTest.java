import io.github.asaso.mahami.QuickAddParser;
import io.github.asaso.mahami.RecurrenceLogic;
import io.github.asaso.mahami.Task;

import java.util.Calendar;

/**
 * اختبارات JVM لمحلّل الإضافة السريعة (4.0). الزمن الثابت: الجمعة 2026-12-18 الساعة 10:00 بالتوقيت
 * المحلي. التشغيل: javac -encoding UTF-8 -d /tmp/v4test \ app/src/io/github/asaso/mahami/Task.java
 * app/src/io/github/asaso/mahami/RecurrenceLogic.java \ app/src/io/github/asaso/mahami/QuickAddParser.java
 * tests/V4QuickAddTest.java ثم: java -cp /tmp/v4test V4QuickAddTest
 */
public class V4QuickAddTest {
    private static int passed = 0;
    private static long NOW;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static QuickAddParser.Result parse(String text) {
        return QuickAddParser.parse(text, NOW);
    }

    private static int reminderHour(Task t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t.reminderAt);
        return c.get(Calendar.HOUR_OF_DAY);
    }

    private static int reminderMinute(Task t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t.reminderAt);
        return c.get(Calendar.MINUTE);
    }

    public static void main(String[] args) {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 18, 10, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        NOW = cal.getTimeInMillis();
        check(cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY, "anchor is Friday");

        // 1) مثال الترويسة الكلاسيكي
        QuickAddParser.Result r = parse("اجتماع بكرة 5 مساءً أولوية عالية");
        check("اجتماع".equals(r.task.title), "title clean: اجتماع");
        check("2026-12-19".equals(r.task.dueDate), "بكرة = 2026-12-19");
        check(reminderHour(r.task) == 17 && reminderMinute(r.task) == 0, "5 مساءً = 17:00");
        check(r.task.priority == 2, "أولوية عالية");
        check(!r.uncertain, "clear input not uncertain");
        check(!r.understood.isEmpty(), "understood list filled");

        // 2) اليوم / غداً / بعد بكرة
        check("2026-12-18".equals(parse("مراجعة البريد اليوم").task.dueDate), "اليوم");
        check("2026-12-19".equals(parse("تسليم التقرير غداً").task.dueDate), "غداً");
        check("2026-12-20".equals(parse("سفر بعد بكرة").task.dueDate), "بعد بكرة");
        check("2026-12-20".equals(parse("سفر بعد غد").task.dueDate), "بعد غد");

        // 3) أسماء الأيام (الجمعة اليوم)
        check("2026-12-19".equals(parse("زيارة الأهل السبت").task.dueDate), "السبت غداً");
        check("2026-12-21".equals(parse("اجتماع الفريق يوم الاثنين").task.dueDate), "الاثنين");
        check("2026-12-18".equals(parse("صلاة الجمعة").task.dueDate), "الجمعة اليوم");
        check("2026-12-25".equals(parse("موعد الجمعة القادمة").task.dueDate), "الجمعة القادمة +7");
        check("2026-12-24".equals(parse("درس الخميس").task.dueDate), "الخميس القادم");
        check("درس".equals(parse("درس الخميس").task.title), "weekday removed from title");

        // 4) بعد ساعة/ساعتين/N
        r = parse("اتصال بأحمد بعد ساعة");
        check(r.task.reminderAt == NOW + 3600000L, "بعد ساعة reminder");
        check("اتصال بأحمد".equals(r.task.title), "بعد ساعة title");
        check(parse("دواء بعد ساعتين").task.reminderAt == NOW + 2 * 3600000L, "بعد ساعتين");
        check(parse("تنبيه بعد 3 ساعات").task.reminderAt == NOW + 3 * 3600000L, "بعد 3 ساعات");
        check(
                parse("تنبيه بعد ثلاث ساعات").task.reminderAt == NOW + 3 * 3600000L,
                "بعد ثلاث ساعات");
        check(parse("مكالمة بعد 30 دقيقة").task.reminderAt == NOW + 30 * 60000L, "بعد 30 دقيقة");
        check(parse("مكالمة بعد نصف ساعة").task.reminderAt == NOW + 30 * 60000L, "بعد نصف ساعة");
        check("2026-12-25".equals(parse("تجديد الاشتراك بعد أسبوع").task.dueDate), "بعد أسبوع");
        check("2026-12-21".equals(parse("فحص بعد 3 أيام").task.dueDate), "بعد 3 أيام");

        // 5) أوقات صباح/مساء وصيغ مختلفة
        r = parse("رياضة الساعة 7 صباحاً");
        check(reminderHour(r.task) == 7, "7 صباحاً");
        check("2026-12-19".equals(r.task.dueDate), "7 صباحاً مضت اليوم فغداً");
        r = parse("اجتماع الساعة 5:30 مساءً");
        check(reminderHour(r.task) == 17 && reminderMinute(r.task) == 30, "5:30 مساءً");
        check("2026-12-18".equals(r.task.dueDate), "5:30 مساءً اليوم");
        r = parse("موعد 17:30");
        check(reminderHour(r.task) == 17 && !r.uncertain, "17:30 clear 24h");
        r = parse("غداء الساعة 12 ظهراً");
        check(reminderHour(r.task) == 12, "12 ظهراً");
        r = parse("عشاء الساعة 8 ونصف مساءً");
        check(reminderHour(r.task) == 20 && reminderMinute(r.task) == 30, "8 ونصف مساءً");
        r = parse("اجتماع الساعة خمسة مساءً");
        check(reminderHour(r.task) == 17, "الساعة خمسة مساءً");

        // 6) غموض الوقت
        r = parse("اجتماع الساعة 5");
        check(r.uncertain, "الساعة 5 بلا صباح/مساء غير مؤكد");
        check(reminderHour(r.task) == 17, "تخمين 5 مساءً (أقرب وقوع)");
        r = parse("موعد 5:30");
        check(r.uncertain, "5:30 مجردة غير مؤكدة");
        r = parse("زيارة بكرة صباحاً");
        check(r.uncertain && reminderHour(r.task) == 9, "صباحاً وحدها تقريبية 9");
        check("2026-12-19".equals(r.task.dueDate), "بكرة صباحاً تاريخ");

        // 7) أولويات
        check(parse("تقرير مهم").task.priority == 2, "مهم = عالية");
        check("تقرير".equals(parse("تقرير مهم").task.title), "مهم removed");
        check(parse("مهمة تنظيف المكتب").task.priority == 1, "مهمة (اسم) ليست أولوية");
        check(parse("شراء حليب أولوية منخفضة").task.priority == 0, "أولوية منخفضة");
        check(parse("رد على البريد أولوية متوسطة").task.priority == 1, "أولوية متوسطة");
        check(parse("إصلاح عاجل").task.priority == 2, "عاجل = عالية");

        // 8) تكرار
        r = parse("رياضة كل يوم 7 صباحاً");
        check(RecurrenceLogic.DAILY.equals(r.task.recurrence), "كل يوم daily");
        check(reminderHour(r.task) == 7, "كل يوم 7 صباحاً");
        check("رياضة".equals(r.task.title), "recurrence title clean");
        check(RecurrenceLogic.DAILY.equals(parse("قراءة يومياً").task.recurrence), "يومياً");
        check(RecurrenceLogic.WEEKLY.equals(parse("اجتماع كل أسبوع").task.recurrence), "كل أسبوع");
        check(RecurrenceLogic.WEEKLY.equals(parse("مراجعة أسبوعياً").task.recurrence), "أسبوعياً");
        check(
                RecurrenceLogic.MONTHLY.equals(parse("دفع الإيجار كل شهر").task.recurrence),
                "كل شهر");
        r = parse("سقي النباتات كل 3 أيام");
        check(
                RecurrenceLogic.EVERY_N.equals(r.task.recurrence) && r.task.recurrenceInterval == 3,
                "كل 3 أيام");
        r = parse("فيتامين كل يومين");
        check(
                RecurrenceLogic.EVERY_N.equals(r.task.recurrence) && r.task.recurrenceInterval == 2,
                "كل يومين");
        check(parse("قراءة يومياً").task.dueDate != null, "recurring gets due date");

        // 9) تصنيف ووسوم
        r = parse("تسليم المشروع تصنيف شغل");
        check("شغل".equals(r.task.category), "تصنيف شغل");
        check("تسليم المشروع".equals(r.task.title), "category removed from title");
        check("دراسة".equals(parse("مذاكرة رياضيات #دراسة").task.category), "#دراسة category");
        check("صحة".equals(parse("حجز طبيب تصنيف: صحة").task.category), "تصنيف: صحة");
        check("".equals(parse("شراء خبز من السوق").task.category), "no category by default");
        r = parse("قراءة كتاب #تطوير");
        check("#تطوير".equals(r.task.tags), "tag extracted");
        check("قراءة كتاب".equals(r.task.title), "tag removed from title");

        // 10) أرقام مشرقية
        r = parse("اجتماع بكرة ٥ مساءً");
        check(reminderHour(r.task) == 17, "٥ مساءً eastern digits");
        r = parse("موعد الساعة ٩:٣٠ صباحاً غداً");
        check(reminderHour(r.task) == 9 && reminderMinute(r.task) == 30, "٩:٣٠ eastern");
        check(parse("تنبيه بعد ٢ ساعة").task.reminderAt == NOW + 2 * 3600000L, "٢ ساعة eastern");
        r = parse("رياضة كل ٣ أيام");
        check(r.task.recurrenceInterval == 3, "٣ أيام eastern");

        // 11) عنوان نظيف وحالات حدّية
        r = parse("ذكرني أتصل بأمي بعد ساعة");
        check("أتصل بأمي".equals(r.task.title), "ذكرني stripped");
        r = parse("شراء حليب وخبز");
        check(
                "شراء حليب وخبز".equals(r.task.title) && r.understood.isEmpty() && !r.uncertain,
                "plain title untouched");
        check(r.task.dueDate == null && r.task.reminderAt == 0, "plain title no dates");
        r = parse("اجتماع يوم الاثنين القادم الساعة 9 صباحاً أولوية عالية تصنيف شغل");
        check("اجتماع".equals(r.task.title), "combined title");
        check(
                "2026-12-21".equals(r.task.dueDate) && reminderHour(r.task) == 9,
                "combined date+time");
        check(r.task.priority == 2 && "شغل".equals(r.task.category), "combined prio+cat");
        check(r.understood.size() >= 3, "combined understood >= 3");
        r = parse("بكرة");
        check(r.uncertain, "date only, no title = uncertain");
        r = parse("");
        check(r.uncertain, "empty uncertain");

        System.out.println("\nنجح " + passed + " اختباراً");
    }
}
