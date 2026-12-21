import io.github.asaso.mahami.ClockDisplayLogic;

/**
 * اختبارات JVM لمنطق ساعة التركيز 6.8-beta: تطبيع الأنماط والحركة والسُمك والخط، كسر التقدّم، تنسيق
 * العدّ التنازلي والتصاعدي، خطوة الثانية الدقيقة، ونقاط الجولات. round هنا جولات مكتملة
 * (0..totalRounds).
 */
public class V68ClockTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkClose(float actual, float expected, String name) {
        check(Math.abs(actual - expected) < 0.0001f, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        // تطبيع الأنماط والحركة واتجاه العدّ
        check(
                ClockDisplayLogic.normalizeStyle(ClockDisplayLogic.STYLE_RING)
                        == ClockDisplayLogic.STYLE_RING,
                "نمط حلقة يبقى");
        check(
                ClockDisplayLogic.normalizeStyle(ClockDisplayLogic.STYLE_MINIMAL)
                        == ClockDisplayLogic.STYLE_MINIMAL,
                "نمط مبسّط يبقى");
        check(
                ClockDisplayLogic.normalizeStyle(-1) == ClockDisplayLogic.STYLE_RING,
                "نمط سالب يعود للحلقة");
        check(
                ClockDisplayLogic.normalizeStyle(99) == ClockDisplayLogic.STYLE_RING,
                "نمط مجهول يعود للحلقة");
        check(
                ClockDisplayLogic.normalizeMotion(ClockDisplayLogic.MOTION_PULSE)
                        == ClockDisplayLogic.MOTION_PULSE,
                "نبض يبقى");
        check(
                ClockDisplayLogic.normalizeMotion(7) == ClockDisplayLogic.MOTION_SMOOTH,
                "حركة مجهولة تعود للسلسة");
        check(
                ClockDisplayLogic.normalizeMotion(-3) == ClockDisplayLogic.MOTION_SMOOTH,
                "حركة سالبة تعود للسلسة");
        check(
                ClockDisplayLogic.normalizeCountDirection(ClockDisplayLogic.COUNT_UP)
                        == ClockDisplayLogic.COUNT_UP,
                "تصاعدي يبقى");
        check(
                ClockDisplayLogic.normalizeCountDirection(5) == ClockDisplayLogic.COUNT_DOWN,
                "اتجاه مجهول يعود للتنازلي");

        // تطبيع السُمك والخط لمداهما الآمن
        check(ClockDisplayLogic.normalizeThicknessPct(100) == 100, "سُمك افتراضي");
        check(
                ClockDisplayLogic.normalizeThicknessPct(10) == ClockDisplayLogic.THICKNESS_MIN_PCT,
                "سُمك أدنى");
        check(
                ClockDisplayLogic.normalizeThicknessPct(900) == ClockDisplayLogic.THICKNESS_MAX_PCT,
                "سُمك أقصى");
        check(ClockDisplayLogic.normalizeFontPct(100) == 100, "خط افتراضي");
        check(ClockDisplayLogic.normalizeFontPct(0) == ClockDisplayLogic.FONT_MIN_PCT, "خط أدنى");
        check(ClockDisplayLogic.normalizeFontPct(400) == ClockDisplayLogic.FONT_MAX_PCT, "خط أقصى");

        // تنقية لقطة كاملة وعدم تعديل الأصل
        ClockDisplayLogic.Settings raw = new ClockDisplayLogic.Settings();
        raw.style = 42;
        raw.motion = -1;
        raw.countDirection = 9;
        raw.thicknessPct = 1000;
        raw.fontPct = 1;
        raw.showRounds = false;
        ClockDisplayLogic.Settings clean = raw.sanitized();
        check(
                clean.style == ClockDisplayLogic.STYLE_RING
                        && clean.motion == ClockDisplayLogic.MOTION_SMOOTH
                        && clean.countDirection == ClockDisplayLogic.COUNT_DOWN
                        && clean.thicknessPct == ClockDisplayLogic.THICKNESS_MAX_PCT
                        && clean.fontPct == ClockDisplayLogic.FONT_MIN_PCT
                        && !clean.showRounds,
                "تنقية لقطة فاسدة");
        check(raw.style == 42 && raw.thicknessPct == 1000, "التنقية لا تعدّل الأصل");
        ClockDisplayLogic.Settings defaults = ClockDisplayLogic.sanitize(null);
        check(
                defaults.style == ClockDisplayLogic.STYLE_RING
                        && defaults.showRounds
                        && defaults.thicknessPct == 100
                        && defaults.fontPct == 100,
                "افتراضيات null");

        // كسر التقدّم
        checkClose(ClockDisplayLogic.progressFraction(1500000, 1500000), 0f, "تقدّم البداية صفر");
        checkClose(ClockDisplayLogic.progressFraction(750000, 1500000), 0.5f, "تقدّم النصف");
        checkClose(ClockDisplayLogic.progressFraction(0, 1500000), 1f, "تقدّم الانتهاء كامل");
        checkClose(ClockDisplayLogic.progressFraction(-5000, 1500000), 1f, "متبقٍ سالب اكتمل");
        checkClose(
                ClockDisplayLogic.progressFraction(2000000, 1500000),
                0f,
                "متبقٍ أكبر من الكلي لم يبدأ");
        checkClose(ClockDisplayLogic.progressFraction(1000, 0), 0f, "كلي صفر بلا قسمة");
        checkClose(ClockDisplayLogic.progressFraction(1000, -5), 0f, "كلي سالب بلا قسمة");

        // خطوة الثانية: تثبيت داخل الثانية وانتقال مع الرقم
        check(
                ClockDisplayLogic.secondStepRemainingMs(59200) == 60000,
                "خطوة ثانية ترفع 59.2 إلى 60");
        check(ClockDisplayLogic.secondStepRemainingMs(59000) == 59000, "حدّ ثانية تماماً يبقى");
        check(ClockDisplayLogic.secondStepRemainingMs(1) == 1000, "آخر مللي ثانية تعرض ثانية");
        check(ClockDisplayLogic.secondStepRemainingMs(0) == 0, "انتهاء خطوة الثانية صفر");
        check(ClockDisplayLogic.secondStepRemainingMs(-100) == 0, "سالب خطوة الثانية صفر");
        checkClose(
                ClockDisplayLogic.secondStepFraction(59200, 120000),
                0.5f,
                "كسر خطوة الثانية عند 59.2 من 120");
        checkClose(
                ClockDisplayLogic.motionFraction(
                        ClockDisplayLogic.MOTION_SECOND_STEP, 59200, 120000),
                0.5f,
                "حركة خطوة الثانية مكمّمة");
        checkClose(
                ClockDisplayLogic.motionFraction(ClockDisplayLogic.MOTION_SMOOTH, 59200, 120000),
                1f - 59200f / 120000f,
                "حركة سلسة لحظية");
        checkClose(
                ClockDisplayLogic.motionFraction(ClockDisplayLogic.MOTION_PULSE, 60000, 120000),
                0.5f,
                "نبض يتبع التقدّم اللحظي");

        // تأخير الإطارات: لا إعادة رسم عند الإيقاف أبداً
        check(
                ClockDisplayLogic.frameDelayMs(ClockDisplayLogic.MOTION_SMOOTH, false, 60000) == 0,
                "متوقف بلا إطارات");
        check(
                ClockDisplayLogic.frameDelayMs(ClockDisplayLogic.MOTION_SMOOTH, true, 60000)
                        == ClockDisplayLogic.FRAME_DELAY_MS,
                "إطار سلس 40ms");
        check(
                ClockDisplayLogic.FRAME_DELAY_MS >= 33 && ClockDisplayLogic.FRAME_DELAY_MS <= 50,
                "إطار سلس ضمن 33-50ms");
        check(
                ClockDisplayLogic.frameDelayMs(ClockDisplayLogic.MOTION_PULSE, true, 60000)
                        == ClockDisplayLogic.FRAME_DELAY_MS,
                "إطار نبض 40ms");
        check(
                ClockDisplayLogic.frameDelayMs(ClockDisplayLogic.MOTION_SECOND_STEP, true, 59200)
                        == 200,
                "خطوة ثانية تنام لحدّ الثانية");
        check(
                ClockDisplayLogic.frameDelayMs(ClockDisplayLogic.MOTION_SECOND_STEP, true, 59000)
                        == 1000,
                "عند حدّ ثانية تنام ثانية كاملة");
        check(
                ClockDisplayLogic.frameDelayMs(ClockDisplayLogic.MOTION_SECOND_STEP, true, 0) == 0,
                "منتهٍ بلا إطارات");

        // نبض خفيف محدود لا يغيّر التخطيط
        checkClose(ClockDisplayLogic.pulseScale(123456, false), 1f, "نبض متوقف = 1");
        for (long t = 0; t < 4800; t += 37) {
            float scale = ClockDisplayLogic.pulseScale(t, true);
            check(scale >= 0.987f && scale <= 1.013f, "نبض ضمن ±1.3% عند " + t + ": " + scale);
        }

        // اتجاه العدّ والقيمة المعروضة
        check(
                ClockDisplayLogic.displayMillis(ClockDisplayLogic.COUNT_DOWN, 90000, 120000, 30000)
                        == 90000,
                "تنازلي يعرض المتبقي");
        check(
                ClockDisplayLogic.displayMillis(ClockDisplayLogic.COUNT_DOWN, -5, 120000, 30000)
                        == 0,
                "تنازلي سالب صفر");
        check(
                ClockDisplayLogic.displayMillis(ClockDisplayLogic.COUNT_UP, 90000, 120000, 30000)
                        == 30000,
                "تصاعدي يعرض المنقضي");
        check(
                ClockDisplayLogic.displayMillis(ClockDisplayLogic.COUNT_UP, 90000, 120000, 0)
                        == 30000,
                "تصاعدي يشتق المنقضي عند غيابه");
        check(
                ClockDisplayLogic.displayMillis(ClockDisplayLogic.COUNT_UP, 0, 120000, 999999)
                        == 120000,
                "تصاعدي لا يتجاوز الكلي");
        check(
                ClockDisplayLogic.displayMillis(ClockDisplayLogic.COUNT_UP, 120000, 120000, 0) == 0,
                "تصاعدي عند البداية صفر");

        // تنسيق العدّين: ceil تنازلياً وfloor تصاعدياً
        check(ClockDisplayLogic.countdownSeconds(59200) == 60, "ثوانٍ تنازلية ceil");
        check(ClockDisplayLogic.countdownSeconds(0) == 0, "ثوانٍ تنازلية صفر");
        check(ClockDisplayLogic.elapsedSeconds(59999) == 59, "ثوانٍ تصاعدية floor");
        check(
                "25:00"
                        .equals(
                                ClockDisplayLogic.formatDisplay(
                                        ClockDisplayLogic.COUNT_DOWN, 1500000, 1500000, 0)),
                "تنسيق تنازلي 25:00");
        check(
                "00:01"
                        .equals(
                                ClockDisplayLogic.formatDisplay(
                                        ClockDisplayLogic.COUNT_DOWN, 1, 60000, 59999)),
                "تنازلي لا يظهر صفراً قبل الانتهاء");
        check(
                "00:00"
                        .equals(
                                ClockDisplayLogic.formatDisplay(
                                        ClockDisplayLogic.COUNT_DOWN, 0, 60000, 60000)),
                "تنازلي منتهٍ 00:00");
        check(
                "06:36"
                        .equals(
                                ClockDisplayLogic.formatDisplay(
                                        ClockDisplayLogic.COUNT_UP, 1104000, 1500000, 396000)),
                "تنسيق تصاعدي 06:36");
        check("1:02:03".equals(ClockDisplayLogic.formatClockSeconds(3723)), "تنسيق ساعة فأكثر");
        check("59:59".equals(ClockDisplayLogic.formatClockSeconds(3599)), "تنسيق تحت الساعة");
        check("00:00".equals(ClockDisplayLogic.formatClockSeconds(-10)), "تنسيق سالب صفر");

        // نقاط الجولات: ممتلئة للمكتملة وحلقة للجارية
        check(ClockDisplayLogic.roundDotCount(4) == 4, "نقاط أربع");
        check(ClockDisplayLogic.roundDotCount(0) == 0, "لا جولات لا نقاط");
        check(ClockDisplayLogic.roundDotCount(-2) == 0, "جولات سالبة لا نقاط");
        check(
                ClockDisplayLogic.roundDotCount(99) == ClockDisplayLogic.MAX_ROUND_DOTS,
                "سقف النقاط");
        check(ClockDisplayLogic.filledRoundDots(0, 4) == 0, "لا مكتملة لا امتلاء");
        check(ClockDisplayLogic.filledRoundDots(2, 4) == 2, "مكتملتان ممتلئتان");
        check(ClockDisplayLogic.filledRoundDots(9, 4) == 4, "امتلاء لا يتجاوز الكلي");
        check(ClockDisplayLogic.filledRoundDots(-1, 4) == 0, "مكتملة سالبة صفر");
        check(ClockDisplayLogic.currentRoundDot(0, 4) == 0, "جارية أولى");
        check(ClockDisplayLogic.currentRoundDot(2, 4) == 2, "جارية ثالثة بعد مكتملتين");
        check(ClockDisplayLogic.currentRoundDot(4, 4) == -1, "اكتملت كلها لا جارية");
        check(ClockDisplayLogic.currentRoundDot(0, 0) == -1, "لا جولات لا جارية");
        check(ClockDisplayLogic.shouldShowRoundDots(true, 4), "إظهار نقاط مفعّل مع جولات");
        check(!ClockDisplayLogic.shouldShowRoundDots(false, 4), "إخفاء نقاط باختيار المستخدم");
        check(!ClockDisplayLogic.shouldShowRoundDots(true, 0), "لا نقاط بلا جولات رغم التفعيل");

        // مفاتيح الحفظ كلها مسبوقة clock_
        String[] keys = {
            ClockDisplayLogic.KEY_STYLE,
            ClockDisplayLogic.KEY_MOTION,
            ClockDisplayLogic.KEY_COUNT_DIRECTION,
            ClockDisplayLogic.KEY_THICKNESS_PCT,
            ClockDisplayLogic.KEY_FONT_PCT,
            ClockDisplayLogic.KEY_SHOW_ROUNDS,
            ClockDisplayLogic.KEY_SETTINGS_EXPANDED,
        };
        for (String key : keys) {
            check(key.startsWith("clock_"), "مفتاح مسبوق clock_: " + key);
        }

        System.out.println("V68ClockTest: " + passed + " اختباراً ناجحاً");
    }
}
