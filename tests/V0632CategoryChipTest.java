import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.CategoryIconLogic;
import io.github.asaso.mahami.DisplayLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لمسار A في 0.6.32: أيقونات تصنيف outline نحيفة بارزة بلا تعبئة ممتلئة (سماكة موحدة
 * رفيعة، تباين ٤٫٥:١ داكن/فاتح، مربعات مستقلة بفراغ وإطار نشط واضح)، وتناسق تلقائي لرقائق التصنيفات
 * وشارات البطاقة (حشوة تتجاوز انكماش الإطار بخلوص يتناسب مع الخط واللغة، ارتفاع/عرض تلقائيان، تصغير
 * خط محدود ثم قصّ بنقاط مع اسم كامل وصفاً/ضغطاً مطولاً) عبر اللغات الست وأسماء طويلة وخطوط كبيرة.
 * الرسم واللمس الفعليان على الجهاز فقط؛ هنا منطق نقي + فحص مصدر لمواضع التطبيق.
 */
public class V0632CategoryChipTest {
    private static int passed = 0;

    private static final String[] LANGS = {"ar", "en", "fr", "es", "tr", "ur"};
    private static final String[] LONG_NAMES = {
        "تصنيف المشاريع الدراسية والبحثية طويلة المدى",
        "Long-term study and research projects",
        "Projets d'études et de recherche à long terme",
        "Proyectos de estudio e investigación a largo plazo",
        "Uzun vadeli çalışma ve araştırma projeleri",
        "طویل مدتی مطالعہ اور تحقیقی منصوبے"
    };
    private static final float[] SCALES = {0.85f, 1.0f, 1.15f, 1.3f, 1.5f, 2.0f};
    private static final int[] SCREENS = {320, 360, 411, 600};

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testOutlineStroke();
        testContrastDarkLight();
        testTileAndFrame();
        testChipGeometryAllLangsScales();
        testBadgeGeometry();
        testLongNamesEllipsis();
        testCatalogAndDataPreserved();
        testSources();
        System.out.println("V0632CategoryChipTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testOutlineStroke() {
        check(CategoryIconLogic.STROKE_UNITS <= 1.15f, "خط outline نحيف فعلاً (كان ١٫٤٥)");
        check(CategoryIconLogic.STROKE_UNITS >= 0.95f, "الخط لا يرقّ حتى الاختفاء");
        // خلية منتقٍ ٤٤dp بعد انكماش مربعها
        float tile = 44f * (1f - 2f * CategoryIconLogic.TILE_INSET_FRACTION);
        float pickerStroke =
                CategoryIconLogic.strokeWidthPx(CategoryIconLogic.iconBoxPx(tile, true));
        float oldStroke = 1.45f * (tile * (1f - 0.19f * 2f)) / 24f;
        check(
                pickerStroke < oldStroke * 0.85f,
                "سماكة المنتقي أنحف بوضوح من 0.6.31: " + pickerStroke + " < " + oldStroke);
        check(pickerStroke >= 0.9f, "سماكة المنتقي بارزة لا شعرية: " + pickerStroke);
        // أصغر شارة بطاقة (شبكة ٢٢dp) تبقى مقروءة: القياس
        // بالبكسل على كثافة هاتف معتادة (أرضية ١٫١px في
        // strokeWidthPx تسيطر عند كثافة ١ الاصطناعية)
        float density = 2.625f;
        float badgeStrokePx =
                CategoryIconLogic.strokeWidthPx(CategoryIconLogic.iconBoxPx(22f * density, true));
        float pickerStrokePx =
                CategoryIconLogic.strokeWidthPx(CategoryIconLogic.iconBoxPx(tile * density, true));
        check(
                badgeStrokePx >= 1.5f && badgeStrokePx < pickerStrokePx,
                "سماكة الشارة الصغيرة مقروءة وأرفع من المنتقي: " + badgeStrokePx + "px");
        // سماكة موحدة: تتناسب مع الصندوق لا قفزات بين المواضع
        float[] sides = {22f, 24f, 26f, 28f, 32f, 36f, 44f};
        float prev = 0f;
        for (float side : sides) {
            float stroke = CategoryIconLogic.strokeWidthPx(CategoryIconLogic.iconBoxPx(side, true));
            check(stroke >= prev, "سماكة رتيبة عند " + side);
            prev = stroke;
        }
        // النقطة نقطة صغيرة لا كتلة ممتلئة
        check(
                CategoryIconLogic.DOT_RADIUS_UNITS < CategoryIconLogic.STROKE_UNITS
                        && CategoryIconLogic.DOT_RADIUS_UNITS <= 0.5f,
                "نقطة الأيقونة أصغر من وزن الخط");
    }

    private static void testContrastDarkLight() {
        check(CategoryIconLogic.MIN_INK_CONTRAST >= 4.5, "تباين حبر الخط النحيف ٤٫٥:١ على الأقل");
        int[] surfaces = {
            0xFFFFFFFF,
            0xFFF8FAFC,
            0xFFFEF3C7,
            0xFF111827,
            0xFF1F2937,
            0xFF000000,
            0xFF808080,
            0xFF6B7280
        };
        int[] extremes = {
            0xFFFFFFFF, 0xFF000000, 0xFFFFE600, 0xFFFEF9C3, 0xFF0B1220, 0xFF84CC16, 0xFFF9A8D4
        };
        for (int surface : surfaces) {
            for (String key : CategoryIconLogic.COLOR_KEYS) {
                int argb = CategoryIconLogic.colorArgb(key);
                int ink = CategoryIconLogic.readableInkArgb(argb, surface);
                int tile = CategoryIconLogic.tileBackgroundArgb(argb, surface);
                check(
                        BackgroundLogic.contrastRatio(ink, tile)
                                >= CategoryIconLogic.MIN_INK_CONTRAST - 0.01,
                        "تباين " + key + " على سطح " + Integer.toHexString(surface));
            }
            for (int argb : extremes) {
                int ink = CategoryIconLogic.readableInkArgb(argb, surface);
                int tile = CategoryIconLogic.tileBackgroundArgb(argb, surface);
                check(
                        BackgroundLogic.contrastRatio(ink, tile)
                                >= CategoryIconLogic.MIN_INK_CONTRAST - 0.01,
                        "تباين لون مخصص متطرف "
                                + Integer.toHexString(argb)
                                + " على سطح "
                                + Integer.toHexString(surface));
            }
        }
    }

    private static void testTileAndFrame() {
        float cell = 44f;
        float gap = 2f * cell * CategoryIconLogic.TILE_INSET_FRACTION;
        check(gap >= 6f && gap <= 10f, "فراغ واضح بين المربعات المستقلة: " + gap);
        check(cell - gap >= 34f, "المربع نفسه كبير مقروء");
        check(
                CategoryIconLogic.TILE_CORNER_FRACTION >= 0.18f
                        && CategoryIconLogic.TILE_CORNER_FRACTION <= 0.26f,
                "حواف ناعمة لا حادة ولا دائرية مفرطة");
        float tile = cell - gap;
        float frame = CategoryIconLogic.selectedFrameWidthPx(tile, 1f);
        float stroke = CategoryIconLogic.strokeWidthPx(CategoryIconLogic.iconBoxPx(tile, true));
        check(frame >= 2f && frame > stroke * 1.5f, "إطار نشط واضح أبرز من خط الأيقونة");
    }

    private static void testChipGeometryAllLangsScales() {
        for (String lang : LANGS) {
            boolean arabic = DisplayLogic.isArabicScriptLang(lang);
            check(
                    arabic == ("ar".equals(lang) || "ur".equals(lang)),
                    "اتجاه/خط " + lang + " معروف");
            int prevClearance = 0;
            int prevHeight = 0;
            for (float scale : SCALES) {
                int clearance =
                        CategoryIconLogic.textClearanceVDp(
                                CategoryIconLogic.CHIP_TEXT_SP, scale, lang);
                // الخلوص الفعلي بين الحروف والإطار: الحشوة
                // ناقص انكماش الإطار، موجب دائماً ويكبر مع الخط
                int actual =
                        CategoryIconLogic.chipPadVDp(scale, lang)
                                - CategoryIconLogic.CHIP_FRAME_INSET_V_DP;
                check(actual == clearance && actual >= 6, "خلوص رقاقة موجب " + lang + " @" + scale);
                check(clearance >= prevClearance, "خلوص لا ينقص مع الخط " + lang);
                prevClearance = clearance;
                if (arabic) {
                    check(
                            clearance
                                    >= CategoryIconLogic.textClearanceVDp(
                                            CategoryIconLogic.CHIP_TEXT_SP, scale, "en"),
                            "خلوص عربي/أردي أوسع لعلاماته " + lang);
                }
                for (boolean hasIcon : new boolean[] {true, false}) {
                    int minH = CategoryIconLogic.chipMinHeightDp(hasIcon, scale, lang);
                    int content =
                            CategoryIconLogic.textLineDp(
                                    CategoryIconLogic.CHIP_TEXT_SP, scale, lang);
                    if (hasIcon) {
                        content = Math.max(content, CategoryIconLogic.rowIconDp(24, scale));
                    }
                    int needed =
                            CategoryIconLogic.CHIP_FRAME_INSET_V_DP * 2 + content + clearance * 2;
                    check(
                            minH >= 48 && minH >= needed,
                            "ارتفاع رقاقة يستوعب محتواه داخل الإطار "
                                    + lang
                                    + " @"
                                    + scale
                                    + " icon="
                                    + hasIcon);
                    if (hasIcon) {
                        check(minH >= prevHeight, "ارتفاع لا ينقص مع الخط " + lang);
                        prevHeight = minH;
                    }
                }
                // أيقونة الصف تكبر بحدّ ولا تبتلع الرقاقة
                int icon = CategoryIconLogic.rowIconDp(24, scale);
                check(icon >= 24 && icon <= 30, "أيقونة رقاقة محدودة النمو @" + scale);
                check(
                        CategoryIconLogic.iconLabelGapDp(scale) >= 7
                                && CategoryIconLogic.iconLabelGapDp(scale) <= 10,
                        "فجوة أيقونة/اسم معقولة @" + scale);
                // سقف عرض الاسم: الرقاقة كلها داخل ٨٥٪ الشاشة
                for (int screen : SCREENS) {
                    int labelMax = CategoryIconLogic.chipLabelMaxWidthDp(screen, true, scale);
                    int total =
                            labelMax
                                    + CategoryIconLogic.chipPadStartDp(true)
                                    + CategoryIconLogic.chipPadEndDp()
                                    + icon
                                    + CategoryIconLogic.iconLabelGapDp(scale);
                    check(
                            labelMax >= 64
                                    && total
                                            <= Math.round(
                                                            screen
                                                                    * CategoryIconLogic
                                                                            .CHIP_MAX_SCREEN_FRACTION)
                                                    + 1,
                            "رقاقة داخل سقف الشاشة " + screen + " @" + scale);
                    check(
                            CategoryIconLogic.chipLabelMaxWidthDp(screen, false, scale) > labelMax,
                            "بلا أيقونة سقف اسم أوسع " + screen);
                }
            }
            check(
                    CategoryIconLogic.chipMinHeightDp(true, 2.0f, lang)
                            > CategoryIconLogic.chipMinHeightDp(true, 1.0f, lang),
                    "ارتفاع رقاقة يكبر فعلاً عند خط ضخم " + lang);
        }
        // قيم شاذة لا تكسر الهندسة
        check(
                CategoryIconLogic.chipPadVDp(Float.NaN, null)
                        > CategoryIconLogic.CHIP_FRAME_INSET_V_DP,
                "خط NaN/لغة فارغة آمنان");
        check(CategoryIconLogic.chipLabelMaxWidthDp(0, true, -1f) >= 64, "شاشة/خط شاذان آمنان");
    }

    private static void testBadgeGeometry() {
        for (String lang : LANGS) {
            for (float scale : SCALES) {
                for (boolean grid : new boolean[] {true, false}) {
                    int minH = CategoryIconLogic.badgeMinHeightDp(grid, scale, lang);
                    int icon = CategoryIconLogic.rowIconDp(grid ? 22 : 24, scale);
                    check(minH >= icon, "شارة تستوعب أيقونتها " + lang);
                    check(
                            minH
                                    >= CategoryIconLogic.textLineDp(
                                            CategoryIconLogic.BADGE_TEXT_SP, scale, lang),
                            "شارة تستوعب سطر اسمها " + lang);
                }
            }
            check(
                    CategoryIconLogic.badgeMinHeightDp(false, 2.0f, lang)
                            > CategoryIconLogic.badgeMinHeightDp(false, 1.0f, lang),
                    "ارتفاع شارة يكبر عند خط ضخم " + lang);
        }
    }

    private static void testLongNamesEllipsis() {
        for (int i = 0; i < LANGS.length; i++) {
            String lang = LANGS[i];
            String name = LONG_NAMES[i];
            for (float scale : SCALES) {
                int labelMax = CategoryIconLogic.chipLabelMaxWidthDp(360, true, scale);
                int est =
                        CategoryIconLogic.estimatedTextWidthDp(
                                name, CategoryIconLogic.CHIP_TEXT_SP, scale);
                check(est > 0, "تقدير عرض اسم " + lang);
                // اسم طويل جداً: قصّ بنقاط حتماً حتى بعد
                // تصغير الخط المحدود (الاسم الكامل وصفاً)
                String veryLong = name + " " + name + " " + name;
                check(
                        CategoryIconLogic.labelNeedsEllipsis(
                                veryLong, labelMax, CategoryIconLogic.CHIP_TEXT_SP, scale),
                        "اسم طويل جداً يُقصّ بنقاط " + lang + " @" + scale);
                // اسم قصير لا يُقصّ أبداً
                check(
                        !CategoryIconLogic.labelNeedsEllipsis(
                                "عمل", labelMax, CategoryIconLogic.CHIP_TEXT_SP, scale),
                        "اسم قصير كامل " + lang + " @" + scale);
            }
        }
        // تصغير الخط محدود: لا يهبط عن ~٧٢٪ من الحجم
        float minSp = DisplayLogic.autoSizeMinSp(CategoryIconLogic.CHIP_TEXT_SP);
        check(
                minSp >= CategoryIconLogic.CHIP_TEXT_SP * 0.72f
                        && minSp < CategoryIconLogic.CHIP_TEXT_SP,
                "تصغير خط الرقاقة محدود مقروء");
        // علامات التشكيل صفرية العرض في التقدير
        int plain = CategoryIconLogic.estimatedTextWidthDp("دراسة", 13f, 1f);
        int vocalized = CategoryIconLogic.estimatedTextWidthDp("دِرَاسَة", 13f, 1f);
        check(Math.abs(plain - vocalized) <= 1, "تشكيل لا يضخّم عرض الاسم التقديري");
        check(
                CategoryIconLogic.estimatedTextWidthDp(null, 13f, 1f) == 0
                        && CategoryIconLogic.estimatedTextWidthDp("", 13f, 1f) == 0,
                "اسم فارغ عرضه صفر");
    }

    private static void testCatalogAndDataPreserved() {
        check(
                CategoryIconLogic.ICON_KEYS.length == 22
                        && CategoryIconLogic.COLOR_KEYS.length == 12,
                "كتالوج الأيقونات/الألوان كما هو");
        // اختيار صريح محفوظ يبقى كما هو (بيانات المستخدم)
        java.util.Map<String, CategoryIconLogic.Style> styles =
                CategoryIconLogic.withStyle(
                        null,
                        CategoryIconLogic.KIND_CATEGORY,
                        "دراسة",
                        new CategoryIconLogic.Style("education", "blue", 5L),
                        5L);
        CategoryIconLogic.Resolved resolved =
                CategoryIconLogic.resolve(CategoryIconLogic.KIND_CATEGORY, "دراسة", styles);
        check(
                "education".equals(resolved.iconKey)
                        && "blue".equals(resolved.colorKey)
                        && resolved.explicitIcon
                        && resolved.explicitColor,
                "أيقونة/لون مختاران محفوظان");
        check(
                "education"
                        .equals(
                                CategoryIconLogic.inferIconKey(
                                        CategoryIconLogic.KIND_CATEGORY, "دراسة")),
                "استنتاج تلقائي كما هو");
    }

    private static void testSources() throws Exception {
        String base = "app/src/io/github/asaso/mahami/";
        String view = source(base + "CategoryIconView.java");
        check(
                view.contains("CategoryIconLogic.strokeWidthPx")
                        && view.contains("DOT_RADIUS_UNITS"),
                "رسم بسماكة/نقطة المنطق الموحدة");
        // لا تعبئة لجسم أيقونة: fillPaint للمربع والنقطة فقط
        int fillUses = view.split("fillPaint", -1).length - 1;
        check(fillUses <= 8, "تعبئة محدودة بالمربع/النقطة: " + fillUses);
        check(!view.contains("drawPath(path, fillPaint)"), "لا مسار أيقونة ممتلئ");

        String picker = source(base + "CategoryIconPicker.java");
        check(
                picker.contains("TILE_INSET_FRACTION")
                        && picker.contains("SHAPE_ROUNDED_SQUARE")
                        && picker.contains("dp(context, 44)"),
                "مربعات مستقلة بهدف لمس 44 في المنتقي");
        check(
                picker.contains("COMPLEX_UNIT_DIP") && picker.contains("setMaxLines(2)"),
                "علامة A ومعاينة لا تخرجان عن إطارهما");
        check(
                !picker.contains("setAlpha") && !picker.contains("setScaleX"),
                "لا تعتيم/تكبير في المنتقي");

        String main = source(base + "MainActivity.java");
        check(
                main.contains("chipPadVDp")
                        && main.contains("setPaddingRelative")
                        && main.contains("chipLabelMaxWidthDp")
                        && main.contains("chipMinHeightDp"),
                "رقاقة تصنيف بهندسة التناسق التلقائي");
        check(
                !main.contains("setPadding(dp(8), dp(6), dp(12), dp(6))"),
                "حشوة فيزيائية غير متماثلة زالت");
        check(
                main.contains("badgeMinHeightDp") && main.contains("setTooltipText(fullName)"),
                "شارة بطاقة بارتفاع تلقائي واسم كامل");
        check(
                main.contains("setOnLongClickListener")
                        && main.contains("Toast.makeText(MainActivity.this, t(category)"),
                "اسم رقاقة كامل بضغط مطول");

        String sections = source(base + "MainSections.java");
        check(
                sections.contains("chipPadVDp")
                        && sections.contains("setPaddingRelative")
                        && sections.contains("CHIP_FRAME_INSET_V_DP"),
                "رقائق فلترة بنفس هندسة التناسق");

        String drawer = source(base + "DrawerUi.java");
        check(
                drawer.contains("rowIconDp(32") && drawer.contains("textClearanceVDp"),
                "درج بأيقونة/حشوة متناسقة مع الخط");

        String organize = source(base + "OrganizeActivity.java");
        check(
                organize.contains("rowIconDp(") && organize.contains("iconLabelGapDp"),
                "تنظيم بأيقونة/فجوة متناسقة مع الخط");

        String logic = source(base + "CategoryIconLogic.java");
        check(!logic.contains("import android"), "منطق التناسق نقي بلا أندرويد");
    }
}
