package io.github.asaso.mahami;

/**
 * ميزانية إطار المعاينة الثابت لصفحات الإعدادات الفرعية (0.6.26): منطق نقي بلا Android يعمّم درس
 * عارض تخصيص الساعة الثابت (0.6.19، ClockCustomizeLayoutLogic) على صفحات الإعدادات التي تحتاج
 * معاينة حية مثبّتة أعلىها: المظهر/الخط/الثيم/الانتقالات، الأصوات والتنبيهات، الودجت. (صفحة تخصيص
 * الساعة تبقى على إطارها القائم ClockCustomizeLayoutLogic.fixedPreviewFrameDp كما هو؛ لا حاجة
 * لتعديله: هذا الملف يعيد استعمال حدّ خياراته الأدنى وسقف عرضه وهامشي صفحته حرفياً حتى يتوحّد
 * السلوك بين الصفحات كلها.)
 *
 * <p>القاعدة: حجم الإطار دالة في نوع المعاينة وأبعاد النافذة ومقياس الخط فقط. لا محتوى ولا خيار
 * مختار (ثيم/لون/ كثافة/نمط انتقال/نغمة/اهتزاز/خيارات ودجت) ولا لوحة مفاتيح تدخل الحساب أصلاً، فلا
 * إعادة قياس ولا قفز تمرير عند أي تغيير داخل الاتجاه الواحد؛ المحتوى يتكيّف داخل الإطار نفسه
 * (SettingsPreviewUi: أسطر محجوزة وتصغير تلقائي محدود ومرونة داخلية). التدوير/تغيّر حجم النافذة
 * وحده يعيد الحساب بأبعاد الاتجاه الجديد (تكيّف متناسب موثّق)، والعودة للاتجاه السابق تعيد الإطار
 * نفسه.
 *
 * <p>درس 0.6.11 محفوظ: الميزانية مجمّعة قبل أول تخطيط — ترويسة الصفحة وحواف النظام محجوزة تقديرياً
 * بمحافظة (reservedDp)، ولمنطقة الخيارات القابلة للتمرير تحت الإطار حدّ أدنى محفوظ هو نفسه حدّ صفحة
 * الساعة (ClockCustomizeLayoutLogic.minOptionsDp: ‏38٪ من النافذة محصوراً بين 160 و340dp). المعاينة
 * هي العنصر المرن الوحيد: تنكمش من ارتفاعها المرغوب نحو حدّها الأدنى المقروء قبل أن تنسحق الخيارات،
 * ولا تنزل عنه إلا في نافذة قصيرة جداً (أفقي/مقسومة، تحت SHORT_WINDOW_DP) حيث تنزل حتى أرضية مطلقة
 * ABS_MIN_DP ويعرض المحتوى بصيغة مدمجة، فتبقى الخيارات ظاهرة بقدر ما تسمح النافذة أصلاً بدل معاينة
 * تلتهمها. فتح لوحة المفاتيح يضغط منطقة الخيارات الممرّرة وحدها ولا يحرّك الإطار.
 *
 * <p>كل القيم بالـ dp. الدوال حتمية ومحصورة فلا تعيد صفراً أو قيمة سالبة مهما شذّت المدخلات،
 * وتُختبر على JVM (tests/V0626FixedPreviewTest.java).
 */
public final class SettingsPreviewLogic {
    private SettingsPreviewLogic() {}

    // ---------- أنواع المعاينة ----------
    /** مظهر/خط/ثيم: بطاقة مهمة وشريط سفلي مصغّر. */
    public static final int TYPE_APPEARANCE = 0;

    /** انتقالات الشاشات: لوحة تتحرك بالنمط والسرعة. */
    public static final int TYPE_TRANSITION = 1;

    /** أصوات وتنبيهات: إشعار تذكير مصغّر مع زر معاينة. */
    public static final int TYPE_SOUND = 2;

    /** ودجت الشاشة الرئيسية مصغّراً. */
    public static final int TYPE_WIDGET = 3;

    public static final int TYPE_COUNT = 4;

    /** أقصى عرض للإطار: نفسه سقف إطار الساعة الثابت. */
    public static final int FRAME_MAX_WIDTH_DP = ClockCustomizeLayoutLogic.FRAME_MAX_WIDTH_DP;

    /** هامشا صفحة الإعدادات الجانبيان خارج الإطار (16+16). */
    public static final int FRAME_SIDE_MARGINS_DP = ClockCustomizeLayoutLogic.FRAME_SIDE_MARGINS_DP;

    /** حدّ أدنى مطلق لمنطقة الخيارات (نفسه حدّ صفحة الساعة). */
    public static final int OPTIONS_MIN_DP = ClockCustomizeLayoutLogic.OPTIONS_MIN_DP;

    /** أرضية إطار مطلقة في نافذة قصيرة جداً لا يُنزل عنها. */
    public static final int ABS_MIN_DP = 72;

    /**
     * تحت هذا الارتفاع (أفقي/نافذة مقسومة) يجوز نزول الإطار تحت حدّ نوعه الأدنى حتى ABS_MIN_DP
     * حمايةً لمنطقة الخيارات؛ فوقه الحدّ الأدنى للنوع مضمون.
     */
    public static final int SHORT_WINDOW_DP = 520;

    // ارتفاع مرغوب عند مقياس خط 1 لكل نوع: يسع محتواه
    // كاملاً بلا قصّ (بطاقة+شريط، لوحة انتقال، إشعار+زر،
    // ودجت بصفّي مهمة وأزراره) ولا يكبر على النوافذ
    // الطويلة/اللوحية فلا يلتهم الخيارات.
    private static final int[] DESIRED_DP = {172, 116, 184, 176};
    // حدّ أدنى مقروء لكل نوع في نافذة عادية: المحتوى
    // ينضغط داخلياً (حشوة/أسطر) ولا يُقصّ عند هذا الحدّ.
    private static final int[] MIN_DP = {124, 88, 128, 128};
    // نمو الارتفاع المرغوب مع مقياس الخط لكل نوع (dp لكل
    // وحدة خط فوق 1، بسقف خط 1.8): خط أكبر يحتاج إطاراً
    // أطول قليلاً، لكن النمو محدود فلا يبتلع الخيارات،
    // وبقية الفرق يمتصّه التصغير التلقائي للنص داخلياً.
    private static final int[] FONT_GROWTH_DP = {30, 16, 22, 30};

    /** حصر نوع معاينة؛ قيمة فاسدة تعود للمظهر لا لانهيار. */
    public static int clampType(int type) {
        return type < 0 || type >= TYPE_COUNT ? TYPE_APPEARANCE : type;
    }

    /**
     * تقدير محافظ لما حول الإطار والخيارات بالـ dp: ترويسة صفحة فرعية (رجوع+عنوان، تكبر مع الخط
     * بسقف) وفاصل وهوامش وحواف نظام علوية وسفلية. أكبر من الفعلي عادةً حتى يبقى حدّ الخيارات الأدنى
     * مضموناً حتى قبل وصول حواف النظام الفعلية؛ وإن كانت الترويسة الفعلية أصغر ذهب الفرق للخيارات
     * لا للإطار.
     */
    public static int reservedDp(float fontScale) {
        float font = clampFont(fontScale);
        int header = Math.round(76f * Math.min(font, 1.7f));
        int dividerAndMargins = 18;
        int systemInsets = 96;
        return header + dividerAndMargins + systemInsets;
    }

    /**
     * الحدّ الأدنى المستهدف لارتفاع منطقة الخيارات تحت الإطار: نفسه حساب صفحة تخصيص الساعة حرفياً
     * (38٪ من النافذة محصوراً بين 160 و340dp).
     */
    public static int minOptionsDp(int windowHeightDp) {
        return ClockCustomizeLayoutLogic.minOptionsDp(windowHeightDp);
    }

    /** ارتفاع الإطار المرغوب لنوع عند مقياس خط معيّن. */
    public static int desiredHeightDp(int type, float fontScale) {
        int t = clampType(type);
        float font = clampFont(fontScale);
        float over = Math.max(0f, Math.min(font, 1.8f) - 1f);
        return DESIRED_DP[t] + Math.round(FONT_GROWTH_DP[t] * over);
    }

    /** حدّ الإطار الأدنى المقروء لنوع في نافذة عادية. */
    public static int minHeightDp(int type) {
        return MIN_DP[clampType(type)];
    }

    /**
     * عرض الإطار الثابت بالـ dp: عرض النافذة ناقص هامشي الصفحة بسقف FRAME_MAX_WIDTH_DP، كإطار
     * الساعة تماماً. لا يتأثر بنوع المعاينة ولا بمحتواها ولا بخطها.
     */
    public static int frameWidthDp(int windowWidthDp) {
        return clampInt(Math.max(0, windowWidthDp) - FRAME_SIDE_MARGINS_DP, 96, FRAME_MAX_WIDTH_DP);
    }

    /**
     * ارتفاع الإطار الثابت بالـ dp: المرغوب لنوعه وخطه، منكمشاً بقدر ما يلزم فقط لبقاء حدّ الخيارات
     * الأدنى بعد الحجز المحافظ، وبأرضية حدّ النوع الأدنى في نافذة عادية وABS_MIN_DP في نافذة قصيرة
     * جداً. لا مدخل محتوى/خيار/لوحة مفاتيح هنا أصلاً.
     */
    public static int frameHeightDp(int type, int windowHeightDp, float fontScale) {
        int window = Math.max(0, windowHeightDp);
        int desired = desiredHeightDp(type, fontScale);
        int byOptions = window - reservedDp(fontScale) - minOptionsDp(window);
        int floor = window >= SHORT_WINDOW_DP ? minHeightDp(type) : ABS_MIN_DP;
        int height = Math.min(desired, byOptions);
        return Math.max(floor, Math.min(desired, height));
    }

    /**
     * إطار المعاينة الثابت {عرض، ارتفاع} بالـ dp لنوع معاينة: دالة في أبعاد النافذة ومقياس الخط
     * فقط. يُحسب مرة عند بناء الصفحة ويُخزَّن مع أبعاد نافذته؛ لا يُعاد حسابه إلا عند تغيّر أبعاد
     * النافذة فعلاً (تدوير/حجم نافذة)، أبداً عند تغيير خيار أو فتح لوحة مفاتيح أو تمرير الخيارات.
     */
    public static int[] frameDp(int type, int windowWidthDp, int windowHeightDp, float fontScale) {
        return new int[] {
            frameWidthDp(windowWidthDp), frameHeightDp(type, windowHeightDp, fontScale)
        };
    }

    /**
     * ارتفاع منطقة الخيارات المتوقّع بالـ dp بالميزانية المحافظة: النافذة ناقص المحجوز والإطار. في
     * نافذة عادية لا ينزل عن minOptionsDp؛ وفي قصيرة جداً قد ينزل عنه بقدر ضيق النافذة نفسها
     * (الإطار عند أرضيته المطلقة حينها) لكنه يبقى موجباً بهامش في كل نافذة واقعية، والفعلي أكبر
     * عادةً لأن المحجوز تقدير محافظ.
     */
    public static int optionsViewportDp(int type, int windowHeightDp, float fontScale) {
        int window = Math.max(0, windowHeightDp);
        return window - reservedDp(fontScale) - frameHeightDp(type, window, fontScale);
    }

    /**
     * هل الإطار مضغوط تحت حدّ نوعه الأدنى (نافذة قصيرة)؟ عندها يعرض SettingsPreviewUi محتواه بصيغة
     * مدمجة (حشوة وأسطر أقل) بدل قصّ أي عنصر. قرار من حجم الإطار وحده عند البناء/التدوير، لا من أي
     * خيار.
     */
    public static boolean isCompactFrame(int type, int frameHeightDp) {
        return frameHeightDp < minHeightDp(type);
    }

    private static float clampFont(float fontScale) {
        if (Float.isNaN(fontScale) || Float.isInfinite(fontScale)) {
            return 1f;
        }
        return Math.max(0.8f, Math.min(2.0f, fontScale));
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
