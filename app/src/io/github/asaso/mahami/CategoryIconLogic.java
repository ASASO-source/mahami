package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * منطق أيقونات التصنيف/المشروع (0.6.28، مسار 3) — Java خالص بلا أندرويد حتى يُختبر على JVM مثل
 * SmartFilters وTemplatesLogic. الرسم في CategoryIconView، والحفظ/الوصل عند الدمج (انظر أسفل).
 *
 * <p>لماذا الاسم هو الهوية؟ category وproject في Task نصّان حرّان بلا كيان مستقل في TaskDb (لا جدول
 * تصنيفات/مشاريع؛ القوائم DISTINCT من المهام). لذا تُحفظ هوية بصرية لكل (نوع+اسم مُطبَّع) في خريطة
 * أنماط واحدة، لا عموداً مكرراً على كل مهمة: لا ترحيل قاعدة، لا تضخّم مزامنة، وتغيير أيقونة تصنيف
 * لا يلمس updated_at لأي مهمة فلا يصنع تعارضات دمج وهمية.
 *
 * <p>النموذج: - مفتاح أيقونة نصي مستقر (education/work/...) لا رقم ترتيبي، حتى لا تنكسر البيانات
 * المحفوظة عند إعادة ترتيب القائمة. - لون: مفتاح لوحة (teal/blue/...) أو لون مخصص "#RRGGBB" من
 * منتقي الألوان القائم، أو فارغ = لون الأيقونة الافتراضي. - Style فارغ الحقلين = «تلقائي» (استنتاج
 * من الاسم)؛ وهو أيضاً شاهد حذف (tombstone) عند المزامنة الاختيارية حتى لا يُبعث اختيار أُلغي على
 * جهاز آخر. - غياب إدخال أصلاً = تلقائي أيضاً (توافق رجعي كامل: بيانات قديمة بلا أنماط تُعرض
 * بأيقونة مستنتجة ولون افتراضي).
 *
 * <p>الترميز: - اختيار مفرد مضغوط: "icon|color" (أو "icon" أو "|color" أو "" للتلقائي) — صالح
 * لحقل/تفضيل/حقل مزامنة مستقبلي. - خريطة كاملة JSON مُصدَّرة: {"version":1,"styles":{
 * "category:دراسة":{"icon":"education","color":"blue", "updated_at":123}}} بمفتاح styleKey. التحليل
 * متسامح عنصرياً ولا يرمي أبداً؛ التالف يُتخطى ويُبلَّغ في errors. - مفتاح أيقونة/لون مجهول لكنه
 * سليم الصيغة (من إصدار أحدث) يُحفظ كما هو عند إعادة الكتابة ويُرسم «عام» هنا، فلا يضيع اختيار جهاز
 * أحدث عند مروره بجهاز أقدم.
 *
 * <p>الاستنتاج من الاسم عربي/إنجليزي بمطابقة كلمات كاملة بعد تطبيع (همزات/تاء مربوطة/تشكيل/تطويل/أل
 * التعريف وبوادئ و/ب/ل/ف) حتى لا يبتلع «عمل» اسمَ «عملات» ولا «طب» اسمَ «مطبخ»، وبترتيب أخصّية يحسم
 * الأسماء المركبة.
 */
public final class CategoryIconLogic {

    private CategoryIconLogic() {}

    // ================= الأنواع =================

    public static final int KIND_CATEGORY = 0;
    public static final int KIND_PROJECT = 1;

    /** بادئة مفتاح الخريطة لكل نوع (ثابتة في التخزين/المزامنة). */
    public static String kindPrefix(int kind) {
        return kind == KIND_PROJECT ? "project" : "category";
    }

    public static int kindFromPrefix(String prefix) {
        return "project".equals(prefix) ? KIND_PROJECT : KIND_CATEGORY;
    }

    // ================= الأيقونات =================

    public static final String ICON_GENERAL = "general";
    public static final String ICON_FOLDER = "folder";
    public static final String ICON_EDUCATION = "education";
    public static final String ICON_MEDICAL = "medical";
    public static final String ICON_WORK = "work";
    public static final String ICON_FINANCE = "finance";
    public static final String ICON_CODE = "code";
    public static final String ICON_PERSONAL = "personal";
    public static final String ICON_HEALTH = "health";
    public static final String ICON_HOME = "home";
    public static final String ICON_TRAVEL = "travel";
    public static final String ICON_SHOPPING = "shopping";
    public static final String ICON_SPORT = "sport";
    public static final String ICON_FAMILY = "family";
    public static final String ICON_FOOD = "food";
    public static final String ICON_CAR = "car";
    public static final String ICON_CALENDAR = "calendar";
    public static final String ICON_STAR = "star";
    public static final String ICON_IDEA = "idea";
    public static final String ICON_MUSIC = "music";
    public static final String ICON_NATURE = "nature";
    public static final String ICON_DOCUMENT = "document";

    /** ترتيب العرض في المنتقي؛ المفاتيح هي الثابت لا المواضع. */
    public static final String[] ICON_KEYS = {
        ICON_GENERAL, ICON_FOLDER, ICON_EDUCATION, ICON_MEDICAL,
        ICON_WORK, ICON_FINANCE, ICON_CODE, ICON_PERSONAL,
        ICON_HEALTH, ICON_HOME, ICON_TRAVEL, ICON_SHOPPING,
        ICON_SPORT, ICON_FAMILY, ICON_FOOD, ICON_CAR,
        ICON_CALENDAR, ICON_STAR, ICON_IDEA, ICON_MUSIC,
        ICON_NATURE, ICON_DOCUMENT
    };

    /** تسميات عربية مصدرية للترجمة بـ I18n عند الوصل. */
    public static final String[] ICON_LABELS_AR = {
        "عام", "مجلد", "تعليم", "طب", "عمل", "مالية", "برمجة", "شخصي", "صحة", "منزل", "سفر", "تسوق",
        "رياضة", "عائلة", "طعام", "سيارة", "تقويم", "مميز", "أفكار", "موسيقى", "طبيعة", "مستندات"
    };

    public static boolean isKnownIcon(String key) {
        if (key == null) return false;
        for (String known : ICON_KEYS) {
            if (known.equals(key)) return true;
        }
        return false;
    }

    /** مفتاح آمن للرسم: المعروف كما هو، وغيره «عام». */
    public static String drawableIconKey(String key) {
        return isKnownIcon(key) ? key : ICON_GENERAL;
    }

    /** التسمية العربية المصدرية لأيقونة (مفتاح I18n عند الوصل). */
    public static String labelKeyAr(String key) {
        for (int i = 0; i < ICON_KEYS.length; i++) {
            if (ICON_KEYS[i].equals(key)) return ICON_LABELS_AR[i];
        }
        return ICON_LABELS_AR[0];
    }

    /** الافتراضي عند غياب الاسم/الاستنتاج: وسم للتصنيف ومجلد للمشروع. */
    public static String defaultIconKey(int kind) {
        return kind == KIND_PROJECT ? ICON_FOLDER : ICON_GENERAL;
    }

    // ================= الألوان =================

    /**
     * لوحة خفيفة هادئة: درجات متوسطة التشبع تعمل حبراً فوق صبغة tintOn (١٠٪ لون فوق السطح) في
     * الثيمين الداكن والفاتح، وتُفحص نسبتها في الاختبار. المفاتيح ثابتة.
     */
    public static final String[] COLOR_KEYS = {
        "teal", "blue", "indigo", "violet", "rose", "red",
        "orange", "amber", "green", "lime", "cyan", "slate"
    };

    public static final int[] COLOR_ARGB = {
        0xFF0F766E, 0xFF2563EB, 0xFF4F46E5, 0xFF7C3AED,
        0xFFE11D48, 0xFFDC2626, 0xFFEA580C, 0xFFB45309,
        0xFF15803D, 0xFF4D7C0F, 0xFF0E7490, 0xFF475569
    };

    public static final String[] COLOR_LABELS_AR = {
        "أخضر مزرق", "أزرق", "نيلي", "بنفسجي", "وردي", "أحمر",
        "برتقالي", "كهرماني", "أخضر", "ليموني", "سماوي", "رمادي"
    };

    public static boolean isPaletteColor(String key) {
        if (key == null) return false;
        for (String known : COLOR_KEYS) {
            if (known.equals(key)) return true;
        }
        return false;
    }

    /** لون مخصص سليم الصيغة "#RRGGBB" (بلا ألفا؛ الألفا تُفرض). */
    public static boolean isCustomColor(String key) {
        if (key == null || key.length() != 7 || key.charAt(0) != '#') {
            return false;
        }
        for (int i = 1; i < 7; i++) {
            char c = key.charAt(i);
            boolean hex =
                    (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    /** ARGB لمفتاح لوحة/مخصص، أو 0 إن لم يُعرف (المستدعي يبدّل). */
    public static int colorArgb(String key) {
        if (key == null) return 0;
        for (int i = 0; i < COLOR_KEYS.length; i++) {
            if (COLOR_KEYS[i].equals(key)) return COLOR_ARGB[i];
        }
        if (isCustomColor(key)) {
            return 0xFF000000 | Integer.parseInt(key.substring(1), 16);
        }
        return 0;
    }

    /** لون افتراضي هادئ لكل أيقونة (حين لا يختار المستخدم لوناً). */
    public static String defaultColorKey(String iconKey) {
        String icon = drawableIconKey(iconKey);
        if (ICON_EDUCATION.equals(icon)) return "indigo";
        if (ICON_MEDICAL.equals(icon)) return "rose";
        if (ICON_WORK.equals(icon)) return "blue";
        if (ICON_FINANCE.equals(icon)) return "amber";
        if (ICON_CODE.equals(icon)) return "violet";
        if (ICON_PERSONAL.equals(icon)) return "cyan";
        if (ICON_HEALTH.equals(icon)) return "red";
        if (ICON_HOME.equals(icon)) return "orange";
        if (ICON_TRAVEL.equals(icon)) return "cyan";
        if (ICON_SHOPPING.equals(icon)) return "rose";
        if (ICON_SPORT.equals(icon)) return "green";
        if (ICON_FAMILY.equals(icon)) return "orange";
        if (ICON_FOOD.equals(icon)) return "amber";
        if (ICON_CAR.equals(icon)) return "slate";
        if (ICON_CALENDAR.equals(icon)) return "blue";
        if (ICON_STAR.equals(icon)) return "amber";
        if (ICON_IDEA.equals(icon)) return "amber";
        if (ICON_MUSIC.equals(icon)) return "violet";
        if (ICON_NATURE.equals(icon)) return "green";
        if (ICON_DOCUMENT.equals(icon)) return "slate";
        if (ICON_FOLDER.equals(icon)) return "teal";
        return "teal";
    }

    /**
     * خلفية الشارة الخفيفة: صبغة اللون فوق سطح البطاقة بقاعدة التطبيق نفسها
     * (BackgroundLogic.tintOn) حتى تتناسق مع كل الثيمات بدل خلفية ثابتة تنكسر في أحد الوضعين.
     */
    public static int softBackgroundArgb(int argb, int surfaceArgb) {
        return BackgroundLogic.tintOn(argb, surfaceArgb);
    }

    // ============ هندسة الرسم والتباين (0.6.31 ثم 0.6.32) ============

    /**
     * سماكة خط الأيقونة بوحدات شبكة ٢٤: خط outline نحيف بارز بلا تعبئة ممتلئة. كانت ١٫٩ ثم ١٫٤٥ وما
     * زالت تبدو سميكة ممتلئة في خلية المنتقي على الجهاز، فصارت ١٫٠٥ مع صندوق أيقونة أكبر وتباين حبر
     * ٤٫٥:١: البروز من التباين وحجم الرسم لا من سماكة الخط. في أصغر شارة (٢٢dp) تبقى السماكة
     * ~٠٫٦٥dp (≥١٫٧px على كثافات الهواتف المعتادة).
     */
    public static final float STROKE_UNITS = 1.05f;

    /** حشوة صندوق الأيقونة من ضلع المربع ذي الخلفية (كانت ٠٫١٩). */
    public static final float PAD_FRACTION = 0.16f;

    /** حشوة بلا خلفية (داخل رقاقة ملوّنة أصلاً؛ كانت ٠٫٠٨). */
    public static final float PAD_FRACTION_NONE = 0.06f;

    /** نصف قطر زاوية المربع من ضلعه: حواف ناعمة خفيفة. */
    public static final float TILE_CORNER_FRACTION = 0.22f;

    /**
     * انكماش مربع خلية المنتقي داخل هدف لمسها ٤٤dp من كل جهة، فينشأ فراغ واضح بين المربعات المستقلة
     * (~٨dp) دون تضييق اللمس أو توسيع الصف عن عرض الحوار.
     */
    public static final float TILE_INSET_FRACTION = 0.09f;

    /** سماكة إطار الاختيار النشط من ضلع المربع (قوي واضح). */
    public static final float SELECTED_FRAME_FRACTION = 0.055f;

    /**
     * حد تباين حبر الأيقونة فوق خلفيتها: ٤٫٥:١ (حد النصوص) لأن الخط نحيف؛ الوضوح يُعوَّض بالتباين
     * لا بالسماكة، في الداكن والفاتح وللألوان المخصصة المتطرفة.
     */
    public static final double MIN_INK_CONTRAST = 4.5;

    /**
     * نصف قطر نقطة الأيقونة (وسم/تقويم/مالية) بوحدات الشبكة: نقطة صغيرة بوزن الخط لا كتلة ممتلئة
     * تكسر طابع outline.
     */
    public static final float DOT_RADIUS_UNITS = 0.45f;

    /** سماكة الخط بالبكسل لصندوق أيقونة بعرض boxPx. */
    public static float strokeWidthPx(float boxPx) {
        return Math.max(1.1f, STROKE_UNITS * boxPx / 24f);
    }

    /** ضلع صندوق رسم الأيقونة داخل مربع/دائرة بضلع sidePx. */
    public static float iconBoxPx(float sidePx, boolean hasBackground) {
        float pad = sidePx * (hasBackground ? PAD_FRACTION : PAD_FRACTION_NONE);
        return Math.max(0f, sidePx - pad * 2f);
    }

    /** سماكة إطار الاختيار: لا تقل عن ٢dp مهما صغرت الخلية. */
    public static float selectedFrameWidthPx(float sidePx, float density) {
        return Math.max(2f * Math.max(0.5f, density), sidePx * SELECTED_FRAME_FRACTION);
    }

    /**
     * خلفية مربع الأيقونة: صبغة خفيفة (١٢٪ لون) تنفصل بها المربعات المستقلة عن سطح الحوار/البطاقة
     * في الثيمين بمساعدة الحدّ الشعري، دون خلفية ثقيلة تجعل الخط النحيف يبدو ممتلئاً (كانت ١٦٪).
     */
    public static int tileBackgroundArgb(int argb, int surfaceArgb) {
        return BackgroundLogic.mix(argb, surfaceArgb, 88);
    }

    /**
     * حبر أيقونة مقروء فوق خلفية مربعها: اللون نفسه إن بلغ MIN_INK_CONTRAST (٤٫٥:١ مع الخط النحيف)،
     * وإلا يُغمَّق/يُفتَّح تدريجياً بعيداً عن إضاءة السطح حتى يبلغه. يعالج لوناً مخصصاً فاتحاً جداً
     * على سطح فاتح أو داكناً على داكن دون تغيير اللون المحفوظ نفسه. يُقاس على tileBackground الأقوى
     * صبغة، فيتحقق على الخلفية الأخف أيضاً عملياً.
     */
    public static int readableInkArgb(int argb, int surfaceArgb) {
        int bg = tileBackgroundArgb(argb, surfaceArgb);
        if (BackgroundLogic.contrastRatio(argb, bg) >= MIN_INK_CONTRAST) return argb;
        boolean darken = BackgroundLogic.relativeLuminance(surfaceArgb) >= 0.18;
        int current = argb;
        for (int step = 0; step < 24; step++) {
            current = shift(current, darken ? 0.82f : 1.18f, !darken);
            if (BackgroundLogic.contrastRatio(current, bg) >= MIN_INK_CONTRAST) {
                return current;
            }
        }
        // سطح متوسط الإضاءة قد لا يبلغه اتجاه واحد (أسود على
        // رمادي): الطرف الأعلى تبايناً فعلياً يفوز دائماً
        return BackgroundLogic.contrastRatio(0xFF000000, bg)
                        >= BackgroundLogic.contrastRatio(0xFFFFFFFF, bg)
                ? 0xFF000000
                : 0xFFFFFFFF;
    }

    private static int shift(int argb, float factor, boolean towardWhite) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        if (towardWhite) {
            r = Math.min(255, Math.round(r + (255 - r) * 0.18f));
            g = Math.min(255, Math.round(g + (255 - g) * 0.18f));
            b = Math.min(255, Math.round(b + (255 - b) * 0.18f));
        } else {
            r = Math.round(r * factor);
            g = Math.round(g * factor);
            b = Math.round(b * factor);
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // ======== تناسق رقائق التصنيفات وشارات البطاقة (0.6.32) ========
    //
    // سبب الخلل على الجهاز: إطار الرقاقة كان منكمشاً عمودياً
    // ٦dp (InsetDrawable) بينما حشوة المحتوى ٦dp فقط، فالخلوص
    // بين الحروف والإطار صفر؛ أي خط نظام/تطبيق أكبر أو خط
    // بعلامات أعلى (عربي/أردي) دفع الحروف داخل الإطار. وحشوة
    // رقاقة التصنيف كانت فيزيائية غير متماثلة (٨/١٢) فاختلف
    // خلوص الأيقونة عن خلوص نهاية الاسم بين RTL وLTR.
    //
    // القاعدة هنا نقية وقابلة للاختبار: الحشوة تتجاوز انكماش
    // الإطار دائماً بخلوص يتناسب مع حجم الخط الفعّال واللغة،
    // والارتفاع الأدنى يستوعب الأيقونة وسطر النص مع خلوصيه،
    // والعرض الأقصى للاسم محسوب من عرض الشاشة بعد خصم كل ما
    // حوله. عندها مهما كبر النص الفعلي (قياس TextView الحقيقي
    // عند المضيف) ينمو الإطار مع العرض الحر ويبقى الخلوص
    // ثابتاً، فلا يدخل نص/شكل في الإطار بأي لغة/خط/طول اسم؛
    // والاسم الأطول من السقف يُصغَّر خطه بحدّ ثم يُقصّ بنقاط
    // مع بقاء الاسم الكامل في وصف الوصول/الضغط المطول.

    /** حجم خط اسم الرقاقة/الشارة بالـ sp (قبل مضاعف الخط). */
    public static final float CHIP_TEXT_SP = 13f;

    public static final float BADGE_TEXT_SP = 12f;

    /** انكماش إطار الرقاقة عمودياً داخل هدف لمسها (تنفّس الصف). */
    public static final int CHIP_FRAME_INSET_V_DP = 5;

    /** سقف عرض الرقاقة الكلي من عرض الشاشة (صف قابل للتمرير). */
    public static final float CHIP_MAX_SCREEN_FRACTION = 0.85f;

    private static float clampScale(float fontScale) {
        if (Float.isNaN(fontScale) || fontScale <= 0f) return 1f;
        return Math.max(0.8f, Math.min(2.0f, fontScale));
    }

    /**
     * خلوص عمودي أدنى بين سطر النص وإطار الرقاقة/الشارة: يتناسب مع حجم الخط الفعّال، وأوسع
     * للعربي/الأردي لعلاماته فوق/تحت الحروف، بحدّين لا يضخّمان الرقاقة.
     */
    public static int textClearanceVDp(float textSp, float fontScale, String lang) {
        float factor = DisplayLogic.isArabicScriptLang(lang) ? 0.42f : 0.36f;
        int needed = (int) Math.ceil(Math.max(0f, textSp) * clampScale(fontScale) * factor);
        return Math.max(6, Math.min(14, needed));
    }

    /**
     * حشوة الرقاقة العمودية: انكماش الإطار + الخلوص، فالخلوص الفعلي بين الحروف والإطار =
     * textClearanceVDp دائماً مهما كان قياس النص الحقيقي عند المضيف.
     */
    public static int chipPadVDp(float fontScale, String lang) {
        return CHIP_FRAME_INSET_V_DP + textClearanceVDp(CHIP_TEXT_SP, fontScale, lang);
    }

    /** حشوة بداية الرقاقة (جهة الأيقونة إن وجدت) بالـ dp. */
    public static int chipPadStartDp(boolean hasIcon) {
        return hasIcon ? 10 : 14;
    }

    /** حشوة نهاية الرقاقة (بعد الاسم) بالـ dp. */
    public static int chipPadEndDp() {
        return 14;
    }

    /** فجوة الأيقونة والاسم تكبر قليلاً مع الخط. */
    public static int iconLabelGapDp(float fontScale) {
        float scale = Math.max(1f, Math.min(1.3f, clampScale(fontScale)));
        return Math.round(7f * scale);
    }

    /**
     * ضلع أيقونة صف (رقاقة/شارة/درج/تنظيم/ترويسة مجموعة): يكبر بحدّ مع الخط الفعّال حتى لا تصغر
     * الأيقونة بصرياً بجانب اسم كبير، ولا يبتلع الصف عند خط ضخم.
     */
    public static int rowIconDp(int baseDp, float fontScale) {
        float scale = Math.max(1f, Math.min(1.25f, clampScale(fontScale)));
        return Math.max(baseDp, Math.min(baseDp + 6, Math.round(baseDp * scale)));
    }

    /**
     * ارتفاع سطر نص تقديري بالـ dp (حبر + علامات) عند حجم وخط فعّال معينين؛ تقدير محافظ للارتفاع
     * الأدنى فقط، والقياس الحقيقي عند المضيف قد يزيد فينمو الإطار معه.
     */
    public static int textLineDp(float textSp, float fontScale, String lang) {
        float factor = DisplayLogic.isArabicScriptLang(lang) ? 1.5f : 1.35f;
        return (int) Math.ceil(Math.max(0f, textSp) * clampScale(fontScale) * factor);
    }

    /**
     * ارتفاع رقاقة أدنى: هدف لمس ٤٨dp على الأقل، ويكبر مع الخط ليستوعب داخل الإطار (بعد انكماشيه)
     * الأطول من الأيقونة وسطر النص مع خلوص عمودي فوقه وتحته.
     */
    public static int chipMinHeightDp(boolean hasIcon, float fontScale, String lang) {
        int content = textLineDp(CHIP_TEXT_SP, fontScale, lang);
        if (hasIcon) {
            content = Math.max(content, rowIconDp(24, fontScale));
        }
        int framed =
                CHIP_FRAME_INSET_V_DP * 2
                        + content
                        + textClearanceVDp(CHIP_TEXT_SP, fontScale, lang) * 2;
        return Math.max(48, framed);
    }

    /**
     * ارتفاع شارة بطاقة أدنى (أيقونة + اسم بلا إطار حولهما): الأيقونة أو سطر النص مع خلوصه، أيهما
     * أطول، فلا تلتصق الحروف بحافة البطاقة ولا تتجاوز مربع الأيقونة بصرياً.
     */
    public static int badgeMinHeightDp(boolean grid, float fontScale, String lang) {
        int icon = rowIconDp(grid ? 22 : 24, fontScale);
        int text =
                textLineDp(BADGE_TEXT_SP, fontScale, lang)
                        + textClearanceVDp(BADGE_TEXT_SP, fontScale, lang);
        return Math.max(icon, text);
    }

    /**
     * سقف عرض اسم رقاقة بالـ dp: عرض الرقاقة الكلي لا يتجاوز ٨٥٪ من الشاشة بعد خصم الحشوتين
     * والأيقونة وفجوتها، وبأرضية مقروءة للشاشات الضيقة جداً. ما زاد يُصغَّر خطه بحدّ
     * (DisplayLogic.autoSizeMinSp) ثم نقاط قصّ.
     */
    public static int chipLabelMaxWidthDp(int screenWidthDp, boolean hasIcon, float fontScale) {
        int screen = Math.max(200, screenWidthDp);
        int total = Math.round(screen * CHIP_MAX_SCREEN_FRACTION);
        int reserved =
                chipPadStartDp(hasIcon)
                        + chipPadEndDp()
                        + (hasIcon ? rowIconDp(24, fontScale) + iconLabelGapDp(fontScale) : 0);
        return Math.max(64, total - reserved);
    }

    /**
     * عرض نص تقديري بالـ dp لاسم عند حجم/خط معينين: معاملات حرف محافظة (عربي Kufi أعرض)، علامات
     * التشكيل صفرية العرض، والمسافات أضيق. للقرار/الاختبار لا للرسم؛ القياس الحقيقي عند المضيف
     * (Paint/TextView).
     */
    public static int estimatedTextWidthDp(String label, float textSp, float fontScale) {
        if (label == null || label.isEmpty()) return 0;
        float scale = clampScale(fontScale);
        double units = 0;
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            i += Character.charCount(cp);
            int type = Character.getType(cp);
            if (type == Character.NON_SPACING_MARK
                    || type == Character.ENCLOSING_MARK
                    || cp == 0x200C
                    || cp == 0x200D
                    || cp == 0x2066
                    || cp == 0x2067
                    || cp == 0x2068
                    || cp == 0x2069
                    || cp == 0x200E
                    || cp == 0x200F) {
                continue;
            }
            if (Character.isWhitespace(cp) || cp == 0x00A0) {
                units += 0.30;
            } else if (cp >= 0x0600 && cp <= 0x06FF
                    || cp >= 0x0750 && cp <= 0x077F
                    || cp >= 0xFB50 && cp <= 0xFDFF
                    || cp >= 0xFE70 && cp <= 0xFEFF) {
                units += cp == 0x0640 ? 0.30 : 0.60;
            } else if (Character.isUpperCase(cp)) {
                units += 0.62;
            } else {
                units += 0.54;
            }
        }
        return (int) Math.ceil(units * Math.max(0f, textSp) * scale);
    }

    /**
     * هل سيحتاج الاسم قصّاً بنقاط داخل سقف عرضه حتى بعد تصغير الخط المحدود؟ عندها الاسم الكامل واجب
     * في وصف الوصول والضغط المطول عند المضيف.
     */
    public static boolean labelNeedsEllipsis(
            String label, int maxWidthDp, float textSp, float fontScale) {
        float minSp = DisplayLogic.autoSizeMinSp(textSp);
        float ratio = textSp > 0 ? minSp / textSp : 1f;
        int atMin = (int) Math.ceil(estimatedTextWidthDp(label, textSp, fontScale) * ratio);
        return atMin > Math.max(0, maxWidthDp);
    }

    // ================= نموذج الاختيار =================

    /** اختيار مستخدم لاسم واحد؛ فارغ الحقلين = تلقائي/شاهد حذف. */
    public static class Style {
        public String icon = "";
        public String color = "";
        public long updatedAt;

        public Style() {}

        public Style(String icon, String color, long updatedAt) {
            this.icon = sanitizeIcon(icon);
            this.color = sanitizeColor(color);
            this.updatedAt = Math.max(0, updatedAt);
        }

        public boolean isAuto() {
            return icon.isEmpty() && color.isEmpty();
        }

        public Style copy() {
            Style copy = new Style();
            copy.icon = icon;
            copy.color = color;
            copy.updatedAt = updatedAt;
            return copy;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Style)) return false;
            Style o = (Style) other;
            return icon.equals(o.icon) && color.equals(o.color) && updatedAt == o.updatedAt;
        }

        @Override
        public int hashCode() {
            return (icon.hashCode() * 31 + color.hashCode()) * 31
                    + (int) (updatedAt ^ (updatedAt >>> 32));
        }
    }

    /** نتيجة جاهزة للرسم بعد الدمج بين الاختيار والاستنتاج. */
    public static class Resolved {
        /** مفتاح معروف دائماً (يُرسم مباشرة). */
        public String iconKey = ICON_GENERAL;

        /** مفتاح لوحة أو "#RRGGBB"؛ لا يفرغ أبداً. */
        public String colorKey = "teal";

        public int colorArgb;

        /** true إن جاءت الأيقونة من اختيار صريح لا استنتاج. */
        public boolean explicitIcon;

        /** true إن جاء اللون من اختيار صريح لا افتراضي الأيقونة. */
        public boolean explicitColor;
    }

    private static final int MAX_KEY_LENGTH = 24;

    /**
     * تنظيف مفتاح أيقونة وارد: المعروف، أو مجهول سليم الصيغة [a-z][a-z0-9_]* يُحفظ لتوافق إصدار
     * أحدث، وغيره فارغ (تلقائي) — لا يُخترع «عام» صريح من بيانات تالفة.
     */
    public static String sanitizeIcon(String raw) {
        if (raw == null) return "";
        String key = raw.trim().toLowerCase(Locale.US);
        if (key.isEmpty() || key.length() > MAX_KEY_LENGTH) return "";
        char first = key.charAt(0);
        if (first < 'a' || first > 'z') return "";
        for (int i = 1; i < key.length(); i++) {
            char c = key.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
            if (!ok) return "";
        }
        return key;
    }

    /**
     * تنظيف لون وارد: مفتاح لوحة، أو "#RRGGBB" (يُطبَّع لأحرف كبيرة)، أو مفتاح لوحة مستقبلي سليم
     * الصيغة يُحفظ كما هو (يُرسم بلون الأيقونة الافتراضي هنا)، وغيره فارغ.
     */
    public static String sanitizeColor(String raw) {
        if (raw == null) return "";
        String key = raw.trim();
        if (key.isEmpty()) return "";
        if (isCustomColor(key)) {
            return "#" + key.substring(1).toUpperCase(Locale.US);
        }
        String lower = key.toLowerCase(Locale.US);
        return sanitizeIcon(lower).equals(lower) ? lower : "";
    }

    // ================= ترميز اختيار مفرد =================

    /** "icon|color"؛ التلقائي الكامل "". آمن لأي حقل نصي. */
    public static String encodeStyle(Style style) {
        if (style == null || style.isAuto()) return "";
        if (style.color.isEmpty()) return style.icon;
        return style.icon + "|" + style.color;
    }

    /**
     * فك متسامح لا يرمي: يقبل "icon|color" و"icon" و"|color" واسم أيقونة قديماً وحده؛ التالف يصير
     * تلقائياً جزئياً أو كلياً بدل كسر العرض. updatedAt يمرّره المستدعي.
     */
    public static Style decodeStyle(String encoded, long updatedAt) {
        Style style = new Style();
        style.updatedAt = Math.max(0, updatedAt);
        if (encoded == null) return style;
        String text = encoded.trim();
        if (text.isEmpty()) return style;
        int bar = text.indexOf('|');
        if (bar < 0) {
            style.icon = sanitizeIcon(text);
            return style;
        }
        style.icon = sanitizeIcon(text.substring(0, bar));
        style.color = sanitizeColor(text.substring(bar + 1));
        return style;
    }

    // ================= تطبيع الاسم ومفتاحه =================

    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_STYLES = 500;

    /**
     * تطبيع اسم للمطابقة فقط (لا يغيّر الاسم المعروض/المحفوظ في المهمة): قصّ، طيّ مسافات، حذف تشكيل
     * وتطويل، توحيد أ/إ/آ→ا وة→ه وى→ي وؤ→و وئ→ي، وأحرف لاتينية صغيرة. هكذا «الدِّراسة» و«الدراسه»
     * و«Study»/«study» هوية واحدة.
     */
    public static String normalizeName(String name) {
        if (name == null) return "";
        StringBuilder out = new StringBuilder(name.length());
        boolean lastSpace = true;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c >= 0x064B && c <= 0x065F) continue; // تشكيل
            if (c == 0x0670 || c == 0x0640) continue; // ألف خنجرية/تطويل
            switch (c) {
                case 'أ':
                case 'إ':
                case 'آ':
                case 'ٱ':
                    c = 'ا';
                    break;
                case 'ة':
                    c = 'ه';
                    break;
                case 'ى':
                    c = 'ي';
                    break;
                case 'ؤ':
                    c = 'و';
                    break;
                case 'ئ':
                    c = 'ي';
                    break;
                default:
                    break;
            }
            if (Character.isWhitespace(c)) {
                if (!lastSpace) out.append(' ');
                lastSpace = true;
                continue;
            }
            out.append(Character.toLowerCase(c));
            lastSpace = false;
        }
        String normalized = out.toString().trim();
        return normalized.length() > MAX_NAME_LENGTH
                ? normalized.substring(0, MAX_NAME_LENGTH).trim()
                : normalized;
    }

    /** مفتاح الخريطة: "category:<مُطبَّع>" أو "project:<مُطبَّع>". */
    public static String styleKey(int kind, String name) {
        return kindPrefix(kind) + ":" + normalizeName(name);
    }

    /**
     * بحث في الخريطة مع بديل «أل»: إدخال حُفظ لـ«عمل» يخدم «العمل» والعكس، دون دمج الاسمين في قاعدة
     * المهام. يعيد null إن لا إدخال (تلقائي)، والإدخال الفارغ شاهد حذف يعيده كما هو ليعرف المستدعي
     * الفرق عند المزامنة.
     */
    public static Style lookup(Map<String, Style> styles, int kind, String name) {
        if (styles == null) return null;
        String normalized = normalizeName(name);
        if (normalized.isEmpty()) return null;
        Style direct = styles.get(kindPrefix(kind) + ":" + normalized);
        if (direct != null) return direct;
        String stripped = stripLeadingAl(normalized);
        if (!stripped.equals(normalized)) {
            return styles.get(kindPrefix(kind) + ":" + stripped);
        }
        return null;
    }

    private static String stripLeadingAl(String normalized) {
        if (normalized.startsWith("ال") && normalized.length() > 4) {
            return normalized.substring(2);
        }
        return normalized;
    }

    // ================= الاستنتاج من الاسم =================

    /**
     * كلمات مفتاحية لكل أيقونة (عربي مُطبَّع سلفاً + إنجليزي). المطابقة بكلمة كاملة بعد تجريد بوادئ
     * عربية شائعة، وأطول مطابقة تفوز؛ ترتيب الصفوف يحسم التعادل فقط (الأخص أولاً: طب قبل صحة، مالية
     * قبل عمل).
     */
    private static final String[][] KEYWORDS = {
        {
            ICON_MEDICAL,
            "طب",
            "طبيب",
            "اطباء",
            "مستشفي",
            "عياده",
            "دواء",
            "ادويه",
            "صيدليه",
            "اسنان",
            "علاج",
            "ممرض",
            "medical",
            "doctor",
            "hospital",
            "clinic",
            "pharmacy",
            "dentist",
            "medicine",
            "nurse"
        },
        {
            ICON_FINANCE,
            "ماليه",
            "مال",
            "اموال",
            "ميزانيه",
            "راتب",
            "رواتب",
            "فاتوره",
            "فواتير",
            "بنك",
            "مصرف",
            "قرض",
            "ديون",
            "دين",
            "استثمار",
            "اسهم",
            "محاسبه",
            "ضرائب",
            "عملات",
            "finance",
            "money",
            "budget",
            "salary",
            "invoice",
            "bank",
            "loan",
            "debt",
            "invest",
            "accounting",
            "tax",
            "expenses",
            "مصروفات",
            "نفقات"
        },
        {
            ICON_CODE,
            "برمجه",
            "كود",
            "تطوير",
            "مطور",
            "برنامج",
            "برامج",
            "تطبيق",
            "موقع",
            "ويب",
            "خادم",
            "قواعد",
            "coding",
            "code",
            "programming",
            "developer",
            "dev",
            "software",
            "app",
            "website",
            "server",
            "database",
            "android",
            "python",
            "java"
        },
        {
            ICON_EDUCATION,
            "تعليم",
            "دراسه",
            "مدرسه",
            "جامعه",
            "كليه",
            "مذاكره",
            "امتحان",
            "اختبار",
            "دروس",
            "درس",
            "كتاب",
            "كتب",
            "قراءه",
            "بحث",
            "علمي",
            "دوره",
            "تدريب",
            "education",
            "study",
            "school",
            "university",
            "college",
            "exam",
            "lesson",
            "book",
            "reading",
            "course",
            "learning",
            "homework",
            "واجب",
            "واجبات"
        },
        {
            ICON_SPORT,
            "رياضه",
            "تمرين",
            "تمارين",
            "جيم",
            "كره",
            "قدم",
            "جري",
            "سباحه",
            "يوغا",
            "عضلات",
            "لياقه",
            "sport",
            "sports",
            "gym",
            "football",
            "soccer",
            "running",
            "swimming",
            "yoga",
            "fitness",
            "workout"
        },
        {
            ICON_HEALTH,
            "صحه",
            "نوم",
            "غذاء",
            "حميه",
            "وزن",
            "تامل",
            "نفسيه",
            "فيتامين",
            "health",
            "sleep",
            "diet",
            "weight",
            "meditation",
            "wellness"
        },
        {
            ICON_TRAVEL,
            "سفر",
            "رحله",
            "رحلات",
            "طيران",
            "مطار",
            "فندق",
            "اجازه",
            "سياحه",
            "جواز",
            "تاشيره",
            "travel",
            "trip",
            "flight",
            "airport",
            "hotel",
            "vacation",
            "holiday",
            "passport",
            "visa"
        },
        {
            ICON_SHOPPING,
            "تسوق",
            "شراء",
            "مشتريات",
            "سوق",
            "متجر",
            "طلبات",
            "shopping",
            "shop",
            "buy",
            "store",
            "groceries",
            "market",
            "orders"
        },
        {
            ICON_HOME,
            "منزل",
            "بيت",
            "سكن",
            "شقه",
            "مطبخ",
            "صيانه",
            "تنظيف",
            "اثاث",
            "home",
            "house",
            "apartment",
            "kitchen",
            "cleaning",
            "maintenance",
            "furniture"
        },
        {
            ICON_FAMILY,
            "عائله",
            "اسره",
            "اولاد",
            "اطفال",
            "ابناء",
            "والدين",
            "زواج",
            "family",
            "kids",
            "children",
            "parents",
            "wedding"
        },
        {
            ICON_FOOD,
            "طعام",
            "اكل",
            "طبخ",
            "وصفات",
            "مطعم",
            "قهوه",
            "food",
            "cooking",
            "recipes",
            "restaurant",
            "coffee",
            "meals"
        },
        {
            ICON_CAR, "سياره", "سيارات", "قياده", "مرور", "بنزين", "car", "cars", "driving", "fuel",
            "vehicle"
        },
        {ICON_MUSIC, "موسيقي", "اغاني", "عزف", "بيانو", "عود", "music", "songs", "piano", "guitar"},
        {
            ICON_NATURE,
            "طبيعه",
            "حديقه",
            "زراعه",
            "نبات",
            "بيئه",
            "nature",
            "garden",
            "plants",
            "environment"
        },
        {
            ICON_IDEA,
            "افكار",
            "فكره",
            "ابداع",
            "تصميم",
            "رسم",
            "ideas",
            "idea",
            "creative",
            "design",
            "art"
        },
        {
            ICON_DOCUMENT,
            "مستندات",
            "وثائق",
            "اوراق",
            "ملفات",
            "عقود",
            "عقد",
            "documents",
            "docs",
            "files",
            "papers",
            "contracts"
        },
        {
            ICON_CALENDAR,
            "تقويم",
            "مواعيد",
            "موعد",
            "اجتماعات",
            "اجتماع",
            "جدول",
            "calendar",
            "meetings",
            "meeting",
            "schedule",
            "appointments"
        },
        {
            ICON_WORK,
            "عمل",
            "شغل",
            "وظيفه",
            "مكتب",
            "شركه",
            "فريق",
            "عميل",
            "عملاء",
            "تسليم",
            "work",
            "job",
            "office",
            "company",
            "team",
            "client",
            "clients",
            "business"
        },
        {
            ICON_PERSONAL,
            "شخصي",
            "خاص",
            "يومي",
            "يوميات",
            "اهداف",
            "هدف",
            "عادات",
            "personal",
            "private",
            "daily",
            "goals",
            "habits",
            "journal"
        },
        {
            ICON_STAR,
            "مميز",
            "مهم",
            "اولويه",
            "مفضله",
            "star",
            "important",
            "priority",
            "favorite",
            "favorites"
        },
    };

    /**
     * أيقونة مستنتجة من اسم تصنيف/مشروع؛ فارغ/مجهول يعيد افتراضي النوع. لا يغيّر أي اختيار صريح —
     * الاستنتاج طبقة عرض فقط حتى يختار المستخدم بنفسه.
     */
    public static String inferIconKey(int kind, String name) {
        List<String> tokens = tokens(normalizeName(name));
        if (tokens.isEmpty()) return defaultIconKey(kind);
        for (String[] row : KEYWORDS) {
            for (int i = 1; i < row.length; i++) {
                if (matchesKeyword(tokens, row[i])) return row[0];
            }
        }
        return defaultIconKey(kind);
    }

    private static List<String> tokens(String normalized) {
        List<String> out = new ArrayList<>();
        if (normalized.isEmpty()) return out;
        for (String raw : normalized.split("[^\\p{L}\\p{N}]+")) {
            if (raw.isEmpty()) continue;
            out.add(raw);
            String stripped = stripArabicPrefixes(raw);
            if (!stripped.equals(raw) && !stripped.isEmpty()) {
                out.add(stripped);
            }
        }
        return out;
    }

    /** تجريد و/ف/ب/ل + أل من أول كلمة عربية للمطابقة فقط. */
    private static String stripArabicPrefixes(String token) {
        String t = token;
        if (t.length() > 3) {
            char first = t.charAt(0);
            if (first == 'و' || first == 'ف' || first == 'ب' || first == 'ل') {
                t = t.substring(1);
            }
        }
        if (t.startsWith("ال") && t.length() > 4) t = t.substring(2);
        return t;
    }

    private static boolean matchesKeyword(List<String> tokens, String keyword) {
        if (keyword.indexOf(' ') >= 0) {
            return String.join(" ", tokens).contains(keyword);
        }
        for (String token : tokens) {
            if (token.equals(keyword)) return true;
            // جمع إنجليزي بسيط: books->book، classes->class
            if (token.equals(keyword + "s") || token.equals(keyword + "es")) return true;
        }
        return false;
    }

    // ================= الحل النهائي للعرض =================

    /**
     * دمج الاختيار الصريح (إن وجد) مع الاستنتاج: أيقونة صريحة معروفة تفوز، ومجهولة من إصدار أحدث
     * تُرسم «عام» مع بقاء صراحتها؛ لون صريح معروف/مخصص يفوز، ومجهول يرجع لافتراضي الأيقونة. شاهد
     * الحذف/الغياب = استنتاج كامل.
     */
    public static Resolved resolve(int kind, String name, Map<String, Style> styles) {
        Style chosen = lookup(styles, kind, name);
        Resolved out = new Resolved();
        if (chosen != null && !chosen.icon.isEmpty()) {
            out.iconKey = drawableIconKey(chosen.icon);
            out.explicitIcon = true;
        } else {
            out.iconKey = inferIconKey(kind, name);
        }
        if (chosen != null && !chosen.color.isEmpty() && colorArgb(chosen.color) != 0) {
            out.colorKey = chosen.color;
            out.explicitColor = true;
        } else {
            out.colorKey = defaultColorKey(out.iconKey);
        }
        out.colorArgb = colorArgb(out.colorKey);
        return out;
    }

    /** نوع شارة مهمة: المشروع إن وجد وإلا التصنيف (كبطاقة اليوم). */
    public static int badgeKind(Task task) {
        return task != null && task.project != null && !task.project.trim().isEmpty()
                ? KIND_PROJECT
                : KIND_CATEGORY;
    }

    /** اسم شارة مهمة؛ فارغ = لا شارة (لا مشروع ولا تصنيف). */
    public static String badgeName(Task task) {
        if (task == null) return "";
        if (badgeKind(task) == KIND_PROJECT) return task.project.trim();
        return task.category == null ? "" : task.category.trim();
    }

    public static Resolved resolveForTask(Task task, Map<String, Style> styles) {
        return resolve(badgeKind(task), badgeName(task), styles);
    }

    // ================= خريطة الأنماط JSON =================

    public static class ParseResult {
        public final Map<String, Style> styles = new LinkedHashMap<>();
        public final List<String> errors = new ArrayList<>();
    }

    /**
     * كتابة الخريطة كاملة بترتيب مفاتيح ثابت (حتمي للاختبار والمقارنة). الشواهد الفارغة تُكتب أيضاً
     * — حذفها صامتاً يُبعث اختياراً أُلغي عند مزامنة لاحقة.
     */
    public static String stylesToJson(Map<String, Style> styles) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":1,\"styles\":{");
        boolean first = true;
        if (styles != null) {
            List<String> keys = new ArrayList<>(styles.keySet());
            java.util.Collections.sort(keys);
            for (String key : keys) {
                Style style = styles.get(key);
                if (style == null || !isValidStyleKey(key)) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append(V6Json.quote(key)).append(":{");
                sb.append("\"icon\":").append(V6Json.quote(style.icon));
                sb.append(",\"color\":").append(V6Json.quote(style.color));
                sb.append(",\"updated_at\":").append(style.updatedAt);
                sb.append('}');
            }
        }
        return sb.append("}}").toString();
    }

    /**
     * قراءة متسامحة لا ترمي أبداً: جذر تالف = خريطة فارغة وخطأ واحد؛ عنصر تالف يُتخطى وحده. يقبل
     * أيضاً قيمة نصية مضغوطة "icon|color" كقيمة إدخال (صيغة يدوية/مستقبلية). إصدار أعلى من 1 يُقرأ
     * بأفضل جهد لا يُرفض كله.
     */
    public static ParseResult stylesFromJson(String json) {
        ParseResult result = new ParseResult();
        if (json == null || json.trim().isEmpty()) return result;
        Object root;
        try {
            root = V6Json.parse(json);
        } catch (RuntimeException e) {
            result.errors.add("JSON أنماط الأيقونات تالف: " + e.getMessage());
            return result;
        }
        Map<String, Object> map = V6Json.asObject(root);
        Map<String, Object> raw = map == null ? null : V6Json.asObject(map.get("styles"));
        if (raw == null) {
            result.errors.add("JSON أنماط الأيقونات بلا كائن styles");
            return result;
        }
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            if (result.styles.size() >= MAX_STYLES) {
                result.errors.add("تجاوز عدد الأنماط الحد " + MAX_STYLES + "؛ تُخطي الباقي");
                break;
            }
            String key = entry.getKey();
            if (!isValidStyleKey(key)) {
                result.errors.add("مفتاح نمط غير صالح تُخطي: " + key);
                continue;
            }
            Style style = parseStyleValue(entry.getValue());
            if (style == null) {
                result.errors.add("قيمة نمط غير صالحة تُخطيت: " + key);
                continue;
            }
            result.styles.put(key, style);
        }
        return result;
    }

    private static Style parseStyleValue(Object value) {
        if (value instanceof String) {
            return decodeStyle((String) value, 0);
        }
        Map<String, Object> map = V6Json.asObject(value);
        if (map == null) return null;
        Style style = new Style();
        style.icon = sanitizeIcon(V6Json.str(map, "icon", ""));
        style.color = sanitizeColor(V6Json.str(map, "color", ""));
        Object at = map.get("updated_at");
        if (at instanceof Number) {
            double d = ((Number) at).doubleValue();
            style.updatedAt = Double.isNaN(d) || d < 0 ? 0 : (long) d;
        }
        return style;
    }

    /** مفتاح صالح: بادئة نوع معروفة + اسم مُطبَّع غير فارغ. */
    public static boolean isValidStyleKey(String key) {
        if (key == null) return false;
        int colon = key.indexOf(':');
        if (colon <= 0 || colon == key.length() - 1) return false;
        String prefix = key.substring(0, colon);
        if (!"category".equals(prefix) && !"project".equals(prefix)) {
            return false;
        }
        String name = key.substring(colon + 1);
        return name.length() <= MAX_NAME_LENGTH
                && name.equals(normalizeName(name))
                && !name.isEmpty();
    }

    // ================= عمليات الخريطة =================

    /**
     * تعيين/إلغاء اختيار اسم: style فارغ يُحفظ شاهداً بطابع الآن (لا يُحذف المفتاح) حتى ينتشر
     * الإلغاء بالمزامنة. يعيد خريطة جديدة؛ المدخلة لا تُلمس.
     */
    public static Map<String, Style> withStyle(
            Map<String, Style> styles, int kind, String name, Style style, long now) {
        Map<String, Style> out = copyStyles(styles);
        String normalized = normalizeName(name);
        if (normalized.isEmpty()) return out;
        Style next = style == null ? new Style() : style.copy();
        next.icon = sanitizeIcon(next.icon);
        next.color = sanitizeColor(next.color);
        next.updatedAt = Math.max(0, now);
        out.put(kindPrefix(kind) + ":" + normalized, next);
        enforceCap(out);
        return out;
    }

    /**
     * نقل نمط عند إعادة تسمية تصنيف/مشروع (وصل مستقبلي مع إعادة تسمية جماعية): الهدف الموجود الأحدث
     * يفوز، والمصدر يصير شاهداً حتى لا يعود بالاسم القديم من جهاز آخر.
     */
    public static Map<String, Style> renameStyle(
            Map<String, Style> styles, int kind, String oldName, String newName, long now) {
        Map<String, Style> out = copyStyles(styles);
        String oldKey = styleKey(kind, oldName);
        String newKey = styleKey(kind, newName);
        // «عمل»→«العمل» هوية واحدة ببديل أل في البحث؛ نقلها
        // يصنع شاهداً على الصيغة القديمة يحجب النمط عنها.
        if (oldKey.equals(newKey)
                || stripLeadingAl(normalizeName(oldName))
                        .equals(stripLeadingAl(normalizeName(newName)))
                || normalizeName(oldName).isEmpty()
                || normalizeName(newName).isEmpty()) {
            return out;
        }
        Style moved = lookup(out, kind, oldName);
        if (moved == null || moved.isAuto()) return out;
        Style existing = out.get(newKey);
        if (existing == null || moved.updatedAt >= existing.updatedAt) {
            Style copy = moved.copy();
            copy.updatedAt = Math.max(0, now);
            out.put(newKey, copy);
        }
        Style tombstone = new Style();
        tombstone.updatedAt = Math.max(0, now);
        out.put(oldKey, tombstone);
        enforceCap(out);
        return out;
    }

    /**
     * دمج خريطتين للمزامنة الاختيارية: لكل مفتاح الأحدث updated_at يفوز (شاهد الحذف مشارك كامل)،
     * والتعادل يُحسم حتمياً بترميز أكبر معجمياً حتى تتقارب الأجهزة دون طابع جديد. لا تُلمس
     * المدخلتان.
     */
    public static Map<String, Style> mergeStyles(
            Map<String, Style> local, Map<String, Style> remote) {
        Map<String, Style> out = copyStyles(local);
        if (remote != null) {
            for (Map.Entry<String, Style> entry : remote.entrySet()) {
                if (entry.getValue() == null || !isValidStyleKey(entry.getKey())) continue;
                Style incoming = entry.getValue().copy();
                incoming.icon = sanitizeIcon(incoming.icon);
                incoming.color = sanitizeColor(incoming.color);
                Style current = out.get(entry.getKey());
                if (current == null
                        || incoming.updatedAt > current.updatedAt
                        || (incoming.updatedAt == current.updatedAt
                                && encodeStyle(incoming).compareTo(encodeStyle(current)) > 0)) {
                    out.put(entry.getKey(), incoming);
                }
            }
        }
        enforceCap(out);
        return out;
    }

    public static Map<String, Style> copyStyles(Map<String, Style> styles) {
        Map<String, Style> out = new LinkedHashMap<>();
        if (styles != null) {
            for (Map.Entry<String, Style> entry : styles.entrySet()) {
                if (entry.getValue() != null && isValidStyleKey(entry.getKey())) {
                    out.put(entry.getKey(), entry.getValue().copy());
                }
            }
        }
        return out;
    }

    /**
     * سقف الحجم: عند التجاوز تُسقط الشواهد الأقدم أولاً ثم الأنماط الأقدم، فلا تنمو الخريطة بلا حد
     * من أسماء عابرة.
     */
    private static void enforceCap(Map<String, Style> styles) {
        while (styles.size() > MAX_STYLES) {
            String victim = null;
            long victimAt = Long.MAX_VALUE;
            boolean victimAuto = false;
            for (Map.Entry<String, Style> entry : styles.entrySet()) {
                boolean auto = entry.getValue().isAuto();
                long at = entry.getValue().updatedAt;
                if (victim == null
                        || (auto && !victimAuto)
                        || (auto == victimAuto && at < victimAt)) {
                    victim = entry.getKey();
                    victimAt = at;
                    victimAuto = auto;
                }
            }
            if (victim == null) return;
            styles.remove(victim);
        }
    }
}
