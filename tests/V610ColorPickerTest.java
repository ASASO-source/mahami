import io.github.asaso.mahami.ClockColorLogic;
import io.github.asaso.mahami.I18n;

import java.util.HashSet;
import java.util.Set;

/**
 * اختبارات JVM لمنطق منتقي الألوان البصري 6.10-beta: تحويلات HSV/RGB ذهاباً وإياباً، التفاف الدرجة
 * وقصّ الحدود، الدرجات الجاهزة لشبكة المنتقي، واكتمال مفاتيح I18n الجديدة بست لغات. العرض والحوار
 * نفسهما Android ويُتحقق منهما بالترجمة الكاملة.
 */
public class V610ColorPickerTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkClose(double actual, double expected, double tolerance, String name) {
        check(Math.abs(actual - expected) < tolerance, name + ": " + actual + " != " + expected);
    }

    private static void checkHsv(int color, float hue, float sat, float value, String name) {
        float[] hsv = ClockColorLogic.rgbToHsv(color);
        checkClose(hsv[0], hue, 0.6, name + " درجة");
        checkClose(hsv[1], sat, 0.01, name + " تشبع");
        checkClose(hsv[2], value, 0.01, name + " سطوع");
    }

    public static void main(String[] args) {
        testRgbToHsvPrimaries();
        testHsvToRgbEdges();
        testRoundTrips();
        testPresetSwatches();
        testI18nKeys();
        System.out.println("V610ColorPickerTest: " + passed + " اختباراً ناجحاً");
    }

    private static void testRgbToHsvPrimaries() {
        checkHsv(0xFFFF0000, 0f, 1f, 1f, "أحمر");
        checkHsv(0xFFFFFF00, 60f, 1f, 1f, "أصفر");
        checkHsv(0xFF00FF00, 120f, 1f, 1f, "أخضر");
        checkHsv(0xFF00FFFF, 180f, 1f, 1f, "سماوي");
        checkHsv(0xFF0000FF, 240f, 1f, 1f, "أزرق");
        checkHsv(0xFFFF00FF, 300f, 1f, 1f, "أرجواني");
        checkHsv(0xFFFFFFFF, 0f, 0f, 1f, "أبيض");
        checkHsv(0xFF000000, 0f, 0f, 0f, "أسود");
        checkHsv(0xFF808080, 0f, 0f, 128 / 255f, "رمادي");
        // الألفا لا تدخل التحويل
        checkHsv(0x80FF0000, 0f, 1f, 1f, "أحمر شفاف جزئياً");
    }

    private static void testHsvToRgbEdges() {
        check(ClockColorLogic.hsvToRgb(0f, 1f, 1f) == 0xFFFF0000, "HSV أحمر");
        check(ClockColorLogic.hsvToRgb(120f, 1f, 1f) == 0xFF00FF00, "HSV أخضر");
        check(ClockColorLogic.hsvToRgb(360f, 1f, 1f) == 0xFFFF0000, "درجة 360 تلتف للأحمر");
        check(ClockColorLogic.hsvToRgb(720f, 1f, 1f) == 0xFFFF0000, "درجة 720 تلتف");
        check(ClockColorLogic.hsvToRgb(-120f, 1f, 1f) == 0xFF0000FF, "درجة سالبة تلتف للأزرق");
        check(ClockColorLogic.hsvToRgb(Float.NaN, 1f, 1f) == 0xFFFF0000, "درجة NaN تصبح صفراً");
        check(ClockColorLogic.hsvToRgb(0f, 0f, 1f) == 0xFFFFFFFF, "تشبع صفر وسطوع كامل أبيض");
        check(
                ClockColorLogic.hsvToRgb(200f, 1f, 0f) == 0xFF000000,
                "سطوع صفر أسود مهما كانت الدرجة");
        check(ClockColorLogic.hsvToRgb(0f, 2f, 1f) == 0xFFFF0000, "تشبع فوق 1 يُقصّ");
        check(ClockColorLogic.hsvToRgb(0f, 1f, -1f) == 0xFF000000, "سطوع سالب يُقصّ");
        check(ClockColorLogic.hsvToArgb(128, 0f, 1f, 1f) == 0x80FF0000, "ألفا محفوظة في hsvToArgb");
        check(
                ClockColorLogic.alpha(ClockColorLogic.hsvToArgb(999, 0f, 1f, 1f)) == 255,
                "ألفا فوق المدى تُقصّ");
        checkClose(ClockColorLogic.normalizeHue(-30f), 330f, 0.001, "تطبيع -30");
        checkClose(ClockColorLogic.normalizeHue(359.5f), 359.5f, 0.001, "تطبيع 359.5 يبقى");
        checkClose(
                ClockColorLogic.normalizeHue(Float.POSITIVE_INFINITY),
                0f,
                0.001,
                "تطبيع لانهاية صفر");
    }

    private static void testRoundTrips() {
        int[] steps = {0, 51, 128, 200, 255};
        for (int r : steps) {
            for (int g : steps) {
                for (int b : steps) {
                    int color = ClockColorLogic.rgb(r, g, b);
                    float[] hsv = ClockColorLogic.rgbToHsv(color);
                    int back = ClockColorLogic.hsvToRgb(hsv[0], hsv[1], hsv[2]);
                    check(
                            Math.abs(ClockColorLogic.red(back) - r) <= 1
                                    && Math.abs(ClockColorLogic.green(back) - g) <= 1
                                    && Math.abs(ClockColorLogic.blue(back) - b) <= 1,
                            "ذهاب وإياب RGB " + r + "," + g + "," + b);
                }
            }
        }
        float[] hues = {0f, 30f, 90f, 174f, 210f, 359f};
        float[] sats = {0.25f, 0.6f, 1f};
        float[] vals = {0.3f, 0.75f, 1f};
        for (float h : hues) {
            for (float s : sats) {
                for (float v : vals) {
                    int color = ClockColorLogic.hsvToRgb(h, s, v);
                    float[] back = ClockColorLogic.rgbToHsv(color);
                    double hueDiff = Math.abs(back[0] - h);
                    hueDiff = Math.min(hueDiff, 360 - hueDiff);
                    // عند تشبع×سطوع منخفض يكمّم 8-بت الدرجة بدرجات
                    // عدة حتماً؛ السماحية أوسع هناك فقط
                    check(
                            hueDiff < (s * v < 0.1f ? 8.0 : 2.0),
                            "ذهاب وإياب درجة " + h + "/" + s + "/" + v);
                    checkClose(back[1], s, 0.02, "ذهاب وإياب تشبع " + h + "/" + s + "/" + v);
                    checkClose(back[2], v, 0.01, "ذهاب وإياب سطوع " + h + "/" + s + "/" + v);
                }
            }
        }
        // سلوك HEX القائم لم يتغير بإضافة HSV
        check(ClockColorLogic.tryParseHex("#2DD4BF") != null, "HEX صالح ما زال يُقبل");
        check(
                ClockColorLogic.tryParseHex("2DD4BF") == null,
                "HEX بلا # ما زال يُرفض في المنطق النقي");
    }

    private static void testPresetSwatches() {
        int[] swatches = ClockColorLogic.presetSwatches();
        check(swatches.length == 55, "55 درجة جاهزة: " + swatches.length);
        Set<Integer> unique = new HashSet<>();
        for (int color : swatches) {
            check(ClockColorLogic.alpha(color) == 255, "درجة جاهزة معتمة");
            unique.add(color);
        }
        check(unique.size() == swatches.length, "كل الدرجات الجاهزة فريدة");
        check(swatches[0] == 0xFFFFFFFF, "أول درجة أبيض");
        check(swatches[6] == 0xFF000000, "آخر رمادية أسود");
        check(unique.contains(ClockColorLogic.hsvToRgb(0f, 0.95f, 0.92f)), "فيها أحمر مشبع");
        check(unique.contains(ClockColorLogic.hsvToRgb(210f, 0.60f, 1f)), "فيها أزرق فاتح");
        // نسخة جديدة كل مرة: تعديلها لا يلوث الاستدعاء التالي
        swatches[0] = 0;
        check(ClockColorLogic.presetSwatches()[0] == 0xFFFFFFFF, "presetSwatches تعيد نسخة جديدة");
    }

    private static void testI18nKeys() {
        String[] keys = {
            "اختر لوناً",
            "المس مربع الألوان واسحب لاختيار الدرجة، وحرّك شريط "
                    + "الدرجات اللونية، أو اختر من الدرجات "
                    + "الجاهزة؛ واضغط اللون الحالي للعودة إليه",
            "اللون الحالي",
            "اللون الجديد",
            "العودة إلى اللون الحالي",
            "مربع اختيار اللون باللمس",
            "درجات جاهزة",
            "إدخال دقيق HEX وRGB",
            "تطبيق RGB",
            "قيم RGB من 0 إلى 255",
            "قيم RGB غير صالحة: اكتب أعداداً صحيحة من 0 إلى 255 " + "في الحقول الثلاثة",
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            check(key.equals(I18n.translate("ar", key)), "المفتاح العربي يبقى: " + key);
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "ترجمة " + lang + " للمفتاح: " + key);
            }
        }
    }
}
