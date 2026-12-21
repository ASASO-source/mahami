import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0667VisualRefreshTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    public static void main(String[] args) throws Exception {
        String base = new String(Files.readAllBytes(
                new File("app/src/io/github/asaso/mahami/BaseActivity.java").toPath()),
                StandardCharsets.UTF_8);
        check(base.contains("currentVisualSignature"), "بصمة بصرية لكل شاشة");
        check(base.contains("appliedVisualSignature.equals"), "كشف تغير الثيم عند العودة");
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0667VisualRefreshTest: " + passed + " فحوص ناجحة");
    }
}
