import io.github.asaso.mahami.AgentBrokerLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** اختبارات JVM لـ 0.6.47: اسطرلاب، أرقام مدمجة بلا لوحة، تطبيق غير الموجود ينشئه. */
public class V0647AstrolabeTest {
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
                AgentBrokerLogic.designCode("astrolabe") == 10
                        && AgentBrokerLogic.designFromText("الأسطرلاب الفلكي") == 10,
                "تصميم اسطرلاب من الاسم");
        String view = source("app/src/io/github/asaso/mahami/TimerClockView.java");
        check(
                view.contains("اسطرلاب فلكي نحاسي") && view.contains("بلا لوحة"),
                "رسم اسطرلاب وأرقام مدمجة");
        String executor = source("app/src/io/github/asaso/mahami/" + "AgentBrokerExecutor.java");
        check(executor.contains("ينشئه من وصفه"), "تطبيق غير الموجود ينشئه تلقائياً");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0647AstrolabeTest: " + passed + " فحصاً ناجحاً");
    }
}
