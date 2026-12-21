import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0654RealBackgroundsTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        String licenses =
                new String(
                        Files.readAllBytes(new File("LICENSES/ASSETS.md").toPath()),
                        StandardCharsets.UTF_8);
        check(licenses.contains("خلفيات صور حقيقية 0.6.54"), "توثيق تراخيص الصور الحقيقية");
        String[] bgs = {
            "mountain_lake",
            "waterfall",
            "meadow",
            "autumn",
            "snow",
            "bamboo",
            "beach_sunset",
            "canyon",
            "lavender",
            "starry_pines"
        };
        for (String bg : bgs) {
            check(
                    new File("app/assets/backgrounds/bg_" + bg + ".webp").length() > 60000,
                    "صورة حقيقية " + bg);
        }
        String manifest =
                new String(
                        Files.readAllBytes(new File("app/AndroidManifest.xml").toPath()),
                        StandardCharsets.UTF_8);
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.54/62");
        System.out.println("V0654RealBackgroundsTest: " + passed + " فحصاً ناجحاً");
    }
}
