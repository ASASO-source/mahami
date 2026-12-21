import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** اختبارات JVM لـ 0.6.40: لوحة إرفاق سفلية بتصميم التطبيق وعارض صور داخلي. */
public class V0640AttachSheetViewerTest {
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
        String ui = source("app/src/io/github/asaso/mahami/AiAttachUi.java");
        check(
                ui.contains("showBottomSheet")
                        && ui.contains("Gravity.BOTTOM")
                        && ui.contains("setCornerRadii"),
                "لوحة سفلية بزوايا علوية مدوّرة");
        check(
                ui.contains("optionRow")
                        && ui.contains("صورة من المعرض")
                        && ui.contains("تصوير بالكاميرا"),
                "صفوف خيارات بأيقونات ووصف");
        check(
                ui.contains("ZoomImageView")
                        && ui.contains("حفظ في المعرض")
                        && ui.contains("مشاركة"),
                "عارض داخلي بتكبير ومشاركة وحفظ");
        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        check(
                assistant.contains("AiAttachUi.showBottomSheet")
                        && !assistant.contains("setItems(options"),
                "لا حوار منبثق رمادي للإرفاق");
        check(assistant.contains("AiAttachUi.showImage"), "نقر مصغرة الرقاقة يفتح العارض");
        String bubble = source("app/src/io/github/asaso/mahami/AssistantUi.java");
        check(
                bubble.contains("message.aiImages") && bubble.contains("AiAttachUi.showImage"),
                "مصغرات صور في فقاعة الرسالة");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0640AttachSheetViewerTest: " + passed + " فحصاً ناجحاً");
    }
}
