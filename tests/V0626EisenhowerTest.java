import io.github.asaso.mahami.EisenhowerLogic;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * اختبارات JVM لمنطق مصفوفة آيزنهاور 0.6.26: اشتقاق الأرباع الأربعة من الأولوية والاستحقاق فقط (مهم
 * = عالية فقط لأن المتوسطة افتراضية، عاجل = اليوم/متأخر)، استبعاد المكتملة/ المحذوفة/المكررة بمعرّف
 * واحد، وترتيب داخل الربع بالأقرب استحقاقاً ثم أولوية. العرض والإكمال من البطاقة على الجهاز.
 */
public class V0626EisenhowerTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    /** ظهر 2026-12-19 بتوقيت ثابت حتى لا يهتز «اليوم» عند منتصف الليل. */
    private static long now() {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Aden"));
        cal.set(2026, Calendar.DECEMBER, 19, 12, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static Task task(String uuid, String title, int priority, String dueDate) {
        Task task = new Task();
        task.uuid = uuid;
        task.title = title;
        task.priority = priority;
        task.dueDate = dueDate;
        task.createdAt = 1000;
        return task;
    }

    public static void main(String[] args) {
        // اليوم المحلي عند now() قد يختلف بمنطقة JVM؛ نشتق التواريخ
        // من نفس قاعدة المنطق (RecurrenceLogic.todayString ضمنياً)
        // عبر مهمة مرجعية: نثبّت منطقة JVM أولاً.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Aden"));
        long now = now();
        String today = "2026-12-19";
        String yesterday = "2026-12-18";
        String tomorrow = "2026-12-20";

        // ---------- «مهم»: عالية فقط، المتوسطة افتراضية ----------
        check(EisenhowerLogic.isImportant(task("a", "x", 2, null)), "عالية = مهم");
        check(!EisenhowerLogic.isImportant(task("a", "x", 1, null)), "متوسطة (افتراضية) ليست مهمة");
        check(!EisenhowerLogic.isImportant(task("a", "x", 0, null)), "منخفضة ليست مهمة");
        check(
                EisenhowerLogic.isImportant(task("a", "x", 5, null)),
                "أولوية واردة فوق 2 تُعامل كعالية");
        check(
                !EisenhowerLogic.isImportant(task("a", "x", -1, null)),
                "أولوية سالبة واردة ليست مهمة");
        check(!EisenhowerLogic.isImportant(null), "null ليس مهماً");

        // ---------- «عاجل»: اليوم/متأخر فقط ----------
        check(EisenhowerLogic.isUrgent(task("a", "x", 1, today), now), "استحقاق اليوم عاجل");
        check(EisenhowerLogic.isUrgent(task("a", "x", 1, yesterday), now), "متأخر عاجل");
        check(EisenhowerLogic.isUrgent(task("a", "x", 1, "2020-01-01"), now), "متأخر قديم عاجل");
        check(!EisenhowerLogic.isUrgent(task("a", "x", 1, tomorrow), now), "غداً ليس عاجلاً بعد");
        check(!EisenhowerLogic.isUrgent(task("a", "x", 1, null), now), "بلا تاريخ ليس عاجلاً");
        check(!EisenhowerLogic.isUrgent(task("a", "x", 1, ""), now), "تاريخ فارغ ليس عاجلاً");
        check(
                !EisenhowerLogic.isUrgent(task("a", "x", 1, "2026-13-40"), now),
                "تاريخ فاسد ليس عاجلاً");
        check(
                !EisenhowerLogic.isUrgent(task("a", "x", 1, "19-12-2026"), now),
                "صيغة تاريخ غريبة ليست عاجلة");
        Task reminderOnly = task("a", "x", 1, tomorrow);
        reminderOnly.reminderAt = now;
        check(
                EisenhowerLogic.isUrgent(reminderOnly, now),
                "تذكير اليوم وحده يجعلها عاجلة (تعريف اليوم الموحّد)");
        check(!EisenhowerLogic.isUrgent(null, now), "null ليس عاجلاً");

        // ---------- الأرباع الأربعة ----------
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 2, today), now)
                        == EisenhowerLogic.Quadrant.DO_FIRST,
                "عالية + اليوم = مهم وعاجل");
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 2, yesterday), now)
                        == EisenhowerLogic.Quadrant.DO_FIRST,
                "عالية + متأخرة = مهم وعاجل");
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 2, tomorrow), now)
                        == EisenhowerLogic.Quadrant.SCHEDULE,
                "عالية + غداً = مهم غير عاجل");
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 2, null), now)
                        == EisenhowerLogic.Quadrant.SCHEDULE,
                "عالية بلا تاريخ = مهم غير عاجل");
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 1, today), now)
                        == EisenhowerLogic.Quadrant.DELEGATE,
                "متوسطة + اليوم = عاجل غير مهم");
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 0, yesterday), now)
                        == EisenhowerLogic.Quadrant.DELEGATE,
                "منخفضة متأخرة = عاجل غير مهم");
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 1, tomorrow), now)
                        == EisenhowerLogic.Quadrant.ELIMINATE,
                "متوسطة + غداً = غير مهم وغير عاجل");
        check(
                EisenhowerLogic.quadrantOf(task("a", "x", 0, null), now)
                        == EisenhowerLogic.Quadrant.ELIMINATE,
                "منخفضة بلا تاريخ = غير مهم وغير عاجل");

        // ---------- مفتوحة فقط ----------
        Task done = task("a", "x", 2, today);
        done.done = true;
        check(
                EisenhowerLogic.quadrantOf(done, now) == null,
                "مكتملة خارج المصفوفة مهما كانت أولويتها/موعدها");
        Task deleted = task("a", "x", 2, today);
        deleted.deleted = true;
        check(EisenhowerLogic.quadrantOf(deleted, now) == null, "محذوفة ناعماً خارج المصفوفة");
        check(EisenhowerLogic.quadrantOf(null, now) == null, "null خارج المصفوفة");

        // ---------- المصفوفة: أربع بطاقات دائماً، عدّادات، تفريد ----------
        List<Task> tasks = new ArrayList<Task>();
        tasks.add(task("u1", "حمراء", 2, today));
        tasks.add(task("u2", "مجدولة", 2, tomorrow));
        tasks.add(task("u3", "عاجلة", 1, yesterday));
        tasks.add(task("u4", "هادئة", 0, null));
        tasks.add(task("u1", "حمراء مكررة العرض", 2, today));
        Task doneInList = task("u5", "منجزة", 2, today);
        doneInList.done = true;
        tasks.add(doneInList);
        tasks.add(null);
        List<EisenhowerLogic.QuadrantCard> matrix = EisenhowerLogic.matrix(tasks, now);
        check(matrix.size() == 4, "أربع بطاقات دائماً");
        check(
                matrix.get(0).quadrant == EisenhowerLogic.Quadrant.DO_FIRST
                        && matrix.get(1).quadrant == EisenhowerLogic.Quadrant.SCHEDULE
                        && matrix.get(2).quadrant == EisenhowerLogic.Quadrant.DELEGATE
                        && matrix.get(3).quadrant == EisenhowerLogic.Quadrant.ELIMINATE,
                "ترتيب العرض: مهم وعاجل، مهم، عاجل، لا هذا ولا ذاك");
        check(matrix.get(0).count() == 1, "نفس uuid مرتين بطاقة واحدة لا بطاقتين");
        check(
                matrix.get(1).count() == 1
                        && matrix.get(2).count() == 1
                        && matrix.get(3).count() == 1,
                "عدّاد كل ربع");
        check(
                EisenhowerLogic.totalOpen(matrix) == 4,
                "المجموع المفتوح يستبعد المكتملة والمكررة وnull");
        check(
                EisenhowerLogic.matrix(null, now).size() == 4
                        && EisenhowerLogic.totalOpen(EisenhowerLogic.matrix(null, now)) == 0,
                "قائمة null = أربع بطاقات فارغة لا انهيار");
        check(EisenhowerLogic.totalOpen(null) == 0, "مجموع مصفوفة null صفر");

        // ---------- ترتيب داخل الربع: استحقاق ثم أولوية ----------
        List<Task> order = new ArrayList<Task>();
        Task noDateHigh = task("o1", "بلا تاريخ عالية", 2, null);
        Task tomorrowHigh = task("o2", "غداً عالية", 2, tomorrow);
        Task todayHigh = task("o3", "اليوم عالية", 2, today);
        Task overdueHigh = task("o4", "متأخرة عالية", 2, yesterday);
        order.add(noDateHigh);
        order.add(tomorrowHigh);
        order.add(todayHigh);
        order.add(overdueHigh);
        List<Task> scheduled = EisenhowerLogic.matrix(order, now).get(1).tasks;
        // اليوم/متأخرة في DO_FIRST، وغداً/بلا تاريخ في SCHEDULE
        check(
                scheduled.size() == 2
                        && scheduled.get(0) == tomorrowHigh
                        && scheduled.get(1) == noDateHigh,
                "داخل الربع: الأقرب استحقاقاً أولاً وبلا تاريخ أخيراً");
        List<Task> doFirst = EisenhowerLogic.matrix(order, now).get(0).tasks;
        check(
                doFirst.size() == 2 && doFirst.get(0) == overdueHigh && doFirst.get(1) == todayHigh,
                "المتأخرة قبل مستحقة اليوم");

        // نفس الاستحقاق: أولوية أعلى أولاً (ربع عاجل غير مهم)
        List<Task> sameDue = new ArrayList<Task>();
        Task lowToday = task("s1", "منخفضة اليوم", 0, today);
        Task midToday = task("s2", "متوسطة اليوم", 1, today);
        sameDue.add(lowToday);
        sameDue.add(midToday);
        List<Task> delegate = EisenhowerLogic.matrix(sameDue, now).get(2).tasks;
        check(
                delegate.get(0) == midToday && delegate.get(1) == lowToday,
                "تساوي الاستحقاق: الأولوية الأعلى أولاً");

        // حتمية كاملة: تذكير ثم إنشاء ثم عنوان
        List<Task> ties = new ArrayList<Task>();
        Task laterReminder = task("t1", "أ", 1, today);
        laterReminder.reminderAt = now + 3600000L;
        Task soonerReminder = task("t2", "ب", 1, today);
        soonerReminder.reminderAt = now + 60000L;
        Task noReminder = task("t3", "ج", 1, today);
        ties.add(noReminder);
        ties.add(laterReminder);
        ties.add(soonerReminder);
        List<Task> tieOrder = EisenhowerLogic.matrix(ties, now).get(2).tasks;
        check(
                tieOrder.get(0) == soonerReminder
                        && tieOrder.get(1) == laterReminder
                        && tieOrder.get(2) == noReminder,
                "تساوي الاستحقاق والأولوية: التذكير الأقرب ثم بلا تذكير");

        // ---------- مفاتيح/تسميات ثابتة للواجهة وحالة الطيّ ----------
        check(
                EisenhowerLogic.Quadrant.fromKey("do_first") == EisenhowerLogic.Quadrant.DO_FIRST,
                "من مفتاح ثابت");
        check(
                EisenhowerLogic.Quadrant.fromKey("nope") == null
                        && EisenhowerLogic.Quadrant.fromKey(null) == null,
                "مفتاح غريب/null يعيد null");
        check(
                EisenhowerLogic.Quadrant.DO_FIRST.important()
                        && EisenhowerLogic.Quadrant.DO_FIRST.urgent()
                        && EisenhowerLogic.Quadrant.SCHEDULE.important()
                        && !EisenhowerLogic.Quadrant.SCHEDULE.urgent()
                        && !EisenhowerLogic.Quadrant.DELEGATE.important()
                        && EisenhowerLogic.Quadrant.DELEGATE.urgent()
                        && !EisenhowerLogic.Quadrant.ELIMINATE.important()
                        && !EisenhowerLogic.Quadrant.ELIMINATE.urgent(),
                "محورا كل ربع متسقان مع تسميته");
        for (EisenhowerLogic.Quadrant quadrant : EisenhowerLogic.Quadrant.values()) {
            check(
                    quadrant.labelAr() != null
                            && !quadrant.labelAr().isEmpty()
                            && quadrant.hintAr() != null
                            && !quadrant.hintAr().isEmpty(),
                    "تسمية وإرشاد لكل ربع: " + quadrant.key());
        }

        System.out.println("V0626EisenhowerTest: نجح " + passed + " فحصاً");
    }
}
