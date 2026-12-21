package io.github.asaso.mahami;

/**
 * منطق نقي لإعدادات المظهر والشاشة (6.1-beta): قيم افتراضية وحدود آمنة وحسابات هوامش النظام وعرض
 * أعمدة الكانبان، بلا أي اعتماد على Android حتى تُختبر على JVM. الهدف أن يستطيع المستخدم إصلاح أي
 * خطأ عرض من داخل التطبيق: هوامش يدوية، كثافة، خط، وزر «إصلاح العرض» المحافظ.
 */
public final class DisplayLogic {
    private DisplayLogic() {}

    // الكثافة
    public static final int DENSITY_COMPACT = 0;
    public static final int DENSITY_MEDIUM = 1;
    public static final int DENSITY_COMFY = 2;

    // حجم القائمة السفلية
    public static final int NAV_COMPACT = 0;
    public static final int NAV_NORMAL = 1;
    public static final int NAV_LARGE = 2;

    // موضع الزر العائم: 0 بداية (يمين في RTL)، 1 نهاية (يسار في RTL)
    public static final int FAB_START = 0;
    public static final int FAB_END = 1;

    // اتجاه الواجهة: 0 حسب اللغة (ar/ur يمين، الباقي يسار)، 1 فرض RTL، 2 فرض LTR
    public static final int DIR_AUTO = 0;
    public static final int DIR_RTL = 1;
    public static final int DIR_LTR = 2;

    // عرض الكانبان
    public static final int KANBAN_HORIZONTAL = 0;
    public static final int KANBAN_VERTICAL = 1;

    // رموز زوايا موحّدة (6.7-beta): بطاقة/فقاعة أوسع، عناصر تحكم
    // وحقول أضيق، ورقائق/شارات دائرية كاملة. كلها تمر على
    // scaledCorner فيحترمها إعداد «استدارة الزوايا» عند المستخدم
    // (الدائري الكامل يبقى دائرياً مهما كان الإعداد).
    public static final int RADIUS_CARD = 18;
    public static final int RADIUS_BUBBLE = 18;
    public static final int RADIUS_CONTROL = 14;
    public static final int RADIUS_PILL = 999;

    /** لقطة إعدادات مظهر كاملة (قيم خام قبل أي تحويل dp). */
    public static final class Settings {
        public float fontScale = 1.0f;
        public int density = DENSITY_MEDIUM;
        public int cornerDp = 16;
        public int spacingPct = 100;
        public boolean navLabels = true;
        public int navSize = NAV_NORMAL;
        public int extraBottomDp = 0;
        public int extraTopDp = 0;
        public boolean fabVisible = true;
        public int fabSizeDp = 52;
        public int fabSide = FAB_END;
        public boolean headerCompact = false;
        public boolean statusLine = true;
        public int direction = DIR_AUTO;
        public int kanbanMode = KANBAN_HORIZONTAL;
        public int accent = 0;

        public Settings copy() {
            Settings s = new Settings();
            s.fontScale = fontScale;
            s.density = density;
            s.cornerDp = cornerDp;
            s.spacingPct = spacingPct;
            s.navLabels = navLabels;
            s.navSize = navSize;
            s.extraBottomDp = extraBottomDp;
            s.extraTopDp = extraTopDp;
            s.fabVisible = fabVisible;
            s.fabSizeDp = fabSizeDp;
            s.fabSide = fabSide;
            s.headerCompact = headerCompact;
            s.statusLine = statusLine;
            s.direction = direction;
            s.kanbanMode = kanbanMode;
            s.accent = accent;
            return s;
        }
    }

    public static Settings defaults() {
        return new Settings();
    }

    /**
     * إعدادات «إصلاح العرض» المحافظة: خط أصغر قليلاً، كثافة مدمجة، هوامش نظام كاملة مع هامش سفلي
     * إضافي، ترويسة مضغوطة، كانبان عمودي (لا قصّ أفقي أبداً) — بضغطة واحدة عند أي خطأ عرض.
     */
    public static Settings fixDisplay() {
        Settings s = new Settings();
        s.fontScale = 0.92f;
        s.density = DENSITY_COMPACT;
        s.cornerDp = 14;
        s.spacingPct = 90;
        s.navLabels = true;
        s.navSize = NAV_NORMAL;
        s.extraBottomDp = 8;
        s.extraTopDp = 4;
        s.fabVisible = true;
        s.fabSizeDp = 48;
        s.headerCompact = true;
        s.statusLine = true;
        s.kanbanMode = KANBAN_VERTICAL;
        return s;
    }

    /** تقييد كل قيمة لمدى آمن حتى لا يكسر إعدادٌ الواجهة أبداً. */
    public static Settings clamp(Settings in) {
        Settings s = in == null ? new Settings() : in.copy();
        s.fontScale = clampFloat(s.fontScale, 0.8f, 1.3f, 1.0f);
        s.density = clampInt(s.density, 0, 2, DENSITY_MEDIUM);
        s.cornerDp = clampInt(s.cornerDp, 0, 28, 16);
        s.spacingPct = clampInt(s.spacingPct, 70, 140, 100);
        s.navSize = clampInt(s.navSize, 0, 2, NAV_NORMAL);
        s.extraBottomDp = clampInt(s.extraBottomDp, 0, 64, 0);
        s.extraTopDp = clampInt(s.extraTopDp, 0, 48, 0);
        s.fabSizeDp = clampInt(s.fabSizeDp, 40, 72, 52);
        s.fabSide = clampInt(s.fabSide, 0, 1, FAB_END);
        s.direction = clampInt(s.direction, 0, 2, DIR_AUTO);
        s.kanbanMode = clampInt(s.kanbanMode, 0, 1, KANBAN_HORIZONTAL);
        s.accent = clampInt(s.accent, 0, 7, 0);
        return s;
    }

    public static int clampInt(int v, int min, int max, int fallback) {
        if (v < min || v > max) {
            // قيمة خارج المدى كلياً (فساد/ترحيل) تعود للافتراضي،
            // وقيمة قريبة تُقيّد للحد.
            if (v < min - 1000 || v > max + 1000) return fallback;
            return Math.max(min, Math.min(max, v));
        }
        return v;
    }

    public static float clampFloat(float v, float min, float max, float fallback) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return fallback;
        return Math.max(min, Math.min(max, v));
    }

    /** مضاعف حشوة البطاقات والصفوف حسب الكثافة والتباعد. */
    public static float densityFactor(int density, int spacingPct) {
        float base;
        switch (clampInt(density, 0, 2, DENSITY_MEDIUM)) {
            case DENSITY_COMPACT:
                base = 0.78f;
                break;
            case DENSITY_COMFY:
                base = 1.25f;
                break;
            default:
                base = 1.0f;
        }
        return base * clampInt(spacingPct, 70, 140, 100) / 100f;
    }

    /** حشوة فعلية بالـ dp لقيمة أساسية بعد الكثافة، بحد أدنى 2dp. */
    public static int scaledPadding(int baseDp, int density, int spacingPct) {
        return Math.max(2, Math.round(baseDp * densityFactor(density, spacingPct)));
    }

    /** نصف قطر زاوية فعلي: إعداد المستخدم يتناسب مع الأساس التصميمي. */
    public static int scaledCorner(int baseRadiusDp, int cornerDp) {
        int corner = clampInt(cornerDp, 0, 28, 16);
        if (baseRadiusDp >= 999) return 999; // دائري كامل يبقى دائرياً
        return Math.round(baseRadiusDp * corner / 16f);
    }

    /** ارتفاع هدف لمس تبويب القائمة السفلية حسب الحجم (لا يقل عن 44). */
    public static int navTabHeightDp(int navSize) {
        switch (clampInt(navSize, 0, 2, NAV_NORMAL)) {
            case NAV_COMPACT:
                return 44;
            case NAV_LARGE:
                return 60;
            default:
                return 52;
        }
    }

    public static float navTextSp(int navSize) {
        switch (clampInt(navSize, 0, 2, NAV_NORMAL)) {
            case NAV_COMPACT:
                return 12f;
            case NAV_LARGE:
                return 15f;
            default:
                return 13.5f;
        }
    }

    /**
     * حشوة علوية نهائية: حشوة شريط الحالة/النوتش من النظام (محدودة بسقف معقول حتى لا تبلع الشاشة) +
     * الهامش اليدوي الإضافي. القيم بالبكسل، والسقف بالبكسل أيضاً.
     */
    public static int topInsetPx(int systemTopPx, int capPx, int extraTopDp, float densityPxPerDp) {
        int system = Math.max(0, Math.min(systemTopPx, Math.max(0, capPx)));
        int extra = Math.round(clampInt(extraTopDp, 0, 48, 0) * Math.max(0f, densityPxPerDp));
        return system + extra;
    }

    /**
     * حشوة سفلية نهائية: شريط تنقل النظام (أزرار أو إيماءات) بسقف يستوعب أزرار سامسونج، + الهامش
     * اليدوي. عند فتح لوحة المفاتيح تُمرَّر حشوتها بدلاً من شريط التنقل من المستدعي.
     */
    public static int bottomInsetPx(
            int systemBottomPx, int capPx, int extraBottomDp, float densityPxPerDp) {
        int system = Math.max(0, Math.min(systemBottomPx, Math.max(0, capPx)));
        int extra = Math.round(clampInt(extraBottomDp, 0, 64, 0) * Math.max(0f, densityPxPerDp));
        return system + extra;
    }

    /**
     * عرض عمود كانبان أفقي بالـ dp: نحو 78% من عرض الشاشة حتى يظهر طرف العمود التالي كإشارة تمرير،
     * بحد أقصى 280 وأدنى 200، ولا يتجاوز الشاشة ناقص حشواتها أبداً.
     */
    public static int kanbanColumnWidthDp(int screenWidthDp, int screenPaddingDp) {
        int available = Math.max(160, screenWidthDp - Math.max(0, screenPaddingDp));
        int target = Math.round(screenWidthDp * 0.78f);
        int width = Math.max(200, Math.min(280, target));
        return Math.min(width, available);
    }

    /** هل الاتجاه الفعلي RTL؟ حسب الإعداد واللغة. */
    public static boolean isRtl(int direction, boolean english) {
        return isRtl(direction, english ? "en" : "ar");
    }

    /**
     * هل الاتجاه الفعلي RTL؟ (6.4-beta) الفرض اليدوي يغلب دائماً، وتلقائياً RTL للعربية والأردية
     * وLTR لبقية اللغات، وللغة مضافة (custom:rtl:id) ما اختاره المستخدم عند استيرادها. منطق نقي بلا
     * Android حتى يُختبر على JVM؛ يقبل صيغاً مثل ur-PK وقيمة فارغة تعني العربية الافتراضية.
     */
    public static boolean isRtl(int direction, String lang) {
        switch (clampInt(direction, 0, 2, DIR_AUTO)) {
            case DIR_RTL:
                return true;
            case DIR_LTR:
                return false;
            default:
                if (lang == null) return true;
                if (LanguagePackLogic.isCustomMode(lang)) {
                    return LanguagePackLogic.modeRtl(lang);
                }
                String v = lang.trim().toLowerCase(java.util.Locale.ROOT);
                int dash = v.indexOf('-');
                if (dash >= 0) v = v.substring(0, dash);
                int under = v.indexOf('_');
                if (under >= 0) v = v.substring(0, under);
                return v.isEmpty() || "ar".equals(v) || "ur".equals(v);
        }
    }

    /** خلوص سفلي لقائمة المهام حتى لا يحجب الزر العائم آخر بطاقة. */
    public static int listBottomClearanceDp(boolean fabVisible, int fabSizeDp) {
        if (!fabVisible) return 24;
        return clampInt(fabSizeDp, 40, 72, 52) + 40;
    }

    /** هامش الزر العائم من أسفل منطقة المحتوى (فوق القائمة السفلية). */
    public static int fabBottomMarginDp(int navSize) {
        return navTabHeightDp(navSize) + 24;
    }

    // ---------- طبقة الحواف الموحّدة (إصلاح ما بعد 6.4-beta) ----------
    // السبب الجذري الموثّق: (1) الحوارات كانت تُبنى بثيم نشاط غير عائم
    // (Theme.Material.NoActionBar) فأصبحت كاملة الشاشة بلا أي معالجة
    // حواف، فوقع عنوانها تحت شريط الحالة وأزرارها تحت أزرار نظام
    // سامسونج؛ (2) حشوة الشاشات كانت تُسقّف (64/80dp) وتتجاهل IME
    // خارج المساعد، ولا تُعاد عند التدوير/العودة؛ (3) صفوف ثابتة
    // (ترويسة بخمس أيقونات 48dp + شارة، رقائق، ارتفاعات dp ثابتة)
    // سحقت العنوان والنصوص عند خط كبير. الحساب النقي أدناه لا يسقّف
    // حشوة نظام حقيقية أبداً: ما يبلّغه النظام يُحترم كاملاً.

    /** حواف نهائية بالبكسل تُضاف فوق حشوة الجذر الأصلية. */
    public static final class Insets {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;
        public final boolean imeVisible;

        Insets(int left, int top, int right, int bottom, boolean imeVisible) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.imeVisible = imeVisible;
        }
    }

    /**
     * حساب موحّد: العلوي = الأكبر من شريط الحالة وقصّة الشاشة، السفلي = الأكبر من شريط التنقل ولوحة
     * المفاتيح، الجانبان = الأكبر من شريطي النظام والقصّة (مهم أفقياً مع نوتش جانبي)، ثم الهوامش
     * اليدوية من إعدادات المظهر. قيم سالبة/شاذة تُصفَّر، ولا سقف يقتطع شريطاً حقيقياً مهما كبر
     * (أزرار سامسونج، شريط حالة مزدوج، لوحة مفاتيح طويلة). imeThresholdPx يميّز لوحة مفتوحة فعلاً
     * من شريط إيماءات صغير.
     */
    public static Insets unifiedInsets(
            int statusTopPx,
            int navBottomPx,
            int barsLeftPx,
            int barsRightPx,
            int cutoutLeftPx,
            int cutoutTopPx,
            int cutoutRightPx,
            int cutoutBottomPx,
            int imeBottomPx,
            int imeThresholdPx,
            int extraTopDp,
            int extraBottomDp,
            float densityPxPerDp) {
        float density = Math.max(0f, densityPxPerDp);
        int top =
                Math.max(nonNeg(statusTopPx), nonNeg(cutoutTopPx))
                        + Math.round(clampInt(extraTopDp, 0, 48, 0) * density);
        boolean imeVisible = imeBottomPx > Math.max(0, imeThresholdPx);
        int bottomBase =
                Math.max(
                        nonNeg(navBottomPx), Math.max(nonNeg(cutoutBottomPx), nonNeg(imeBottomPx)));
        int bottom = bottomBase + Math.round(clampInt(extraBottomDp, 0, 64, 0) * density);
        int left = Math.max(nonNeg(barsLeftPx), nonNeg(cutoutLeftPx));
        int right = Math.max(nonNeg(barsRightPx), nonNeg(cutoutRightPx));
        return new Insets(left, top, right, bottom, imeVisible);
    }

    private static int nonNeg(int v) {
        return Math.max(0, v);
    }

    /**
     * هل تحتاج ترويسة مهامي صفّين؟ العنوان له حد أدنى محفوظ لا يُسحق أبداً: إن لم يتسع العرض
     * للعنوان + الشارة + الأيقونات (48dp + هامش لكل أيقونة) بهامشي الشاشة، تنتقل الأيقونات لصف ثانٍ
     * قابل للتمرير بدل قصّ العنوان إلى «م...». fontScale الفعّال (نظام × تطبيق) يكبّر حاجة العنوان
     * والشارة.
     */
    public static boolean headerNeedsTwoRows(int widthDp, int iconCount, float fontScale) {
        float scale = clampFloat(fontScale, 0.8f, 2.0f, 1.0f);
        int titleMin = Math.round(92 * scale);
        int badge = Math.round(64 * scale);
        int icons = Math.max(0, iconCount) * 52;
        int needed = 24 + titleMin + 8 + badge + icons;
        return widthDp < needed;
    }

    /**
     * قطر حلقة التركيز بالـ dp: لا يتجاوز عرض الشاشة بهامشيها ولا ثلث ارتفاعها تقريباً (أفقياً/خط
     * كبير)، بحد أدنى مقروء.
     */
    public static int focusRingDp(int widthDp, int heightDp) {
        int byWidth = Math.max(120, widthDp - 64);
        int byHeight = Math.max(120, Math.round(heightDp * 0.34f));
        return Math.max(120, Math.min(196, Math.min(byWidth, byHeight)));
    }

    /**
     * خلوص سفلي لمحتوى قابل للتمرير فوق قائمة سفلية وزر عائم، داخل منطقة آمنة أصلاً (الحواف مطبقة
     * على الجذر): ارتفاع القائمة + الزر إن وجد + هامش تنفّس، حتى تظهر آخر فقرة كاملة قبل التبويب
     * ولا تُقطع.
     */
    public static int scrollBottomClearanceDp(boolean fabVisible, int fabSizeDp, int navSize) {
        int base = navTabHeightDp(navSize) + 24;
        if (!fabVisible) return base;
        return base + clampInt(fabSizeDp, 40, 72, 52) + 16;
    }

    /** عرض أدنى لرقاقة/زر اقتراح حتى لا يُقصّ نصه عند خط كبير. */
    public static int chipMinWidthDp(String label, float fontScale) {
        int chars = label == null ? 0 : label.trim().length();
        float scale = clampFloat(fontScale, 0.8f, 2.0f, 1.0f);
        int estimate = Math.round((28 + chars * 8) * scale);
        // أطول كلمة مفردة (Statistiques/İstatistikler) يجب أن
        // تتسع كاملة داخل الرقاقة حتى لا تنقسم نصفين على سطرين.
        int word = longestWordWidthDp(label, 13f, scale);
        return Math.max(64, Math.min(280, Math.max(estimate, word)));
    }

    // ---------- تباعد تلقائي ومنع انقسام الكلمات وعزل الاتجاه ----------
    // أسباب 0.6.13: (1) مضاعفات تباعد محلية متناثرة (1.1 تبويب،
    // 1.15 أزرار، 1.18 خانات، 1.22 نص، 1.25/1.3 مواضع) فوق خط
    // Noto Kufi الذي ارتفاع سطره الطبيعي أصلاً 1.897em
    // (ascent 1.282 + descent 0.615) فبدا التباعد غير متناسق
    // بين الشاشات واللغات؛ (2) كلمة مفردة طويلة (فرنسية/تركية)
    // في عرض مقيّد (تبويب سفلي موزون، زر نصف عرض) لا تجد
    // مسافة للالتفاف فيكسرها محرك الأسطر نصفين أعلى/أسفل؛
    // (3) حشوات عمودية ثابتة بالـ dp لا تكبر مع الخط فتُقصّ
    // العلامات فوق/تحت الحروف عند خط كبير؛ (4) وحدات dp و%
    // ملتصقة بالنص العربي/الرقم بلا عزل bidi فتقفز جهتها أو
    // تنفصل عن رقمها عند التفاف السطر. القواعد أدناه نقية
    // وتُطبَّق من طبقة العرض المشتركة (BaseActivity).

    // أدوار النص لتباعد السطر
    public static final int TEXT_BODY = 0;
    public static final int TEXT_LABEL = 1;
    public static final int TEXT_TITLE = 2;

    /** هل لغة عربية/أردية (علامات فوق/تحت تحتاج قيادة أوسع)؟ */
    public static boolean isArabicScriptLang(String lang) {
        if (lang == null) return true;
        String v = lang.trim().toLowerCase(java.util.Locale.ROOT);
        int dash = v.indexOf('-');
        if (dash >= 0) v = v.substring(0, dash);
        int under = v.indexOf('_');
        if (under >= 0) v = v.substring(0, under);
        return v.isEmpty() || "ar".equals(v) || "ur".equals(v);
    }

    /**
     * مضاعف تباعد سطر موحّد بحسب اللغة والدور وحجم الخط الفعّال (نظام × تطبيق). الأساس: عربي/أردي
     * أوسع قليلاً لعلاماته، ولاتيني (fr/es/tr/en) أضيق لأن ارتفاع Kufi الطبيعي يكفي حروفه المُعجمة؛
     * وكلما كبر الخط زادت القيادة قليلاً حتى لا تتلامس علامات سطرين متجاورين. القيم قريبة من
     * القديمة (1.22 نص/1.15 زر/1.1 تبويب) لكنها الآن قاعدة واحدة.
     */
    public static float lineSpacingMultiplier(String lang, int role, float effectiveFontScale) {
        boolean arabic = isArabicScriptLang(lang);
        float base;
        switch (role) {
            case TEXT_LABEL:
                base = arabic ? 1.10f : 1.05f;
                break;
            case TEXT_TITLE:
                base = arabic ? 1.14f : 1.08f;
                break;
            default:
                base = arabic ? 1.20f : 1.14f;
        }
        float scale = clampFloat(effectiveFontScale, 0.8f, 2.0f, 1.0f);
        float adjusted = base + (scale - 1f) * 0.06f;
        return clampFloat(adjusted, 1.0f, 1.32f, base);
    }

    /**
     * حشوة عمودية دنيا لنص مغلّف (زر/رقاقة/شارة/تبويب) تكبر مع حجم الخط الفعّال بدل dp ثابت يقصّ
     * العلامات عند خط كبير. baseDp حشوة التصميم الأصلية لا تُنقص أبداً.
     */
    public static int labelPadVDp(
            int baseDp, float textSizeSp, float effectiveFontScale, String lang) {
        float scale = clampFloat(effectiveFontScale, 0.8f, 2.0f, 1.0f);
        float factor = isArabicScriptLang(lang) ? 0.34f : 0.28f;
        int needed = Math.round(Math.max(0f, textSizeSp) * scale * factor);
        return Math.max(Math.max(0, baseDp), Math.max(2, Math.min(20, needed)));
    }

    /** هامش رأسي يتناسب مع الخط بلا تضخيم عند خط ضخم. */
    public static int scaledMarginDp(int baseDp, float effectiveFontScale) {
        float scale = clampFloat(effectiveFontScale, 1.0f, 1.4f, 1.0f);
        return Math.round(Math.max(0, baseDp) * scale);
    }

    /**
     * طول أطول كلمة مفردة في التسمية (نقاط ترميز)، متجاهلاً علامات bidi والترقيم الطرفي. أساس منع
     * انقسام الكلمة: العرض الأدنى أو تصغير الخط التلقائي يجب أن يستوعبها.
     */
    public static int longestWordLength(String label) {
        if (label == null) return 0;
        int best = 0;
        int current = 0;
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)
                    || cp == 0x00A0
                    || cp == 0x2066
                    || cp == 0x2067
                    || cp == 0x2068
                    || cp == 0x2069
                    || cp == 0x200E
                    || cp == 0x200F) {
                best = Math.max(best, current);
                current = 0;
            } else if (Character.isLetterOrDigit(cp) || cp == 0x0640) { // تطويل عربي داخل الكلمة
                current++;
            }
            // ترقيم داخل الكلمة (شرطة/فاصلة) لا يزيد الطول ولا يقطعه
        }
        return Math.max(best, current);
    }

    /**
     * عرض تقديري بالـ dp لأطول كلمة عند حجم خط معيّن، شاملاً حشوة جانبية 24dp. معامل الحرف: عربي
     * Kufi أعرض من لاتيني. تقدير محافظ (يُقرَّب لأعلى) لأنه حد أدنى لا مقاس نهائي.
     */
    public static int longestWordWidthDp(String label, float textSizeSp, float effectiveFontScale) {
        int chars = longestWordLength(label);
        if (chars == 0) return 0;
        float scale = clampFloat(effectiveFontScale, 0.8f, 2.0f, 1.0f);
        boolean arabic = false;
        if (label != null) {
            for (int i = 0; i < label.length(); i++) {
                char ch = label.charAt(i);
                if (ch >= 0x0600 && ch <= 0x06FF) {
                    arabic = true;
                    break;
                }
            }
        }
        float perChar = arabic ? 0.60f : 0.56f;
        int text = (int) Math.ceil(chars * Math.max(0f, textSizeSp) * scale * perChar);
        return text + 24;
    }

    /**
     * أصغر حجم خط يسمح به التصغير التلقائي لتسمية مقيّدة العرض (تبويب/رقاقة/زر حوار): يكفي لاستيعاب
     * كلمة طويلة مفردة في عرض ضيق دون أن يصير النص غير مقروء. لا يتجاوز الحجم الأصلي أبداً.
     */
    public static float autoSizeMinSp(float baseSp) {
        float base = Math.max(0f, baseSp);
        return Math.min(base, Math.max(10f, base * 0.72f));
    }

    // ---------- عزل اتجاه الأرقام والوحدات (bidi) ----------
    // LRI/FSI…PDI يعزلان المقطع فلا تقفز وحدة dp أو % لجهة
    // أخرى داخل جملة عربية، وNBSP بين الرقم ووحدته يمنع
    // انفصالهما عند التفاف السطر.

    public static final char LRI = '\u2066';
    public static final char FSI = '\u2068';
    public static final char PDI = '\u2069';
    public static final char NBSP = '\u00A0';

    /** عزل مقطع لاتيني الاتجاه (رقم+وحدة، معرّف، رابط). */
    public static String isolateLtr(String value) {
        if (value == null || value.isEmpty()) return value == null ? "" : value;
        if (value.charAt(0) == LRI || value.charAt(0) == FSI) return value;
        return LRI + value + PDI;
    }

    /** عزل مقطع باتجاه أول حرف قوي فيه (نص مستخدم/عنوان مهمة). */
    public static String isolateAuto(String value) {
        if (value == null || value.isEmpty()) return value == null ? "" : value;
        if (value.charAt(0) == LRI || value.charAt(0) == FSI) return value;
        return FSI + value + PDI;
    }

    /**
     * رقم+وحدة قالباً آمناً واحداً: «16 dp» و«85%» معزولان LTR وبلا انفصال سطري، و«85٪» معزولة
     * باتجاهها العربي.
     */
    public static String numberUnit(String value, String unit) {
        String v = value == null ? "" : value.trim();
        String u = unit == null ? "" : unit.trim();
        if (u.isEmpty()) return isolateLtr(v);
        if ("٪".equals(u)) return FSI + v + u + PDI;
        if ("%".equals(u)) return LRI + v + u + PDI;
        return LRI + v + NBSP + u + PDI;
    }

    private static boolean isDigitCp(int cp) {
        return (cp >= '0' && cp <= '9')
                || (cp >= 0x0660 && cp <= 0x0669)
                || (cp >= 0x06F0 && cp <= 0x06F9);
    }

    private static boolean isUnitBoundary(String s, int index) {
        if (index >= s.length()) return true;
        int cp = s.codePointAt(index);
        return !Character.isLetterOrDigit(cp) && cp != '_';
    }

    /**
     * حماية كل «رقم+وحدة» في نص معروض: dp/sp/px/%/٪ تلتصق برقمها بـ NBSP وتُعزل bidi، فيبقى «16 dp»
     * و«85%» كتلة واحدة صحيحة الجهة داخل عربي أو لاتيني. لا يمسّ: معرّفات ملتصقة بحروف (abc16dp)،
     * ولا % في قالب %s (لا رقم قبلها)، ولا وحدة جزءاً من كلمة أطول (dpi)، ولا مقطعاً معزولاً أصلاً.
     * آمن التكرار (idempotent).
     */
    public static String protectUnits(String text) {
        if (text == null || text.isEmpty()) return text == null ? "" : text;
        StringBuilder out = new StringBuilder(text.length() + 8);
        int i = 0;
        int n = text.length();
        while (i < n) {
            int cp = text.codePointAt(i);
            // بداية رقم: لا يسبقه حرف/رقم/شرطة سفلية (معرّف)
            // ولا علامة عزل (محمي أصلاً).
            boolean prevOk =
                    i == 0
                            || (!Character.isLetterOrDigit(text.codePointBefore(i))
                                    && text.charAt(i - 1) != '_'
                                    && text.charAt(i - 1) != LRI
                                    && text.charAt(i - 1) != FSI);
            if (!isDigitCp(cp) || !prevOk) {
                out.appendCodePoint(cp);
                i += Character.charCount(cp);
                continue;
            }
            int numStart = i;
            while (i < n) {
                int c = text.codePointAt(i);
                if (isDigitCp(c)) {
                    i += Character.charCount(c);
                } else if ((c == '.' || c == ',' || c == 0x066B || c == 0x066C)
                        && i + 1 < n
                        && isDigitCp(text.codePointAt(i + 1))) {
                    i++;
                } else {
                    break;
                }
            }
            String number = text.substring(numStart, i);
            int probe = i;
            if (probe < n && (text.charAt(probe) == ' ' || text.charAt(probe) == NBSP)) {
                probe++;
            }
            String unit = null;
            int unitEnd = probe;
            if (probe < n && (text.charAt(probe) == '%' || text.charAt(probe) == '٪')) {
                // % متبوعة برقم ترميز URL/قالب، لا نسبة
                if (probe + 1 >= n || !isDigitCp(text.codePointAt(probe + 1))) {
                    unit = text.substring(probe, probe + 1);
                    unitEnd = probe + 1;
                }
            } else if (probe + 1 < n) {
                String two = text.substring(probe, probe + 2);
                if (("dp".equals(two) || "sp".equals(two) || "px".equals(two))
                        && isUnitBoundary(text, probe + 2)) {
                    unit = two;
                    unitEnd = probe + 2;
                }
            }
            if (unit == null) {
                out.append(number);
                continue;
            }
            out.append(numberUnit(number, unit));
            i = unitEnd;
        }
        return out.toString();
    }
}
