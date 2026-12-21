import io.github.asaso.mahami.ClockCustomizeLayoutLogic;
import io.github.asaso.mahami.ClockCustomizeUi;

/**
 * اختبارات JVM لإصلاح ظهور خيارات «تخصيص الساعة يدوياً» 6.11-beta: ميزانية تخطيط تضمن ألا تنسحق
 * منطقة الخيارات القابلة للتمرير إلى ارتفاع صفر (كما ظهر على جهاز المستخدم في 6.10: معاينة ورقائق
 * مرحلة فقط وفراغ تحتها)، وسجلّ أقسام اللوحة الذي يدفع بنائها فلا يختفي قسم صامتاً.
 *
 * <p>حدود صريحة: اختبارات JVM الحالية لا تستطيع إنشاء شجرة عرض Android فعلية (android.jar للتجميع
 * فقط وبلا جهاز/ محاكي)، فلا تُقاس هنا ارتفاعات View حقيقية. بدلاً من ذلك يُفحص (1) منطق الميزانية
 * نفسه الذي تستخدمه الصفحة لحساب إطار المعاينة الثابت (0.6.19: لا تصغير مع لوحة المفاتيح ولا حارس
 * قياس يصغّر بعد التخطيط)، بمصفوفة نوافذ وخطوط وحواف، و(2) سجلّ الأقسام الذي يمرّ عليه
 * buildOptionsOnce قسماً قسماً فيبني كل قسم ويسجّله؛ حذف قسم من السجل أو إعادة ترتيبه يفشل هنا،
 * ومعرّف بلا بانٍ يرمي استثناء عند بناء اللوحة على الجهاز.
 */
public class V611ClockCustomizeLayoutTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(int actual, int expected, String name) {
        check(actual == expected, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testSectionsRegistry();
        testPreviewCapGuaranteesOptions();
        testOptionsViewportMatrix();
        testFrameInvariant();
        testDegenerateInputs();
        System.out.println("V611ClockCustomizeLayoutTest: " + passed + " فحصاً ناجحاً");
    }

    /** كل قسم خيارات حاضر في السجل مرة واحدة وبترتيبه. */
    private static void testSectionsRegistry() {
        String[] expected = {"note", "style", "geometry", "colors", "reset", "templates"};
        checkEq(ClockCustomizeUi.SECTION_IDS.length, expected.length, "عدد أقسام اللوحة");
        for (int i = 0; i < expected.length; i++) {
            check(
                    expected[i].equals(ClockCustomizeUi.SECTION_IDS[i]),
                    "قسم بترتيبه: " + expected[i]);
        }
        check(
                ClockCustomizeUi.sectionsComplete(ClockCustomizeUi.SECTION_IDS),
                "السجل الكامل مكتمل");
        // قسم مفقود (هندسة/ألوان/قوالب...) يُلتقط فوراً
        check(
                !ClockCustomizeUi.sectionsComplete(
                        new String[] {"note", "style", "colors", "reset", "templates"}),
                "غياب الهندسة يُكشف");
        check(
                !ClockCustomizeUi.sectionsComplete(
                        new String[] {"note", "style", "geometry", "reset", "templates"}),
                "غياب الألوان يُكشف");
        check(
                !ClockCustomizeUi.sectionsComplete(
                        new String[] {"note", "style", "geometry", "colors", "reset"}),
                "غياب القوالب يُكشف");
        check(
                !ClockCustomizeUi.sectionsComplete(
                        new String[] {
                            "note", "style", "geometry", "colors", "colors", "templates"
                        }),
                "تكرار قسم بدل إعادة الضبط يُكشف");
        check(!ClockCustomizeUi.sectionsComplete(null), "سجل فارغ مرفوض");
        check(!ClockCustomizeUi.sectionsComplete(new String[0]), "سجل خالٍ مرفوض");
    }

    /**
     * سقف المعاينة لا يلتهم النافذة: مع الميزانية المحجوزة يتبقى للخيارات حدّها الأدنى المستهدف على
     * النوافذ العادية، ولا يصل السقف صفراً أبداً.
     */
    private static void testPreviewCapGuaranteesOptions() {
        int[] windows = {560, 640, 720, 800, 850, 920, 1000};
        float[] fonts = {0.85f, 1.0f, 1.3f, 1.6f, 2.0f};
        for (int window : windows) {
            for (float font : fonts) {
                int reserved = ClockCustomizeLayoutLogic.reservedDp(font);
                int cap = ClockCustomizeLayoutLogic.previewCapDp(window, reserved);
                check(
                        cap >= ClockCustomizeLayoutLogic.PREVIEW_MIN_DP,
                        "إطار معاينة موجب نافذة=" + window + " خط=" + font);
                int share = Math.round(window * 0.30f);
                check(
                        cap <= Math.max(share, ClockCustomizeLayoutLogic.PREVIEW_MIN_DP),
                        "إطار لا يتجاوز حصته نافذة=" + window + " خط=" + font);
                int options = window - reserved - cap;
                check(
                        options > 0,
                        "خيارات بارتفاع موجب نافذة="
                                + window
                                + " خط="
                                + font
                                + " خيارات="
                                + options);
                if (window >= 720 && font <= 1.3f) {
                    check(
                            options >= ClockCustomizeLayoutLogic.minOptionsDp(window),
                            "حد الخيارات الأدنى محفوظ نافذة="
                                    + window
                                    + " خط="
                                    + font
                                    + " خيارات="
                                    + options);
                }
            }
        }
        // هاتف نموذجي طويل: خيارات واسعة ظاهرة فوراً
        int cap =
                ClockCustomizeLayoutLogic.previewCapDp(
                        850, ClockCustomizeLayoutLogic.reservedDp(1.0f));
        check(
                850 - ClockCustomizeLayoutLogic.reservedDp(1.0f) - cap >= 300,
                "نافذة 850 تترك خيارات >= 300dp");
        // 0.6.19: لا مدخل لوحة مفاتيح في الحساب أصلاً، فالإطار
        // نفسه قبل فتحها وبعده (الثبات مفصّل في اختبار 0.6.19)
    }

    /** ارتفاع الخيارات من مكوّنات مقاسة واقعية موجب دائماً. */
    private static void testOptionsViewportMatrix() {
        // سامسونج نموذجي: حالة 28 + تنقل 56، ترويسة 104،
        // معاينة بالسقف، مرحلة 56، فاصل 14
        int cap =
                ClockCustomizeLayoutLogic.previewCapDp(
                        850, ClockCustomizeLayoutLogic.reservedDp(1.0f));
        int options = ClockCustomizeLayoutLogic.optionsViewportDp(850, 28, 56, 104, cap, 56, 14);
        check(options >= 250, "خيارات ظاهرة بسخاء على هاتف نموذجي: " + options);
        // خط كبير 1.6 ونافذة أقصر وحواف أكبر
        int capBig =
                ClockCustomizeLayoutLogic.previewCapDp(
                        700, ClockCustomizeLayoutLogic.reservedDp(1.6f));
        int optionsBig =
                ClockCustomizeLayoutLogic.optionsViewportDp(700, 32, 64, 166, capBig, 78, 14);
        check(
                optionsBig >= ClockCustomizeLayoutLogic.OPTIONS_GUARD_DP,
                "خط كبير يبقي خيارات فوق هدف الحارس: " + optionsBig);
        // أفقي/نافذة مقسومة قصيرة: موجب ولو صغيراً
        int capShort =
                ClockCustomizeLayoutLogic.previewCapDp(
                        400, ClockCustomizeLayoutLogic.reservedDp(1.0f));
        int optionsShort =
                ClockCustomizeLayoutLogic.optionsViewportDp(400, 24, 24, 104, capShort, 56, 14);
        check(optionsShort > 0, "نافذة قصيرة تبقي خيارات موجبة: " + optionsShort);
    }

    /**
     * 0.6.19: الإطار حتمي من النافذة والخط فقط؛ إعادة الحساب بأي سياق آخر (شكل/مرحلة/لوحة مفاتيح لا
     * تدخل الحساب أصلاً) تعيد القيمة نفسها فلا قفز ولا اهتزاز.
     */
    private static void testFrameInvariant() {
        int[] a = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(393, 873, 1.0f);
        int[] b = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(393, 873, 1.0f);
        checkEq(a[0], b[0], "عرض إطار ثابت عند إعادة الحساب");
        checkEq(a[1], b[1], "ارتفاع إطار ثابت عند إعادة الحساب");
        checkEq(a[0], 361, "عرض الإطار = النافذة ناقص الهامشين");
        // تدوير: تكيّف متناسب مع الاتجاه الجديد وحده
        int[] land = ClockCustomizeLayoutLogic.fixedPreviewFrameDp(873, 393, 1.0f);
        check(land[0] > a[0] && land[1] < a[1], "تدوير يكيّف الإطار تناسبياً");
        check(land[1] >= ClockCustomizeLayoutLogic.PREVIEW_MIN_DP, "إطار أفقي لا ينهار");
    }

    /** مدخلات شاذة لا تعيد صفراً أو سالباً يكسر التخطيط. */
    private static void testDegenerateInputs() {
        check(
                ClockCustomizeLayoutLogic.previewCapDp(0, 0)
                        >= ClockCustomizeLayoutLogic.PREVIEW_MIN_DP,
                "نافذة صفر بسقف موجب");
        check(
                ClockCustomizeLayoutLogic.previewCapDp(-500, -100)
                        >= ClockCustomizeLayoutLogic.PREVIEW_MIN_DP,
                "قيم سالبة بسقف موجب");
        check(ClockCustomizeLayoutLogic.reservedDp(Float.NaN) > 0, "خط NaN بحجز موجب");
        check(
                ClockCustomizeLayoutLogic.reservedDp(99f)
                        == ClockCustomizeLayoutLogic.reservedDp(2.0f),
                "خط شاذ يُقيَّد للحد");
        checkEq(
                ClockCustomizeLayoutLogic.minOptionsDp(0),
                ClockCustomizeLayoutLogic.OPTIONS_MIN_DP,
                "حد خيارات أدنى مطلق");
        check(
                ClockCustomizeLayoutLogic.minOptionsDp(2000) <= 340,
                "حد خيارات لا يتضخم على شاشة عملاقة");
    }
}
