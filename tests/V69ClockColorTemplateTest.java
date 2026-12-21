import io.github.asaso.mahami.ClockColorLogic;
import io.github.asaso.mahami.ClockTemplateLogic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * اختبارات JVM لألوان RGB وقوالب ساعة التركيز 6.9-beta: تحويلات HEX/RGB ورفض الصيغ، تدرّج وتوهّج
 * وتباين WCAG، بروفيل لكل نمط وحفظ/استرجاع نصي، قوالب CRUD، وJSON ذهاب/إياب مع رفض مدخلات خبيثة أو
 * خارج الحدود الآمنة.
 */
public class V69ClockColorTemplateTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static void checkClose(double actual, double expected, double tolerance, String name) {
        check(Math.abs(actual - expected) < tolerance, name + ": " + actual + " != " + expected);
    }

    private interface Thrower {
        void run();
    }

    private static void checkThrows(Thrower body, String name) {
        try {
            body.run();
        } catch (IllegalArgumentException expected) {
            passed++;
            return;
        }
        throw new AssertionError("فشل (لم يُرفض): " + name);
    }

    private static void checkImportRejects(final String json, String name) {
        checkThrows(
                new Thrower() {
                    @Override
                    public void run() {
                        ClockTemplateLogic.importJson(json);
                    }
                },
                name);
    }

    public static void main(String[] args) {
        testStylesAndChannels();
        testHexAndTriplet();
        testGradientGlowContrast();
        testProfiles();
        testSerialization();
        testTemplateValidation();
        testTemplateCrud();
        testJsonRoundTrip();
        testJsonRejects();
        System.out.println("V69ClockColorTemplateTest: " + passed + " اختباراً ناجحاً");
    }

    private static void testStylesAndChannels() {
        String[] ids = ClockColorLogic.styleIds();
        check(ids.length == 13, "ثلاثة عشر نمط ساعة");
        for (String id : ids) {
            check(ClockColorLogic.isKnownStyle(id), "نمط معروف: " + id);
            check(id.equals(ClockColorLogic.normalizeStyleId(id)), "تطبيع نمط معروف يبقيه: " + id);
            check(
                    ClockColorLogic.storageKey(id).equals("clock_color_" + id),
                    "مفتاح حفظ النمط: " + id);
        }
        check(!ClockColorLogic.isKnownStyle("neon"), "نمط neon مجهول");
        check(!ClockColorLogic.isKnownStyle(null), "نمط null مجهول");
        check(
                ClockColorLogic.STYLE_RING.equals(ClockColorLogic.normalizeStyleId("neon")),
                "نمط مجهول يعود للحلقة محلياً");
        ids[0] = "x";
        check(
                ClockColorLogic.STYLE_RING.equals(ClockColorLogic.styleIds()[0]),
                "قائمة الأنماط نسخة آمنة");

        int c = ClockColorLogic.argb(0x80, 0x11, 0x22, 0x33);
        check(c == 0x80112233, "بناء ARGB");
        check(
                ClockColorLogic.alpha(c) == 0x80
                        && ClockColorLogic.red(c) == 0x11
                        && ClockColorLogic.green(c) == 0x22
                        && ClockColorLogic.blue(c) == 0x33,
                "قراءة القنوات");
        check(ClockColorLogic.rgb(255, 0, 128) == 0xFFFF0080, "بناء RGB معتم");
        check(ClockColorLogic.argb(300, 260, -5, 0) == 0xFFFF0000, "قنوات خارج المدى تُقصّ");
        check(ClockColorLogic.withAlpha(c, 255) == 0xFF112233, "استبدال الألفا");
        check(ClockColorLogic.withChannel(c, 2, 0xAB) == 0x8011AB33, "استبدال قناة الأخضر");
        check(ClockColorLogic.channel(c, 3) == 0x33, "قناة بفهرس");
        checkThrows(
                new Thrower() {
                    @Override
                    public void run() {
                        ClockColorLogic.channel(0, 4);
                    }
                },
                "فهرس قناة مجهول مرفوض");
    }

    private static void testHexAndTriplet() {
        check(ClockColorLogic.parseHex("#2DD4BF") == 0xFF2DD4BF, "تحليل #RRGGBB");
        check(ClockColorLogic.parseHex("#802dd4bf") == 0x802DD4BF, "تحليل #AARRGGBB صغير الأحرف");
        check(ClockColorLogic.parseHex("  #000000 ") == 0xFF000000, "مسافات الطرفين مقصوصة");
        check("#2DD4BF".equals(ClockColorLogic.toHexRgb(0x802DD4BF)), "تنسيق #RRGGBB يهمل الألفا");
        check("#802DD4BF".equals(ClockColorLogic.toHexArgb(0x802DD4BF)), "تنسيق #AARRGGBB");
        int[] samples = {0xFF000000, 0xFFFFFFFF, 0x01020304, 0x7FABCDEF};
        for (int sample : samples) {
            check(
                    ClockColorLogic.parseHex(ClockColorLogic.toHexArgb(sample)) == sample,
                    "ذهاب وإياب HEX: " + ClockColorLogic.toHexArgb(sample));
        }
        String[] invalid = {
            null,
            "",
            "#RGB",
            "RRGGBB",
            "#GGGGGG",
            "rgb(1,2,3)",
            "red",
            "0xFF0000",
            "#12345",
            "#1234567",
            "#12 456",
            "#123456789",
            "##123456",
            "url(javascript:alert(1))"
        };
        for (final String bad : invalid) {
            check(!ClockColorLogic.isValidHex(bad), "HEX مرفوض: " + bad);
            checkThrows(
                    new Thrower() {
                        @Override
                        public void run() {
                            ClockColorLogic.parseHex(bad);
                        }
                    },
                    "parseHex يرفض: " + bad);
        }

        check("45,212,191".equals(ClockColorLogic.toRgbTriplet(0xFF2DD4BF)), "ثلاثية RGB نصية");
        check(ClockColorLogic.parseRgbTriplet("45, 212, 191") == 0xFF2DD4BF, "تحليل ثلاثية RGB");
        String[] badTriplets = {
            "256,0,0", "-1,0,0", "1.5,0,0", "1,2", "1,2,3,4", "a,b,c", "", "1,,3"
        };
        for (final String bad : badTriplets) {
            checkThrows(
                    new Thrower() {
                        @Override
                        public void run() {
                            ClockColorLogic.parseRgbTriplet(bad);
                        }
                    },
                    "ثلاثية مرفوضة: " + bad);
        }
    }

    private static void testGradientGlowContrast() {
        int black = ClockColorLogic.COLOR_BLACK;
        int white = ClockColorLogic.COLOR_WHITE;
        check(ClockColorLogic.lerpColor(black, white, 0f) == black, "استيفاء عند الصفر");
        check(ClockColorLogic.lerpColor(black, white, 1f) == white, "استيفاء عند الواحد");
        check(ClockColorLogic.lerpColor(black, white, 0.5f) == 0xFF808080, "استيفاء المنتصف رمادي");
        check(
                ClockColorLogic.lerpColor(0x00000000, 0xFF000000, 0.5f) == 0x80000000,
                "استيفاء يشمل الألفا");
        check(
                ClockColorLogic.lerpColor(black, white, -3f) == black
                        && ClockColorLogic.lerpColor(black, white, 7f) == white
                        && ClockColorLogic.lerpColor(black, white, Float.NaN) == black,
                "t خارج المدى وNaN مقصوصان");

        int[] steps = ClockColorLogic.gradient(black, white, 5);
        check(steps.length == 5 && steps[0] == black && steps[4] == white, "خطوات تدرّج بالطرفين");
        check(
                ClockColorLogic.red(steps[1]) < ClockColorLogic.red(steps[2])
                        && ClockColorLogic.red(steps[2]) < ClockColorLogic.red(steps[3]),
                "تدرّج متزايد");
        check(
                ClockColorLogic.gradient(black, white, 1).length == 2,
                "خطوات أقل من اثنتين تُرفع لاثنتين");
        check(
                ClockColorLogic.gradient(black, white, 9999).length
                        == ClockColorLogic.MAX_GRADIENT_STEPS,
                "خطوات التدرّج بسقف");

        check(ClockColorLogic.glowAlpha(0) == 0, "توهّج صفر بلا ألفا");
        check(ClockColorLogic.glowAlpha(100) == 140, "توهّج أقصى ألفا 140");
        check(
                ClockColorLogic.glowAlpha(500) == 140 && ClockColorLogic.glowAlpha(-5) == 0,
                "شدّة توهّج مقصوصة");
        check(
                ClockColorLogic.alpha(ClockColorLogic.glowColor(0xFF2DD4BF, 0)) == 0,
                "لون توهّج بشدّة صفر شفاف");
        int glow = ClockColorLogic.glowColor(0xFF000000, 100);
        check(
                ClockColorLogic.alpha(glow) == 140 && ClockColorLogic.red(glow) > 100,
                "توهّج يُفتّح نحو الأبيض");

        check(
                ClockColorLogic.compositeOver(0x80000000, white) == 0xFF7F7F7F,
                "تركيب نصف شفاف فوق أبيض");
        check(ClockColorLogic.compositeOver(0xFF123456, white) == 0xFF123456, "تركيب معتم كما هو");

        checkClose(ClockColorLogic.relativeLuminance(white), 1.0, 0.0001, "إضاءة الأبيض واحد");
        checkClose(ClockColorLogic.relativeLuminance(black), 0.0, 0.0001, "إضاءة الأسود صفر");
        checkClose(ClockColorLogic.contrastRatio(black, white), 21.0, 0.01, "تباين أسود/أبيض 21");
        checkClose(
                ClockColorLogic.contrastRatio(white, white),
                1.0,
                0.0001,
                "تباين اللون مع نفسه واحد");
        checkClose(
                ClockColorLogic.contrastRatio(0xFF2DD4BF, black),
                ClockColorLogic.contrastRatio(black, 0xFF2DD4BF),
                0.0001,
                "تباين متماثل الترتيب");
        check(ClockColorLogic.readableTextOn(white) == black, "نص مقروء فوق أبيض أسود");
        check(ClockColorLogic.readableTextOn(black) == white, "نص مقروء فوق أسود أبيض");
        check(
                ClockColorLogic.meetsWcagAa(4.5, false)
                        && !ClockColorLogic.meetsWcagAa(4.49, false)
                        && ClockColorLogic.meetsWcagAa(3.0, true)
                        && !ClockColorLogic.meetsWcagAa(2.99, true),
                "حدود WCAG AA");
        check(
                ClockColorLogic.isReadablePair(black, white, false)
                        && !ClockColorLogic.isReadablePair(0xFF777777, 0xFF888888, false),
                "زوج مقروء وغير مقروء");
    }

    private static void testProfiles() {
        for (String id : ClockColorLogic.styleIds()) {
            ClockColorLogic.Profile p = ClockColorLogic.defaultProfile(id);
            check(
                    p.focusColor != p.shortBreakColor
                            && p.focusColor != p.longBreakColor
                            && p.shortBreakColor != p.longBreakColor,
                    "ألوان مراحل مميزة: " + id);
            check(
                    p.overlayAlphaPct >= 0
                            && p.overlayAlphaPct <= ClockColorLogic.MAX_OVERLAY_ALPHA_PCT
                            && p.glowIntensityPct >= 0
                            && p.glowIntensityPct <= ClockColorLogic.MAX_GLOW_INTENSITY_PCT,
                    "نسب افتراضية ضمن الحدود: " + id);
            // الأرقام تُقرأ فوق طبقة التباين حتى على خلفية بيضاء
            int overWhite =
                    ClockColorLogic.compositeOver(
                            p.effectiveOverlayColor(), ClockColorLogic.COLOR_WHITE);
            int overBlack =
                    ClockColorLogic.compositeOver(
                            p.effectiveOverlayColor(), ClockColorLogic.COLOR_BLACK);
            check(
                    ClockColorLogic.isReadablePair(p.digitsColor, overWhite, true),
                    "أرقام مقروءة فوق أبيض: " + id);
            check(
                    ClockColorLogic.isReadablePair(p.digitsColor, overBlack, true),
                    "أرقام مقروءة فوق أسود: " + id);
            check(
                    p.activeColor(ClockColorLogic.PHASE_FOCUS) == p.focusColor
                            && p.activeColor(ClockColorLogic.PHASE_SHORT_BREAK) == p.shortBreakColor
                            && p.activeColor(ClockColorLogic.PHASE_LONG_BREAK) == p.longBreakColor
                            && p.activeColor(99) == p.focusColor,
                    "لون مرحلة نشط: " + id);
        }
        check(
                ClockColorLogic.defaultProfile("neon")
                        .equals(ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING)),
                "افتراضيات نمط مجهول هي الحلقة");
        check(
                ClockColorLogic.resetProfile(ClockColorLogic.STYLE_ARC)
                        .equals(ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_ARC)),
                "إعادة ضبط تعيد الافتراضيات");

        ClockColorLogic.Profile p = ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING);
        p.focusColor = 0xFF112233;
        check(
                ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING).focusColor != 0xFF112233,
                "تعديل بروفيل لا يلوّث الافتراضيات");
        ClockColorLogic.Profile copy = p.copy();
        check(copy.equals(p) && copy.hashCode() == p.hashCode(), "نسخ بروفيل متساوٍ");
        copy.focusColor = 0;
        check(!copy.equals(p), "بروفيل مختلف غير متساوٍ");

        p.overlayAlphaPct = 500;
        p.glowIntensityPct = -20;
        ClockColorLogic.Profile clean = p.sanitized();
        check(
                clean.overlayAlphaPct == ClockColorLogic.MAX_OVERLAY_ALPHA_PCT
                        && clean.glowIntensityPct == 0
                        && p.overlayAlphaPct == 500,
                "تنقية نسب دون تعديل الأصل");

        ClockColorLogic.Profile g = ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING);
        g.gradientEnabled = false;
        check(
                g.progressColorAt(ClockColorLogic.PHASE_FOCUS, 0.5f) == g.focusColor,
                "بلا تدرّج لون المرحلة ثابت");
        g.gradientEnabled = true;
        g.gradientStartColor = ClockColorLogic.COLOR_BLACK;
        g.gradientEndColor = ClockColorLogic.COLOR_WHITE;
        check(
                g.progressColorAt(ClockColorLogic.PHASE_FOCUS, 0f) == ClockColorLogic.COLOR_BLACK
                        && g.progressColorAt(ClockColorLogic.PHASE_FOCUS, 1f)
                                == ClockColorLogic.COLOR_WHITE,
                "تدرّج مفعّل من البداية للنهاية");
        g.glowEnabled = false;
        check(g.effectiveGlowColor(ClockColorLogic.PHASE_FOCUS) == 0, "توهّج معطّل شفاف");
        g.glowEnabled = true;
        g.glowIntensityPct = 100;
        check(
                ClockColorLogic.alpha(g.effectiveGlowColor(ClockColorLogic.PHASE_FOCUS)) == 140,
                "توهّج مفعّل بألفا مشتقة");
        g.overlayColor = 0xFF102030;
        g.overlayAlphaPct = 50;
        check(g.effectiveOverlayColor() == 0x80102030, "طبقة تباين بألفا النسبة");
    }

    private static void testSerialization() {
        for (String id : ClockColorLogic.styleIds()) {
            ClockColorLogic.Profile p = ClockColorLogic.defaultProfile(id);
            String text = ClockColorLogic.serialize(p);
            check(text.length() <= ClockColorLogic.MAX_SERIALIZED_LENGTH, "تسلسل مضغوط: " + id);
            check(p.equals(ClockColorLogic.deserialize(text)), "حفظ واسترجاع بروفيل: " + id);
        }
        ClockColorLogic.Profile custom =
                ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_HOURGLASS);
        custom.focusColor = 0x80112233; // ألفا مخصصة محفوظة
        custom.overlayAlphaPct = 0;
        custom.gradientEnabled = true;
        custom.glowEnabled = false;
        custom.glowIntensityPct = 0;
        check(
                custom.equals(ClockColorLogic.deserialize(ClockColorLogic.serialize(custom))),
                "تسلسل مخصص بألفا وحدود صفرية");

        String good =
                ClockColorLogic.serialize(
                        ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING));
        check(ClockColorLogic.deserialize(null) == null, "فك تسلسل null");
        check(ClockColorLogic.deserialize("") == null, "فك تسلسل فارغ");
        check(
                ClockColorLogic.deserialize("v2" + good.substring(2)) == null,
                "إصدار تسلسل مجهول مرفوض");
        check(
                ClockColorLogic.deserialize(good.replace("focus=", "focuz=")) == null,
                "مفتاح مجهول في التسلسل مرفوض");
        check(
                ClockColorLogic.deserialize(good.replace("short=", "focus=")) == null,
                "مفتاح مكرر في التسلسل مرفوض");
        check(
                ClockColorLogic.deserialize(good.substring(0, good.lastIndexOf(';'))) == null,
                "مفتاح ناقص في التسلسل مرفوض");
        check(ClockColorLogic.deserialize(good + ";extra=1") == null, "جزء زائد في التسلسل مرفوض");
        check(
                ClockColorLogic.deserialize(good.replaceFirst("@\\d+", "@91")) == null,
                "شفافية طبقة خارج الحد مرفوضة لا مقصوصة");
        check(
                ClockColorLogic.deserialize(good.replaceFirst("glow=1:\\d+", "glow=1:101")) == null,
                "شدّة توهّج خارج الحد مرفوضة");
        check(
                ClockColorLogic.deserialize(
                                good.replaceFirst("focus=[0-9A-F]{8}", "focus=ZZZZZZZZ"))
                        == null,
                "لون فاسد في التسلسل مرفوض");
        check(
                ClockColorLogic.deserializeOrDefault("فساد", ClockColorLogic.STYLE_ARC)
                        .equals(ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_ARC)),
                "فساد محفوظ يعود لافتراضيات النمط");
    }

    private static ClockTemplateLogic.Template sampleTemplate() {
        Map<String, Object> geometry = new LinkedHashMap<String, Object>();
        geometry.put("thickness_pct", Double.valueOf(120));
        geometry.put("font_pct", Double.valueOf(110.5));
        geometry.put("padding_pct", Double.valueOf(8));
        geometry.put("arc_sweep_deg", Double.valueOf(270));
        geometry.put("tick_count", Double.valueOf(12));
        geometry.put("show_ticks", Boolean.TRUE);
        geometry.put("rounded_caps", Boolean.FALSE);
        ClockColorLogic.Profile colors = ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_ARC);
        colors.focusColor = 0xCC112233;
        return new ClockTemplateLogic.Template(
                "قوسي الهادئ", ClockColorLogic.STYLE_ARC, geometry, colors);
    }

    private static void testTemplateValidation() {
        check(ClockTemplateLogic.isValidName("قالب ١"), "اسم عربي صالح");
        check(
                ClockTemplateLogic.isValidName("1234567890123456789012345678901234567890"),
                "اسم بأربعين حرفاً صالح");
        check(!ClockTemplateLogic.isValidName(""), "اسم فارغ مرفوض");
        check(!ClockTemplateLogic.isValidName("   "), "اسم مسافات مرفوض");
        check(!ClockTemplateLogic.isValidName(null), "اسم null مرفوض");
        check(
                !ClockTemplateLogic.isValidName("12345678901234567890123456789012345678901"),
                "اسم أطول من أربعين مرفوض");
        check(!ClockTemplateLogic.isValidName("<svg onload=x>"), "اسم بترميز مرفوض");
        check(!ClockTemplateLogic.isValidName("سطر\nجديد"), "اسم برمز تحكم مرفوض");

        check(ClockTemplateLogic.isValidGeometryKey("thickness_pct"), "مفتاح هندسي صالح");
        check(!ClockTemplateLogic.isValidGeometryKey("Thickness"), "مفتاح بأحرف كبيرة مرفوض");
        check(!ClockTemplateLogic.isValidGeometryKey("1abc"), "مفتاح يبدأ برقم مرفوض");
        check(!ClockTemplateLogic.isValidGeometryKey("a-b"), "مفتاح بشرطة مرفوض");
        check(!ClockTemplateLogic.isValidGeometryKey(""), "مفتاح فارغ مرفوض");

        check(ClockTemplateLogic.validate(sampleTemplate()) == null, "قالب نموذجي صالح");
        check(ClockTemplateLogic.validate(null) != null, "قالب null غير صالح");
        ClockTemplateLogic.Template bad = sampleTemplate();
        bad.styleId = "neon";
        check(ClockTemplateLogic.validate(bad) != null, "نمط مجهول في قالب مرفوض");
        String[][] outOfRange = {
            {"thickness_pct", "500"}, {"thickness_pct", "10"},
            {"font_pct", "200"}, {"size_pct", "400"},
            {"padding_pct", "80"}, {"inset_pct", "26"},
            {"arc_sweep_deg", "10"}, {"tick_count", "12.5"},
            {"segment_count", "0"}, {"opacity_pct", "5"},
            {"mystery_pct", "301"}, {"mystery_count", "241"},
            {"mystery", "1001"},
        };
        for (String[] pair : outOfRange) {
            ClockTemplateLogic.Template t = sampleTemplate();
            t.geometry.put(pair[0], Double.valueOf(Double.parseDouble(pair[1])));
            check(
                    ClockTemplateLogic.validate(t) != null,
                    "هندسة خارج الحدود مرفوضة: " + pair[0] + "=" + pair[1]);
        }
        ClockTemplateLogic.Template stringValue = sampleTemplate();
        stringValue.geometry.put("background", "url(evil)");
        check(ClockTemplateLogic.validate(stringValue) != null, "قيمة هندسية نصية مرفوضة");
        ClockTemplateLogic.Template nanValue = sampleTemplate();
        nanValue.geometry.put("gap_pct", Double.valueOf(Double.NaN));
        check(ClockTemplateLogic.validate(nanValue) != null, "قيمة هندسية NaN مرفوضة");
        ClockTemplateLogic.Template unknownOk = sampleTemplate();
        unknownOk.geometry.put("future_pct", Double.valueOf(250));
        unknownOk.geometry.put("future_flag", Boolean.TRUE);
        check(
                ClockTemplateLogic.validate(unknownOk) == null,
                "مفتاح مستقبلي ضمن الحدود العامة مقبول");

        ClockTemplateLogic.Template messy = sampleTemplate();
        messy.geometry.put("thickness_pct", Double.valueOf(9999));
        messy.geometry.put("Bad Key", Double.valueOf(1));
        messy.geometry.put("junk", "نص");
        messy.colors.overlayAlphaPct = 500;
        ClockTemplateLogic.Template clean = messy.sanitized();
        check(
                ((Double) clean.geometry.get("thickness_pct")).doubleValue() == 200,
                "تنقية محلية تقصّ السُمك للحد");
        check(
                !clean.geometry.containsKey("Bad Key") && !clean.geometry.containsKey("junk"),
                "تنقية محلية تحذف مفاتيح وقيماً فاسدة");
        check(
                clean.colors.overlayAlphaPct == ClockColorLogic.MAX_OVERLAY_ALPHA_PCT,
                "تنقية محلية تقصّ شفافية الطبقة");
    }

    private static void testTemplateCrud() {
        List<ClockTemplateLogic.Template> list = new ArrayList<ClockTemplateLogic.Template>();
        ClockTemplateLogic.Template a = sampleTemplate();
        List<ClockTemplateLogic.Template> one = ClockTemplateLogic.add(list, a, false);
        check(list.isEmpty() && one.size() == 1, "إضافة لا تعدّل القائمة الأصل");
        check(
                ClockTemplateLogic.find(one, "قوسي الهادئ") != null
                        && ClockTemplateLogic.find(one, "غير موجود") == null,
                "بحث بالاسم");
        check(
                ClockTemplateLogic.names(one).size() == 1
                        && "قوسي الهادئ".equals(ClockTemplateLogic.names(one).get(0)),
                "قائمة الأسماء");

        final List<ClockTemplateLogic.Template> base = one;
        checkThrows(
                new Thrower() {
                    @Override
                    public void run() {
                        ClockTemplateLogic.add(base, sampleTemplate(), false);
                    }
                },
                "تكرار اسم قالب مرفوض");
        ClockTemplateLogic.Template replacement = sampleTemplate();
        replacement.styleId = ClockColorLogic.STYLE_RING;
        List<ClockTemplateLogic.Template> replaced = ClockTemplateLogic.add(one, replacement, true);
        check(
                replaced.size() == 1 && ClockColorLogic.STYLE_RING.equals(replaced.get(0).styleId),
                "استبدال واعٍ بنفس الاسم");
        check(
                ClockColorLogic.STYLE_ARC.equals(one.get(0).styleId),
                "الاستبدال لا يعدّل القائمة الأصل");

        ClockTemplateLogic.Template latin =
                new ClockTemplateLogic.Template("Focus", ClockColorLogic.STYLE_RING, null, null);
        List<ClockTemplateLogic.Template> two = ClockTemplateLogic.add(one, latin, false);
        check(
                ClockTemplateLogic.containsName(two, " focus "),
                "بحث لاتيني غير حسّاس للحالة والمسافات");
        List<ClockTemplateLogic.Template> removed = ClockTemplateLogic.remove(two, "FOCUS");
        check(removed.size() == 1 && two.size() == 2, "حذف بالاسم دون تعديل الأصل");
        check(ClockTemplateLogic.remove(two, "غائب").size() == 2, "حذف غائب يعيد القائمة كما هي");

        // سقف العدد
        List<ClockTemplateLogic.Template> many = new ArrayList<ClockTemplateLogic.Template>();
        for (int i = 0; i < ClockTemplateLogic.MAX_TEMPLATES; i++) {
            many =
                    ClockTemplateLogic.add(
                            many,
                            new ClockTemplateLogic.Template(
                                    "قالب " + i, ClockColorLogic.STYLE_RING, null, null),
                            false);
        }
        final List<ClockTemplateLogic.Template> full = many;
        check(full.size() == ClockTemplateLogic.MAX_TEMPLATES, "بلوغ سقف القوالب");
        checkThrows(
                new Thrower() {
                    @Override
                    public void run() {
                        ClockTemplateLogic.add(
                                full,
                                new ClockTemplateLogic.Template(
                                        "زائد", ClockColorLogic.STYLE_RING, null, null),
                                false);
                    }
                },
                "قالب فوق السقف مرفوض");

        // تطبيق: لقطة مستقلة
        ClockTemplateLogic.Applied applied = ClockTemplateLogic.apply(sampleTemplate());
        check(
                ClockColorLogic.STYLE_ARC.equals(applied.styleId)
                        && applied.number("thickness_pct", 100) == 120
                        && applied.number("غائب", 42) == 42
                        && applied.flag("show_ticks", false)
                        && !applied.flag("rounded_caps", true)
                        && applied.flag("غائب", true),
                "تطبيق قالب وقراءة هندسته");
        applied.geometry.put("thickness_pct", Double.valueOf(50));
        applied.colors.focusColor = 0;
        ClockTemplateLogic.Applied again = ClockTemplateLogic.apply(sampleTemplate());
        check(
                again.number("thickness_pct", 0) == 120 && again.colors.focusColor == 0xCC112233,
                "لقطة التطبيق مستقلة عن المخزّن");

        // دمج مستورد
        List<ClockTemplateLogic.Template> imported = new ArrayList<ClockTemplateLogic.Template>();
        imported.add(
                new ClockTemplateLogic.Template(
                        "جديد", ClockColorLogic.STYLE_LINEAR_H, null, null));
        check(ClockTemplateLogic.merge(one, imported, false).size() == 2, "دمج قالب مستورد");
        List<ClockTemplateLogic.Template> clashing = new ArrayList<ClockTemplateLogic.Template>();
        clashing.add(sampleTemplate());
        final List<ClockTemplateLogic.Template> clash = clashing;
        checkThrows(
                new Thrower() {
                    @Override
                    public void run() {
                        ClockTemplateLogic.merge(base, clash, false);
                    }
                },
                "دمج متعارض الاسم مرفوض");
        check(base.size() == 1, "دمج فاشل لا يعدّل الأصل");
    }

    private static void testJsonRoundTrip() {
        List<ClockTemplateLogic.Template> list = new ArrayList<ClockTemplateLogic.Template>();
        list.add(sampleTemplate());
        Map<String, Object> geo = new LinkedHashMap<String, Object>();
        geo.put("ring_count", Double.valueOf(2));
        geo.put("reverse_direction", Boolean.TRUE);
        geo.put("future_pct", Double.valueOf(12.25));
        list.add(
                new ClockTemplateLogic.Template(
                        "حلقة مزدوجة \"خاصة\"",
                        ClockColorLogic.STYLE_DOUBLE_RING,
                        geo,
                        ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_DOUBLE_RING)));

        String json = ClockTemplateLogic.exportJson(list);
        check(
                json.contains("\"format\": \"" + ClockTemplateLogic.JSON_FORMAT + "\""),
                "غلاف تصدير بصيغته");
        List<ClockTemplateLogic.Template> back = ClockTemplateLogic.importJson(json);
        check(back.size() == 2, "استيراد قائمة بقالبين");
        ClockTemplateLogic.Template first = back.get(0);
        check(
                "قوسي الهادئ".equals(first.name) && ClockColorLogic.STYLE_ARC.equals(first.styleId),
                "اسم ونمط بعد الذهاب والإياب");
        check(
                ((Double) first.geometry.get("thickness_pct")).doubleValue() == 120
                        && ((Double) first.geometry.get("font_pct")).doubleValue() == 110.5
                        && Boolean.TRUE.equals(first.geometry.get("show_ticks")),
                "هندسة بعد الذهاب والإياب");
        check(first.colors.equals(list.get(0).colors), "ألوان بعد الذهاب والإياب شاملة الألفا");
        check("حلقة مزدوجة \"خاصة\"".equals(back.get(1).name), "اسم بعلامات اقتباس مهربة سليم");
        check(
                ((Double) back.get(1).geometry.get("future_pct")).doubleValue() == 12.25,
                "قيمة مستقبلية كسرية محفوظة");

        String single = ClockTemplateLogic.exportTemplateJson(sampleTemplate());
        check(
                "قوسي الهادئ".equals(ClockTemplateLogic.importTemplateJson(single).name),
                "تصدير واستيراد قالب واحد");
        check(
                ClockTemplateLogic.importJson(
                                ClockTemplateLogic.exportJson(
                                        new ArrayList<ClockTemplateLogic.Template>()))
                        .isEmpty(),
                "قائمة فارغة ذهاب وإياب");

        // ألوان #RRGGBB مقبولة عند الاستيراد وتُفسَّر معتمة
        String rgbOnly = single.replaceAll("\"#FF([0-9A-F]{6})\"", "\"#$1\"");
        check(
                ClockTemplateLogic.importTemplateJson(rgbOnly).colors.trackColor
                        == list.get(0).colors.trackColor,
                "لون RGB بلا ألفا يُستورد معتماً");
    }

    private static void testJsonRejects() {
        String good = ClockTemplateLogic.exportTemplateJson(sampleTemplate());
        checkImportRejects(null, "استيراد null مرفوض");
        checkImportRejects("", "استيراد فارغ مرفوض");
        checkImportRejects("ليس json", "نص عشوائي مرفوض");
        checkImportRejects(good + "{}", "محتوى زائد بعد JSON مرفوض");
        checkImportRejects(
                good.replace(ClockTemplateLogic.JSON_FORMAT, "other-format"),
                "صيغة ملف مجهولة مرفوضة");
        checkImportRejects(good.replace("\"version\": 1", "\"version\": 2"), "إصدار مستقبلي مرفوض");
        checkImportRejects(good.replace("\"version\": 1", "\"version\": \"1\""), "إصدار نصي مرفوض");
        checkImportRejects(
                good.replace("\"templates\":", "\"extra\": 1, \"templates\":"),
                "حقل غلاف مجهول مرفوض");
        checkImportRejects(
                good.replace("\"name\":", "\"script\": \"x\", \"name\":"), "حقل قالب مجهول مرفوض");
        checkImportRejects(
                good.replace("\"glow_enabled\":", "\"css\": \"body{}\", \"glow_enabled\":"),
                "حقل CSS مجهول مرفوض");
        checkImportRejects(good.replaceFirst("\"focus\": \"#[0-9A-F]{8}\",", ""), "لون ناقص مرفوض");
        checkImportRejects(
                good.replaceFirst("\"focus\": \"#[0-9A-F]{8}\"", "\"focus\": \"red\""),
                "لون باسم مرفوض");
        checkImportRejects(
                good.replaceFirst(
                        "\"focus\": \"#[0-9A-F]{8}\"", "\"focus\": \"url(javascript:1)\""),
                "لون بقيمة تنفيذية مرفوض");
        checkImportRejects(
                good.replace("\"thickness_pct\": 120", "\"thickness_pct\": 9999"),
                "سُمك يكسر العرض مرفوض لا مقصوص");
        checkImportRejects(
                good.replace("\"padding_pct\": 8", "\"padding_pct\": 90"), "حشو يكسر الحواف مرفوض");
        checkImportRejects(
                good.replace("\"thickness_pct\": 120", "\"thickness_pct\": \"120\""),
                "هندسة نصية مرفوضة");
        checkImportRejects(
                good.replace("\"show_ticks\": true", "\"show_ticks\": \"<svg onload=alert(1)>\""),
                "SVG في الهندسة مرفوض");
        checkImportRejects(
                good.replace("\"قوسي الهادئ\"", "\"<svg onload=alert(1)>\""),
                "اسم بترميز SVG مرفوض");
        checkImportRejects(
                good.replaceFirst("\"overlay_alpha_pct\": \\d+", "\"overlay_alpha_pct\": 91"),
                "شفافية طبقة فوق الحد مرفوضة");
        checkImportRejects(
                good.replaceFirst("\"glow_intensity_pct\": \\d+", "\"glow_intensity_pct\": -1"),
                "شدّة توهّج سالبة مرفوضة");
        checkImportRejects(
                good.replaceFirst("\"glow_intensity_pct\": \\d+", "\"glow_intensity_pct\": 12.5"),
                "شدّة توهّج كسرية مرفوضة");
        checkImportRejects(
                good.replace("\"gradient_enabled\": true", "\"gradient_enabled\": \"true\""),
                "منطقي نصي مرفوض");
        // المعرّف الرسمي بعد توحيد الدمج arc_bar (arc بديل قديم)
        checkImportRejects(
                good.replace("\"style\": \"arc_bar\"", "\"style\": \"neon\""), "نمط مجهول مرفوض");
        checkImportRejects(good.replace("\"style\": \"arc_bar\"", "\"style\": null"), "null مرفوض");
        checkImportRejects(
                good.replace("\"version\": 1", "\"version\": 1, \"version\": 1"),
                "مفتاح JSON مكرر مرفوض");
        checkImportRejects(
                good.replace("\"tick_count\": 12", "\"tick_count\": 1e999"), "عدد غير منتهٍ مرفوض");
        checkImportRejects(
                good.replace("\"tick_count\": 12", "\"tick_count\": 012"), "عدد بصفر بادئ مرفوض");
        checkImportRejects(good.replace("\"tick_count\": 12", "\"tick_count\": NaN"), "NaN مرفوض");
        checkImportRejects(
                good.replace("\"templates\": [", "\"templates\": {"),
                "templates ليست قائمة مرفوضة");

        // اسم مكرر داخل الاستيراد نفسه
        List<ClockTemplateLogic.Template> dup = new ArrayList<ClockTemplateLogic.Template>();
        dup.add(sampleTemplate());
        String oneJson = ClockTemplateLogic.exportJson(dup);
        int objStart = oneJson.indexOf("    {");
        int objEnd = oneJson.lastIndexOf("    }") + 5;
        String obj = oneJson.substring(objStart, objEnd);
        String dupJson = oneJson.substring(0, objEnd) + ",\n" + obj + oneJson.substring(objEnd);
        checkImportRejects(dupJson, "اسمان مكرران في الاستيراد مرفوضان");

        // هندسة أكثر من السقف
        StringBuilder many = new StringBuilder("\"thickness_pct\": 120");
        for (int i = 0; i < ClockTemplateLogic.MAX_GEOMETRY_ENTRIES; i++) {
            many.append(", \"k").append(i).append("\": 1");
        }
        checkImportRejects(
                good.replace("\"thickness_pct\": 120", many.toString()), "هندسة فوق السقف مرفوضة");

        // حجم استيراد فوق السقف
        StringBuilder big = new StringBuilder(good);
        while (big.length() <= ClockTemplateLogic.MAX_IMPORT_CHARS) {
            big.append(' ');
        }
        checkImportRejects(big.toString(), "استيراد فوق سقف الحجم مرفوض");

        // قالب واحد متوقع لكن القائمة فارغة/متعددة
        checkThrows(
                new Thrower() {
                    @Override
                    public void run() {
                        ClockTemplateLogic.importTemplateJson(
                                ClockTemplateLogic.exportJson(
                                        new ArrayList<ClockTemplateLogic.Template>()));
                    }
                },
                "استيراد قالب واحد من قائمة فارغة مرفوض");
    }
}
