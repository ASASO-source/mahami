import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.ThemeBundleLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0665ThemeBundleTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    public static void main(String[] args) throws Exception {
        for (int theme = 0; theme < BackgroundLogic.THEME_COUNT; theme++) {
            ThemeBundleLogic.Bundle b = ThemeBundleLogic.bundle(theme);
            check(b != null && b.fontTitle != null && b.fontBody != null
                    && b.backgroundKind >= 0 && b.clockStyle >= 0 && b.clockStyle < 13,
                    "حزمة ثيم كاملة " + theme);
        }
        check(ThemeBundleLogic.bundle(BackgroundLogic.THEME_SUNSET).backgroundKind
                == BackgroundLogic.BG_BEACH_SUNSET, "غروب بخلفية شاطئ");
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0665ThemeBundleTest: " + passed + " فحوص ناجحة");
    }
}
