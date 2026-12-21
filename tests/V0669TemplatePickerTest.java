import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0669TemplatePickerTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    public static void main(String[] args) throws Exception {
        String view = new String(Files.readAllBytes(
                new File("app/src/io/github/asaso/mahami/TimerClockView.java").toPath()),
                StandardCharsets.UTF_8);
        check(view.contains("setPreviewTemplate"), "معاينة قالب كما يظهر نهائياً");
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0669TemplatePickerTest: " + passed + " فحوص ناجحة");
    }
}
