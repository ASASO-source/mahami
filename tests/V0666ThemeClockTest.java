import io.github.asaso.mahami.AgentBrokerLogic;
import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.ThemeBundleLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0666ThemeClockTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    public static void main(String[] args) throws Exception {
        for (int theme = 0; theme < BackgroundLogic.THEME_COUNT; theme++) {
            ThemeBundleLogic.Bundle b = ThemeBundleLogic.bundle(theme);
            check(b.navIcons.length == 4 && b.clockDesign >= 0, "أيقونات وساعة ثيم " + theme);
        }
        check(AgentBrokerLogic.SETTING_TYPES.containsKey("theme"), "الذكاء يختار الثيم");
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0666ThemeClockTest: " + passed + " فحوص ناجحة");
    }
}
