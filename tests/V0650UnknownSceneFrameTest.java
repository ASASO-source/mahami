import io.github.asaso.mahami.AgentBrokerLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0650UnknownSceneFrameTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String rel) throws Exception {
        String[] roots = {"", "../", "android-tasks-app/"};
        for (String root : roots) {
            File f = new File(root + rel);
            if (f.isFile())
                return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        }
        throw new AssertionError("ملف مصدر مفقود: " + rel);
    }

    public static void main(String[] args) throws Exception {
        check(
                AgentBrokerLogic.sceneFromText("night_sky") == 4,
                "night_sky يتحول لمشهد نجوم لا رفض");
        String logic = source("app/src/io/github/asaso/mahami/" + "AgentBrokerLogic.java");
        check(!logic.contains("مشهد ساعة غير معروف"), "لا رفض لمشهد غير معروف");
        String view = source("app/src/io/github/asaso/mahami/TimerClockView.java");
        check(view.contains("إطار كامل حول الشكل"), "إطار كامل بلا قص");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0650UnknownSceneFrameTest: " + passed + " فحصاً ناجحاً");
    }
}
