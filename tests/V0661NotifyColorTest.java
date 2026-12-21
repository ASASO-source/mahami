import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0661NotifyColorTest {
    private static int passed = 0;
    private static void check(boolean c, String n) {
        if (!c) throw new AssertionError("فشل: " + n);
        passed++;
    }
    private static String src(String name) throws Exception {
        return new String(Files.readAllBytes(
                new File("app/src/io/github/asaso/mahami/" + name).toPath()), StandardCharsets.UTF_8);
    }
    public static void main(String[] args) throws Exception {
        String receiver = src("ReminderReceiver.java");
        check(receiver.contains("new Intent(context, FocusActivity.class)"),
                "الإشعار يفتح المؤقت");
        check(receiver.contains("FocusActivity.EXTRA_TASK_UUID"),
                "المهمة مختارة في المؤقت");
        String ui = src("UiPrefs.java");
        check(ui.contains("TEXT_SECTION_TITLE") && ui.contains("text_color_meta"),
                "ألوان أقسام الخط");
        String manifest = new String(Files.readAllBytes(
                new File("app/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        check(manifest.contains("android:versionCode=\"102\"")
                && manifest.contains("android:versionName=\"0.6.93\""), "إصدار 0.6.88/96");
        System.out.println("V0661NotifyColorTest: " + passed + " فحوص ناجحة");
    }
}
