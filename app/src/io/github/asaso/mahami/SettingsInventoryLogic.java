package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * جرد إعدادات «مهامي» الكامل (0.6.26، حُدّث في 0.6.31): منطق نقي بلا Android يصف كل إعداد/خيار قائم
 * بمعرّف ثابت ووجهته الفعلية. الرئيسية ثمانية صفوف تنقّل: ستة أقسام بصفحات فرعية، و«الذكاء
 * الاصطناعي» يفتح مباشرة صفحة إعدادات المزوّد في المساعد (بلا صفحة وسيطة)، وبطاقة التكاملات
 * المنفصلة. «الحظر والوضع الصارم» لم يعد صفاً في الرئيسية: تحكمه الكامل داخل المؤقت/التركيز، وبقي
 * معرّفه هنا للروابط العميقة القديمة ولجرد خياراته بوجهة FocusActivity — نقل وجهة لا حذف وظيفة.
 * اختبار V0631AiBlockSettingsTest يفشل إن فُقد معرّف ذكاء/حظر أو عاد صف الحظر للرئيسية أو انكسر عقد
 * صفحات التكاملات.
 */
public final class SettingsInventoryLogic {
    private SettingsInventoryLogic() {}

    // ---------- الأقسام بترتيب الرئيسية (0.6.31) ----------
    public static final String APPEARANCE = "appearance";
    public static final String NAV = "nav";
    public static final String DATETIME = "datetime";
    public static final String SOUNDS = "sounds";
    public static final String WIDGET = "widget";
    public static final String AI = "ai";

    /**
     * معرّف قديم للروابط العميقة فقط: ليس قسماً في الرئيسية ولا صفحة إعدادات فرعية؛ وجهته
     * FocusActivity حيث التحكم الكامل بالحظر والوضع الصارم.
     */
    public static final String BLOCKING = "blocking";

    public static final String GENERAL = "general";

    /** بطاقة منفصلة أسفل الرئيسية: الربط والتكاملات الخارجية. */
    public static final String INTEGRATIONS = "integrations";

    // ---------- صفحات المظهر الداخلية بحسب النوع ----------
    /** ثيم وألوان: ليلي/نهاري وثيم ولون تمييز. */
    public static final String GROUP_THEME = "theme_colors";

    /** خط ونص ولغة: لغة وكلام وحزم وخط واتجاه وخط محادثة. */
    public static final String GROUP_FONT = "font_text";

    /** الخطوط: ألوان وأنواع وأحجام وخطوط خارجية لكل قسم. */
    public static final String GROUP_FONTS = "fonts";

    /** خلفية وتعتيم: مشهد وتعتيم وشاشات وصورة مخصصة. */
    public static final String GROUP_BACKGROUND = "background_dim";

    /** انتقالات الشاشات: نمط وسرعة بمعاينتها المتحركة. */
    public static final String GROUP_TRANSITIONS = "transitions";

    /** بطاقات وعرض مهام: كثافة وزوايا وتباعد وطرق عرض. */
    public static final String GROUP_CARDS = "cards_tasks";

    /** الشريط والتنقل: زر عائم وترويسة وحالة ورابط التنقل. */
    public static final String GROUP_BAR = "bar_nav";

    /** تناسق واستعادة: تناسق تلقائي وشكل أصلي وتراجع. */
    public static final String GROUP_HARMONY = "harmony_restore";

    /** نوع العنصر في صفحة قسمه. */
    public static final int KIND_CONTROL = 0; // تحكم مباشر في الصفحة

    public static final int KIND_LINK = 1; // يفتح صفحته القائمة/قسماً آخر
    public static final int KIND_INFO = 2; // سطر حالة/معلومة بلا تحكم

    // ---------- وجهات خاصة خارج صفحات الأقسام ----------
    /** صفحة إعدادات إضافة الذكاء داخل المساعد (حوار المزوّد). */
    public static final String TARGET_AI_SETTINGS = "AssistantActivity:ai_settings";

    /** أزرار الوكيل السريعة في تبويب المساعد نفسه. */
    public static final String TARGET_ASSISTANT_QUICK = "AssistantActivity:quick_actions";

    /** التحكم الكامل بالحظر/الصارم داخل المؤقت/التركيز. */
    public static final String TARGET_FOCUS = "FocusActivity";

    /** من التركيز إلى قائمة التطبيقات المحظورة وخدمتها. */
    public static final String TARGET_FOCUS_BLOCK = "FocusActivity>AppBlockActivity";

    // ---------- عقد صفحات التكاملات في SyncActivity ----------
    /** اسم الـ extra الذي يفتح صفحة تكامل مستقلة. */
    public static final String INTEGRATION_PAGE_EXTRA = "integration_page";

    public static final String PAGE_DRIVE = "drive";
    public static final String PAGE_GOOGLE = "google";
    public static final String PAGE_MICROSOFT = "microsoft";
    public static final String PAGE_BRIDGE = "bridge";
    public static final String PAGE_LANGUAGES = "languages";
    private static final String[] INTEGRATION_PAGES = {
        PAGE_DRIVE, PAGE_GOOGLE, PAGE_MICROSOFT, PAGE_BRIDGE, PAGE_LANGUAGES
    };

    /** وجهة صف تكامل: SyncActivity بصفحة مستقلة بعقد ثابت. */
    public static String integrationTarget(String page) {
        return "SyncActivity:" + INTEGRATION_PAGE_EXTRA + "=" + page;
    }

    /** صف الرئيسية: تنقّل فقط — لا منزلق ولا مفتاح ولا خيار تفصيلي. */
    public static final int HUB_ROW_NAVIGATION = 0;

    /** حدّ اللمس الأدنى لكل صف/زر في الرئيسية والصفحات (dp). */
    public static final int MIN_TOUCH_DP = 48;

    /** ارتفاع صف قسم في الرئيسية (dp): عنوان + ملخص بلا قصّ. */
    public static final int HUB_ROW_MIN_HEIGHT_DP = 64;

    /** ارتفاع إطار المعاينة الثابت أعلى صفحات المعاينة (dp). */
    public static final int PREVIEW_FRAME_HEIGHT_DP = 184;

    /** قسم في الرئيسية: معرّف، عنوان عربي (مفتاح I18n)، أيقونة. */
    public static final class Section {
        public final String id;
        public final String titleKeyAr;
        public final String icon;

        /** بطاقة منفصلة عن بطاقة الأقسام السبعة (التكاملات). */
        public final boolean separateCard;

        /** معاينة حية ثابتة أعلى صفحة القسم (إطار ثابت الحجم). */
        public final boolean pinnedPreview;

        Section(
                String id,
                String titleKeyAr,
                String icon,
                boolean separateCard,
                boolean pinnedPreview) {
            this.id = id;
            this.titleKeyAr = titleKeyAr;
            this.icon = icon;
            this.separateCard = separateCard;
            this.pinnedPreview = pinnedPreview;
        }
    }

    /** إعداد واحد في الجرد. */
    public static final class Entry {
        public final String id;
        public final String sectionId;

        /** عنوان عربي قائم (مفتاح I18n) يصف الإعداد. */
        public final String titleKeyAr;

        public final int kind;

        /** وجهة الرابط: اسم نشاط بسيط أو section:<id> أو system. */
        public final String target;

        /**
         * صفحة المظهر الداخلية لهذا العنصر (GROUP_*)، أو null خارج المظهر. هو إثبات مكان كل عنصر
         * مظهر الجديد بعد تقسيم الصفحة الطويلة بحسب النوع.
         */
        public final String groupId;

        Entry(String id, String sectionId, String titleKeyAr, int kind, String target) {
            this(id, sectionId, titleKeyAr, kind, target, null);
        }

        Entry(
                String id,
                String sectionId,
                String titleKeyAr,
                int kind,
                String target,
                String groupId) {
            this.id = id;
            this.sectionId = sectionId;
            this.titleKeyAr = titleKeyAr;
            this.kind = kind;
            this.target = target;
            this.groupId = groupId;
        }
    }

    /** صفحة مظهر داخلية: معرّف وعنوان وأيقونة ومعاينة مثبتة. */
    public static final class AppearanceGroup {
        public final String id;
        public final String titleKeyAr;
        public final String icon;

        /**
         * معاينة حية مثبتة أعلى الصفحة الداخلية. الانتقالات وحدها بلا معاينة علوية: معاينتها
         * المتحركة ثابتة الارتفاع داخل بطاقتها هي المعاينة المناسبة لها.
         */
        public final boolean pinnedPreview;

        AppearanceGroup(String id, String titleKeyAr, String icon, boolean pinnedPreview) {
            this.id = id;
            this.titleKeyAr = titleKeyAr;
            this.icon = icon;
            this.pinnedPreview = pinnedPreview;
        }
    }

    /** صفحات المظهر الداخلية السبع بترتيب قائمتها. */
    private static final AppearanceGroup[] APPEARANCE_GROUPS = {
        new AppearanceGroup(GROUP_THEME, "ثيم وألوان", "🎨", true),
        new AppearanceGroup(GROUP_FONT, "اللغة", "🔤", false),
        new AppearanceGroup(GROUP_FONTS, "الخطوط", "Aa", true),
        new AppearanceGroup(GROUP_BACKGROUND, "خلفية وتعتيم", "🖼", false),
        new AppearanceGroup(GROUP_TRANSITIONS, "انتقالات الشاشات", "✨", false),
        new AppearanceGroup(GROUP_CARDS, "بطاقات وعرض المهام", "🃏", true),
        new AppearanceGroup(GROUP_BAR, "الشريط والتنقل", "🧭", true),
    };

    /** صفوف الرئيسية الثمانية بترتيبها (بلا صف حظر). */
    private static final Section[] SECTIONS = {
        new Section(APPEARANCE, "المظهر والواجهة", "🎨", false, true),
        new Section(NAV, "شريط التنقل", "🧭", false, true),
        new Section(DATETIME, "الوقت والتاريخ", "🕐", false, false),
        new Section(SOUNDS, "الأصوات والتنبيهات", "🔔", false, true),
        new Section(WIDGET, "الودجت", "🧩", false, true),
        new Section(AI, "الذكاء الاصطناعي", "🤖", false, false),
        new Section(GENERAL, "عام", "⚙", false, false),
        new Section(INTEGRATIONS, "الربط والتكاملات الخارجية", "🔗", true, false),
    };

    private static Entry c(String id, String section, String title) {
        return new Entry(id, section, title, KIND_CONTROL, null);
    }

    private static Entry l(String id, String section, String title, String target) {
        return new Entry(id, section, title, KIND_LINK, target);
    }

    private static Entry i(String id, String section, String title) {
        return new Entry(id, section, title, KIND_INFO, null);
    }

    /** عنصر مظهر بصفحته الداخلية (تحكم مباشر فيها). */
    private static Entry gc(String id, String group, String title) {
        return new Entry(id, APPEARANCE, title, KIND_CONTROL, null, group);
    }

    /** عنصر مظهر رابط من صفحته الداخلية لوجهته القائمة. */
    private static Entry gl(String id, String group, String title, String target) {
        return new Entry(id, APPEARANCE, title, KIND_LINK, target, group);
    }

    /**
     * الجرد كاملاً. الترتيب داخل القسم هو ترتيب ظهوره في وجهته تقريباً. الروابط لصفحات قائمة
     * (SyncActivity بصفحات تكامل مستقلة، وAssistantActivity بإعدادات ذكائه، وFocusActivity بحظره،
     * وClockCustomizeActivity) لأن تحكماتها محروسة هناك (تأكيدات القفل الصارم، مفاتيح مشفرة، OAuth)
     * ولا تُنسخ في الإعدادات.
     */
    private static final Entry[] ENTRIES = {
        // ---- المظهر والواجهة (33: 30 قائمة + تناسق/استعادة/تراجع) ----
        gc("appearance.dark_light", GROUP_THEME, "المظهر"),
        gc("appearance.language", GROUP_FONT, "اللغة"),
        gc("appearance.speech_language", GROUP_FONT, "لغة الكلام"),
        gl(
                "appearance.language_packs_link",
                GROUP_FONT,
                "حزم اللغات",
                integrationTarget(PAGE_LANGUAGES)),
        gc("appearance.font_scale", GROUP_FONTS, "حجم خط التطبيق"),
        gc("appearance.font_colors", GROUP_FONTS, "ألوان الخطوط"),
        gc("appearance.font_families", GROUP_FONTS, "أنواع الخطوط"),
        gc("appearance.font_external", GROUP_FONTS, "خط خارجي"),
        gc("appearance.density", GROUP_CARDS, "كثافة الواجهة"),
        gc("appearance.corner_radius", GROUP_CARDS, "استدارة الزوايا"),
        gc("appearance.spacing", GROUP_CARDS, "تباعد العناصر"),
        gc("appearance.fab_visible", GROUP_BAR, "إظهار زر الإضافة العائم"),
        gc("appearance.fab_size", GROUP_BAR, "حجم الزر العائم"),
        gc("appearance.fab_side", GROUP_BAR, "موضع الزر العائم"),
        gc("appearance.header_compact", GROUP_BAR, "ترويسة مضغوطة"),
        gc("appearance.status_line", GROUP_BAR, "إظهار حالة المزامنة في القائمة الجانبية"),
        gc("appearance.kanban_mode", GROUP_CARDS, "عرض أعمدة الكانبان"),
        gc("appearance.accent_color", GROUP_THEME, "لون التمييز"),
        gc("appearance.direction", GROUP_FONT, "اتجاه الواجهة"),
        gc("appearance.transition_style", GROUP_TRANSITIONS, "نمط الانتقال"),
        gc("appearance.transition_speed", GROUP_TRANSITIONS, "سرعة الانتقال"),
        gc("appearance.theme", GROUP_THEME, "الثيم"),
        gc("appearance.background_kind", GROUP_BACKGROUND, "الخلفية"),
        gc("appearance.background_scrim", GROUP_BACKGROUND, "تعتيم الخلفية"),
        gc("appearance.background_soft_dim", GROUP_BACKGROUND, "تعتيم ناعم إضافي"),
        gc("appearance.background_screens", GROUP_BACKGROUND, "إظهار الخلفية على"),
        gc("appearance.custom_background", GROUP_BACKGROUND, "صورة مخصصة"),
        gc("appearance.tasks_view", GROUP_CARDS, "طريقة عرض المهام"),
        gc("appearance.organize_view", GROUP_CARDS, "طريقة عرض تنظيم"),
        gc("appearance.organize_density", GROUP_CARDS, "كثافة بطاقات تنظيم"),
        gc("appearance.stats_view", GROUP_CARDS, "طريقة عرض الإحصائيات"),
        gc("appearance.chat_view", GROUP_CARDS, "طريقة عرض المحادثة"),
        gc("appearance.chat_font_size", GROUP_FONT, "حجم خط المحادثة"),
        gc("appearance.auto_harmony", GROUP_CARDS, "تناسق تلقائي"),
        gc("appearance.restore_original", GROUP_CARDS, "إعادة الشكل الأصلي"),
        gc("appearance.undo_appearance", GROUP_CARDS, "تراجع عن آخر تغيير مظهر"),

        // ---- شريط التنقل (5) ----
        c("nav.labels", NAV, "إظهار تسميات القائمة السفلية"),
        c("nav.size", NAV, "حجم القائمة السفلية"),
        c("nav.bottom_margin", NAV, "هامش سفلي إضافي فوق أزرار النظام"),
        c("nav.top_margin", NAV, "هامش علوي إضافي لشريط الحالة/النوتش"),
        l("nav.transitions_link", NAV, "انتقالات الشاشات", "section:" + APPEARANCE),

        // ---- الوقت والتاريخ (7) ----
        c("datetime.morning_plan", DATETIME, "إشعار خطة صباحية (محلياً من مهامك)"),
        c("datetime.morning_time", DATETIME, "وقت الخطة الصباحية"),
        c("datetime.evening_review", DATETIME, "إشعار مراجعة مسائية (محلياً من مهامك)"),
        c("datetime.evening_time", DATETIME, "وقت المراجعة المسائية"),
        l("datetime.clock_customize", DATETIME, "تخصيص الساعة", "ClockCustomizeActivity"),
        l("datetime.pomodoro", DATETIME, "مؤقّت التركيز والبومودورو", "FocusActivity"),
        l("datetime.quiet_hours_link", DATETIME, "ساعات هدوء", "section:" + SOUNDS),

        // ---- الأصوات والتنبيهات (14) ----
        c("sounds.exact_reminder", SOUNDS, "تذكير دقيق بالساعة"),
        l("sounds.exact_permission", SOUNDS, "إذن التذكير الدقيق", "system"),
        c("sounds.advance_default", SOUNDS, "التنبيه المبكر الافتراضي"),
        c("sounds.repeat_interval", SOUNDS, "تكرار التذكير إن لم تستجب"),
        c("sounds.repeat_max", SOUNDS, "أقصى مرات التكرار"),
        c("sounds.quiet_enabled", SOUNDS, "ساعات هدوء"),
        c("sounds.quiet_start", SOUNDS, "بداية الهدوء"),
        c("sounds.quiet_end", SOUNDS, "نهاية الهدوء"),
        c("sounds.quiet_mode", SOUNDS, "أثناء الهدوء (غير العالية)"),
        c("sounds.tone", SOUNDS, "نغمة التذكير"),
        c("sounds.tone_volume", SOUNDS, "مستوى صوت نغمة التذكير"),
        c("sounds.vibrate", SOUNDS, "اهتزاز التذكير"),
        i("sounds.snooze_info", SOUNDS, "غفوة التذكير"),
        l("sounds.focus_sounds", SOUNDS, "أصوات خلفية التركيز", "FocusActivity"),

        // ---- الودجت (4) ----
        i("widget.preview", WIDGET, "معاينة الودجت"),
        c("widget.hide_titles", WIDGET, "إخفاء عناوين المهام في الودجت والإشعارات"),
        c("widget.refresh", WIDGET, "تحديث الودجت الآن"),
        i("widget.add_hint", WIDGET, "إضافة الودجت إلى الشاشة الرئيسية"),

        // ---- الذكاء الاصطناعي (11) ----
        // كلها في صفحة إعدادات الذكاء المباشرة داخل
        // المساعد (اختيار مزوّد/نموذج/مفتاح/مخصص/وكيل)
        // أو أزراره السريعة في تبويب المساعد؛ لا صفحة
        // وسيطة في الإعدادات منذ 0.6.31.
        new Entry("ai.provider_current", AI, "المزوّد الحالي", KIND_INFO, TARGET_AI_SETTINGS),
        new Entry("ai.attach_tasks", AI, "إرفاق مهامي كسياق", KIND_CONTROL, TARGET_AI_SETTINGS),
        l("ai.provider_select", AI, "اختيار المزوّد والنموذج", TARGET_AI_SETTINGS),
        l("ai.model_select", AI, "النموذج", TARGET_AI_SETTINGS),
        l("ai.api_keys", AI, "مفاتيح المزوّدين", TARGET_AI_SETTINGS),
        l("ai.custom_providers", AI, "المزوّدون المخصصون", TARGET_AI_SETTINGS),
        l("ai.add_custom_provider", AI, "+ إضافة مزوّد مخصص", TARGET_AI_SETTINGS),
        l("ai.agent_permissions", AI, "صلاحيات الوكيل", TARGET_AI_SETTINGS),
        l("ai.agent_log", AI, "سجل الوكيل", TARGET_AI_SETTINGS),
        l("ai.routines", AI, "روتينات الذكاء المجدولة", TARGET_AI_SETTINGS),
        l("ai.agent_actions", AI, "إجراءات على مهامي", TARGET_ASSISTANT_QUICK),

        // ---- الحظر والوضع الصارم (6) ----
        // لا صف في الرئيسية منذ 0.6.31: التحكم الكامل
        // داخل المؤقت/التركيز بتأكيداته وقفل تعديله،
        // وقائمة التطبيقات/الخدمة منه إلى صفحتها
        // المحروسة. الجرد يثبت بقاء كل خيار ووجهته.
        l("blocking.enabled", BLOCKING, "تفعيل الحظر أثناء التركيز", TARGET_FOCUS),
        l("blocking.strict", BLOCKING, "الوضع الصارم", TARGET_FOCUS),
        l("blocking.lock_on_app", BLOCKING, "قفل على مهامي (داخل الوضع الصارم)", TARGET_FOCUS),
        l("blocking.app_list", BLOCKING, "التطبيقات المحظورة", TARGET_FOCUS_BLOCK),
        l("blocking.accessibility", BLOCKING, "خدمة إمكانية الوصول", TARGET_FOCUS_BLOCK),
        l("blocking.dnd", BLOCKING, "عدم الإزعاج أثناء مرحلة العمل", TARGET_FOCUS),

        // ---- عام (16) ----
        c("general.haptics", GENERAL, "الاهتزاز اللمسي عند اللمس"),
        c("general.sort", GENERAL, "الفرز الافتراضي للمهام"),
        c("general.lock_pin", GENERAL, "قفل التطبيق"),
        c("general.lock_timeout", GENERAL, "مهلة القفل"),
        c("general.lock_biometric", GENERAL, "البصمة / الوجه لفتح القفل"),
        c("general.backup_export", GENERAL, "تصدير نسخة احتياطية"),
        c("general.backup_import", GENERAL, "استيراد نسخة احتياطية"),
        c("general.display_fix", GENERAL, "إصلاح العرض بضغطة واحدة"),
        c("general.display_safe", GENERAL, "الوضع الآمن: إعادة المظهر للافتراضي"),
        l("general.productivity", GENERAL, "عادات ومشاريع وخطة اليوم", "ProductivityActivity"),
        c("general.crash_log", GENERAL, "سجل أعطال محلي (اختياري، لا يُرسل لأحد)"),
        c("general.crash_share", GENERAL, "مشاركة سجل الأعطال"),
        c("general.crash_clear", GENERAL, "مسح سجل الأعطال"),
        l("general.onboarding", GENERAL, "معالج الإعداد", "OnboardingActivity"),
        l("general.help_about", GENERAL, "مساعدة وحول", "HelpActivity"),
        l(
                "general.hide_titles_link",
                GENERAL,
                "إخفاء عناوين المهام في الودجت والإشعارات",
                "section:" + WIDGET),

        // ---- الربط والتكاملات الخارجية (15) ----
        // خمسة صفوف صفحات مستقلة في SyncActivity بعقد
        // integration_page؛ كل خيار قائم تحت صفحته.
        l(
                "integrations.drive_choose_file",
                INTEGRATIONS,
                "اختيار ملف موجود (الموصى به)",
                integrationTarget(PAGE_DRIVE)),
        l(
                "integrations.drive_create_file",
                INTEGRATIONS,
                "إنشاء ملف جديد في Drive",
                integrationTarget(PAGE_DRIVE)),
        l("integrations.sync_now", INTEGRATIONS, "مزامنة الآن", integrationTarget(PAGE_DRIVE)),
        l(
                "integrations.sync_force",
                INTEGRATIONS,
                "فرض الكتابة عند المزامنة اليدوية",
                integrationTarget(PAGE_DRIVE)),
        l("integrations.sync_unlink", INTEGRATIONS, "فك الربط", integrationTarget(PAGE_DRIVE)),
        l(
                "integrations.sync_identity",
                INTEGRATIONS,
                "هوية ملف المزامنة",
                integrationTarget(PAGE_DRIVE)),
        l("integrations.sync_log", INTEGRATIONS, "سجل المزامنة", integrationTarget(PAGE_DRIVE)),
        l(
                "integrations.auto_backup",
                INTEGRATIONS,
                "نسخ احتياطي تلقائي",
                integrationTarget(PAGE_DRIVE)),
        l(
                "integrations.manual_alternatives",
                INTEGRATIONS,
                "بدائل يدوية",
                integrationTarget(PAGE_DRIVE)),
        l(
                "integrations.google_tasks",
                INTEGRATIONS,
                "Google Tasks",
                integrationTarget(PAGE_GOOGLE)),
        l(
                "integrations.microsoft_todo",
                INTEGRATIONS,
                "Microsoft To Do",
                integrationTarget(PAGE_MICROSOFT)),
        // الدورية لكل مزوّد خارجي على صفحته (Google/Microsoft)
        l(
                "integrations.external_periodic",
                INTEGRATIONS,
                "مزامنة خارجية دورية",
                integrationTarget(PAGE_GOOGLE) + "|" + integrationTarget(PAGE_MICROSOFT)),
        l(
                "integrations.bridge_export",
                INTEGRATIONS,
                "تصدير الجسر العام (JSON/CSV/Markdown)",
                integrationTarget(PAGE_BRIDGE)),
        l(
                "integrations.bridge_import",
                INTEGRATIONS,
                "استيراد الجسر العام (JSON/CSV/Markdown)",
                integrationTarget(PAGE_BRIDGE)),
        l(
                "integrations.language_packs",
                INTEGRATIONS,
                "حزم اللغات",
                integrationTarget(PAGE_LANGUAGES)),
    };

    public static Section[] sections() {
        return SECTIONS.clone();
    }

    public static Entry[] entries() {
        return ENTRIES.clone();
    }

    /** قسم رئيسية بمعرّفه أو null (الحظر ليس قسم رئيسية). */
    public static Section section(String id) {
        if (id == null) return null;
        for (Section s : SECTIONS) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }

    /** هل يظهر المعرّف صفاً في الإعدادات الرئيسية؟ */
    public static boolean isHubSection(String id) {
        return section(id) != null;
    }

    /** معرّف معروف للجرد/الروابط العميقة (رئيسية أو حظر قديم). */
    public static boolean isKnownSection(String id) {
        return isHubSection(id) || BLOCKING.equals(id);
    }

    /**
     * هل للقسم صفحة فرعية في SettingsSectionActivity؟ الذكاء لا (يفتح إعدادات المزوّد مباشرة في
     * المساعد) والحظر لا (وجهته التركيز) — لا صفحات وسيطة/ميتة.
     */
    public static boolean hasSectionPage(String id) {
        return isHubSection(id) && !AI.equals(id);
    }

    /**
     * وجهة فتح قسم/رابط عميق: section:<id> لصفحة فرعية، أو TARGET_AI_SETTINGS للذكاء، أو
     * TARGET_FOCUS للحظر القديم، أو null لمعرّف مجهول.
     */
    public static String destinationForSection(String id) {
        if (AI.equals(id)) return TARGET_AI_SETTINGS;
        if (BLOCKING.equals(id)) return TARGET_FOCUS;
        if (hasSectionPage(id)) return "section:" + id;
        return null;
    }

    /** صفحات التكاملات الخمس بعقد integration_page. */
    public static String[] integrationPages() {
        return INTEGRATION_PAGES.clone();
    }

    /** هل القيمة صفحة تكامل صالحة في العقد؟ */
    public static boolean isIntegrationPage(String page) {
        if (page == null) return false;
        for (String known : INTEGRATION_PAGES) {
            if (known.equals(page)) return true;
        }
        return false;
    }

    /**
     * صفحات تكامل خيار جرد (واحدة عادة، واثنتان للدورية الخارجية) أو مصفوفة فارغة لخيار خارج
     * التكاملات.
     */
    public static String[] integrationPagesForEntry(String entryId) {
        if (entryId == null) return new String[0];
        for (Entry e : ENTRIES) {
            if (!e.id.equals(entryId) || e.target == null) continue;
            List<String> pages = new ArrayList<>();
            for (String part : e.target.split("\\|")) {
                String prefix = "SyncActivity:" + INTEGRATION_PAGE_EXTRA + "=";
                if (part.startsWith(prefix)) {
                    pages.add(part.substring(prefix.length()));
                }
            }
            return pages.toArray(new String[0]);
        }
        return new String[0];
    }

    /** إعدادات قسم واحد بترتيب الجرد. */
    public static List<Entry> entriesIn(String sectionId) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : ENTRIES) {
            if (e.sectionId.equals(sectionId)) out.add(e);
        }
        return out;
    }

    /** صفحات المظهر الداخلية السبع بترتيب قائمتها. */
    public static AppearanceGroup[] appearanceGroups() {
        return APPEARANCE_GROUPS.clone();
    }

    /** صفحة مظهر داخلية بمعرّفها أو null. */
    public static AppearanceGroup appearanceGroup(String id) {
        if (id == null) return null;
        for (AppearanceGroup g : APPEARANCE_GROUPS) {
            if (g.id.equals(id)) return g;
        }
        return null;
    }

    /** هل المعرّف صفحة مظهر داخلية صالحة؟ */
    public static boolean isAppearanceGroup(String id) {
        return appearanceGroup(id) != null;
    }

    /** عناصر صفحة مظهر داخلية واحدة بترتيب الجرد. */
    public static List<Entry> entriesInAppearanceGroup(String groupId) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : ENTRIES) {
            if (groupId != null && groupId.equals(e.groupId)) {
                out.add(e);
            }
        }
        return out;
    }

    /** صفحة المظهر الداخلية لعنصر بعينه أو null خارج المظهر. */
    public static String appearanceGroupOf(String entryId) {
        if (entryId == null) return null;
        for (Entry e : ENTRIES) {
            if (entryId.equals(e.id)) return e.groupId;
        }
        return null;
    }

    /** عدد عناصر كل صفحة مظهر داخلية (للتقرير والاختبار). */
    public static Map<String, Integer> countsByAppearanceGroup() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (AppearanceGroup g : APPEARANCE_GROUPS) {
            out.put(g.id, entriesInAppearanceGroup(g.id).size());
        }
        return out;
    }

    /**
     * هل أعلى صفحة المظهر الداخلية (أو قائمتها عند null) معاينة حية مثبتة؟ القائمة وكل الصفحات نعم
     * عدا الانتقالات بمعاينتها المتحركة داخل بطاقتها.
     */
    public static boolean appearanceGroupHasPinnedPreview(String groupId) {
        if (groupId == null) return true;
        AppearanceGroup g = appearanceGroup(groupId);
        return g != null && g.pinnedPreview;
    }

    /** كل المعرّفات الثابتة في الجرد. */
    public static Set<String> ids() {
        Set<String> out = new LinkedHashSet<>();
        for (Entry e : ENTRIES) out.add(e.id);
        return out;
    }

    /** عدد إعدادات كل قسم معروف (للتقرير والاختبار). */
    public static Map<String, Integer> countsBySection() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Section s : SECTIONS) out.put(s.id, 0);
        out.put(BLOCKING, 0);
        for (Entry e : ENTRIES) {
            Integer n = out.get(e.sectionId);
            out.put(e.sectionId, n == null ? 1 : n + 1);
        }
        return out;
    }

    /**
     * صفوف الرئيسية: قسم واحد لكل صف، وكلها تنقّل فقط. لا منزلقات ولا مفاتيح ولا خيارات تفصيلية في
     * الرئيسية بنيوياً — التحكمات كلها في صفحات الأقسام.
     */
    public static int[] hubRowKinds() {
        int[] kinds = new int[SECTIONS.length];
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = HUB_ROW_NAVIGATION;
        }
        return kinds;
    }

    /** هل تحمل الرئيسية أي تحكم تفصيلي؟ لا، بالبناء. */
    public static boolean hubHasSlidersOrControls() {
        for (int kind : hubRowKinds()) {
            if (kind != HUB_ROW_NAVIGATION) return true;
        }
        return false;
    }

    /** سهم فتح الصف: ينعكس مع الاتجاه (RTL يشير لليسار). */
    public static String chevron(boolean rtl) {
        return rtl ? "‹" : "›";
    }

    /** هل أعلى صفحة القسم معاينة حية ثابتة الموضع والحجم؟ */
    public static boolean hasPinnedPreview(String sectionId) {
        Section s = section(sectionId);
        return s != null && s.pinnedPreview;
    }

    /**
     * فحص سلامة الجرد: قائمة مشاكل فارغة تعني سليماً. يفشل عند تكرار معرّف، أو إعداد بقسم مجهول، أو
     * قسم رئيسية بلا إعدادات/وجهة، أو عودة الحظر للرئيسية، أو خيار ذكاء بوجهة خارج المساعد، أو خيار
     * حظر بوجهة خارج التركيز، أو خيار تكامل بلا صفحة عقد صالحة، أو رابط بلا وجهة، أو عنوان فارغ، أو
     * عنصر مظهر بلا صفحة داخلية صالحة أو صفحة داخلية خالية.
     */
    public static List<String> validate() {
        List<String> problems = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Entry e : ENTRIES) {
            if (e.id == null || e.id.isEmpty()) {
                problems.add("empty id");
            } else if (!seen.add(e.id)) {
                problems.add("duplicate id: " + e.id);
            }
            if (!isKnownSection(e.sectionId)) {
                problems.add("unknown section for " + e.id + ": " + e.sectionId);
            }
            if (APPEARANCE.equals(e.sectionId) && !isAppearanceGroup(e.groupId)) {
                problems.add("appearance entry without group: " + e.id);
            }
            if (!APPEARANCE.equals(e.sectionId) && e.groupId != null) {
                problems.add("group outside appearance: " + e.id);
            }
            if (AI.equals(e.sectionId)
                    && !TARGET_AI_SETTINGS.equals(e.target)
                    && !TARGET_ASSISTANT_QUICK.equals(e.target)) {
                problems.add("ai entry outside assistant: " + e.id);
            }
            if (BLOCKING.equals(e.sectionId)
                    && !TARGET_FOCUS.equals(e.target)
                    && !TARGET_FOCUS_BLOCK.equals(e.target)) {
                problems.add("blocking entry outside focus: " + e.id);
            }
            if (INTEGRATIONS.equals(e.sectionId)) {
                String[] pages = integrationPagesForEntry(e.id);
                if (pages.length == 0) {
                    problems.add("integration without page: " + e.id);
                }
                for (String page : pages) {
                    if (!isIntegrationPage(page)) {
                        problems.add("bad integration page: " + e.id + "=" + page);
                    }
                }
            }
            if (e.titleKeyAr == null || e.titleKeyAr.isEmpty()) {
                problems.add("empty title: " + e.id);
            }
            if (e.kind == KIND_LINK && (e.target == null || e.target.isEmpty())) {
                problems.add("link without target: " + e.id);
            }
            if (e.kind == KIND_LINK
                    && e.target != null
                    && e.target.startsWith("section:")
                    && !hasSectionPage(e.target.substring("section:".length()))) {
                problems.add("link to unknown section: " + e.id);
            }
        }
        for (Section s : SECTIONS) {
            if (entriesIn(s.id).isEmpty()) {
                problems.add("section without entries: " + s.id);
            }
            if (destinationForSection(s.id) == null) {
                problems.add("hub section without destination: " + s.id);
            }
        }
        for (AppearanceGroup g : APPEARANCE_GROUPS) {
            if (entriesInAppearanceGroup(g.id).isEmpty()) {
                problems.add("appearance group without entries: " + g.id);
            }
        }
        if (isHubSection(BLOCKING)) {
            problems.add("blocking back in hub");
        }
        if (entriesIn(BLOCKING).isEmpty()) {
            problems.add("blocking entries lost");
        }
        return problems;
    }
}
