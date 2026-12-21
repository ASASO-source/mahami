import io.github.asaso.mahami.DisplayLogic;

/**
 * اختبارات JVM لطبقة الحواف الموحّدة والتخطيط المرن (ما بعد 6.4-beta): حواف نظام سامسونج، قصّة
 * شاشة، لوحة مفاتيح، ترويسة بصفّين، حلقة تركيز، خلوص سفلي، وعرض رقائق عند خط كبير.
 */
public class InsetsLayoutTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        float d3 = 3f; // كثافة سامسونج نموذجية

        // أزرار تنقل سامسونج 56dp وشريط حالة 28dp: يُحترمان كاملين
        DisplayLogic.Insets samsung =
                DisplayLogic.unifiedInsets(84, 168, 0, 0, 0, 0, 0, 0, 0, 240, 0, 0, d3);
        check(samsung.top == 84, "علوي = شريط الحالة كاملاً");
        check(samsung.bottom == 168, "سفلي = أزرار التنقل كاملة");
        check(!samsung.imeVisible, "لا لوحة مفاتيح");

        // لا سقف يقتطع شريطاً حقيقياً كبيراً (كان 64/80dp)
        DisplayLogic.Insets big =
                DisplayLogic.unifiedInsets(300, 360, 0, 0, 0, 0, 0, 0, 0, 240, 0, 0, d3);
        check(big.top == 300 && big.bottom == 360, "لا سقف يقتطع حواف حقيقية");

        // قصّة شاشة جانبية أفقياً + علوية أكبر من شريط الحالة
        DisplayLogic.Insets cutout =
                DisplayLogic.unifiedInsets(60, 60, 0, 0, 90, 120, 30, 0, 0, 240, 0, 0, d3);
        check(cutout.top == 120, "القصّة العلوية تغلب الحالة");
        check(cutout.left == 90 && cutout.right == 30, "قصّة جانبية للتدوير الأفقي");

        // لوحة مفاتيح مفتوحة: السفلي = لوحتها لا شريط التنقل
        DisplayLogic.Insets ime =
                DisplayLogic.unifiedInsets(84, 168, 0, 0, 0, 0, 0, 0, 900, 240, 0, 0, d3);
        check(ime.bottom == 900, "سفلي = لوحة المفاتيح كاملة");
        check(ime.imeVisible, "لوحة ظاهرة فوق العتبة");

        // شريط إيماءات صغير لا يُعدّ لوحة مفاتيح
        DisplayLogic.Insets gesture =
                DisplayLogic.unifiedInsets(84, 48, 0, 0, 0, 0, 0, 0, 48, 240, 0, 0, d3);
        check(!gesture.imeVisible, "إيماءات ليست لوحة مفاتيح");
        check(gesture.bottom == 48, "سفلي إيماءات كما هو");

        // هوامش يدوية تُضاف فوق النظام (إصلاح العرض)
        DisplayLogic.Insets extra =
                DisplayLogic.unifiedInsets(84, 168, 0, 0, 0, 0, 0, 0, 0, 240, 4, 8, d3);
        check(extra.top == 84 + 12, "هامش علوي يدوي يضاف");
        check(extra.bottom == 168 + 24, "هامش سفلي يدوي يضاف");

        // قيم سالبة/شاذة لا تكسر ولا تنقص الحشوة
        DisplayLogic.Insets neg =
                DisplayLogic.unifiedInsets(
                        -50, -10, -5, -5, -1, -1, -1, -1, -100, 240, -20, 500, d3);
        check(neg.top == 0 && neg.left == 0 && neg.right == 0, "سالب يصبح صفراً");
        check(neg.bottom == 64 * 3, "هامش يدوي شاذ يُقيّد للحد");

        // ترويسة مهامي: 360dp + خمس أيقونات = صفّان دائماً
        check(DisplayLogic.headerNeedsTwoRows(360, 5, 1.0f), "360dp بخمس أيقونات: صفّان");
        check(DisplayLogic.headerNeedsTwoRows(360, 5, 1.3f), "خط كبير: صفّان");
        check(!DisplayLogic.headerNeedsTwoRows(800, 5, 1.0f), "أفقي واسع: صف واحد");
        check(!DisplayLogic.headerNeedsTwoRows(800, 5, 1.6f), "أفقي واسع خط كبير: صف واحد");
        check(
                DisplayLogic.headerNeedsTwoRows(320, 2, 1.6f),
                "ضيق جداً خط كبير: صفّان حتى بأيقونتين");

        // حلقة التركيز مرنة
        check(DisplayLogic.focusRingDp(360, 800) == 196, "عمودي واسع: قطر كامل");
        check(DisplayLogic.focusRingDp(360, 360) < 196, "ارتفاع صغير: قطر أصغر");
        check(DisplayLogic.focusRingDp(800, 360) <= 130, "أفقي: لا تبتلع الارتفاع");
        check(DisplayLogic.focusRingDp(200, 200) >= 120, "حد أدنى مقروء");

        // خلوص سفلي فوق قائمة وزر عائم
        int withFab = DisplayLogic.scrollBottomClearanceDp(true, 52, DisplayLogic.NAV_NORMAL);
        int noFab = DisplayLogic.scrollBottomClearanceDp(false, 52, DisplayLogic.NAV_NORMAL);
        check(withFab > noFab, "زر عائم يزيد الخلوص");
        check(
                noFab > DisplayLogic.navTabHeightDp(DisplayLogic.NAV_NORMAL),
                "خلوص فوق القائمة نفسها");
        check(
                DisplayLogic.scrollBottomClearanceDp(true, 72, DisplayLogic.NAV_LARGE) > withFab,
                "قائمة وزر أكبر: خلوص أكبر");

        // عرض رقائق/اقتراحات عند خط كبير
        check(DisplayLogic.chipMinWidthDp("+ مزوّد", 1.0f) >= 64, "«+ مزوّد» له عرض أدنى");
        check(
                DisplayLogic.chipMinWidthDp("+ مزوّد", 1.6f)
                        > DisplayLogic.chipMinWidthDp("+ مزوّد", 1.0f),
                "خط أكبر: رقاقة أعرض لا مقصوصة");
        check(DisplayLogic.chipMinWidthDp(null, 1.0f) == 64, "نص فارغ: حد أدنى");
        check(
                DisplayLogic.chipMinWidthDp("نص اقتراح طويل جداً جداً جداً جداً", 2.0f) <= 280,
                "سقف عرض معقول");

        // إصلاح العرض يبقى داخل حدود الحواف الموحّدة
        DisplayLogic.Settings fix = DisplayLogic.fixDisplay();
        DisplayLogic.Insets fixed =
                DisplayLogic.unifiedInsets(
                        84, 168, 0, 0, 0, 0, 0, 0, 0, 240, fix.extraTopDp, fix.extraBottomDp, d3);
        check(fixed.top > 84 && fixed.bottom > 168, "إصلاح العرض يضيف هامش أمان فوق النظام");
        check(
                fix.fontScale < 1.0f && fix.density == DisplayLogic.DENSITY_COMPACT,
                "إصلاح العرض: خط وكثافة أخف");

        System.out.println("InsetsLayoutTest: " + passed + " اختباراً ناجحاً");
    }
}
