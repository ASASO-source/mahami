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
 * اختبارات JVM لجرد إعدادات 0.6.26: كل إعداد قائم له معرّف ثابت وقسم جديد وصفحة فرعية، بلا حذف ولا
 * تكرار، والرئيسية بطاقات تنقّل فقط بلا منزلقات/مفاتيح، وأسهم تنعكس مع الاتجاه، ومعاينات مثبتة
 * لأقسامها، وترجمة عناوين الأقسام والنصوص الجديدة بست لغات، وربط المصدر فعلياً (تسجيل النشاط الفرعي
 * وتوزيع الأقسام). الشكل على الجهاز فقط.
 */
public class V0626SettingsInventoryTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    /**
     * المعرّفات المتوقعة مستقلة عن الجرد نفسه: حذف أي إعداد من SettingsInventoryLogic أو إعادة
     * تسميته يُفشل هنا.
     */
    private static final String[] EXPECTED_IDS = {
        "appearance.dark_light",
        "appearance.language",
        "appearance.speech_language",
        "appearance.language_packs_link",
        "appearance.font_scale",
            "appearance.font_colors",
            "appearance.font_families",
            "appearance.font_external",
        "appearance.density",
        "appearance.corner_radius",
        "appearance.spacing",
        "appearance.fab_visible",
        "appearance.fab_size",
        "appearance.fab_side",
        "appearance.header_compact",
        "appearance.status_line",
        "appearance.kanban_mode",
        "appearance.accent_color",
        "appearance.direction",
        "appearance.transition_style",
        "appearance.transition_speed",
        "appearance.theme",
        "appearance.background_kind",
        "appearance.background_scrim",
        "appearance.background_soft_dim",
        "appearance.background_screens",
        "appearance.custom_background",
        "appearance.tasks_view",
        "appearance.organize_view",
        "appearance.organize_density",
        "appearance.stats_view",
        "appearance.chat_view",
        "appearance.chat_font_size",
        "appearance.auto_harmony",
        "appearance.restore_original",
        "appearance.undo_appearance",
        "nav.labels",
        "nav.size",
        "nav.bottom_margin",
        "nav.top_margin",
        "nav.transitions_link",
        "datetime.morning_plan",
        "datetime.morning_time",
        "datetime.evening_review",
        "datetime.evening_time",
        "datetime.clock_customize",
        "datetime.pomodoro",
        "datetime.quiet_hours_link",
        "sounds.exact_reminder",
        "sounds.exact_permission",
        "sounds.advance_default",
        "sounds.repeat_interval",
        "sounds.repeat_max",
        "sounds.quiet_enabled",
        "sounds.quiet_start",
        "sounds.quiet_end",
        "sounds.quiet_mode",
        "sounds.tone",
        "sounds.tone_volume",
        "sounds.vibrate",
        "sounds.snooze_info",
        "sounds.focus_sounds",
        "widget.preview",
        "widget.hide_titles",
        "widget.refresh",
        "widget.add_hint",
        "ai.provider_current",
        "ai.attach_tasks",
        "ai.provider_select",
        "ai.api_keys",
        "ai.custom_providers",
        "ai.routines",
        "ai.model_select",
        "ai.add_custom_provider",
        "ai.agent_permissions",
        "ai.agent_log",
        "ai.agent_actions",
        "blocking.enabled",
        "blocking.strict",
        "blocking.lock_on_app",
        "blocking.app_list",
        "blocking.accessibility",
        "blocking.dnd",
        "general.haptics",
        "general.sort",
        "general.lock_pin",
        "general.lock_timeout",
        "general.lock_biometric",
        "general.backup_export",
        "general.backup_import",
        "general.display_fix",
        "general.display_safe",
        "general.productivity",
        "general.crash_log",
        "general.crash_share",
        "general.crash_clear",
        "general.onboarding",
        "general.help_about",
        "general.hide_titles_link",
        "integrations.drive_choose_file",
        "integrations.drive_create_file",
        "integrations.sync_now",
        "integrations.sync_force",
        "integrations.sync_unlink",
        "integrations.sync_identity",
        "integrations.sync_log",
        "integrations.auto_backup",
        "integrations.manual_alternatives",
        "integrations.google_tasks",
        "integrations.microsoft_todo",
        "integrations.external_periodic",
        "integrations.bridge_export",
        "integrations.bridge_import",
        "integrations.language_packs",
    };

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testInventoryComplete();
        testSectionsAndPages();
        testHubHasNoControls();
        testChevronAndPreview();
        testI18nComplete();
        testSourceWiring();
        System.out.println("V0626SettingsInventoryTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testInventoryComplete() {
        List<String> problems = SettingsInventoryLogic.validate();
        check(problems.isEmpty(), "جرد سليم بلا مشاكل: " + problems);
        Set<String> ids = SettingsInventoryLogic.ids();
        check(ids.size() == SettingsInventoryLogic.entries().length, "لا معرّف مكرر");
        check(ids.size() == EXPECTED_IDS.length, "عدد الإعدادات كما هو متوقع: " + ids.size());
        for (String id : EXPECTED_IDS) {
            check(ids.contains(id), "معرّف موجود في الجرد: " + id);
        }
        // لا إعداد زائد بلا توقع (نقل فقط، لا اختراع صامت)
        Set<String> expected = new HashSet<>();
        for (String id : EXPECTED_IDS) expected.add(id);
        check(ids.equals(expected), "الجرد يطابق المتوقع تماماً");
        Map<String, Integer> counts = SettingsInventoryLogic.countsBySection();
        // 30 قائمة + تناسق تلقائي/شكل أصلي/تراجع (مسار B)
        check(counts.get(SettingsInventoryLogic.APPEARANCE) == 36, "مظهر 36");
        check(counts.get(SettingsInventoryLogic.NAV) == 5, "تنقل 5");
        check(counts.get(SettingsInventoryLogic.DATETIME) == 7, "وقت 7");
        check(counts.get(SettingsInventoryLogic.SOUNDS) == 14, "أصوات 14");
        check(counts.get(SettingsInventoryLogic.WIDGET) == 4, "ودجت 4");
        check(counts.get(SettingsInventoryLogic.AI) == 11, "ذكاء 11");
        check(counts.get(SettingsInventoryLogic.BLOCKING) == 6, "حظر 6");
        check(counts.get(SettingsInventoryLogic.GENERAL) == 16, "عام 16");
        check(counts.get(SettingsInventoryLogic.INTEGRATIONS) == 15, "تكاملات 15");
        for (SettingsInventoryLogic.Entry e : SettingsInventoryLogic.entries()) {
            check(e.titleKeyAr != null && !e.titleKeyAr.isEmpty(), "عنوان لكل إعداد: " + e.id);
            if (e.kind == SettingsInventoryLogic.KIND_LINK) {
                check(e.target != null && !e.target.isEmpty(), "رابط بوجهة: " + e.id);
            }
        }
    }

    private static void testSectionsAndPages() {
        SettingsInventoryLogic.Section[] sections = SettingsInventoryLogic.sections();
        check(sections.length == 8, "ثمانية أقسام بلا حظر (0.6.31)");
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
        int separate = 0;
        for (int i = 0; i < order.length; i++) {
            check(order[i].equals(sections[i].id), "ترتيب القسم " + i);
            check(
                    SettingsInventoryLogic.hasSectionPage(order[i])
                            || SettingsInventoryLogic.AI.equals(order[i]),
                    "صفحة للقسم أو ذكاء مباشر " + order[i]);
            check(
                    !SettingsInventoryLogic.entriesIn(order[i]).isEmpty(),
                    "إعدادات في القسم " + order[i]);
            if (sections[i].separateCard) separate++;
        }
        check(separate == 1, "بطاقة منفصلة واحدة (التكاملات)");
        check(sections[7].separateCard, "التكاملات هي المنفصلة");
        check(!SettingsInventoryLogic.hasSectionPage("nope"), "قسم مجهول بلا صفحة");
        check(!SettingsInventoryLogic.hasSectionPage(null), "قسم فارغ بلا صفحة");
    }

    private static void testHubHasNoControls() {
        check(!SettingsInventoryLogic.hubHasSlidersOrControls(), "الرئيسية بلا منزلقات/تحكمات");
        int[] kinds = SettingsInventoryLogic.hubRowKinds();
        check(kinds.length == 8, "صف لكل قسم في الرئيسية");
        for (int kind : kinds) {
            check(kind == SettingsInventoryLogic.HUB_ROW_NAVIGATION, "كل صف رئيسية تنقّل فقط");
        }
        check(SettingsInventoryLogic.MIN_TOUCH_DP >= 48, "هدف لمس 48dp على الأقل");
        check(SettingsInventoryLogic.HUB_ROW_MIN_HEIGHT_DP >= 48, "ارتفاع صف الرئيسية كافٍ للمس");
    }

    private static void testChevronAndPreview() {
        check("‹".equals(SettingsInventoryLogic.chevron(true)), "سهم RTL لليسار");
        check("›".equals(SettingsInventoryLogic.chevron(false)), "سهم LTR لليمين");
        check(
                SettingsInventoryLogic.hasPinnedPreview(SettingsInventoryLogic.APPEARANCE),
                "معاينة مظهر");
        check(SettingsInventoryLogic.hasPinnedPreview(SettingsInventoryLogic.NAV), "معاينة تنقل");
        check(
                SettingsInventoryLogic.hasPinnedPreview(SettingsInventoryLogic.SOUNDS),
                "معاينة أصوات");
        check(
                SettingsInventoryLogic.hasPinnedPreview(SettingsInventoryLogic.WIDGET),
                "معاينة ودجت");
        check(
                !SettingsInventoryLogic.hasPinnedPreview(SettingsInventoryLogic.GENERAL),
                "عام بلا معاينة");
        check(SettingsInventoryLogic.PREVIEW_FRAME_HEIGHT_DP > 0, "إطار معاينة ثابت الحجم");
    }

    private static void testI18nComplete() {
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (SettingsInventoryLogic.Section s : SettingsInventoryLogic.sections()) {
            for (String lang : langs) {
                check(
                        I18n.hasTranslation(lang, s.titleKeyAr),
                        "عنوان قسم مترجم " + lang + ": " + s.titleKeyAr);
            }
        }
        String[] newKeys = {
            "إخفاء تسميات القائمة السفلية",
            "عناوين المهام ظاهرة في الودجت",
            "التطبيقات المحظورة: %s",
            "إصلاح العرض والوضع الآمن",
            "الساعة والمؤقّت",
            "تخصيص الساعة",
            "مؤقّت التركيز والبومودورو",
            "معاينة الصوت والتنبيه",
            "سماع معاينة النغمة",
            "أصوات خلفية التركيز",
            "معاينة الودجت",
            "تحديث الودجت الآن",
            "حُدّث الودجت",
            "إضافة الودجت إلى الشاشة الرئيسية",
            "المزوّد الحالي",
            "اختيار المزوّد والنموذج",
            "مفاتيح المزوّدين",
            "روتينات الذكاء المجدولة",
            "غير مفعّل",
            "فرض الكتابة عند المزامنة اليدوية",
            "مزامنة خارجية دورية",
            "تصدير الجسر العام (JSON/CSV/Markdown)",
            "استيراد الجسر العام (JSON/CSV/Markdown)",
            "الفرز الافتراضي للمهام",
            "وقت الخطة الصباحية",
            "وقت المراجعة المسائية",
            "%s: %s • %s٪"
        };
        for (String key : newKeys) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "نص جديد مترجم " + lang + ": " + key);
            }
        }
    }

    private static void testSourceWiring() throws Exception {
        String hub = source("app/src/io/github/asaso/mahami/SettingsActivity.java");
        check(!hub.contains("SeekBar"), "لا منزلق في الرئيسية");
        check(!hub.contains("CheckBox"), "لا مفتاح في الرئيسية");
        check(!hub.contains("sliderRow"), "لا صف منزلق في الرئيسية");
        check(hub.contains("SettingsSectionActivity.sectionIntent"), "الرئيسية تفتح صفحات الأقسام");
        check(hub.contains("chevron(rtl())"), "سهم الرئيسية ينعكس مع الاتجاه");
        check(hub.contains("summaryFor"), "ملخص قيمة حالية في الرئيسية");

        String section = source("app/src/io/github/asaso/mahami/SettingsSectionActivity.java");
        String[] builders = {
            "buildAppearance",
            "buildDisplayAppearance",
            "buildTransitions",
            "buildVisuals",
            "buildNavDisplay",
            "buildDateTime",
            "buildReminders",
            "buildWidget",
            "buildGeneral",
            "buildLock",
            "buildBackup",
            "buildDisplayFix",
            "buildProductivityCrash",
            "buildHelp",
            "buildIntegrations",
            "pinnedPreview",
            "displayPreview",
            "soundPreview",
            "widgetPreview"
        };
        for (String b : builders) {
            check(section.contains(b), "بنّاء موجود: " + b);
        }
        // خيارات قائمة لم تُحذف من صفحاتها
        String[] kept = {
            "AppPrefs.setDark",
            "showLanguagePickerDialog",
            "UiPrefs.setSpeechLanguage",
            "sliderRow",
            "UiPrefs.setTransitionStyle",
            "UiPrefs.setTheme",
            "UiPrefs.setBackgroundKind",
            "viewModeButton",
            "ReminderScheduler.setExactEnabled",
            "ReminderAlert.setTone",
            "ReminderAlert.setVolume",
            "AppPrefs.setHideTitlesWhenLocked",
            "promptNewPin",
            "BackupManager.launchExport",
            "UiPrefs.fixDisplay",
            "UiPrefs.resetDisplay",
            "SyncActivity.class",
            "ClockCustomizeActivity.class"
        };
        for (String k : kept) {
            check(section.contains(k), "خيار محفوظ: " + k);
        }

        String manifest = source("app/AndroidManifest.xml");
        check(manifest.contains(".SettingsSectionActivity"), "النشاط الفرعي مسجل في المانيفست");
        check(manifest.contains(".SettingsActivity"), "الرئيسية مسجلة في المانيفست");
    }
}
