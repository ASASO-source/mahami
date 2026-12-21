import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0655StabilityTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        String backup = read("app/src/io/github/asaso/mahami/BackupManager.java");
        check(
                backup.contains("healthCheck") && backup.contains("containsSecretKeys(json)"),
                "فحص سلامة يتحقق من الأسرار");
        String settings = read("app/src/io/github/asaso/mahami/SettingsSectionActivity.java");
        check(settings.contains("فحص سلامة البيانات"), "زر فحص السلامة في الإعدادات");
        check(read("PUBLISHING.md").contains("قائمة فحص كل إصدار"), "قائمة فحص الإصدار موثقة");
        String manifest = read("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0655StabilityTest: " + passed + " فحوص ناجحة");
    }
}
