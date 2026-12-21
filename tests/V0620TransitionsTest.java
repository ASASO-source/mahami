import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SwipeNavLogic;
import io.github.asaso.mahami.TransitionLogic;

/**
 * اختبارات JVM لانتقالات الشاشات 0.6.20: ستة أنماط (انزلاق/تلاشٍ/تكبير خفيف/انزلاق مع تلاشٍ/بلا
 * حركة/ مكعب ثلاثي الأبعاد) وثلاث سرعات، معاينة بنفس مواصفة الدخول، تطبيق على الأقسام الأربعة نقراً
 * وسحباً وعلى الفرعيات فتحاً ورجوعاً والحوارات، احترام تقليل حركة النظام، واتجاه RTL/LTR، وترجمات
 * اللغات الست.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا يُرسم View حقيقي ولا تُقاس سلاسة إطارات؛ يُختبر المنطق
 * الخالص نفسه الذي يقود BaseActivity (التحويلات والمدد والاتجاهات والاستثناءات). المكعب دوران
 * rotationY حقيقي بمنظور في BaseActivity، لكن وجهاً واحداً في كل مرة لأن كل شاشة نشاط مستقل؛ نعومته
 * الفعلية يثبتها جهاز المستخدم.
 */
public class V0620TransitionsTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkNear(float actual, float expected, String name) {
        check(Math.abs(actual - expected) < 0.001f, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testClampAndDefaults();
        testSpeedsAndDurations();
        testReducedMotionAndNone();
        testEnterTransforms();
        testExitAndDragTransforms();
        testDialogTransforms();
        testDirectionRtlLtr();
        testScreenEligibility();
        testPendingValidity();
        testTranslations();
        System.out.println("V0620TransitionsTest: " + passed + " فحصاً ناجحاً");
    }

    /** افتراضي يحفظ سلوك ما قبل الخيار، وقيم فاسدة آمنة. */
    private static void testClampAndDefaults() {
        check(
                TransitionLogic.STYLE_DEFAULT == TransitionLogic.STYLE_SLIDE_FADE,
                "الافتراضي انزلاق مع تلاشٍ كما قبل");
        check(
                TransitionLogic.SPEED_DEFAULT == TransitionLogic.SPEED_MEDIUM,
                "السرعة الافتراضية متوسطة");
        check(TransitionLogic.STYLE_COUNT == 6, "ستة أنماط");
        check(TransitionLogic.SPEED_COUNT == 3, "ثلاث سرعات");
        check(TransitionLogic.STYLE_LABEL_KEYS.length == 6, "ست تسميات أنماط");
        check(TransitionLogic.SPEED_LABEL_KEYS.length == 3, "ثلاث تسميات سرعات");
        for (int style = 0; style < TransitionLogic.STYLE_COUNT; style++) {
            check(TransitionLogic.clampStyle(style) == style, "نمط صالح يبقى " + style);
        }
        check(
                TransitionLogic.clampStyle(-1) == TransitionLogic.STYLE_DEFAULT,
                "نمط سالب للافتراضي");
        check(
                TransitionLogic.clampStyle(99) == TransitionLogic.STYLE_DEFAULT,
                "نمط مجهول للافتراضي");
        check(
                TransitionLogic.clampSpeed(-5) == TransitionLogic.SPEED_MEDIUM,
                "سرعة سالبة للمتوسطة");
        check(
                TransitionLogic.clampSpeed(42) == TransitionLogic.SPEED_MEDIUM,
                "سرعة مجهولة للمتوسطة");
    }

    /** سرعات مرتبة، وخروج/حوار/مؤشر متسقة مع الدخول. */
    private static void testSpeedsAndDurations() {
        int style = TransitionLogic.STYLE_SLIDE_FADE;
        long fast = TransitionLogic.durationMs(style, TransitionLogic.SPEED_FAST, false);
        long medium = TransitionLogic.durationMs(style, TransitionLogic.SPEED_MEDIUM, false);
        long slow = TransitionLogic.durationMs(style, TransitionLogic.SPEED_SLOW, false);
        check(
                fast > 0 && fast < medium && medium < slow,
                "سريعة < متوسطة < بطيئة: " + fast + "/" + medium + "/" + slow);
        check(medium >= 200 && medium <= 320, "متوسطة قريبة من إيقاع ما قبل الخيار: " + medium);
        for (int s = 0; s < TransitionLogic.STYLE_COUNT; s++) {
            if (s == TransitionLogic.STYLE_NONE) continue;
            check(
                    TransitionLogic.durationMs(s, TransitionLogic.SPEED_MEDIUM, false) == medium,
                    "مدة موحدة لكل نمط متحرك " + s);
        }
        for (int speed = 0; speed < TransitionLogic.SPEED_COUNT; speed++) {
            long enter = TransitionLogic.durationMs(style, speed, false);
            long exit = TransitionLogic.exitDurationMs(style, speed, false);
            long dialog = TransitionLogic.dialogDurationMs(style, speed, false);
            check(exit > 0 && exit < enter, "خروج سحب أقصر من دخول " + speed);
            check(dialog > 0 && dialog < enter, "حوار أقصر من شاشة " + speed);
            check(
                    TransitionLogic.indicatorDurationMs(style, speed, false) == enter,
                    "مؤشر الشريط بسرعة المحتوى نفسها " + speed);
        }
    }

    /** بلا حركة وتقليل النظام يلغيان كل نمط ومدة وتحويل. */
    private static void testReducedMotionAndNone() {
        for (int style = 0; style < TransitionLogic.STYLE_COUNT; style++) {
            check(
                    TransitionLogic.effectiveStyle(style, true) == TransitionLogic.STYLE_NONE,
                    "تقليل النظام يلغي النمط " + style);
            check(
                    TransitionLogic.durationMs(style, TransitionLogic.SPEED_SLOW, true) == 0,
                    "مدة صفر عند التقليل " + style);
            check(
                    TransitionLogic.exitDurationMs(style, TransitionLogic.SPEED_SLOW, true) == 0,
                    "خروج صفر عند التقليل " + style);
            check(
                    TransitionLogic.dialogDurationMs(style, TransitionLogic.SPEED_SLOW, true) == 0,
                    "حوار صفر عند التقليل " + style);
            check(
                    TransitionLogic.indicatorDurationMs(style, TransitionLogic.SPEED_SLOW, true)
                            == 0,
                    "مؤشر صفر عند التقليل " + style);
        }
        check(
                TransitionLogic.effectiveStyle(TransitionLogic.STYLE_NONE, false)
                        == TransitionLogic.STYLE_NONE,
                "بلا حركة يبقى بلا حركة");
        check(
                TransitionLogic.durationMs(
                                TransitionLogic.STYLE_NONE, TransitionLogic.SPEED_FAST, false)
                        == 0,
                "بلا حركة مدته صفر");
        check(!TransitionLogic.animates(TransitionLogic.STYLE_NONE), "بلا حركة لا يتحرك");
        // تحويلات النمط الفعلي الصامت هوية كاملة دائماً.
        check(
                TransitionLogic.enterFrom(TransitionLogic.STYLE_NONE, 1).isIdentity(),
                "دخول صامت هوية");
        check(
                TransitionLogic.exitTo(TransitionLogic.STYLE_NONE, -1).isIdentity(),
                "خروج صامت هوية");
        check(
                TransitionLogic.dragTransform(TransitionLogic.STYLE_NONE, 1f, 56f).isIdentity(),
                "سحب صامت لا يحرّك المحتوى");
        check(
                TransitionLogic.dialogEnterFrom(TransitionLogic.STYLE_NONE, true).isIdentity(),
                "حوار صامت هوية");
    }

    /** مواصفة دخول كل نمط: إزاحة/شفافية/مقياس/دوران. */
    private static void testEnterTransforms() {
        TransitionLogic.Transform slide = TransitionLogic.enterFrom(TransitionLogic.STYLE_SLIDE, 1);
        check(
                slide.translationXDp > 0
                        && slide.alpha == 1f
                        && slide.scale == 1f
                        && slide.rotationYDeg == 0f,
                "انزلاق خالص من اليمين بلا تلاشٍ");
        check(
                TransitionLogic.enterFrom(TransitionLogic.STYLE_SLIDE, -1).translationXDp
                        == -slide.translationXDp,
                "انزلاق معكوس متماثل");

        TransitionLogic.Transform fade = TransitionLogic.enterFrom(TransitionLogic.STYLE_FADE, 1);
        check(
                fade.translationXDp == 0f && fade.alpha == 0f && fade.scale == 1f,
                "تلاشٍ خالص بلا إزاحة");

        TransitionLogic.Transform scale =
                TransitionLogic.enterFrom(TransitionLogic.STYLE_SCALE, -1);
        check(
                scale.scale > 0.85f
                        && scale.scale < 1f
                        && scale.alpha > 0f
                        && scale.alpha < 1f
                        && scale.translationXDp == 0f,
                "تكبير خفيف من أصغر قليلاً: " + scale.scale);

        TransitionLogic.Transform both =
                TransitionLogic.enterFrom(TransitionLogic.STYLE_SLIDE_FADE, -1);
        check(
                both.translationXDp < 0 && both.alpha > 0f && both.alpha < 1f,
                "انزلاق مع تلاشٍ من اليسار");
        checkNear(
                Math.abs(both.translationXDp),
                SwipeNavLogic.CONTENT_ENTER_DP,
                "مسافة الانزلاق مع تلاشٍ كما قبل الخيار");
        checkNear(
                both.alpha,
                SwipeNavLogic.CONTENT_ENTER_ALPHA,
                "شفافية الانزلاق مع تلاشٍ كما قبل الخيار");

        // مكعب: دوران حقيقي حاد حول حافة جهة الدخول.
        TransitionLogic.Transform cubeR = TransitionLogic.enterFrom(TransitionLogic.STYLE_CUBE, 1);
        TransitionLogic.Transform cubeL = TransitionLogic.enterFrom(TransitionLogic.STYLE_CUBE, -1);
        check(
                Math.abs(cubeR.rotationYDeg) >= 45f && Math.abs(cubeR.rotationYDeg) < 90f,
                "زاوية مكعب حادة لا مستوية: " + cubeR.rotationYDeg);
        check(cubeR.rotationYDeg == -cubeL.rotationYDeg, "دوران مكعب معكوس بالجهة");
        check(
                cubeR.pivotXFraction == 1f && cubeL.pivotXFraction == 0f,
                "محور مكعب عند حافة الدخول");
        check(cubeR.translationXDp > 0 && cubeL.translationXDp < 0, "إزاحة مكعب نحو جهته");
        check(cubeR.alpha > 0f && cubeR.alpha < 1f, "مكعب يبدأ شبه شفاف");
    }

    /** خروج التزام السحب وتتبع الإصبع بلغة كل نمط. */
    private static void testExitAndDragTransforms() {
        TransitionLogic.Transform slideExit =
                TransitionLogic.exitTo(TransitionLogic.STYLE_SLIDE, -1);
        check(
                slideExit.translationXDp < -100f && slideExit.alpha == 1f,
                "خروج انزلاق بعيد باتجاه السحب");
        check(TransitionLogic.exitTo(TransitionLogic.STYLE_FADE, 1).alpha == 0f, "خروج تلاشٍ لصفر");
        TransitionLogic.Transform scaleExit =
                TransitionLogic.exitTo(TransitionLogic.STYLE_SCALE, 1);
        check(scaleExit.scale < 1f && scaleExit.alpha == 0f, "خروج تكبير يصغر ويذوب");
        TransitionLogic.Transform cubeExit = TransitionLogic.exitTo(TransitionLogic.STYLE_CUBE, 1);
        check(
                cubeExit.rotationYDeg >= 45f && cubeExit.pivotXFraction == 1f,
                "خروج مكعب يدور حول حافة الخروج");
        // دخول الجديد وخروج القديم متعاكسا الدوران فيتصلان.
        check(
                TransitionLogic.enterFrom(TransitionLogic.STYLE_CUBE, -1).rotationYDeg
                        == cubeExit.rotationYDeg,
                "زاوية خروج مكعب تكملها زاوية دخول المقابل");

        float dragTx = 40f;
        check(
                TransitionLogic.dragTransform(TransitionLogic.STYLE_SLIDE, 0.5f, dragTx)
                                .translationXDp
                        == dragTx,
                "سحب انزلاق يتبع الإصبع كاملاً");
        TransitionLogic.Transform dragFade =
                TransitionLogic.dragTransform(TransitionLogic.STYLE_FADE, 1f, dragTx);
        check(
                dragFade.alpha < 0.6f && Math.abs(dragFade.translationXDp) < dragTx,
                "سحب تلاشٍ يذوب أكثر مما ينزاح");
        TransitionLogic.Transform dragScale =
                TransitionLogic.dragTransform(TransitionLogic.STYLE_SCALE, 1f, dragTx);
        check(dragScale.scale < 1f && dragScale.scale > 0.9f, "سحب تكبير يصغر بخفة");
        TransitionLogic.Transform dragCube =
                TransitionLogic.dragTransform(TransitionLogic.STYLE_CUBE, 1f, dragTx);
        check(
                dragCube.rotationYDeg > 20f && dragCube.pivotXFraction == 1f,
                "سحب مكعب يدور مع الإصبع");
        check(
                TransitionLogic.dragTransform(TransitionLogic.STYLE_CUBE, 1f, -dragTx).rotationYDeg
                        == -dragCube.rotationYDeg,
                "سحب مكعب عكسي معكوس الدوران");
        check(
                TransitionLogic.dragTransform(TransitionLogic.STYLE_SLIDE_FADE, 0f, 0f)
                        .isIdentity(),
                "بداية سحب بلا تقدم هوية");
        // تقدم فاسد لا يكسر التحويل.
        check(
                TransitionLogic.dragTransform(TransitionLogic.STYLE_FADE, Float.NaN, 10f).alpha
                        == 1f,
                "تقدم NaN آمن");
        check(
                TransitionLogic.dragTransform(TransitionLogic.STYLE_FADE, 5f, 10f).alpha >= 0f,
                "تقدم زائد محصور");
    }

    /** حوارات: انزلاق من الأسفل وقلب مكعب من المنتصف. */
    private static void testDialogTransforms() {
        TransitionLogic.Transform slide =
                TransitionLogic.dialogEnterFrom(TransitionLogic.STYLE_SLIDE, true);
        check(slide.translationYDp > 0 && slide.translationXDp == 0f, "حوار منزلق من الأسفل");
        check(
                TransitionLogic.dialogEnterFrom(TransitionLogic.STYLE_FADE, false).alpha == 0f,
                "حوار متلاشٍ من الصفر");
        check(
                TransitionLogic.dialogEnterFrom(TransitionLogic.STYLE_SCALE, true).scale < 1f,
                "حوار مكبّر بخفة");
        TransitionLogic.Transform cubeRtl =
                TransitionLogic.dialogEnterFrom(TransitionLogic.STYLE_CUBE, true);
        TransitionLogic.Transform cubeLtr =
                TransitionLogic.dialogEnterFrom(TransitionLogic.STYLE_CUBE, false);
        check(
                Math.abs(cubeRtl.rotationYDeg) >= 30f && cubeRtl.pivotXFraction == 0.5f,
                "قلب حوار حول المنتصف");
        check(cubeRtl.rotationYDeg == -cubeLtr.rotationYDeg, "قلب حوار يعكس اتجاه اللغة");
    }

    /** أمام/رجوع في RTL وLTR، وتطابق مع أقسام الشريط. */
    private static void testDirectionRtlLtr() {
        check(TransitionLogic.enterSign(true, true) == -1, "تقدم RTL يدخل من اليسار");
        check(TransitionLogic.enterSign(false, true) == 1, "تقدم LTR يدخل من اليمين");
        check(TransitionLogic.enterSign(true, false) == 1, "رجوع RTL يدخل من اليمين");
        check(TransitionLogic.enterSign(false, false) == -1, "رجوع LTR يدخل من اليسار");
        for (boolean rtl : new boolean[] {true, false}) {
            check(
                    TransitionLogic.exitSign(rtl, true) == -TransitionLogic.enterSign(rtl, true),
                    "خروج عكس دخول " + rtl);
        }
        // قسم تالٍ = تقدم، وقسم سابق = رجوع، بنفس الإشارة.
        check(
                SwipeNavLogic.contentEnterSign(0, 1, true) == TransitionLogic.enterSign(true, true),
                "التالي RTL كالتقدم");
        check(
                SwipeNavLogic.contentEnterSign(1, 0, true)
                        == TransitionLogic.enterSign(true, false),
                "السابق RTL كالرجوع");
        check(
                SwipeNavLogic.contentEnterSign(0, 1, false)
                        == TransitionLogic.enterSign(false, true),
                "التالي LTR كالتقدم");
        check(
                SwipeNavLogic.contentEnterSign(3, 2, false)
                        == TransitionLogic.enterSign(false, false),
                "السابق LTR كالرجوع");
    }

    /** قفل/حظر/مسارات خاصة لا تُحرَّك، والفرعيات تُحرَّك. */
    private static void testScreenEligibility() {
        String[] excluded = {
            "LockActivity",
            "BlockActivity",
            "OnboardingActivity",
            "ShareCaptureActivity",
            "ExternalSyncRedirectActivity",
            null,
            ""
        };
        for (String name : excluded) {
            check(TransitionLogic.isExcludedScreen(name), "مستثناة من الحركة: " + name);
            check(
                    !TransitionLogic.shouldAnimateOpen("MainActivity", name),
                    "لا فتح متحرك نحو " + name);
            check(!TransitionLogic.shouldAnimateReturn(name), "لا رجوع متحرك من " + name);
        }
        check(
                TransitionLogic.shouldAnimateOpen("MainActivity", "SettingsActivity"),
                "فتح الإعدادات يتحرك");
        check(
                TransitionLogic.shouldAnimateOpen("SettingsActivity", "SyncActivity"),
                "فرعية لفرعية تتحرك");
        check(
                TransitionLogic.shouldAnimateOpen("FocusActivity", "ClockCustomizeActivity"),
                "فتح تخصيص الساعة يتحرك");
        check(
                !TransitionLogic.shouldAnimateOpen("SettingsActivity", "SettingsActivity"),
                "نفس الشاشة لا حركة");
        check(
                !TransitionLogic.shouldAnimateOpen("LockActivity", "MainActivity"),
                "خروج من القفل بلا حركة");
        String[] subs = {
            "SettingsActivity",
            "SyncActivity",
            "ClockCustomizeActivity",
            "OrganizeActivity",
            "CalendarActivity",
            "HelpActivity",
            "ProductivityActivity",
            "AppBlockActivity"
        };
        for (String sub : subs) {
            check(TransitionLogic.shouldAnimateReturn(sub), "رجوع متحرك من " + sub);
            check(!SwipeNavLogic.showsBottomNav(sub), "لا شريط في " + sub);
        }
        String[] mains = {"MainActivity", "FocusActivity", "AssistantActivity", "StatsActivity"};
        for (String main : mains) {
            check(
                    !TransitionLogic.shouldAnimateReturn(main),
                    "إغلاق قسم رئيسي خروج بلا حركة رجوع: " + main);
            check(SwipeNavLogic.showsBottomNav(main), "شريط ثابت في " + main);
        }
    }

    /** طلب معلّق: وجهة وحداثة، ورجوع مفتوح الوجهة. */
    private static void testPendingValidity() {
        long now = 100000L;
        check(
                TransitionLogic.pendingValid(
                        "SettingsActivity", "SettingsActivity", now - 300, now),
                "طلب حديث لوجهته");
        check(
                !TransitionLogic.pendingValid("SettingsActivity", "SyncActivity", now - 300, now),
                "طلب لوجهة أخرى لا يحرّكها");
        check(
                TransitionLogic.pendingValid(null, "MainActivity", now - 300, now),
                "رجوع مفتوح يكشف قسماً رئيسياً");
        check(
                TransitionLogic.pendingValid(null, "SettingsActivity", now - 300, now),
                "رجوع مفتوح يكشف فرعية");
        check(
                !TransitionLogic.pendingValid(null, "LockActivity", now - 300, now),
                "رجوع لا يحرّك القفل أبداً");
        check(
                !TransitionLogic.pendingValid(
                        "SettingsActivity",
                        "SettingsActivity",
                        now - TransitionLogic.PENDING_MAX_MS - 1,
                        now),
                "طلب قديم منتهٍ");
        check(
                !TransitionLogic.pendingValid(null, "MainActivity", now + 1000, now),
                "طابع مستقبلي مرفوض");
        check(!TransitionLogic.pendingValid(null, null, now, now), "لا وجهة لا حركة");
    }

    /** كل تسمية ونص قسم مترجم فعلاً في اللغات الخمس. */
    private static void testTranslations() {
        String[] keys =
                new String
                        [TransitionLogic.STYLE_LABEL_KEYS.length
                                + TransitionLogic.SPEED_LABEL_KEYS.length
                                + 6];
        int i = 0;
        for (String key : TransitionLogic.STYLE_LABEL_KEYS) {
            keys[i++] = key;
        }
        for (String key : TransitionLogic.SPEED_LABEL_KEYS) {
            keys[i++] = key;
        }
        keys[i++] = "انتقالات الشاشات";
        keys[i++] = "معاينة الانتقال";
        keys[i++] = "نمط الانتقال";
        keys[i++] = "سرعة الانتقال";
        keys[i++] =
                "اختر كيف تنتقل الشاشات عند التنقل بين مهامي والتركيز والمساعد والإحصائيات، وفتح"
                    + " الشاشات الفرعية والرجوع منها، وفتح الحوارات. يُحفظ اختيارك على جهازك فقط،"
                    + " وشريط التنقل السفلي يبقى ثابتاً في الأقسام الأربعة وحدها. إن أوقفت حركة"
                    + " النظام من إعدادات جهازك تبقى الانتقالات فورية مهما اخترت هنا.";
        keys[i] =
                "حركة النظام موقوفة على جهازك الآن، فالانتقالات فورية حالياً واختيارك محفوظ لما"
                    + " تعيد تشغيلها.";
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            check(I18n.hasTranslation("ar", key), "مفتاح عربي قائم: " + key);
            for (String lang : langs) {
                String translated = I18n.translation(lang, key);
                check(
                        translated != null
                                && !translated.trim().isEmpty()
                                && !translated.equals(key),
                        "ترجمة " + lang + " لـ: " + key);
            }
        }
    }
}
