package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

/** تفضيلات 5.0: سمة لون، حجم خط، خطة صباحية/مراجعة مسائية، سجل أعطال. */
public final class UiPrefs {
    private static final String FILE = "ui_prefs_v5";

    private UiPrefs() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** 0 فيروزي، 1 بنفسجي، 2 برتقالي، 3 وردي، 4 أزرق. */
    /** لون خطوط التطبيق المخصص (ARGB)؛ صفر يعني لون الثيم. */
    public static int textColor(Context c) {
        return prefs(c).getInt("text_color", 0);
    }

    public static void setTextColor(Context c, int argb) {
        prefs(c).edit().putInt("text_color", argb).apply();
    }

    /** أقسام لون الخط: عناوين، نصوص/ردود، نصوص فرعية. */
    public static final int TEXT_SECTION_TITLE = 0;
    public static final int TEXT_SECTION_BODY = 1;
    public static final int TEXT_SECTION_META = 2;

    private static String textSectionKey(int section) {
        return section == 7
                ? "dot_inner_color"
                : section == 6
                        ? "dot_outer_color"
                        : section == 5
                                ? "shape_outline_color"
                : section == 4
                        ? "digits_outline_color"
                        : section == 3
                                ? "text_outline_color"
                : section == TEXT_SECTION_TITLE
                        ? "text_color_title"
                        : section == TEXT_SECTION_META ? "text_color_meta" : "text_color_body";
    }

    /** لون قسم خط (0=حسب الثيم؛ النصوص ترث اللون العام). */
    public static int textSectionColor(Context c, int section) {
        int value = prefs(c).getInt(textSectionKey(section), 0);
        if (value == 0 && section == TEXT_SECTION_BODY) return textColor(c);
        return value;
    }

    /** لون حدّ النص المحيط (0=تلقائي متباين). */
    public static int textOutlineColor(Context c) {
        return prefs(c).getInt("text_outline_color", 0);
    }

    /** لون حدّ الأرقام المحيط (0=تلقائي). */
    public static int digitsOutlineColor(Context c) {
        return prefs(c).getInt("digits_outline_color", 0);
    }

    public static int dotOuterColor(Context c) {
        return prefs(c).getInt("dot_outer_color", 0);
    }

    public static int dotInnerColor(Context c) {
        return prefs(c).getInt("dot_inner_color", 0);
    }

    /** لون حدّ أشكال الساعة الصغيرة (0=تلقائي). */
    public static int shapeOutlineColor(Context c) {
        return prefs(c).getInt("shape_outline_color", 0);
    }

    public static void setTextSectionColor(Context c, int section, int color) {
        prefs(c).edit().putInt(textSectionKey(section), color).apply();
        if (section == TEXT_SECTION_BODY) setTextColor(c, color);
    }

    /** عائلات خط مدمجة لكل قسم: كوفي، نظام، مزخرف، ثابت. */
    public static final String[] FONT_FAMILIES =
            {"kufi", "sans", "serif", "mono", "condensed", "light", "cursive", "rounded"};

    public static String fontFamily(Context c, int section) {
        String v = prefs(c).getString("font_family_" + section, "kufi");
        for (String f : FONT_FAMILIES) if (f.equals(v)) return v;
        return "kufi";
    }

    public static void setFontFamily(Context c, int section, String family) {
        prefs(c).edit().putString("font_family_" + section, family).apply();
    }

    /** ملف خط خارجي مستورد لقسم (اسم ملف داخل filesDir/fonts). */
    public static String fontFile(Context c, int section) {
        return prefs(c).getString("font_file_" + section, "");
    }

    /** خط خاص بلغة (مدمجة أو مضافة)؛ فارغ يعني خط القسم. */
    public static String langFontFamily(Context c, String code) {
        return prefs(c).getString("font_family_lang_" + code, "");
    }

    public static void setLangFontFamily(Context c, String code, String family) {
        prefs(c).edit().putString("font_family_lang_" + code, family == null ? "" : family).apply();
    }

    public static void setFontFile(Context c, int section, String name) {
        prefs(c).edit().putString("font_file_" + section, name == null ? "" : name).apply();
    }

    public static int accent(Context c) {
        return accent(c, AppPrefs.isDark(c));
    }

    public static void setAccent(Context c, int v) {
        setAccent(c, AppPrefs.isDark(c), v);
    }

    /**
     * 6.6-beta: لون التمييز يُحفظ لكل وضع ليلي/نهاري على حدة (accent_dark/accent_light)؛ قبل أول
     * حفظ لكل وضع يُورث من المفتاح القديم accent حتى لا يفقد المستخدم اختياره. المفتاح القديم يبقى
     * مرآة لقيمة الوضع الحالي توافقاً مع أي قارئ قديم.
     */
    public static int accent(Context c, boolean dark) {
        SharedPreferences p = prefs(c);
        String key = dark ? "accent_dark" : "accent_light";
        int v = p.contains(key) ? p.getInt(key, 0) : p.getInt("accent", 0);
        return Math.max(0, Math.min(7, v));
    }

    public static void setAccent(Context c, boolean dark, int v) {
        int clamped = Math.max(0, Math.min(7, v));
        prefs(c).edit()
                .putInt(dark ? "accent_dark" : "accent_light", clamped)
                .putInt("accent", clamped)
                .apply();
    }

    public static String[] accentNames() {
        return new String[] {"فيروزي", "بنفسجي", "برتقالي", "وردي", "أزرق", "أخضر", "ذهبي", "أحمر"};
    }

    /**
     * ألوان التمييز الثمانية. النهارية غُمّقت في 6.7-beta (برتقالي/ وردي/أزرق/أخضر/ذهبي/أحمر كانت
     * بتباين 2.6-4.3 على الأسطح الفاتحة) حتى تتجاوز كلها 4.5 على الأبيض وسطح البطاقة البديل ويتجاوز
     * الأبيض فوقها 4.5 كزر مملوء؛ الليلية ساطعة أصلاً بتباين > 4.9 على أسطح كل الثيمات الداكنة.
     */
    public static int accentColor(int accent, boolean dark) {
        switch (accent) {
            case 1:
                return dark ? 0xFFA78BFA : 0xFF6D28D9;
            case 2:
                return dark ? 0xFFFB923C : 0xFF9A3412;
            case 3:
                return dark ? 0xFFF472B6 : 0xFFBE185D;
            case 4:
                return dark ? 0xFF38BDF8 : 0xFF0369A1;
            case 5:
                return dark ? 0xFF4ADE80 : 0xFF166534;
            case 6:
                return dark ? 0xFFFACC15 : 0xFF854D0E;
            case 7:
                return dark ? 0xFFF87171 : 0xFFB91C1C;
            default:
                return dark ? 0xFF2DD4BF : 0xFF0F766E;
        }
    }

    /** مضاعف حجم خط الواجهة: 0.9 / 1.0 / 1.15. */
    public static float fontScale(Context c) {
        return prefs(c).getFloat("font_scale", 1.0f);
    }

    public static void setFontScale(Context c, float v) {
        prefs(c).edit().putFloat("font_scale", Math.max(0.8f, Math.min(1.3f, v))).apply();
    }

    // ---------- لغة الكلام (0.6.16) ----------
    // اختيار مستقل عن لغة الواجهة، محفوظ محلياً فقط:
    // «auto» يتبع لغة الواجهة (الافتراضي)، أو وسم منطقة
    // صريح من الست المدعومة. المحرك يجرب بدائل تلقائية
    // صامتة حول الوسم المطلوب قبل أي خطأ يراه المستخدم.

    /** اختيار تلقائي: لغة الكلام تتبع لغة الواجهة. */
    public static final String SPEECH_LANG_AUTO = "auto";

    /** وسوم لغة الكلام اليدوية بترتيب I18n.LANGUAGES نفسه. */
    public static final String[] SPEECH_LANG_TAGS = {
        "ar-SA", "en-US", "fr-FR", "es-ES", "tr-TR", "ur-PK"
    };

    /** الاختيار المحفوظ مطبّعاً: auto أو وسم من الستة. */
    public static String speechLanguage(Context c) {
        return normalizeSpeechLanguage(prefs(c).getString("speech_language", null));
    }

    public static void setSpeechLanguage(Context c, String choice) {
        prefs(c).edit().putString("speech_language", normalizeSpeechLanguage(choice)).apply();
    }

    /**
     * تطبيع اختيار لغة كلام (نقي، يُختبر على JVM): فارغ/ auto/system يرجع auto، ورمز لغة مدعومة بأي
     * منطقة أو حالة («EN_gb»/«ar») يرجع وسمه القانوني من الستة، وأي قيمة مجهولة ترجع auto بدل وسم
     * فاسد للمحرك.
     */
    public static String normalizeSpeechLanguage(String raw) {
        if (raw == null) return SPEECH_LANG_AUTO;
        String code = raw.trim().toLowerCase(java.util.Locale.US).replace('_', '-');
        if (code.isEmpty() || SPEECH_LANG_AUTO.equals(code) || "system".equals(code)) {
            return SPEECH_LANG_AUTO;
        }
        int dash = code.indexOf('-');
        String language = dash >= 0 ? code.substring(0, dash) : code;
        for (int i = 0; i < I18n.LANGUAGES.length; i++) {
            if (I18n.LANGUAGES[i].equals(language)) {
                return SPEECH_LANG_TAGS[i];
            }
        }
        return SPEECH_LANG_AUTO;
    }

    /**
     * وسم منطقة لغة واجهة؛ غير المدعومة ترجع العربية. للغة مضافة: رمز حزمتها إن وُجد (de مثلاً)
     * وإلا وسم لغة إكمالها، فلا يصمت الميكروفون على عربية غريبة.
     */
    public static String speechTagForUiLanguage(String uiLanguage) {
        if (LanguagePackLogic.isCustomMode(uiLanguage)) {
            LanguagePackLogic.Pack pack = I18n.customPack(uiLanguage);
            if (pack != null && pack.code != null && !pack.code.isEmpty()) {
                return pack.code;
            }
            if (pack != null) {
                return speechTagForUiLanguage(pack.fallback);
            }
            return SPEECH_LANG_TAGS[0];
        }
        String normalized = normalizeSpeechLanguage(uiLanguage);
        return SPEECH_LANG_AUTO.equals(normalized) ? SPEECH_LANG_TAGS[0] : normalized;
    }

    /** الوسم المطلوب فعلياً من المحرك: اليدوي إن اختير، وإلا وسم لغة الواجهة الحالية (التلقائي). */
    public static String resolveSpeechTag(String choice, String uiLanguage) {
        String normalized = normalizeSpeechLanguage(choice);
        return SPEECH_LANG_AUTO.equals(normalized)
                ? speechTagForUiLanguage(uiLanguage)
                : normalized;
    }

    public static boolean morningEnabled(Context c) {
        return prefs(c).getBoolean("morning_on", false);
    }

    public static void setMorningEnabled(Context c, boolean v) {
        prefs(c).edit().putBoolean("morning_on", v).apply();
    }

    public static int morningHour(Context c) {
        return prefs(c).getInt("morning_hour", 8);
    }

    public static int morningMinute(Context c) {
        return prefs(c).getInt("morning_min", 0);
    }

    public static void setMorningTime(Context c, int h, int m) {
        prefs(c).edit().putInt("morning_hour", h).putInt("morning_min", m).apply();
    }

    public static boolean eveningEnabled(Context c) {
        return prefs(c).getBoolean("evening_on", false);
    }

    public static void setEveningEnabled(Context c, boolean v) {
        prefs(c).edit().putBoolean("evening_on", v).apply();
    }

    public static int eveningHour(Context c) {
        return prefs(c).getInt("evening_hour", 21);
    }

    public static int eveningMinute(Context c) {
        return prefs(c).getInt("evening_min", 0);
    }

    public static void setEveningTime(Context c, int h, int m) {
        prefs(c).edit().putInt("evening_hour", h).putInt("evening_min", m).apply();
    }

    public static boolean crashLogEnabled(Context c) {
        return prefs(c).getBoolean("crash_log", false);
    }

    public static void setCrashLogEnabled(Context c, boolean v) {
        prefs(c).edit().putBoolean("crash_log", v).apply();
    }

    // ---------- 6.1-beta: المظهر والشاشة (محلي فقط، لا يُزامَن) ----------

    public static DisplayLogic.Settings display(Context c) {
        SharedPreferences p = prefs(c);
        DisplayLogic.Settings s = new DisplayLogic.Settings();
        s.fontScale = p.getFloat("font_scale", 1.0f);
        s.accent = accent(c, AppPrefs.isDark(c));
        s.density = p.getInt("disp_density", DisplayLogic.DENSITY_MEDIUM);
        s.cornerDp = p.getInt("disp_corner", 16);
        s.spacingPct = p.getInt("disp_spacing", 100);
        s.navLabels = p.getBoolean("disp_nav_labels", true);
        s.navSize = p.getInt("disp_nav_size", DisplayLogic.NAV_NORMAL);
        s.extraBottomDp = p.getInt("disp_extra_bottom", 0);
        s.extraTopDp = p.getInt("disp_extra_top", 0);
        s.fabVisible = p.getBoolean("disp_fab_visible", true);
        s.fabSizeDp = p.getInt("disp_fab_size", 52);
        s.fabSide = p.getInt("disp_fab_side", DisplayLogic.FAB_END);
        s.headerCompact = p.getBoolean("disp_header_compact", false);
        s.statusLine = p.getBoolean("disp_status_line", true);
        s.direction = p.getInt("disp_direction", DisplayLogic.DIR_AUTO);
        s.kanbanMode = p.getInt("disp_kanban_mode", DisplayLogic.KANBAN_HORIZONTAL);
        return DisplayLogic.clamp(s);
    }

    public static void saveDisplay(Context c, DisplayLogic.Settings raw) {
        DisplayLogic.Settings s = DisplayLogic.clamp(raw);
        prefs(c).edit()
                .putFloat("font_scale", s.fontScale)
                .putInt("accent", s.accent)
                .putInt(AppPrefs.isDark(c) ? "accent_dark" : "accent_light", s.accent)
                .putInt("disp_density", s.density)
                .putInt("disp_corner", s.cornerDp)
                .putInt("disp_spacing", s.spacingPct)
                .putBoolean("disp_nav_labels", s.navLabels)
                .putInt("disp_nav_size", s.navSize)
                .putInt("disp_extra_bottom", s.extraBottomDp)
                .putInt("disp_extra_top", s.extraTopDp)
                .putBoolean("disp_fab_visible", s.fabVisible)
                .putInt("disp_fab_size", s.fabSizeDp)
                .putInt("disp_fab_side", s.fabSide)
                .putBoolean("disp_header_compact", s.headerCompact)
                .putBoolean("disp_status_line", s.statusLine)
                .putInt("disp_direction", s.direction)
                .putInt("disp_kanban_mode", s.kanbanMode)
                .apply();
    }

    /**
     * وضع آمن: كل إعدادات المظهر لقيم افتراضية مضمونة، ومعها 6.6-beta الخلفية والثيم ولون التمييز
     * (للوضعين) للافتراضي فوراً. لا يمسّ أي بيانات؛ الصورة المخصصة تبقى ملفاً محفوظاً لكن غير
     * معروضة حتى يختارها المستخدم مجدداً.
     */
    public static void resetDisplay(Context c) {
        DisplayLogic.Settings s = DisplayLogic.defaults();
        s.accent = 0;
        saveDisplay(c, s);
        resetVisual(c, true);
        // الوضع الآمن يعيد الانتقالات أيضاً لافتراضيها
        // الهادئ (انزلاق مع تلاشٍ متوسط) ضمن المظهر.
        setTransitionStyle(c, TransitionLogic.STYLE_DEFAULT);
        setTransitionSpeed(c, TransitionLogic.SPEED_DEFAULT);
    }

    /**
     * إصلاح العرض بضغطة: إعدادات محافظة تحل أغلب أخطاء العرض، ومعها الخلفية والثيم للافتراضي فوراً
     * (يبقى لون التمييز واتجاه الواجهة كما اختارهما المستخدم).
     */
    public static void fixDisplay(Context c) {
        DisplayLogic.Settings s = DisplayLogic.fixDisplay();
        s.accent = accent(c);
        s.direction = display(c).direction;
        saveDisplay(c, s);
        resetVisual(c, false);
    }

    // ---------- 6.6-beta: خلفيات/ثيمات/طرق عرض (محلي فقط) ----------

    public static int backgroundKind(Context c) {
        return BackgroundLogic.effectiveBackground(
                prefs(c).getInt("bg_kind", BackgroundLogic.BG_NONE), hasCustomBackground(c));
    }

    /** القيمة الخام المحفوظة (قد تكون صورة مخصصة حُذف ملفها). */
    public static int backgroundKindRaw(Context c) {
        return BackgroundLogic.clampBackground(prefs(c).getInt("bg_kind", BackgroundLogic.BG_NONE));
    }

    public static void setBackgroundKind(Context c, int kind) {
        prefs(c).edit().putInt("bg_kind", BackgroundLogic.clampBackground(kind)).apply();
    }

    public static int scrimPct(Context c) {
        return BackgroundLogic.clampScrimPct(
                prefs(c).getInt("bg_scrim_pct", BackgroundLogic.SCRIM_DEFAULT_PCT));
    }

    public static void setScrimPct(Context c, int pct) {
        prefs(c).edit().putInt("bg_scrim_pct", BackgroundLogic.clampScrimPct(pct)).apply();
    }

    public static int backgroundScreenMask(Context c) {
        return prefs(c).getInt("bg_screen_mask", BackgroundLogic.defaultScreenMask());
    }

    public static boolean backgroundOnScreen(Context c, int screen) {
        return BackgroundLogic.screenEnabled(backgroundScreenMask(c), screen);
    }

    public static void setBackgroundOnScreen(Context c, int screen, boolean on) {
        prefs(c).edit()
                .putInt(
                        "bg_screen_mask",
                        BackgroundLogic.withScreenEnabled(backgroundScreenMask(c), screen, on))
                .apply();
    }

    /** قوة خلفية شاشة بعينها حسب الاختيار والمفاتيح والملف. */
    public static int backgroundStrength(Context c, int screen) {
        return BackgroundLogic.strengthFor(
                screen,
                prefs(c).getInt("bg_kind", BackgroundLogic.BG_NONE),
                backgroundScreenMask(c),
                hasCustomBackground(c));
    }

    /** الثيم يُحفظ لكل وضع ليلي/نهاري على حدة مثل لون التمييز. */
    public static int theme(Context c, boolean dark) {
        return BackgroundLogic.clampTheme(
                prefs(c).getInt(
                                dark ? "theme_dark" : "theme_light",
                                BackgroundLogic.THEME_DEFAULT));
    }

    public static int theme(Context c) {
        return theme(c, AppPrefs.isDark(c));
    }

    public static void setTheme(Context c, boolean dark, int theme) {
        prefs(c).edit()
                .putInt(dark ? "theme_dark" : "theme_light", BackgroundLogic.clampTheme(theme))
                .apply();
    }

    /** إعادة الخلفية والثيم للافتراضي؛ safe يعيد التمييز أيضاً. */
    public static void resetVisual(Context c, boolean safe) {
        SharedPreferences.Editor e =
                prefs(c).edit()
                        .putInt("bg_kind", BackgroundLogic.BG_NONE)
                        .putInt("bg_scrim_pct", BackgroundLogic.SCRIM_DEFAULT_PCT)
                        .putInt("bg_screen_mask", BackgroundLogic.defaultScreenMask())
                        .putInt("theme_dark", BackgroundLogic.THEME_DEFAULT)
                        .putInt("theme_light", BackgroundLogic.THEME_DEFAULT);
        if (safe) {
            e.putInt("accent", 0).putInt("accent_dark", 0).putInt("accent_light", 0);
        }
        e.apply();
    }

    // طرق عرض محفوظة محلياً لكل شاشة
    public static int tasksView(Context c) {
        return BackgroundLogic.clampTasksView(
                prefs(c).getInt("view_tasks", BackgroundLogic.TASKS_CARDS));
    }

    public static void setTasksView(Context c, int v) {
        prefs(c).edit().putInt("view_tasks", BackgroundLogic.clampTasksView(v)).apply();
    }

    public static int organizeView(Context c) {
        return BackgroundLogic.clampOrgView(
                prefs(c).getInt("view_organize", BackgroundLogic.ORG_KANBAN));
    }

    public static void setOrganizeView(Context c, int v) {
        prefs(c).edit().putInt("view_organize", BackgroundLogic.clampOrgView(v)).apply();
    }

    public static int organizeDensity(Context c) {
        return BackgroundLogic.clampOrgDensity(
                prefs(c).getInt("view_organize_density", DisplayLogic.DENSITY_MEDIUM));
    }

    public static void setOrganizeDensity(Context c, int v) {
        prefs(c).edit().putInt("view_organize_density", BackgroundLogic.clampOrgDensity(v)).apply();
    }

    public static int statsView(Context c) {
        return BackgroundLogic.clampStatsView(
                prefs(c).getInt("view_stats", BackgroundLogic.STATS_DETAILED));
    }

    public static void setStatsView(Context c, int v) {
        prefs(c).edit().putInt("view_stats", BackgroundLogic.clampStatsView(v)).apply();
    }

    public static int chatView(Context c) {
        return BackgroundLogic.clampChatView(
                prefs(c).getInt("view_chat", BackgroundLogic.CHAT_BUBBLES));
    }

    public static void setChatView(Context c, int v) {
        prefs(c).edit().putInt("view_chat", BackgroundLogic.clampChatView(v)).apply();
    }

    /** حجم خط المحادثة المستقل (نسبة مئوية). */
    public static int chatFontPct(Context c) {
        return BackgroundLogic.clampChatFontPct(prefs(c).getInt("chat_font_pct", 100));
    }

    public static void setChatFontPct(Context c, int pct) {
        prefs(c).edit().putInt("chat_font_pct", BackgroundLogic.clampChatFontPct(pct)).apply();
    }

    public static float chatFontScale(Context c) {
        return BackgroundLogic.chatFontScale(chatFontPct(c));
    }

    // ---------- انتقالات الشاشات (0.6.20، محلي فقط) ----------
    // نمط وسرعة محفوظان على الجهاز وحدهما ولا يُزامَنان:
    // انزلاق/تلاشٍ/تكبير خفيف/انزلاق مع تلاشٍ/بلا حركة/
    // مكعب ثلاثي الأبعاد، بسرعة سريعة/متوسطة/بطيئة.
    // الافتراضي انزلاق مع تلاشٍ متوسط كما كان قبل الخيار،
    // وتقليل حركة النظام يلغيهما لحظياً في TransitionLogic
    // دون مسّ القيم المحفوظة.

    public static int transitionStyle(Context c) {
        return TransitionLogic.clampStyle(
                prefs(c).getInt("transition_style", TransitionLogic.STYLE_DEFAULT));
    }

    public static void setTransitionStyle(Context c, int style) {
        prefs(c).edit().putInt("transition_style", TransitionLogic.clampStyle(style)).apply();
    }

    public static int transitionSpeed(Context c) {
        return TransitionLogic.clampSpeed(
                prefs(c).getInt("transition_speed", TransitionLogic.SPEED_DEFAULT));
    }

    public static void setTransitionSpeed(Context c, int speed) {
        prefs(c).edit().putInt("transition_speed", TransitionLogic.clampSpeed(speed)).apply();
    }

    // الصورة المخصصة: ملف خاص بالتطبيق فقط، بلا صلاحيات تخزين
    public static File customBackgroundFile(Context c) {
        return new File(new File(c.getFilesDir(), "backgrounds"), "custom_background.img");
    }

    public static boolean hasCustomBackground(Context c) {
        File f = customBackgroundFile(c);
        return f.isFile() && f.length() > 0;
    }

    /** حذف الصورة المخصصة؛ إن كانت معروضة تعود الخلفية لـ«بدون». */
    public static boolean deleteCustomBackground(Context c) {
        File f = customBackgroundFile(c);
        boolean deleted = !f.exists() || f.delete();
        ProceduralBackground.invalidateCustomCache();
        if (backgroundKindRaw(c) == BackgroundLogic.BG_CUSTOM) {
            setBackgroundKind(c, BackgroundLogic.BG_NONE);
        }
        return deleted;
    }
}
