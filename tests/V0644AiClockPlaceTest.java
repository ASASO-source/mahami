import io.github.asaso.mahami.AgentBrokerLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لـ 0.6.44: مكان خاص لقوالب ذكاء الساعة، يدوي يستعيد التحكم، حفظ باسمي، مشاهد متحركة.
 */
public class V0644AiClockPlaceTest {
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
                AgentBrokerLogic.sceneFromText("طير يرفرف") == 8
                        && AgentBrokerLogic.sceneFromText("زهرة") == 9
                        && AgentBrokerLogic.sceneFromText("rocket") == 10,
                "مشاهد طير وزهرة وصاروخ");
        String ui = source("app/src/io/github/asaso/mahami/AiClockUi.java");
        check(
                ui.contains("قوالب الذكاء الاصطناعي")
                        && ui.contains("saveAsMine")
                        && ui.contains("رجوع لليدوي")
                        && ui.contains("saveTemplates"),
                "قسم ذكاء وحفظ باسمي ورجوع");
        String customize = source("app/src/io/github/asaso/mahami/" + "ClockCustomizeActivity.java");
        check(
                customize.contains("AiClockUi.buildSection")
                        && customize.contains("قابل للتعديل من الخصائص"),
                "قسم في التخصيص ويدوي يستعيد التحكم");
        String view = source("app/src/io/github/asaso/mahami/TimerClockView.java");
        check(
                view.contains("طير يرفرف") && view.contains("postInvalidateDelayed(80)"),
                "طير متحرك الرفرفة");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0644AiClockPlaceTest: " + passed + " فحصاً ناجحاً");
    }
}
