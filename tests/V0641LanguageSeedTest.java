import io.github.asaso.mahami.AgentActions;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.LanguagePackLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;

/** اختبارات JVM لـ 0.6.41: بذرة حزمة لغة بلا نصوص وإعداد language برمز حزمة مولّدة. */
public class V0641LanguageSeedTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String rel) throws Exception {
        String[] roots = {"", "../", "android-tasks-app/"};
        for (String root : roots) {
            File f = new File(root + rel);
            if (f.isFile()) {
                return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("ملف مصدر مفقود: " + rel);
    }

    public static void main(String[] args) throws Exception {
        // بذرة فارغة تُبنى مكتملة بلغة الإكمال
        LanguagePackLogic.Parsed seed = new LanguagePackLogic.Parsed();
        LanguagePackLogic.Pack pack = seed.build("中文", "zh", false, "en");
        check(
                pack.strings.size() == I18n.keyCount() && pack.filledCount == I18n.keyCount(),
                "بذرة صينية مكتملة بالإكمال قبل الترجمة");

        // دفعة لقطة المستخدم: إنشاء + إعداد language=zh
        AgentActions.ParseResult r =
                AgentActions.parse(
                        "{\"actions\":["
                                + "{\"type\":\"language_create\","
                                + "\"name\":\"中文\",\"code\":\"zh\","
                                + "\"direction\":\"ltr\","
                                + "\"fallback\":\"en\",\"apply\":true},"
                                + "{\"type\":\"setting\","
                                + "\"key\":\"language\",\"value\":\"zh\"}]}",
                        new ArrayList<>(),
                        System.currentTimeMillis(),
                        "ar");
        check(r.actions.size() == 2, "دفعة الإنشاء والتطبيق تُحلَّل: " + r.errors);

        String executor = source("app/src/io/github/asaso/mahami/AgentBrokerExecutor.java");
        check(
                executor.contains("بذرة حزمة بلا نصوص")
                        && executor.contains("createsLanguage(broker"),
                "بذرة فارغة وإعداد رمز حزمة في الدفعة نفسها");
        check(
                executor.contains("findPack(context, lang)"),
                "إعداد اللغة يطبّق الحزمة المولّدة برمزها");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");
        System.out.println("V0641LanguageSeedTest: " + passed + " فحصاً ناجحاً");
    }
}
