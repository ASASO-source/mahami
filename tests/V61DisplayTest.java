import io.github.asaso.mahami.DisplayLogic;

/**
 * اختبارات JVM لمنطق المظهر والشاشة 6.1-beta: حدود آمنة، هوامش نظام، عرض كانبان، كثافة/زوايا، إصلاح
 * عرض ووضع آمن.
 */
public class V61DisplayTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        // الافتراضيات سليمة داخل الحدود
        DisplayLogic.Settings d = DisplayLogic.defaults();
        DisplayLogic.Settings c = DisplayLogic.clamp(d);
        check(c.fontScale == 1.0f, "خط افتراضي 1.0");
        check(c.density == DisplayLogic.DENSITY_MEDIUM, "كثافة متوسطة افتراضياً");
        check(c.navLabels, "تسميات القائمة ظاهرة افتراضياً");
        check(c.extraBottomDp == 0 && c.extraTopDp == 0, "لا هوامش إضافية افتراضياً");
        check(c.fabVisible && c.fabSizeDp == 52, "زر عائم ظاهر 52");
        check(c.kanbanMode == DisplayLogic.KANBAN_HORIZONTAL, "كانبان أفقي افتراضياً");

        // تقييد قيم متطرفة/فاسدة
        DisplayLogic.Settings wild = new DisplayLogic.Settings();
        wild.fontScale = 5f;
        wild.density = 99;
        wild.cornerDp = -50;
        wild.spacingPct = 500;
        wild.navSize = -3;
        wild.extraBottomDp = 500;
        wild.extraTopDp = -20;
        wild.fabSizeDp = 500;
        wild.fabSide = 7;
        wild.direction = 42;
        wild.kanbanMode = 9;
        wild.accent = 99;
        DisplayLogic.Settings w = DisplayLogic.clamp(wild);
        check(w.fontScale == 1.3f, "خط يُقيّد لـ1.3");
        check(w.density == 2, "كثافة تُقيّد للحد");
        check(w.cornerDp == 0, "زوايا تُقيّد لصفر");
        check(w.spacingPct == 140, "تباعد يُقيّد لـ140");
        check(w.navSize == 0, "حجم قائمة يُقيّد");
        check(w.extraBottomDp == 64, "هامش سفلي أقصى 64");
        check(w.extraTopDp == 0, "هامش علوي لا سالب");
        check(w.fabSizeDp == 72, "زر عائم أقصى 72");
        check(w.fabSide == 1, "موضع زر يُقيّد");
        check(w.direction == 2, "اتجاه يُقيّد");
        check(w.kanbanMode == 1, "وضع كانبان يُقيّد");
        check(w.accent == 7, "لون يُقيّد");

        DisplayLogic.Settings far = new DisplayLogic.Settings();
        far.spacingPct = 100000;
        check(DisplayLogic.clamp(far).spacingPct == 100, "قيمة فاسدة بعيدة تعود للافتراضي");
        DisplayLogic.Settings nan = new DisplayLogic.Settings();
        nan.fontScale = Float.NaN;
        check(DisplayLogic.clamp(nan).fontScale == 1.0f, "NaN يعود للافتراضي");
        check(DisplayLogic.clamp(null).fontScale == 1.0f, "null يعطي افتراضياً");

        // إصلاح العرض محافظ
        DisplayLogic.Settings fix = DisplayLogic.fixDisplay();
        check(fix.fontScale < 1.0f, "إصلاح: خط أصغر");
        check(fix.density == DisplayLogic.DENSITY_COMPACT, "إصلاح: كثافة مدمجة");
        check(fix.extraBottomDp > 0, "إصلاح: هامش سفلي إضافي");
        check(fix.extraTopDp > 0, "إصلاح: هامش علوي إضافي");
        check(fix.headerCompact, "إصلاح: ترويسة مضغوطة");
        check(fix.kanbanMode == DisplayLogic.KANBAN_VERTICAL, "إصلاح: كانبان عمودي بلا قص");
        check(DisplayLogic.clamp(fix).fontScale == fix.fontScale, "إصلاح داخل الحدود");

        // هوامش النظام: أزرار سامسونج 48dp بكثافة 3 = 144px
        check(DisplayLogic.bottomInsetPx(144, 240, 0, 3f) == 144, "هامش سفلي = شريط النظام كاملاً");
        check(DisplayLogic.bottomInsetPx(144, 240, 8, 3f) == 168, "هامش يدوي يضاف فوق النظام");
        check(DisplayLogic.bottomInsetPx(3000, 240, 0, 3f) == 240, "سقف يمنع بلع الشاشة");
        check(DisplayLogic.bottomInsetPx(-10, 240, 0, 3f) == 0, "سالب النظام يصبح صفراً");
        check(DisplayLogic.topInsetPx(72, 192, 4, 3f) == 84, "علوي: حالة + يدوي");
        check(DisplayLogic.topInsetPx(0, 192, 0, 3f) == 0, "علوي صفر");
        check(DisplayLogic.bottomInsetPx(60, 240, 64, 2f) == 188, "أقصى هامش يدوي محسوب");

        // عرض عمود الكانبان
        int w360 = DisplayLogic.kanbanColumnWidthDp(360, 32);
        check(w360 >= 200 && w360 <= 280, "عمود 360 ضمن المدى: " + w360);
        check(w360 < 360 - 32, "يظهر طرف العمود التالي");
        check(DisplayLogic.kanbanColumnWidthDp(800, 32) == 280, "شاشة واسعة: حد أقصى 280");
        check(DisplayLogic.kanbanColumnWidthDp(280, 32) <= 248, "شاشة ضيقة: لا يتجاوز المتاح");
        check(DisplayLogic.kanbanColumnWidthDp(0, 32) >= 160, "عرض صفر لا يكسر الحساب");

        // كثافة وزوايا
        check(
                DisplayLogic.scaledPadding(12, DisplayLogic.DENSITY_COMPACT, 100) < 12,
                "مدمجة تصغّر الحشوة");
        check(
                DisplayLogic.scaledPadding(12, DisplayLogic.DENSITY_COMFY, 100) > 12,
                "مريحة تكبّر الحشوة");
        check(
                DisplayLogic.scaledPadding(12, DisplayLogic.DENSITY_MEDIUM, 100) == 12,
                "متوسطة تبقي الحشوة");
        check(
                DisplayLogic.scaledPadding(1, DisplayLogic.DENSITY_COMPACT, 70) >= 2,
                "حد أدنى للحشوة");
        check(DisplayLogic.scaledCorner(16, 16) == 16, "زوايا افتراضية");
        check(DisplayLogic.scaledCorner(16, 0) == 0, "زوايا حادة عند صفر");
        check(DisplayLogic.scaledCorner(999, 0) == 999, "الدائري يبقى دائرياً");
        check(DisplayLogic.scaledCorner(14, 28) == 25, "زوايا أكبر تتناسب");

        // قائمة سفلية وزر عائم
        check(
                DisplayLogic.navTabHeightDp(DisplayLogic.NAV_COMPACT) >= 44,
                "تبويب صغير لا يقل عن هدف لمس معقول");
        check(
                DisplayLogic.navTabHeightDp(DisplayLogic.NAV_LARGE)
                        > DisplayLogic.navTabHeightDp(DisplayLogic.NAV_NORMAL),
                "كبيرة أطول من عادية");
        check(
                DisplayLogic.listBottomClearanceDp(true, 52) > 52,
                "خلوص القائمة أكبر من الزر العائم");
        check(DisplayLogic.listBottomClearanceDp(false, 52) == 24, "بلا زر عائم خلوص صغير");
        check(
                DisplayLogic.fabBottomMarginDp(DisplayLogic.NAV_NORMAL)
                        > DisplayLogic.navTabHeightDp(DisplayLogic.NAV_NORMAL),
                "الزر العائم فوق القائمة السفلية");

        // اتجاه
        check(DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, false), "عربي RTL تلقائياً");
        check(!DisplayLogic.isRtl(DisplayLogic.DIR_AUTO, true), "إنجليزي LTR تلقائياً");
        check(DisplayLogic.isRtl(DisplayLogic.DIR_RTL, true), "فرض RTL");
        check(!DisplayLogic.isRtl(DisplayLogic.DIR_LTR, false), "فرض LTR");

        System.out.println("V61DisplayTest: " + passed + " اختباراً ناجحاً");
    }
}
