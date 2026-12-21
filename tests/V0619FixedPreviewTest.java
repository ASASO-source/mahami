import io.github.asaso.mahami.ClockCustomizeLayoutLogic;
import io.github.asaso.mahami.ClockCustomizeUi;
import io.github.asaso.mahami.ClockDisplayLogic;
import io.github.asaso.mahami.I18n;

/**
 * اختبارات JVM لعارض الساعة الثابت 0.6.19 في «تخصيص الساعة يدوياً»: إطار معاينة ثابت الموضع والحجم
 * أعلى الصفحة لا يتغير عند تبديل الشكل أو المرحلة أو الألوان أو الهندسة أو ظهور لوحة المفاتيح، وكل
 * الأشكال الـ13 كاملة بلا قصّ داخل الإطار نفسه، ورقائق مرحلة المعاينة ثلاث متساوية العرض ظاهرة
 * كاملة بلا قصّ عند الحافة، ومساحات اسم الشكل ورسائل الخطأ/التباين محجوزة ثابتة.
 *
 * <p>حدود صريحة: لا جهاز/محاكي هنا، فلا تُقاس شجرة عرض Android فعلية؛ يُفحص منطق الإطار النقي الذي
 * تستخدمه الصفحة حرفياً، وهندسة رسم كل شكل داخل الإطار (computeLayout نفسه الذي يرسم به
 * TimerClockView)، وترجمات رقائق المرحلة في اللغات الست. ثبات الموضع الفعلي على الشاشة يثبته جهاز
 * المستخدم.
 */
public class V0619FixedPreviewTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(int actual, int expected, String name) {
        check(actual == expected, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testFrameDependsOnlyOnWindow();
        testAllShapesFitFrame();
        testPhaseRowEqualChips();
        testReservedSpaces();
        testOptionsStillVisible();
        System.out.println("V0619FixedPreviewTest: " + passed + " فحصاً ناجحاً");
    }

    /**
     * الإطار دالة في النافذة والخط فقط: لا مدخل شكل/مرحلة/ لون/هندسة/لوحة مفاتيح في الحساب أصلاً،
     * وإعادة الحساب في أي سياق تعيد القيمة نفسها. التدوير وحده يكيّفه.
     */
    private static void testFrameDependsOnlyOnWindow() {
        int[][] windows = {
            {360, 800}, {393, 873}, {412, 915}, {320, 640},
            {800, 360}, {873, 393}, {1280, 800}, {600, 960}
        };
        float[] fonts = {0.85f, 1.0f, 1.3f, 1.6f, 2.0f};
        for (int[] w : windows) {
            for (float font : fonts) {
                int[] frame = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(w[0], w[1], font);
                // محاكاة تبديل كل شكل ومرحلة وهندسة ولوحة
                // مفاتيح: الحساب نفسه بلا أي مدخل منها
                for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
                    for (int phase = 0; phase < 3; phase++) {
                        int[] again = ClockCustomizeUi.fixedPreviewFrameDp(w[0], w[1], font);
                        checkEq(
                                again[0],
                                frame[0],
                                "عرض إطار ثابت شكل=" + style + " مرحلة=" + phase);
                        checkEq(
                                again[1],
                                frame[1],
                                "ارتفاع إطار ثابت شكل=" + style + " مرحلة=" + phase);
                    }
                }
                check(
                        frame[0] > 0 && frame[1] >= ClockCustomizeLayoutLogic.PREVIEW_MIN_DP,
                        "إطار موجب نافذة=" + w[0] + "x" + w[1]);
                check(
                        frame[0] <= ClockCustomizeLayoutLogic.FRAME_MAX_WIDTH_DP,
                        "عرض إطار بسقف نافذة=" + w[0]);
                if (w[0] - 32 >= 96 && w[0] - 32 <= ClockCustomizeLayoutLogic.FRAME_MAX_WIDTH_DP) {
                    checkEq(frame[0], w[0] - 32, "عرض إطار يملأ الصفحة بهامشيها");
                }
            }
        }
        // تدوير هاتف نموذجي: تكيّف متناسب، ثم ثبات في الاتجاه
        int[] portrait = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(393, 873, 1.0f);
        int[] landscape = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(873, 393, 1.0f);
        check(
                landscape[0] > portrait[0] && landscape[1] < portrait[1],
                "تدوير يكيّف الإطار تناسبياً فقط");
        int[] portraitAgain = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(393, 873, 1.0f);
        checkEq(portraitAgain[0], portrait[0], "عودة للاتجاه تعيد الإطار نفسه عرضاً");
        checkEq(portraitAgain[1], portrait[1], "عودة للاتجاه تعيد الإطار نفسه ارتفاعاً");
    }

    /**
     * كل الأشكال الـ13 كاملة بلا قصّ داخل الإطار نفسه: صندوق الرسم لا يتجاوز الإطار أبداً عند أقصى
     * الهندسات (حجم/نسبة/سُمك) وفي كل النوافذ، والحلقة بسُمكها داخل صندوقها.
     */
    private static void testAllShapesFitFrame() {
        int[][] windows = {{360, 800}, {393, 873}, {320, 640}, {800, 360}, {1280, 800}};
        int[] sizes = {ClockDisplayLogic.SIZE_MIN_PCT, 100, ClockDisplayLogic.SIZE_MAX_PCT};
        int[] aspects = {ClockDisplayLogic.ASPECT_MIN_PCT, 100, ClockDisplayLogic.ASPECT_MAX_PCT};
        for (int[] w : windows) {
            int[] frame = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(w[0], w[1], 1.0f);
            for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
                for (int size : sizes) {
                    for (int aspect : aspects) {
                        ClockDisplayLogic.StyleProfile p = new ClockDisplayLogic.StyleProfile();
                        p.sizePct = size;
                        p.aspectPct = aspect;
                        p.thicknessPct = ClockDisplayLogic.THICKNESS_MAX_PCT;
                        p.fontPct = ClockDisplayLogic.FONT_MAX_PCT;
                        ClockDisplayLogic.Layout layout =
                                ClockDisplayLogic.computeLayout(style, p, frame[0], frame[1], 1f);
                        String where =
                                "شكل=" + style + " نافذة=" + w[0] + "x" + w[1] + " حجم=" + size
                                        + " نسبة=" + aspect;
                        check(layout.boxW > 0 && layout.boxH > 0, "صندوق موجب " + where);
                        check(
                                layout.boxW <= frame[0] + 0.01f,
                                "لا قصّ أفقي "
                                        + where
                                        + " boxW="
                                        + layout.boxW
                                        + " frame="
                                        + frame[0]);
                        check(
                                layout.boxH <= frame[1] + 0.01f,
                                "لا قصّ عمودي "
                                        + where
                                        + " boxH="
                                        + layout.boxH
                                        + " frame="
                                        + frame[1]);
                        float minSide = Math.min(layout.boxW, layout.boxH);
                        check(
                                layout.radius + layout.strokePx / 2f <= minSide / 2f + 0.01f,
                                "حلقة بسُمكها داخل الصندوق " + where);
                    }
                }
            }
        }
        checkEq(ClockDisplayLogic.STYLE_COUNT, 13, "الأشكال ثلاثة عشر");
    }

    /**
     * صفّ المرحلة: ثلاث رقائق متساوية تملأ العرض كله بفجوتين، فتظهر كاملة بلا قصّ في أي عرض،
     * وارتفاعها وكتلتها محجوزان ثابتان عند كل مقياس خط، وترجماتها موجودة في اللغات الست.
     */
    private static void testPhaseRowEqualChips() {
        checkEq(ClockCustomizeLayoutLogic.PHASE_CHIP_COUNT, 3, "ثلاث رقائق مرحلة");
        int[] rowWidths = {288, 328, 361, 420, 768};
        for (int row : rowWidths) {
            int chip = ClockCustomizeLayoutLogic.phaseChipWidthDp(row);
            int total = chip * 3 + ClockCustomizeLayoutLogic.PHASE_CHIP_GAP_DP * 2;
            check(total <= row, "رقائق كاملة داخل الصف عرض=" + row);
            check(row - total < 3, "رقائق متساوية تملأ الصف عرض=" + row + " باقي=" + (row - total));
            check(chip >= 88, "رقاقة واسعة بما يكفي عرض=" + row + " رقاقة=" + chip);
        }
        float[] fonts = {0.85f, 1.0f, 1.3f, 1.6f, 2.0f};
        int prevChip = 0;
        for (float font : fonts) {
            int chipH = ClockCustomizeLayoutLogic.phaseChipHeightDp(font);
            int blockH = ClockCustomizeLayoutLogic.phaseBlockHeightDp(font);
            check(chipH >= 48, "هدف لمس رقاقة خط=" + font);
            check(chipH >= prevChip, "ارتفاع رقاقة لا ينكمش مع الخط");
            prevChip = chipH;
            check(blockH > chipH, "كتلة مرحلة تسع العنوان والرقائق خط=" + font);
            // حتمية: تبديل مرحلة/لغة لا يغيّر الارتفاع
            checkEq(
                    ClockCustomizeLayoutLogic.phaseBlockHeightDp(font),
                    blockH,
                    "ارتفاع كتلة مرحلة ثابت خط=" + font);
        }
        String[] phases = {"تركيز", "استراحة قصيرة", "استراحة طويلة", "مرحلة المعاينة"};
        for (String phase : phases) {
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                String lang = I18n.LANGUAGES[i];
                check(I18n.hasTranslation(lang, phase), "ترجمة مرحلة " + lang + ": " + phase);
                check(
                        !I18n.translation(lang, phase).trim().isEmpty(),
                        "ترجمة مرحلة غير فارغة " + lang + ": " + phase);
            }
        }
    }

    /** مساحات محجوزة ثابتة العدد فلا تزحزح ما تحتها. */
    private static void testReservedSpaces() {
        checkEq(ClockCustomizeLayoutLogic.STYLE_NAME_LINES, 2, "اسم الشكل بسطرين محجوزين");
        check(ClockCustomizeLayoutLogic.CONTRAST_NOTE_LINES >= 2, "رسالة تباين محجوزة");
        check(ClockCustomizeLayoutLogic.HEX_ERROR_LINES >= 2, "خطأ HEX محجوز");
        check(ClockCustomizeLayoutLogic.TEMPLATE_ERROR_LINES >= 2, "خطأ قالب محجوز");
        // كل أسماء الأشكال مترجمة في اللغات الست فلا قصّ لغة
        for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
            String name = ClockDisplayLogic.styleNameAr(style);
            for (int i = 1; i < I18n.LANGUAGES.length; i++) {
                check(
                        I18n.hasTranslation(I18n.LANGUAGES[i], name),
                        "اسم شكل مترجم " + I18n.LANGUAGES[i] + ": " + name);
            }
        }
    }

    /** الميزانية المحجوزة قبل أول تخطيط تبقي الخيارات ظاهرة تحت الإطار الثابت دون أي تصغير لاحق. */
    private static void testOptionsStillVisible() {
        int[][] windows = {{360, 800}, {393, 873}, {412, 915}, {320, 640}};
        float[] fonts = {1.0f, 1.3f};
        for (int[] w : windows) {
            for (float font : fonts) {
                int[] frame = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(w[0], w[1], font);
                int options = w[1] - ClockCustomizeLayoutLogic.reservedDp(font) - frame[1];
                // نافذة عادية: الحد الأدنى المستهدف كاملاً؛
                // نافذة صغيرة بخط كبير: أرضية الإطار المقروءة
                // (72dp) تغلب، وتبقى الخيارات فوق هدف
                // الحارس بكثير دون أي تصغير لاحق للإطار
                int target =
                        w[1] >= 800
                                ? ClockCustomizeLayoutLogic.minOptionsDp(w[1])
                                : ClockCustomizeLayoutLogic.OPTIONS_GUARD_DP;
                check(
                        options >= target,
                        "خيارات ظاهرة تحت الإطار الثابت نافذة="
                                + w[0]
                                + "x"
                                + w[1]
                                + " خط="
                                + font
                                + " خيارات="
                                + options);
            }
        }
    }
}
