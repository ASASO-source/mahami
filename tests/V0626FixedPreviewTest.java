import io.github.asaso.mahami.ClockCustomizeLayoutLogic;
import io.github.asaso.mahami.SettingsPreviewLogic;

/**
 * اختبارات JVM لإطارات معاينة الإعدادات الثابتة 0.6.26: إطار كل نوع معاينة (مظهر/انتقال/صوت/ودجت)
 * ثابت الموضع والحجم أعلى الصفحة الفرعية لا يتغير عند تغيير أي خيار أو محتوى أو ظهور لوحة المفاتيح،
 * ولمنطقة الخيارات القابلة للتمرير تحته حدّ أدنى محفوظ بالميزانية المحجوزة قبل أول تخطيط (درس
 * 0.6.11)، والتدوير وحده يكيّف الإطار تناسبياً مع أبعاد الاتجاه الجديد.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا تُقاس شجرة عرض Android فعلية ولا محتوى SettingsPreviewUi
 * مرسوماً؛ يُفحص منطق الإطار النقي الذي تستخدمه المكوّنات حرفياً، عبر مصفوفة نوافذ وخطوط وأنواع،
 * وثباته عبر محاكاة تغييرات خيارات ومحتوى ولوحة مفاتيح (لا مدخل لها في الحساب أصلاً). ثبات الموضع
 * الفعلي وعدم قصّ المحتوى داخل الإطار يثبتهما جهاز المستخدم.
 */
public class V0626FixedPreviewTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(int actual, int expected, String name) {
        check(actual == expected, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testFrameDependsOnlyOnTypeWindowFont();
        testOptionsMinimumKept();
        testShortWindowFloor();
        testRotationAdaptsProportionally();
        testTypeHeightsAndClamps();
        System.out.println("V0626FixedPreviewTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * الإطار دالة في النوع والنافذة والخط فقط: إعادة الحساب في أي سياق خيار/محتوى/لوحة مفاتيح تعيد
     * القيمة نفسها، لأن لا مدخل لأي منها في الحساب.
     */
    private static void testFrameDependsOnlyOnTypeWindowFont() {
        int[][] windows = {
            {360, 800}, {393, 873}, {412, 915}, {320, 640},
            {800, 360}, {873, 393}, {1280, 800}, {600, 960},
            {280, 560}, {1024, 600}
        };
        float[] fonts = {0.85f, 1.0f, 1.3f, 1.6f, 2.0f};
        for (int type = 0; type < SettingsPreviewLogic.TYPE_COUNT; type++) {
            for (int[] w : windows) {
                for (float font : fonts) {
                    int[] frame = SettingsPreviewLogic.frameDp(type, w[0], w[1], font);
                    String where = "نوع=" + type + " نافذة=" + w[0] + "x" + w[1] + " خط=" + font;
                    // محاكاة تبديل خيارات الصفحة كلها وفتح
                    // لوحة المفاتيح وتغيّر المحتوى: الحساب
                    // نفسه بلا أي مدخل منها
                    for (int option = 0; option < 8; option++) {
                        int[] again = SettingsPreviewLogic.frameDp(type, w[0], w[1], font);
                        checkEq(again[0], frame[0], "عرض إطار ثابت " + where + " خيار=" + option);
                        checkEq(
                                again[1],
                                frame[1],
                                "ارتفاع إطار ثابت " + where + " خيار=" + option);
                    }
                    check(frame[0] > 0, "عرض موجب " + where);
                    check(
                            frame[1] >= SettingsPreviewLogic.ABS_MIN_DP,
                            "ارتفاع فوق الأرضية المطلقة " + where + " ارتفاع=" + frame[1]);
                    check(
                            frame[0] <= SettingsPreviewLogic.FRAME_MAX_WIDTH_DP,
                            "عرض بسقف إطار الساعة " + where);
                    if (w[0] - 32 >= 96 && w[0] - 32 <= SettingsPreviewLogic.FRAME_MAX_WIDTH_DP) {
                        checkEq(frame[0], w[0] - 32, "عرض يملأ الصفحة بهامشيها " + where);
                    }
                    check(
                            frame[1] <= SettingsPreviewLogic.desiredHeightDp(type, font),
                            "ارتفاع لا يتجاوز المرغوب " + where);
                    if (w[1] >= SettingsPreviewLogic.SHORT_WINDOW_DP) {
                        check(
                                frame[1] >= SettingsPreviewLogic.minHeightDp(type),
                                "حدّ نوع أدنى مضمون " + where + " ارتفاع=" + frame[1]);
                    }
                }
            }
        }
        // العرض لا يتأثر بالنوع ولا بالخط: موضع أفقي واحد
        // لكل صفحات الإعدادات الفرعية
        for (int[] w : windows) {
            int width = SettingsPreviewLogic.frameWidthDp(w[0]);
            for (int type = 0; type < SettingsPreviewLogic.TYPE_COUNT; type++) {
                checkEq(
                        SettingsPreviewLogic.frameDp(type, w[0], w[1], 1.6f)[0],
                        width,
                        "عرض موحّد نافذة=" + w[0]);
            }
        }
    }

    /**
     * الميزانية المحجوزة قبل أول تخطيط تبقي للخيارات حدّها الأدنى المستهدف كاملاً في النوافذ
     * العادية، وهو نفسه حدّ صفحة تخصيص الساعة حرفياً.
     */
    private static void testOptionsMinimumKept() {
        int[][] windows = {{360, 800}, {393, 873}, {412, 915}, {320, 640}, {600, 960}, {1280, 800}};
        float[] fonts = {0.85f, 1.0f, 1.3f, 1.6f};
        for (int type = 0; type < SettingsPreviewLogic.TYPE_COUNT; type++) {
            for (int[] w : windows) {
                for (float font : fonts) {
                    int options = SettingsPreviewLogic.optionsViewportDp(type, w[1], font);
                    int target = SettingsPreviewLogic.minOptionsDp(w[1]);
                    check(
                            options >= target,
                            "خيارات بحدّها الأدنى نوع="
                                    + type
                                    + " نافذة="
                                    + w[0]
                                    + "x"
                                    + w[1]
                                    + " خط="
                                    + font
                                    + " خيارات="
                                    + options
                                    + " هدف="
                                    + target);
                }
            }
        }
        // توحيد مع صفحة الساعة: الحدّ والسقف والهامشان
        for (int h : new int[] {0, 320, 640, 800, 1200, 2400}) {
            checkEq(
                    SettingsPreviewLogic.minOptionsDp(h),
                    ClockCustomizeLayoutLogic.minOptionsDp(h),
                    "حدّ خيارات موحّد ارتفاع=" + h);
        }
        checkEq(
                SettingsPreviewLogic.FRAME_MAX_WIDTH_DP,
                ClockCustomizeLayoutLogic.FRAME_MAX_WIDTH_DP,
                "سقف عرض موحّد مع إطار الساعة");
        checkEq(
                SettingsPreviewLogic.FRAME_SIDE_MARGINS_DP,
                ClockCustomizeLayoutLogic.FRAME_SIDE_MARGINS_DP,
                "هامشا صفحة موحّدان مع إطار الساعة");
        checkEq(
                SettingsPreviewLogic.OPTIONS_MIN_DP,
                ClockCustomizeLayoutLogic.OPTIONS_MIN_DP,
                "حدّ خيارات مطلق موحّد مع إطار الساعة");
    }

    /**
     * نافذة قصيرة جداً (أفقي/مقسومة): الإطار ينزل حتى أرضيته المطلقة فقط حمايةً للخيارات، وتبقى
     * منطقة الخيارات موجبة بهامش بالميزانية المحافظة نفسها، والمحتوى يعرض مدمجاً (isCompactFrame)
     * بدل القصّ.
     */
    private static void testShortWindowFloor() {
        int[][] windows = {{800, 360}, {873, 393}, {640, 400}, {480, 480}, {360, 520}};
        for (int type = 0; type < SettingsPreviewLogic.TYPE_COUNT; type++) {
            for (int[] w : windows) {
                int[] frame = SettingsPreviewLogic.frameDp(type, w[0], w[1], 1.0f);
                int options = SettingsPreviewLogic.optionsViewportDp(type, w[1], 1.0f);
                check(
                        frame[1] >= SettingsPreviewLogic.ABS_MIN_DP,
                        "أرضية مطلقة نوع=" + type + " نافذة=" + w[0] + "x" + w[1]);
                check(
                        options > 0,
                        "خيارات موجبة في نافذة قصيرة نوع="
                                + type
                                + " نافذة="
                                + w[0]
                                + "x"
                                + w[1]
                                + " خيارات="
                                + options);
                if (frame[1] < SettingsPreviewLogic.minHeightDp(type)) {
                    check(
                            SettingsPreviewLogic.isCompactFrame(type, frame[1]),
                            "إطار مضغوط يعلن صيغته المدمجة نوع=" + type);
                    check(
                            w[1] < SettingsPreviewLogic.SHORT_WINDOW_DP,
                            "النزول تحت حدّ النوع لقصيرة فقط نوع="
                                    + type
                                    + " ارتفاع نافذة="
                                    + w[1]);
                }
            }
        }
        check(
                !SettingsPreviewLogic.isCompactFrame(
                        SettingsPreviewLogic.TYPE_APPEARANCE,
                        SettingsPreviewLogic.desiredHeightDp(
                                SettingsPreviewLogic.TYPE_APPEARANCE, 1.0f)),
                "إطار مرغوب ليس مدمجاً");
    }

    /**
     * التدوير وحده يكيّف الإطار تناسبياً: أعرض وأقصر في الأفقي، والعودة للعمودي تعيد الإطار نفسه
     * بالضبط.
     */
    private static void testRotationAdaptsProportionally() {
        for (int type = 0; type < SettingsPreviewLogic.TYPE_COUNT; type++) {
            int[] portrait = SettingsPreviewLogic.frameDp(type, 393, 873, 1.0f);
            int[] landscape = SettingsPreviewLogic.frameDp(type, 873, 393, 1.0f);
            check(landscape[0] > portrait[0], "تدوير يوسّع الإطار نوع=" + type);
            check(landscape[1] < portrait[1], "تدوير يقصّر الإطار نوع=" + type);
            int[] back = SettingsPreviewLogic.frameDp(type, 393, 873, 1.0f);
            checkEq(back[0], portrait[0], "عودة للاتجاه تعيد العرض نوع=" + type);
            checkEq(back[1], portrait[1], "عودة للاتجاه تعيد الارتفاع نوع=" + type);
            // نافذة أطول لا تضخّم الإطار فوق مرغوبه:
            // الزيادة كلها لمنطقة الخيارات
            int[] tall = SettingsPreviewLogic.frameDp(type, 393, 1400, 1.0f);
            checkEq(
                    tall[1],
                    SettingsPreviewLogic.desiredHeightDp(type, 1.0f),
                    "نافذة طويلة لا تضخّم الإطار نوع=" + type);
        }
    }

    /** ارتفاعات الأنواع مميزة ومناسبة، والمدخلات الشاذة محصورة. */
    private static void testTypeHeightsAndClamps() {
        checkEq(SettingsPreviewLogic.TYPE_COUNT, 4, "أربعة أنواع معاينة");
        int appearance =
                SettingsPreviewLogic.desiredHeightDp(SettingsPreviewLogic.TYPE_APPEARANCE, 1.0f);
        int transition =
                SettingsPreviewLogic.desiredHeightDp(SettingsPreviewLogic.TYPE_TRANSITION, 1.0f);
        int sound = SettingsPreviewLogic.desiredHeightDp(SettingsPreviewLogic.TYPE_SOUND, 1.0f);
        int widget = SettingsPreviewLogic.desiredHeightDp(SettingsPreviewLogic.TYPE_WIDGET, 1.0f);
        check(transition < appearance, "انتقال أقصر من مظهر");
        check(sound > transition && widget > transition, "صوت وودجت أطول من انتقال");
        for (int type = 0; type < SettingsPreviewLogic.TYPE_COUNT; type++) {
            check(
                    SettingsPreviewLogic.minHeightDp(type)
                            < SettingsPreviewLogic.desiredHeightDp(type, 1.0f),
                    "حدّ أدنى تحت المرغوب نوع=" + type);
            // خط أكبر: مرغوب لا ينكمش ونموه محدود بسقف
            int prev = 0;
            for (float font : new float[] {0.85f, 1.0f, 1.3f, 1.6f, 2.0f, 3.0f}) {
                int desired = SettingsPreviewLogic.desiredHeightDp(type, font);
                check(desired >= prev, "مرغوب لا ينكمش مع الخط نوع=" + type + " خط=" + font);
                prev = desired;
            }
            check(
                    SettingsPreviewLogic.desiredHeightDp(type, 3.0f)
                                    - SettingsPreviewLogic.desiredHeightDp(type, 1.0f)
                            <= 32,
                    "نمو خط محدود نوع=" + type);
        }
        // مدخلات شاذة: لا صفر ولا سالب ولا انهيار
        int[][] bad = {{0, 0}, {-100, -50}, {10, 10}, {100000, 100000}};
        for (int[] w : bad) {
            for (float font : new float[] {Float.NaN, Float.POSITIVE_INFINITY, -1f, 0f}) {
                int[] frame = SettingsPreviewLogic.frameDp(99, w[0], w[1], font);
                check(
                        frame[0] > 0 && frame[1] > 0,
                        "إطار موجب لمدخلات شاذة نافذة=" + w[0] + "x" + w[1] + " خط=" + font);
            }
        }
        checkEq(
                SettingsPreviewLogic.clampType(-1),
                SettingsPreviewLogic.TYPE_APPEARANCE,
                "نوع فاسد يعود للمظهر");
        checkEq(
                SettingsPreviewLogic.clampType(99),
                SettingsPreviewLogic.TYPE_APPEARANCE,
                "نوع زائد يعود للمظهر");
        check(
                SettingsPreviewLogic.reservedDp(2.0f) > SettingsPreviewLogic.reservedDp(1.0f),
                "محجوز يكبر مع الخط");
        check(
                SettingsPreviewLogic.reservedDp(3.0f) == SettingsPreviewLogic.reservedDp(2.0f),
                "محجوز بسقف خط");
    }
}
