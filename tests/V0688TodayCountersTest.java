import io.github.asaso.mahami.Task;
import io.github.asaso.mahami.TodayLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.TimeZone;

/** 0.6.88: كل عدّادات «اليوم» صارمة كالرقاقة، والودجت يعدّ المتبقية فقط. */
public class V0688TodayCountersTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static Task task(String due, boolean done, boolean deleted) {
        Task t = new Task();
        t.dueDate = due;
        t.done = done;
        t.deleted = deleted;
        return t;
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        TimeZone zone = TimeZone.getTimeZone("Asia/Aden");
        // سيناريو المستخدم حرفياً: مهمتا اليوم + أربع متأخرات = 2 لا 6
        java.util.List<Task> tasks =
                Arrays.asList(
                        task("2026-12-21", false, false),
                        task("2026-12-21", true, false),
                        task("2026-12-20", false, false),
                        task("2026-12-19", false, false),
                        task("2026-12-18", false, false),
                        task("2026-12-17", false, false),
                        task("2026-12-21", false, true),
                        task("2026-12-22", false, false));
        check(TodayLogic.countStrictToday(tasks, "2026-12-21", zone) == 2,
                "عدّاد اليوم الصارم 2 رغم المتأخرات والمحذوفة");
        check(TodayLogic.countStrictToday(null, "2026-12-21", zone) == 0, "قائمة فارغة صفر");

        String db = read("app/src/io/github/asaso/mahami/TaskDb.java");
        check(db.contains("result[2] = strictTodayCount("), "ترويسة اليوم صارمة");
        check(db.contains("counts.today = strictTodayCount("), "درج اليوم صارم");
        check(!db.contains("todayCount(today, loadTodayAlerts())"),
                "لا عدّاد قديم شامل للمتأخرات في الترويسة");

        String widget = read("app/src/io/github/asaso/mahami/TasksWidgetProvider.java");
        check(widget.contains("if (!task.done) remaining.add(task);"),
                "الودجت يعدّ المتبقية بلا مكتملة");

        String manifest = read("app/AndroidManifest.xml");
        check(manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.93/102");
        System.out.println("V0688TodayCountersTest: " + passed + " فحوص ناجحة");
    }
}
