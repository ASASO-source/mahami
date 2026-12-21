import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SettingsInventoryLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * اختبارات JVM لنقل وجهات إعدادات 0.6.31: «الذكاء الاصطناعي» في الرئيسية يفتح مباشرة صفحة إعدادات
 * إضافة المزوّد في المساعد بلا صفحة وسيطة، وكل خيار ذكاء قائم
 * (مزوّد/نموذج/مفتاح/مخصص/إضافة/إرفاق/صلاحيات/سجل/ روتينات/إجراءات) له معرّف ووجهة في صفحة الذكاء
 * أو تبويب المساعد — فقدان أي معرّف يُفشل هنا. صف «الحظر والوضع الصارم» غائب من الرئيسية وخياراته
 * الستة باقية بوجهة المؤقت/التركيز ورابطه العميق يصل هناك. صفوف التكاملات خمس صفحات مستقلة بعقد
 * integration_page وكل خيار قائم تحت صفحته. الشكل على الجهاز فقط.
 */
public class V0631AiBlockSettingsTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    /**
     * معرّفات الذكاء المتوقعة مستقلة عن الجرد: حذف أي خيار أو إعادة تسميته في
     * SettingsInventoryLogic يُفشل هنا.
     */
    private static final String[] EXPECTED_AI_IDS = {
        "ai.provider_current",
        "ai.attach_tasks",
        "ai.provider_select",
        "ai.model_select",
        "ai.api_keys",
        "ai.custom_providers",
        "ai.add_custom_provider",
        "ai.agent_permissions",
        "ai.agent_log",
        "ai.routines",
        "ai.agent_actions",
    };

    /** معرّفات الحظر القائمة: نقل وجهة لا حذف وظيفة. */
    private static final String[] EXPECTED_BLOCKING_IDS = {
        "blocking.enabled",
        "blocking.strict",
        "blocking.lock_on_app",
        "blocking.app_list",
        "blocking.accessibility",
        "blocking.dnd",
    };

    /** خيارات التكاملات القائمة وصفحتها المتوقعة في العقد. */
    private static final String[][] EXPECTED_INTEGRATION_PAGES = {
        {"integrations.drive_choose_file", "drive"},
        {"integrations.drive_create_file", "drive"},
        {"integrations.sync_now", "drive"},
        {"integrations.sync_force", "drive"},
        {"integrations.sync_unlink", "drive"},
        {"integrations.sync_identity", "drive"},
        {"integrations.sync_log", "drive"},
        {"integrations.auto_backup", "drive"},
        {"integrations.manual_alternatives", "drive"},
        {"integrations.google_tasks", "google"},
        {"integrations.microsoft_todo", "microsoft"},
        {"integrations.bridge_export", "bridge"},
        {"integrations.bridge_import", "bridge"},
        {"integrations.language_packs", "languages"},
        {"appearance.language_packs_link", "languages"},
    };

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    private static SettingsInventoryLogic.Entry entry(String id) {
        for (SettingsInventoryLogic.Entry e : SettingsInventoryLogic.entries()) {
            if (e.id.equals(id)) return e;
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        testInventoryValid();
        testHubWithoutBlocking();
        testAiDirectDestination();
        testBlockingMovedToFocus();
        testIntegrationPagesContract();
        testI18nComplete();
        testSourceWiring();
        System.out.println("V0631AiBlockSettingsTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testInventoryValid() {
        List<String> problems = SettingsInventoryLogic.validate();
        check(problems.isEmpty(), "جرد سليم بلا مشاكل: " + problems);
        Set<String> ids = SettingsInventoryLogic.ids();
        check(ids.size() == SettingsInventoryLogic.entries().length, "لا معرّف مكرر");
        // 108 في 0.6.31 + تناسق/شكل أصلي/تراجع مسار B
        check(ids.size() == 114, "عدد الخيارات 114: " + ids.size());
        Map<String, Integer> counts = SettingsInventoryLogic.countsBySection();
        check(counts.get(SettingsInventoryLogic.AI) == 11, "ذكاء 11");
        check(counts.get(SettingsInventoryLogic.BLOCKING) == 6, "حظر 6 باقية في الجرد");
        check(counts.get(SettingsInventoryLogic.INTEGRATIONS) == 15, "تكاملات 15");
    }

    private static void testHubWithoutBlocking() {
        SettingsInventoryLogic.Section[] sections = SettingsInventoryLogic.sections();
        check(sections.length == 8, "ثمانية صفوف رئيسية");
        String[] order = {
            SettingsInventoryLogic.APPEARANCE,
            SettingsInventoryLogic.NAV,
            SettingsInventoryLogic.DATETIME,
            SettingsInventoryLogic.SOUNDS,
            SettingsInventoryLogic.WIDGET,
            SettingsInventoryLogic.AI,
            SettingsInventoryLogic.GENERAL,
            SettingsInventoryLogic.INTEGRATIONS
        };
        for (int i = 0; i < order.length; i++) {
            check(order[i].equals(sections[i].id), "ترتيب الصف " + i + ": " + sections[i].id);
            check(SettingsInventoryLogic.isHubSection(order[i]), "صف رئيسية: " + order[i]);
        }
        check(
                !SettingsInventoryLogic.isHubSection(SettingsInventoryLogic.BLOCKING),
                "لا صف حظر في الرئيسية");
        check(
                SettingsInventoryLogic.section(SettingsInventoryLogic.BLOCKING) == null,
                "الحظر ليس قسم رئيسية");
        check(sections[7].separateCard, "التكاملات بطاقة منفصلة أخيرة");
        check(!SettingsInventoryLogic.hubHasSlidersOrControls(), "الرئيسية تنقّل فقط بلا تحكمات");
        check(SettingsInventoryLogic.hubRowKinds().length == 8, "نوع تنقّل لكل صف رئيسية");
        check("‹".equals(SettingsInventoryLogic.chevron(true)), "سهم RTL لليسار");
        check("›".equals(SettingsInventoryLogic.chevron(false)), "سهم LTR لليمين");
    }

    private static void testAiDirectDestination() {
        check(
                SettingsInventoryLogic.TARGET_AI_SETTINGS.equals(
                        SettingsInventoryLogic.destinationForSection(SettingsInventoryLogic.AI)),
                "وجهة الذكاء صفحة إعدادات المزوّد مباشرة");
        check(
                !SettingsInventoryLogic.hasSectionPage(SettingsInventoryLogic.AI),
                "لا صفحة ذكاء وسيطة في الإعدادات");
        Set<String> ids = SettingsInventoryLogic.ids();
        for (String id : EXPECTED_AI_IDS) {
            check(ids.contains(id), "معرّف ذكاء موجود: " + id);
            SettingsInventoryLogic.Entry e = entry(id);
            check(
                    e != null && SettingsInventoryLogic.AI.equals(e.sectionId),
                    "خيار ذكاء في قسمه: " + id);
            check(
                    SettingsInventoryLogic.TARGET_AI_SETTINGS.equals(e.target)
                            || SettingsInventoryLogic.TARGET_ASSISTANT_QUICK.equals(e.target),
                    "وجهة ذكاء في صفحته/تبويبه: " + id + " -> " + (e == null ? null : e.target));
        }
        // الوكيل وروتيناته وصلاحياته وسجله داخل صفحة الذكاء
        String[] inAiPage = {
            "ai.provider_select", "ai.model_select",
            "ai.api_keys", "ai.custom_providers",
            "ai.add_custom_provider", "ai.attach_tasks",
            "ai.agent_permissions", "ai.agent_log",
            "ai.routines"
        };
        for (String id : inAiPage) {
            check(
                    SettingsInventoryLogic.TARGET_AI_SETTINGS.equals(entry(id).target),
                    "داخل صفحة الذكاء نفسها: " + id);
        }
        check(
                SettingsInventoryLogic.TARGET_ASSISTANT_QUICK.equals(
                        entry("ai.agent_actions").target),
                "إجراءات الوكيل في تبويب المساعد");
    }

    private static void testBlockingMovedToFocus() {
        check(
                SettingsInventoryLogic.TARGET_FOCUS.equals(
                        SettingsInventoryLogic.destinationForSection(
                                SettingsInventoryLogic.BLOCKING)),
                "رابط الحظر العميق يصل التركيز لا صفحة ميتة");
        check(
                !SettingsInventoryLogic.hasSectionPage(SettingsInventoryLogic.BLOCKING),
                "لا صفحة حظر فرعية في الإعدادات");
        check(
                SettingsInventoryLogic.isKnownSection(SettingsInventoryLogic.BLOCKING),
                "معرّف الحظر معروف للروابط القديمة");
        Set<String> ids = SettingsInventoryLogic.ids();
        for (String id : EXPECTED_BLOCKING_IDS) {
            check(ids.contains(id), "معرّف حظر موجود: " + id);
            String target = entry(id).target;
            check(
                    target != null && target.startsWith(SettingsInventoryLogic.TARGET_FOCUS),
                    "وجهة حظر داخل التركيز: " + id + " -> " + target);
        }
        check(SettingsInventoryLogic.destinationForSection("nope") == null, "معرّف مجهول بلا وجهة");
        check(SettingsInventoryLogic.destinationForSection(null) == null, "معرّف فارغ بلا وجهة");
    }

    private static void testIntegrationPagesContract() {
        check(
                "integration_page".equals(SettingsInventoryLogic.INTEGRATION_PAGE_EXTRA),
                "اسم extra العقد integration_page");
        String[] pages = SettingsInventoryLogic.integrationPages();
        check(pages.length == 5, "خمس صفحات تكامل");
        Set<String> pageSet = new HashSet<>();
        for (String page : pages) {
            check(SettingsInventoryLogic.isIntegrationPage(page), "صفحة عقد صالحة: " + page);
            pageSet.add(page);
        }
        String[] expected = {"drive", "google", "microsoft", "bridge", "languages"};
        for (String page : expected) {
            check(pageSet.contains(page), "صفحة موجودة: " + page);
        }
        check(!SettingsInventoryLogic.isIntegrationPage("hint"), "صفحة مجهولة مرفوضة");
        check(!SettingsInventoryLogic.isIntegrationPage(null), "صفحة فارغة مرفوضة");

        for (String[] pair : EXPECTED_INTEGRATION_PAGES) {
            String[] entryPages = SettingsInventoryLogic.integrationPagesForEntry(pair[0]);
            check(
                    entryPages.length == 1 && pair[1].equals(entryPages[0]),
                    "صفحة خيار " + pair[0] + " هي " + pair[1]);
        }
        // الدورية الخارجية على صفحتي Google وMicrosoft معاً
        String[] periodic =
                SettingsInventoryLogic.integrationPagesForEntry("integrations.external_periodic");
        check(
                periodic.length == 2
                        && "google".equals(periodic[0])
                        && "microsoft".equals(periodic[1]),
                "دورية خارجية على الصفحتين");
        check(
                SettingsInventoryLogic.integrationPagesForEntry("ai.routines").length == 0,
                "خيار غير تكامل بلا صفحة تكامل");
    }

    private static void testI18nComplete() {
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        // عناوين صفوف الرئيسية وخيارات الذكاء بست لغات
        for (SettingsInventoryLogic.Section s : SettingsInventoryLogic.sections()) {
            for (String lang : langs) {
                check(
                        I18n.hasTranslation(lang, s.titleKeyAr),
                        "عنوان صف مترجم " + lang + ": " + s.titleKeyAr);
            }
        }
        for (String id : EXPECTED_AI_IDS) {
            String title = entry(id).titleKeyAr;
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, title), "عنوان ذكاء مترجم " + lang + ": " + title);
            }
        }
        String[] rowTitles = {
            "حزم اللغات",
            "جسر تطبيقات المهام (JSON/CSV/Markdown)",
            "المزامنة: مربوطة — %s",
            "المزامنة: غير مربوطة بعد",
            "اختيار المزوّد والنموذج",
            "إرفاق مهامي كسياق",
            "صلاحيات الوكيل",
            "سجل الوكيل",
            "روتينات الذكاء"
        };
        for (String key : rowTitles) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "نص صف مترجم " + lang + ": " + key);
            }
        }
    }

    private static void testSourceWiring() throws Exception {
        String hub = source("app/src/io/github/asaso/mahami/SettingsActivity.java");
        check(
                hub.contains("AssistantActivity.aiSettingsIntent"),
                "صف الذكاء يفتح إعدادات المزوّد مباشرة");
        check(!hub.contains("SettingsInventoryLogic.BLOCKING"), "لا صف/ملخص حظر في الرئيسية");
        check(hub.contains("destinationForSection"), "رابط عميق يمر لوجهته الحية");
        check(hub.contains("scrollKeeper"), "ثبات تمرير الرئيسية باقٍ");

        String section = source("app/src/io/github/asaso/mahami/SettingsSectionActivity.java");
        check(
                section.contains("AssistantActivity.aiSettingsIntent"),
                "رابط ذكاء عميق لإعدادات المزوّد");
        check(section.contains("FocusActivity.class"), "رابط حظر عميق للتركيز");
        check(!section.contains("buildAi("), "لا صفحة ذكاء وسيطة");
        check(!section.contains("buildBlocking("), "لا صفحة حظر فرعية");
        check(!section.contains("settings_hint"), "لا تلميحات قسم قديمة للتكاملات");
        check(section.contains("INTEGRATION_PAGE_EXTRA"), "عقد integration_page في فتح التكاملات");
        String[] pageConstants = {
            "PAGE_DRIVE", "PAGE_GOOGLE", "PAGE_MICROSOFT", "PAGE_BRIDGE", "PAGE_LANGUAGES"
        };
        for (String constant : pageConstants) {
            check(section.contains(constant), "صف تكامل يستخدم " + constant);
        }
        check(section.contains("integrationRow("), "صفوف تكاملات بملخص حالة");
        check(section.contains("statusTextAr"), "ملخص حالة Google/Microsoft حي");
        check(section.contains("scrollKeeper"), "ثبات تمرير صفحات الأقسام باقٍ");
        check(section.contains("applyInsets"), "حواف نظام صفحات الأقسام باقية");

        String assistant = source("app/src/io/github/asaso/mahami/AssistantActivity.java");
        check(assistant.contains("EXTRA_OPEN_AI_SETTINGS"), "عقد فتح إعدادات الذكاء في المساعد");
        check(assistant.contains("openAiSettingsIfRequested"), "فتح مباشر عند الوصول من الإعدادات");
        check(assistant.contains("buildProviderSelectCard"), "اختيار مزوّد داخل صفحة الذكاء");
        check(assistant.contains("buildAgentOptionsCard"), "خيارات وكيل داخل صفحة الذكاء");
        check(assistant.contains("showAgentPermissionDialog()"), "صلاحيات الوكيل متاحة");
        check(assistant.contains("showAgentLogDialog()"), "سجل الوكيل متاح");
        check(assistant.contains("showRoutinesDialog()"), "روتينات الذكاء متاحة");
        check(assistant.contains("buildCustomProvidersCard"), "إدارة المزوّدين المخصصين باقية");
        check(assistant.contains("openAddCustomProvider"), "إضافة مزوّد مخصص باقية");
    }
}
