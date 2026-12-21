package io.github.asaso.mahami;

/**
 * ميزانية تخطيط صفحة «تخصيص الساعة يدوياً» (6.11-beta): منطق نقي بلا Android يضمن أن منطقة الخيارات
 * القابلة للتمرير لا تنسحق إلى ارتفاع صفر مهما كبرت الترويسة أو الخط أو حواف النظام أو صغرت
 * النافذة.
 *
 * <p>خلفية الإصلاح: في 6.10-beta كان سقف ارتفاع المعاينة المثبّتة نسبة من ارتفاع الشاشة الكلي وحده
 * (34٪ من displayMetrics)، بينما الترويسة وصفّ رقائق المرحلة وحواف النظام فوقها وتحتها بلا أي
 * ميزانية مجمّعة ولا حدّ أدنى مضمون لمنطقة الخيارات؛ فعلى جهاز المستخدم ظهرت المعاينة والرقائق فقط
 * وتحتَها فراغ بلا أي خيار ظاهر (منطقة التمرير منسحقة/خارج العرض فعلياً). الآن تُحسب الميزانية
 * مجمّعة: المعاينة هي العنصر المرن الوحيد الذي ينكمش أولاً، ولمنطقة الخيارات حدّ أدنى محفوظ من
 * ارتفاع النافذة، وحارس تخطيط في الصفحة يقيس الارتفاعات الفعلية بعد التخطيط ويصغّر المعاينة أكثر إن
 * لزم (انظر ClockCustomizeActivity.ensureOptionsVisible).
 *
 * <p>كل القيم بالـ dp. الدوال حتمية ومحصورة فلا تعيد صفراً أو قيمة سالبة مهما شذّت المدخلات،
 * وتُختبر على JVM بمصفوفة ارتفاعات نوافذ وخطوط وحواف ولوحة مفاتيح.
 *
 * <p>0.6.19 — إطار معاينة ثابت تماماً: حجم إطار المعاينة دالة في أبعاد النافذة ومقياس الخط فقط
 * (fixedPreviewFrameDp)، لا في الشكل ولا المرحلة ولا الألوان ولا الهندسة ولا ظهور لوحة المفاتيح؛
 * الشكل يُرسم ويتكيف داخل الإطار نفسه (ClockDisplayLogic.computeLayout) فلا إعادة قياس ولا انتقال
 * ارتفاع عند أي تبديل. أُلغي تصغير المعاينة عند فتح لوحة المفاتيح وحارس القياس الذي كان يصغّرها بعد
 * التخطيط (كلاهما اضطراب تصميم بطلب المستخدم)؛ بدلاً منهما تُحجز الميزانية كاملة قبل أول تخطيط
 * فتبقى الخيارات ظاهرة دون أي تعديل لاحق. عند التدوير فقط يتكيف الإطار تناسبياً مع أبعاد الاتجاه
 * الجديد، وداخل الاتجاه الواحد لا يتغير أبداً. صفّ مرحلة المعاينة ثلاث رقائق متساوية العرض ظاهرة
 * كاملة دائماً (لا تمرير أفقي ولا قصّ عند الحافة) بارتفاع محجوز ثابت، واسم الشكل ورسائل
 * الخطأ/التباين بأسطر محجوزة ثابتة العدد فلا تزحزح ما تحتها عند تغيّر قيمها.
 */
public final class ClockCustomizeLayoutLogic {
    private ClockCustomizeLayoutLogic() {}

    /** أصغر ارتفاع معاينة مقروء عند ضيق شديد (نافذة مقسومة). */
    public static final int PREVIEW_MIN_DP = 72;

    /** ارتفاع معاينة مريح أدنى في الأحوال العادية. */
    public static final int PREVIEW_FLOOR_DP = 104;

    /** أقصى عرض لإطار المعاينة الثابت على النوافذ العريضة. */
    public static final int FRAME_MAX_WIDTH_DP = 420;

    /** هامشا صفحة التخصيص الجانبيان (16+16) خارج الإطار. */
    public static final int FRAME_SIDE_MARGINS_DP = 32;

    /** عدد رقائق مرحلة المعاينة (تركيز/قصيرة/طويلة). */
    public static final int PHASE_CHIP_COUNT = 3;

    /** فجوة بين رقائق المرحلة المتساوية. */
    public static final int PHASE_CHIP_GAP_DP = 8;

    /** أسطر محجوزة ثابتة لاسم الشكل تحت العنوان. */
    public static final int STYLE_NAME_LINES = 2;

    /** أسطر محجوزة ثابتة لرسالة تباين الألوان. */
    public static final int CONTRAST_NOTE_LINES = 3;

    /** أسطر محجوزة ثابتة لرسالة خطأ HEX. */
    public static final int HEX_ERROR_LINES = 2;

    /** أسطر محجوزة ثابتة لرسالة خطأ اسم القالب. */
    public static final int TEMPLATE_ERROR_LINES = 3;

    /** حدّ أدنى مطلق لمنطقة الخيارات لا يُنزل عنه إلا بنافذة ضيقة جداً. */
    public static final int OPTIONS_MIN_DP = 160;

    /** هدف حارس التخطيط الفعلي: خيارات ظاهرة بهذا الارتفاع على الأقل. */
    public static final int OPTIONS_GUARD_DP = 150;

    /**
     * تقدير ارتفاع ما حول المعاينة والخيارات بالـ dp: ترويسة (رجوع+عنوان+اسم شكل، تكبر مع الخط)
     * وصفّ مرحلة المعاينة وفاصل وهوامش وحواف نظام علوية وسفلية. تقدير محافظ (أكبر من الفعلي عادة)
     * حتى يبقى الحد الأدنى للخيارات مضموناً حتى قبل وصول حواف النظام الفعلية؛ والحارس الفعلي بعد
     * التخطيط يصحّح أي فرق متبقٍّ بالقياس الحقيقي.
     */
    public static int reservedDp(float fontScale) {
        float font = clampFloat(fontScale, 0.8f, 2.0f, 1f);
        int header = Math.round(104f * font);
        // كتلة المرحلة 0.6.19: عنوان سطر + ثلاث رقائق
        // متساوية بارتفاع محجوز (phaseBlockHeightDp).
        int phaseRow = phaseBlockHeightDp(font);
        int dividerAndMargins = 14;
        int systemInsets = 96;
        return header + phaseRow + dividerAndMargins + systemInsets;
    }

    /**
     * الحد الأدنى المستهدف لارتفاع منطقة الخيارات: 38٪ من ارتفاع النافذة محصوراً بين 160 و340dp،
     * فلا تلتهم المعاينة الشاشة على الطويلة ولا تنسحق الخيارات على القصيرة.
     */
    public static int minOptionsDp(int windowHeightDp) {
        int window = Math.max(0, windowHeightDp);
        return clampInt(Math.round(window * 0.38f), OPTIONS_MIN_DP, 340);
    }

    /**
     * ارتفاع إطار المعاينة الثابت بالـ dp: الأصغر بين حصته من النافذة (30٪) وما يتبقّى بعد حجز ما
     * حوله والحد الأدنى للخيارات. لا ينزل عن أرضية مقروءة إلا إذا ضاقت النافذة فعلاً، ولا يصل صفراً
     * أبداً. منذ 0.6.19 لا يتأثر بلوحة المفاتيح إطلاقاً: فتحها يضغط منطقة الخيارات القابلة للتمرير
     * وحدها ولا يحرّك الإطار.
     */
    public static int previewCapDp(int windowHeightDp, int reservedDp) {
        int window = Math.max(0, windowHeightDp);
        int reserved = Math.max(0, reservedDp);
        int share = Math.round(window * 0.30f);
        int byOptions = window - reserved - minOptionsDp(window);
        int cap = Math.min(share, byOptions);
        int floor = PREVIEW_FLOOR_DP;
        if (cap < floor) {
            // نافذة ضيقة: ننزل تحت الأرضية المريحة بقدر ما
            // يلزم لبقاء الخيارات، بسقف أدنى مقروء مطلق.
            cap = Math.max(PREVIEW_MIN_DP, Math.min(floor, byOptions));
        }
        return Math.max(PREVIEW_MIN_DP, cap);
    }

    /**
     * ارتفاع منطقة الخيارات الفعلي بالـ dp من مكوّنات مقاسة: النافذة ناقص حواف النظام والترويسة
     * والمعاينة وصفّ المرحلة والفاصل. قد يكون صفراً أو سالباً نظرياً إن تجاوز المثبّت النافذة؛
     * الحارس يستخدمه ليقرّر تصغير المعاينة، والاختبارات تتحقق أنه موجب بهامش مع الميزانية أعلاه.
     */
    public static int optionsViewportDp(
            int windowHeightDp,
            int insetsTopDp,
            int insetsBottomDp,
            int headerDp,
            int previewDp,
            int phaseRowDp,
            int dividerDp) {
        return windowHeightDp
                - Math.max(0, insetsTopDp)
                - Math.max(0, insetsBottomDp)
                - Math.max(0, headerDp)
                - Math.max(0, previewDp)
                - Math.max(0, phaseRowDp)
                - Math.max(0, dividerDp);
    }

    /**
     * إطار المعاينة الثابت {عرض، ارتفاع} بالـ dp (0.6.19): دالة في أبعاد النافذة ومقياس الخط فقط —
     * لا شكل ولا مرحلة ولا لون ولا هندسة ولا لوحة مفاتيح تدخل الحساب، فالإطار نفسه لكل الأشكال
     * الـ13 وكل المراحل، والرسم يتكيف داخله بلا قصّ. العرض: عرض النافذة ناقص هامشي الصفحة بسقف
     * FRAME_MAX_WIDTH_DP؛ الارتفاع: previewCapDp بميزانية محجوزة كاملة قبل أول تخطيط. التدوير وحده
     * يعيد الحساب بأبعاد الاتجاه الجديد (تكيّف متناسب موثّق)، وداخل الاتجاه الواحد القيمة ثابتة
     * تماماً.
     */
    public static int[] fixedPreviewFrameDp(
            int windowWidthDp, int windowHeightDp, float fontScale) {
        int width =
                clampInt(
                        Math.max(0, windowWidthDp) - FRAME_SIDE_MARGINS_DP, 96, FRAME_MAX_WIDTH_DP);
        int height = previewCapDp(windowHeightDp, reservedDp(fontScale));
        return new int[] {width, height};
    }

    /**
     * عرض رقاقة مرحلة واحدة بالـ dp: ثلاث رقائق متساوية تماماً تملأ عرض الصف كله بفجوتين، فتظهر
     * كاملة دائماً بلا تمرير أفقي ولا قصّ عند أي حافة، في RTL وLTR معاً (الأوزان المتساوية في
     * LinearLayout تنفّذ هذا حرفياً).
     */
    public static int phaseChipWidthDp(int rowWidthDp) {
        int usable = Math.max(0, rowWidthDp) - PHASE_CHIP_GAP_DP * (PHASE_CHIP_COUNT - 1);
        return Math.max(0, usable / PHASE_CHIP_COUNT);
    }

    /**
     * ارتفاع رقاقة المرحلة المحجوز بالـ dp: يسع سطرين من نص 15sp عند مقياس الخط الحالي بهامش، فلا
     * يتغير عند تبديل المرحلة المختارة (عريض/عادي) ولا عند التفاف ترجمة طويلة لسطرين، ولا ينكمش
     * لترجمة قصيرة.
     */
    public static int phaseChipHeightDp(float fontScale) {
        float font = clampFloat(fontScale, 0.8f, 2.0f, 1f);
        return clampInt(Math.round(56f * Math.min(font, 1.7f)), 56, 96);
    }

    /**
     * ارتفاع كتلة مرحلة المعاينة كاملة بالـ dp: سطر عنوان محجوز + فجوة + ارتفاع الرقائق المحجوز.
     * ثابت ما دام مقياس الخط ثابتاً، فلا يزحزح المعاينة فوقه ولا الخيارات تحته عند أي تبديل مرحلة
     * أو لغة داخل الجلسة.
     */
    public static int phaseBlockHeightDp(float fontScale) {
        float font = clampFloat(fontScale, 0.8f, 2.0f, 1f);
        int label = clampInt(Math.round(22f * Math.min(font, 1.7f)), 22, 38);
        return label + 6 + phaseChipHeightDp(font);
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clampFloat(float value, float min, float max, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
