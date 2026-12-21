import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** اختبارات JVM لـ 0.6.43: معرض صور داخلي شبكي كتطبيقات التواصل داخل لوحة سفلية. */
public class V0643InternalGalleryTest {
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
                ui.contains("showGallery")
                        && ui.contains("GridView")
                        && ui.contains("queryGallery")
                        && ui.contains("loadThumbnail"),
                "شبكة معرض داخلية بمصغرات الجهاز");
        check(
                ui.contains("إرفاق المحددة") && ui.contains("selected"),
                "تحديد متعدد مرقّم وتأكيد إرفاق");
        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        check(
                assistant.contains("openInternalGallery")
                        && assistant.contains("READ_MEDIA_IMAGES")
                        && assistant.contains("onRequestPermissionsResult"),
                "إذن صور عند الحاجة ورجوع لمنتقي النظام");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("READ_MEDIA_IMAGES")
                        && manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إذن معرض وإصدار 0.6.88/96");
        System.out.println("V0643InternalGalleryTest: " + passed + " فحصاً ناجحاً");
    }
}
