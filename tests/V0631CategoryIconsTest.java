import io.github.asaso.mahami.BackgroundLogic;
import io.github.asaso.mahami.CategoryIconLogic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * اختبارات JVM لصقل أيقونات التصنيف (0.6.31): خط أنحف من ١٫٩ وحدة شبكة مع صندوق أكبر، تباين حبر ٤:١
 * على خلفية المربع في الثيمين ولألوان متطرفة، هندسة مربعات المنتقي (انكماش/فراغ/زوايا/إطار نشط
 * قوي)، وثبات الكتالوج (٢٢ أيقونة و١٢ لوناً واستنتاج/افتراضي). الرسم واللمس الفعليان على الجهاز
 * فقط؛ هنا منطق نقي + فحص مصدر يثبت غياب التعتيم/التكبير وemoji عن المنتقي والعرض.
 */
public class V0631CategoryIconsTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        testStrokeThinnerButReadable();
        testContrastStronger();
        testTileGeometry();
        testCatalogUnchanged();
        testSources();
        System.out.println("V0631CategoryIconsTest: " + passed + " فحصاً ناجحاً");
    }

    private static void testStrokeThinnerButReadable() {
        check(CategoryIconLogic.STROKE_UNITS < 1.9f, "الخط أنحف من ١٫٩ السابقة");
        // 0.6.32: نُحّف أكثر إلى ~١٫٠٥ بطلب الجهاز (outline
        // بارز بتباين ٤٫٥:١)؛ الحد الأدنى الجديد ٠٫٩٥
        check(CategoryIconLogic.STROKE_UNITS >= 0.95f, "الخط لا يرقّ حتى الاختفاء");
        check(
                CategoryIconLogic.PAD_FRACTION < 0.23f
                        && CategoryIconLogic.PAD_FRACTION_NONE < 0.10f,
                "حشوة أقل = صندوق أيقونة أكبر يعوّض النحافة");
        // أحجام العرض الفعلية: شارة ٢٢، رقاقة ٢٤، تنظيم ٢٨،
        // درج ٣٢، خلية منتقٍ ٤٤ (بكثافة ١ للقياس بـ dp)
        float[] sizes = {22f, 24f, 28f, 32f, 44f};
        float prevStroke = 0f;
        for (float side : sizes) {
            float box = CategoryIconLogic.iconBoxPx(side, true);
            float stroke = CategoryIconLogic.strokeWidthPx(box);
            float oldBox = side * (1f - 0.23f * 2f);
            float oldStroke = Math.max(1.2f, 1.9f * oldBox / 24f);
            check(box > oldBox, "صندوق أكبر عند " + side);
            check(
                    stroke < oldStroke,
                    "سماكة مطلقة أنحف عند " + side + " (" + stroke + " < " + oldStroke + ")");
            check(stroke >= 0.75f, "سماكة لا تختفي عند " + side);
            // لا تنقص مع الحجم (الحد الأدنى ١٫١px يسطّح أصغر
            // حجمين عند كثافة ١ فقط؛ على الأجهزة الكثافة أعلى)
            check(stroke >= prevStroke, "السماكة لا تنقص مع الحجم عند " + side);
            prevStroke = stroke;
        }
        // بلا خلفية (رقاقة ملوّنة) الصندوق أوسع من ذي الخلفية
        check(
                CategoryIconLogic.iconBoxPx(24f, false) > CategoryIconLogic.iconBoxPx(24f, true),
                "بلا خلفية صندوق أوسع");
        check(CategoryIconLogic.strokeWidthPx(0f) >= 1.1f, "حد أدنى للسماكة عند صندوق صفري");
    }

    private static void testContrastStronger() {
        check(CategoryIconLogic.MIN_INK_CONTRAST >= 4.0, "حد التباين رُفع عن ٣:١");
        int[] surfaces = {0xFFFFFFFF, 0xFFF8FAFC, 0xFF111827, 0xFF1F2937, 0xFF808080, 0xFF6B7280};
        for (int surface : surfaces) {
            for (String key : CategoryIconLogic.COLOR_KEYS) {
                int argb = CategoryIconLogic.colorArgb(key);
                int ink = CategoryIconLogic.readableInkArgb(argb, surface);
                int tile = CategoryIconLogic.tileBackgroundArgb(argb, surface);
                check(
                        BackgroundLogic.contrastRatio(ink, tile)
                                >= CategoryIconLogic.MIN_INK_CONTRAST - 0.01,
                        "تباين " + key + " على سطح " + Integer.toHexString(surface));
                int soft = CategoryIconLogic.softBackgroundArgb(argb, surface);
                check(
                        BackgroundLogic.contrastRatio(ink, soft) >= 3.5,
                        "تباين " + key + " على الخلفية الأخف");
            }
            // ألوان مخصصة متطرفة: أبيض/أسود/أصفر صارخ/فاتح جداً
            int[] extremes = {
                0xFFFFFFFF, 0xFF000000, 0xFFFFE600, 0xFFFEF9C3, 0xFF0B1220, 0xFF84CC16
            };
            for (int argb : extremes) {
                int ink = CategoryIconLogic.readableInkArgb(argb, surface);
                int tile = CategoryIconLogic.tileBackgroundArgb(argb, surface);
                check(
                        BackgroundLogic.contrastRatio(ink, tile)
                                >= CategoryIconLogic.MIN_INK_CONTRAST - 0.01,
                        "تباين لون متطرف "
                                + Integer.toHexString(argb)
                                + " على سطح "
                                + Integer.toHexString(surface));
            }
        }
        // صبغة المربع أقوى من الخلفية الخفيفة (انفصال أوضح)
        int argb = CategoryIconLogic.colorArgb("teal");
        int surface = 0xFFFFFFFF;
        check(
                BackgroundLogic.contrastRatio(
                                CategoryIconLogic.tileBackgroundArgb(argb, surface), surface)
                        > BackgroundLogic.contrastRatio(
                                CategoryIconLogic.softBackgroundArgb(argb, surface), surface),
                "مربع أوضح انفصالاً عن السطح الفاتح");
        int dark = 0xFF111827;
        check(
                BackgroundLogic.contrastRatio(
                                CategoryIconLogic.tileBackgroundArgb(argb, dark), dark)
                        > BackgroundLogic.contrastRatio(
                                CategoryIconLogic.softBackgroundArgb(argb, dark), dark),
                "مربع أوضح انفصالاً عن السطح الداكن");
    }

    private static void testTileGeometry() {
        // زوايا ناعمة خفيفة: لا حادة ولا دائرية مفرطة
        check(
                CategoryIconLogic.TILE_CORNER_FRACTION >= 0.18f
                        && CategoryIconLogic.TILE_CORNER_FRACTION <= 0.28f,
                "زوايا مستديرة خفيفة");
        // فراغ واضح بين مربعات خلايا ٤٤dp دون تصغير اللمس
        float cell = 44f;
        float gap = 2f * cell * CategoryIconLogic.TILE_INSET_FRACTION;
        check(gap >= 4f && gap <= 10f, "فراغ بين المربعات واضح معتدل: " + gap);
        float tile = cell - gap;
        check(tile >= 34f, "المربع نفسه يبقى كبيراً مقروءاً");
        // إطار نشط قوي: ≥٢dp دائماً وأسمك من خط الأيقونة
        float frame = CategoryIconLogic.selectedFrameWidthPx(tile, 1f);
        check(frame >= 2f, "إطار نشط لا يقل عن ٢dp");
        float stroke = CategoryIconLogic.strokeWidthPx(CategoryIconLogic.iconBoxPx(tile, true));
        check(frame > stroke * 1.5f, "الإطار أبرز بوضوح من خط الأيقونة");
        check(
                CategoryIconLogic.selectedFrameWidthPx(20f, 2f) >= 4f,
                "الإطار يحترم الكثافة في الخلايا الصغيرة");
        check(CategoryIconLogic.selectedFrameWidthPx(44f, 0f) >= 1f, "كثافة صفرية لا تكسر الإطار");
    }

    private static void testCatalogUnchanged() {
        check(CategoryIconLogic.ICON_KEYS.length == 22, "٢٢ أيقونة كما هي");
        check(CategoryIconLogic.COLOR_KEYS.length == 12, "١٢ لوناً كما هي");
        check(
                "education"
                        .equals(
                                CategoryIconLogic.inferIconKey(
                                        CategoryIconLogic.KIND_CATEGORY, "دراسة")),
                "الاستنتاج التلقائي لم يتغير");
        check(
                "general".equals(CategoryIconLogic.defaultIconKey(CategoryIconLogic.KIND_CATEGORY))
                        && "folder"
                                .equals(
                                        CategoryIconLogic.defaultIconKey(
                                                CategoryIconLogic.KIND_PROJECT)),
                "الافتراضي لم يتغير");
    }

    private static void testSources() throws Exception {
        String view = source("app/src/io/github/asaso/mahami/" + "CategoryIconView.java");
        check(
                view.contains("CategoryIconLogic.strokeWidthPx"),
                "العرض يستخدم سماكة المنطق الموحدة");
        check(!view.contains("1.9f * unit"), "السماكة الثقيلة القديمة زالت");
        check(
                view.contains("tileBackgroundArgb")
                        && view.contains("selectedFrameWidthPx")
                        && view.contains("setTileInsetFraction"),
                "مربع وإطار وانكماش خلية في العرض");
        check(!view.contains("📁") && !view.contains("🏷"), "لا emoji في رسم الأيقونة");

        String picker = source("app/src/io/github/asaso/mahami/" + "CategoryIconPicker.java");
        check(picker.contains("dp(context, 44)"), "هدف لمس خلايا الأيقونة 44dp باقٍ");
        check(
                picker.contains("SHAPE_ROUNDED_SQUARE") && picker.contains("TILE_INSET_FRACTION"),
                "مربعات مستقلة بفراغ في المنتقي");
        check(
                picker.contains("GradientDrawable.RECTANGLE") && picker.contains("InsetDrawable"),
                "ألوان مربعة منكمشة داخل خلاياها");
        check(
                !picker.contains("setAlpha")
                        && !picker.contains("setScaleX")
                        && !picker.contains("GradientDrawable.OVAL"),
                "لا تعتيم ولا تكبير ولا دوائر ألوان");
        check(picker.contains("selectedFrameWidthPx"), "إطار لون نشط قوي من المنطق نفسه");

        String logic = source("app/src/io/github/asaso/mahami/" + "CategoryIconLogic.java");
        check(!logic.contains("import android"), "المنطق نقي بلا أندرويد");
    }
}
