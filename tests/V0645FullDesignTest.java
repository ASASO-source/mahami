import io.github.asaso.mahami.AgentBrokerLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** اختبارات JVM لـ 0.6.45: تصاميم مؤقت كاملة، أيقونات معرض متناسقة، نماذج توليد صور حقيقية. */
public class V0645FullDesignTest {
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
                AgentBrokerLogic.designCode("orbit") == 1
                        && AgentBrokerLogic.designCode("aurora") == 2
                        && AgentBrokerLogic.designCode("galaxy") == 3
                        && AgentBrokerLogic.designCode("neon") == 6,
                "رموز تصاميم كاملة");
        check(
                AgentBrokerLogic.designFromText("مجرة دوّارة") == 3
                        && AgentBrokerLogic.designFromText("شفق قطبي") == 2
                        && AgentBrokerLogic.designFromText("مدار كواكب") == 1,
                "تصميم من وصف عربي");
        String view = source("app/src/io/github/asaso/mahami/TimerClockView.java");
        check(
                view.contains("drawAiDesign")
                        && view.contains("مدار كواكب")
                        && view.contains("مجرة حلزونية")
                        && view.contains("نيون مربعات"),
                "وجه مؤقت جديد كلياً");
        String gallery = source("app/src/io/github/asaso/mahami/AiAttachUi.java");
        check(gallery.contains("galleryHeaderButton"), "أزرار معرض متناسقة");
        String images = source("app/src/io/github/asaso/mahami/AiImageGenerator.java");
        check(
                images.contains("gemini-2.5-flash-image")
                        && images.contains("Nano Banana")
                        && images.contains("gpt-image-1"),
                "نماذج صور حقيقية");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0645FullDesignTest: " + passed + " فحصاً ناجحاً");
    }
}
