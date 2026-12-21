import io.github.asaso.mahami.AgentActions;
import io.github.asaso.mahami.AgentBrokerLogic;
import io.github.asaso.mahami.ClockTemplateLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لـ 0.6.39: إصلاحات لقطات المستخدم — لغة بلا strings، ساعة بمشهد إبداعي، خلفية بصورة
 * مولّدة.
 */
public class V0639BrokerFixesTest {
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

    private static AgentActions.Action only(String json) throws Exception {
        AgentActions.ParseResult r =
                AgentActions.parse(
                        json, new java.util.ArrayList<>(), System.currentTimeMillis(), "ar");
        check(r.actions.size() == 1, "إجراء واحد صالح: " + r.errors);
        return r.actions.get(0);
    }

    public static void main(String[] args) throws Exception {
        // لغة بلا strings: مقبولة، التطبيق يكمل الترجمة
        only(
                "{\"actions\":[{\"type\":\"language_create\","
                        + "\"name\":\"الصينية\",\"code\":\"zh\","
                        + "\"direction\":\"ltr\",\"fallback\":\"en\","
                        + "\"apply\":true}]}");

        // ساعة بنمط إبداعي sun: مشهد شمس لا رفض
        AgentActions.Action clock =
                only(
                        "{\"actions\":[{\"type\":\"clock_create\","
                                + "\"name\":\"نمط الشمس\","
                                + "\"styleId\":\"sun\",\"geometry\":{},"
                                + "\"colors\":{},\"apply\":true}]}");
        ClockTemplateLogic.Template template = AgentBrokerLogic.buildClockTemplate(clock);
        check(
                template != null
                        && "ring".equals(template.styleId)
                        && Double.valueOf(1).equals(template.geometry.get("scene_code")),
                "sun يتحول لمشهد شمس فوق ring");
        check(AgentBrokerLogic.sceneFromText("أشجار") == 2, "مشهد أشجار من الاسم العربي");

        // خلفية بوصف صورة دون ألوان: مقبولة
        only(
                "{\"actions\":[{\"type\":\"media_generate\","
                        + "\"slot\":\"background\","
                        + "\"prompt\":\"green forest with tall trees\","
                        + "\"scene\":\"forest\"}]}");

        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        check(
                assistant.contains("maybeAutoTranslateLanguage")
                        && assistant.contains("translateLanguageChunk"),
                "ترجمة لغة تلقائية على دفعات");
        String generator = source("app/src/io/github/asaso/mahami/AiImageGenerator.java");
        check(
                generator.contains("gemini-2.5-flash-image")
                        && generator.contains("images/generations"),
                "توليد صورة عبر Gemini وOpenAI");
        String executor = source("app/src/io/github/asaso/mahami/AgentBrokerExecutor.java");
        check(
                executor.contains("drawTreeLine") && executor.contains("AiImageGenerator.generate"),
                "مشهد طبيعي احتياطي وصورة مزوّد أولاً");
        String ui = source("app/src/io/github/asaso/mahami/AssistantUi.java");
        check(ui.contains("displayText"), "إخفاء JSON الخام في الفقاعة");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\""),
                "إصدار 0.6.88/96");

        System.out.println("V0639BrokerFixesTest: " + passed + " فحصاً ناجحاً");
    }
}
