import io.github.asaso.mahami.DisplayLogic;

/**
 * اختبارات JVM لمسار C في 0.6.14: تباعد تلقائي بحسب اللغة وحجم الخط، منع انقسام الكلمات الطويلة
 * (فرنسية/تركية)، وعزل اتجاه الأرقام ووحدات dp و%.
 */
public class V614TextSpacingTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void eq(Object actual, Object expected, String name) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(
                    "فشل: " + name + " | متوقع=<" + expected + "> فعلي=<" + actual + ">");
        }
        passed++;
    }

    public static void main(String[] args) {
        // ---------- تباعد السطر بحسب اللغة والدور والخط ----------
        float arBody = DisplayLogic.lineSpacingMultiplier("ar", DisplayLogic.TEXT_BODY, 1.0f);
        float frBody = DisplayLogic.lineSpacingMultiplier("fr", DisplayLogic.TEXT_BODY, 1.0f);
        float trBody = DisplayLogic.lineSpacingMultiplier("tr", DisplayLogic.TEXT_BODY, 1.0f);
        float urBody = DisplayLogic.lineSpacingMultiplier("ur", DisplayLogic.TEXT_BODY, 1.0f);
        check(arBody > frBody, "عربي أوسع قيادة من فرنسي");
        check(urBody == arBody, "أردي كالعربي");
        check(trBody == frBody, "تركي كاللاتيني");
        check(
                DisplayLogic.lineSpacingMultiplier(null, DisplayLogic.TEXT_BODY, 1.0f) == arBody,
                "لغة فارغة = عربي افتراضي");
        check(
                DisplayLogic.lineSpacingMultiplier("ur-PK", DisplayLogic.TEXT_BODY, 1.0f) == arBody,
                "ur-PK تُقرأ أردية");
        float arLabel = DisplayLogic.lineSpacingMultiplier("ar", DisplayLogic.TEXT_LABEL, 1.0f);
        float arTitle = DisplayLogic.lineSpacingMultiplier("ar", DisplayLogic.TEXT_TITLE, 1.0f);
        check(arLabel < arTitle && arTitle < arBody, "تسمية أضيق من عنوان أضيق من نص");
        check(
                DisplayLogic.lineSpacingMultiplier("ar", DisplayLogic.TEXT_BODY, 1.69f) > arBody,
                "خط أكبر: قيادة أوسع قليلاً");
        check(
                DisplayLogic.lineSpacingMultiplier("fr", DisplayLogic.TEXT_LABEL, 0.8f) >= 1.0f,
                "لا قيادة تحت الطبيعي أبداً");
        check(
                DisplayLogic.lineSpacingMultiplier("ar", DisplayLogic.TEXT_BODY, 99f) <= 1.32f,
                "سقف قيادة عند خط شاذ");
        check(DisplayLogic.lineSpacingMultiplier("ar", 99, 1.0f) == arBody, "دور شاذ يعود للنص");

        // ---------- حشوة عمودية تكبر مع الخط ----------
        check(DisplayLogic.labelPadVDp(2, 11.5f, 1.0f, "ar") >= 4, "شارة: حشوة لا تقص العلامات");
        check(
                DisplayLogic.labelPadVDp(2, 11.5f, 1.69f, "ar")
                        > DisplayLogic.labelPadVDp(2, 11.5f, 1.0f, "ar"),
                "خط أكبر: حشوة عمودية أكبر");
        check(DisplayLogic.labelPadVDp(8, 15f, 0.8f, "fr") == 8, "لا تُنقص حشوة التصميم أبداً");
        check(DisplayLogic.labelPadVDp(6, 13f, 2.0f, "ar") <= 20, "سقف حشوة عند خط ضخم");
        check(DisplayLogic.scaledMarginDp(18, 1.0f) == 18, "هامش عادي بلا تغيير");
        check(
                DisplayLogic.scaledMarginDp(18, 1.69f) > 18
                        && DisplayLogic.scaledMarginDp(18, 99f) <= 26,
                "هامش يكبر مع الخط بسقف");

        // ---------- أطول كلمة ومنع الانقسام ----------
        check(DisplayLogic.longestWordLength("Statistiques") == 12, "كلمة فرنسية مفردة طويلة");
        check(DisplayLogic.longestWordLength("İstatistikler") == 13, "كلمة تركية مفردة طويلة");
        check(DisplayLogic.longestWordLength("مهامي اليوم") == 5, "أطول كلمة عربية");
        check(DisplayLogic.longestWordLength("Concentration!") == 13, "ترقيم طرفي لا يُحسب");
        check(
                DisplayLogic.longestWordLength(null) == 0
                        && DisplayLogic.longestWordLength("") == 0,
                "فارغ بلا كلمة");
        int frWord = DisplayLogic.longestWordWidthDp("Statistiques", 13.5f, 1.0f);
        check(frWord > 90, "عرض كلمة فرنسية يتجاوز ربع شاشة 360");
        check(
                DisplayLogic.longestWordWidthDp("Statistiques", 13.5f, 1.69f) > frWord,
                "خط أكبر: عرض كلمة أكبر");
        check(
                DisplayLogic.chipMinWidthDp("Statistiques", 1.0f)
                        >= DisplayLogic.longestWordWidthDp("Statistiques", 13f, 1.0f),
                "رقاقة تستوعب أطول كلمة كاملة");
        check(DisplayLogic.chipMinWidthDp(null, 1.0f) == 64, "رقاقة فارغة حد أدنى (توافق قديم)");
        check(
                DisplayLogic.chipMinWidthDp("نص اقتراح طويل جداً جداً جداً جداً", 2.0f) <= 280,
                "سقف عرض رقاقة (توافق قديم)");

        // ---------- تصغير تلقائي محدود ----------
        check(
                DisplayLogic.autoSizeMinSp(13.5f) < 13.5f
                        && DisplayLogic.autoSizeMinSp(13.5f) >= 10f,
                "تصغير تبويب ضمن حد مقروء");
        check(DisplayLogic.autoSizeMinSp(10f) == 10f, "لا تصغير تحت 10sp");
        check(DisplayLogic.autoSizeMinSp(0f) == 0f, "حجم صفر آمن");

        // ---------- عزل الوحدات ----------
        String lri = "\u2066", fsi = "\u2068", pdi = "\u2069";
        String nbsp = "\u00A0";
        eq(DisplayLogic.protectUnits("16dp"), lri + "16" + nbsp + "dp" + pdi, "16dp معزولة ملتصقة");
        eq(
                DisplayLogic.protectUnits("الهامش 16 dp اليوم"),
                "الهامش " + lri + "16" + nbsp + "dp" + pdi + " اليوم",
                "وحدة داخل جملة عربية");
        eq(DisplayLogic.protectUnits("85%"), lri + "85%" + pdi, "نسبة لاتينية معزولة");
        eq(DisplayLogic.protectUnits("85٪"), fsi + "85٪" + pdi, "نسبة عربية معزولة باتجاهها");
        eq(DisplayLogic.protectUnits("85 %"), lri + "85%" + pdi, "نسبة فرنسية بمسافة تلتصق");
        eq(DisplayLogic.protectUnits("1.5dp"), lri + "1.5" + nbsp + "dp" + pdi, "رقم عشري ووحدة");
        eq(DisplayLogic.protectUnits("١٦dp"), lri + "١٦" + nbsp + "dp" + pdi, "أرقام عربية ووحدة");
        String once = DisplayLogic.protectUnits("تباعد 100% و16dp");
        eq(DisplayLogic.protectUnits(once), once, "حماية آمنة التكرار");
        eq(DisplayLogic.protectUnits("%s٪"), "%s٪", "قالب %s لا يُمس");
        eq(DisplayLogic.protectUnits("abc16dp"), "abc16dp", "معرّف ملتصق بحروف لا يُمس");
        eq(DisplayLogic.protectUnits("16dpi"), "16dpi", "وحدة جزء من كلمة أطول لا تُمس");
        eq(DisplayLogic.protectUnits("v0.6.14"), "v0.6.14", "رقم إصدار بلا وحدة لا يُمس");
        eq(DisplayLogic.protectUnits("100%25"), "100%25", "ترميز URL لا يُمس");
        eq(DisplayLogic.protectUnits("عدد 42 مهمة"), "عدد 42 مهمة", "رقم بلا وحدة يبقى");
        eq(DisplayLogic.protectUnits(null), "", "null آمن");
        eq(DisplayLogic.protectUnits(""), "", "فارغ آمن");

        // ---------- قوالب آمنة ----------
        eq(DisplayLogic.numberUnit("16", "dp"), lri + "16" + nbsp + "dp" + pdi, "قالب رقم+dp");
        eq(DisplayLogic.numberUnit("85", "%"), lri + "85%" + pdi, "قالب نسبة");
        eq(DisplayLogic.numberUnit("85", "٪"), fsi + "85٪" + pdi, "قالب نسبة عربية");
        eq(DisplayLogic.isolateLtr("Google Drive"), lri + "Google Drive" + pdi, "عزل لاتيني");
        eq(
                DisplayLogic.isolateLtr(DisplayLogic.isolateLtr("x")),
                lri + "x" + pdi,
                "عزل آمن التكرار");
        eq(DisplayLogic.isolateAuto("مهمة 85%"), fsi + "مهمة 85%" + pdi, "عزل تلقائي الاتجاه");

        System.out.println("V614TextSpacingTest: " + passed + " checks passed");
    }
}
