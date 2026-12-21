package io.github.asaso.mahami;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * طبقة دمج ساعة التركيز (6.9-beta): الربط النقي بين مسار الأشكال/الهندسة (ClockDisplayLogic) ومسار
 * الألوان/القوالب (ClockColorLogic/ClockTemplateLogic). بلا Android إطلاقاً حتى تُختبر على JVM:
 * توحيد معرّفات الأنماط، تحويل ملف الهندسة StyleProfile إلى خريطة قالب والعكس ذهاباً وإياباً بلا
 * فقد، طبقات الألوان القابلة للتحرير، وملاءمة حجم الساعة داخل مساحة آمنة.
 *
 * <p>المعرّفات الرسمية هي معرّفات مسار الأشكال حرفياً
 * (ring/digits/arc_bar/minimal/double_ring/wide_arc/
 * huge_digits/hourglass/pulse_wave/pie_sector/industrial/ linear_h/linear_v) لأن ملفات الهندسة
 * المحفوظة clock_profile_<id> مبنية عليها، وبروفيلات اللون clock_color_<id> والقوالب تتبعها. أسماء
 * مسار الألوان قبل الدمج (big_digits/arc/simple) بدائل قراءة فقط تُطبَّع هنا وفي
 * ClockColorLogic.canonicalStyleId ولا تُحفظ أبداً. توافق 6.8: أرقام الأنماط 0..3 ومفاتيحها القديمة
 * لم تتغير (في ClockDisplayLogic)، والأنماط التسعة الجديدة بلا حفظ قديم أصلاً.
 */
public final class ClockIntegrationLogic {
    private ClockIntegrationLogic() {}

    // ---------- توحيد المعرّفات ----------

    /** المعرّف الرسمي لرقم نمط (نفس ClockDisplayLogic.styleId). */
    public static String canonicalId(int style) {
        return ClockDisplayLogic.styleId(style);
    }

    /**
     * المعرّف الرسمي لمعرّف وارد من أي مسار، أو null إن كان مجهولاً فعلاً. يقبل البدائل القديمة
     * الثلاثة.
     */
    public static String canonicalId(String styleId) {
        return ClockColorLogic.canonicalStyleId(styleId);
    }

    /** رقم النمط لمعرّف وارد (رسمي/بديل)، أو -1 إن مجهول. */
    public static int styleIndex(String styleId) {
        String canonical = canonicalId(styleId);
        if (canonical == null) return -1;
        return ClockDisplayLogic.isValidStyleId(canonical)
                ? ClockDisplayLogic.styleFromId(canonical)
                : -1;
    }

    /**
     * هل يتطابق معرّفا المسارين لنفس الشكل؟ أي أن بروفيل اللون/القالب بهذا المعرّف يخص هذا الشكل
     * فعلاً.
     */
    public static boolean idsMatch(int style, String styleId) {
        String canonical = canonicalId(styleId);
        return canonical != null && canonical.equals(canonicalId(style));
    }

    /**
     * مفتاح حفظ بروفيل لون شكل برقمه: clock_color_<رسمي>. مفتاح الحفظ القديم بالبديل (إن وجد من قبل
     * الدمج) يُقرأ ويُرحَّل في ClockStore، ولا يُكتب من جديد أبداً.
     */
    public static String colorStorageKey(int style) {
        return ClockColorLogic.storageKey(canonicalId(style));
    }

    /** مفتاح الحفظ القديم بالبديل لشكل، أو null إن لا بديل له. */
    public static String legacyColorStorageKey(int style) {
        switch (ClockDisplayLogic.normalizeStyle(style)) {
            case ClockDisplayLogic.STYLE_DIGITS:
                return "clock_color_" + ClockColorLogic.LEGACY_ID_BIG_DIGITS;
            case ClockDisplayLogic.STYLE_ARC_BAR:
                return "clock_color_" + ClockColorLogic.LEGACY_ID_ARC;
            case ClockDisplayLogic.STYLE_MINIMAL:
                return "clock_color_" + ClockColorLogic.LEGACY_ID_SIMPLE;
            default:
                return null;
        }
    }

    /**
     * مرحلة لون من مرحلة بومودورو: الترقيم واحد في المسارين (0 عمل/تركيز، 1 قصيرة، 2 طويلة) لكن
     * التحويل صريح هنا حتى لا يعتمد الرسم على مصادفة ترقيم. المؤقّت الحر يمرّر مرحلة العمل فيأخذ
     * لون التركيز.
     */
    public static int colorPhase(int pomodoroPhase) {
        return ClockColorLogic.normalizePhase(pomodoroPhase);
    }

    // ---------- هندسة القالب: StyleProfile ⇄ خريطة ----------

    /**
     * مفاتيح هندسة القالب بترتيب ثابت. الحدود في ClockTemplateLogic.geometryRange مطابقة لحدود
     * StyleProfile حرفياً (size 60..160، aspect 55..180، thickness 50..200، font 70..160، corner
     * 0..100، gap 0..220، speed 50..200، disc 0..100، secondary 10..92، sweep عبر arc_sweep_deg
     * ‏90..360 داخل 30..360، ticks عبر tick_count ‏0..60 داخل 0..120) فيذهب أي ملف صالح ويعود بلا
     * قصّ ولا فقد.
     */
    public static LinkedHashMap<String, Object> geometryToMap(
            ClockDisplayLogic.StyleProfile raw, int style) {
        ClockDisplayLogic.StyleProfile p = ClockDisplayLogic.sanitizeProfile(style, raw);
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        putNum(map, "size_pct", p.sizePct);
        putNum(map, "aspect_pct", p.aspectPct);
        putNum(map, "thickness_pct", p.thicknessPct);
        putNum(map, "font_pct", p.fontPct);
        putNum(map, "cap_style", p.capStyle);
        putNum(map, "corner_pct", p.cornerPct);
        putNum(map, "gap_pct", p.gapPct);
        putNum(map, "marker_mode", p.markerMode);
        putNum(map, "digit_weight", p.digitWeight);
        putNum(map, "digit_style", p.digitStyle);
        map.put("tabular", Boolean.valueOf(p.tabular));
        putNum(map, "seconds_mode", p.secondsMode);
        map.put("show_rounds", Boolean.valueOf(p.showRounds));
        map.put("show_phase", Boolean.valueOf(p.showPhase));
        map.put("show_description", Boolean.valueOf(p.showDescription));
        putNum(map, "motion", p.motion);
        putNum(map, "motion_speed_pct", p.motionSpeedPct);
        putNum(map, "disc_opacity_pct", p.discOpacityPct);
        putNum(map, "secondary_pct", p.secondaryPct);
        putNum(map, "arc_sweep_deg", p.sweepDeg);
        putNum(map, "tick_count", p.tickCount);
        return map;
    }

    private static void putNum(Map<String, Object> map, String key, int value) {
        map.put(key, Double.valueOf(value));
    }

    /**
     * ملف هندسة من خريطة قالب فوق افتراضيات الشكل: المفاتيح المعروفة بأنواعها الصحيحة فقط تُطبَّق،
     * والمجهولة أو خاطئة النوع تُتجاهل (قالب من إصدار آخر لا يكسر الشكل)، ثم يُقيَّد الكل بحدود
     * StyleProfile. مفاتيح قديمة من قوالب ما قبل الدمج تُقرأ عند غياب مقابلها الحديث: scale_pct
     * للحجم، corner_radius_pct للاستدارة، opacity_pct لعتمة القرص.
     */
    public static ClockDisplayLogic.StyleProfile profileFromGeometry(
            Map<String, Object> geometry, int style) {
        ClockDisplayLogic.StyleProfile p = ClockDisplayLogic.defaultProfile(style);
        if (geometry == null) return p;
        p.sizePct = num(geometry, "size_pct", num(geometry, "scale_pct", p.sizePct));
        p.aspectPct = num(geometry, "aspect_pct", p.aspectPct);
        p.thicknessPct = num(geometry, "thickness_pct", p.thicknessPct);
        p.fontPct = num(geometry, "font_pct", p.fontPct);
        p.capStyle = num(geometry, "cap_style", p.capStyle);
        p.cornerPct = num(geometry, "corner_pct", num(geometry, "corner_radius_pct", p.cornerPct));
        p.gapPct = num(geometry, "gap_pct", p.gapPct);
        p.markerMode = num(geometry, "marker_mode", p.markerMode);
        p.digitWeight = num(geometry, "digit_weight", p.digitWeight);
        p.digitStyle = num(geometry, "digit_style", p.digitStyle);
        p.tabular = flag(geometry, "tabular", p.tabular);
        p.secondsMode = num(geometry, "seconds_mode", p.secondsMode);
        p.showRounds = flag(geometry, "show_rounds", p.showRounds);
        p.showPhase = flag(geometry, "show_phase", p.showPhase);
        p.showDescription = flag(geometry, "show_description", p.showDescription);
        p.motion = num(geometry, "motion", p.motion);
        p.motionSpeedPct = num(geometry, "motion_speed_pct", p.motionSpeedPct);
        p.discOpacityPct =
                num(geometry, "disc_opacity_pct", num(geometry, "opacity_pct", p.discOpacityPct));
        p.secondaryPct = num(geometry, "secondary_pct", p.secondaryPct);
        p.sweepDeg = num(geometry, "arc_sweep_deg", p.sweepDeg);
        p.tickCount = num(geometry, "tick_count", p.tickCount);
        return ClockDisplayLogic.sanitizeProfile(style, p);
    }

    private static int num(Map<String, Object> map, String key, int fallback) {
        Object value = map.get(key);
        if (!(value instanceof Number)) return fallback;
        double v = ((Number) value).doubleValue();
        if (Double.isNaN(v) || Double.isInfinite(v)) return fallback;
        return (int) Math.round(v);
    }

    private static boolean flag(Map<String, Object> map, String key, boolean fallback) {
        Object value = map.get(key);
        return value instanceof Boolean ? ((Boolean) value).booleanValue() : fallback;
    }

    /**
     * قالب كامل من الحالة الحالية: شكل + هندسته + ألوانه. التحقق من الاسم والحدود في
     * ClockTemplateLogic.add.
     */
    public static ClockTemplateLogic.Template templateFromState(
            String name,
            int style,
            ClockDisplayLogic.StyleProfile geometry,
            ClockColorLogic.Profile colors) {
        return new ClockTemplateLogic.Template(
                name,
                canonicalId(style),
                geometryToMap(geometry, style),
                colors == null
                        ? ClockColorLogic.defaultProfile(canonicalId(style))
                        : colors.copy());
    }

    // ---------- طبقات الألوان القابلة للتحرير ----------

    public static final int LAYER_FOCUS = 0;
    public static final int LAYER_SHORT_BREAK = 1;
    public static final int LAYER_LONG_BREAK = 2;
    public static final int LAYER_TRACK = 3;
    public static final int LAYER_BORDER = 4;
    public static final int LAYER_DIGITS = 5;
    public static final int LAYER_TEXT = 6;
    public static final int LAYER_INDICATOR = 7;
    public static final int LAYER_OVERLAY = 8;
    public static final int LAYER_GRADIENT_START = 9;
    public static final int LAYER_GRADIENT_END = 10;
    public static final int COLOR_LAYER_COUNT = 11;

    /** اسم طبقة لون بالعربية (مفتاح I18n عند العرض). */
    public static String colorLayerNameAr(int layer) {
        switch (layer) {
            case LAYER_FOCUS:
                return "تقدّم التركيز";
            case LAYER_SHORT_BREAK:
                return "تقدّم الاستراحة القصيرة";
            case LAYER_LONG_BREAK:
                return "تقدّم الاستراحة الطويلة";
            case LAYER_TRACK:
                return "المسار الخلفي";
            case LAYER_BORDER:
                return "الحدود والتدريج";
            case LAYER_DIGITS:
                return "الأرقام";
            case LAYER_TEXT:
                return "النصوص الوصفية";
            case LAYER_INDICATOR:
                return "المؤشر والثواني";
            case LAYER_OVERLAY:
                return "طبقة التباين";
            case LAYER_GRADIENT_START:
                return "بداية التدرّج";
            case LAYER_GRADIENT_END:
                return "نهاية التدرّج";
            default:
                return "تقدّم التركيز";
        }
    }

    public static int normalizeLayer(int layer) {
        return layer >= 0 && layer < COLOR_LAYER_COUNT ? layer : LAYER_FOCUS;
    }

    /** لون طبقة من بروفيل؛ بروفيل فارغ = افتراضيات الحلقة. */
    public static int layerColor(ClockColorLogic.Profile profile, int layer) {
        ClockColorLogic.Profile p =
                profile == null
                        ? ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING)
                        : profile;
        switch (normalizeLayer(layer)) {
            case LAYER_SHORT_BREAK:
                return p.shortBreakColor;
            case LAYER_LONG_BREAK:
                return p.longBreakColor;
            case LAYER_TRACK:
                return p.trackColor;
            case LAYER_BORDER:
                return p.borderColor;
            case LAYER_DIGITS:
                return p.digitsColor;
            case LAYER_TEXT:
                return p.textColor;
            case LAYER_INDICATOR:
                return p.indicatorColor;
            case LAYER_OVERLAY:
                return p.overlayColor;
            case LAYER_GRADIENT_START:
                return p.gradientStartColor;
            case LAYER_GRADIENT_END:
                return p.gradientEndColor;
            default:
                return p.focusColor;
        }
    }

    /** كتابة لون طبقة في بروفيل (يُعدَّل في مكانه للواجهة). */
    public static void setLayerColor(ClockColorLogic.Profile profile, int layer, int color) {
        if (profile == null) return;
        switch (normalizeLayer(layer)) {
            case LAYER_SHORT_BREAK:
                profile.shortBreakColor = color;
                break;
            case LAYER_LONG_BREAK:
                profile.longBreakColor = color;
                break;
            case LAYER_TRACK:
                profile.trackColor = color;
                break;
            case LAYER_BORDER:
                profile.borderColor = color;
                break;
            case LAYER_DIGITS:
                profile.digitsColor = color;
                break;
            case LAYER_TEXT:
                profile.textColor = color;
                break;
            case LAYER_INDICATOR:
                profile.indicatorColor = color;
                break;
            case LAYER_OVERLAY:
                profile.overlayColor = color;
                break;
            case LAYER_GRADIENT_START:
                profile.gradientStartColor = color;
                break;
            case LAYER_GRADIENT_END:
                profile.gradientEndColor = color;
                break;
            default:
                profile.focusColor = color;
                break;
        }
    }

    /**
     * عتمة لوحة/قرص القراءة الفعلية 0..255 بلون طبقة التباين: الأعلى من عتمة قرص الهندسة وعتمة طبقة
     * التباين، لا تراكبهما، لأن الطبقتين لغرض واحد (مقروئية فوق الخلفية) وافتراضيات كل مسار مضبوطة
     * وحدها. رفع أيٍّ منهما يرفع العتمة، وخفض واحدة لا يشفّف اللوحة ما دامت الأخرى عالية، فتبقى
     * الأرقام البيضاء الافتراضية مقروءة ما لم يخفّض المستخدم الطبقتين معاً بوعي.
     */
    public static int backingAlpha(int discOpacityPct, int overlayAlphaPct) {
        int disc = ClockDisplayLogic.clampInt(discOpacityPct, 0, 100);
        int overlay =
                ClockColorLogic.clampPct(overlayAlphaPct, ClockColorLogic.MAX_OVERLAY_ALPHA_PCT);
        return Math.round(Math.max(disc, overlay) * 255f / 100f);
    }

    /**
     * أسوأ تباين للأرقام فوق لوحة القراءة على خلفية بيضاء أو سوداء (أيهما أسوأ): مؤشر مقروئية
     * للواجهة، لا قيد يمنع التخصيص اليدوي. دون 3.0 يضعف حتى النص الكبير.
     */
    public static double worstDigitsContrast(ClockColorLogic.Profile profile, int discOpacityPct) {
        ClockColorLogic.Profile p =
                profile == null
                        ? ClockColorLogic.defaultProfile(ClockColorLogic.STYLE_RING)
                        : profile.sanitized();
        int backing =
                ClockColorLogic.withAlpha(
                        p.overlayColor, backingAlpha(discOpacityPct, p.overlayAlphaPct));
        int overWhite = ClockColorLogic.compositeOver(backing, ClockColorLogic.COLOR_WHITE);
        int overBlack = ClockColorLogic.compositeOver(backing, ClockColorLogic.COLOR_BLACK);
        return Math.min(
                ClockColorLogic.contrastRatio(p.digitsColor, overWhite),
                ClockColorLogic.contrastRatio(p.digitsColor, overBlack));
    }

    // ---------- ملاءمة الحجم داخل مساحة آمنة ----------

    /**
     * حجم ساعة dp داخل متاح لا يتجاوزه أبداً مع حفظ النسبة: المرغوب من desiredSizeDp يُصغَّر بنفس
     * النسبة حتى يناسب العرض والارتفاع معاً، ولا يُكبَّر فوق المرغوب. متاح غير صالح يعيد المرغوب
     * مقيّداً بحدود معقولة. النتيجة {عرض، ارتفاع} لا تقل عن 120×100 إلا إن كان المتاح نفسه أصغر،
     * فلا قصّ عند الحواف أبداً.
     */
    public static int[] fitSizeDp(int desiredW, int desiredH, int availW, int availH) {
        int wantW = Math.max(1, desiredW);
        int wantH = Math.max(1, desiredH);
        if (availW <= 0 || availH <= 0) {
            return new int[] {Math.min(wantW, 460), Math.min(wantH, 560)};
        }
        float scale = Math.min(1f, Math.min((float) availW / wantW, (float) availH / wantH));
        int w = Math.max(1, Math.round(wantW * scale));
        int h = Math.max(1, Math.round(wantH * scale));
        return new int[] {Math.min(w, availW), Math.min(h, availH)};
    }
}
