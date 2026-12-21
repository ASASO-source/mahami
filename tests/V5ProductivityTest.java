import io.github.asaso.mahami.ProductivityLogic;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;

/**
 * اختبارات JVM لمنطق الإنتاجية الخالص (5.0). الزمن الثابت: الجمعة 2026-12-18 الساعة 10:00 بالتوقيت
 * المحلي. التشغيل: javac -encoding UTF-8 -d /tmp/v5test \ app/src/io/github/asaso/mahami/Task.java
 * app/src/io/github/asaso/mahami/RecurrenceLogic.java \ app/src/io/github/asaso/mahami/ProductivityLogic.java
 * tests/V5ProductivityTest.java ثم: java -cp /tmp/v5test V5ProductivityTest
 */
public class V5ProductivityTest {
    private static int passed = 0;
    private static long NOW;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static void checkClose(double actual, double expected, String name) {
        check(
                Math.abs(actual - expected) < 0.0001,
                name + " (got " + actual + ", want " + expected + ")");
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month - 1, day, hour, minute, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static Task task(
            String title, String project, String category, int priority, String due, boolean done) {
        Task t = new Task();
        t.uuid = "uuid-" + title;
        t.title = title;
        t.project = project;
        t.category = category;
        t.priority = priority;
        t.dueDate = due;
        t.done = done;
        t.createdAt = NOW - 86400000L;
        return t;
    }

    public static void main(String[] args) {
        NOW = at(2026, 12, 18, 10, 0);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(NOW);
        check(cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY, "anchor is Friday");

        // ---------- 1) العادات ----------
        List<String> habit =
                Arrays.asList(
                        "2026-12-10",
                        "2026-12-11",
                        "2026-12-12",
                        "2026-12-13",
                        "2026-12-16",
                        "2026-12-17",
                        "2026-12-18");
        ProductivityLogic.HabitStats hs = ProductivityLogic.habitStats(habit, NOW);
        check(hs.currentStreak == 3, "habit current streak 3");
        check(hs.longestStreak == 4, "habit longest streak 4");
        check(hs.doneToday, "habit done today");
        check(hs.totalDays == 7, "habit total days 7");
        check(hs.doneLast7 == 5, "habit done last7 = 5");
        checkClose(hs.adherence7, 5 / 7.0, "habit adherence7");
        checkClose(hs.adherence30, 7 / 30.0, "habit adherence30");
        check("2026-12-18".equals(hs.lastDoneDate), "habit last done date");

        hs = ProductivityLogic.habitStats(Arrays.asList("2026-12-16", "2026-12-17"), NOW);
        check(
                hs.currentStreak == 2 && !hs.doneToday,
                "streak alive from yesterday, not done today");
        hs = ProductivityLogic.habitStats(Arrays.asList("2026-12-14", "2026-12-15"), NOW);
        check(hs.currentStreak == 0 && hs.longestStreak == 2, "broken streak = 0");
        hs =
                ProductivityLogic.habitStats(
                        Arrays.asList("2026-12-18", "2026-12-18", "2026-12-25", "bad", null), NOW);
        check(hs.totalDays == 1 && hs.currentStreak == 1, "duplicates/future/invalid ignored");
        hs = ProductivityLogic.habitStats(null, NOW);
        check(
                hs.currentStreak == 0
                        && hs.longestStreak == 0
                        && !hs.doneToday
                        && hs.lastDoneDate == null,
                "null habit = zeros");
        check(ProductivityLogic.currentStreak(habit, NOW) == 3, "currentStreak()");
        check(ProductivityLogic.longestStreak(habit, NOW) == 4, "longestStreak()");
        checkClose(ProductivityLogic.adherenceRate(habit, 7, NOW), 5 / 7.0, "adherenceRate(7)");
        check(ProductivityLogic.doneToday(habit, NOW), "doneToday()");
        hs =
                ProductivityLogic.habitStatsFromTimestamps(
                        Arrays.asList(at(2026, 12, 17, 8, 0), at(2026, 12, 18, 9, 0)), NOW);
        check(hs.currentStreak == 2 && hs.doneToday, "habit from timestamps");

        // ---------- 2) المشاريع والتصنيفات ----------
        List<Task> tasks = new ArrayList<>();
        tasks.add(task("أ1", "مشروع أ", "شغل", 2, "2026-12-16", false)); // متأخرة عالية
        tasks.add(task("أ2", "مشروع أ", "شغل", 1, "2026-12-20", false));
        tasks.add(task("أ3", "مشروع أ", "شغل", 1, "2026-12-15", true));
        tasks.add(task("ب1", "مشروع ب", "صحة", 1, "2026-12-18", true));
        tasks.add(task("ب2", "مشروع ب", "صحة", 1, "2026-12-17", true));
        tasks.add(task("حرة", "", "", 0, null, false));
        Task deleted = task("محذوفة", "مشروع أ", "شغل", 2, "2026-12-01", false);
        deleted.deleted = true;
        tasks.add(deleted);

        List<ProductivityLogic.ProjectStats> projects = ProductivityLogic.projectStats(tasks, NOW);
        check(projects.size() == 3, "projects grouped = 3");
        check("مشروع أ".equals(projects.get(0).project), "most overdue project first");
        ProductivityLogic.ProjectStats pa = projects.get(0);
        check(
                pa.total == 3 && pa.done == 1 && pa.open == 2 && pa.overdue == 1,
                "project A counts (deleted excluded)");
        check(pa.highPriorityOpen == 1, "project A high priority open");
        checkClose(pa.completionRate, 1 / 3.0, "project A completion rate");
        check(pa.completionPercent() == 33, "project A completion percent");
        check("2026-12-16".equals(pa.nextDueDate), "project A next due = overdue one");
        check(pa.tasks.size() == 3, "project A carries its tasks");
        boolean hasNoProject = false;
        for (ProductivityLogic.ProjectStats p : projects) {
            if (ProductivityLogic.NO_PROJECT.equals(p.project)) hasNoProject = true;
        }
        check(hasNoProject, "empty project = بدون مشروع");
        check(ProductivityLogic.projectStats(null, NOW).isEmpty(), "null tasks = no projects");

        List<ProductivityLogic.CategoryStats> categories =
                ProductivityLogic.categoryDistribution(tasks);
        check(categories.size() == 3, "categories grouped = 3");
        check(
                "شغل".equals(categories.get(0).category) && categories.get(0).total == 3,
                "top category شغل x3");
        checkClose(categories.get(0).share, 3 / 6.0, "category share");
        checkClose(categories.get(0).completionRate, 1 / 3.0, "category completion rate");

        // ---------- 3) ملخص ومعدل إكمال وإنجاز أسبوعي ----------
        ProductivityLogic.Summary summary = ProductivityLogic.summarize(tasks, NOW);
        check(summary.total == 6 && summary.done == 3 && summary.open == 3, "summary counts");
        check(
                summary.overdue == 1 && summary.dueToday == 0 && summary.highPriorityOpen == 1,
                "summary overdue/today/high");
        checkClose(summary.completionRate, 0.5, "summary completion rate");
        checkClose(ProductivityLogic.completionRate(tasks), 0.5, "completionRate()");
        checkClose(ProductivityLogic.completionRate(null), 0, "completionRate null");

        List<Task> weekly = new ArrayList<>();
        int[][] doneDays = {
            {2026, 11, 30}, {2026, 12, 7}, {2026, 12, 13}, {2026, 12, 14}, {2026, 12, 18}
        };
        for (int i = 0; i < doneDays.length; i++) {
            Task t = task("منجزة" + i, "", "", 1, null, true);
            t.completedAt = at(doneDays[i][0], doneDays[i][1], doneDays[i][2], 12, 0);
            weekly.add(t);
        }
        weekly.add(task("مفتوحة", "", "", 1, "2026-12-18", false));
        List<ProductivityLogic.WeekStats> weeks =
                ProductivityLogic.weeklyCompletion(weekly, NOW, 3);
        check(weeks.size() == 3, "weekly buckets = 3");
        check(
                "2026-11-30".equals(weeks.get(0).weekStart)
                        && "2026-12-06".equals(weeks.get(0).weekEnd)
                        && weeks.get(0).completed == 1,
                "week -2 (Mon start)");
        check(
                "2026-12-07".equals(weeks.get(1).weekStart) && weeks.get(1).completed == 2,
                "week -1 completed 2");
        check(
                "2026-12-14".equals(weeks.get(2).weekStart)
                        && "2026-12-20".equals(weeks.get(2).weekEnd)
                        && weeks.get(2).completed == 2,
                "current week completed 2");

        // ---------- 4) ساعات التركيز ----------
        List<ProductivityLogic.FocusSession> sessions =
                Arrays.asList(
                        new ProductivityLogic.FocusSession(at(2026, 12, 18, 9, 50), 25),
                        new ProductivityLogic.FocusSession(at(2026, 12, 18, 9, 0), 30),
                        new ProductivityLogic.FocusSession(at(2026, 12, 17, 14, 0), 60),
                        new ProductivityLogic.FocusSession(at(2026, 12, 17, 14, 0), 0),
                        null);
        int[] byHour = ProductivityLogic.focusMinutesByHour(sessions);
        check(byHour[9] == 40, "focus hour 9 = 30+10 split");
        check(byHour[10] == 15, "focus hour 10 = 15 split remainder");
        check(byHour[14] == 60, "focus hour 14 = 60");
        List<ProductivityLogic.HourStats> best = ProductivityLogic.bestFocusHours(sessions, 2);
        check(
                best.size() == 2 && best.get(0).hour == 14 && best.get(0).totalMinutes == 60,
                "best focus hour 14");
        check(
                best.get(1).hour == 9 && best.get(1).sessions == 2,
                "second focus hour 9 with 2 sessions");
        check("14:00".equals(best.get(0).label()), "hour label");
        check(ProductivityLogic.bestFocusHours(null, 3).isEmpty(), "null sessions = no hours");

        // ---------- 5) خطة صباحية ----------
        List<Task> day = new ArrayList<>();
        day.add(task("تقرير متأخر", "شغل", "شغل", 2, "2026-12-16", false));
        Task meeting = task("اجتماع اليوم", "", "شغل", 1, "2026-12-18", false);
        meeting.reminderAt = at(2026, 12, 18, 11, 0);
        day.add(meeting);
        day.add(task("شراء حليب", "", "", 0, "2026-12-18", false));
        day.add(task("عرض مستقبلي مهم", "", "شغل", 2, "2026-12-20", false));
        Task doneTodayTask = task("أنجزت صباحاً", "", "", 1, "2026-12-18", true);
        doneTodayTask.completedAt = at(2026, 12, 18, 8, 0);
        day.add(doneTodayTask);

        ProductivityLogic.MorningPlan plan = ProductivityLogic.morningPlan(day, NOW);
        check(plan.overdue.size() == 1, "morning overdue = 1");
        check(plan.today.size() == 2, "morning today = 2 (done excluded)");
        check(
                plan.priorities.size() == 3 && "تقرير متأخر".equals(plan.priorities.get(0).title),
                "morning priorities start with overdue high");
        check(
                plan.suggestedFocus != null && "تقرير متأخر".equals(plan.suggestedFocus.title),
                "morning suggested focus");
        check(
                plan.text.contains("خطة الصباح")
                        && plan.text.contains("متأخرة (1)")
                        && plan.text.contains("اليوم (2)")
                        && plan.text.contains("أهم الأولويات")
                        && plan.text.contains("تركيز مقترح")
                        && plan.text.contains("تقرير متأخر"),
                "morning text sections");
        check(plan.text.contains("11:00"), "morning text shows reminder time");
        check(
                ProductivityLogic.morningPlanText(null, NOW).contains("لا مهام"),
                "empty morning text");

        // ---------- 6) مراجعة مسائية ----------
        List<Task> evening = new ArrayList<>(day);
        Task doneYesterday = task("أنجزت أمس", "", "", 1, "2026-12-17", true);
        doneYesterday.completedAt = at(2026, 12, 17, 20, 0);
        evening.add(doneYesterday);
        evening.add(task("موعد غداً", "", "", 1, "2026-12-19", false));
        ProductivityLogic.EveningReview review = ProductivityLogic.eveningReview(evening, NOW);
        check(review.doneToday.size() == 1, "evening done today = 1");
        check(review.remaining.size() == 3, "evening remaining = overdue + today open");
        check(
                review.carryOver.size() == 3 && "تقرير متأخر".equals(review.carryOver.get(0).title),
                "evening carry over sorted by priority");
        check(review.dueTomorrow == 1, "evening due tomorrow = 1");
        check(
                review.text.contains("مراجعة المساء")
                        && review.text.contains("أُنجز اليوم (1)")
                        && review.text.contains("تبقّى (3)")
                        && review.text.contains("يُرحَّل لغداً")
                        && review.text.contains("مستحق غداً: 1"),
                "evening text sections");
        check(
                ProductivityLogic.eveningReviewText(null, NOW).contains("يُرحَّل لغداً: لا شيء"),
                "empty evening text");

        // ---------- 7) إجراءات مساعد صالحة ----------
        HashSet<String> known = new HashSet<>(Arrays.asList("t1", "t2", "t3", "t4"));
        String reply =
                "إليك الخطة:\n"
                    + "```json\n"
                    + "{\"actions\":[{\"type\":\"add\",\"title\":\"مراجعة"
                    + " العرض\",\"dueDate\":\"2026-12-20\","
                    + "\"priority\":2,\"category\":\"شغل\",\"project\":\"إطلاق\",\"subtasks\":[\"جمع"
                    + " الأرقام\",\"كتابة الشرائح\"]},{\"type\":\"complete\",\"taskId\":\"t1\"},"
                    + "{\"type\":\"postpone\",\"taskId\":\"t2\",\"days\":3},{\"type\":\"split\",\"taskId\":\"t3\",\"subtasks\":[\"خطوة"
                    + " أ\",\"خطوة ب\"]},"
                    + "{\"type\":\"reschedule\",\"taskId\":\"t4\",\"dueDate\":\"2026-12-22\"}]}\n"
                    + "```";
        ProductivityLogic.ActionParseResult parsed =
                ProductivityLogic.parseAssistantActions(reply, known, NOW);
        check(parsed.ok(), "valid actions ok: " + parsed.errors);
        check(parsed.actions.size() == 5, "valid actions count 5");
        ProductivityLogic.AssistantAction add = parsed.actions.get(0);
        check(
                add.type == ProductivityLogic.ActionType.ADD
                        && "مراجعة العرض".equals(add.title)
                        && "2026-12-20".equals(add.dueDate)
                        && add.priority == 2
                        && "شغل".equals(add.category)
                        && "إطلاق".equals(add.project)
                        && add.subtasks.size() == 2,
                "add action fields");
        check(parsed.actions.get(2).postponeDays == 3, "postpone days field");
        String preview = parsed.previewText();
        check(
                preview.contains("إضافة")
                        && preview.contains("إكمال")
                        && preview.contains("تأجيل")
                        && preview.contains("تقسيم")
                        && preview.contains("إعادة جدولة"),
                "preview covers all types");

        parsed =
                ProductivityLogic.parseAssistantActions(
                        "[{\"type\":\"create\",\"title\":\"مهمة\",\"priority\":\"عالية\"},"
                            + "{\"type\":\"delay\",\"taskId\":\"t1\",\"dueDate\":\"2026-12-25\"},"
                            + "{\"type\":\"move\",\"taskId\":\"t2\",\"dueDate\":\"2026-12-25\"},"
                            + "{\"type\":\"done\",\"taskId\":\"t3\"}]",
                        known,
                        NOW);
        check(
                parsed.ok() && parsed.actions.size() == 4,
                "array root + aliases + Arabic priority: " + parsed.errors);
        check(parsed.actions.get(0).priority == 2, "priority عالية = 2");

        long futureReminder = at(2026, 12, 20, 9, 0);
        parsed =
                ProductivityLogic.parseAssistantActions(
                        "{\"actions\":[{\"type\":\"add\",\"title\":\"موعد\","
                                + "\"dueDate\":\"2026-12-20\",\"reminderAt\":"
                                + futureReminder
                                + "}]}",
                        NOW);
        check(
                parsed.ok() && parsed.actions.get(0).reminderAt == futureReminder,
                "valid reminderAt accepted");

        // ---------- 8) إجراءات فاسدة تُستبعد مع أخطاء ----------
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"x\",\"hack\":true}]}",
                known,
                "unknown field rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"delete\",\"taskId\":\"t1\"}]}",
                known,
                "unknown type rejected");
        checkRejected("{\"actions\":[{\"type\":\"add\"}]}", known, "add without title rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"x\","
                        + "\"dueDate\":\"2026-12-01\"}]}",
                known,
                "past dueDate rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"x\","
                        + "\"dueDate\":\"2026-02-30\"}]}",
                known,
                "impossible date rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"x\",\"priority\":5}]}",
                known,
                "priority 5 rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"x\",\"priority\":1.5}]}",
                known,
                "priority 1.5 rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"postpone\",\"taskId\":\"t1\",\"days\":0}]}",
                known,
                "postpone days 0 rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"postpone\",\"taskId\":\"t1\","
                        + "\"days\":2,\"dueDate\":\"2026-12-25\"}]}",
                known,
                "postpone days+dueDate rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"postpone\",\"taskId\":\"t1\"}]}",
                known,
                "postpone without target rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"split\",\"taskId\":\"t1\","
                        + "\"subtasks\":[\"واحدة فقط\"]}]}",
                known,
                "split 1 subtask rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"split\",\"taskId\":\"t1\","
                        + "\"subtasks\":[\"أ\",\"أ\"]}]}",
                known,
                "split duplicates rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"complete\",\"taskId\":\"nope\"}]}",
                known,
                "unknown taskId rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"complete\",\"taskId\":\"t 1\"}]}",
                null,
                "taskId with space rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"x\"," + "\"reminderAt\":1000}]}",
                known,
                "past reminderAt rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"x\","
                        + "\"dueDate\":\"2026-12-20\",\"reminderAt\":"
                        + at(2026, 12, 21, 9, 0)
                        + "}]}",
                known,
                "reminder after dueDate rejected");
        checkRejected("{\"actions\":[],\"evil\":1}", known, "unknown top-level field rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"complete\",\"taskId\":\"t1\",}]}",
                known,
                "trailing comma JSON rejected");
        checkRejected(
                "{\"actions\":[{\"type\":\"complete\",\"type\":\"complete\","
                        + "\"taskId\":\"t1\"}]}",
                known,
                "duplicate JSON key rejected");
        checkRejected("لا يوجد أي إجراء هنا", known, "prose without JSON rejected");
        checkRejected("", known, "empty reply rejected");
        checkRejected(null, known, "null reply rejected");

        StringBuilder longTitle = new StringBuilder();
        for (int i = 0; i < 201; i++) longTitle.append('x');
        checkRejected(
                "{\"actions\":[{\"type\":\"add\",\"title\":\"" + longTitle + "\"}]}",
                known,
                "overlong title rejected");

        // تجاوز الحد الأقصى يرفض الدفعة كلها
        StringBuilder many = new StringBuilder("{\"actions\":[");
        for (int i = 0; i < ProductivityLogic.MAX_ACTIONS + 1; i++) {
            if (i > 0) many.append(',');
            many.append("{\"type\":\"add\",\"title\":\"مهمة ").append(i).append("\"}");
        }
        many.append("]}");
        parsed = ProductivityLogic.parseAssistantActions(many.toString(), NOW);
        check(!parsed.ok() && parsed.actions.isEmpty(), "over MAX_ACTIONS rejects whole batch");

        // إجراءان على نفس المهمة: الأول يبقى والثاني خطأ
        parsed =
                ProductivityLogic.parseAssistantActions(
                        "{\"actions\":[{\"type\":\"complete\",\"taskId\":\"t1\"},"
                                + "{\"type\":\"postpone\",\"taskId\":\"t1\",\"days\":1}]}",
                        known,
                        NOW);
        check(
                !parsed.ok() && parsed.actions.size() == 1 && parsed.errors.size() == 1,
                "duplicate taskId second rejected");

        // خليط صالح وفاسد: الصالح يبقى مع علم خطأ ومعاينة أخطاء
        parsed =
                ProductivityLogic.parseAssistantActions(
                        "{\"actions\":[{\"type\":\"add\",\"title\":\"صالحة\"},"
                                + "{\"type\":\"add\"}]}",
                        NOW);
        check(!parsed.ok() && parsed.actions.size() == 1, "mixed batch keeps valid, flags error");
        check(parsed.previewText().contains("أخطاء تحقق"), "preview shows validation errors");

        System.out.println("\nنجح " + passed + " اختباراً");
    }

    private static void checkRejected(String reply, HashSet<String> known, String name) {
        ProductivityLogic.ActionParseResult parsed =
                ProductivityLogic.parseAssistantActions(reply, known, NOW);
        check(!parsed.ok() && !parsed.errors.isEmpty(), name);
    }
}
