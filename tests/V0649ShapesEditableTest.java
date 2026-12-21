import io.github.asaso.mahami.AgentBrokerLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0649ShapesEditableTest {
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
                AgentBrokerLogic.designFromText("شكل منزل") == 11
                        && AgentBrokerLogic.designFromText("قلب") == 12
                        && AgentBrokerLogic.designFromText("قطة") == 15,
                "أشكال غير دائرية من الوصف");
        String customize = source("app/src/io/github/asaso/mahami/" + "ClockCustomizeActivity.java");
        check(
                customize.contains("aiSectionContainer")
                        && customize.contains("syncManualEditsIntoGenerated"),
                "قسم في مكانه وقالب قابل للتعديل");
        String gallery = source("app/src/io/github/asaso/mahami/AiAttachUi.java");
        check(
                gallery.contains("حدود الصورة المختارة فقط")
                        && !gallery.contains("notifyDataSetChanged"),
                "وميض على الحدود فقط");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0649ShapesEditableTest: " + passed + " فحصاً ناجحاً");
    }
}
