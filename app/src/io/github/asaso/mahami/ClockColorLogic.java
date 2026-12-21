package io.github.asaso.mahami;

import java.util.Locale;

/**
 * ألوان RGB لساعة التركيز (6.9-beta): منطق نقي بلا أي اعتماد على Android، الألوان قيم ARGB int كما
 * في Paint.setColor. لكل نمط ساعة بروفيل لون مستقل تماماً عن ثيم التطبيق العام: تقدّم نشط لكل مرحلة
 * (تركيز/استراحة قصيرة/طويلة)، مسار خلفي، حدود، أرقام، نصوص، مؤشر متحرك، طبقة تباين فوق الخلفية،
 * تدرّج اختياري، وتوهّج خفيف اختياري.
 *
 * <p>الحفظ المحلي: serialize/deserialize نص مضغوط واحد لكل نمط، يُحفظ بمفتاح storageKey(styleId) في
 * تفضيلات الجهاز فقط.
 */
public final class ClockColorLogic {
    private ClockColorLogic() {}

    // ---------- معرّفات أنماط الساعة (ثابتة، لا تُغيَّر) ----------
    // المعرّفات الرسمية موحّدة مع ClockDisplayLogic (مسار
    // الأشكال) حتى يرتبط بروفيل لون كل شكل وقوالبه بالشكل
    // الصحيح دائماً: digits لا big_digits، وarc_bar لا arc،
    // وminimal لا simple. الصيغ الثلاث الأخيرة أسماء بديلة
    // قديمة من مسار الألوان قبل الدمج: تُقبل عند القراءة
    // والاستيراد وتُطبَّع فوراً للرسمية، فلا تُحفظ أبداً.
    public static final String STYLE_RING = "ring";
    public static final String STYLE_DIGITS = "digits";
    public static final String STYLE_ARC_BAR = "arc_bar";
    public static final String STYLE_MINIMAL = "minimal";

    /** اسم قديم لـSTYLE_DIGITS (قبل الدمج)؛ القيمة رسمية. */
    public static final String STYLE_BIG_DIGITS = STYLE_DIGITS;

    /** اسم قديم لـSTYLE_ARC_BAR (قبل الدمج)؛ القيمة رسمية. */
    public static final String STYLE_ARC = STYLE_ARC_BAR;

    /** اسم قديم لـSTYLE_MINIMAL (قبل الدمج)؛ القيمة رسمية. */
    public static final String STYLE_SIMPLE = STYLE_MINIMAL;

    // الصيغ النصية القديمة كما قد تظهر في حفظ/قوالب قبل الدمج
    public static final String LEGACY_ID_BIG_DIGITS = "big_digits";
    public static final String LEGACY_ID_ARC = "arc";
    public static final String LEGACY_ID_SIMPLE = "simple";
    public static final String STYLE_DOUBLE_RING = "double_ring";
    public static final String STYLE_WIDE_ARC = "wide_arc";
    public static final String STYLE_HUGE_DIGITS = "huge_digits";
    public static final String STYLE_HOURGLASS = "hourglass";
    public static final String STYLE_PULSE_WAVE = "pulse_wave";
    public static final String STYLE_PIE_SECTOR = "pie_sector";
    public static final String STYLE_INDUSTRIAL = "industrial";
    public static final String STYLE_LINEAR_H = "linear_h";
    public static final String STYLE_LINEAR_V = "linear_v";

    private static final String[] STYLE_IDS = {
        STYLE_RING,
        STYLE_DIGITS,
        STYLE_ARC_BAR,
        STYLE_MINIMAL,
        STYLE_DOUBLE_RING,
        STYLE_WIDE_ARC,
        STYLE_HUGE_DIGITS,
        STYLE_HOURGLASS,
        STYLE_PULSE_WAVE,
        STYLE_PIE_SECTOR,
        STYLE_INDUSTRIAL,
        STYLE_LINEAR_H,
        STYLE_LINEAR_V,
    };

    /** كل معرّفات الأنماط بترتيب العرض المقترح (نسخة آمنة). */
    public static String[] styleIds() {
        return STYLE_IDS.clone();
    }

    /** هل المعرّف رسمي أو اسم بديل قديم معروف؟ */
    public static boolean isKnownStyle(String styleId) {
        return canonicalStyleId(styleId) != null;
    }

    /**
     * المعرّف الرسمي الموحّد لمعرّف وارد (رسمي أو بديل قديم big_digits/arc/simple)، أو null إن كان
     * مجهولاً فعلاً. هذه هي نقطة التوحيد الوحيدة بين مساري الأشكال والألوان.
     */
    public static String canonicalStyleId(String styleId) {
        if (styleId == null) return null;
        String id = styleId.trim();
        for (String known : STYLE_IDS) {
            if (known.equals(id)) return known;
        }
        if (LEGACY_ID_BIG_DIGITS.equals(id)) return STYLE_DIGITS;
        if (LEGACY_ID_ARC.equals(id)) return STYLE_ARC_BAR;
        if (LEGACY_ID_SIMPLE.equals(id)) return STYLE_MINIMAL;
        return null;
    }

    /** هل الصيغة اسماً بديلاً قديماً يحتاج تطبيعاً؟ */
    public static boolean isLegacyStyleId(String styleId) {
        if (styleId == null) return false;
        String id = styleId.trim();
        return LEGACY_ID_BIG_DIGITS.equals(id)
                || LEGACY_ID_ARC.equals(id)
                || LEGACY_ID_SIMPLE.equals(id);
    }

    /** نمط مجهول (فساد محلي/ترحيل) يعود للحلقة؛ الاستيراد يرفضه. */
    public static String normalizeStyleId(String styleId) {
        String canonical = canonicalStyleId(styleId);
        return canonical != null ? canonical : STYLE_RING;
    }

    // ---------- مراحل المؤقّت ----------
    public static final int PHASE_FOCUS = 0;
    public static final int PHASE_SHORT_BREAK = 1;
    public static final int PHASE_LONG_BREAK = 2;

    public static int normalizePhase(int phase) {
        return phase == PHASE_SHORT_BREAK || phase == PHASE_LONG_BREAK ? phase : PHASE_FOCUS;
    }

    // ---------- حدود ----------
    /** سقف شفافية طبقة التباين حتى لا تحجب الخلفية كلياً. */
    public static final int MAX_OVERLAY_ALPHA_PCT = 90;

    public static final int MAX_GLOW_INTENSITY_PCT = 100;
    public static final int MAX_GRADIENT_STEPS = 64;
    public static final int MAX_SERIALIZED_LENGTH = 512;

    public static final int COLOR_WHITE = 0xFFFFFFFF;
    public static final int COLOR_BLACK = 0xFF000000;

    // ---------- بناء القنوات وقراءتها ----------

    /** ARGB من قنوات 0..255؛ خارج المدى يُقصّ لأقرب حدّ. */
    public static int argb(int alpha, int red, int green, int blue) {
        return (clampChannel(alpha) << 24)
                | (clampChannel(red) << 16)
                | (clampChannel(green) << 8)
                | clampChannel(blue);
    }

    /** RGB معتم (ألفا 255) من قنوات 0..255 مقصوصة للمدى. */
    public static int rgb(int red, int green, int blue) {
        return argb(255, red, green, blue);
    }

    public static int alpha(int color) {
        return (color >>> 24) & 0xFF;
    }

    public static int red(int color) {
        return (color >> 16) & 0xFF;
    }

    public static int green(int color) {
        return (color >> 8) & 0xFF;
    }

    public static int blue(int color) {
        return color & 0xFF;
    }

    /** قناة بفهرس: 0 ألفا، 1 أحمر، 2 أخضر، 3 أزرق؛ غيرها استثناء. */
    public static int channel(int color, int index) {
        switch (index) {
            case 0:
                return alpha(color);
            case 1:
                return red(color);
            case 2:
                return green(color);
            case 3:
                return blue(color);
            default:
                throw new IllegalArgumentException("فهرس قناة غير صالح: " + index);
        }
    }

    /** نسخة من اللون بألفا جديدة (0..255 مقصوصة) وRGB كما هو. */
    public static int withAlpha(int color, int alpha) {
        return argb(alpha, red(color), green(color), blue(color));
    }

    /** نسخة من اللون بقناة واحدة مستبدلة (الفهرس كما في channel). */
    public static int withChannel(int color, int index, int value) {
        int a = alpha(color), r = red(color);
        int g = green(color), b = blue(color);
        switch (index) {
            case 0:
                a = value;
                break;
            case 1:
                r = value;
                break;
            case 2:
                g = value;
                break;
            case 3:
                b = value;
                break;
            default:
                throw new IllegalArgumentException("فهرس قناة غير صالح: " + index);
        }
        return argb(a, r, g, b);
    }

    public static int clampChannel(int value) {
        return Math.max(0, Math.min(255, value));
    }

    public static int clampPct(int pct, int max) {
        return Math.max(0, Math.min(max, pct));
    }

    // ---------- HEX صارم: #RRGGBB و#AARRGGBB فقط ----------

    /**
     * تحليل HEX صارم: #RRGGBB (ألفا 255) أو #AARRGGBB فقط، بأرقام سداسية عشرية، مع قصّ مسافات
     * الطرفين. يرفض #RGB وrgb() وأسماء الألوان و0x وأي طول آخر باستثناء.
     */
    public static int parseHex(String text) {
        Integer value = tryParseHex(text);
        if (value == null) {
            throw new IllegalArgumentException("صيغة لون HEX غير صالحة: " + text);
        }
        return value.intValue();
    }

    /** مثل parseHex لكن يعيد null بدل الاستثناء عند الرفض. */
    public static Integer tryParseHex(String text) {
        if (text == null) return null;
        String s = text.trim();
        if (s.length() != 7 && s.length() != 9) return null;
        if (s.charAt(0) != '#') return null;
        long value = 0;
        for (int i = 1; i < s.length(); i++) {
            int digit = hexDigit(s.charAt(i));
            if (digit < 0) return null;
            value = (value << 4) | digit;
        }
        if (s.length() == 7) value |= 0xFF000000L;
        return Integer.valueOf((int) value);
    }

    public static boolean isValidHex(String text) {
        return tryParseHex(text) != null;
    }

    private static int hexDigit(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    /** #RRGGBB بأحرف كبيرة (تُهمل الألفا). */
    public static String toHexRgb(int color) {
        return String.format(Locale.US, "#%02X%02X%02X", red(color), green(color), blue(color));
    }

    /** #AARRGGBB بأحرف كبيرة. */
    public static String toHexArgb(int color) {
        return String.format(
                Locale.US,
                "#%02X%02X%02X%02X",
                alpha(color),
                red(color),
                green(color),
                blue(color));
    }

    public static String formatHex(int color, boolean includeAlpha) {
        return includeAlpha ? toHexArgb(color) : toHexRgb(color);
    }

    /** "R,G,B" عشرية للعرض بجانب منزلقات RGB. */
    public static String toRgbTriplet(int color) {
        return red(color) + "," + green(color) + "," + blue(color);
    }

    /**
     * تحليل "R,G,B" صارم: ثلاثة أعداد عشرية 0..255 بلا إشارة ولا كسور (مسافات حول الفواصل مسموحة).
     * غير ذلك استثناء.
     */
    public static int parseRgbTriplet(String text) {
        if (text == null) {
            throw new IllegalArgumentException("ثلاثية RGB فارغة");
        }
        String[] parts = text.trim().split(",", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("ثلاثية RGB غير صالحة: " + text);
        }
        int[] channels = new int[3];
        for (int i = 0; i < 3; i++) {
            String part = parts[i].trim();
            if (part.isEmpty() || part.length() > 3) {
                throw new IllegalArgumentException("قناة RGB غير صالحة: " + text);
            }
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < '0' || c > '9') {
                    throw new IllegalArgumentException("قناة RGB غير صالحة: " + text);
                }
            }
            channels[i] = Integer.parseInt(part);
            if (channels[i] > 255) {
                throw new IllegalArgumentException("قناة RGB خارج 0..255: " + text);
            }
        }
        return rgb(channels[0], channels[1], channels[2]);
    }

    // ---------- HSV للمنتقي البصري (6.10-beta) ----------
    // تحويلات نقية لمربع التشبع/السطوع وشريط الدرجات اللونية:
    // الدرجة hue بالدرجات 0..360 (0 أحمر، 120 أخضر، 240 أزرق)،
    // والتشبع والسطوع كسور 0..1. الألفا لا تدخل التحويل.

    /** تطبيع درجة لونية إلى 0..360 (360=0)؛ NaN/لانهاية = 0. */
    public static float normalizeHue(float hue) {
        if (Float.isNaN(hue) || Float.isInfinite(hue)) return 0f;
        float h = hue % 360f;
        return h < 0f ? h + 360f : h;
    }

    /**
     * RGB إلى HSV: يعيد {hue 0..360، saturation 0..1، value 0..1}. الرمادي (تشبع 0) درجته 0
     * اصطلاحاً؛ المنتقي يحتفظ بدرجته السابقة بنفسه حتى لا يقفز عند المرور بالرمادي/الأسود.
     */
    public static float[] rgbToHsv(int color) {
        float r = red(color) / 255f;
        float g = green(color) / 255f;
        float b = blue(color) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float hue;
        if (delta == 0f) {
            hue = 0f;
        } else if (max == r) {
            hue = 60f * (((g - b) / delta) % 6f);
        } else if (max == g) {
            hue = 60f * ((b - r) / delta + 2f);
        } else {
            hue = 60f * ((r - g) / delta + 4f);
        }
        float saturation = max == 0f ? 0f : delta / max;
        return new float[] {normalizeHue(hue), saturation, max};
    }

    /** HSV إلى RGB معتم؛ الدرجة تلتف والتشبع/السطوع يُقصّان 0..1. */
    public static int hsvToRgb(float hue, float saturation, float value) {
        return hsvToArgb(255, hue, saturation, value);
    }

    /** HSV إلى ARGB بألفا معطاة (0..255 مقصوصة). */
    public static int hsvToArgb(int alpha, float hue, float saturation, float value) {
        float h = normalizeHue(hue);
        float s = clampFraction(saturation);
        float v = clampFraction(value);
        float c = v * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = v - c;
        float r, g, b;
        if (h < 60f) {
            r = c;
            g = x;
            b = 0f;
        } else if (h < 120f) {
            r = x;
            g = c;
            b = 0f;
        } else if (h < 180f) {
            r = 0f;
            g = c;
            b = x;
        } else if (h < 240f) {
            r = 0f;
            g = x;
            b = c;
        } else if (h < 300f) {
            r = x;
            g = 0f;
            b = c;
        } else {
            r = c;
            g = 0f;
            b = x;
        }
        return argb(
                alpha,
                Math.round((r + m) * 255f),
                Math.round((g + m) * 255f),
                Math.round((b + m) * 255f));
    }

    /**
     * درجات جاهزة واسعة لشبكة المنتقي (نسخة جديدة كل مرة): رماديات من الأبيض للأسود، ثم 12 درجة
     * لونية (كل 30°) بأربعة صفوف: فاتح باستيل، فاتح، مشبع، عميق. كلها معتمة.
     */
    public static int[] presetSwatches() {
        int[] grays = {
            0xFFFFFFFF, 0xFFE5E7EB, 0xFFD1D5DB, 0xFF9CA3AF, 0xFF6B7280, 0xFF374151, 0xFF000000,
        };
        float[][] rows = {
            {0.28f, 1.00f}, {0.60f, 1.00f},
            {0.95f, 0.92f}, {1.00f, 0.60f},
        };
        int[] colors = new int[grays.length + rows.length * 12];
        System.arraycopy(grays, 0, colors, 0, grays.length);
        int index = grays.length;
        for (float[] row : rows) {
            for (int i = 0; i < 12; i++) {
                colors[index++] = hsvToRgb(i * 30f, row[0], row[1]);
            }
        }
        return colors;
    }

    // ---------- التدرّج والتوهّج ----------

    /**
     * استيفاء خطي بين لونين شاملاً الألفا؛ t يُقصّ 0..1 وNaN يعامَل كصفر. الطرفان دقيقان: t=0 يعيد
     * الأول وt=1 الثاني.
     */
    public static int lerpColor(int from, int to, float t) {
        float f = clampFraction(t);
        if (f == 0f) return from;
        if (f == 1f) return to;
        return argb(
                lerpChannel(alpha(from), alpha(to), f),
                lerpChannel(red(from), red(to), f),
                lerpChannel(green(from), green(to), f),
                lerpChannel(blue(from), blue(to), f));
    }

    private static int lerpChannel(int a, int b, float t) {
        return Math.round(a + (b - a) * t);
    }

    public static float clampFraction(float t) {
        if (Float.isNaN(t) || t < 0f) return 0f;
        if (t > 1f) return 1f;
        return t;
    }

    /**
     * خطوات تدرّج من البداية للنهاية شاملة الطرفين؛ العدد يُقصّ 2..MAX_GRADIENT_STEPS حتى لا تُبنى
     * قوائم ضخمة.
     */
    public static int[] gradient(int from, int to, int steps) {
        int count = Math.max(2, Math.min(MAX_GRADIENT_STEPS, steps));
        int[] colors = new int[count];
        for (int i = 0; i < count; i++) {
            colors[i] = lerpColor(from, to, (float) i / (count - 1));
        }
        return colors;
    }

    /**
     * شفافية التوهّج المشتقة من شدّته 0..100: صفر عند 0 و140 (نحو 55%) عند 100، خفيفة لا تطغى على
     * الشكل.
     */
    public static int glowAlpha(int intensityPct) {
        int pct = clampPct(intensityPct, MAX_GLOW_INTENSITY_PCT);
        return Math.round(pct * 1.4f);
    }

    /**
     * لون توهّج مشتق: يُفتَّح نحو الأبيض بما يصل 45% عند الشدّة القصوى، بألفا glowAlpha. شدّة 0 =
     * شفاف تماماً.
     */
    public static int glowColor(int baseColor, int intensityPct) {
        int pct = clampPct(intensityPct, MAX_GLOW_INTENSITY_PCT);
        int lightened = lerpColor(withAlpha(baseColor, 255), COLOR_WHITE, pct / 100f * 0.45f);
        return withAlpha(lightened, glowAlpha(pct));
    }

    /**
     * تركيب لون شبه شفاف فوق خلفية معتمة (للحكم على التباين الفعلي لطبقة/نص شفاف). ألفا الخلفية
     * تُهمل وتُعامَل معتمة.
     */
    public static int compositeOver(int foreground, int background) {
        float a = alpha(foreground) / 255f;
        return argb(
                255,
                Math.round(red(foreground) * a + red(background) * (1f - a)),
                Math.round(green(foreground) * a + green(background) * (1f - a)),
                Math.round(blue(foreground) * a + blue(background) * (1f - a)));
    }

    // ---------- تباين WCAG ----------

    /** إضاءة نسبية WCAG 2.x ‏0..1 (تُهمل الألفا). */
    public static double relativeLuminance(int color) {
        return 0.2126 * linearize(red(color))
                + 0.7152 * linearize(green(color))
                + 0.0722 * linearize(blue(color));
    }

    private static double linearize(int channel) {
        double c = channel / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** نسبة تباين WCAG بين لونين 1..21، متماثلة الترتيب. */
    public static double contrastRatio(int first, int second) {
        double l1 = relativeLuminance(first);
        double l2 = relativeLuminance(second);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }

    /** حدّ WCAG AA: ‏4.5 للنص العادي و3.0 للنص الكبير/الأرقام. */
    public static boolean meetsWcagAa(double ratio, boolean largeText) {
        return ratio >= (largeText ? 3.0 : 4.5);
    }

    public static boolean isReadablePair(int foreground, int background, boolean largeText) {
        return meetsWcagAa(contrastRatio(foreground, background), largeText);
    }

    /** لون نص مقروء فوق خلفية: الأبيض أو الأسود أيهما أعلى تبايناً. */
    public static int readableTextOn(int background) {
        return contrastRatio(COLOR_WHITE, background) >= contrastRatio(COLOR_BLACK, background)
                ? COLOR_WHITE
                : COLOR_BLACK;
    }

    // ---------- بروفيل لون نمط واحد ----------

    /**
     * بروفيل ألوان نمط ساعة واحد. كل الحقول ألوان ARGB كاملة (الألفا محترمة عند الرسم)، عدا
     * overlayColor فتُستبدل ألفاه بـoverlayAlphaPct في effectiveOverlayColor حتى يتحكم المستخدم
     * بالشفافية بمنزلق واحد واضح.
     */
    public static final class Profile {
        public int focusColor;
        public int shortBreakColor;
        public int longBreakColor;
        public int trackColor;
        public int borderColor;
        public int digitsColor;
        public int textColor;
        public int indicatorColor;
        public int overlayColor;

        /** شفافية طبقة التباين 0..90 (0 = بلا طبقة). */
        public int overlayAlphaPct;

        public boolean gradientEnabled;
        public int gradientStartColor;
        public int gradientEndColor;
        public boolean glowEnabled;

        /** شدّة التوهّج 0..100. */
        public int glowIntensityPct;

        public Profile copy() {
            Profile p = new Profile();
            p.focusColor = focusColor;
            p.shortBreakColor = shortBreakColor;
            p.longBreakColor = longBreakColor;
            p.trackColor = trackColor;
            p.borderColor = borderColor;
            p.digitsColor = digitsColor;
            p.textColor = textColor;
            p.indicatorColor = indicatorColor;
            p.overlayColor = overlayColor;
            p.overlayAlphaPct = overlayAlphaPct;
            p.gradientEnabled = gradientEnabled;
            p.gradientStartColor = gradientStartColor;
            p.gradientEndColor = gradientEndColor;
            p.glowEnabled = glowEnabled;
            p.glowIntensityPct = glowIntensityPct;
            return p;
        }

        /** نسخة منقّاة: النسب مقصوصة لحدودها، الألوان كما هي. */
        public Profile sanitized() {
            Profile p = copy();
            p.overlayAlphaPct = clampPct(overlayAlphaPct, MAX_OVERLAY_ALPHA_PCT);
            p.glowIntensityPct = clampPct(glowIntensityPct, MAX_GLOW_INTENSITY_PCT);
            return p;
        }

        /** لون التقدّم النشط للمرحلة (مجهولة = تركيز). */
        public int activeColor(int phase) {
            switch (normalizePhase(phase)) {
                case PHASE_SHORT_BREAK:
                    return shortBreakColor;
                case PHASE_LONG_BREAK:
                    return longBreakColor;
                default:
                    return focusColor;
            }
        }

        /**
         * لون التقدّم عند كسر 0..1 من الشكل: بالتدرّج إن كان مفعّلاً (بداية→نهاية)، وإلا لون
         * المرحلة النشط ثابتاً.
         */
        public int progressColorAt(int phase, float fraction) {
            if (!gradientEnabled) return activeColor(phase);
            return lerpColor(gradientStartColor, gradientEndColor, fraction);
        }

        /** لون التوهّج للمرحلة، أو 0 (شفاف) إن كان معطّلاً. */
        public int effectiveGlowColor(int phase) {
            if (!glowEnabled) return 0;
            return glowColor(activeColor(phase), glowIntensityPct);
        }

        /** طبقة التباين جاهزة للرسم فوق الخلفية وتحت الشكل. */
        public int effectiveOverlayColor() {
            int pct = clampPct(overlayAlphaPct, MAX_OVERLAY_ALPHA_PCT);
            return withAlpha(overlayColor, Math.round(255f * pct / 100f));
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Profile)) return false;
            Profile p = (Profile) other;
            return focusColor == p.focusColor
                    && shortBreakColor == p.shortBreakColor
                    && longBreakColor == p.longBreakColor
                    && trackColor == p.trackColor
                    && borderColor == p.borderColor
                    && digitsColor == p.digitsColor
                    && textColor == p.textColor
                    && indicatorColor == p.indicatorColor
                    && overlayColor == p.overlayColor
                    && overlayAlphaPct == p.overlayAlphaPct
                    && gradientEnabled == p.gradientEnabled
                    && gradientStartColor == p.gradientStartColor
                    && gradientEndColor == p.gradientEndColor
                    && glowEnabled == p.glowEnabled
                    && glowIntensityPct == p.glowIntensityPct;
        }

        @Override
        public int hashCode() {
            int h = focusColor;
            h = 31 * h + shortBreakColor;
            h = 31 * h + longBreakColor;
            h = 31 * h + trackColor;
            h = 31 * h + borderColor;
            h = 31 * h + digitsColor;
            h = 31 * h + textColor;
            h = 31 * h + indicatorColor;
            h = 31 * h + overlayColor;
            h = 31 * h + overlayAlphaPct;
            h = 31 * h + (gradientEnabled ? 1 : 0);
            h = 31 * h + gradientStartColor;
            h = 31 * h + gradientEndColor;
            h = 31 * h + (glowEnabled ? 1 : 0);
            h = 31 * h + glowIntensityPct;
            return h;
        }
    }

    /**
     * افتراضيات معقولة لكل نمط، مستقلة عن الثيم: أرقام بيضاء فوق طبقة تباين داكنة بنحو النصف حتى
     * تُقرأ بتباين نص كبير (WCAG AA ‏3:1 على الأقل) حتى فوق خلفية بيضاء، ولون مرحلة مميز لكل مرحلة.
     * نمط مجهول = افتراضيات الحلقة.
     */
    public static Profile defaultProfile(String styleId) {
        Profile p = new Profile();
        // قاعدة مشتركة داكنة هادئة
        p.trackColor = 0xFF1E293B;
        p.borderColor = 0xFF334155;
        p.digitsColor = COLOR_WHITE;
        p.textColor = 0xFFE2E8F0;
        p.indicatorColor = COLOR_WHITE;
        p.overlayColor = COLOR_BLACK;
        p.overlayAlphaPct = 52;
        p.gradientEnabled = false;
        p.glowEnabled = true;
        p.glowIntensityPct = 35;

        String id = normalizeStyleId(styleId);
        if (STYLE_BIG_DIGITS.equals(id)) {
            setPhases(p, 0xFF38BDF8, 0xFFFBBF24, 0xFFA78BFA);
            p.indicatorColor = 0xFF38BDF8;
            setGradient(p, true, 0xFF38BDF8, 0xFF818CF8);
            p.glowIntensityPct = 45;
            p.overlayAlphaPct = 58;
        } else if (STYLE_ARC.equals(id)) {
            setPhases(p, 0xFF34D399, 0xFFF59E0B, 0xFF60A5FA);
            setGradient(p, true, 0xFF34D399, 0xFFA3E635);
            p.glowIntensityPct = 30;
            p.overlayAlphaPct = 50;
        } else if (STYLE_SIMPLE.equals(id)) {
            setPhases(p, 0xFFE2E8F0, 0xFFFCD34D, 0xFFC4B5FD);
            p.digitsColor = COLOR_WHITE;
            p.indicatorColor = 0xFFE2E8F0;
            setGradient(p, false, 0xFFE2E8F0, 0xFF94A3B8);
            p.glowEnabled = false;
            p.glowIntensityPct = 0;
            p.overlayAlphaPct = 45;
        } else if (STYLE_DOUBLE_RING.equals(id)) {
            setPhases(p, 0xFF22D3EE, 0xFFFB923C, 0xFFF472B6);
            setGradient(p, true, 0xFF22D3EE, 0xFFA78BFA);
            p.glowIntensityPct = 40;
        } else if (STYLE_WIDE_ARC.equals(id)) {
            setPhases(p, 0xFFF97316, 0xFFFACC15, 0xFF38BDF8);
            p.indicatorColor = 0xFFFFF7ED;
            setGradient(p, true, 0xFFF97316, 0xFFEF4444);
            p.overlayAlphaPct = 50;
        } else if (STYLE_HUGE_DIGITS.equals(id)) {
            setPhases(p, 0xFFF43F5E, 0xFFFBBF24, 0xFF34D399);
            p.indicatorColor = 0xFFF43F5E;
            setGradient(p, true, 0xFFF43F5E, 0xFFF97316);
            p.glowIntensityPct = 55;
            p.overlayAlphaPct = 62;
        } else if (STYLE_HOURGLASS.equals(id)) {
            setPhases(p, 0xFFEAB308, 0xFF38BDF8, 0xFFA78BFA);
            p.indicatorColor = 0xFFFEF9C3;
            p.borderColor = 0xFF854D0E;
            setGradient(p, true, 0xFFEAB308, 0xFFF97316);
            p.glowIntensityPct = 30;
            p.overlayAlphaPct = 55;
        } else if (STYLE_PULSE_WAVE.equals(id)) {
            setPhases(p, 0xFFA3E635, 0xFF22D3EE, 0xFFF472B6);
            p.indicatorColor = 0xFFECFCCB;
            setGradient(p, true, 0xFFA3E635, 0xFF22D3EE);
            p.glowIntensityPct = 50;
        } else if (STYLE_PIE_SECTOR.equals(id)) {
            setPhases(p, 0xFF60A5FA, 0xFF34D399, 0xFFFBBF24);
            setGradient(p, false, 0xFF60A5FA, 0xFF2563EB);
            p.glowIntensityPct = 25;
            p.overlayAlphaPct = 50;
        } else if (STYLE_INDUSTRIAL.equals(id)) {
            setPhases(p, 0xFFF59E0B, 0xFF94A3B8, 0xFF7DD3FC);
            p.trackColor = 0xFF27272A;
            p.borderColor = 0xFF52525B;
            p.digitsColor = COLOR_WHITE;
            p.textColor = 0xFFE4E4E7;
            p.indicatorColor = 0xFFFDE68A;
            setGradient(p, false, 0xFFF59E0B, 0xFFB45309);
            p.glowEnabled = false;
            p.glowIntensityPct = 0;
            p.overlayAlphaPct = 58;
        } else if (STYLE_LINEAR_H.equals(id)) {
            setPhases(p, 0xFF2DD4BF, 0xFFFBBF24, 0xFF818CF8);
            setGradient(p, true, 0xFF2DD4BF, 0xFF34D399);
            p.glowIntensityPct = 30;
            p.overlayAlphaPct = 48;
        } else if (STYLE_LINEAR_V.equals(id)) {
            setPhases(p, 0xFF818CF8, 0xFF34D399, 0xFFF472B6);
            setGradient(p, true, 0xFF818CF8, 0xFF38BDF8);
            p.glowIntensityPct = 30;
            p.overlayAlphaPct = 48;
        } else { // ring
            setPhases(p, 0xFF2DD4BF, 0xFFFBBF24, 0xFF818CF8);
            setGradient(p, false, 0xFF2DD4BF, 0xFF38BDF8);
        }
        return p;
    }

    private static void setPhases(Profile p, int focus, int shortBreak, int longBreak) {
        p.focusColor = focus;
        p.shortBreakColor = shortBreak;
        p.longBreakColor = longBreak;
    }

    private static void setGradient(Profile p, boolean enabled, int start, int end) {
        p.gradientEnabled = enabled;
        p.gradientStartColor = start;
        p.gradientEndColor = end;
    }

    /** إعادة ضبط نمط لافتراضياته (نفس defaultProfile). */
    public static Profile resetProfile(String styleId) {
        return defaultProfile(styleId);
    }

    /** مفتاح الحفظ المحلي لبروفيل نمط: clock_color_<styleId>. */
    public static String storageKey(String styleId) {
        return "clock_color_" + normalizeStyleId(styleId);
    }

    // ---------- تسلسل نصي مضغوط للحفظ المحلي ----------
    // الصيغة v1 بمفاتيح ثابتة الترتيب عند الكتابة، والألوان
    // AARRGGBB سداسية بلا #:
    // v1;focus=..;short=..;long=..;track=..;border=..;digits=..;
    // text=..;indicator=..;overlay=RRGGBB@pct;grad=0|1:START:END;
    // glow=0|1:pct

    /** تسلسل بروفيل (يُنقّى أولاً)؛ null = افتراضيات الحلقة. */
    public static String serialize(Profile profile) {
        Profile p = profile == null ? defaultProfile(STYLE_RING) : profile.sanitized();
        StringBuilder sb = new StringBuilder("v1");
        appendColor(sb, "focus", p.focusColor);
        appendColor(sb, "short", p.shortBreakColor);
        appendColor(sb, "long", p.longBreakColor);
        appendColor(sb, "track", p.trackColor);
        appendColor(sb, "border", p.borderColor);
        appendColor(sb, "digits", p.digitsColor);
        appendColor(sb, "text", p.textColor);
        appendColor(sb, "indicator", p.indicatorColor);
        sb.append(";overlay=")
                .append(toHexRgb(p.overlayColor).substring(1))
                .append('@')
                .append(p.overlayAlphaPct);
        sb.append(";grad=")
                .append(p.gradientEnabled ? '1' : '0')
                .append(':')
                .append(hex8(p.gradientStartColor))
                .append(':')
                .append(hex8(p.gradientEndColor));
        sb.append(";glow=")
                .append(p.glowEnabled ? '1' : '0')
                .append(':')
                .append(p.glowIntensityPct);
        return sb.toString();
    }

    private static void appendColor(StringBuilder sb, String key, int color) {
        sb.append(';').append(key).append('=').append(hex8(color));
    }

    private static String hex8(int color) {
        return toHexArgb(color).substring(1);
    }

    /**
     * فك تسلسل صارم: كل المفاتيح مطلوبة مرة واحدة، لا مجهول ولا مكرر، النسب ضمن حدودها (تُرفض لا
     * تُقصّ). أي خلل يعيد null حتى يرجع المستدعي للافتراضيات بوعي.
     */
    public static Profile deserialize(String text) {
        if (text == null || text.length() > MAX_SERIALIZED_LENGTH) {
            return null;
        }
        String[] parts = text.trim().split(";", -1);
        if (parts.length != 12 || !"v1".equals(parts[0])) return null;
        Profile p = new Profile();
        boolean[] seen = new boolean[11];
        for (int i = 1; i < parts.length; i++) {
            int eq = parts[i].indexOf('=');
            if (eq <= 0) return null;
            String key = parts[i].substring(0, eq);
            String value = parts[i].substring(eq + 1);
            int slot = slotOf(key);
            if (slot < 0 || seen[slot]) return null;
            seen[slot] = true;
            if (!applySerialized(p, slot, value)) return null;
        }
        for (boolean s : seen) {
            if (!s) return null;
        }
        return p;
    }

    /** فك تسلسل أو افتراضيات النمط عند غياب/فساد المحفوظ. */
    public static Profile deserializeOrDefault(String text, String styleId) {
        Profile p = deserialize(text);
        return p != null ? p : defaultProfile(styleId);
    }

    private static final String[] SERIAL_KEYS = {
        "focus",
        "short",
        "long",
        "track",
        "border",
        "digits",
        "text",
        "indicator",
        "overlay",
        "grad",
        "glow",
    };

    private static int slotOf(String key) {
        for (int i = 0; i < SERIAL_KEYS.length; i++) {
            if (SERIAL_KEYS[i].equals(key)) return i;
        }
        return -1;
    }

    private static boolean applySerialized(Profile p, int slot, String value) {
        switch (slot) {
            case 8:
                { // overlay=RRGGBB@pct
                    int at = value.indexOf('@');
                    if (at != 6) return false;
                    Integer color = tryParseHex("#" + value.substring(0, 6));
                    Integer pct = parseBoundedPct(value.substring(7), MAX_OVERLAY_ALPHA_PCT);
                    if (color == null || pct == null) return false;
                    p.overlayColor = color.intValue();
                    p.overlayAlphaPct = pct.intValue();
                    return true;
                }
            case 9:
                { // grad=0|1:START:END
                    String[] bits = value.split(":", -1);
                    if (bits.length != 3) return false;
                    Boolean enabled = parseFlag(bits[0]);
                    Integer start = tryParseHex("#" + bits[1]);
                    Integer end = tryParseHex("#" + bits[2]);
                    if (enabled == null
                            || start == null
                            || end == null
                            || bits[1].length() != 8
                            || bits[2].length() != 8) return false;
                    p.gradientEnabled = enabled.booleanValue();
                    p.gradientStartColor = start.intValue();
                    p.gradientEndColor = end.intValue();
                    return true;
                }
            case 10:
                { // glow=0|1:pct
                    String[] bits = value.split(":", -1);
                    if (bits.length != 2) return false;
                    Boolean enabled = parseFlag(bits[0]);
                    Integer pct = parseBoundedPct(bits[1], MAX_GLOW_INTENSITY_PCT);
                    if (enabled == null || pct == null) return false;
                    p.glowEnabled = enabled.booleanValue();
                    p.glowIntensityPct = pct.intValue();
                    return true;
                }
            default:
                {
                    if (value.length() != 8) return false;
                    Integer color = tryParseHex("#" + value);
                    if (color == null) return false;
                    int c = color.intValue();
                    switch (slot) {
                        case 0:
                            p.focusColor = c;
                            break;
                        case 1:
                            p.shortBreakColor = c;
                            break;
                        case 2:
                            p.longBreakColor = c;
                            break;
                        case 3:
                            p.trackColor = c;
                            break;
                        case 4:
                            p.borderColor = c;
                            break;
                        case 5:
                            p.digitsColor = c;
                            break;
                        case 6:
                            p.textColor = c;
                            break;
                        default:
                            p.indicatorColor = c;
                            break;
                    }
                    return true;
                }
        }
    }

    private static Boolean parseFlag(String value) {
        if ("0".equals(value)) return Boolean.FALSE;
        if ("1".equals(value)) return Boolean.TRUE;
        return null;
    }

    /** نسبة عشرية بلا إشارة ضمن 0..max، وإلا null. */
    private static Integer parseBoundedPct(String value, int max) {
        if (value.isEmpty() || value.length() > 3) return null;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') return null;
        }
        int pct = Integer.parseInt(value);
        return pct <= max ? Integer.valueOf(pct) : null;
    }
}
