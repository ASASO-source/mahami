import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SwipeNavLogic;
import io.github.asaso.mahami.TransitionLogic;

/**
 * اختبارات JVM لإصلاحي 0.6.21:
 *
 * <p>1) منطقة شريط تنقل نظام أندرويد أسفل التطبيق بلون شريط القائمة السفلية نفسه في الأقسام الأربعة
 * (وخطوات الإعداد الأولي وصف أزرار حوار كامل الشاشة)، في الثيمات الستة والوضعين ومهما كانت الخلفية
 * طبيعية/مخصصة، وأيقونات نظام بأعلى تباين فوق اللون الموحّد. بقية الشاشات (فرعيات/قفل/حظر/مشاركة)
 * لا تُرسم فوقها حشوة: خلفيتها ممتدة للحافة أصلاً فلا شريط منفصل.
 *
 * <p>2) انتقال الضغط على أزرار الأقسام الأربعة في الاتجاهات الاثني عشر كلها بنمط الإعدادات وسرعته،
 * إنشاءً جديداً أو كشف نسخة قائمة في المكدس (CLEAR_TOP) — وهو المسار الذي كان يفقد الحركة في
 * مهامي/المساعد لأنهما لا يعيدان setContentView عند العودة.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا تُرسم منطقة نظام حقيقية ولا يُقاس مظهر سامسونج؛ يُختبر
 * المنطق الخالص نفسه الذي يقود BaseActivity (لون المنطقة وارتفاعها وتباين الأيقونات وقرار الحركة
 * وتحويلاتها). الإثبات البصري على جهاز المستخدم بلقطة أسفل كل قسم.
 */
public class V0621BottomBarTapTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static final String[] MAINS = {
        "MainActivity", "FocusActivity",
        "AssistantActivity", "StatsActivity"
    };
    private static final String[] NO_BAR = {
        "SettingsActivity",
        "SyncActivity",
        "ClockCustomizeActivity",
        "OrganizeActivity",
        "CalendarActivity",
        "HelpActivity",
        "ProductivityActivity",
        "AppBlockActivity",
        "LockActivity",
        "BlockActivity",
        "ShareCaptureActivity",
        "ExternalSyncRedirectActivity",
        null,
        ""
    };

    public static void main(String[] args) {
        testBottomStripAcrossThemes();
        testBottomStripAcrossBackgrounds();
        testSystemIconContrast();
        testStripHeight();
        testTapAllTwelveDirections();
        testExistingInstanceReturn();
        testTranslations();
        System.out.println("V0621BottomBarTapTest: " + passed + " فحصاً ناجحاً");
    }

    /** كل ثيم ووضع: منطقة الأربع = سطح القائمة حرفياً. */
    private static void testBottomStripAcrossThemes() {
        for (int theme = 0; theme < BackgroundLogic.THEME_COUNT; theme++) {
            for (boolean dark : new boolean[] {true, false}) {
                BackgroundLogic.Palette palette = BackgroundLogic.palette(theme, dark);
                String where = "ثيم " + theme + " dark=" + dark;
                for (String main : MAINS) {
                    check(
                            BackgroundLogic.hasSurfaceBottomBar(main),
                            where + " شريط سطحي في " + main);
                    check(
                            BackgroundLogic.paintsBottomStrip(main),
                            where + " حشوة مرسومة في " + main);
                    check(
                            BackgroundLogic.bottomStripColor(main, palette) == palette.surface,
                            where + " منطقة أسفل " + main + " بلون سطح قائمتها لا خلفيتها");
                }
                check(
                        BackgroundLogic.bottomStripColor("OnboardingActivity", palette)
                                        == palette.surface
                                && BackgroundLogic.paintsBottomStrip("OnboardingActivity"),
                        where + " إعداد أولي بسطح شريط خطواته");
                check(
                        BackgroundLogic.dialogBottomStripColor(palette) == palette.surface,
                        where + " حوار كامل الشاشة بسطح صف أزراره");
                for (String screen : NO_BAR) {
                    check(
                            !BackgroundLogic.paintsBottomStrip(screen),
                            where + " لا حشوة فوق خلفية ممتدة: " + screen);
                    check(
                            BackgroundLogic.bottomStripColor(screen, palette) == palette.bg,
                            where + " مرجع أسفل " + screen + " خلفية الشاشة نفسها");
                }
            }
        }
        check(
                BackgroundLogic.bottomStripColor("MainActivity", null) == 0xFF000000,
                "لوحة غائبة آمنة");
    }

    /**
     * الخلفية لا تغيّر لون المنطقة أبداً: مشهد طبيعي كامل في التركيز أو صورة مخصصة أو بلا خلفية،
     * المنطقة سطح القائمة دائماً فلا بنيّ مشهد ولا أسود خلفية تحتها.
     */
    private static void testBottomStripAcrossBackgrounds() {
        for (int kind = 0; kind < BackgroundLogic.BG_COUNT; kind++) {
            for (boolean dark : new boolean[] {true, false}) {
                BackgroundLogic.Palette palette =
                        BackgroundLogic.palette(BackgroundLogic.THEME_DEFAULT, dark);
                // قوة الخلفية الفعلية لكل قسم بهذا النوع
                // (تركيز كاملة، غيره خفيفة/لا شيء) لا تدخل
                // حساب لون المنطقة أصلاً.
                for (String main : MAINS) {
                    check(
                            BackgroundLogic.bottomStripColor(main, palette) == palette.surface,
                            "خلفية " + kind + " dark=" + dark + " لا تلوّن أسفل " + main);
                }
            }
        }
    }

    /** أيقونات نظام بأعلى تباين، ومقروءة في كل ثيم ووضع. */
    private static void testSystemIconContrast() {
        for (int theme = 0; theme < BackgroundLogic.THEME_COUNT; theme++) {
            for (boolean dark : new boolean[] {true, false}) {
                BackgroundLogic.Palette palette = BackgroundLogic.palette(theme, dark);
                int[] stripColors = {palette.surface, palette.bg};
                for (int color : stripColors) {
                    boolean darkIcons = BackgroundLogic.darkSystemIconsFor(color);
                    double chosen =
                            BackgroundLogic.contrastRatio(
                                    darkIcons ? 0xFF000000 : 0xFFFFFFFF, color);
                    double other =
                            BackgroundLogic.contrastRatio(
                                    darkIcons ? 0xFFFFFFFF : 0xFF000000, color);
                    check(chosen >= other, "أيقونات أعلى تباين ثيم " + theme + " dark=" + dark);
                    check(
                            chosen >= 4.5,
                            "تباين أيقونات مقروء >=4.5 ثيم "
                                    + theme
                                    + " dark="
                                    + dark
                                    + ": "
                                    + chosen);
                }
                // سطح/خلفية الليلي داكنان فأيقونات فاتحة،
                // والنهاري فاتحان فأيقونات داكنة — بالحساب
                // لا بالافتراض، في كل الثيمات الستة.
                check(
                        BackgroundLogic.darkSystemIconsFor(palette.surface) == !dark,
                        "اتجاه أيقونات السطح ثيم " + theme + " dark=" + dark);
                check(
                        BackgroundLogic.darkSystemIconsFor(palette.bg) == !dark,
                        "اتجاه أيقونات الخلفية ثيم " + theme + " dark=" + dark);
            }
        }
        check(BackgroundLogic.darkSystemIconsFor(0xFFFFFFFF), "أبيض يحتاج أيقونات داكنة");
        check(!BackgroundLogic.darkSystemIconsFor(0xFF000000), "أسود يحتاج أيقونات فاتحة");
    }

    /** ارتفاع المنطقة: شريط نظام/قصّة + هامش يدوي فقط. */
    private static void testStripHeight() {
        float d3 = 3f;
        check(BackgroundLogic.systemNavStripHeightPx(168, 0, 0, d3) == 168, "أزرار سامسونج كاملة");
        check(
                BackgroundLogic.systemNavStripHeightPx(48, 0, 0, d3) == 48,
                "شريط إيماءات صغير كما هو");
        check(
                BackgroundLogic.systemNavStripHeightPx(168, 0, 8, d3) == 168 + 24,
                "هامش سفلي يدوي جزء من المنطقة الملوّنة");
        check(BackgroundLogic.systemNavStripHeightPx(60, 90, 0, d3) == 90, "قصّة سفلية أكبر تغلب");
        check(BackgroundLogic.systemNavStripHeightPx(-10, -5, -20, d3) == 0, "سالب يصبح صفراً");
        check(
                BackgroundLogic.systemNavStripHeightPx(0, 0, 500, d3) == 64 * 3,
                "هامش شاذ يُقيّد للحد");
        check(BackgroundLogic.systemNavStripHeightPx(168, 0, 8, 0f) == 168, "كثافة صفر لا تكسر");
    }

    /**
     * الاتجاهات الاثنا عشر × الأنماط الستة × السرعات الثلاث × RTL/LTR: قرار حركة، إشارة دخول، تحويل
     * غير هوية للأنماط المتحركة، مدة موجبة، ومؤشر من المصدر للهدف. «بلا حركة» وحده فوري بهوية
     * كاملة.
     */
    private static void testTapAllTwelveDirections() {
        int pairs = 0;
        for (int from = 0; from < SwipeNavLogic.SECTIONS.length; from++) {
            for (int to = 0; to < SwipeNavLogic.SECTIONS.length; to++) {
                String fromSection = SwipeNavLogic.SECTIONS[from];
                String toSection = SwipeNavLogic.SECTIONS[to];
                if (from == to) {
                    check(
                            !TransitionLogic.shouldAnimateSectionTap(fromSection, toSection),
                            "نفس القسم لا حركة " + fromSection);
                    continue;
                }
                pairs++;
                check(
                        TransitionLogic.shouldAnimateSectionTap(fromSection, toSection),
                        "ضغط " + fromSection + "->" + toSection + " يتحرك");
                for (boolean rtl : new boolean[] {true, false}) {
                    int sign = SwipeNavLogic.contentEnterSign(from, to, rtl);
                    check(sign != 0, "إشارة دخول غير صفرية");
                    check(
                            sign == -SwipeNavLogic.contentEnterSign(to, from, rtl),
                            "اتجاه معكوس إشارة معكوسة");
                    for (int style = 0; style < TransitionLogic.STYLE_COUNT; style++) {
                        TransitionLogic.Transform enter = TransitionLogic.enterFrom(style, sign);
                        if (style == TransitionLogic.STYLE_NONE) {
                            check(enter.isIdentity(), "بلا حركة هوية في كل اتجاه");
                        } else {
                            check(
                                    !enter.isIdentity(),
                                    "نمط "
                                            + style
                                            + " يتحرك "
                                            + fromSection
                                            + "->"
                                            + toSection
                                            + " rtl="
                                            + rtl);
                        }
                        if (style == TransitionLogic.STYLE_SLIDE
                                || style == TransitionLogic.STYLE_SLIDE_FADE
                                || style == TransitionLogic.STYLE_CUBE) {
                            check(
                                    Math.signum(enter.translationXDp) == sign,
                                    "إزاحة دخول نحو جهة القسم " + fromSection + "->" + toSection);
                        }
                        for (int speed = 0; speed < TransitionLogic.SPEED_COUNT; speed++) {
                            long duration = TransitionLogic.durationMs(style, speed, false);
                            check(
                                    style == TransitionLogic.STYLE_NONE
                                            ? duration == 0
                                            : duration > 0,
                                    "مدة نمط " + style + " سرعة " + speed);
                            check(
                                    TransitionLogic.indicatorDurationMs(style, speed, false)
                                            == duration,
                                    "مؤشر بسرعة المحتوى نفسها");
                        }
                    }
                }
                check(
                        SwipeNavLogic.indicatorBetween(from, to, 0f) == from,
                        "مؤشر يبدأ من المصدر " + fromSection);
                check(
                        SwipeNavLogic.indicatorBetween(from, to, 1f) == to,
                        "مؤشر ينتهي عند الهدف " + toSection);
            }
        }
        check(pairs == 12, "اثنا عشر اتجاهاً بين الأربع: " + pairs);
        check(
                !TransitionLogic.shouldAnimateSectionTap("tasks", "settings"),
                "وجهة غير رئيسية ليست ضغطة قسم");
        check(!TransitionLogic.shouldAnimateSectionTap(null, "focus"), "مصدر غائب لا حركة");
        check(!TransitionLogic.shouldAnimateSectionTap("focus", null), "وجهة غائبة لا حركة");
    }

    /**
     * جذر 0.6.21: وجهة قائمة في المكدس تُكشف بـ onResume دون setContentView فتُجدول حركتها هناك؛
     * أول ظهور لا يُضاعف، وطلب قديم/لوجهة أخرى/عودة بلا طلب لا يحرّك.
     */
    private static void testExistingInstanceReturn() {
        long now = 200000L;
        for (String section : SwipeNavLogic.SECTIONS) {
            check(
                    TransitionLogic.shouldAnimateExistingSectionReturn(
                            section, section, now - 300, now, true),
                    "نسخة قائمة من " + section + " تتحرك عند كشفها");
            check(
                    !TransitionLogic.shouldAnimateExistingSectionReturn(
                            section, section, now - 300, now, false),
                    "أول ظهور " + section + " عبر setContentView لا مضاعفة");
            check(
                    !TransitionLogic.shouldAnimateExistingSectionReturn(
                            section,
                            section,
                            now - SwipeNavLogic.PENDING_TRANSITION_MAX_MS - 1,
                            now,
                            true),
                    "طلب قديم لا يحرّك " + section);
            check(
                    !TransitionLogic.shouldAnimateExistingSectionReturn(
                            null, section, now - 300, now, true),
                    "عودة بلا طلب انتقال لا تحرّك " + section);
        }
        check(
                !TransitionLogic.shouldAnimateExistingSectionReturn(
                        "focus", "tasks", now - 300, now, true),
                "طلب لوجهة أخرى لا يسرق حركة مهامي");
        check(
                !TransitionLogic.shouldAnimateExistingSectionReturn(
                        "tasks", "focus", now + 1000, now, true),
                "طابع مستقبلي مرفوض");
    }

    /** قسم مساعدة 0.6.21 مترجم فعلاً في اللغات الخمس. */
    private static void testTranslations() {
        String[] keys = {"جديد 0.6.21: أسفل شاشة موحّد وانتقالات الأقسام الأربعة بالضغط"};
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            check(I18n.hasTranslation("ar", key), "مفتاح عربي قائم: " + key);
            for (String lang : langs) {
                String translated = I18n.translation(lang, key);
                check(
                        translated != null
                                && !translated.trim().isEmpty()
                                && !translated.equals(key),
                        "ترجمة " + lang + " لعنوان 0.6.21");
            }
        }
    }
}
