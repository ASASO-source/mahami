import io.github.asaso.mahami.AgentActions;
import io.github.asaso.mahami.AgentBrokerLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** اختبارات JVM لـ 0.6.46: حقل design مسموح وتصميم ساعة حجرية، بمحاكاة أمر لقطة المستخدم. */
public class V0646DesignFieldTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String rel) throws Exception {
        String[] roots = {"", "../", "android-tasks-app/"};
        for (String root : roots) {
            File f = new File(root + rel);
            if (f.isFile()) {
                return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("ملف مصدر مفقود: " + rel);
    }

    public static void main(String[] args) throws Exception {
        check(
                AgentBrokerLogic.allowedFields(AgentActions.ActionType.CLOCK_CREATE)
                        .contains("design"),
                "حقل design مسموح في clock_create");
        check(
                AgentBrokerLogic.designCode("stone") == 9
                        && AgentBrokerLogic.designFromText("ساعة حجرية قديمة") == 9,
                "تصميم حجري من وصف المستخدم");
        String view = source("app/src/io/github/asaso/mahami/TimerClockView.java");
        check(
                view.contains("ساعة حجرية أثرية") && view.contains("شقوق حجرية"),
                "رسم حجري كامل بشقوق ونقوش");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0646DesignFieldTest: " + passed + " فحصاً ناجحاً");
    }
}
