import io.github.asaso.mahami.Task;
import io.github.asaso.mahami.TodayLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.TimeZone;

public class V0659TodayColorTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        TimeZone zone = TimeZone.getTimeZone("Asia/Aden");
        Task yesterday = new Task();
        yesterday.dueDate = "2026-12-20";
        check(!TodayLogic.isStrictToday(yesterday, "2026-12-21", zone),
                "متأخرة أمس لا تظهر في اليوم");
        Task todayDone = new Task();
        todayDone.dueDate = "2026-12-21";
        todayDone.done = true;
        check(TodayLogic.isStrictToday(todayDone, "2026-12-21", zone),
                "مكتملة اليوم تظهر");
        String broker = new String(
                Files.readAllBytes(new File(
                        "app/src/io/github/asaso/mahami/AgentBrokerLogic.java")
                        .toPath()),
                StandardCharsets.UTF_8);
        check(broker.contains("\"text_color\""), "الذكاء يعدّل لون الخطوط");
        String manifest = new String(
                Files.readAllBytes(new File("app/AndroidManifest.xml").toPath()),
                StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0659TodayColorTest: " + passed + " فحوص ناجحة");
    }
}
