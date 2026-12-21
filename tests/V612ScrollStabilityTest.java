import io.github.asaso.mahami.ScrollStabilityLogic;

import java.util.Arrays;
import java.util.List;

/**
 * اختبارات JVM لثبات التمرير الشامل 6.12-beta: حفظ/استعادة موضع التمرير بمرساة أعلى الشاشة، تعويض
 * إزاحة النمو والانكماش فوق المرساة، تدرّج الإزاحة داخل مرساة تغيّر ارتفاعها، عكس الصفوف الأفقية
 * عند انعكاس الاتجاه، وسجل حالة الأقسام القابلة للطي وترميز الحالة المحفوظة.
 *
 * <p>حدود صريحة: سلوك View نفسه (هيكل ثابت لا يُستبدل، استعادة قبل الرسم، حجب تركيز مؤقت) بنيوي في
 * ScrollStabilityLogic والشاشات ولا يُقاس على JVM بلا جهاز؛ المُختبَر هنا هو كل الحساب الذي يقرّر
 * موضع الاستعادة.
 */
public class V612ScrollStabilityTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkEq(int actual, int expected, String name) {
        check(actual == expected, name + ": " + actual + " != " + expected);
    }

    public static void main(String[] args) {
        testClampAndMax();
        testChooseAnchor();
        testScaledOffset();
        testRestoreTarget();
        testCompensation();
        testMirrorHorizontal();
        testSectionState();
        testEncoding();
        System.out.println("V612ScrollStabilityTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testClampAndMax() {
        checkEq(ScrollStabilityLogic.maxScroll(2000, 800), 1200, "أقصى تمرير");
        checkEq(ScrollStabilityLogic.maxScroll(500, 800), 0, "محتوى أقصر من المنفذ لا تمرير");
        checkEq(ScrollStabilityLogic.maxScroll(2000, 0), 2000, "منفذ صفري آمن");
        checkEq(ScrollStabilityLogic.clampScroll(-50, 2000, 800), 0, "سالب يُحصر بصفر");
        checkEq(ScrollStabilityLogic.clampScroll(5000, 2000, 800), 1200, "زائد يُحصر بالأقصى");
        checkEq(ScrollStabilityLogic.clampScroll(700, 2000, 800), 700, "داخل الحدود كما هو");
    }

    private static void testChooseAnchor() {
        int[] tops = {0, 300, 700, 1500};
        int[] bottoms = {300, 700, 1500, 2000};
        checkEq(
                ScrollStabilityLogic.chooseAnchor(tops, bottoms, 0),
                0,
                "عند الأعلى المرساة أول عنصر");
        checkEq(
                ScrollStabilityLogic.chooseAnchor(tops, bottoms, 299),
                0,
                "آخر بكسل من الأول مرساته الأول");
        checkEq(
                ScrollStabilityLogic.chooseAnchor(tops, bottoms, 300),
                1,
                "حدّ العنصر تماماً مرساته التالي");
        checkEq(
                ScrollStabilityLogic.chooseAnchor(tops, bottoms, 1000),
                2,
                "داخل بطاقة كبيرة مرساتها هي");
        checkEq(
                ScrollStabilityLogic.chooseAnchor(tops, bottoms, 2000),
                -1,
                "بعد آخر عنصر لا مرساة");
        checkEq(ScrollStabilityLogic.chooseAnchor(new int[0], new int[0], 100), -1, "عمود فارغ");
        checkEq(ScrollStabilityLogic.chooseAnchor(null, null, 100), -1, "مدخل فارغ آمن");
        // فجوة/هامش بين عنصرين: المرساة أول ظاهر تحت الموضع
        int[] gapTops = {0, 400};
        int[] gapBottoms = {300, 900};
        checkEq(
                ScrollStabilityLogic.chooseAnchor(gapTops, gapBottoms, 350),
                1,
                "في فجوة المرساة التالي");
    }

    private static void testScaledOffset() {
        checkEq(ScrollStabilityLogic.scaledOffset(200, 800, 800), 200, "ارتفاع ثابت إزاحة ثابتة");
        checkEq(
                ScrollStabilityLogic.scaledOffset(200, 800, 400),
                100,
                "انكماش للنصف يدرّج الإزاحة للنصف");
        checkEq(
                ScrollStabilityLogic.scaledOffset(200, 400, 800),
                400,
                "نمو للضعف يدرّج الإزاحة للضعف");
        checkEq(
                ScrollStabilityLogic.scaledOffset(700, 800, 300),
                263,
                "إزاحة عميقة داخل مرساة منكمشة تبقى داخلها");
        check(
                ScrollStabilityLogic.scaledOffset(700, 800, 300) <= 300,
                "الإزاحة لا تتجاوز قاع المرساة الجديد");
        checkEq(
                ScrollStabilityLogic.scaledOffset(-40, 800, 400),
                -40,
                "إزاحة فجوة سالبة تبقى كما هي");
        checkEq(ScrollStabilityLogic.scaledOffset(0, 800, 400), 0, "صفر يبقى صفراً");
        checkEq(ScrollStabilityLogic.scaledOffset(200, 0, 400), 200, "ارتفاع قديم صفري آمن");
    }

    private static void testRestoreTarget() {
        // عمود إعدادات: ترويسة + أقسام وبطاقات
        int[] tops = {0, 100, 160, 900, 960, 2400};
        int[] bottoms = {100, 160, 900, 960, 2400, 3200};
        // عند الأعلى يبقى أعلى مهما تغيّر المحتوى
        checkEq(
                ScrollStabilityLogic.restoreTarget(0, 0, 0, 100, 6, tops, bottoms, 3200, 800),
                0,
                "الأعلى يبقى أعلى");
        // لا تغيّر: الاستعادة هي الموضع نفسه تماماً
        checkEq(
                ScrollStabilityLogic.restoreTarget(1200, 4, 240, 1440, 6, tops, bottoms, 3200, 800),
                1200,
                "بلا تغيّر لا حركة إطلاقاً");
        // نمو فوق المرساة 150px (قسم توسّع): التمرير يعوّضها
        int[] grownTops = {0, 100, 160, 1050, 1110, 2550};
        int[] grownBottoms = {100, 160, 1050, 1110, 2550, 3350};
        checkEq(
                ScrollStabilityLogic.restoreTarget(
                        1200, 4, 240, 1440, 6, grownTops, grownBottoms, 3350, 800),
                1350,
                "نمو فوق المرساة يعوَّض فتبقى ثابتة بصرياً");
        // انكماش فوق المرساة (طيّ/حذف سطر): تعويض عكسي
        int[] shrunkTops = {0, 100, 160, 700, 760, 2200};
        int[] shrunkBottoms = {100, 160, 700, 760, 2200, 3000};
        checkEq(
                ScrollStabilityLogic.restoreTarget(
                        1200, 4, 240, 1440, 6, shrunkTops, shrunkBottoms, 3000, 800),
                1000,
                "انكماش فوق المرساة يعوَّض عكسياً");
        // المرساة نفسها انكمشت (خط أصغر): إزاحة مدرّجة
        int[] smallTops = {0, 100, 160, 900, 960, 1680};
        int[] smallBottoms = {100, 160, 900, 960, 1680, 2400};
        checkEq(
                ScrollStabilityLogic.restoreTarget(
                        1200, 4, 240, 1440, 6, smallTops, smallBottoms, 2400, 800),
                1080,
                "مرساة منكمشة: نفس الموضع النسبي داخلها");
        // تغيّر عدد العناصر (حذف بطاقة): موضع مطلق محصور
        int[] fewerTops = {0, 100, 160, 900, 960};
        int[] fewerBottoms = {100, 160, 900, 960, 2400};
        checkEq(
                ScrollStabilityLogic.restoreTarget(
                        1200, 4, 240, 1440, 6, fewerTops, fewerBottoms, 2400, 800),
                1200,
                "عدد عناصر متغيّر: موضع مطلق لا مرساة خاطئة");
        // محتوى صار قصيراً: حصر عند القاع لا فراغ
        checkEq(
                ScrollStabilityLogic.restoreTarget(
                        1200, 4, 240, 1440, 6, fewerTops, fewerBottoms, 1500, 800),
                700,
                "محتوى قصير يُحصر عند قاعه");
        // مرساة غير صالحة: موضع مطلق محصور
        checkEq(
                ScrollStabilityLogic.restoreTarget(1200, -1, 0, 0, 6, tops, bottoms, 3200, 800),
                1200,
                "بلا مرساة موضع مطلق");
        // فجوة فوق المرساة: الإزاحة السالبة تُحفظ
        checkEq(
                ScrollStabilityLogic.restoreTarget(930, 4, -30, 1440, 6, tops, bottoms, 3200, 800),
                930,
                "موضع في فجوة يعود كما هو");
    }

    private static void testCompensation() {
        checkEq(
                ScrollStabilityLogic.compensatedTarget(1000, 900, 900, 3200, 800),
                1000,
                "مرساة ثابتة لا تعويض");
        checkEq(
                ScrollStabilityLogic.compensatedTarget(1000, 900, 1050, 3350, 800),
                1150,
                "نمو فوق المرساة يحرّك التمرير معها");
        checkEq(
                ScrollStabilityLogic.compensatedTarget(1000, 900, 700, 3000, 800),
                800,
                "انكماش فوق المرساة يعيد التمرير معها");
        checkEq(
                ScrollStabilityLogic.compensatedTarget(100, 900, 0, 3200, 800),
                0,
                "تعويض لا ينزل تحت الصفر");
        checkEq(
                ScrollStabilityLogic.compensatedTarget(2300, 900, 1200, 3200, 800),
                2400,
                "تعويض لا يتجاوز قاع المحتوى");
    }

    private static void testMirrorHorizontal() {
        checkEq(
                ScrollStabilityLogic.mirrorHorizontal(0, 600),
                600,
                "بداية RTL تصبح نهاية LTR والعكس");
        checkEq(ScrollStabilityLogic.mirrorHorizontal(600, 600), 0, "الطرف الآخر ينعكس للصفر");
        checkEq(
                ScrollStabilityLogic.mirrorHorizontal(250, 600),
                350,
                "موضع أوسط ينعكس حول المنتصف");
        checkEq(ScrollStabilityLogic.mirrorHorizontal(100, 0), 0, "صف بلا فائض لا حركة");
        checkEq(ScrollStabilityLogic.mirrorHorizontal(900, 600), 0, "موضع خارج الحدود يُحصر");
    }

    private static void testSectionState() {
        ScrollStabilityLogic.SectionState state = new ScrollStabilityLogic.SectionState();
        check(state.isExpanded("المظهر", true), "افتراضي مفتوح عند أول ظهور");
        check(!state.isExpanded("متقدم", false), "افتراضي مطوي عند أول ظهور");
        check(!state.toggle("المظهر", true), "طيّ قسم مفتوح");
        check(!state.isExpanded("المظهر", true), "الطيّ يغلب الافتراضي");
        check(state.toggle("المظهر", true), "فتح قسم مطوي");
        state.setExpanded("أشكال ساعة التركيز (6.11)", false);
        state.setExpanded("المزامنة والنسخ", true);
        checkEq(state.size(), 3, "ثلاثة أقسام مسجلة");

        // حفظ/استعادة كاملة عبر إعادة إنشاء، بمفاتيح عربية
        ScrollStabilityLogic.SectionState restored = new ScrollStabilityLogic.SectionState();
        restored.decode(state.encode());
        check(restored.isExpanded("المظهر", false), "قسم مفتوح يعود مفتوحاً");
        check(!restored.isExpanded("أشكال ساعة التركيز (6.11)", true), "قسم مطوي يعود مطوياً");
        check(restored.isExpanded("المزامنة والنسخ", false), "قسم ثالث يعود كما كان");
        check(restored.isExpanded("غير مسجل", true), "غير المسجل يأخذ افتراضيه بعد الاستعادة");

        // مدخلات فاسدة لا تُسقط السجل ولا ترمي
        ScrollStabilityLogic.SectionState broken = new ScrollStabilityLogic.SectionState();
        broken.decode(null);
        checkEq(broken.size(), 0, "فك فارغ آمن");
        broken.decode("بلا فواصل إطلاقاً");
        checkEq(broken.size(), 0, "سجل فاسد يُتجاهل");
        broken.setExpanded(null, true);
        broken.setExpanded("", true);
        checkEq(broken.size(), 0, "مفاتيح فارغة لا تُسجل");
    }

    private static void testEncoding() {
        List<String> keys = Arrays.asList("حسب الحالة", "قيد التنفيذ", "مكتملة");
        List<String> back = ScrollStabilityLogic.decodeKeys(ScrollStabilityLogic.encodeKeys(keys));
        check(back.equals(keys), "ترميز مفاتيح عربية ذهاباً وإياباً");
        check(ScrollStabilityLogic.decodeKeys(null).isEmpty(), "فك مفاتيح فارغ آمن");
        check(ScrollStabilityLogic.decodeKeys("").isEmpty(), "فك مفاتيح خالٍ آمن");
        checkEq(ScrollStabilityLogic.encodeKeys(null).length(), 0, "ترميز قائمة فارغة");

        int[] positions = {0, 420, 1350, 60};
        int[] backPos = ScrollStabilityLogic.decodeInts(ScrollStabilityLogic.encodeInts(positions));
        check(Arrays.equals(positions, backPos), "مواضع صفوف أفقية ذهاباً وإياباً");
        checkEq(ScrollStabilityLogic.decodeInts(null).length, 0, "فك مواضع فارغ آمن");
        int[] partial = ScrollStabilityLogic.decodeInts("10,فساد,30");
        checkEq(partial.length, 2, "قيمة فاسدة تُتخطى وحدها");
        checkEq(partial[0], 10, "قيمة قبل الفاسدة تبقى");
        checkEq(partial[1], 30, "قيمة بعد الفاسدة تبقى");
    }
}
