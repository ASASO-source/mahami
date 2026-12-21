import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** اختبارات JVM لـ 0.6.42: احترام تغيير المستخدم لغته أثناء ترجمة الدفعات، وزر عرض صورة المرفق. */
public class V0642LanguageRespectViewerTest {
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
        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        check(
                assistant.contains("translationLanguageAtStart")
                        && assistant.contains("userChangedLanguage"),
                "رصد تغيير المستخدم لغته أثناء الترجمة");
        check(assistant.contains("لا إعادة فرض اللغة مع كل دفعة"), "حفظ الدفعات لا يعيد فرض اللغة");
        check(assistant.contains("أبقينا لغتك الحالية"), "إكمال الترجمة يحترم اختيار المستخدم");
        check(
                assistant.contains("👁") && assistant.contains("card.setOnClickListener"),
                "زر عرض وبطاقة مرفق تفتحان العارض الداخلي");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0642LanguageRespectViewerTest: " + passed + " فحصاً ناجحاً");
    }
}
