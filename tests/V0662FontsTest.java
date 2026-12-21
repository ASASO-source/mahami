import io.github.asaso.mahami.AgentBrokerLogic;
import io.github.asaso.mahami.SettingsInventoryLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0662FontsTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    public static void main(String[] args) throws Exception {
        check(SettingsInventoryLogic.isAppearanceGroup(SettingsInventoryLogic.GROUP_FONTS),
                "صفحة الخطوط موجودة");
        check(AgentBrokerLogic.SETTING_TYPES.containsKey("text_color_title")
                && AgentBrokerLogic.SETTING_TYPES.containsKey("font_family_body"),
                "الذكاء يعدل الخطوط لكل قسم");
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0662FontsTest: " + passed + " فحوص ناجحة");
    }
}
