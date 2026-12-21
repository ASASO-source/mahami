import io.github.asaso.mahami.QuickAddParser;
import io.github.asaso.mahami.RecurrenceLogic;
import io.github.asaso.mahami.Task;

import java.util.Calendar;

/**
 * اختبارات JVM لتوسيع العامية في محلل الإضافة السريعة (5.0). الزمن الثابت: الجمعة 2026-12-18 الساعة
 * 10:00 بالتوقيت المحلي. التشغيل: javac -encoding UTF-8 -d /tmp/v5test \
 * app/src/io/github/asaso/mahami/Task.java app/src/io/github/asaso/mahami/RecurrenceLogic.java \
 * app/src/io/github/asaso/mahami/QuickAddParser.java tests/V5DialectTest.java ثم: java -cp /tmp/v5test
 * V5DialectTest
 */
public class V5DialectTest {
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

    private static int hour(Task t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t.reminderAt);
        return c.get(Calendar.HOUR_OF_DAY);
    }

    private static int minute(Task t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t.reminderAt);
        return c.get(Calendar.MINUTE);
    }

    private static void checkTime(String text, String due, int h, int min) {
        QuickAddParser.Result r = parse(text);
        check(
                due.equals(r.task.dueDate) && hour(r.task) == h && minute(r.task) == min,
                text
                        + " = "
                        + due
                        + " "
                        + h
                        + ":"
                        + (min < 10 ? "0" : "")
                        + min
                        + " (got "
                        + r.task.dueDate
                        + " "
                        + hour(r.task)
                        + ":"
                        + minute(r.task)
                        + ")");
    }

    public static void main(String[] args) {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 18, 10, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        NOW = cal.getTimeInMillis();
        check(cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY, "anchor is Friday");

        // 1) بكره وأخواتها
        check("2026-12-19".equals(parse("اجتماع بكره").task.dueDate), "بكره");
        check("2026-12-19".equals(parse("اجتماع بكرا").task.dueDate), "بكرا");
        check("2026-12-19".equals(parse("اجتماع بكرة").task.dueDate), "بكرة");
        check("2026-12-20".equals(parse("سفر بعد بكرا").task.dueDate), "بعد بكرا");
        check("2026-12-20".equals(parse("سفر بعد بكره").task.dueDate), "بعد بكره");
        check("2026-12-20".equals(parse("سفر بعد بكرة").task.dueDate), "بعد بكرة");
        check("2026-12-19".equals(parse("اجتماع غدوة").task.dueDate), "غدوة");
        check("2026-12-18".equals(parse("اجتماع النهارده").task.dueDate), "النهارده");
        check("اجتماع".equals(parse("اجتماع بكره").task.title), "بكره removed from title");

        // 2) الليلة وأجزاء اليوم التقريبية (غير مؤكدة = معاينة)
        QuickAddParser.Result r = parse("سهرة الليلة");
        checkTime("سهرة الليلة", "2026-12-18", 21, 0);
        check(r.uncertain, "الليلة تقريبية غير مؤكدة");
        check("سهرة".equals(r.task.title), "الليلة removed from title");
        checkTime("سهرة الليله", "2026-12-18", 21, 0);
        r = parse("عشاء الليلة الساعة تسعة");
        checkTime("عشاء الليلة الساعة تسعة", "2026-12-18", 21, 0);
        check(!r.uncertain, "الليلة + ساعة صريحة محسومة");
        checkTime("اجتماع العصر", "2026-12-18", 16, 0);
        check(parse("اجتماع العصر").uncertain, "العصر تقريبي غير مؤكد");
        checkTime("اجتماع بكره العصر", "2026-12-19", 16, 0);
        checkTime("زيارة المغرب", "2026-12-18", 18, 0);
        checkTime("مكالمة بعد العشا", "2026-12-18", 20, 30);
        checkTime("مكالمة بعد العشاء", "2026-12-18", 20, 30);
        checkTime("عشاء مع الأهل العشا", "2026-12-18", 20, 0);
        checkTime("رياضة بكره الصبح", "2026-12-19", 9, 0);
        checkTime("رياضة بكره الصباح", "2026-12-19", 9, 0);
        checkTime("غداء الظهر", "2026-12-18", 12, 0);
        checkTime("اجتماع بعد الظهر", "2026-12-18", 13, 0);
        checkTime("تسليم آخر النهار", "2026-12-18", 17, 30);
        checkTime("تمرين بكره بدري", "2026-12-19", 7, 0);
        checkTime("صلاة الفجر بكره", "2026-12-19", 5, 0);
        checkTime("سهرة نص الليل", "2026-12-19", 0, 0);
        check(
                "اجتماع".equals(parse("اجتماع بكره العصر").task.title),
                "date+part removed from title");

        // 3) نهاية الأسبوع = أقرب جمعة (اليوم جمعة) وغير مؤكدة
        r = parse("رحلة نهاية الأسبوع");
        check("2026-12-18".equals(r.task.dueDate), "نهاية الأسبوع = أقرب جمعة (اليوم)");
        check(r.uncertain, "نهاية الأسبوع غير مؤكدة للمعاينة");
        check("رحلة".equals(r.task.title), "نهاية الأسبوع removed from title");
        check(
                "2026-12-25".equals(parse("رحلة نهاية الأسبوع الجاي").task.dueDate),
                "نهاية الأسبوع الجاي = الجمعة التالية");
        check(
                "2026-12-18".equals(parse("رحلة آخر الأسبوع").task.dueDate),
                "آخر الأسبوع = أقرب جمعة");

        // 4) أول/آخر الشهر
        check(
                "2027-01-01".equals(parse("دفع الإيجار أول الشهر").task.dueDate),
                "أول الشهر = أول الشهر التالي");
        check("2027-01-01".equals(parse("دفع الإيجار بداية الشهر").task.dueDate), "بداية الشهر");
        check("2026-12-31".equals(parse("تقرير آخر الشهر").task.dueDate), "آخر الشهر");
        check("2026-12-31".equals(parse("تقرير نهاية الشهر").task.dueDate), "نهاية الشهر");
        check("2027-01-31".equals(parse("تقرير آخر الشهر الجاي").task.dueDate), "آخر الشهر الجاي");

        // 5) كل <يوم>: تكرار أسبوعي يبدأ من أقرب يوم مطابق
        r = parse("رياضة كل جمعة");
        check(RecurrenceLogic.WEEKLY.equals(r.task.recurrence), "كل جمعة weekly");
        check("2026-12-18".equals(r.task.dueDate), "كل جمعة تبدأ اليوم (جمعة)");
        check("رياضة".equals(r.task.title), "كل جمعة removed from title");
        r = parse("زيارة الأهل كل سبت");
        check(
                RecurrenceLogic.WEEKLY.equals(r.task.recurrence)
                        && "2026-12-19".equals(r.task.dueDate),
                "كل سبت من غداً");
        r = parse("اجتماع كل يوم اثنين");
        check(
                RecurrenceLogic.WEEKLY.equals(r.task.recurrence)
                        && "2026-12-21".equals(r.task.dueDate),
                "كل يوم اثنين");
        r = parse("درس كل يوم الأحد");
        check(
                RecurrenceLogic.WEEKLY.equals(r.task.recurrence)
                        && "2026-12-20".equals(r.task.dueDate)
                        && !r.uncertain,
                "كل يوم الأحد محسومة");
        r = parse("درس كل أحد");
        check(
                RecurrenceLogic.WEEKLY.equals(r.task.recurrence) && r.uncertain,
                "كل أحد غامضة (كل شخص/يوم الأحد) للمعاينة");
        r = parse("رياضة كل سبت الصبح");
        check(
                RecurrenceLogic.WEEKLY.equals(r.task.recurrence)
                        && "2026-12-19".equals(r.task.dueDate)
                        && hour(r.task) == 9,
                "كل سبت الصبح");
        r = parse("مراجعة كل أسبوعين");
        check(
                RecurrenceLogic.EVERY_N.equals(r.task.recurrence)
                        && r.task.recurrenceInterval == 14,
                "كل أسبوعين = كل 14 يوماً");

        // 6) بعد يومين/ثلاثة أيام/أسبوع، الأسبوع/الشهر الجاي
        check("2026-12-20".equals(parse("فحص بعد يومين").task.dueDate), "بعد يومين");
        check("2026-12-21".equals(parse("فحص بعد ثلاثة أيام").task.dueDate), "بعد ثلاثة أيام");
        check("2026-12-21".equals(parse("فحص بعد تلات أيام").task.dueDate), "بعد تلات أيام");
        check("2026-12-19".equals(parse("فحص بعد يوم").task.dueDate), "بعد يوم");
        check("2026-12-25".equals(parse("تجديد بعد أسبوع").task.dueDate), "بعد أسبوع");
        check("2027-01-01".equals(parse("تجديد بعد أسبوعين").task.dueDate), "بعد أسبوعين");
        r = parse("اجتماع الأسبوع الجاي");
        check("2026-12-25".equals(r.task.dueDate), "الأسبوع الجاي = +7 أيام");
        check(r.uncertain, "الأسبوع الجاي غير مؤكد للمعاينة");
        check(
                "2026-12-25".equals(parse("اجتماع الأسبوع القادم").task.dueDate),
                "الأسبوع القادم = +7");
        check(
                "2027-01-18".equals(parse("سفر الشهر الجاي").task.dueDate),
                "الشهر الجاي = نفس اليوم من الشهر التالي");
        check("2027-01-18".equals(parse("سفر بعد شهر").task.dueDate), "بعد شهر");
        check(
                "اجتماع".equals(parse("اجتماع الأسبوع الجاي").task.title),
                "الأسبوع الجاي removed from title");

        // 7) إزاحات عامية
        check(parse("اتصال كمان ساعة").task.reminderAt == NOW + 3600000L, "كمان ساعة");
        check(parse("تنبيه بعد ربع ساعة").task.reminderAt == NOW + 15 * 60000L, "بعد ربع ساعة");
        check(parse("تنبيه بعد ساعة ونص").task.reminderAt == NOW + 90 * 60000L, "بعد ساعة ونص");
        check(parse("تنبيه بعد نص ساعة").task.reminderAt == NOW + 30 * 60000L, "بعد نص ساعة");

        // 8) الساعة بالعامية: ونص/وربع/إلا ربع/وتلت/وخمسة
        r = parse("اجتماع خمسة ونص");
        check(hour(r.task) == 17 && minute(r.task) == 30, "خمسة ونص = 17:30 تخميناً");
        check(r.uncertain, "خمسة ونص بلا صباح/مساء غير مؤكدة");
        check("اجتماع".equals(r.task.title), "خمسة ونص removed from title");
        r = parse("اجتماع الساعة خمسة ونص مساءً");
        check(
                hour(r.task) == 17 && minute(r.task) == 30 && !r.uncertain,
                "الساعة خمسة ونص مساءً محسومة");
        r = parse("موعد سبعة إلا ربع المغرب");
        check(
                hour(r.task) == 18 && minute(r.task) == 45 && !r.uncertain,
                "سبعة إلا ربع المغرب = 18:45");
        r = parse("موعد سبعة إلا ربع");
        check(
                hour(r.task) == 18 && minute(r.task) == 45 && r.uncertain,
                "سبعة إلا ربع مجردة = 18:45 تخميناً غير مؤكد");
        checkTime("اجتماع خمسة وربع العصر", "2026-12-18", 17, 15);
        r = parse("اجتماع خمسة إلا خمسة مساءً");
        check(hour(r.task) == 16 && minute(r.task) == 55, "خمسة إلا خمسة = 16:55");
        r = parse("اجتماع خمسة وخمسة مساءً");
        check(hour(r.task) == 17 && minute(r.task) == 5, "خمسة وخمسة = 17:05");
        r = parse("اجتماع خمسة وتلت مساءً");
        check(hour(r.task) == 17 && minute(r.task) == 20, "خمسة وتلت = 17:20");
        r = parse("اجتماع خمسة إلا تلت مساءً");
        check(hour(r.task) == 16 && minute(r.task) == 40, "خمسة إلا تلت = 16:40");
        r = parse("غداء واحدة إلا ربع مساءً");
        check(hour(r.task) == 12 && minute(r.task) == 45, "واحدة إلا ربع مساءً = 12:45");
        checkTime("غداء اتناشر الضهر", "2026-12-18", 12, 0);
        checkTime("سهرة اتناشر بالليل", "2026-12-19", 0, 0);
        checkTime("مناوبة واحدة بالليل", "2026-12-19", 1, 0);
        checkTime("فيلم تسعة بالليل", "2026-12-18", 21, 0);
        checkTime("رياضة خمسة الصبح", "2026-12-19", 5, 0);
        checkTime("اجتماع حداشر الصبح", "2026-12-18", 11, 0);
        r = parse("اجتماع على خمسة ونص مساءً");
        check(
                hour(r.task) == 17 && minute(r.task) == 30 && "اجتماع".equals(r.task.title),
                "على خمسة ونص مساءً");
        r = parse("اجتماع بكره العصر الساعة خمسة");
        check(
                "2026-12-19".equals(r.task.dueDate) && hour(r.task) == 17 && !r.uncertain,
                "بكره العصر الساعة خمسة = غداً 17:00 محسومة");
        check("اجتماع".equals(r.task.title), "العصر+الساعة removed from title");

        // 9) ذكرني وصيغها
        check("أشتري حليب".equals(parse("ذكرني أشتري حليب بكره").task.title), "ذكرني + فعل");
        check("شراء الحليب".equals(parse("فكرني بشراء الحليب بكره").task.title), "فكرني بـ");
        check("أتصل بأمي".equals(parse("نبهني أن أتصل بأمي بعد ساعة").task.title), "نبهني أن");
        check("أتصل بأمي".equals(parse("ذكرني إني أتصل بأمي بعد ساعة").task.title), "ذكرني إني");
        check("تشتري خبز".equals(parse("ما تنساش تشتري خبز بكره").task.title), "ما تنساش");
        check("تشتري خبز".equals(parse("متنساش تشتري خبز بكره").task.title), "متنساش");
        check("اشتري حليب".equals(parse("اشتري حليب ذكرني بكره").task.title), "ذكرني في المنتصف");
        check(
                "2026-12-19".equals(parse("اشتري حليب ذكرني بكره").task.dueDate),
                "ذكرني في المنتصف لا يفسد بكره");

        // 10) أولوية عامية ونفيها
        r = parse("تقرير مهم جداً");
        check(r.task.priority == 2 && "تقرير".equals(r.task.title), "مهم جداً");
        check(parse("رد ضروري").task.priority == 2, "ضروري = عالية");
        r = parse("طلب مستعجل");
        check(r.task.priority == 2 && "طلب".equals(r.task.title), "مستعجل = عالية");
        check(parse("مهمة مستعجلة").task.priority == 2, "مستعجلة = عالية");
        check(parse("تقرير مهم أوي").task.priority == 2, "مهم أوي = عالية");
        r = parse("شراء حليب مش مهم");
        check(r.task.priority == 0 && "شراء حليب".equals(r.task.title), "مش مهم = منخفضة لا عالية");
        check(parse("شراء حليب مو مستعجل").task.priority == 0, "مو مستعجل = منخفضة");

        // 11) تركيبات كاملة
        r = parse("فكرني أراجع التقرير بكره العصر مهم جداً");
        check("أراجع التقرير".equals(r.task.title), "combined dialect title");
        check(
                "2026-12-19".equals(r.task.dueDate) && hour(r.task) == 16,
                "combined dialect date+part");
        check(r.task.priority == 2 && r.uncertain, "combined dialect priority + approx uncertain");
        r = parse("اجتماع الفريق يوم الاثنين الجاي الساعة عشرة الصبح");
        check(
                "2026-12-21".equals(r.task.dueDate) && hour(r.task) == 10 && !r.uncertain,
                "الاثنين الجاي عشرة الصبح");
        check("اجتماع الفريق".equals(r.task.title), "combined weekday title");

        System.out.println("\nنجح " + passed + " اختباراً");
    }
}
