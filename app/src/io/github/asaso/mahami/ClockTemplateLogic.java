package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * قوالب شكل ساعة التركيز المخصصة (6.9-beta): منطق نقي بلا Android. القالب = اسم + معرّف نمط +
 * إعدادات هندسية عامة (خريطة مفاتيح لقيم رقمية/منطقية فقط) + بروفيل لون من ClockColorLogic، حتى لا
 * يعتمد على تنفيذ الأشكال نفسه.
 *
 * <p>الاستيراد/التصدير JSON بيانات فقط: قارئ وكاتب صارمان بلا مكتبات، بأسلوب AgentJson. لا CSS ولا
 * SVG ولا أي محتوى تنفيذي: الحقول المجهولة مرفوضة، والقيم الهندسية خارج حدود آمنة للعرض والحواف
 * (Insets) مرفوضة في الاستيراد (لا تُقصّ بصمت)، وتُقصّ فقط في sanitized المحلي. نص التصدير نفسه
 * صالح لحفظ القوالب محلياً بمفتاح KEY_TEMPLATES.
 */
public final class ClockTemplateLogic {
    private ClockTemplateLogic() {}

    public static final int MAX_TEMPLATES = 50;
    public static final int MAX_NAME_LENGTH = 40;
    public static final int MAX_GEOMETRY_ENTRIES = 32;
    public static final int MAX_GEOMETRY_KEY_LENGTH = 32;

    /** سقف حجم نص الاستيراد بالأحرف (نحو 64KB). */
    public static final int MAX_IMPORT_CHARS = 65536;

    private static final int MAX_JSON_DEPTH = 10;
    private static final int MAX_JSON_STRING_LENGTH = 256;

    public static final String JSON_FORMAT = "mahami-clock-templates";
    public static final int JSON_VERSION = 1;

    /** مفتاح الحفظ المحلي لقائمة القوالب (نص JSON المصدَّر). */
    public static final String KEY_TEMPLATES = "clock_templates_json";

    /** خطأ قالب/استيراد برسالة عربية صالحة للعرض على المستخدم. */
    public static final class TemplateException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        public TemplateException(String message) {
            super(message);
        }
    }

    // ---------- نموذج القالب ----------

    /**
     * قالب شكل مخصص. geometry قيمها Double أو Boolean حصراً بمفاتيح [a-z][a-z0-9_]*؛ انظر حدود
     * المفاتيح المعروفة في geometryRange. المفاتيح المجهولة محفوظة كما هي ضمن حدود عامة آمنة ولا
     * تُطبَّق أبداً إلا إن عرفها منفّذ الشكل.
     */
    public static final class Template {
        public String name;
        public String styleId;
        public final LinkedHashMap<String, Object> geometry;
        public ClockColorLogic.Profile colors;

        public Template(
                String name,
                String styleId,
                Map<String, Object> geometry,
                ClockColorLogic.Profile colors) {
            this.name = name == null ? "" : name.trim();
            // توحيد المعرّف فوراً: البدائل القديمة (big_digits/
            // arc/simple) تصبح الرسمية، والمجهول يبقى كما هو
            // حتى يرفضه validate برسالة واضحة لا بصمت.
            String canonical = ClockColorLogic.canonicalStyleId(styleId);
            this.styleId = canonical != null ? canonical : styleId;
            this.geometry = new LinkedHashMap<>();
            if (geometry != null) this.geometry.putAll(geometry);
            this.colors = colors == null ? ClockColorLogic.defaultProfile(styleId) : colors.copy();
        }

        public Template copy() {
            return new Template(name, styleId, geometry, colors);
        }

        /**
         * نسخة منقّاة للاستعمال المحلي: الاسم مقصوص الطرفين، النمط المجهول يعود للحلقة، مفاتيح/قيم
         * هندسية غير صالحة تُحذف، والأرقام تُقصّ لحدودها الآمنة، ونسب الألوان تُقصّ. لا تُستخدم في
         * الاستيراد (يرفض بدلاً).
         */
        public Template sanitized() {
            LinkedHashMap<String, Object> clean = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : geometry.entrySet()) {
                if (clean.size() >= MAX_GEOMETRY_ENTRIES) break;
                String key = e.getKey();
                if (!isValidGeometryKey(key)) continue;
                Object value = e.getValue();
                if (value instanceof Boolean) {
                    clean.put(key, value);
                } else if (value instanceof Number) {
                    double v = ((Number) value).doubleValue();
                    if (Double.isNaN(v) || Double.isInfinite(v)) {
                        continue;
                    }
                    double[] range = geometryRange(key);
                    v = Math.max(range[0], Math.min(range[1], v));
                    if (range[2] == 1) v = Math.round(v);
                    clean.put(key, Double.valueOf(v));
                }
            }
            ClockColorLogic.Profile profile =
                    colors == null ? ClockColorLogic.defaultProfile(styleId) : colors.sanitized();
            return new Template(name, ClockColorLogic.normalizeStyleId(styleId), clean, profile);
        }
    }

    /** لقطة تطبيق قالب: ما يطبّقه منفّذ الشكل فعلياً (نسخ). */
    public static final class Applied {
        public final String name;
        public final String styleId;
        public final LinkedHashMap<String, Object> geometry;
        public final ClockColorLogic.Profile colors;

        private Applied(Template t) {
            name = t.name;
            styleId = t.styleId;
            geometry = new LinkedHashMap<>(t.geometry);
            colors = t.colors.copy();
        }

        /** قيمة هندسية رقمية أو الافتراضي إن غابت/ليست رقمية. */
        public double number(String key, double fallback) {
            Object v = geometry.get(key);
            return v instanceof Number ? ((Number) v).doubleValue() : fallback;
        }

        /** قيمة هندسية منطقية أو الافتراضي إن غابت/ليست منطقية. */
        public boolean flag(String key, boolean fallback) {
            Object v = geometry.get(key);
            return v instanceof Boolean ? ((Boolean) v).booleanValue() : fallback;
        }
    }

    // ---------- التحقق من الاسم والهندسة ----------

    /**
     * اسم صالح: بعد قصّ الطرفين 1..40 حرفاً، بلا رموز تحكم ولا < أو > (يُعرض كنص دائماً ولا يُفسَّر
     * كترميز أبداً).
     */
    public static boolean isValidName(String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F || c == '<' || c == '>') {
                return false;
            }
        }
        return true;
    }

    /** مفتاح مقارنة الأسماء: مقصوص وبحروف صغيرة (تكرار ممنوع). */
    public static String nameKey(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    /** مفتاح هندسي: [a-z][a-z0-9_]{0,31} فقط. */
    public static boolean isValidGeometryKey(String key) {
        if (key == null || key.isEmpty() || key.length() > MAX_GEOMETRY_KEY_LENGTH) return false;
        char first = key.charAt(0);
        if (first < 'a' || first > 'z') return false;
        for (int i = 1; i < key.length(); i++) {
            char c = key.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
            if (!ok) return false;
        }
        return true;
    }

    /**
     * حدود قيمة هندسية رقمية {أدنى، أقصى، 1=عدد صحيح إلزامي}. المفاتيح المعروفة بحدود تحفظ العرض
     * والحواف: نسب الحشو/ الحواف padding_pct/inset_pct حتى 25% فقط، الأحجام حتى 160%، السُمك
     * 50..200%، الخط 70..160%، القوس 30..360°. المجهولة بحدود عامة حسب اللاحقة: _pct ‏0..300، _deg
     * ‏-360..360، _count ‏0..240 صحيحاً، وغيرها ±1000.
     */
    public static double[] geometryRange(String key) {
        if (key == null) return new double[] {-1000, 1000, 0};
        switch (key) {
            case "thickness_pct":
                return range(50, 200, 0);
            case "font_pct":
                return range(70, 160, 0);
            // حجم الشكل الكلي بحدود ملف الهندسة نفسه (60..160)؛
            // computeLayout يقيّد الرسم داخل الحاوية دائماً فلا
            // قصّ مهما كبر الحجم المطلوب.
            case "size_pct":
                return range(60, 160, 0);
            case "scale_pct":
                return range(50, 150, 0);
            case "stroke_pct":
                return range(10, 300, 0);
            case "corner_radius_pct":
                return range(0, 50, 0);
            // مفاتيح هندسة الدمج (ClockIntegrationLogic) بحدود
            // StyleProfile نفسها حرفياً حتى يذهب القالب ويعود
            // بلا فقد. gap مسافة داخلية بين الحلقة والأرقام
            // يقيّدها computeLayout بنصف القطر، لا حشو حواف،
            // لذا 0..220 آمنة ولا تمسّ Insets.
            case "aspect_pct":
                return range(55, 180, 0);
            case "corner_pct":
                return range(0, 100, 0);
            case "gap_pct":
                return range(0, 220, 0);
            case "motion_speed_pct":
                return range(50, 200, 0);
            case "disc_opacity_pct":
                return range(0, 100, 0);
            case "secondary_pct":
                return range(10, 92, 0);
            case "cap_style":
                return range(0, 1, 1);
            case "marker_mode":
                return range(0, 3, 1);
            case "digit_weight":
                return range(0, 2, 1);
            case "digit_style":
                return range(0, 3, 1);
            case "seconds_mode":
                return range(0, 2, 1);
            case "motion":
                return range(0, 2, 1);
            case "padding_pct":
            case "inset_pct":
                return range(0, 25, 0);
            case "opacity_pct":
                return range(10, 100, 0);
            case "arc_start_deg":
            case "rotation_deg":
                return range(-360, 360, 0);
            case "arc_sweep_deg":
                return range(30, 360, 0);
            case "tick_count":
                return range(0, 120, 1);
            case "segment_count":
                return range(1, 64, 1);
            case "dot_count":
                return range(0, 24, 1);
            case "ring_count":
                return range(1, 4, 1);
            case "scene_code":
                return range(0, 10, 1);
            case "design_code":
                return range(0, 21, 1);
            case "anim_code":
                return range(0, 5, 1);
            default:
                if (key.endsWith("_pct")) return range(0, 300, 0);
                if (key.endsWith("_deg")) return range(-360, 360, 0);
                if (key.endsWith("_count")) return range(0, 240, 1);
                return range(-1000, 1000, 0);
        }
    }

    private static double[] range(double min, double max, int integer) {
        return new double[] {min, max, integer};
    }

    /**
     * تحقق صارم من قالب: يعيد رسالة خطأ عربية أو null إن صلح. لا يقصّ شيئاً؛ خارج الحدود مرفوض كما
     * في الاستيراد.
     */
    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String tf(String lang, String template, Object... args) {
        String translated = tr(lang, template);
        try {
            return String.format(I18n.localeFor(lang), translated, args);
        } catch (Exception e) {
            return translated;
        }
    }

    public static String validate(Template t) {
        return validate(t, "ar");
    }

    public static String validate(Template t, String lang) {
        if (t == null) return tr(lang, "القالب فارغ");
        if (!isValidName(t.name)) {
            return tf(
                    lang,
                    "اسم القالب يجب أن يكون 1 إلى %s حرفاً بلا رموز تحكم أو < >",
                    MAX_NAME_LENGTH);
        }
        if (!ClockColorLogic.isKnownStyle(t.styleId)) {
            return tf(lang, "نمط ساعة غير معروف: %s", t.styleId);
        }
        if (t.geometry.size() > MAX_GEOMETRY_ENTRIES) {
            return tf(lang, "إعدادات هندسية أكثر من المسموح (%s)", MAX_GEOMETRY_ENTRIES);
        }
        for (Map.Entry<String, Object> e : t.geometry.entrySet()) {
            String key = e.getKey();
            if (!isValidGeometryKey(key)) {
                return tf(lang, "مفتاح هندسي غير صالح: %s", key);
            }
            Object value = e.getValue();
            if (value instanceof Boolean) continue;
            if (!(value instanceof Number)) {
                return tf(lang, "قيمة هندسية ليست رقماً أو منطقية: %s", key);
            }
            double v = ((Number) value).doubleValue();
            if (Double.isNaN(v) || Double.isInfinite(v)) {
                return tf(lang, "قيمة هندسية غير منتهية: %s", key);
            }
            double[] r = geometryRange(key);
            if (v < r[0] || v > r[1]) {
                return tf(
                        lang,
                        "قيمة هندسية خارج الحدود الآمنة: %s = %s " + "(المسموح %s إلى %s)",
                        key,
                        formatNumber(v),
                        formatNumber(r[0]),
                        formatNumber(r[1]));
            }
            if (r[2] == 1 && v != Math.floor(v)) {
                return tf(lang, "قيمة هندسية يجب أن تكون عدداً صحيحاً: %s", key);
            }
        }
        if (t.colors == null) return tr(lang, "بروفيل ألوان القالب فارغ");
        if (t.colors.overlayAlphaPct < 0
                || t.colors.overlayAlphaPct > ClockColorLogic.MAX_OVERLAY_ALPHA_PCT) {
            return tf(
                    lang,
                    "شفافية طبقة التباين خارج 0 إلى %s",
                    ClockColorLogic.MAX_OVERLAY_ALPHA_PCT);
        }
        if (t.colors.glowIntensityPct < 0
                || t.colors.glowIntensityPct > ClockColorLogic.MAX_GLOW_INTENSITY_PCT) {
            return tf(lang, "شدّة التوهّج خارج 0 إلى %s", ClockColorLogic.MAX_GLOW_INTENSITY_PCT);
        }
        return null;
    }

    private static void requireValid(Template t) {
        requireValid(t, "ar");
    }

    private static void requireValid(Template t, String lang) {
        String error = validate(t, lang);
        if (error != null) throw new TemplateException(error);
    }

    // ---------- عمليات القائمة (نقية: لا تعدّل المدخلات) ----------

    /** قالب بالاسم (غير حسّاس لحالة الحروف) نسخةً، أو null. */
    public static Template find(List<Template> templates, String name) {
        if (templates == null) return null;
        String key = nameKey(name);
        for (Template t : templates) {
            if (t != null && nameKey(t.name).equals(key)) {
                return t.copy();
            }
        }
        return null;
    }

    public static boolean containsName(List<Template> templates, String name) {
        return find(templates, name) != null;
    }

    /** أسماء القوالب بترتيب القائمة. */
    public static List<String> names(List<Template> templates) {
        List<String> out = new ArrayList<>();
        if (templates != null) {
            for (Template t : templates) {
                if (t != null) out.add(t.name);
            }
        }
        return out;
    }

    /**
     * إضافة قالب لقائمة جديدة (الأصل لا يُعدَّل، والعناصر نسخ). تكرار الاسم مرفوض إلا
     * بـreplaceExisting=true فيُستبدل مكانه بوعي. تجاوز MAX_TEMPLATES مرفوض.
     */
    public static List<Template> add(
            List<Template> templates, Template template, boolean replaceExisting) {
        return add(templates, template, replaceExisting, "ar");
    }

    public static List<Template> add(
            List<Template> templates, Template template, boolean replaceExisting, String lang) {
        requireValid(template, lang);
        List<Template> out = copyList(templates);
        String key = nameKey(template.name);
        for (int i = 0; i < out.size(); i++) {
            if (nameKey(out.get(i).name).equals(key)) {
                if (!replaceExisting) {
                    throw new TemplateException(
                            tf(lang, "يوجد قالب بهذا الاسم: %s", template.name));
                }
                out.set(i, template.copy());
                return out;
            }
        }
        if (out.size() >= MAX_TEMPLATES) {
            throw new TemplateException(tf(lang, "بلغت الحد الأقصى للقوالب (%s)", MAX_TEMPLATES));
        }
        out.add(template.copy());
        return out;
    }

    /** حذف بالاسم؛ قائمة جديدة، وغياب الاسم يعيد نسخة كما هي. */
    public static List<Template> remove(List<Template> templates, String name) {
        List<Template> out = new ArrayList<>();
        String key = nameKey(name);
        if (templates != null) {
            for (Template t : templates) {
                if (t != null && !nameKey(t.name).equals(key)) {
                    out.add(t.copy());
                }
            }
        }
        return out;
    }

    /**
     * دمج قوالب مستوردة في قائمة جديدة بنفس قواعد add: التكرار مرفوض أو مستبدَل بوعي، والسقف محترم،
     * وأي خطأ يوقف الدمج كله فلا تُحفظ قائمة نصف مدمجة.
     */
    public static List<Template> merge(
            List<Template> existing, List<Template> imported, boolean replaceExisting) {
        return merge(existing, imported, replaceExisting, "ar");
    }

    public static List<Template> merge(
            List<Template> existing,
            List<Template> imported,
            boolean replaceExisting,
            String lang) {
        List<Template> out = copyList(existing);
        if (imported != null) {
            for (Template t : imported) {
                out = add(out, t, replaceExisting, lang);
            }
        }
        return out;
    }

    /** تطبيق قالب: لقطة منقّاة بنسخ مستقلة عن القالب المخزّن. */
    public static Applied apply(Template template) {
        return apply(template, "ar");
    }

    public static Applied apply(Template template, String lang) {
        requireValid(template, lang);
        return new Applied(template.sanitized());
    }

    private static List<Template> copyList(List<Template> templates) {
        List<Template> out = new ArrayList<>();
        if (templates != null) {
            for (Template t : templates) {
                if (t != null) out.add(t.copy());
            }
        }
        return out;
    }

    // ---------- تصدير JSON ----------
    // {"format":"mahami-clock-templates","version":1,
    //  "templates":[{"name":..,"style":"ring",
    //   "geometry":{"thickness_pct":120,"show_ticks":true},
    //   "colors":{"focus":"#AARRGGBB",...,"overlay":"#RRGGBB",
    //     "overlay_alpha_pct":22,"gradient_enabled":false,
    //     "gradient_start":"#..","gradient_end":"#..",
    //     "glow_enabled":true,"glow_intensity_pct":35}}]}

    /** تصدير قائمة قوالب JSON منسّقاً قابلاً للمشاركة والحفظ. */
    public static String exportJson(List<Template> templates) {
        return exportJson(templates, "ar");
    }

    public static String exportJson(List<Template> templates, String lang) {
        List<Template> list = templates == null ? new ArrayList<Template>() : templates;
        if (list.size() > MAX_TEMPLATES) {
            throw new TemplateException(tf(lang, "قوالب أكثر من المسموح (%s)", MAX_TEMPLATES));
        }
        List<String> seen = new ArrayList<>();
        for (Template t : list) {
            requireValid(t, lang);
            String key = nameKey(t.name);
            if (seen.contains(key)) {
                throw new TemplateException(tf(lang, "اسم قالب مكرر: %s", t.name));
            }
            seen.add(key);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"format\": ").append(quote(JSON_FORMAT));
        sb.append(",\n  \"version\": ").append(JSON_VERSION);
        sb.append(",\n  \"templates\": [");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('\n');
            appendTemplateJson(sb, list.get(i));
        }
        if (!list.isEmpty()) sb.append('\n').append("  ");
        sb.append("]\n}\n");
        return sb.toString();
    }

    /** تصدير قالب واحد بنفس غلاف القائمة (عنصر واحد). */
    public static String exportTemplateJson(Template template) {
        List<Template> one = new ArrayList<>();
        one.add(template);
        return exportJson(one);
    }

    private static void appendTemplateJson(StringBuilder sb, Template t) {
        ClockColorLogic.Profile p = t.colors;
        sb.append("    {\n      \"name\": ").append(quote(t.name.trim()));
        sb.append(",\n      \"style\": ").append(quote(t.styleId));
        sb.append(",\n      \"geometry\": {");
        boolean first = true;
        for (Map.Entry<String, Object> e : t.geometry.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("\n        ").append(quote(e.getKey())).append(": ");
            Object v = e.getValue();
            if (v instanceof Boolean) {
                sb.append(((Boolean) v).booleanValue());
            } else {
                sb.append(formatNumber(((Number) v).doubleValue()));
            }
        }
        if (!first) sb.append("\n      ");
        sb.append('}');
        sb.append(",\n      \"colors\": {");
        appendColorField(sb, "focus", p.focusColor, true);
        appendColorField(sb, "short_break", p.shortBreakColor, false);
        appendColorField(sb, "long_break", p.longBreakColor, false);
        appendColorField(sb, "track", p.trackColor, false);
        appendColorField(sb, "border", p.borderColor, false);
        appendColorField(sb, "digits", p.digitsColor, false);
        appendColorField(sb, "text", p.textColor, false);
        appendColorField(sb, "indicator", p.indicatorColor, false);
        sb.append(",\n        \"overlay\": ")
                .append(quote(ClockColorLogic.toHexRgb(p.overlayColor)));
        sb.append(",\n        \"overlay_alpha_pct\": ").append(p.overlayAlphaPct);
        sb.append(",\n        \"gradient_enabled\": ").append(p.gradientEnabled);
        appendColorField(sb, "gradient_start", p.gradientStartColor, false);
        appendColorField(sb, "gradient_end", p.gradientEndColor, false);
        sb.append(",\n        \"glow_enabled\": ").append(p.glowEnabled);
        sb.append(",\n        \"glow_intensity_pct\": ").append(p.glowIntensityPct);
        sb.append("\n      }\n    }");
    }

    private static void appendColorField(StringBuilder sb, String key, int color, boolean first) {
        if (!first) sb.append(',');
        sb.append("\n        ")
                .append(quote(key))
                .append(": ")
                .append(quote(ClockColorLogic.toHexArgb(color)));
    }

    /** عدد JSON: الصحيح بلا كسر، وغيره بصيغة Double القياسية. */
    static String formatNumber(double v) {
        if (v == Math.floor(v) && Math.abs(v) < 1e15) {
            return String.valueOf((long) v);
        }
        return Double.toString(v);
    }

    /** اقتباس نص JSON آمن بأسلوب AgentJson.quoteJson. */
    static String quote(String text) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        return sb.append('"').toString();
    }

    // ---------- استيراد JSON صارم ----------

    /**
     * استيراد قائمة قوالب من JSON: الغلاف والحقول بالضبط كما في التصدير، لا حقول مجهولة ولا مكررة
     * ولا null ولا نصوص مكان أرقام/منطقيات، ألوان HEX صارمة، هندسة ضمن الحدود الآمنة (رفض لا قصّ)،
     * أسماء صالحة غير مكررة، وسقف حجم وعدد. أي خلل = TemplateException ولا شيء يُستورد.
     */
    public static List<Template> importJson(String text) {
        return importJson(text, "ar");
    }

    public static List<Template> importJson(String text, String lang) {
        if (text == null || text.trim().isEmpty()) {
            throw new TemplateException(tr(lang, "نص الاستيراد فارغ"));
        }
        if (text.length() > MAX_IMPORT_CHARS) {
            throw new TemplateException(
                    tf(lang, "حجم الاستيراد أكبر من %s حرفاً", MAX_IMPORT_CHARS));
        }
        Object root = new JsonParser(text, lang).parse();
        Map<String, Object> envelope = asObject(root, "الغلاف", lang);
        requireExactKeys(envelope, new String[] {"format", "version", "templates"}, "الغلاف", lang);
        Object format = envelope.get("format");
        if (!JSON_FORMAT.equals(format)) {
            throw new TemplateException(tf(lang, "صيغة ملف غير معروفة: %s", format));
        }
        int version = asInt(envelope.get("version"), "version", 1, Integer.MAX_VALUE, lang);
        if (version != JSON_VERSION) {
            throw new TemplateException(tf(lang, "إصدار قالب غير مدعوم: %s", version));
        }
        Object rawList = envelope.get("templates");
        if (!(rawList instanceof List)) {
            throw new TemplateException(tr(lang, "templates ليست قائمة"));
        }
        List<?> items = (List<?>) rawList;
        if (items.size() > MAX_TEMPLATES) {
            throw new TemplateException(tf(lang, "قوالب مستوردة أكثر من %s", MAX_TEMPLATES));
        }
        List<Template> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (Object item : items) {
            Template t = parseTemplate(item, lang);
            String key = nameKey(t.name);
            if (seen.contains(key)) {
                throw new TemplateException(tf(lang, "اسم قالب مكرر في الاستيراد: %s", t.name));
            }
            seen.add(key);
            out.add(t);
        }
        return out;
    }

    /** استيراد قالب واحد بالضبط من غلاف التصدير. */
    public static Template importTemplateJson(String text) {
        return importTemplateJson(text, "ar");
    }

    public static Template importTemplateJson(String text, String lang) {
        List<Template> list = importJson(text, lang);
        if (list.size() != 1) {
            throw new TemplateException(tf(lang, "المتوقع قالب واحد، وُجد %s", list.size()));
        }
        return list.get(0);
    }

    private static Template parseTemplate(Object item, String lang) {
        Map<String, Object> map = asObject(item, "القالب", lang);
        requireExactKeys(map, new String[] {"name", "style", "geometry", "colors"}, "القالب", lang);
        Object nameValue = map.get("name");
        if (!(nameValue instanceof String) || !isValidName((String) nameValue)) {
            throw new TemplateException(tr(lang, "اسم قالب غير صالح"));
        }
        Object styleValue = map.get("style");
        if (!(styleValue instanceof String) || !ClockColorLogic.isKnownStyle((String) styleValue)) {
            throw new TemplateException(tf(lang, "نمط ساعة غير معروف: %s", styleValue));
        }
        LinkedHashMap<String, Object> geometry = parseGeometry(map.get("geometry"), lang);
        ClockColorLogic.Profile colors = parseColors(map.get("colors"), lang);
        Template t =
                new Template(((String) nameValue).trim(), (String) styleValue, geometry, colors);
        requireValid(t, lang);
        return t;
    }

    private static LinkedHashMap<String, Object> parseGeometry(Object value, String lang) {
        Map<String, Object> map = asObject(value, "geometry", lang);
        if (map.size() > MAX_GEOMETRY_ENTRIES) {
            throw new TemplateException(
                    tf(lang, "إعدادات هندسية أكثر من %s", MAX_GEOMETRY_ENTRIES));
        }
        LinkedHashMap<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : map.entrySet()) {
            String key = e.getKey();
            if (!isValidGeometryKey(key)) {
                throw new TemplateException(tf(lang, "مفتاح هندسي غير صالح: %s", key));
            }
            Object v = e.getValue();
            if (v instanceof Boolean) {
                out.put(key, v);
            } else if (v instanceof JsonNumber) {
                double number = ((JsonNumber) v).value;
                double[] r = geometryRange(key);
                if (number < r[0] || number > r[1] || (r[2] == 1 && number != Math.floor(number))) {
                    throw new TemplateException(
                            tf(
                                    lang,
                                    "قيمة هندسية خارج الحدود الآمنة: %s = %s",
                                    key,
                                    formatNumber(number)));
                }
                out.put(key, Double.valueOf(number));
            } else {
                // نصوص/كائنات/قوائم هنا تعني CSS/SVG/كوداً: رفض
                throw new TemplateException(tf(lang, "قيمة هندسية ليست رقماً أو منطقية: %s", key));
            }
        }
        return out;
    }

    private static final String[] COLOR_KEYS = {
        "focus",
        "short_break",
        "long_break",
        "track",
        "border",
        "digits",
        "text",
        "indicator",
        "overlay",
        "overlay_alpha_pct",
        "gradient_enabled",
        "gradient_start",
        "gradient_end",
        "glow_enabled",
        "glow_intensity_pct",
    };

    private static ClockColorLogic.Profile parseColors(Object value, String lang) {
        Map<String, Object> map = asObject(value, "colors", lang);
        requireExactKeys(map, COLOR_KEYS, "colors", lang);
        ClockColorLogic.Profile p = new ClockColorLogic.Profile();
        p.focusColor = asColor(map.get("focus"), "focus", lang);
        p.shortBreakColor = asColor(map.get("short_break"), "short_break", lang);
        p.longBreakColor = asColor(map.get("long_break"), "long_break", lang);
        p.trackColor = asColor(map.get("track"), "track", lang);
        p.borderColor = asColor(map.get("border"), "border", lang);
        p.digitsColor = asColor(map.get("digits"), "digits", lang);
        p.textColor = asColor(map.get("text"), "text", lang);
        p.indicatorColor = asColor(map.get("indicator"), "indicator", lang);
        // طبقة التباين RGB فقط؛ شفافيتها حقل مستقل لا لبس فيه
        Object overlay = map.get("overlay");
        if (!(overlay instanceof String)
                || ((String) overlay).trim().length() != 7
                || !ClockColorLogic.isValidHex((String) overlay)) {
            throw new TemplateException(tr(lang, "لون طبقة التباين يجب أن يكون #RRGGBB"));
        }
        p.overlayColor = ClockColorLogic.parseHex((String) overlay);
        p.overlayAlphaPct =
                asInt(
                        map.get("overlay_alpha_pct"),
                        "overlay_alpha_pct",
                        0,
                        ClockColorLogic.MAX_OVERLAY_ALPHA_PCT,
                        lang);
        p.gradientEnabled = asBoolean(map.get("gradient_enabled"), "gradient_enabled", lang);
        p.gradientStartColor = asColor(map.get("gradient_start"), "gradient_start", lang);
        p.gradientEndColor = asColor(map.get("gradient_end"), "gradient_end", lang);
        p.glowEnabled = asBoolean(map.get("glow_enabled"), "glow_enabled", lang);
        p.glowIntensityPct =
                asInt(
                        map.get("glow_intensity_pct"),
                        "glow_intensity_pct",
                        0,
                        ClockColorLogic.MAX_GLOW_INTENSITY_PCT,
                        lang);
        return p;
    }

    private static int asColor(Object value, String field, String lang) {
        if (!(value instanceof String) || !ClockColorLogic.isValidHex((String) value)) {
            throw new TemplateException(
                    tf(lang, "لون غير صالح في %s: يجب #RRGGBB أو #AARRGGBB", field));
        }
        return ClockColorLogic.parseHex((String) value);
    }

    private static boolean asBoolean(Object value, String field, String lang) {
        if (!(value instanceof Boolean)) {
            throw new TemplateException(tf(lang, "%s يجب أن يكون true أو false", field));
        }
        return ((Boolean) value).booleanValue();
    }

    private static int asInt(Object value, String field, int min, int max, String lang) {
        if (!(value instanceof JsonNumber)) {
            throw new TemplateException(tf(lang, "%s يجب أن يكون عدداً", field));
        }
        double number = ((JsonNumber) value).value;
        if (number != Math.floor(number) || number < min || number > max) {
            throw new TemplateException(
                    tf(lang, "%s خارج %s إلى %s أو ليس صحيحاً", field, min, max));
        }
        return (int) number;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObject(Object value, String what, String lang) {
        if (!(value instanceof Map)) {
            throw new TemplateException(tf(lang, "%s ليس كائن JSON", tr(lang, what)));
        }
        return (Map<String, Object>) value;
    }

    private static void requireExactKeys(
            Map<String, Object> map, String[] keys, String what, String lang) {
        for (String key : map.keySet()) {
            boolean known = false;
            for (String k : keys) {
                if (k.equals(key)) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                throw new TemplateException(tf(lang, "حقل مجهول في %s: %s", tr(lang, what), key));
            }
        }
        for (String key : keys) {
            if (!map.containsKey(key)) {
                throw new TemplateException(tf(lang, "حقل ناقص في %s: %s", tr(lang, what), key));
            }
        }
    }

    // ---------- محلّل JSON صارم (بأسلوب AgentJson) ----------

    private static final class JsonNumber {
        final double value;

        JsonNumber(double value) {
            this.value = value;
        }
    }

    private static final class JsonParser {
        private final String text;
        private final String lang;
        private int pos;

        JsonParser(String text, String lang) {
            this.text = text;
            this.lang = lang;
        }

        Object parse() {
            Object value = parseValue(0);
            skipWhitespace();
            if (pos != text.length()) {
                throw fail("محتوى زائد بعد JSON عند الموضع %s", pos);
            }
            return value;
        }

        private TemplateException fail(String template, Object... args) {
            return new TemplateException(tf(lang, template, args));
        }

        private Object parseValue(int depth) {
            if (depth > MAX_JSON_DEPTH) {
                throw fail("تداخل JSON أعمق من المسموح");
            }
            skipWhitespace();
            if (pos >= text.length()) throw fail("نهاية مفاجئة");
            char c = text.charAt(pos);
            if (c == '{') return parseObject(depth);
            if (c == '[') return parseArray(depth);
            if (c == '"') return parseString();
            if (c == 't') return parseLiteral("true", Boolean.TRUE);
            if (c == 'f') return parseLiteral("false", Boolean.FALSE);
            if (c == '-' || (c >= '0' && c <= '9')) {
                return parseNumber();
            }
            // null وأي رمز آخر (تعليقات، NaN، كود) مرفوض
            throw fail("رمز غير متوقع '%s' عند الموضع %s", c, pos);
        }

        private Map<String, Object> parseObject(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++;
            skipWhitespace();
            if (consume('}')) return map;
            while (true) {
                skipWhitespace();
                if (pos >= text.length() || text.charAt(pos) != '"') {
                    throw fail("مفتاح كائن غير نصي عند الموضع %s", pos);
                }
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue(depth + 1);
                if (map.containsKey(key)) {
                    throw fail("مفتاح مكرر: %s", key);
                }
                map.put(key, value);
                skipWhitespace();
                if (consume('}')) return map;
                expect(',');
            }
        }

        private List<Object> parseArray(int depth) {
            List<Object> list = new ArrayList<>();
            pos++;
            skipWhitespace();
            if (consume(']')) return list;
            while (true) {
                list.add(parseValue(depth + 1));
                if (list.size() > MAX_TEMPLATES + 1) {
                    throw fail("قائمة أطول من المسموح");
                }
                skipWhitespace();
                if (consume(']')) return list;
                expect(',');
            }
        }

        private String parseString() {
            StringBuilder sb = new StringBuilder();
            pos++;
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 0x20) {
                    throw fail("رمز تحكم غير مهرب في نص");
                }
                if (c == '\\') {
                    if (pos >= text.length()) break;
                    char esc = text.charAt(pos++);
                    switch (esc) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            {
                                if (pos + 4 > text.length()) {
                                    throw fail("هروب \\u ناقص");
                                }
                                String hex = text.substring(pos, pos + 4);
                                try {
                                    sb.append((char) Integer.parseInt(hex, 16));
                                } catch (NumberFormatException e) {
                                    throw fail("هروب \\u غير صالح");
                                }
                                pos += 4;
                                break;
                            }
                        default:
                            throw fail("هروب غير صالح: \\%s", esc);
                    }
                } else {
                    sb.append(c);
                }
                if (sb.length() > MAX_JSON_STRING_LENGTH) {
                    throw fail("نص أطول من المسموح");
                }
            }
            throw fail("نص غير منتهٍ");
        }

        private JsonNumber parseNumber() {
            int start = pos;
            if (pos < text.length() && text.charAt(pos) == '-') pos++;
            if (pos >= text.length() || !isDigit(text.charAt(pos))) {
                throw fail("عدد غير صالح عند الموضع %s", start);
            }
            if (text.charAt(pos) == '0') {
                pos++;
            } else {
                while (pos < text.length() && isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && text.charAt(pos) == '.') {
                pos++;
                if (pos >= text.length() || !isDigit(text.charAt(pos))) {
                    throw fail("عدد غير صالح عند الموضع %s", start);
                }
                while (pos < text.length() && isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                pos++;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-'))
                    pos++;
                if (pos >= text.length() || !isDigit(text.charAt(pos))) {
                    throw fail("عدد غير صالح عند الموضع %s", start);
                }
                while (pos < text.length() && isDigit(text.charAt(pos))) pos++;
            }
            double value;
            try {
                value = Double.parseDouble(text.substring(start, pos));
            } catch (NumberFormatException e) {
                throw fail("عدد غير صالح عند الموضع %s", start);
            }
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                throw fail("عدد غير منتهٍ عند الموضع %s", start);
            }
            return new JsonNumber(value);
        }

        private Object parseLiteral(String literal, Object value) {
            if (text.regionMatches(pos, literal, 0, literal.length())) {
                pos += literal.length();
                return value;
            }
            throw fail("قيمة غير صالحة عند الموضع %s", pos);
        }

        private boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        private boolean consume(char c) {
            if (pos < text.length() && text.charAt(pos) == c) {
                pos++;
                return true;
            }
            return false;
        }

        private void expect(char c) {
            if (!consume(c)) {
                throw fail("توقعت '%s' عند الموضع %s", c, pos);
            }
        }
    }
}
