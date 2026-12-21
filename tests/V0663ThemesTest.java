import io.github.asaso.mahami.BackgroundLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0663ThemesTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    public static void main(String[] args) throws Exception {
        check(BackgroundLogic.THEME_COUNT == 16, "16 ثيماً");
        check(BackgroundLogic.THEME_NAMES_AR.length == 16, "أسماء الثيمات كاملة");
        for (int i = 6; i < 16; i++) {
            check(BackgroundLogic.palette(i, true) != null
                    && BackgroundLogic.palette(i, false) != null
                    && BackgroundLogic.palette(i, true).bg != BackgroundLogic.palette(i, false).bg,
                    "ثيم ليلي/نهاري " + i);
        }
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0663ThemesTest: " + passed + " فحوص ناجحة");
    }
}
