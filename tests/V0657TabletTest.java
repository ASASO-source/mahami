import io.github.asaso.mahami.TabletLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class V0657TabletTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        check(!TabletLogic.twoPane(411), "هاتف عمود واحد");
        check(!TabletLogic.twoPane(839), "قبل الحد عمود واحد");
        check(TabletLogic.twoPane(840), "عند الحد عمودان");
        check(TabletLogic.twoPane(1280), "لوح عمودان");
        String main =
                new String(
                        Files.readAllBytes(
                                new File("app/src/io/github/asaso/mahami/MainActivity.java").toPath()),
                        StandardCharsets.UTF_8);
        check(main.contains("buildTabletSidePane"), "عمود جانبي مبني");
        String manifest =
                new String(
                        Files.readAllBytes(new File("app/AndroidManifest.xml").toPath()),
                        StandardCharsets.UTF_8);
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0657TabletTest: " + passed + " فحوص ناجحة");
    }
}
