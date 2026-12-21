import io.github.asaso.mahami.ClockColorLogic;
import io.github.asaso.mahami.ClockDisplayLogic;
import io.github.asaso.mahami.ClockIntegrationLogic;
import io.github.asaso.mahami.ClockTemplateLogic;
import io.github.asaso.mahami.I18n;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * اختبارات JVM لدمج ساعة التركيز 6.9-beta: توحيد معرّفات الأنماط بين مسارَي الأشكال والألوان (مع
 * بدائل ما قبل الدمج)، تحويل هندسة StyleProfile إلى قالب JSON والعكس بلا فقد عند الحدود القصوى،
 * حفظ/استرجاع بروفيل لون كل شكل بمفتاحه الرسمي، طبقات الألوان، عتمة طبقة التباين، وملاءمة حجم
 * الساعة داخل مساحة آمنة.
 */
public class V69ClockIntegrationTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    public static void main(String[] args) {
        testIdUnification();
        testGeometryRoundTrip();
        testGeometryJsonRoundTrip();
        testLegacyGeometryKeys();
        testColorProfileStorage();
        testColorLayers();
        testBackingAndContrast();
        testFitSize();
        testTemplateApplyState();
        testI18nCoverage();
        System.out.println("V69ClockIntegrationTest: " + passed + " اختباراً ناجحاً");
    }

    private static void testIdUnification() {
        // كل شكل: معرّف الأشكال = معرّف الألوان = مفتاح الحفظ
        String[] colorIds = ClockColorLogic.styleIds();
        check(colorIds.length == ClockDisplayLogic.STYLE_COUNT, "عدد أنماط المسارين واحد");
        for (int i = 0; i < ClockDisplayLogic.STYLE_COUNT; i++) {
            String id = ClockDisplayLogic.styleId(i);
            check(id.equals(colorIds[i]), "معرّف موحّد بترتيب العرض: " + id);
            check(ClockIntegrationLogic.canonicalId(i).equals(id), "canonicalId رقم: " + id);
            check(id.equals(ClockIntegrationLogic.canonicalId(id)), "canonicalId نص: " + id);
            check(ClockIntegrationLogic.styleIndex(id) == i, "styleIndex: " + id);
            check(ClockIntegrationLogic.idsMatch(i, id), "idsMatch: " + id);
            check(
                    ClockIntegrationLogic.colorStorageKey(i).equals("clock_color_" + id),
                    "مفتاح لون رسمي: " + id);
            check(
                    ClockColorLogic.storageKey(id).equals(ClockIntegrationLogic.colorStorageKey(i)),
                    "مفتاحا المسارين واحد: " + id);
            check(
                    ClockDisplayLogic.profileKey(i).equals("clock_profile_" + id),
                    "مفتاح هندسة رسمي: " + id);
        }
        // بدائل ما قبل الدمج تُطبَّع ولا تُحفظ
        check(
                "digits".equals(ClockIntegrationLogic.canonicalId("big_digits")),
                "big_digits -> digits");
        check("arc_bar".equals(ClockIntegrationLogic.canonicalId("arc")), "arc -> arc_bar");
        check("minimal".equals(ClockIntegrationLogic.canonicalId("simple")), "simple -> minimal");
        check(
                ClockIntegrationLogic.styleIndex("big_digits") == ClockDisplayLogic.STYLE_DIGITS,
                "بديل أرقام");
        check(
                ClockIntegrationLogic.styleIndex("arc") == ClockDisplayLogic.STYLE_ARC_BAR,
                "بديل قوس");
        check(
                ClockIntegrationLogic.styleIndex("simple") == ClockDisplayLogic.STYLE_MINIMAL,
                "بديل مبسّط");
        check(
                ClockDisplayLogic.styleFromId("big_digits") == ClockDisplayLogic.STYLE_DIGITS,
                "مسار الأشكال يقبل البديل قراءة");
        check(
                ClockColorLogic.isKnownStyle("arc")
                        && ClockColorLogic.isLegacyStyleId("arc")
                        && !ClockColorLogic.isLegacyStyleId("arc_bar"),
                "تمييز البديل من الرسمي");
        check(
                ClockColorLogic.storageKey("arc").equals("clock_color_arc_bar"),
                "حفظ البديل يذهب للرسمي");
        check(
                ClockColorLogic.defaultProfile("big_digits")
                        .equals(ClockColorLogic.defaultProfile("digits")),
                "افتراضيات البديل هي افتراضيات الرسمي");
        check(
                ClockIntegrationLogic.canonicalId("neon") == null
                        && ClockIntegrationLogic.styleIndex("neon") == -1
                        && ClockIntegrationLogic.canonicalId(null) == null,
                "مجهول يبقى مجهولاً");
        check(
                "clock_color_big_digits"
                        .equals(
                                ClockIntegrationLogic.legacyColorStorageKey(
                                        ClockDisplayLogic.STYLE_DIGITS)),
                "مفتاح قديم للأرقام");
        check(
                ClockIntegrationLogic.legacyColorStorageKey(ClockDisplayLogic.STYLE_RING) == null,
                "لا مفتاح قديم للحلقة");
        // قالب بمعرّف بديل يُوحَّد عند الإنشاء والتصدير
        ClockTemplateLogic.Template legacy =
                new ClockTemplateLogic.Template(
                        "قديم",
                        "arc",
                        new LinkedHashMap<String, Object>(),
                        ClockColorLogic.defaultProfile("arc"));
        check("arc_bar".equals(legacy.styleId), "قالب بديل يُوحَّد فوراً");
        List<ClockTemplateLogic.Template> one = new ArrayList<ClockTemplateLogic.Template>();
        one.add(legacy);
        String json = ClockTemplateLogic.exportJson(one);
        check(json.contains("\"arc_bar\"") && !json.contains("\"arc\""), "تصدير بالرسمي فقط");
        // مراحل اللون
        check(ClockIntegrationLogic.colorPhase(0) == ClockColorLogic.PHASE_FOCUS, "مرحلة عمل");
        check(
                ClockIntegrationLogic.colorPhase(1) == ClockColorLogic.PHASE_SHORT_BREAK,
                "مرحلة قصيرة");
        check(
                ClockIntegrationLogic.colorPhase(2) == ClockColorLogic.PHASE_LONG_BREAK,
                "مرحلة طويلة");
        check(
                ClockIntegrationLogic.colorPhase(99) == ClockColorLogic.PHASE_FOCUS,
                "مرحلة مجهولة تركيز");
    }

    private static ClockDisplayLogic.StyleProfile extremeProfile(boolean max) {
        ClockDisplayLogic.StyleProfile p = new ClockDisplayLogic.StyleProfile();
        p.sizePct = max ? 160 : 60;
        p.aspectPct = max ? 180 : 55;
        p.thicknessPct = max ? 200 : 50;
        p.fontPct = max ? 160 : 70;
        p.capStyle = max ? 1 : 0;
        p.cornerPct = max ? 100 : 0;
        p.gapPct = max ? 220 : 0;
        p.markerMode = max ? 3 : 0;
        p.digitWeight = max ? 2 : 0;
        p.digitStyle = max ? 3 : 0;
        p.tabular = !max;
        p.secondsMode = max ? 2 : 0;
        p.showRounds = !max;
        p.showPhase = !max;
        p.showDescription = max;
        p.motion = max ? 2 : 0;
        p.motionSpeedPct = max ? 200 : 50;
        p.discOpacityPct = max ? 100 : 0;
        p.secondaryPct = max ? 92 : 10;
        p.sweepDeg = max ? 360 : 90;
        p.tickCount = max ? 60 : 0;
        return p;
    }

    private static void testGeometryRoundTrip() {
        for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
            ClockDisplayLogic.StyleProfile[] samples = {
                ClockDisplayLogic.defaultProfile(style), extremeProfile(true), extremeProfile(false)
            };
            for (ClockDisplayLogic.StyleProfile sample : samples) {
                Map<String, Object> map = ClockIntegrationLogic.geometryToMap(sample, style);
                check(map.size() <= ClockTemplateLogic.MAX_GEOMETRY_ENTRIES, "مفاتيح ضمن السقف");
                // كل قيمة ضمن حدود القالب الصارمة (لا رفض استيراد)
                for (Map.Entry<String, Object> e : map.entrySet()) {
                    if (e.getValue() instanceof Number) {
                        double v = ((Number) e.getValue()).doubleValue();
                        double[] r = ClockTemplateLogic.geometryRange(e.getKey());
                        check(v >= r[0] && v <= r[1], "حد قالب " + e.getKey() + "=" + v);
                    }
                }
                ClockDisplayLogic.StyleProfile back =
                        ClockIntegrationLogic.profileFromGeometry(map, style);
                check(
                        back.sameValues(ClockDisplayLogic.sanitizeProfile(style, sample)),
                        "ذهاب/إياب هندسة بلا فقد نمط " + style);
            }
        }
        // خريطة فارغة/فاسدة تعود لافتراضيات الشكل بأمان
        check(
                ClockIntegrationLogic.profileFromGeometry(null, ClockDisplayLogic.STYLE_RING)
                        .sameValues(ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_RING)),
                "هندسة فارغة افتراضيات");
        Map<String, Object> junk = new LinkedHashMap<String, Object>();
        junk.put("size_pct", "كبير");
        junk.put("gap_pct", Double.valueOf(Double.NaN));
        junk.put("unknown_key", Double.valueOf(5));
        junk.put("tabular", Double.valueOf(1));
        check(
                ClockIntegrationLogic.profileFromGeometry(junk, ClockDisplayLogic.STYLE_RING)
                        .sameValues(ClockDisplayLogic.defaultProfile(ClockDisplayLogic.STYLE_RING)),
                "هندسة فاسدة النوع تُتجاهل");
        // قيم خارج الحدود تُقيَّد لا تنفجر
        Map<String, Object> wild = new LinkedHashMap<String, Object>();
        wild.put("gap_pct", Double.valueOf(9999));
        wild.put("arc_sweep_deg", Double.valueOf(10));
        ClockDisplayLogic.StyleProfile clamped =
                ClockIntegrationLogic.profileFromGeometry(wild, ClockDisplayLogic.STYLE_ARC_BAR);
        check(clamped.gapPct == 220 && clamped.sweepDeg == 90, "تقييد هندسة واردة لحدود الشكل");
    }

    private static void testGeometryJsonRoundTrip() {
        // قالب كامل عند الحدود القصوى: تصدير ثم استيراد ثم تطبيق
        ClockDisplayLogic.StyleProfile geometry = extremeProfile(true);
        ClockColorLogic.Profile colors = ClockColorLogic.defaultProfile("hourglass");
        colors.focusColor = 0xFF112233;
        colors.overlayAlphaPct = 90;
        ClockTemplateLogic.Template template =
                ClockIntegrationLogic.templateFromState(
                        "قصوى", ClockDisplayLogic.STYLE_HOURGLASS, geometry, colors);
        check(ClockTemplateLogic.validate(template) == null, "قالب قصوى صالح للتصدير");
        List<ClockTemplateLogic.Template> list = new ArrayList<ClockTemplateLogic.Template>();
        list.add(template);
        String json = ClockTemplateLogic.exportJson(list);
        List<ClockTemplateLogic.Template> imported = ClockTemplateLogic.importJson(json);
        check(
                imported.size() == 1 && "hourglass".equals(imported.get(0).styleId),
                "استيراد قالب قصوى");
        ClockTemplateLogic.Applied applied = ClockTemplateLogic.apply(imported.get(0));
        ClockDisplayLogic.StyleProfile back =
                ClockIntegrationLogic.profileFromGeometry(
                        applied.geometry, ClockDisplayLogic.STYLE_HOURGLASS);
        check(back.sameValues(geometry), "هندسة قصوى ذهاب/إياب عبر JSON بلا فقد");
        check(applied.colors.equals(colors), "ألوان ذهاب/إياب عبر JSON");
        // JSON بمعرّف بديل قديم يُستورد موحّداً
        String legacyJson = json.replace("\"hourglass\"", "\"simple\"");
        List<ClockTemplateLogic.Template> legacyImported =
                ClockTemplateLogic.importJson(legacyJson);
        check("minimal".equals(legacyImported.get(0).styleId), "استيراد بديل simple يوحّد minimal");
    }

    private static void testLegacyGeometryKeys() {
        Map<String, Object> legacy = new LinkedHashMap<String, Object>();
        legacy.put("scale_pct", Double.valueOf(120));
        legacy.put("corner_radius_pct", Double.valueOf(40));
        legacy.put("opacity_pct", Double.valueOf(66));
        ClockDisplayLogic.StyleProfile p =
                ClockIntegrationLogic.profileFromGeometry(legacy, ClockDisplayLogic.STYLE_RING);
        check(
                p.sizePct == 120 && p.cornerPct == 40 && p.discOpacityPct == 66,
                "مفاتيح هندسة قديمة تُقرأ");
        // الحديث يغلب القديم عند وجودهما
        legacy.put("size_pct", Double.valueOf(90));
        check(
                ClockIntegrationLogic.profileFromGeometry(legacy, ClockDisplayLogic.STYLE_RING)
                                .sizePct
                        == 90,
                "مفتاح حديث يغلب القديم");
    }

    private static void testColorProfileStorage() {
        // حفظ/استرجاع بروفيل كل شكل بمفتاحه الرسمي (تسلسل نقي
        // هو ما يكتبه ClockStore في SharedPreferences)
        for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
            ClockColorLogic.Profile profile =
                    ClockColorLogic.defaultProfile(ClockIntegrationLogic.canonicalId(style));
            profile.focusColor = 0xFF000000 | (style * 7919);
            profile.overlayAlphaPct = style * 7 % 91;
            String saved = ClockColorLogic.serialize(profile);
            ClockColorLogic.Profile back =
                    ClockColorLogic.deserializeOrDefault(
                            saved, ClockIntegrationLogic.canonicalId(style));
            check(back.equals(profile.sanitized()), "حفظ/استرجاع لون نمط " + style);
        }
        // فساد محفوظ يعود لافتراضيات الشكل الصحيح لا غيره
        check(
                ClockColorLogic.deserializeOrDefault("فساد", "digits")
                        .equals(ClockColorLogic.defaultProfile("digits")),
                "فساد لون يعود لافتراضيات شكله");
        check(
                !ClockColorLogic.defaultProfile("digits")
                        .equals(ClockColorLogic.defaultProfile("minimal")),
                "افتراضيات الأشكال متمايزة");
    }

    private static void testColorLayers() {
        ClockColorLogic.Profile profile = ClockColorLogic.defaultProfile("ring");
        int[] seen = new int[ClockIntegrationLogic.COLOR_LAYER_COUNT];
        for (int layer = 0; layer < ClockIntegrationLogic.COLOR_LAYER_COUNT; layer++) {
            int color = 0xFF100000 + layer * 0x010101;
            ClockIntegrationLogic.setLayerColor(profile, layer, color);
            seen[layer] = ClockIntegrationLogic.layerColor(profile, layer);
            check(seen[layer] == color, "طبقة لون " + layer);
            check(ClockIntegrationLogic.colorLayerNameAr(layer).length() > 0, "اسم طبقة " + layer);
        }
        check(
                profile.focusColor == seen[0] && profile.gradientEndColor == seen[10],
                "طبقات تكتب الحقول الصحيحة");
        check(
                ClockIntegrationLogic.normalizeLayer(-1) == 0
                        && ClockIntegrationLogic.normalizeLayer(99) == 0,
                "طبقة مجهولة تعود للأولى");
    }

    private static void testBackingAndContrast() {
        check(ClockIntegrationLogic.backingAlpha(0, 0) == 0, "لا طبقة لا عتمة");
        check(ClockIntegrationLogic.backingAlpha(100, 0) == 255, "قرص كامل معتم");
        check(ClockIntegrationLogic.backingAlpha(0, 90) == Math.round(0.9f * 255f), "طبقة وحدها");
        int both = ClockIntegrationLogic.backingAlpha(72, 52);
        check(
                both == ClockIntegrationLogic.backingAlpha(72, 0)
                        && both > ClockIntegrationLogic.backingAlpha(0, 52),
                "العتمة هي الأعلى من الطبقتين لا تراكبهما");
        // افتراضيات كل شكل: أرقام مقروءة (نص كبير 3:1) فوق
        // أسوأ خلفية بفضل طبقة التباين والقرص معاً
        for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
            ClockColorLogic.Profile profile =
                    ClockColorLogic.defaultProfile(ClockIntegrationLogic.canonicalId(style));
            int disc = ClockDisplayLogic.defaultProfile(style).discOpacityPct;
            double worst = ClockIntegrationLogic.worstDigitsContrast(profile, disc);
            check(worst >= 3.0, "تباين افتراضي مقروء نمط " + style + ": " + worst);
        }
        // إطفاء الطبقتين مع أرقام بيضاء يكشف الضعف للمؤشر
        ClockColorLogic.Profile bare = ClockColorLogic.defaultProfile("ring");
        bare.overlayAlphaPct = 0;
        check(
                ClockIntegrationLogic.worstDigitsContrast(bare, 0) < 3.0,
                "بلا طبقة تباين يظهر الضعف");
    }

    private static void testFitSize() {
        int[] fit = ClockIntegrationLogic.fitSizeDp(380, 240, 360, 368);
        check(fit[0] == 360 && fit[1] <= 368 && fit[1] >= 220, "عريض يناسب العرض بنسبة محفوظة");
        fit = ClockIntegrationLogic.fitSizeDp(200, 380, 360, 368);
        check(fit[1] == 368 && fit[0] < 200, "طولي يناسب الارتفاع بنسبة محفوظة");
        fit = ClockIntegrationLogic.fitSizeDp(300, 300, 800, 800);
        check(fit[0] == 300 && fit[1] == 300, "لا تكبير فوق المرغوب");
        fit = ClockIntegrationLogic.fitSizeDp(460, 560, 320, 200);
        check(fit[0] <= 320 && fit[1] <= 200, "لا تجاوز متاحاً صغيراً أبداً");
        fit = ClockIntegrationLogic.fitSizeDp(300, 300, 0, 0);
        check(fit[0] == 300 && fit[1] == 300, "متاح مجهول يعيد المرغوب");
        // كل شكل بافتراضياته داخل شاشة هاتف ضيقة
        for (int style = 0; style < ClockDisplayLogic.STYLE_COUNT; style++) {
            int[] desired =
                    ClockDisplayLogic.desiredSizeDp(
                            style, ClockDisplayLogic.defaultProfile(style), 1f);
            int[] sized = ClockIntegrationLogic.fitSizeDp(desired[0], desired[1], 328, 360);
            check(
                    sized[0] <= 328 && sized[1] <= 360 && sized[0] > 100 && sized[1] > 80,
                    "حجم آمن نمط " + style);
        }
    }

    private static void testTemplateApplyState() {
        // تطبيق قالب على حالة: شكل وهندسة وألوان معاً
        ClockTemplateLogic.Template template =
                ClockIntegrationLogic.templateFromState(
                        "ليلي",
                        ClockDisplayLogic.STYLE_PULSE_WAVE,
                        extremeProfile(false),
                        ClockColorLogic.defaultProfile("pulse_wave"));
        ClockTemplateLogic.Applied applied = ClockTemplateLogic.apply(template);
        int style = ClockIntegrationLogic.styleIndex(applied.styleId);
        check(style == ClockDisplayLogic.STYLE_PULSE_WAVE, "تطبيق قالب يعيد شكله");
        check(
                ClockIntegrationLogic.profileFromGeometry(applied.geometry, style)
                        .sameValues(extremeProfile(false)),
                "تطبيق قالب يعيد هندسته");
        check(
                applied.colors.equals(ClockColorLogic.defaultProfile("pulse_wave")),
                "تطبيق قالب يعيد ألوانه");
    }

    private static void testI18nCoverage() {
        // كل نص جديد في اللوحة مترجم للغات الخمس غير العربية
        String[] keys = {
            "تخصيص الساعة يدوياً",
            "ألوان هذا الشكل",
            "قوالب الشكل",
            "حفظ كقالب",
            "تطبيق القالب",
            "تصدير القوالب إلى ملف JSON",
            "استيراد قوالب من ملف JSON",
            "إعادة ضبط هذا الشكل وألوانه",
            "تقدّم التركيز",
            "طبقة التباين",
            "بداية التدرّج",
            "حلقة مزدوجة",
            "ساعة رملية",
            "عدّاد خطي عمودي",
            "هندسة الشكل",
            "عتمة طبقة التباين خلف الساعة",
            "صيغة HEX غير صالحة: اكتب #RRGGBB أو #AARRGGBB " + "بأرقام سداسية عشرية",
        };
        String[] langs = {"en", "fr", "es", "tr", "ur"};
        for (String key : keys) {
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, key), "ترجمة " + lang + ": " + key);
            }
        }
        // أسماء الأشكال والطبقات كلها مترجمة
        for (int i = 0; i < ClockDisplayLogic.STYLE_COUNT; i++) {
            String name = ClockDisplayLogic.styleNameAr(i);
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, name), "ترجمة شكل " + lang + ": " + name);
            }
        }
        for (int i = 0; i < ClockIntegrationLogic.COLOR_LAYER_COUNT; i++) {
            String name = ClockIntegrationLogic.colorLayerNameAr(i);
            for (String lang : langs) {
                check(I18n.hasTranslation(lang, name), "ترجمة طبقة " + lang + ": " + name);
            }
        }
    }
}
