import io.github.asaso.mahami.AgentActions;
import io.github.asaso.mahami.AgentBrokerLogic;
import io.github.asaso.mahami.Task;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * اختبارات JVM لـ 0.6.37: وسيط أوامر الوكيل (Broker) — مخطط ثابت، مدمّر بتأكيد دائماً، لغة مولّدة،
 * وسائط مولّدة مقيدة، قالب ساعة مولّد معزول، وربط مصدري للتنفيذ والتراجع والقفل الصارم.
 */
public class V0637BrokerTest {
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

    private static AgentActions.ParseResult parse(String json) {
        return AgentActions.parse(json, new ArrayList<Task>(), System.currentTimeMillis(), "ar");
    }

    public static void main(String[] args) throws Exception {
        // ---------- تحليل أوامر الوسيط ----------
        AgentActions.ParseResult trash = parse("{\"actions\":[{\"type\":\"trash_empty\"}]}");
        check(
                trash.actions.size() == 1
                        && trash.actions.get(0).type == AgentActions.ActionType.TRASH_EMPTY,
                "trash_empty يُحلَّل");
        check(
                AgentActions.requiresApprovalAlways(trash.actions.get(0)),
                "تفريغ السلة تأكيد دائماً");
        check(
                AgentActions.decideBatch(AgentActions.PermissionLevel.DIRECT, trash.actions)
                        == AgentActions.Decision.PREVIEW_APPROVE,
                "المدمّر يعاين حتى في DIRECT");
        check(
                AgentActions.decideBatch(AgentActions.PermissionLevel.READ_ONLY, trash.actions)
                        == AgentActions.Decision.REJECTED,
                "قراءة فقط ترفض الوسيط");

        AgentActions.ParseResult badField =
                parse("{\"actions\":[{\"type\":\"trash_empty\"," + "\"shell\":\"rm -rf\"}]}");
        check(badField.actions.isEmpty(), "حقل خارج المخطط يرفض الأمر");
        AgentActions.ParseResult hardDelete = parse("{\"actions\":[{\"type\":\"purge\"}]}");
        check(hardDelete.actions.isEmpty(), "purge العام ما يزال مرفوضاً");

        AgentActions.ParseResult setting =
                parse(
                        "{\"actions\":[{\"type\":\"setting\","
                                + "\"key\":\"api_key\",\"value\":\"x\"}]}");
        check(setting.actions.isEmpty(), "إعداد خارج القائمة البيضاء مرفوض");
        AgentActions.ParseResult goodSetting =
                parse(
                        "{\"actions\":[{\"type\":\"setting\","
                                + "\"key\":\"quiet_hours\",\"value\":true}]}");
        check(
                goodSetting.actions.size() == 1
                        && !AgentActions.requiresApprovalAlways(goodSetting.actions.get(0)),
                "إعداد مسموح بلا تأكيد دائم");

        AgentActions.ParseResult pomodoro =
                parse("{\"actions\":[{\"type\":\"pomodoro\"," + "\"op\":\"pause\"}]}");
        check(
                pomodoro.actions.size() == 1
                        && !AgentBrokerLogic.isDestructive(pomodoro.actions.get(0)),
                "إيقاف مؤقت غير مدمّر");
        AgentActions.ParseResult pomoStart =
                parse("{\"actions\":[{\"type\":\"pomodoro\"," + "\"op\":\"start\"}]}");
        check(
                AgentBrokerLogic.isDestructive(pomoStart.actions.get(0)),
                "بدء البومودورو تأكيد (قد يقفل الصارم)");

        // ---------- لغة مولّدة ----------
        AgentActions.ParseResult language =
                parse(
                        "{\"actions\":[{\"type\":\"language_create\","
                                + "\"name\":\"Test\",\"code\":\"xx\","
                                + "\"direction\":\"ltr\",\"fallback\":\"en\","
                                + "\"apply\":true,\"strings\":"
                                + "{\"مهامي\":\"My Tasks\"}}]}");
        check(language.actions.size() == 1, "language_create يُحلَّل");
        AgentActions.ParseResult badLanguage =
                parse(
                        "{\"actions\":[{\"type\":\"language_create\","
                                + "\"name\":\"X\",\"strings\":{}}]}");
        check(badLanguage.actions.size() == 1, "حزمة بلا strings مقبولة وتُكمل ترجمتها تلقائياً");

        // ---------- وسائط مولّدة مقيدة ----------
        AgentActions.ParseResult media =
                parse(
                        "{\"actions\":[{\"type\":\"media_generate\","
                                + "\"slot\":\"background\","
                                + "\"color1\":\"#102030\","
                                + "\"color2\":\"#405060\","
                                + "\"pattern\":\"stars\"}]}");
        check(media.actions.size() == 1, "خلفية مولّدة تُحلَّل");
        AgentActions.ParseResult badMedia =
                parse(
                        "{\"actions\":[{\"type\":\"media_generate\","
                                + "\"slot\":\"background\","
                                + "\"color1\":\"red\","
                                + "\"color2\":\"#405060\"}]}");
        check(badMedia.actions.isEmpty(), "لون غير صالح مرفوض");
        byte[] wav = AgentBrokerLogic.generateWav(880, 300, "chime");
        check(
                wav.length == 44 + 22050 * 300 / 1000 * 2 && wav[0] == 'R' && wav[8] == 'W',
                "WAV مولّد بترويسة RIFF ومدة مقيدة");
        check(
                AgentBrokerLogic.parseColor("#FF8800") != null
                        && AgentBrokerLogic.parseColor("orange") == null,
                "تحليل لون صارم");

        // ---------- قالب ساعة مولّد ----------
        AgentActions.ParseResult clock =
                parse(
                        "{\"actions\":[{\"type\":\"clock_create\","
                                + "\"name\":\"قالب ذكاء\",\"styleId\":\"ring\","
                                + "\"geometry\":{\"thickness_pct\":12},"
                                + "\"colors\":{\"focus\":\"#00AA88\"},"
                                + "\"apply\":true}]}");
        check(
                clock.actions.size() == 1
                        && AgentBrokerLogic.buildClockTemplate(clock.actions.get(0)) != null,
                "قالب مولّد ضمن الحدود");
        AgentActions.ParseResult badClock =
                parse(
                        "{\"actions\":[{\"type\":\"clock_create\","
                                + "\"name\":\"X\",\"styleId\":\"nope\"}]}");
        check(badClock.actions.size() == 1, "نمط إبداعي مجهول يُقبل قالباً مولّداً لا يُرفض");

        // ---------- حذف مجموعة وتراجع مهمّي ----------
        Task t1 = new Task();
        t1.uuid = "u1";
        t1.title = "أ";
        Task t2 = new Task();
        t2.uuid = "u2";
        t2.title = "ب";
        List<Task> tasks = new ArrayList<>();
        tasks.add(t1);
        tasks.add(t2);
        AgentActions.ParseResult deleteGroup =
                AgentActions.parse(
                        "{\"actions\":[{\"type\":\"delete_tasks\","
                                + "\"taskIds\":[\"u1\",\"u2\"]}]}",
                        tasks,
                        System.currentTimeMillis(),
                        "ar");
        check(
                deleteGroup.actions.size() == 1
                        && AgentActions.requiresApprovalAlways(deleteGroup.actions.get(0)),
                "حذف مجموعة تأكيد دائماً");
        AgentActions.ApplyResult applied =
                AgentActions.apply(tasks, deleteGroup.actions, System.currentTimeMillis(), "ar");
        check(
                applied.ok
                        && tasks.get(0).deleted
                        && tasks.get(1).deleted
                        && applied.affectedUuids.size() == 2,
                "حذف المجموعة ناعم للسلة");
        check(AgentActions.undo(tasks, applied) && !tasks.get(0).deleted, "تراجع حذف المجموعة");

        // ---------- ربط مصدري ----------
        String executor = source("app/src/io/github/asaso/mahami/AgentBrokerExecutor.java");
        check(
                executor.contains("editLocked") && executor.contains("الوضع الصارم"),
                "رفض البومودورو أثناء القفل مع سبب");
        check(
                executor.contains("saveDomainSnapshot")
                        && executor.contains("restoreDomainSnapshot"),
                "لقطة مجالات وتراجع");
        check(
                executor.contains("CustomLanguageStore.save") && executor.contains("modeFor"),
                "لغة مولّدة عبر مخزن الحزم المعزول");
        check(
                executor.contains("saveGeneratedBitmap") && executor.contains("importCustomBytes"),
                "وسائط مولّدة لخاناتها المعزولة");
        check(
                executor.contains("loadGeneratedTemplates")
                        && !executor.contains("saveTemplates(context"),
                "قوالب مولّدة فقط دون قوالب المستخدم");
        String clockStore = source("app/src/io/github/asaso/mahami/ClockStore.java");
        check(
                clockStore.contains("clock_generated_templates_json")
                        && clockStore.contains("clock_generated_applied_name"),
                "مخزن مولّدة مستقل");
        String timer = source("app/src/io/github/asaso/mahami/TimerClockView.java");
        check(
                timer.contains("appliedGeneratedTemplate") && timer.contains("في الذاكرة فقط"),
                "تطبيق القالب طبقة عرض بلا كتابة فوق المدمج");
        String focus = source("app/src/io/github/asaso/mahami/FocusActivity.java");
        check(
                focus.contains("الرجوع للأساسية") && focus.contains("حذف القالب"),
                "زر رجوع وحذف فوري في التركيز");
        String manifest = source("app/AndroidManifest.xml");
        check(
                manifest.contains("android:versionCode=\"102\"")
                        && manifest.contains("android:versionName=\"0.6.93\"")
                        && manifest.contains("io.github.asaso.mahami"),
                "إصدار 0.6.88/96 بنفس الحزمة");

        System.out.println("V0637BrokerTest: " + passed + " فحصاً ناجحاً");
    }
}
