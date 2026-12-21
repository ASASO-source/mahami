import io.github.asaso.mahami.AgentBrokerLogic;
import io.github.asaso.mahami.SettingsInventoryLogic;
import io.github.asaso.mahami.UiPrefs;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0664LangFontsTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    public static void main(String[] args) throws Exception {
        check(UiPrefs.FONT_FAMILIES.length == 8, "ثمانية أنواع خط");
        check(SettingsInventoryLogic.appearanceGroupHasPinnedPreview(
                SettingsInventoryLogic.GROUP_FONTS), "عارض ثابت لصفحة الخطوط");
        check(AgentBrokerLogic.SETTING_TYPES.containsKey("font_family_language"),
                "الذكاء يعدل خط اللغة");
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0664LangFontsTest: " + passed + " فحوص ناجحة");
    }
}
