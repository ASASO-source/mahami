import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0656ScreensTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        String m =
                new String(
                        Files.readAllBytes(new File("app/AndroidManifest.xml").toPath()),
                        StandardCharsets.UTF_8);
        check(
                m.contains("android:smallScreens=\"true\"")
                        && m.contains("android:xlargeScreens=\"true\"")
                        && m.contains("android:anyDensity=\"true\""),
                "كل أحجام الشاشات والكثافات");
        check(m.contains("android:resizeableActivity=\"true\""), "تقسيم الشاشة والنوافذ الحرة");
        check(m.contains("android:minSdkVersion=\"26\""), "أندرويد 8 فأحدث");
        check(
                m.contains("android:versionCode=\"102\"")
                        && m.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0656ScreensTest: " + passed + " فحوص ناجحة");
    }
}
