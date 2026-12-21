package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * منطق نقي للمسار البصري 6.6-beta: خلفيات إجرائية، ثيمات، تعتيم، وطرق عرض الشاشات. بلا أي اعتماد
 * على Android (الألوان أعداد ARGB خام) حتى يُختبر على JVM مثل DisplayLogic. الرسم نفسه في
 * ProceduralBackground، والحفظ في UiPrefs.
 */
public final class BackgroundLogic {
    private BackgroundLogic() {}

    // ---------- الخلفيات ----------
    public static final int BG_NONE = 0;
    public static final int BG_RAIN = 1;
    public static final int BG_FOREST = 2;
    public static final int BG_WAVES = 3;
    public static final int BG_AURORA = 4;
    public static final int BG_DESERT = 5;
    public static final int BG_GEO_DARK = 6;
    public static final int BG_GEO_LIGHT = 7;
    public static final int BG_CUSTOM = 8;
    // 0.6.52: عشر خلفيات طبيعية أساسية جديدة
    public static final int BG_MOUNTAIN_LAKE = 9;
    public static final int BG_WATERFALL = 10;
    public static final int BG_MEADOW = 11;
    public static final int BG_AUTUMN = 12;
    public static final int BG_SNOW = 13;
    public static final int BG_BAMBOO = 14;
    public static final int BG_BEACH_SUNSET = 15;
    public static final int BG_CANYON = 16;
    public static final int BG_LAVENDER = 17;
    public static final int BG_STARRY_PINES = 18;
    public static final int BG_COUNT = 19;

    /** أسماء عربية (مفاتيح ترجمة I18n) بترتيب الثوابت أعلاه. */
    public static final String[] BG_NAMES_AR = {
        "بدون خلفية",
        "مطر ناعم",
        "غابة ضبابية",
        "أمواج بحر",
        "شفق ليلي",
        "صحراء وجبال",
        "نمط هندسي داكن",
        "نمط هندسي فاتح",
        "صورة مخصصة",
        "بحيرة جبلية",
        "شلال",
        "مرج زهور",
        "غابة خريفية",
        "ثلج وصنوبر",
        "خيزران",
        "شاطئ الغروب",
        "وادٍ صخري",
        "حقل لافندر",
        "صنوبر ونجوم"
    };

    /** سقف حجم الصورة المخصصة: 8MB. */
    public static final long MAX_CUSTOM_BYTES = 8L * 1024 * 1024;

    /** أكبر بُعد لفكّ ترميز الصورة المخصصة (ذاكرة محدودة). */
    public static final int CUSTOM_MAX_DIM = 1600;

    public static int clampBackground(int kind) {
        return DisplayLogic.clampInt(kind, 0, BG_COUNT - 1, BG_NONE);
    }

    /** صورة مخصصة مختارة لكن ملفها محذوف/مفقود تعود «بدون خلفية». */
    public static int effectiveBackground(int kind, boolean hasCustomFile) {
        int k = clampBackground(kind);
        if (k == BG_CUSTOM && !hasCustomFile) return BG_NONE;
        return k;
    }

    public static boolean isCustomSizeAllowed(long bytes) {
        return bytes > 0 && bytes <= MAX_CUSTOM_BYTES;
    }

    /**
     * عامل تصغير فكّ الترميز (قوة 2) حتى لا يتجاوز أكبر بُعد CUSTOM_MAX_DIM: صورة 8000×6000 تُفكّ
     * 2000×1500 بعامل 4 ثم تُقصّ للشاشة، فلا تبلع الذاكرة. أبعاد فاسدة تعيد 1.
     */
    public static int customSampleSize(int width, int height) {
        if (width <= 0 || height <= 0) return 1;
        int sample = 1;
        int max = Math.max(width, height);
        while (max / (sample * 2) >= CUSTOM_MAX_DIM) sample *= 2;
        // خطوة أخيرة إن بقي البُعد فوق السقف بفارق يستحق التصغير
        if (max / sample > CUSTOM_MAX_DIM * 3 / 2) sample *= 2;
        return sample;
    }

    // ---------- الشاشات وقوة الخلفية ----------
    public static final int SCREEN_FOCUS = 0;
    public static final int SCREEN_TASKS = 1;
    public static final int SCREEN_ORGANIZE = 2;
    public static final int SCREEN_STATS = 3;
    public static final int SCREEN_ASSISTANT = 4;
    public static final int SCREEN_OTHER = 5;

    public static final int STRENGTH_NONE = 0;
    public static final int STRENGTH_LIGHT = 1;
    public static final int STRENGTH_FULL = 2;

    /** قناع تفعيل الخلفية لكل شاشة (بت لكل شاشة). */
    public static int screenBit(int screen) {
        if (screen < SCREEN_FOCUS || screen > SCREEN_ASSISTANT) return 0;
        return 1 << screen;
    }

    /** افتراضياً: تركيز/مهامي/تنظيم/إحصائيات مفعّلة، المساعد لا. */
    public static int defaultScreenMask() {
        return screenBit(SCREEN_FOCUS)
                | screenBit(SCREEN_TASKS)
                | screenBit(SCREEN_ORGANIZE)
                | screenBit(SCREEN_STATS);
    }

    public static boolean screenEnabled(int mask, int screen) {
        int bit = screenBit(screen);
        return bit != 0 && (mask & bit) != 0;
    }

    public static int withScreenEnabled(int mask, int screen, boolean on) {
        int bit = screenBit(screen);
        if (bit == 0) return mask;
        return on ? (mask | bit) : (mask & ~bit);
    }

    /**
     * قوة الخلفية لشاشة: التركيز كاملة، مهامي/تنظيم/إحصائيات/ المساعد طبقة خفيفة (تعتيم أقوى)،
     * وبقية الشاشات (إعدادات، قفل، مساعدة…) بلا خلفية حتى تبقى القراءة مضمونة.
     */
    public static int strengthFor(int screen, int kind, int mask, boolean hasCustomFile) {
        if (effectiveBackground(kind, hasCustomFile) == BG_NONE) {
            return STRENGTH_NONE;
        }
        if (!screenEnabled(mask, screen)) return STRENGTH_NONE;
        return screen == SCREEN_FOCUS ? STRENGTH_FULL : STRENGTH_LIGHT;
    }

    /** اسم شاشة النشاط -> ثابت شاشة (للحقن المركزي في BaseActivity). */
    public static int screenForActivity(String simpleName) {
        if (simpleName == null) return SCREEN_OTHER;
        if ("FocusActivity".equals(simpleName)) return SCREEN_FOCUS;
        if ("MainActivity".equals(simpleName)) return SCREEN_TASKS;
        if ("OrganizeActivity".equals(simpleName)) return SCREEN_ORGANIZE;
        if ("StatsActivity".equals(simpleName)) return SCREEN_STATS;
        if ("AssistantActivity".equals(simpleName)) return SCREEN_ASSISTANT;
        return SCREEN_OTHER;
    }

    // ---------- التعتيم (scrim) ----------
    public static final int SCRIM_DEFAULT_PCT = 42;
    public static final int SCRIM_MIN_PCT = 0;
    public static final int SCRIM_MAX_PCT = 90;

    public static int clampScrimPct(int pct) {
        return DisplayLogic.clampInt(pct, SCRIM_MIN_PCT, SCRIM_MAX_PCT, SCRIM_DEFAULT_PCT);
    }

    /**
     * شفافية طبقة التعتيم (0-255) فوق الخلفية بلون خلفية الثيم: الطبقة الخفيفة تُعتَّم أكثر (+28
     * نقطة، بسقف 92٪) حتى يبقى الخط العربي مقروءاً فوق أي مشهد، والكاملة كما اختار المستخدم. لا
     * blur: minSdk 26 وRenderEffect من API 31 فقط وبكلفة رسم وحواف شفافة؛ التعتيم + تصغير فكّ
     * الصورة المخصصة يكفيان.
     */
    public static int scrimAlpha(int pct, int strength) {
        if (strength == STRENGTH_NONE) return 255;
        int p = clampScrimPct(pct);
        if (strength == STRENGTH_LIGHT) p = Math.min(92, p + 28);
        return Math.round(p * 255f / 100f);
    }

    /**
     * حد أدنى للتعتيم حين تتعارض إضاءة المشهد مع الثيم: نمط فاتح في وضع ليلي (أو داكن/شفق في نهاري)
     * قد يبتلع الخط مهما كان منزلق المستخدم منخفضاً، فلا ينزل التعتيم عن حد يضمن التباين. المشاهد
     * المتكيفة مع الوضع بلا حد أدنى.
     */
    public static int minScrimPct(int kind, boolean dark) {
        if (kind == BG_GEO_LIGHT && dark) return 65;
        if (kind == BG_GEO_DARK && !dark) return 65;
        if (kind == BG_AURORA && !dark) return 60;
        return 0;
    }

    public static int scrimAlpha(int pct, int strength, int kind, boolean dark) {
        int effective = Math.max(clampScrimPct(pct), minScrimPct(kind, dark));
        return scrimAlpha(effective, strength);
    }

    // ---------- تعتيم ناعم إضافي (6.8-beta) ----------
    // طبقة ثانية اختيارية فوق التعتيم الأساسي مع ضبابية تقريبية
    // آمنة على API 26: المشهد يُرسم مصغّراً ثم يُكبَّر بترشيح
    // (ProceduralBackground) بدل RenderEffect (API 31+)، فتذوب
    // التفاصيل الحادة خلف النص دون كلفة رسم مستمرة.

    public static final int SOFT_DIM_DEFAULT_PCT = 0;
    public static final int SOFT_DIM_MIN_PCT = 0;
    public static final int SOFT_DIM_MAX_PCT = 60;

    public static int clampSoftDimPct(int pct) {
        return DisplayLogic.clampInt(pct, SOFT_DIM_MIN_PCT, SOFT_DIM_MAX_PCT, SOFT_DIM_DEFAULT_PCT);
    }

    /**
     * شفافية الطبقة الناعمة الإضافية (0-255): عند السقف 60٪ تصل نحو 153 فتبقى الخلفية حاضرة لكن
     * خافتة جداً، ولا تصل للعتامة الكاملة حتى لا تتحول لبديل عن «بدون خلفية».
     */
    public static int softDimAlpha(int pct) {
        return Math.round(clampSoftDimPct(pct) * 255f / 100f);
    }

    /**
     * عامل تصغير رسم المشهد للضبابية التقريبية: 1 بلا تعتيم ناعم (رسم حاد كما قبل)، ويكبر تدريجياً
     * حتى 16 عند السقف. التصغير ثم التكبير المرشّح يمحو التفاصيل الدقيقة فقط.
     */
    public static int softBlurSampleFactor(int pct) {
        int p = clampSoftDimPct(pct);
        if (p <= 0) return 1;
        return 4 + Math.round(p * 12f / SOFT_DIM_MAX_PCT);
    }

    /**
     * الشفافية الفعلية المركّبة للتعتيم الأساسي + الناعم فوق بعضهما (تركيب ألفا قياسي) — مرجع ضمان
     * القراءة والاختبار: لا تنقص أبداً عن أيٍّ منهما وحده.
     */
    public static int combinedScrimAlpha(
            int scrimPct, int strength, int kind, boolean dark, int softDimPct) {
        int base = scrimAlpha(scrimPct, strength, kind, dark);
        if (strength == STRENGTH_NONE) return 255;
        int soft = softDimAlpha(softDimPct);
        double a = base / 255.0;
        double b = soft / 255.0;
        return (int) Math.round((1.0 - (1.0 - a) * (1.0 - b)) * 255.0);
    }

    /** لون ARGB بشفافية جديدة (لون التعتيم من لون خلفية الثيم). */
    public static int withAlpha(int argb, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    // ---------- الثيمات ----------
    public static final int THEME_DEFAULT = 0;
    public static final int THEME_OLED = 1;
    public static final int THEME_EMERALD = 2;
    public static final int THEME_DESERT = 3;
    public static final int THEME_NIGHT_BLUE = 4;
    public static final int THEME_HIGH_CONTRAST = 5;
    public static final int THEME_SUNSET = 6;
    public static final int THEME_FOREST = 7;
    public static final int THEME_OCEAN = 8;
    public static final int THEME_ROSE = 9;
    public static final int THEME_VIOLET = 10;
    public static final int THEME_GOLD = 11;
    public static final int THEME_COFFEE = 12;
    public static final int THEME_LAVENDER = 13;
    public static final int THEME_MINT = 14;
    public static final int THEME_GRAPHITE = 15;
    public static final int THEME_COUNT = 16;

    public static final String[] THEME_NAMES_AR = {
        "الافتراضي", "داكن عميق OLED", "زمردي هادئ",
        "صحراوي دافئ", "أزرق ليلي", "تباين عالٍ",
        "غروب برتقالي", "غابة عميقة", "محيط فيروزي", "وردي ناعم", "بنفسجي ملكي", "ذهبي فاخر", "قهوة دافئة", "لافندر هادئ", "نعناعي منعش", "غرافيت رمادي"
    };

    public static int clampTheme(int theme) {
        return DisplayLogic.clampInt(theme, 0, THEME_COUNT - 1, THEME_DEFAULT);
    }

    /** لوحة ألوان كاملة لثيم في وضع ليلي/نهاري. */
    public static final class Palette {
        public final int bg, surface, surfaceAlt, ink, muted, border;
        public final int teal, indigo, red, amber, blue;
        public final int headerFrom, headerTo;

        Palette(
                int bg,
                int surface,
                int surfaceAlt,
                int ink,
                int muted,
                int border,
                int teal,
                int indigo,
                int red,
                int amber,
                int blue,
                int headerFrom,
                int headerTo) {
            this.bg = bg;
            this.surface = surface;
            this.surfaceAlt = surfaceAlt;
            this.ink = ink;
            this.muted = muted;
            this.border = border;
            this.teal = teal;
            this.indigo = indigo;
            this.red = red;
            this.amber = amber;
            this.blue = blue;
            this.headerFrom = headerFrom;
            this.headerTo = headerTo;
        }
    }

    /**
     * لوحة الثيم (أعيدت صياغتها بصرياً في 6.7-beta): داكن عميق ونهاري نظيف للافتراضي، OLED أسود
     * حقيقي في الليلي (واختياره يفعّل الليلي)، وزمردي/صحراوي/أزرق ليلي/تباين عالٍ بنسختين. مضبوطة
     * حسابياً: الحبر والباهت وألوان التمييز الخمسة (teal/indigo/red/amber/blue) كلها بتباين WCAG
     * ‏>= 4.5 على bg وsurface وsurfaceAlt معاً في كل ثيم ووضع، والنص الأبيض على طرفي تدرّج الترويسة
     * >= 4.5 أيضاً، والحدود أوضح من 6.6 (نحو 1.4-2.1 مقابل الخلفية بدل 1.15-1.8) دون أن تصبح خطوطاً
     * صارخة؛ التباين العالي وحده بحدود قصوى.
     */
    public static Palette palette(int theme, boolean dark) {
        switch (clampTheme(theme)) {
            case THEME_OLED:
                if (!dark) return palette(THEME_DEFAULT, false);
                return new Palette(
                        0xFF000000,
                        0xFF0D0D0D,
                        0xFF1A1A1A,
                        0xFFFFFFFF,
                        0xFFC4C4C4,
                        0xFF3A3A3A,
                        0xFF2DD4BF,
                        0xFFA5B4FC,
                        0xFFF87171,
                        0xFFFBBF24,
                        0xFF38BDF8,
                        0xFF065F5B,
                        0xFF312E81);
            case THEME_EMERALD:
                return dark
                        ? new Palette(
                                0xFF061712,
                                0xFF0C261C,
                                0xFF123326,
                                0xFFEAF7F0,
                                0xFFA9CBBB,
                                0xFF24503C,
                                0xFF34D399,
                                0xFF93C5FD,
                                0xFFFB8A8A,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF047857,
                                0xFF065F46)
                        : new Palette(
                                0xFFEFF8F2,
                                0xFFFFFFFF,
                                0xFFDFF0E6,
                                0xFF10241B,
                                0xFF3F5D4E,
                                0xFFB7D8C4,
                                0xFF047857,
                                0xFF155E75,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFF047857,
                                0xFF0F766E);
            case THEME_DESERT:
                return dark
                        ? new Palette(
                                0xFF1A120B,
                                0xFF281B11,
                                0xFF36261A,
                                0xFFFBF3E4,
                                0xFFE0C39F,
                                0xFF5A4028,
                                0xFFFBBF24,
                                0xFFFDBA74,
                                0xFFF87171,
                                0xFFF59E0B,
                                0xFF7DD3FC,
                                0xFFB45309,
                                0xFF9A3412)
                        : new Palette(
                                0xFFFAF1DE,
                                0xFFFFFDF7,
                                0xFFF3E4C6,
                                0xFF2E1F10,
                                0xFF654A2E,
                                0xFFDEC39A,
                                0xFF92400E,
                                0xFF9A3412,
                                0xFFB91C1C,
                                0xFF854D0E,
                                0xFF075985,
                                0xFFB45309,
                                0xFF9A3412);
            case THEME_NIGHT_BLUE:
                return dark
                        ? new Palette(
                                0xFF040B1C,
                                0xFF0A1930,
                                0xFF11264A,
                                0xFFEAF2FF,
                                0xFFB3C8E8,
                                0xFF24477A,
                                0xFF38BDF8,
                                0xFFA5B4FC,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF60A5FA,
                                0xFF075985,
                                0xFF3730A3)
                        : new Palette(
                                0xFFEEF4FF,
                                0xFFFFFFFF,
                                0xFFD9E7FA,
                                0xFF0B1B36,
                                0xFF3E5578,
                                0xFFAEC6E8,
                                0xFF0369A1,
                                0xFF3730A3,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF1D4ED8,
                                0xFF0369A1,
                                0xFF3730A3);
            case THEME_HIGH_CONTRAST:
                return dark
                        ? new Palette(
                                0xFF000000,
                                0xFF111111,
                                0xFF262626,
                                0xFFFFFFFF,
                                0xFFF2F2F2,
                                0xFFFFFFFF,
                                0xFF00FFCC,
                                0xFFFFFF00,
                                0xFFFF8080,
                                0xFFFFD60A,
                                0xFF4CC9F0,
                                0xFF000000,
                                0xFF333333)
                        : new Palette(
                                0xFFFFFFFF,
                                0xFFFFFFFF,
                                0xFFE8E8E8,
                                0xFF000000,
                                0xFF1F1F1F,
                                0xFF000000,
                                0xFF005F4D,
                                0xFF1E00A3,
                                0xFFB00020,
                                0xFF7A4D00,
                                0xFF003E8A,
                                0xFF000000,
                                0xFF222222);
            case THEME_SUNSET:
                return dark ? new Palette(
                                0xFF1A0F0A,
                                0xFF2A1810,
                                0xFF3A2118,
                                0xFFFFEDE0,
                                0xFFD8B49A,
                                0xFFA08D82,
                                0xFFFF8A3D,
                                0xFFFFC46B,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF9A3412,
                                0xFF7C2D12) : new Palette(
                                0xFFFFF7ED,
                                0xFFFFFFFF,
                                0xFFFFEDD5,
                                0xFF431407,
                                0xFF7C4A2D,
                                0xFF89643F,
                                0xFFBE400C,
                                0xFF9A3412,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFFC94C0A,
                                0xFF9A3412);
            case THEME_FOREST:
                return dark ? new Palette(
                                0xFF07130C,
                                0xFF0E2116,
                                0xFF16301F,
                                0xFFE7F5EA,
                                0xFFA9C7B2,
                                0xFF899A8E,
                                0xFF4ADE80,
                                0xFF789E85,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF14532D,
                                0xFF166534) : new Palette(
                                0xFFF0FDF4,
                                0xFFFFFFFF,
                                0xFFDCFCE7,
                                0xFF052E16,
                                0xFF3F6212,
                                0xFF407353,
                                0xFF157A3B,
                                0xFF166534,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFF12863D,
                                0xFF14532D);
            case THEME_OCEAN:
                return dark ? new Palette(
                                0xFF04141C,
                                0xFF0A2432,
                                0xFF10344A,
                                0xFFE0F2FE,
                                0xFF9CC4D8,
                                0xFF869DAB,
                                0xFF22D3EE,
                                0xFF38BDF8,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF60A5FA,
                                0xFF155E75,
                                0xFF0E7490) : new Palette(
                                0xFFECFEFF,
                                0xFFFFFFFF,
                                0xFFCFFAFE,
                                0xFF083344,
                                0xFF155E75,
                                0xFF34747C,
                                0xFF0E7490,
                                0xFF155E75,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF1D4ED8,
                                0xFF077D99,
                                0xFF155E75);
            case THEME_ROSE:
                return dark ? new Palette(
                                0xFF1C0A12,
                                0xFF2C1220,
                                0xFF3D1A2E,
                                0xFFFFE4EC,
                                0xFFD8A9BC,
                                0xFFA48995,
                                0xFFF472B6,
                                0xFFFB7185,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF9D174D,
                                0xFF831843) : new Palette(
                                0xFFFFF1F2,
                                0xFFFFFFFF,
                                0xFFFFE4E6,
                                0xFF4C0519,
                                0xFF881337,
                                0xFF89595E,
                                0xFFBE185D,
                                0xFF9D174D,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFFD72675,
                                0xFF9D174D);
            case THEME_VIOLET:
                return dark ? new Palette(
                                0xFF120A24,
                                0xFF1E1238,
                                0xFF2A1A4D,
                                0xFFEDE9FE,
                                0xFFB8A9D8,
                                0xFF9287B2,
                                0xFFA78BFA,
                                0xFF918BA8,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF5B21B6,
                                0xFF4C1D95) : new Palette(
                                0xFFF5F3FF,
                                0xFFFFFFFF,
                                0xFFEDE9FE,
                                0xFF2E1065,
                                0xFF5B21B6,
                                0xFF6A6289,
                                0xFF6D28D9,
                                0xFF5B21B6,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFF7C3AED,
                                0xFF5B21B6);
            case THEME_GOLD:
                return dark ? new Palette(
                                0xFF171204,
                                0xFF241B08,
                                0xFF33260E,
                                0xFFFFF8E1,
                                0xFFD8C49A,
                                0xFF9A8F7A,
                                0xFFFACC15,
                                0xFFFDE68A,
                                0xFFF87171,
                                0xFFF59E0B,
                                0xFF38BDF8,
                                0xFF854D0E,
                                0xFF713F12) : new Palette(
                                0xFFFFFBEB,
                                0xFFFFFFFF,
                                0xFFFEF3C7,
                                0xFF451A03,
                                0xFF78350F,
                                0xFF7E6A26,
                                0xFFAC4F09,
                                0xFF92400E,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFFAE5F05,
                                0xFF92400E);
            case THEME_COFFEE:
                return dark ? new Palette(
                                0xFF160E08,
                                0xFF241710,
                                0xFF332118,
                                0xFFF5E6DA,
                                0xFFC4A68E,
                                0xFF9B8E85,
                                0xFFD97706,
                                0xFFE7B98A,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF78350F,
                                0xFF451A03) : new Palette(
                                0xFFFAF5F0,
                                0xFFFFFFFF,
                                0xFFF3E8DD,
                                0xFF2B1608,
                                0xFF6B4226,
                                0xFF786550,
                                0xFF92400E,
                                0xFF78350F,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFFB45309,
                                0xFF78350F);
            case THEME_LAVENDER:
                return dark ? new Palette(
                                0xFF14101F,
                                0xFF201A33,
                                0xFF2D2447,
                                0xFFF0EBFF,
                                0xFFBDB2D8,
                                0xFF9791AC,
                                0xFFB7A6F5,
                                0xFFD0C2FF,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF5E4B9E,
                                0xFF43307A) : new Palette(
                                0xFFF7F5FF,
                                0xFFFFFFFF,
                                0xFFEDE9FE,
                                0xFF2A1A4D,
                                0xFF5E4B9E,
                                0xFF6C667F,
                                0xFF6D5BB5,
                                0xFF5E4B9E,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFF7565CC,
                                0xFF5E4B9E);
            case THEME_MINT:
                return dark ? new Palette(
                                0xFF06150F,
                                0xFF0C241A,
                                0xFF123527,
                                0xFFE0FFF2,
                                0xFF9AD8BC,
                                0xFF869F94,
                                0xFF34D399,
                                0xFF77A090,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF065F46,
                                0xFF047857) : new Palette(
                                0xFFECFDF5,
                                0xFFFFFFFF,
                                0xFFD1FAE5,
                                0xFF022C22,
                                0xFF065F46,
                                0xFF37745C,
                                0xFF047857,
                                0xFF065F46,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFF04845C,
                                0xFF065F46);
            case THEME_GRAPHITE:
                return dark ? new Palette(
                                0xFF101012,
                                0xFF1A1A1E,
                                0xFF26262C,
                                0xFFF4F4F5,
                                0xFFB5B5BE,
                                0xFF909094,
                                0xFFA1A1AA,
                                0xFF919192,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF3F3F46,
                                0xFF27272A) : new Palette(
                                0xFFFAFAFA,
                                0xFFFFFFFF,
                                0xFFF4F4F5,
                                0xFF18181B,
                                0xFF52525B,
                                0xFF6A6A6C,
                                0xFF3F3F46,
                                0xFF27272A,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFF52525B,
                                0xFF27272A);
            default:
                return dark
                        ? new Palette(
                                0xFF0A101D,
                                0xFF141E2E,
                                0xFF1D2A3F,
                                0xFFF4F7FC,
                                0xFFAEBDD1,
                                0xFF33465F,
                                0xFF2DD4BF,
                                0xFFA5B4FC,
                                0xFFF87171,
                                0xFFFBBF24,
                                0xFF38BDF8,
                                0xFF0F766E,
                                0xFF4338CA)
                        : new Palette(
                                0xFFF5F7FA,
                                0xFFFFFFFF,
                                0xFFEAF0F6,
                                0xFF101828,
                                0xFF52607A,
                                0xFFC9D4E3,
                                0xFF0F766E,
                                0xFF4338CA,
                                0xFFB91C1C,
                                0xFF92400E,
                                0xFF0369A1,
                                0xFF0F766E,
                                0xFF4338CA);
        }
    }

    // ---------- منطقة شريط تنقل النظام أسفل الشاشة (0.6.21) ----------
    // الشاشة edge-to-edge وشريط نظام أندرويد شفاف، فما يظهر
    // في منطقة أزرار النظام/الإيماءات أسفل الشاشة هو ما
    // يرسمه التطبيق هناك حرفياً. كان شريط القائمة السفلي
    // مرفوعاً فوق تلك المنطقة بهامش الحافة، فظهرت تحتَه
    // خلفية الشاشة (أسود في المساعد، مشهد طبيعي بني في
    // التركيز) بلون مختلف عن سطح القائمة فبدت شريطاً
    // منفصلاً مشوّهاً. القاعدة الآن: كل شاشة آخر عنصر سفلي
    // فيها شريط سطحي (القوائم الأربع، خطوات الإعداد الأولي،
    // صف أزرار حوار كامل الشاشة) يمتد لون سطحها نفسه عبر
    // منطقة شريط النظام كلها كامتداد واحد، وبقية الشاشات
    // (إعدادات/قفل/حظر/فرعيات) تمتد خلفيتها هي أصلاً حتى
    // الحافة فلا يُرسم فوقها لون غريب. لون نافذة النظام
    // وحده لا يكفي: أندرويد 15+ (targetSdk 36) يتجاهله مع
    // edge-to-edge المفروض، وبعض أجهزة سامسونج ترسم تعتيم
    // تباين خاصاً بها؛ الرسم الفعلي داخل الشاشة + إلغاء
    // فرض التباين هو ما يجعل المنطقة امتداداً واحداً فعلياً.

    /**
     * هل آخر عنصر سفلي في هذه الشاشة شريط بلون السطح؟ القوائم الأربع وشريط خطوات الإعداد الأولي
     * نعم؛ بقية الشاشات خلفيتها ممتدة للحافة أصلاً. اسم فارغ/غير معروف: لا (إغلاق آمن، لا لون سطح
     * يُفرض على مجهول).
     */
    public static boolean hasSurfaceBottomBar(String simpleClassName) {
        return SwipeNavLogic.showsBottomNav(simpleClassName)
                || "OnboardingActivity".equals(simpleClassName);
    }

    /**
     * لون منطقة شريط تنقل النظام أسفل شاشة: سطح القائمة إن كان آخرها شريطاً سطحياً، وإلا لون خلفية
     * الشاشة نفسه (مرجع أيقونات النظام ولون النافذة الاحتياطي).
     */
    public static int bottomStripColor(String simpleClassName, Palette palette) {
        if (palette == null) return 0xFF000000;
        return hasSurfaceBottomBar(simpleClassName) ? palette.surface : palette.bg;
    }

    /**
     * هل تُرسم حشوة بلون السطح في منطقة شريط النظام؟ فقط حيث الشريط السطحي مرفوع فوقها بهامش
     * الحافة؛ غيرها الخلفية/المشهد ممتد هناك أصلاً ورسم لون صلب فوقه يخلق الشريط المنفصل نفسه الذي
     * نصلحه.
     */
    public static boolean paintsBottomStrip(String simpleClassName) {
        return hasSurfaceBottomBar(simpleClassName);
    }

    /** لون منطقة أسفل حوار كامل الشاشة: سطح صف أزراره. */
    public static int dialogBottomStripColor(Palette palette) {
        return palette == null ? 0xFF000000 : palette.surface;
    }

    /**
     * هل أيقونات نظام داكنة فوق هذا اللون؟ يُختار الأعلى تبايناً فعلياً (أسود/أبيض) لا بحسب وضع
     * ليلي/نهاري مفترض، فيصحّ مع كل ثيم وخلفية مخصصة/طبيعية بعد توحيد المنطقة بلون معلوم واحد.
     */
    public static boolean darkSystemIconsFor(int argb) {
        return contrastRatio(0xFF000000, argb) > contrastRatio(0xFFFFFFFF, argb);
    }

    /**
     * ارتفاع منطقة شريط تنقل النظام الواجب تلوينها (px): الأكبر من شريط التنقل وقصّة الشاشة
     * السفلية، زائد الهامش السفلي اليدوي من إعدادات المظهر لأنه جزء من الفراغ تحت القائمة أيضاً.
     * لوحة المفاتيح ليست جزءاً: عند فتحها تغطي المنطقة بنفسها والقائمة تُخفى أو تُرفع فوقها، فلا
     * حشوة بارتفاع لوحة كاملة.
     */
    public static int systemNavStripHeightPx(
            int navBottomPx, int cutoutBottomPx, int extraBottomDp, float densityPxPerDp) {
        int base = Math.max(0, Math.max(navBottomPx, cutoutBottomPx));
        int extra =
                Math.round(
                        DisplayLogic.clampInt(extraBottomDp, 0, 64, 0)
                                * Math.max(0f, densityPxPerDp));
        return base + extra;
    }

    /** نص داكن فوق تعبئة ملوّنة فاتحة (أزرار/رقائق/فقاعة مستخدم). */
    public static final int ON_ACCENT_DARK = 0xFF06231F;

    /**
     * خلط لونين ARGB: pct نسبة اللون الثاني (0 = الأول حرفياً، 100 = الثاني حرفياً)، والشفافية
     * تُخلط كذلك. أساس صبغات الشارات/التصنيفات المشتقة من لوحة الثيم الحالي بدل ألوان ثابتة قد
     * تنافر ثيماً آخر، وتعتيم لون تمييز ليلي لطرف الترويسة حتى يبقى النص الأبيض فوقه مقروءاً.
     */
    public static int mix(int first, int second, int pct) {
        int p = Math.max(0, Math.min(100, pct));
        int a = channelMix((first >>> 24) & 0xFF, (second >>> 24) & 0xFF, p);
        int r = channelMix((first >> 16) & 0xFF, (second >> 16) & 0xFF, p);
        int g = channelMix((first >> 8) & 0xFF, (second >> 8) & 0xFF, p);
        int b = channelMix(first & 0xFF, second & 0xFF, p);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int channelMix(int first, int second, int pct) {
        return Math.round(first * (100 - pct) / 100f + second * pct / 100f);
    }

    /**
     * صبغة خفيفة من لون فوق سطح البطاقة (10٪ لون + 90٪ سطح): خلفية شارة/تصنيف يبقى لونها نفسه فوقها
     * بتباين >= 4.5 في كل الثيمات (محسوباً)، بخلاف صبغات ثابتة لكل تصنيف.
     */
    public static int tintOn(int color, int surface) {
        return mix(color, surface, 90);
    }

    /** إضاءة نسبية WCAG للون ARGB (0 أسود .. 1 أبيض). */
    public static double relativeLuminance(int argb) {
        return 0.2126 * channel((argb >> 16) & 0xFF)
                + 0.7152 * channel((argb >> 8) & 0xFF)
                + 0.0722 * channel(argb & 0xFF);
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    /** نسبة تباين WCAG بين لونين (1..21). */
    public static double contrastRatio(int a, int b) {
        double la = relativeLuminance(a);
        double lb = relativeLuminance(b);
        double hi = Math.max(la, lb);
        double lo = Math.min(la, lb);
        return (hi + 0.05) / (lo + 0.05);
    }

    // ---------- طرق عرض مهامي ----------
    public static final int TASKS_COMPACT = 0;
    public static final int TASKS_CARDS = 1;
    public static final int TASKS_GRID = 2;
    public static final int TASKS_GROUP_PROJECT = 3;
    public static final int TASKS_GROUP_PRIORITY = 4;
    public static final int TASKS_VIEW_COUNT = 5;

    public static final String[] TASKS_VIEW_NAMES_AR = {
        "قائمة مدمجة", "بطاقات تفصيلية", "شبكة مضغوطة", "مجمّع حسب المشروع", "مجمّع حسب الأولوية"
    };

    public static int clampTasksView(int v) {
        return DisplayLogic.clampInt(v, 0, TASKS_VIEW_COUNT - 1, TASKS_CARDS);
    }

    /**
     * أعمدة الشبكة المضغوطة: عمودان فقط إن اتسع العرض والخط، وإلا عمود واحد حتى لا تُسحق البطاقة
     * عند خط كبير/شاشة ضيقة.
     */
    public static int gridColumns(int widthDp, float fontScale) {
        float scale = DisplayLogic.clampFloat(fontScale, 0.8f, 2.0f, 1.0f);
        return widthDp >= 340 && scale <= 1.25f ? 2 : 1;
    }

    /**
     * تجميع مهام حسب المشروع (المفتاح اسم المشروع أو "" لبدون مشروع أخيراً) أو الأولوية (مفاتيح
     * "2"/"1"/"0" بهذا الترتيب). ترتيب المهام داخل المجموعة كما ورد (فرز القائمة الحالي).
     */
    public static Map<String, List<Task>> groupTasks(List<Task> tasks, boolean byProject) {
        Map<String, List<Task>> out = new LinkedHashMap<String, List<Task>>();
        if (tasks == null) return out;
        if (!byProject) {
            for (int p = 2; p >= 0; p--) {
                out.put(String.valueOf(p), new ArrayList<Task>());
            }
            for (Task t : tasks) {
                int p = Math.max(0, Math.min(2, t.priority));
                out.get(String.valueOf(p)).add(t);
            }
        } else {
            List<Task> noProject = new ArrayList<Task>();
            for (Task t : tasks) {
                String project = t.project == null ? "" : t.project.trim();
                if (project.isEmpty()) {
                    noProject.add(t);
                } else {
                    List<Task> list = out.get(project);
                    if (list == null) {
                        list = new ArrayList<Task>();
                        out.put(project, list);
                    }
                    list.add(t);
                }
            }
            if (!noProject.isEmpty()) out.put("", noProject);
        }
        // حذف المجموعات الفارغة مع بقاء الترتيب
        Map<String, List<Task>> filtered = new LinkedHashMap<String, List<Task>>();
        for (Map.Entry<String, List<Task>> e : out.entrySet()) {
            if (!e.getValue().isEmpty()) filtered.put(e.getKey(), e.getValue());
        }
        return filtered;
    }

    // ---------- طرق عرض تنظيم ----------
    public static final int ORG_KANBAN = 0;
    public static final int ORG_TIMELINE = 1;
    public static final int ORG_UNIFIED = 2;
    public static final int ORG_VIEW_COUNT = 3;

    public static final String[] ORG_VIEW_NAMES_AR = {"كانبان", "جدول زمني", "قائمة موحدة"};

    public static int clampOrgView(int v) {
        return DisplayLogic.clampInt(v, 0, ORG_VIEW_COUNT - 1, ORG_KANBAN);
    }

    /** كثافة بطاقات تنظيم: نفس قيم DisplayLogic.DENSITY_*. */
    public static int clampOrgDensity(int v) {
        return DisplayLogic.clampInt(v, 0, 2, DisplayLogic.DENSITY_MEDIUM);
    }

    // دلاء الجدول الزمني بترتيب العرض
    public static final int BUCKET_OVERDUE = 0;
    public static final int BUCKET_TODAY = 1;
    public static final int BUCKET_TOMORROW = 2;
    public static final int BUCKET_WEEK = 3;
    public static final int BUCKET_LATER = 4;
    public static final int BUCKET_NONE = 5;
    public static final int BUCKET_COUNT = 6;

    public static final String[] BUCKET_NAMES_AR = {
        "متأخرة", "اليوم", "غداً", "خلال أسبوع", "لاحقاً", "بلا تاريخ"
    };

    /**
     * دلو مهمة في الجدول الزمني بمقارنة نصية yyyy-MM-dd (صالحة زمنياً). المكتملة تذهب لدلو تاريخها
     * أيضاً لكن بلا «متأخرة».
     */
    public static int timelineBucket(
            String dueDate, boolean done, String today, String tomorrow, String weekEnd) {
        if (dueDate == null || dueDate.trim().isEmpty()) return BUCKET_NONE;
        String due = dueDate.trim();
        if (due.compareTo(today) < 0) {
            return done ? BUCKET_TODAY : BUCKET_OVERDUE;
        }
        if (due.equals(today)) return BUCKET_TODAY;
        if (due.equals(tomorrow)) return BUCKET_TOMORROW;
        if (due.compareTo(weekEnd) <= 0) return BUCKET_WEEK;
        return BUCKET_LATER;
    }

    /** مهام مرتبة للجدول الزمني/القائمة الموحدة: تاريخ، أولوية، عنوان. */
    public static List<Task> sortedForTimeline(List<Task> tasks) {
        List<Task> out = new ArrayList<Task>();
        if (tasks != null) {
            for (Task t : tasks) if (!t.deleted) out.add(t);
        }
        Collections.sort(
                out,
                new Comparator<Task>() {
                    @Override
                    public int compare(Task a, Task b) {
                        if (a.done != b.done) return a.done ? 1 : -1;
                        String da = a.dueDate == null ? "" : a.dueDate;
                        String db = b.dueDate == null ? "" : b.dueDate;
                        if (da.isEmpty() != db.isEmpty()) return da.isEmpty() ? 1 : -1;
                        int byDate = da.compareTo(db);
                        if (byDate != 0) return byDate;
                        if (a.priority != b.priority) {
                            return b.priority - a.priority;
                        }
                        String ta = a.title == null ? "" : a.title;
                        String tb = b.title == null ? "" : b.title;
                        return ta.compareTo(tb);
                    }
                });
        return out;
    }

    // ---------- طرق عرض الإحصائيات ----------
    public static final int STATS_SUMMARY = 0;
    public static final int STATS_CHART = 1;
    public static final int STATS_DETAILED = 2;
    public static final int STATS_VIEW_COUNT = 3;

    public static final String[] STATS_VIEW_NAMES_AR = {
        "بطاقات ملخصة", "رسم أسبوعي وشهري", "عرض تفصيلي"
    };

    public static int clampStatsView(int v) {
        return DisplayLogic.clampInt(v, 0, STATS_VIEW_COUNT - 1, STATS_DETAILED);
    }

    /** نسبة أيام بلغت هدف التركيز (0-100)، صفر عند لا بيانات/هدف. */
    public static int adherencePct(int[] minutesPerDay, int goalMinutes) {
        if (minutesPerDay == null || minutesPerDay.length == 0 || goalMinutes <= 0) return 0;
        int met = 0;
        for (int m : minutesPerDay) if (m >= goalMinutes) met++;
        return Math.round(met * 100f / minutesPerDay.length);
    }

    public static int averageMinutes(int[] minutesPerDay) {
        if (minutesPerDay == null || minutesPerDay.length == 0) return 0;
        long sum = 0;
        for (int m : minutesPerDay) sum += Math.max(0, m);
        return Math.round(sum / (float) minutesPerDay.length);
    }

    /** مؤشر أفضل يوم، أو -1 إن كلها صفر/فارغة. */
    public static int bestDayIndex(int[] minutesPerDay) {
        if (minutesPerDay == null) return -1;
        int best = -1;
        int bestVal = 0;
        for (int i = 0; i < minutesPerDay.length; i++) {
            if (minutesPerDay[i] > bestVal) {
                bestVal = minutesPerDay[i];
                best = i;
            }
        }
        return best;
    }

    /**
     * سلسلة أيام متتالية بلغت الهدف منتهية بآخر عنصر (اليوم). اليوم الحالي إن لم يبلغ بعد لا يكسر
     * السلسلة (ما زال جارياً): تُحسب من أمس عندها.
     */
    public static int goalStreak(int[] minutesPerDay, int goalMinutes) {
        if (minutesPerDay == null || minutesPerDay.length == 0 || goalMinutes <= 0) return 0;
        int i = minutesPerDay.length - 1;
        if (minutesPerDay[i] < goalMinutes) i--;
        int streak = 0;
        while (i >= 0 && minutesPerDay[i] >= goalMinutes) {
            streak++;
            i--;
        }
        return streak;
    }

    /** ارتفاع عمود رسم (0..1) نسبة لأكبر قيمة، بحد أدنى مرئي. */
    public static float barFraction(int value, int max) {
        if (value <= 0 || max <= 0) return 0f;
        return Math.max(0.04f, Math.min(1f, value / (float) max));
    }

    // ---------- طرق عرض المساعد ----------
    public static final int CHAT_BUBBLES = 0;
    public static final int CHAT_COMPACT = 1;
    public static final int CHAT_VIEW_COUNT = 2;

    public static final String[] CHAT_VIEW_NAMES_AR = {"فقاعات تقليدية", "عرض مضغوط"};

    public static int clampChatView(int v) {
        return DisplayLogic.clampInt(v, 0, CHAT_VIEW_COUNT - 1, CHAT_BUBBLES);
    }

    /** حجم خط محادثة مستقل كنسبة مئوية 85..130. */
    public static int clampChatFontPct(int pct) {
        return DisplayLogic.clampInt(pct, 85, 130, 100);
    }

    public static float chatFontScale(int pct) {
        return clampChatFontPct(pct) / 100f;
    }
}
