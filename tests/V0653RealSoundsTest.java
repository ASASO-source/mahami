import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0653RealSoundsTest {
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
        check(licenses.contains("أصوات طبيعة حقيقية 0.6.53"), "توثيق تراخيص الأصوات الحقيقية");
        String[] sounds = {
            "birds_dawn",
            "owl_night",
            "bees",
            "waterfall",
            "thunder_rain",
            "gulls",
            "leaves_wind",
            "wolf_distant",
            "rain_tent",
            "jungle_night"
        };
        for (String snd : sounds) {
            check(
                    new File("app/assets/sounds/sound_" + snd + ".ogg").length() > 100000,
                    "تسجيل حقيقي " + snd);
        }
        String manifest =
                new String(
                        Files.readAllBytes(new File("app/AndroidManifest.xml").toPath()),
                        StandardCharsets.UTF_8);
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0653RealSoundsTest: " + passed + " فحصاً ناجحاً");
    }
}
