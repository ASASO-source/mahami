import io.github.asaso.mahami.ClockCustomizeUi;

/**
 * اختبارات JVM لمنطق ثبات حركة تخصيص الساعة 6.10-beta: تعويض التمرير العمودي حول العنصر المتفاعل،
 * هدف إظهار الرقاقة المختارة أفقياً دون حركة إن كانت ظاهرة، وإطار المعاينة الثابت (حُدّث في 0.6.19:
 * كان ارتفاعاً يتبع نسبة الشكل، صار إطاراً ثابتاً من أبعاد النافذة وحدها). سلوك العناصر نفسها (عدم
 * إعادة البناء) بنيوي في ClockCustomizeUi ولا يُختبر على JVM.
 */
public class V610ScrollStabilityTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(int actual, int expected, String name) {
        check(actual == expected, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testScrollCompensation();
        testChipScrollTarget();
        testPreviewHeight();
        System.out.println("V610ScrollStabilityTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testScrollCompensation() {
        // لا إزاحة تخطيط: لا تعويض ولا قفز
        checkEq(ClockCustomizeUi.scrollCompensation(500, 500), 0, "ثبات الموضع بلا تعويض");
        // محتوى فوق العنصر نما 120px فدفعه لأسفل: مرّر بنفسها
        checkEq(
                ClockCustomizeUi.scrollCompensation(500, 620),
                120,
                "نمو فوق العنصر يعوَّض بتمرير مساوٍ");
        // محتوى فوقه انكمش: تعويض سالب يعيده لموضعه
        checkEq(
                ClockCustomizeUi.scrollCompensation(500, 380),
                -120,
                "انكماش فوق العنصر يعوَّض عكسياً");
    }

    private static void testChipScrollTarget() {
        // رقاقة ظاهرة كاملة داخل العرض: لا حركة إطلاقاً
        checkEq(
                ClockCustomizeUi.chipScrollTarget(100, 220, 0, 800, 8),
                -1,
                "رقاقة ظاهرة لا تُحرَّك");
        checkEq(
                ClockCustomizeUi.chipScrollTarget(900, 1020, 400, 800, 8),
                -1,
                "رقاقة ظاهرة بعد تمرير سابق لا تُحرَّك");
        // رقاقة بعد نهاية العرض: تمرير يكشف حافتها البعيدة
        checkEq(
                ClockCustomizeUi.chipScrollTarget(900, 1020, 0, 800, 8),
                228,
                "رقاقة يمين العرض تُكشف بحافتها");
        // رقاقة قبل بداية العرض (مرّر المستخدم بعيداً عنها)
        checkEq(
                ClockCustomizeUi.chipScrollTarget(100, 220, 600, 800, 8),
                92,
                "رقاقة قبل العرض يُمرَّر لبدايتها");
        // الهدف لا يقل عن صفر مهما صغرت الحواف
        checkEq(
                ClockCustomizeUi.chipScrollTarget(4, 120, 600, 800, 8),
                0,
                "هدف التمرير محصور بصفر");
        // رقاقة أعرض من العرض (خط كبير): تُكشف بدايتها
        checkEq(
                ClockCustomizeUi.chipScrollTarget(300, 1300, 0, 800, 8),
                292,
                "رقاقة أعرض من العرض تُكشف بدايتها");
        // عرض غير مقاس بعد: لا حركة
        checkEq(ClockCustomizeUi.chipScrollTarget(100, 220, 0, 0, 8), -1, "عرض صفر لا حركة");
    }

    private static void testPreviewHeight() {
        // 0.6.19: الإطار من النافذة وحدها، ثابت لكل الأشكال
        int[] frame = ClockCustomizeUi.fixedPreviewFrameDp(393, 873, 1.0f);
        checkEq(frame[0], 361, "عرض الإطار = النافذة ناقص الهامشين");
        check(frame[1] >= 160 && frame[1] <= 340, "ارتفاع الإطار محصور معقول: " + frame[1]);
        int[] again = ClockCustomizeUi.fixedPreviewFrameDp(393, 873, 1.0f);
        checkEq(again[0], frame[0], "إطار حتمي العرض");
        checkEq(again[1], frame[1], "إطار حتمي الارتفاع");
        // نافذة عريضة: سقف عرض، ونافذة صفر آمنة بلا قسمة
        check(ClockCustomizeUi.fixedPreviewFrameDp(1600, 900, 1.0f)[0] <= 420, "سقف عرض الإطار");
        check(ClockCustomizeUi.fixedPreviewFrameDp(0, 0, 1.0f)[1] >= 72, "نافذة صفر بإطار موجب");
    }
}
