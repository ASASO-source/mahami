package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * منطق عرض ساعة التركيز (6.9-beta): أنماط العرض والحركة واتجاه العدّ وحسابات التقدّم والتنسيق
 * والهندسة، نقيّاً قابلاً لاختبار JVM، إضافة إلى بناء قسم إعداداته. الحفظ محلي فقط في AppPrefs
 * بمفاتيح مسبوقة clock_ دون أي تعديل على AppPrefs نفسه، ولا يدخل المزامنة ولا النسخة الاحتياطية.
 *
 * <p>التوافق مع 6.8: معرّفات الأنماط الأربعة الأولى (0..3) ومفاتيح الحفظ القديمة كما هي حرفياً. كل
 * نمط له الآن ملف إعدادات مستقل (StyleProfile) يُحفظ بسلسلة واحدة في clock_profile_<id>، والمفاتيح
 * القديمة تبقى مرآة لملف النمط النشط حتى يقرأها أي كود قديم. عند أول تشغيل بعد الترقية يُبذر ملف
 * النمط النشط (وأي نمط بلا ملف محفوظ) من قيم 6.8 العامة فلا يضيع شيء.
 *
 * <p>دلالة الجولات في كل هذا الملف وTimerClockView: round هو عدد الجولات المكتملة (0..totalRounds)
 * كما في FocusStore.completedRounds، لا رقم الجولة الحالية.
 */
public final class ClockDisplayLogic {
    private ClockDisplayLogic() {}

    // ---------- أنماط العرض (الأربعة الأولى من 6.8 بلا تغيير) ----------
    public static final int STYLE_RING = 0; // ring: حلقة كلاسيكية
    public static final int STYLE_DIGITS = 1; // digits: أرقام كبيرة
    public static final int STYLE_ARC_BAR = 2; // arc_bar: شريط قوسي
    public static final int STYLE_MINIMAL = 3; // minimal: عدّاد مبسّط
    public static final int STYLE_DOUBLE_RING = 4; // double_ring
    public static final int STYLE_WIDE_ARC = 5; // wide_arc
    public static final int STYLE_HUGE_DIGITS = 6; // huge_digits
    public static final int STYLE_HOURGLASS = 7; // hourglass
    public static final int STYLE_PULSE_WAVE = 8; // pulse_wave
    public static final int STYLE_PIE_SECTOR = 9; // pie_sector
    public static final int STYLE_INDUSTRIAL = 10; // industrial
    public static final int STYLE_LINEAR_H = 11; // linear_h
    public static final int STYLE_LINEAR_V = 12; // linear_v
    public static final int STYLE_COUNT = 13;

    /** معرّفات ثابتة لا تتغير أبداً؛ تُحفظ وتُستخدم في مفاتيح الملفات. */
    private static final String[] STYLE_IDS = {
        "ring",
        "digits",
        "arc_bar",
        "minimal",
        "double_ring",
        "wide_arc",
        "huge_digits",
        "hourglass",
        "pulse_wave",
        "pie_sector",
        "industrial",
        "linear_h",
        "linear_v",
    };

    // الحركة
    public static final int MOTION_SMOOTH = 0; // سلسة مستمرة
    public static final int MOTION_SECOND_STEP = 1; // خطوة ثانية دقيقة
    public static final int MOTION_PULSE = 2; // نبض خفيف
    public static final int MOTION_COUNT = 3;

    // اتجاه العدّ (عام لكل الأنماط كما في 6.8)
    public static final int COUNT_DOWN = 0;
    public static final int COUNT_UP = 1;

    // شكل أطراف الحلقة/الشريط
    public static final int CAP_ROUND = 0; // دائرية
    public static final int CAP_FLAT = 1; // مستوية
    public static final int CAP_COUNT = 2;

    // موضع المؤشر
    public static final int MARKER_START = 0; // ثابت عند البداية
    public static final int MARKER_END = 1; // ثابت عند النهاية
    public static final int MARKER_MOVING_DOT = 2; // نقطة متحركة مع التقدّم
    public static final int MARKER_NONE = 3; // بلا مؤشر
    public static final int MARKER_COUNT = 4;

    // وزن الأرقام
    public static final int WEIGHT_REGULAR = 0;
    public static final int WEIGHT_BOLD = 1;
    public static final int WEIGHT_EXTRA = 2; // عريض جداً (bold + تسميك)
    public static final int WEIGHT_COUNT = 3;

    // نمط خط الأرقام
    public static final int DIGIT_STYLE_APP = 0; // خط التطبيق العربي
    public static final int DIGIT_STYLE_MONO = 1; // أحادي المسافة
    public static final int DIGIT_STYLE_SANS = 2; // بلا زوائد
    public static final int DIGIT_STYLE_CONDENSED = 3; // مضغوط
    public static final int DIGIT_STYLE_COUNT = 4;

    // وضع الثواني
    public static final int SECONDS_INTEGRATED = 0; // مدمجة MM:SS
    public static final int SECONDS_SIDE = 1; // جانبية صغيرة
    public static final int SECONDS_HIDDEN = 2; // مخفية (دقائق فقط)
    public static final int SECONDS_MODE_COUNT = 3;

    // حدود القيم (تُقيَّد دائماً قبل الحفظ والرسم)
    public static final int THICKNESS_MIN_PCT = 50;
    public static final int THICKNESS_MAX_PCT = 200;
    public static final int THICKNESS_DEFAULT_PCT = 100;
    public static final int FONT_MIN_PCT = 70;
    public static final int FONT_MAX_PCT = 160;
    public static final int FONT_DEFAULT_PCT = 100;
    public static final int SIZE_MIN_PCT = 60; // حجم الشكل الكلي
    public static final int SIZE_MAX_PCT = 160;
    public static final int SIZE_DEFAULT_PCT = 100;
    public static final int ASPECT_MIN_PCT = 55; // تعديل نسبة العرض/الارتفاع
    public static final int ASPECT_MAX_PCT = 180;
    public static final int ASPECT_DEFAULT_PCT = 100;
    public static final int CORNER_MIN_PCT = 0; // استدارة الحواف
    public static final int CORNER_MAX_PCT = 100;
    public static final int GAP_MIN_PCT = 0; // مسافة الحلقة عن الأرقام
    public static final int GAP_MAX_PCT = 220;
    public static final int GAP_DEFAULT_PCT = 100;
    public static final int SPEED_MIN_PCT = 50; // سرعة الحركة/النبض
    public static final int SPEED_MAX_PCT = 200;
    public static final int SPEED_DEFAULT_PCT = 100;
    public static final int DISC_MIN_PCT = 0; // عتمة قرص القراءة
    public static final int DISC_MAX_PCT = 100;
    public static final int SECONDARY_MIN_PCT = 10; // نسبة العنصر الثانوي
    public static final int SECONDARY_MAX_PCT = 92;
    public static final int SWEEP_MIN_DEG = 90; // زاوية مسح القوس/القطاع
    public static final int SWEEP_MAX_DEG = 360;
    public static final int TICKS_MIN = 0; // علامات التدريج
    public static final int TICKS_MAX = 60;
    public static final int MAX_ROUND_DOTS = 12;

    /** إطار الحركة السلسة/النبض: نحو 25 إطاراً بالثانية يكفي بصرياً. */
    public static final int FRAME_DELAY_MS = 40;

    // مفاتيح الحفظ المحلي (كلها مسبوقة clock_؛ القديمة بلا تغيير)
    public static final String KEY_STYLE = "clock_style";
    public static final String KEY_MOTION = "clock_motion";
    public static final String KEY_COUNT_DIRECTION = "clock_count_direction";
    public static final String KEY_THICKNESS_PCT = "clock_ring_thickness_pct";
    public static final String KEY_FONT_PCT = "clock_font_pct";
    public static final String KEY_SHOW_ROUNDS = "clock_show_rounds";
    public static final String KEY_SETTINGS_EXPANDED = "clock_settings_expanded";

    /** معرّف النمط النشط نصياً (ثابت عبر الإصدارات) بجانب الرقم القديم. */
    public static final String KEY_STYLE_ID = "clock_style_id";

    /** بادئة ملف إعدادات كل نمط: clock_profile_<styleId>. */
    public static final String KEY_PROFILE_PREFIX = "clock_profile_";

    /** إصدار صيغة ترميز الملف داخل السلسلة المحفوظة. */
    public static final int PROFILE_SCHEMA = 1;

    // أبعاد مرغوبة أساسية لكل شكل dp عند حجم 100% وخط 100%:
    // كبيرة افتراضياً لملء واسع، وتُقيَّد دائماً بحدود الحاوية.
    private static final int[][] BASE_SIZE_DP = {
        {300, 300}, // ring
        {340, 220}, // digits
        {320, 260}, // arc_bar
        {340, 170}, // minimal
        {320, 320}, // double_ring
        {360, 260}, // wide_arc
        {380, 240}, // huge_digits
        {260, 360}, // hourglass
        {360, 240}, // pulse_wave
        {320, 320}, // pie_sector
        {340, 200}, // industrial
        {380, 180}, // linear_h
        {200, 380}, // linear_v
    };

    /**
     * ملف إعدادات نمط واحد: كل الهندسة والأرقام والحركة الخاصة بهذا الشكل وحده، فتعديل شكل لا يغيّر
     * غيره. القيم خام (نسب/درجات) قبل أي تحويل dp، وتُقيَّد بـsanitizeProfile.
     */
    public static final class StyleProfile {
        public int sizePct = SIZE_DEFAULT_PCT;
        public int aspectPct = ASPECT_DEFAULT_PCT;
        public int thicknessPct = THICKNESS_DEFAULT_PCT;
        public int fontPct = FONT_DEFAULT_PCT;
        public int capStyle = CAP_ROUND;
        public int cornerPct = 45;
        public int gapPct = GAP_DEFAULT_PCT;
        public int markerMode = MARKER_MOVING_DOT;
        public int digitWeight = WEIGHT_BOLD;
        public int digitStyle = DIGIT_STYLE_APP;
        public boolean tabular = true;
        public int secondsMode = SECONDS_INTEGRATED;
        public boolean showRounds = true;
        public boolean showPhase = true;
        public boolean showDescription = false;
        public int motion = MOTION_SMOOTH;
        public int motionSpeedPct = SPEED_DEFAULT_PCT;
        public int discOpacityPct = 72;
        public int secondaryPct = 68;
        public int sweepDeg = 360;
        public int tickCount = 12;

        public StyleProfile copy() {
            StyleProfile p = new StyleProfile();
            p.sizePct = sizePct;
            p.aspectPct = aspectPct;
            p.thicknessPct = thicknessPct;
            p.fontPct = fontPct;
            p.capStyle = capStyle;
            p.cornerPct = cornerPct;
            p.gapPct = gapPct;
            p.markerMode = markerMode;
            p.digitWeight = digitWeight;
            p.digitStyle = digitStyle;
            p.tabular = tabular;
            p.secondsMode = secondsMode;
            p.showRounds = showRounds;
            p.showPhase = showPhase;
            p.showDescription = showDescription;
            p.motion = motion;
            p.motionSpeedPct = motionSpeedPct;
            p.discOpacityPct = discOpacityPct;
            p.secondaryPct = secondaryPct;
            p.sweepDeg = sweepDeg;
            p.tickCount = tickCount;
            return p;
        }

        /** نسخ قيم ملف آخر فوق هذا (يبقى المرجع نفسه للواجهة). */
        public void copyFrom(StyleProfile other) {
            if (other == null) return;
            sizePct = other.sizePct;
            aspectPct = other.aspectPct;
            thicknessPct = other.thicknessPct;
            fontPct = other.fontPct;
            capStyle = other.capStyle;
            cornerPct = other.cornerPct;
            gapPct = other.gapPct;
            markerMode = other.markerMode;
            digitWeight = other.digitWeight;
            digitStyle = other.digitStyle;
            tabular = other.tabular;
            secondsMode = other.secondsMode;
            showRounds = other.showRounds;
            showPhase = other.showPhase;
            showDescription = other.showDescription;
            motion = other.motion;
            motionSpeedPct = other.motionSpeedPct;
            discOpacityPct = other.discOpacityPct;
            secondaryPct = other.secondaryPct;
            sweepDeg = other.sweepDeg;
            tickCount = other.tickCount;
        }

        public boolean sameValues(StyleProfile other) {
            if (other == null) return false;
            return sizePct == other.sizePct
                    && aspectPct == other.aspectPct
                    && thicknessPct == other.thicknessPct
                    && fontPct == other.fontPct
                    && capStyle == other.capStyle
                    && cornerPct == other.cornerPct
                    && gapPct == other.gapPct
                    && markerMode == other.markerMode
                    && digitWeight == other.digitWeight
                    && digitStyle == other.digitStyle
                    && tabular == other.tabular
                    && secondsMode == other.secondsMode
                    && showRounds == other.showRounds
                    && showPhase == other.showPhase
                    && showDescription == other.showDescription
                    && motion == other.motion
                    && motionSpeedPct == other.motionSpeedPct
                    && discOpacityPct == other.discOpacityPct
                    && secondaryPct == other.secondaryPct
                    && sweepDeg == other.sweepDeg
                    && tickCount == other.tickCount;
        }
    }

    /**
     * لقطة إعدادات الساعة النشطة. الحقول القديمة (motion/ thicknessPct/fontPct/showRounds) مرآة
     * لملف النمط النشط لتوافق 6.8؛ عند وجود profile فهو مصدر الحقيقة وتُحدَّث المرآة منه في
     * sanitize، وعند غيابه يُبذر الملف منها.
     */
    public static final class Settings {
        public int style = STYLE_RING;
        public int motion = MOTION_SMOOTH;
        public int countDirection = COUNT_DOWN;
        public int thicknessPct = THICKNESS_DEFAULT_PCT;
        public int fontPct = FONT_DEFAULT_PCT;
        public boolean showRounds = true;
        public StyleProfile profile = null;

        public Settings copy() {
            Settings s = new Settings();
            s.style = style;
            s.motion = motion;
            s.countDirection = countDirection;
            s.thicknessPct = thicknessPct;
            s.fontPct = fontPct;
            s.showRounds = showRounds;
            s.profile = profile == null ? null : profile.copy();
            return s;
        }

        public Settings sanitized() {
            return sanitize(this);
        }

        /** ملف النمط النشط بعد التنقية (لا يكون null أبداً). */
        public StyleProfile activeProfile() {
            return sanitize(this).profile;
        }
    }

    public static Settings defaults() {
        return sanitize(new Settings());
    }

    // ---------- الأنماط ومعرّفاتها ----------

    /** نمط مجهول (فساد/ترحيل مستقبلي) يعود للحلقة الكلاسيكية. */
    public static int normalizeStyle(int style) {
        return style >= 0 && style < STYLE_COUNT ? style : STYLE_RING;
    }

    public static boolean isValidStyle(int style) {
        return style >= 0 && style < STYLE_COUNT;
    }

    /** المعرّف النصي الثابت للنمط، مثل "double_ring". */
    public static String styleId(int style) {
        return STYLE_IDS[normalizeStyle(style)];
    }

    /** كل المعرّفات بترتيب العرض (نسخة؛ تعديلها لا يؤثر داخلياً). */
    public static String[] allStyleIds() {
        return STYLE_IDS.clone();
    }

    /** كل أرقام الأنماط بترتيب العرض 0..STYLE_COUNT-1. */
    public static int[] allStyles() {
        int[] all = new int[STYLE_COUNT];
        for (int i = 0; i < STYLE_COUNT; i++) all[i] = i;
        return all;
    }

    public static boolean isValidStyleId(String id) {
        return styleFromIdOrMinusOne(id) >= 0;
    }

    /** نمط من معرّفه النصي؛ مجهول/فارغ يعود للحلقة الكلاسيكية. */
    public static int styleFromId(String id) {
        int found = styleFromIdOrMinusOne(id);
        return found >= 0 ? found : STYLE_RING;
    }

    private static int styleFromIdOrMinusOne(String id) {
        if (id == null) return -1;
        String trimmed = id.trim();
        for (int i = 0; i < STYLE_IDS.length; i++) {
            if (STYLE_IDS[i].equals(trimmed)) return i;
        }
        // أسماء بديلة قديمة من مسار الألوان قبل توحيد الدمج
        // (6.9): تُقرأ ولا تُحفظ أبداً؛ الرسمية أعلاه وحدها.
        if ("big_digits".equals(trimmed)) return STYLE_DIGITS;
        if ("arc".equals(trimmed)) return STYLE_ARC_BAR;
        if ("simple".equals(trimmed)) return STYLE_MINIMAL;
        return -1;
    }

    /**
     * حسم النمط النشط عند التحميل: المعرّف النصي إن كان صالحاً (أثبت عبر الإصدارات)، وإلا الرقم
     * القديم من 6.8.
     */
    public static int resolveActiveStyle(int storedStyle, String storedId) {
        int fromId = styleFromIdOrMinusOne(storedId);
        return fromId >= 0 ? fromId : normalizeStyle(storedStyle);
    }

    /** مفتاح حفظ ملف نمط: clock_profile_<styleId>. */
    public static String profileKey(int style) {
        return KEY_PROFILE_PREFIX + styleId(style);
    }

    /** هل الشكل دائري البنية (قرص دائري بدل لوحة مستديرة)؟ */
    public static boolean isCircularStyle(int style) {
        switch (normalizeStyle(style)) {
            case STYLE_RING:
            case STYLE_ARC_BAR:
            case STYLE_DOUBLE_RING:
            case STYLE_WIDE_ARC:
            case STYLE_PIE_SECTOR:
                return true;
            default:
                return false;
        }
    }

    /** هل يحتاج الشكل إطارات مستمرة أثناء الجريان (موجة/رمل/ثوانٍ)؟ */
    public static boolean needsContinuousFrames(int style) {
        switch (normalizeStyle(style)) {
            case STYLE_PULSE_WAVE:
            case STYLE_HOURGLASS:
            case STYLE_DOUBLE_RING:
                return true;
            default:
                return false;
        }
    }

    // ---------- تطبيع القيم ----------

    public static int normalizeMotion(int motion) {
        return motion >= 0 && motion < MOTION_COUNT ? motion : MOTION_SMOOTH;
    }

    public static int normalizeCountDirection(int direction) {
        return direction == COUNT_UP ? COUNT_UP : COUNT_DOWN;
    }

    public static int normalizeCapStyle(int cap) {
        return cap == CAP_FLAT ? CAP_FLAT : CAP_ROUND;
    }

    public static int normalizeMarkerMode(int marker) {
        return marker >= 0 && marker < MARKER_COUNT ? marker : MARKER_MOVING_DOT;
    }

    public static int normalizeDigitWeight(int weight) {
        return weight >= 0 && weight < WEIGHT_COUNT ? weight : WEIGHT_BOLD;
    }

    public static int normalizeDigitStyle(int digitStyle) {
        return digitStyle >= 0 && digitStyle < DIGIT_STYLE_COUNT ? digitStyle : DIGIT_STYLE_APP;
    }

    public static int normalizeSecondsMode(int mode) {
        return mode >= 0 && mode < SECONDS_MODE_COUNT ? mode : SECONDS_INTEGRATED;
    }

    /** سُمك الحلقة نسبة مئوية من الأساس، مقيّداً لمدى آمن بصرياً. */
    public static int normalizeThicknessPct(int pct) {
        return clampInt(pct, THICKNESS_MIN_PCT, THICKNESS_MAX_PCT);
    }

    public static int normalizeFontPct(int pct) {
        return clampInt(pct, FONT_MIN_PCT, FONT_MAX_PCT);
    }

    public static int normalizeSizePct(int pct) {
        return clampInt(pct, SIZE_MIN_PCT, SIZE_MAX_PCT);
    }

    public static int normalizeAspectPct(int pct) {
        return clampInt(pct, ASPECT_MIN_PCT, ASPECT_MAX_PCT);
    }

    public static int normalizeCornerPct(int pct) {
        return clampInt(pct, CORNER_MIN_PCT, CORNER_MAX_PCT);
    }

    public static int normalizeGapPct(int pct) {
        return clampInt(pct, GAP_MIN_PCT, GAP_MAX_PCT);
    }

    public static int normalizeSpeedPct(int pct) {
        return clampInt(pct, SPEED_MIN_PCT, SPEED_MAX_PCT);
    }

    public static int normalizeDiscOpacityPct(int pct) {
        return clampInt(pct, DISC_MIN_PCT, DISC_MAX_PCT);
    }

    public static int normalizeSecondaryPct(int pct) {
        return clampInt(pct, SECONDARY_MIN_PCT, SECONDARY_MAX_PCT);
    }

    public static int normalizeSweepDeg(int deg) {
        return clampInt(deg, SWEEP_MIN_DEG, SWEEP_MAX_DEG);
    }

    public static int normalizeTickCount(int count) {
        return clampInt(count, TICKS_MIN, TICKS_MAX);
    }

    /**
     * الافتراضيات الكبيرة الجاهزة لكل شكل: حجم واسع، ثوانٍ جانبية حيث تليق، وحركة/سُمك/ثانوي مضبوطة
     * لطبيعة الشكل.
     */
    public static StyleProfile defaultProfile(int style) {
        StyleProfile p = new StyleProfile();
        switch (normalizeStyle(style)) {
            case STYLE_DIGITS:
                p.secondsMode = SECONDS_SIDE;
                p.cornerPct = 30;
                p.discOpacityPct = 65;
                p.tickCount = 0;
                break;
            case STYLE_ARC_BAR:
                p.sweepDeg = 240;
                p.tickCount = 0;
                break;
            case STYLE_MINIMAL:
                p.thicknessPct = 80;
                p.cornerPct = 35;
                p.tickCount = 0;
                p.showDescription = true;
                break;
            case STYLE_DOUBLE_RING:
                p.secondaryPct = 72;
                p.gapPct = 80;
                break;
            case STYLE_WIDE_ARC:
                p.thicknessPct = 150;
                p.sweepDeg = 240;
                p.tickCount = 0;
                break;
            case STYLE_HUGE_DIGITS:
                p.fontPct = 130;
                p.digitWeight = WEIGHT_EXTRA;
                p.secondsMode = SECONDS_SIDE;
                p.cornerPct = 25;
                p.discOpacityPct = 55;
                p.tickCount = 0;
                break;
            case STYLE_HOURGLASS:
                p.thicknessPct = 90;
                p.cornerPct = 30;
                p.secondsMode = SECONDS_SIDE;
                p.secondaryPct = 60;
                p.tickCount = 0;
                break;
            case STYLE_PULSE_WAVE:
                p.motion = MOTION_PULSE;
                p.thicknessPct = 110;
                p.secondsMode = SECONDS_SIDE;
                p.secondaryPct = 50;
                p.tickCount = 0;
                break;
            case STYLE_PIE_SECTOR:
                p.discOpacityPct = 60;
                p.secondaryPct = 18;
                p.markerMode = MARKER_END;
                break;
            case STYLE_INDUSTRIAL:
                p.digitStyle = DIGIT_STYLE_MONO;
                p.thicknessPct = 70;
                p.cornerPct = 12;
                p.discOpacityPct = 85;
                p.tickCount = 0;
                p.showDescription = true;
                break;
            case STYLE_LINEAR_H:
            case STYLE_LINEAR_V:
                p.thicknessPct = 120;
                p.cornerPct = 60;
                p.secondsMode = SECONDS_SIDE;
                p.tickCount = 0;
                p.showDescription = true;
                break;
            default: // ring
                break;
        }
        return sanitizeProfile(style, p);
    }

    /** تقييد كل قيم ملف لحدودها الآمنة؛ لا يعدّل الأصل. */
    public static StyleProfile sanitizeProfile(int style, StyleProfile in) {
        StyleProfile p = in == null ? new StyleProfile() : in.copy();
        p.sizePct = normalizeSizePct(p.sizePct);
        p.aspectPct = normalizeAspectPct(p.aspectPct);
        p.thicknessPct = normalizeThicknessPct(p.thicknessPct);
        p.fontPct = normalizeFontPct(p.fontPct);
        p.capStyle = normalizeCapStyle(p.capStyle);
        p.cornerPct = normalizeCornerPct(p.cornerPct);
        p.gapPct = normalizeGapPct(p.gapPct);
        p.markerMode = normalizeMarkerMode(p.markerMode);
        p.digitWeight = normalizeDigitWeight(p.digitWeight);
        p.digitStyle = normalizeDigitStyle(p.digitStyle);
        p.secondsMode = normalizeSecondsMode(p.secondsMode);
        p.motion = normalizeMotion(p.motion);
        p.motionSpeedPct = normalizeSpeedPct(p.motionSpeedPct);
        p.discOpacityPct = normalizeDiscOpacityPct(p.discOpacityPct);
        p.secondaryPct = normalizeSecondaryPct(p.secondaryPct);
        p.sweepDeg = normalizeSweepDeg(p.sweepDeg);
        p.tickCount = normalizeTickCount(p.tickCount);
        return p;
    }

    /**
     * بذرة ترحيل 6.8: افتراضيات الشكل مع إرث قيم المستخدم العامة القديمة (سُمك/خط/نقاط/حركة) فلا
     * يفقد ضبطه.
     */
    public static StyleProfile migrateLegacyProfile(
            int style,
            int legacyThicknessPct,
            int legacyFontPct,
            boolean legacyShowRounds,
            int legacyMotion) {
        StyleProfile p = defaultProfile(style);
        p.thicknessPct = normalizeThicknessPct(legacyThicknessPct);
        p.fontPct = normalizeFontPct(legacyFontPct);
        p.showRounds = legacyShowRounds;
        p.motion = normalizeMotion(legacyMotion);
        return p;
    }

    public static Settings sanitize(Settings in) {
        Settings s = in == null ? new Settings() : in.copy();
        s.style = normalizeStyle(s.style);
        s.countDirection = normalizeCountDirection(s.countDirection);
        if (s.profile == null) {
            s.profile =
                    migrateLegacyProfile(
                            s.style, s.thicknessPct, s.fontPct, s.showRounds, s.motion);
        } else {
            s.profile = sanitizeProfile(s.style, s.profile);
        }
        // المرآة القديمة تتبع الملف دائماً بعد التنقية
        s.motion = s.profile.motion;
        s.thicknessPct = s.profile.thicknessPct;
        s.fontPct = s.profile.fontPct;
        s.showRounds = s.profile.showRounds;
        return s;
    }

    public static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    public static float clampFloat(float v, float min, float max, float fallback) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return fallback;
        return Math.max(min, Math.min(max, v));
    }

    // ---------- ترميز الملف (حفظ/استرجاع نقي قابل للاختبار) ----------

    /**
     * ترميز ملف لسلسلة واحدة ثابتة الصيغة:
     * "1;size=100;aspect=100;thick=100;font=100;cap=0;corner=45;
     * gap=100;marker=2;weight=1;digit=0;tab=1;sec=0;rounds=1;
     * phase=1;desc=0;motion=0;speed=100;disc=72;secondary=68; sweep=360;ticks=12"
     */
    public static String encodeProfile(int style, StyleProfile raw) {
        StyleProfile p = sanitizeProfile(style, raw);
        StringBuilder sb = new StringBuilder();
        sb.append(PROFILE_SCHEMA);
        appendField(sb, "size", p.sizePct);
        appendField(sb, "aspect", p.aspectPct);
        appendField(sb, "thick", p.thicknessPct);
        appendField(sb, "font", p.fontPct);
        appendField(sb, "cap", p.capStyle);
        appendField(sb, "corner", p.cornerPct);
        appendField(sb, "gap", p.gapPct);
        appendField(sb, "marker", p.markerMode);
        appendField(sb, "weight", p.digitWeight);
        appendField(sb, "digit", p.digitStyle);
        appendField(sb, "tab", p.tabular ? 1 : 0);
        appendField(sb, "sec", p.secondsMode);
        appendField(sb, "rounds", p.showRounds ? 1 : 0);
        appendField(sb, "phase", p.showPhase ? 1 : 0);
        appendField(sb, "desc", p.showDescription ? 1 : 0);
        appendField(sb, "motion", p.motion);
        appendField(sb, "speed", p.motionSpeedPct);
        appendField(sb, "disc", p.discOpacityPct);
        appendField(sb, "secondary", p.secondaryPct);
        appendField(sb, "sweep", p.sweepDeg);
        appendField(sb, "ticks", p.tickCount);
        return sb.toString();
    }

    private static void appendField(StringBuilder sb, String key, int value) {
        sb.append(';').append(key).append('=').append(value);
    }

    /** فك ترميز فوق افتراضيات الشكل؛ أي فساد يُتجاهل ويُقيَّد. */
    public static StyleProfile decodeProfile(String encoded, int style) {
        return decodeProfile(encoded, style, defaultProfile(style));
    }

    /**
     * فك ترميز فوق ملف أساس (بذرة الترحيل مثلاً): الحقول المعروفة الصالحة فقط تُطبَّق،
     * والمجهولة/الفاسدة تُترك لقيم الأساس، ثم يُقيَّد الكل لحدوده.
     */
    public static StyleProfile decodeProfile(String encoded, int style, StyleProfile fallback) {
        StyleProfile p = fallback == null ? defaultProfile(style) : fallback.copy();
        if (encoded == null || encoded.trim().isEmpty()) {
            return sanitizeProfile(style, p);
        }
        String[] parts = encoded.split(";");
        for (String part : parts) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue; // رقم الإصدار أو جزء فاسد
            String key = part.substring(0, eq).trim();
            int value;
            try {
                value = Integer.parseInt(part.substring(eq + 1).trim());
            } catch (NumberFormatException ignored) {
                continue;
            }
            switch (key) {
                case "size":
                    p.sizePct = value;
                    break;
                case "aspect":
                    p.aspectPct = value;
                    break;
                case "thick":
                    p.thicknessPct = value;
                    break;
                case "font":
                    p.fontPct = value;
                    break;
                case "cap":
                    p.capStyle = value;
                    break;
                case "corner":
                    p.cornerPct = value;
                    break;
                case "gap":
                    p.gapPct = value;
                    break;
                case "marker":
                    p.markerMode = value;
                    break;
                case "weight":
                    p.digitWeight = value;
                    break;
                case "digit":
                    p.digitStyle = value;
                    break;
                case "tab":
                    p.tabular = value != 0;
                    break;
                case "sec":
                    p.secondsMode = value;
                    break;
                case "rounds":
                    p.showRounds = value != 0;
                    break;
                case "phase":
                    p.showPhase = value != 0;
                    break;
                case "desc":
                    p.showDescription = value != 0;
                    break;
                case "motion":
                    p.motion = value;
                    break;
                case "speed":
                    p.motionSpeedPct = value;
                    break;
                case "disc":
                    p.discOpacityPct = value;
                    break;
                case "secondary":
                    p.secondaryPct = value;
                    break;
                case "sweep":
                    p.sweepDeg = value;
                    break;
                case "ticks":
                    p.tickCount = value;
                    break;
                default:
                    break; // حقل مستقبلي مجهول: تجاهل آمن
            }
        }
        return sanitizeProfile(style, p);
    }

    // ---------- التقدّم والحركة ----------

    /**
     * كسر التقدّم 0..1 من المتبقي والكلي (المتبقي هو المرجع لأنه ما يحدّثه المؤقّت فعلاً). كلي غير
     * صالح = 0، متبقٍ سالب = اكتمل، متبقٍ أكبر من الكلي = لم يبدأ.
     */
    public static float progressFraction(long remainingMs, long totalMs) {
        if (totalMs <= 0) return 0f;
        if (remainingMs <= 0) return 1f;
        if (remainingMs >= totalMs) return 0f;
        return 1f - (float) remainingMs / (float) totalMs;
    }

    /**
     * المتبقي كما يُعرض في خطوة الثانية: يُرفع لأقرب ثانية كاملة (ceil) حتى يطابق الرقم المعروض
     * تماماً ولا يقفز القوس قبل تغيّر الرقم أو بعده. 59.2 ثانية تُعرض 60 حتى تنقص فعلاً.
     */
    public static long secondStepRemainingMs(long remainingMs) {
        if (remainingMs <= 0) return 0L;
        return ((remainingMs + 999L) / 1000L) * 1000L;
    }

    /** كسر تقدّم مكمّم لثوانٍ صحيحة لحركة خطوة الثانية. */
    public static float secondStepFraction(long remainingMs, long totalMs) {
        return progressFraction(secondStepRemainingMs(remainingMs), totalMs);
    }

    /**
     * كسر التقدّم حسب الحركة المختارة: السلسة والنبض يتبعان المتبقي لحظياً، وخطوة الثانية تثبت طوال
     * الثانية ثم تنتقل مع الرقم نفسه بلا قفزات مضللة.
     */
    public static float motionFraction(int motion, long remainingMs, long totalMs) {
        if (normalizeMotion(motion) == MOTION_SECOND_STEP) {
            return secondStepFraction(remainingMs, totalMs);
        }
        return progressFraction(remainingMs, totalMs);
    }

    /**
     * تأخير الإطار التالي بالمللي ثانية، أو 0 إن لم يكن المؤقّت جارياً (لا إعادة رسم ذاتية عند
     * الإيقاف أبداً). السلسة والنبض إطار ثابت 40ms، وخطوة الثانية تنام حتى حدّ الثانية التالي
     * بالضبط فلا تستيقظ عبثاً بين الثواني.
     */
    public static int frameDelayMs(int motion, boolean running, long remainingMs) {
        return frameDelayMs(motion, running, remainingMs, SPEED_DEFAULT_PCT, false);
    }

    /**
     * تأخير الإطار مع سرعة الحركة وحاجة الشكل لإطارات مستمرة (موجة/ساعة رملية/حلقة ثوانٍ): السرعة
     * تقصّر/تطيل الإطار ضمن 16..100ms، وخطوة الثانية تبقى نائمة لحدّ الثانية مهما كان الشكل حتى لا
     * تقفز الأرقام.
     */
    public static int frameDelayMs(
            int motion, boolean running, long remainingMs, int speedPct, boolean continuousShape) {
        if (!running) return 0;
        if (normalizeMotion(motion) == MOTION_SECOND_STEP) {
            if (remainingMs <= 0) return 0;
            long intoSecond = remainingMs % 1000L;
            return (int) (intoSecond == 0 ? 1000L : intoSecond);
        }
        if (normalizeMotion(motion) == MOTION_SMOOTH && !continuousShape) {
            // سلسة على شكل ساكن البنية: إطار ثابت كالمعتاد
        }
        int speed = normalizeSpeedPct(speedPct);
        return clampInt(Math.round(FRAME_DELAY_MS * 100f / speed), 16, 100);
    }

    /** تأخير الإطار من لقطة كاملة (نمط + ملفه). */
    public static int frameDelayMs(Settings settings, boolean running, long remainingMs) {
        Settings s = sanitize(settings);
        return frameDelayMs(
                s.profile.motion,
                running,
                remainingMs,
                s.profile.motionSpeedPct,
                needsContinuousFrames(s.style));
    }

    /**
     * مقياس النبض الخفيف 0.988..1.012 بدورة 2.4 ثانية: يُرسم حول المركز فقط ولا يغيّر التخطيط ولا
     * القياس. متوقف = 1.
     */
    public static float pulseScale(long nowMs, boolean running) {
        return pulseScale(nowMs, running, SPEED_DEFAULT_PCT);
    }

    /** نبض بسرعة قابلة للضبط: الدورة 2400ms عند 100%. */
    public static float pulseScale(long nowMs, boolean running, int speedPct) {
        if (!running) return 1f;
        double period = 2400.0 * 100.0 / normalizeSpeedPct(speedPct);
        double phase = (nowMs % (long) period) / period * Math.PI * 2.0;
        return 1f + 0.012f * (float) Math.sin(phase);
    }

    /** طور الموجة 0..1 لدورة كاملة بسرعة الحركة؛ متوقف = طور ثابت. */
    public static float wavePhase(long nowMs, boolean running, int speedPct) {
        if (!running) return 0f;
        double period = 2400.0 * 100.0 / normalizeSpeedPct(speedPct);
        double phase = (nowMs % (long) period) / period;
        return (float) (phase < 0 ? phase + 1.0 : phase);
    }

    /** إزاحة موجة جيبية: phase01 طور 0..1 عبر العرض + طور الزمن. */
    public static float waveOffsetY(float xFraction, float timePhase, float amplitudePx) {
        float x = clampFloat(xFraction, 0f, 1f, 0f);
        double angle = (x * 2.0 + timePhase) * Math.PI * 2.0;
        return (float) Math.sin(angle) * amplitudePx;
    }

    // ---------- اتجاه العدّ والتنسيق ----------

    /**
     * القيمة المعروضة بالمللي ثانية حسب اتجاه العدّ. تصاعدياً يُفضَّل المنقضي الممرَّر، وإن غاب (0
     * مع تقدّم فعلي) يُشتق من الكلي ناقص المتبقي، ولا يتجاوز الكلي أبداً.
     */
    public static long displayMillis(
            int countDirection, long remainingMs, long totalMs, long elapsedMs) {
        if (normalizeCountDirection(countDirection) == COUNT_DOWN) {
            return Math.max(0L, remainingMs);
        }
        long elapsed = Math.max(0L, elapsedMs);
        if (elapsed == 0L && totalMs > 0) {
            elapsed = Math.max(0L, totalMs - Math.max(0L, remainingMs));
        }
        if (totalMs > 0) elapsed = Math.min(elapsed, totalMs);
        return elapsed;
    }

    /** ثوانٍ معروضة تنازلياً: ceil حتى لا يظهر 00:00 قبل الانتهاء. */
    public static long countdownSeconds(long remainingMs) {
        if (remainingMs <= 0) return 0L;
        return (remainingMs + 999L) / 1000L;
    }

    /** ثوانٍ معروضة تصاعدياً: floor حتى لا تسبق الزمن الفعلي. */
    public static long elapsedSeconds(long elapsedMs) {
        return Math.max(0L, elapsedMs) / 1000L;
    }

    /** ثوانٍ معروضة كاملة حسب اتجاه العدّ. */
    public static long displaySeconds(
            int countDirection, long remainingMs, long totalMs, long elapsedMs) {
        long shown = displayMillis(countDirection, remainingMs, totalMs, elapsedMs);
        return normalizeCountDirection(countDirection) == COUNT_UP
                ? elapsedSeconds(shown)
                : countdownSeconds(shown);
    }

    /** تنسيق ثوانٍ: MM:SS، وساعة فأكثر H:MM:SS. أرقام لاتينية دائماً. */
    public static String formatClockSeconds(long totalSeconds) {
        long s = Math.max(0L, totalSeconds);
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        if (h > 0) return h + ":" + two(m) + ":" + two(sec);
        return two(m) + ":" + two(sec);
    }

    /** النص الكامل المعروض حسب اتجاه العدّ. */
    public static String formatDisplay(
            int countDirection, long remainingMs, long totalMs, long elapsedMs) {
        return formatClockSeconds(displaySeconds(countDirection, remainingMs, totalMs, elapsedMs));
    }

    /** أجزاء الوقت حسب وضع الثواني: رئيسي + ثوانٍ جانبية أو فارغة. */
    public static final class TimeParts {
        public final String main;
        public final String seconds; // "" إن لم تكن جانبية

        TimeParts(String main, String seconds) {
            this.main = main;
            this.seconds = seconds;
        }

        public boolean hasSideSeconds() {
            return seconds != null && !seconds.isEmpty();
        }
    }

    /**
     * تقسيم الوقت لوضع الثواني: مدمجة = MM:SS كاملة، جانبية = MM رئيسية وSS صغيرة بجانبها، مخفية =
     * MM فقط (أو H:MM). إمكانية الوصول تستخدم دائماً النص الكامل formatDisplay.
     */
    public static TimeParts formatParts(
            int countDirection, long remainingMs, long totalMs, long elapsedMs, int secondsMode) {
        long s = displaySeconds(countDirection, remainingMs, totalMs, elapsedMs);
        int mode = normalizeSecondsMode(secondsMode);
        if (mode == SECONDS_INTEGRATED) {
            return new TimeParts(formatClockSeconds(s), "");
        }
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        String main = h > 0 ? h + ":" + two(m) : two(m);
        return new TimeParts(main, mode == SECONDS_SIDE ? two(sec) : "");
    }

    /**
     * كسر ثواني الدقيقة الحالية 0..1 لحلقة الثواني الداخلية: تنازلياً يمتلئ مع اقتراب نهاية الدقيقة
     * المعروضة، وتصاعدياً مع انقضائها، فيطابق الرقم المعروض في الاتجاهين.
     */
    public static float minuteSecondsFraction(
            int countDirection, long remainingMs, long totalMs, long elapsedMs) {
        long shown = displayMillis(countDirection, remainingMs, totalMs, elapsedMs);
        long within = shown % 60000L;
        if (normalizeCountDirection(countDirection) == COUNT_UP) {
            return within / 60000f;
        }
        return within == 0L ? 1f : 1f - within / 60000f;
    }

    /** نسبة إنجاز عددية 0..100 (للقوالب المترجمة في الواجهة). */
    public static int percentValue(float fraction) {
        float f = clampFloat(fraction, 0f, 1f, 0f);
        return Math.round(f * 100f);
    }

    /** نسبة إنجاز نصية بأرقام لاتينية: "42%". */
    public static String percentText(float fraction) {
        return percentValue(fraction) + "%";
    }

    private static String two(long v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    // ---------- أرقام أحادية العرض (tabular) ----------

    /**
     * عرض خانة حرف في التخطيط الأحادي: كل رقم بعرض أثخن رقم (digitAdvance) والنقطتان بعرضهما
     * الثابت، فلا يهتز النص أبداً عند تغيّر الثواني مهما كان الخط.
     */
    public static float tabularCellWidth(
            char c, float digitAdvance, float colonAdvance, float otherAdvance) {
        if (c >= '0' && c <= '9') return Math.max(0f, digitAdvance);
        if (c == ':') return Math.max(0f, colonAdvance);
        return Math.max(0f, otherAdvance);
    }

    /** العرض الكلي لنص بالأحادي: مجموع خاناته الثابتة. */
    public static float tabularTextWidth(
            String text, float digitAdvance, float colonAdvance, float otherAdvance) {
        if (text == null) return 0f;
        float width = 0f;
        for (int i = 0; i < text.length(); i++) {
            width += tabularCellWidth(text.charAt(i), digitAdvance, colonAdvance, otherAdvance);
        }
        return width;
    }

    /**
     * إزاحة مركز خانة الحرف index عن بداية النص بالأحادي؛ ثابتة لنفس الموضع مهما تغيّرت الأرقام
     * نفسها.
     */
    public static float tabularCharCenterOffset(
            String text, int index, float digitAdvance, float colonAdvance, float otherAdvance) {
        if (text == null || index < 0 || index >= text.length()) {
            return 0f;
        }
        float offset = 0f;
        for (int i = 0; i < index; i++) {
            offset += tabularCellWidth(text.charAt(i), digitAdvance, colonAdvance, otherAdvance);
        }
        return offset
                + tabularCellWidth(text.charAt(index), digitAdvance, colonAdvance, otherAdvance)
                        / 2f;
    }

    // ---------- هندسة الأشكال (نقية، بلا قص أبداً) ----------

    /** الأبعاد المرغوبة dp لشكل: {عرض، ارتفاع} قبل قيود الحاوية. */
    public static int[] baseSizeDp(int style) {
        int[] base = BASE_SIZE_DP[normalizeStyle(style)];
        return new int[] {base[0], base[1]};
    }

    /**
     * الحجم المرغوب dp لقياس العرض: الأساس الكبير للشكل × حجم الملف × مضاعف الخط، مع تعديل النسبة
     * (العرض ×جذر النسبة والارتفاع ÷جذرها فتبقى المساحة ثابتة)، مقيّداً 120..460 عرضاً و100..560
     * ارتفاعاً حتى لا يكسر التخطيط.
     */
    public static int[] desiredSizeDp(int style, StyleProfile raw, float fontFactor) {
        StyleProfile p = sanitizeProfile(style, raw);
        int[] base = baseSizeDp(style);
        float font = clampFloat(fontFactor, 0.6f, 2.6f, 1f);
        float scale = p.sizePct / 100f * font;
        double aspect = Math.sqrt(p.aspectPct / 100.0);
        int w = Math.round((float) (base[0] * scale * aspect));
        int h = Math.round((float) (base[1] * scale / aspect));
        return new int[] {clampInt(w, 120, 460), clampInt(h, 100, 560)};
    }

    /** نتيجة حساب هندسة رسم داخل حدود متاحة بالبكسل. */
    public static final class Layout {
        public float boxW; // عرض صندوق الشكل
        public float boxH; // ارتفاعه
        public float radius; // نصف قطر الحلقة/القوس/القطاع
        public float strokePx; // سُمك الحلقة/الشريط
        public float innerRadius; // نصف قطر العنصر الثانوي
        public float cornerRadiusPx; // استدارة حواف اللوحة
        public float gapPx; // مسافة الحلقة عن الأرقام
        public float discRadius; // نصف قطر قرص القراءة الدائري
    }

    /**
     * هندسة آمنة لأي قيم: صندوق الشكل بنسبة الشكل المعدّلة وحجمه المطلوب لكنه لا يتجاوز المتاح
     * أبداً (بهامش أمان)، والسُمك ونصف القطر والاستدارة والمسافة كلها مقيّدة بحيث radius + stroke/2
     * <= min(box)/2 دائماً فلا قص مهما كانت الإعدادات أو صغرت الحاوية.
     */
    public static Layout computeLayout(
            int style, StyleProfile raw, float availW, float availH, float density) {
        StyleProfile p = sanitizeProfile(style, raw);
        float d = clampFloat(density, 0.5f, 4f, 1f);
        float w = Math.max(0f, availW);
        float h = Math.max(0f, availH);
        Layout layout = new Layout();
        if (w <= 0f || h <= 0f) return layout;

        int[] base = baseSizeDp(style);
        double targetRatio = (double) base[0] / base[1] * (p.aspectPct / 100.0);
        // هامش أمان حول الشكل حتى لا تلامس الأطراف الدائرية الحواف
        float inset = Math.min(4f * d, Math.min(w, h) * 0.04f);
        float maxW = Math.max(1f, w - inset * 2f);
        float maxH = Math.max(1f, h - inset * 2f);
        // حجم 100% يملأ المتاح؛ الأصغر يصغّر، والأكبر يقف عند الحدود
        float fill = Math.min(1f, p.sizePct / 100f);
        float boxW = maxW * fill;
        float boxH = (float) (boxW / targetRatio);
        if (boxH > maxH * fill) {
            boxH = maxH * fill;
            boxW = (float) (boxH * targetRatio);
        }
        // حجم فوق 100% داخل حاوية أوسع من النسبة: املأ أكثر
        if (p.sizePct > 100) {
            float grow = Math.min(p.sizePct / 100f, Math.min(maxW / boxW, maxH / boxH));
            boxW *= grow;
            boxH *= grow;
        }
        layout.boxW = Math.min(boxW, maxW);
        layout.boxH = Math.min(boxH, maxH);

        float minSide = Math.min(layout.boxW, layout.boxH);
        float baseStroke = Math.max(6f * d, Math.min(18f * d, minSide / 14f));
        float stroke = baseStroke * p.thicknessPct / 100f;
        layout.strokePx = clampFloat(stroke, 1f, minSide * 0.22f, 1f);
        layout.radius = Math.max(0f, minSide / 2f - layout.strokePx / 2f - 2f * d);
        layout.innerRadius =
                Math.min(
                        layout.radius * p.secondaryPct / 100f,
                        Math.max(0f, layout.radius - layout.strokePx));
        layout.cornerRadiusPx = minSide / 2f * p.cornerPct / 100f;
        layout.gapPx = Math.min(10f * d * p.gapPct / 100f, layout.radius * 0.35f);
        layout.discRadius =
                Math.max(0f, layout.radius - layout.strokePx / 2f - layout.gapPx * 0.5f);
        return layout;
    }

    /** زاوية بدء قوس/قطاع بمسح sweepDeg مفتوح من الأسفل بتناظر. */
    public static float arcStartDeg(int sweepDeg) {
        int sweep = normalizeSweepDeg(sweepDeg);
        return sweep >= 360 ? -90f : 90f + (360f - sweep) / 2f;
    }

    /** كسر رمل الساعة الرملية العلوي المتبقي (1 عند البدء). */
    public static float hourglassTopFraction(float fraction) {
        return 1f - clampFloat(fraction, 0f, 1f, 0f);
    }

    /** هل يسيل الرمل الآن؟ أثناء الجريان وبين البدء والانتهاء. */
    public static boolean hourglassStreaming(float fraction, boolean running) {
        float f = clampFloat(fraction, 0f, 1f, 0f);
        return running && f > 0f && f < 1f;
    }

    /** طول امتلاء عدّاد خطي بالبكسل من طوله الكلي وكسر التقدّم. */
    public static float linearFillPx(float lengthPx, float fraction) {
        return Math.max(0f, lengthPx) * clampFloat(fraction, 0f, 1f, 0f);
    }

    /** زاوية مسح قطاع/قوس التقدّم بالدرجات. */
    public static float sweepAngleDeg(float fraction, int sweepDeg) {
        return normalizeSweepDeg(sweepDeg) * clampFloat(fraction, 0f, 1f, 0f);
    }

    // ---------- نقاط الجولات ----------

    /** عدد النقاط المرسومة: الكلي مقيّداً 0..12 (0 = لا نقاط). */
    public static int roundDotCount(int totalRounds) {
        return clampInt(totalRounds, 0, MAX_ROUND_DOTS);
    }

    /** النقاط الممتلئة = الجولات المكتملة مقيّدة بعدد النقاط. */
    public static int filledRoundDots(int completedRounds, int totalRounds) {
        return clampInt(completedRounds, 0, roundDotCount(totalRounds));
    }

    /**
     * فهرس نقطة الجولة الجارية (0-based) أو -1 إن اكتملت كلها أو لا جولات. تُرسم بحلقة حولها لا
     * ممتلئة.
     */
    public static int currentRoundDot(int completedRounds, int totalRounds) {
        int count = roundDotCount(totalRounds);
        int filled = filledRoundDots(completedRounds, totalRounds);
        return count > 0 && filled < count ? filled : -1;
    }

    /** هل تُرسم النقاط أصلاً؟ إعداد المستخدم ووجود جولات معاً. */
    public static boolean shouldShowRoundDots(boolean showRounds, int totalRounds) {
        return showRounds && roundDotCount(totalRounds) > 0;
    }

    // ---------- الحفظ المحلي ----------

    /**
     * تحميل اللقطة النشطة: النمط من معرّفه النصي أو رقمه القديم، وملفه المحفوظ إن وجد، وإلا بذرة
     * ترحيل من قيم 6.8 العامة. لا يكتب شيئاً عند القراءة.
     */
    public static Settings load(Context context) {
        SharedPreferences p = AppPrefs.get(context);
        Settings s = new Settings();
        s.style =
                resolveActiveStyle(
                        p.getInt(KEY_STYLE, STYLE_RING), p.getString(KEY_STYLE_ID, null));
        s.countDirection = p.getInt(KEY_COUNT_DIRECTION, COUNT_DOWN);
        s.profile = loadProfileFrom(p, s.style);
        return s.sanitized();
    }

    /**
     * حفظ فوري محلي للقطة النشطة: ملف نمطها + مرآة المفاتيح القديمة + المعرّف النصي. يعيد النسخة
     * المنقّاة المحفوظة.
     */
    public static Settings save(Context context, Settings raw) {
        Settings s = sanitize(raw);
        SharedPreferences.Editor editor = AppPrefs.get(context).edit();
        writeActive(editor, s);
        editor.putString(profileKey(s.style), encodeProfile(s.style, s.profile));
        editor.apply();
        return s;
    }

    /**
     * قراءة ملف نمط بعينه دون تغيير النمط النشط: المحفوظ إن وجد، وإلا بذرة ترحيل من قيم 6.8 العامة
     * (لا تُحفظ حتى يُعدَّل النمط فعلاً فيبقى الترحيل بلا أثر جانبي).
     */
    public static StyleProfile loadProfile(Context context, int style) {
        return loadProfileFrom(AppPrefs.get(context), normalizeStyle(style));
    }

    private static StyleProfile loadProfileFrom(SharedPreferences p, int style) {
        StyleProfile seed =
                migrateLegacyProfile(
                        style,
                        p.getInt(KEY_THICKNESS_PCT, THICKNESS_DEFAULT_PCT),
                        p.getInt(KEY_FONT_PCT, FONT_DEFAULT_PCT),
                        p.getBoolean(KEY_SHOW_ROUNDS, true),
                        p.getInt(KEY_MOTION, MOTION_SMOOTH));
        String encoded = p.getString(profileKey(style), null);
        return encoded == null ? seed : decodeProfile(encoded, style, seed);
    }

    /**
     * كتابة ملف نمط بعينه؛ إن كان هو النشط حُدّثت مرآة المفاتيح القديمة معه. يعيد النسخة المنقّاة
     * المحفوظة.
     */
    public static StyleProfile saveProfile(Context context, int style, StyleProfile raw) {
        int cleanStyle = normalizeStyle(style);
        StyleProfile clean = sanitizeProfile(cleanStyle, raw);
        SharedPreferences p = AppPrefs.get(context);
        SharedPreferences.Editor editor = p.edit();
        editor.putString(profileKey(cleanStyle), encodeProfile(cleanStyle, clean));
        int active =
                resolveActiveStyle(
                        p.getInt(KEY_STYLE, STYLE_RING), p.getString(KEY_STYLE_ID, null));
        if (active == cleanStyle) {
            writeMirror(editor, clean);
        }
        editor.apply();
        return clean;
    }

    /**
     * إعادة ضبط نمط لافتراضياته الكبيرة الجاهزة (تُكتب صراحة فلا تعود بذرة الترحيل). يعيد
     * الافتراضيات المحفوظة.
     */
    public static StyleProfile resetProfile(Context context, int style) {
        return saveProfile(context, style, defaultProfile(style));
    }

    /** هل لهذا النمط ملف محفوظ صراحة (لا مجرد بذرة ترحيل)؟ */
    public static boolean hasSavedProfile(Context context, int style) {
        return AppPrefs.get(context).contains(profileKey(normalizeStyle(style)));
    }

    /**
     * تبديل النمط النشط مع حفظ ملف النمط السابق كما هو وتحميل ملف الجديد وتحديث المرآة القديمة.
     * يعيد اللقطة النشطة الجديدة كاملة لتعيد الواجهة رسمها.
     */
    public static Settings selectStyle(Context context, int style) {
        Settings s = new Settings();
        s.style = normalizeStyle(style);
        s.countDirection = AppPrefs.get(context).getInt(KEY_COUNT_DIRECTION, COUNT_DOWN);
        s.profile = loadProfile(context, s.style);
        return save(context, s);
    }

    private static void writeActive(SharedPreferences.Editor editor, Settings s) {
        editor.putInt(KEY_STYLE, s.style);
        editor.putString(KEY_STYLE_ID, styleId(s.style));
        editor.putInt(KEY_COUNT_DIRECTION, s.countDirection);
        writeMirror(editor, s.profile);
    }

    private static void writeMirror(SharedPreferences.Editor editor, StyleProfile p) {
        editor.putInt(KEY_MOTION, p.motion);
        editor.putInt(KEY_THICKNESS_PCT, p.thicknessPct);
        editor.putInt(KEY_FONT_PCT, p.fontPct);
        editor.putBoolean(KEY_SHOW_ROUNDS, p.showRounds);
    }

    // ---------- أسماء عربية (تُترجم عبر I18n عند العرض) ----------

    public static String styleNameAr(int style) {
        switch (normalizeStyle(style)) {
            case STYLE_DIGITS:
                return "أرقام كبيرة صافية";
            case STYLE_ARC_BAR:
                return "شريط قوسي";
            case STYLE_MINIMAL:
                return "عدّاد مبسّط";
            case STYLE_DOUBLE_RING:
                return "حلقة مزدوجة";
            case STYLE_WIDE_ARC:
                return "قوس عريض";
            case STYLE_HUGE_DIGITS:
                return "عدّاد رقمي ضخم";
            case STYLE_HOURGLASS:
                return "ساعة رملية";
            case STYLE_PULSE_WAVE:
                return "نبض وموجة";
            case STYLE_PIE_SECTOR:
                return "قطاع زاوي";
            case STYLE_INDUSTRIAL:
                return "رقمية صناعية";
            case STYLE_LINEAR_H:
                return "عدّاد خطي أفقي";
            case STYLE_LINEAR_V:
                return "عدّاد خطي عمودي";
            default:
                return "حلقة دائرية كلاسيكية";
        }
    }

    public static String motionNameAr(int motion) {
        switch (normalizeMotion(motion)) {
            case MOTION_SECOND_STEP:
                return "خطوة ثانية دقيقة";
            case MOTION_PULSE:
                return "نبض خفيف";
            default:
                return "سلسة مستمرة";
        }
    }

    public static String countDirectionNameAr(int direction) {
        return normalizeCountDirection(direction) == COUNT_UP ? "عدّ تصاعدي" : "عدّ تنازلي";
    }

    public static String capStyleNameAr(int cap) {
        return normalizeCapStyle(cap) == CAP_FLAT ? "أطراف مستوية" : "أطراف دائرية";
    }

    public static String markerModeNameAr(int marker) {
        switch (normalizeMarkerMode(marker)) {
            case MARKER_START:
                return "مؤشر عند البداية";
            case MARKER_END:
                return "مؤشر عند النهاية";
            case MARKER_NONE:
                return "بلا مؤشر";
            default:
                return "نقطة متحركة";
        }
    }

    public static String digitWeightNameAr(int weight) {
        switch (normalizeDigitWeight(weight)) {
            case WEIGHT_REGULAR:
                return "أرقام عادية";
            case WEIGHT_EXTRA:
                return "أرقام عريضة جداً";
            default:
                return "أرقام عريضة";
        }
    }

    public static String digitStyleNameAr(int digitStyle) {
        switch (normalizeDigitStyle(digitStyle)) {
            case DIGIT_STYLE_MONO:
                return "خط أحادي المسافة";
            case DIGIT_STYLE_SANS:
                return "خط بلا زوائد";
            case DIGIT_STYLE_CONDENSED:
                return "خط مضغوط";
            default:
                return "خط التطبيق";
        }
    }

    public static String secondsModeNameAr(int mode) {
        switch (normalizeSecondsMode(mode)) {
            case SECONDS_SIDE:
                return "ثوانٍ جانبية";
            case SECONDS_HIDDEN:
                return "إخفاء الثواني";
            default:
                return "ثوانٍ مدمجة";
        }
    }

    // ---------- قسم الإعدادات ----------

    /**
     * قسم إعدادات ساعة التركيز: بطاقة قابلة للطي فيها معاينة حية ثابتة (غير جارية فلا إعادة رسم
     * ذاتية)، ورقائق اختيار للنمط (13 شكلاً) والحركة واتجاه العدّ والثواني والأطراف والمؤشر ووزن
     * الأرقام وخطها، ومنزلقات الهندسة كلها لملف النمط الحالي وحده، ومفاتيح النقاط والمرحلة والوصف
     * والأرقام أحادية العرض، وزر إعادة ضبط النمط. تبديل النمط يعيد بناء القسم بملف النمط الجديد. كل
     * تغيير يُحفظ فوراً محلياً ويحدّث المعاينة ويستدعي onChanged (قد يكون null). الصفوف تلتف/تتمرّر
     * أفقياً بدل القص في RTL/LTR وخط كبير.
     */
    public static View buildSettingsSection(final BaseActivity activity, final Runnable onChanged) {
        LinearLayout card = activity.card();
        card.setLayoutDirection(activity.layoutDir());
        populateSettingsSection(activity, card, onChanged);
        return card;
    }

    private static void populateSettingsSection(
            final BaseActivity activity, final LinearLayout card, final Runnable onChanged) {
        card.removeAllViews();
        final Settings settings = load(activity);
        final StyleProfile profile = settings.profile;

        // ترويسة قابلة للطي: عنوان + زر إظهار/إخفاء واضح
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(activity.layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title =
                activity.text(I18n.t(activity, "شكل ساعة التركيز"), 16, activity.ink, true);
        title.setMaxLines(2);
        header.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final Button fold = activity.smallButton(I18n.t(activity, "إخفاء"), activity.teal);
        fold.setContentDescription(I18n.t(activity, "طي قسم شكل ساعة التركيز أو فتحه"));
        header.addView(fold, activity.lpWrap());
        card.addView(header, activity.lpMatch());

        TextView note =
                activity.text(
                        I18n.t(activity, "تُحفظ اختيارات الساعة على هذا الجهاز فقط ولا تُزامَن"),
                        12.5f,
                        activity.muted,
                        false);
        note.setMaxLines(3);
        card.addView(note, activity.lpMatchTop(2));

        final LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(activity.layoutDir());
        card.addView(body, activity.lpMatchTop(8));

        // معاينة ثابتة بقيم واقعية: 18:24 متبقية من 25 دقيقة،
        // وارتفاعها يتبع نسبة الشكل حتى لا تُقص الأشكال الطولية
        final TimerClockView preview = new TimerClockView(activity);
        // ألوان المعاينة من بروفيل لون الشكل نفسه (ClockStore)
        preview.setContentDescription(I18n.t(activity, "معاينة شكل ساعة التركيز"));
        int[] desired = desiredSizeDp(settings.style, profile, 1f);
        int previewH = clampInt(Math.round(320f * desired[1] / Math.max(1, desired[0])), 150, 340);
        LinearLayout.LayoutParams previewLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(previewH));
        previewLp.topMargin = activity.dp(4);
        body.addView(preview, previewLp);
        refreshPreview(activity, preview);

        final Runnable changed =
                new Runnable() {
                    @Override
                    public void run() {
                        Settings clean = save(activity, settings);
                        settings.style = clean.style;
                        settings.countDirection = clean.countDirection;
                        // نفس مرجع الملف الذي تلتقطه عناصر التحكم
                        profile.copyFrom(clean.profile);
                        settings.profile = profile;
                        settings.motion = clean.motion;
                        settings.thicknessPct = clean.thicknessPct;
                        settings.fontPct = clean.fontPct;
                        settings.showRounds = clean.showRounds;
                        preview.reloadClockPrefs();
                        refreshPreview(activity, preview);
                        if (onChanged != null) onChanged.run();
                    }
                };

        // النمط: تبديله يحفظ ملف الحالي ويعيد البناء بملف الجديد
        body.addView(groupLabel(activity, "نمط الساعة"), activity.lpMatchTop(12));
        final ChipGroup styleChips = new ChipGroup(activity);
        for (int i = 0; i < STYLE_COUNT; i++) {
            final int value = i;
            styleChips.add(
                    styleNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            if (value == settings.style) return;
                            save(activity, settings);
                            selectStyle(activity, value);
                            populateSettingsSection(activity, card, onChanged);
                            if (onChanged != null) onChanged.run();
                        }
                    });
        }
        styleChips.select(settings.style);
        body.addView(activity.horizontalScrollRow(styleChips.row, 2), activity.lpMatchTop(4));

        // الحركة وسرعتها
        body.addView(groupLabel(activity, "حركة الساعة"), activity.lpMatchTop(12));
        final ChipGroup motionChips = new ChipGroup(activity);
        for (int i = 0; i < MOTION_COUNT; i++) {
            final int value = i;
            motionChips.add(
                    motionNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            profile.motion = value;
                            changed.run();
                        }
                    });
        }
        motionChips.select(profile.motion);
        body.addView(activity.horizontalScrollRow(motionChips.row, 2), activity.lpMatchTop(4));
        body.addView(
                sliderRow(
                        activity,
                        "سرعة الحركة",
                        profile.motionSpeedPct,
                        SPEED_MIN_PCT,
                        SPEED_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.motionSpeedPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));

        // اتجاه العدّ (عام) ووضع الثواني (لكل نمط)
        body.addView(groupLabel(activity, "اتجاه العدّ"), activity.lpMatchTop(12));
        final ChipGroup directionChips = new ChipGroup(activity);
        for (int i = 0; i < 2; i++) {
            final int value = i;
            directionChips.add(
                    countDirectionNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            settings.countDirection = value;
                            changed.run();
                        }
                    });
        }
        directionChips.select(settings.countDirection);
        body.addView(activity.horizontalScrollRow(directionChips.row, 2), activity.lpMatchTop(4));
        body.addView(groupLabel(activity, "وضع الثواني"), activity.lpMatchTop(12));
        final ChipGroup secondsChips = new ChipGroup(activity);
        for (int i = 0; i < SECONDS_MODE_COUNT; i++) {
            final int value = i;
            secondsChips.add(
                    secondsModeNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            profile.secondsMode = value;
                            changed.run();
                        }
                    });
        }
        secondsChips.select(profile.secondsMode);
        body.addView(activity.horizontalScrollRow(secondsChips.row, 2), activity.lpMatchTop(4));

        // هندسة الشكل: حجم ونسبة وسُمك ومسافة واستدارة وثانوي
        body.addView(groupLabel(activity, "هندسة الشكل"), activity.lpMatchTop(12));
        body.addView(
                sliderRow(
                        activity,
                        "حجم الساعة",
                        profile.sizePct,
                        SIZE_MIN_PCT,
                        SIZE_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.sizePct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(4));
        body.addView(
                sliderRow(
                        activity,
                        "نسبة العرض إلى الارتفاع",
                        profile.aspectPct,
                        ASPECT_MIN_PCT,
                        ASPECT_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.aspectPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));
        body.addView(
                sliderRow(
                        activity,
                        "سُمك الحلقة",
                        profile.thicknessPct,
                        THICKNESS_MIN_PCT,
                        THICKNESS_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.thicknessPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));
        body.addView(
                sliderRow(
                        activity,
                        "مسافة الحلقة عن الأرقام",
                        profile.gapPct,
                        GAP_MIN_PCT,
                        GAP_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.gapPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));
        body.addView(
                sliderRow(
                        activity,
                        "استدارة الحواف",
                        profile.cornerPct,
                        CORNER_MIN_PCT,
                        CORNER_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.cornerPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));
        body.addView(
                sliderRow(
                        activity,
                        "حجم العنصر الثانوي",
                        profile.secondaryPct,
                        SECONDARY_MIN_PCT,
                        SECONDARY_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.secondaryPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));
        body.addView(
                sliderRow(
                        activity,
                        "زاوية القوس",
                        profile.sweepDeg,
                        SWEEP_MIN_DEG,
                        SWEEP_MAX_DEG,
                        "°",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.sweepDeg = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));
        body.addView(
                sliderRow(
                        activity,
                        "علامات التدريج",
                        profile.tickCount,
                        TICKS_MIN,
                        TICKS_MAX,
                        "",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.tickCount = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));
        body.addView(
                sliderRow(
                        activity,
                        "عتمة قرص القراءة",
                        profile.discOpacityPct,
                        DISC_MIN_PCT,
                        DISC_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.discOpacityPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(8));

        // الأطراف والمؤشر
        body.addView(groupLabel(activity, "شكل الأطراف"), activity.lpMatchTop(12));
        final ChipGroup capChips = new ChipGroup(activity);
        for (int i = 0; i < CAP_COUNT; i++) {
            final int value = i;
            capChips.add(
                    capStyleNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            profile.capStyle = value;
                            changed.run();
                        }
                    });
        }
        capChips.select(profile.capStyle);
        body.addView(activity.horizontalScrollRow(capChips.row, 2), activity.lpMatchTop(4));
        body.addView(groupLabel(activity, "موضع المؤشر"), activity.lpMatchTop(12));
        final ChipGroup markerChips = new ChipGroup(activity);
        for (int i = 0; i < MARKER_COUNT; i++) {
            final int value = i;
            markerChips.add(
                    markerModeNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            profile.markerMode = value;
                            changed.run();
                        }
                    });
        }
        markerChips.select(profile.markerMode);
        body.addView(activity.horizontalScrollRow(markerChips.row, 2), activity.lpMatchTop(4));

        // الأرقام: حجم ووزن وخط وأحادية العرض
        body.addView(groupLabel(activity, "الأرقام"), activity.lpMatchTop(12));
        body.addView(
                sliderRow(
                        activity,
                        "حجم خط الساعة",
                        profile.fontPct,
                        FONT_MIN_PCT,
                        FONT_MAX_PCT,
                        "%",
                        new SliderChange() {
                            @Override
                            public void onValue(int value) {
                                profile.fontPct = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(4));
        final ChipGroup weightChips = new ChipGroup(activity);
        for (int i = 0; i < WEIGHT_COUNT; i++) {
            final int value = i;
            weightChips.add(
                    digitWeightNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            profile.digitWeight = value;
                            changed.run();
                        }
                    });
        }
        weightChips.select(profile.digitWeight);
        body.addView(activity.horizontalScrollRow(weightChips.row, 2), activity.lpMatchTop(8));
        final ChipGroup digitChips = new ChipGroup(activity);
        for (int i = 0; i < DIGIT_STYLE_COUNT; i++) {
            final int value = i;
            digitChips.add(
                    digitStyleNameAr(i),
                    new Runnable() {
                        @Override
                        public void run() {
                            profile.digitStyle = value;
                            changed.run();
                        }
                    });
        }
        digitChips.select(profile.digitStyle);
        body.addView(activity.horizontalScrollRow(digitChips.row, 2), activity.lpMatchTop(8));

        // مفاتيح الإظهار
        body.addView(
                checkRow(
                        activity,
                        "أرقام أحادية العرض ثابتة",
                        profile.tabular,
                        new CheckChange() {
                            @Override
                            public void onValue(boolean value) {
                                profile.tabular = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(6));
        body.addView(
                checkRow(
                        activity,
                        "إظهار نقاط الجولات",
                        profile.showRounds,
                        new CheckChange() {
                            @Override
                            public void onValue(boolean value) {
                                profile.showRounds = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(2));
        body.addView(
                checkRow(
                        activity,
                        "إظهار اسم المرحلة",
                        profile.showPhase,
                        new CheckChange() {
                            @Override
                            public void onValue(boolean value) {
                                profile.showPhase = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(2));
        body.addView(
                checkRow(
                        activity,
                        "إظهار النص الوصفي",
                        profile.showDescription,
                        new CheckChange() {
                            @Override
                            public void onValue(boolean value) {
                                profile.showDescription = value;
                                changed.run();
                            }
                        }),
                activity.lpMatchTop(2));

        // إعادة ضبط هذا النمط وحده
        Button reset =
                activity.secondaryButton(I18n.t(activity, "إعادة ضبط هذا الشكل"), activity.teal);
        reset.setContentDescription(
                I18n.t(activity, "إعادة ضبط إعدادات شكل الساعة الحالي لافتراضياته"));
        reset.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        resetProfile(activity, settings.style);
                        populateSettingsSection(activity, card, onChanged);
                        if (onChanged != null) onChanged.run();
                    }
                });
        body.addView(reset, activity.lpMatchTop(10));

        // حالة الطي محفوظة محلياً أيضاً
        boolean expanded = AppPrefs.get(activity).getBoolean(KEY_SETTINGS_EXPANDED, true);
        applyFold(activity, body, fold, expanded);
        fold.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        boolean nowExpanded = body.getVisibility() != View.VISIBLE;
                        AppPrefs.get(activity)
                                .edit()
                                .putBoolean(KEY_SETTINGS_EXPANDED, nowExpanded)
                                .apply();
                        applyFold(activity, body, fold, nowExpanded);
                    }
                });
    }

    private static void applyFold(BaseActivity activity, View body, Button fold, boolean expanded) {
        body.setVisibility(expanded ? View.VISIBLE : View.GONE);
        fold.setText(I18n.t(activity, expanded ? "إخفاء" : "إظهار"));
    }

    private static void refreshPreview(BaseActivity activity, TimerClockView preview) {
        // جولة مكتملة من أربع حتى تظهر النقاط في المعاينة
        preview.setTimerState(
                I18n.t(activity, "تركيز"),
                18L * 60L * 1000L + 24L * 1000L,
                25L * 60L * 1000L,
                6L * 60L * 1000L + 36L * 1000L,
                false,
                1,
                4);
    }

    private static TextView groupLabel(BaseActivity activity, String labelAr) {
        TextView label = activity.text(I18n.t(activity, labelAr), 14, activity.ink, true);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    private interface SliderChange {
        void onValue(int value);
    }

    private interface CheckChange {
        void onValue(boolean value);
    }

    private static View checkRow(
            final BaseActivity activity,
            String labelAr,
            boolean checked,
            final CheckChange change) {
        CheckBox box = activity.checkRow(I18n.t(activity, labelAr), checked);
        box.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.haptic(v);
                        change.onValue(((CheckBox) v).isChecked());
                    }
                });
        return box;
    }

    /**
     * صف منزلق: عنوان وقيمة يلتفان عند خط كبير، ومنزلق بعرض كامل وهدف لمس 48dp تحتهما، كما في صفوف
     * الصوت.
     */
    private static View sliderRow(
            final BaseActivity activity,
            final String labelAr,
            int value,
            final int min,
            final int max,
            final String unit,
            final SliderChange change) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(activity.layoutDir());

        LinearLayout captionRow = new LinearLayout(activity);
        captionRow.setOrientation(LinearLayout.HORIZONTAL);
        captionRow.setLayoutDirection(activity.layoutDir());
        captionRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption = activity.text(I18n.t(activity, labelAr), 14, activity.ink, false);
        caption.setMaxLines(2);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        captionRow.addView(
                caption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView percent =
                activity.badge(
                        I18n.unitValue(activity, clampInt(value, min, max), unit), activity.teal);
        LinearLayout.LayoutParams percentLp = activity.lpWrap();
        percentLp.setMarginStart(activity.dp(8));
        captionRow.addView(percent, percentLp);
        wrap.addView(captionRow, activity.lpMatch());

        SeekBar bar = new SeekBar(activity);
        bar.setLayoutDirection(activity.layoutDir());
        activity.styleSeekBar(bar);
        bar.setMax(max - min);
        bar.setProgress(clampInt(value, min, max) - min);
        bar.setMinHeight(activity.dp(48));
        bar.setContentDescription(I18n.t(activity, labelAr));
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                        int v = min + progress;
                        percent.setText(I18n.unitValue(activity, v, unit));
                        if (fromUser) change.onValue(v);
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {}
                });
        wrap.addView(bar, activity.lpMatch());
        return wrap;
    }

    /**
     * مجموعة رقائق اختيار واحد: المحددة بسطح بديل وحدّ تمييز أسمك وخط عريض حتى تُقرأ حالتها من
     * الشكل لا اللون وحده.
     */
    private static final class ChipGroup {
        final LinearLayout row;
        private final BaseActivity activity;
        private final List<Button> buttons = new ArrayList<>();
        private int selected = -1;

        ChipGroup(BaseActivity activity) {
            this.activity = activity;
            row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(activity.layoutDir());
        }

        void add(String labelAr, final Runnable onPick) {
            final int index = buttons.size();
            Button chip = activity.secondaryButton(I18n.t(activity, labelAr), activity.ink);
            chip.setContentDescription(I18n.t(activity, labelAr));
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            select(index);
                            onPick.run();
                        }
                    });
            LinearLayout.LayoutParams lp = activity.lpWrap();
            lp.setMarginEnd(activity.dp(8));
            row.addView(chip, lp);
            buttons.add(chip);
        }

        void select(int index) {
            selected = index;
            for (int i = 0; i < buttons.size(); i++) {
                Button chip = buttons.get(i);
                boolean isSelected = i == selected;
                chip.setTypeface(activity.appFont(isSelected));
                chip.setTextColor(isSelected ? activity.teal : activity.ink);
                chip.setBackground(
                        isSelected
                                ? activity.roundedBorder(
                                        activity.surfaceAlt,
                                        activity.teal,
                                        DisplayLogic.RADIUS_CONTROL,
                                        2)
                                : activity.roundedBorder(
                                        activity.surface,
                                        activity.border,
                                        DisplayLogic.RADIUS_CONTROL));
            }
        }
    }
}
