import io.github.asaso.mahami.SettingsInventoryLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0660AppearanceSimplifyTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        check(!SettingsInventoryLogic.appearanceGroupHasPinnedPreview(
                        SettingsInventoryLogic.GROUP_FONT),
                "لا معاينة علوية لصفحة الخط");
        check(!SettingsInventoryLogic.appearanceGroupHasPinnedPreview(
                        SettingsInventoryLogic.GROUP_BACKGROUND),
                "لا معاينة علوية لصفحة الخلفية");
        check(SettingsInventoryLogic.appearanceGroupHasPinnedPreview(
                        SettingsInventoryLogic.GROUP_BAR),
                "معاينة الشريط والتنقل باقية");
        String manifest = new String(
                Files.readAllBytes(new File("app/AndroidManifest.xml").toPath()),
                StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0660AppearanceSimplifyTest: " + passed + " فحوص ناجحة");
    }
}
