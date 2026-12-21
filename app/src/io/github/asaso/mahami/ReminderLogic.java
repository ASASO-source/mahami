package io.github.asaso.mahami;

/**
 * منطق نقي لخيار «تذكير دقيق بالساعة» (6.2-beta): قرار دقيق/غير دقيق بحسب خيار المستخدم وإذن النظام
 * وإصدار أندرويد، ونص حالة عربي صادق. بلا أي اعتماد على Android حتى يُختبر على JVM
 * (V62ExactReminderTest)؛ قراءة التفضيل وفحص الإذن الفعلي والجدولة في ReminderScheduler.
 *
 * <p>القاعدة: الدقيق فقط إن فعّله المستخدم صراحة (متوقف افتراضياً) وكان مسموحاً: قبل أندرويد 12 لا
 * إذن خاص أصلاً، ومن 12 فأحدث يلزم منح SCHEDULE_EXACT_ALARM من إعدادات النظام. في كل حالة أخرى يعمل
 * التذكير غير الدقيق القائم كما هو — لا كسر ولا صمت عن الحالة.
 */
public final class ReminderLogic {
    private ReminderLogic() {}

    /** أول إصدار يتطلب إذن منبّهات دقيقة خاصاً (أندرويد 12). */
    public static final int EXACT_PERMISSION_SDK = 31;

    /** الخيار متوقف افتراضياً: لا يتغير سلوك أي مستخدم قائم تلقائياً. */
    public static final boolean DEFAULT_ENABLED = false;

    // حالات العرض في الإعدادات
    public static final int STATE_OFF = 0;
    public static final int STATE_EXACT_ACTIVE = 1;
    public static final int STATE_ENABLED_NO_PERMISSION = 2;

    /** شرح قصير تحت الخيار في الإعدادات. */
    public static final String EXPLANATION =
            "يجعل التذكير يرنّ في ساعته المضبوطة تماماً. يحتاج إذن نظام "
                    + "خاص على أندرويد 12 فأحدث تمنحه بنفسك من إعدادات "
                    + "النظام؛ بدونه يعمل التذكير غير الدقيق وقد يتأخر "
                    + "قليلاً مع توفير الطاقة. عند إيقافه يبقى التذكير "
                    + "غير الدقيق كالمعتاد.";

    /** شرح حوار طلب الإذن قبل فتح إعدادات النظام (بفعل المستخدم فقط). */
    public static final String PERMISSION_EXPLANATION =
            "فعّلتَ التذكير الدقيق، لكن أندرويد يشترط إذناً خاصاً "
                    + "(«المنبّهات والتذكيرات») تمنحه من إعدادات النظام؛ "
                    + "لا يستطيع التطبيق منحه لنفسه. إن منحته رنّت "
                    + "التذكيرات في ساعتها المضبوطة، وإن لم تمنحه بقي "
                    + "الخيار مفعّلاً لكن التذكير يعمل غير دقيق وقد يتأخر "
                    + "قليلاً مع توفير الطاقة — ويمكنك المنح لاحقاً من "
                    + "هذا القسم في أي وقت.";

    /** هل يشترط هذا الإصدار إذناً خاصاً للمنبّهات الدقيقة؟ */
    public static boolean permissionRequired(int sdkInt) {
        return sdkInt >= EXACT_PERMISSION_SDK;
    }

    /**
     * القرار المركزي للجدولة: true يعني setExactAndAllowWhileIdle، وfalse يعني setAndAllowWhileIdle
     * القائم. permissionGranted لا معنى له قبل أندرويد 12 فيُتجاهل هناك.
     */
    public static boolean useExactAlarm(boolean enabled, int sdkInt, boolean permissionGranted) {
        if (!enabled) return false;
        if (!permissionRequired(sdkInt)) return true;
        return permissionGranted;
    }

    /**
     * هل يلزم عرض زر/حوار فتح إعدادات النظام؟ فقط حين فعّل المستخدم الخيار والإذن مطلوب وغير ممنوح
     * — لا طلب صامت ولا إلحاح عند الإيقاف.
     */
    public static boolean needsPermissionRequest(
            boolean enabled, int sdkInt, boolean permissionGranted) {
        return enabled && permissionRequired(sdkInt) && !permissionGranted;
    }

    /** حالة العرض: متوقف / دقيق فعلياً / مفعّل لكن بلا إذن (غير دقيق). */
    public static int statusCode(boolean enabled, int sdkInt, boolean permissionGranted) {
        if (!enabled) return STATE_OFF;
        return useExactAlarm(enabled, sdkInt, permissionGranted)
                ? STATE_EXACT_ACTIVE
                : STATE_ENABLED_NO_PERMISSION;
    }

    /** نص حالة عربي يعكس ما يحدث فعلياً، لا ما اختاره المستخدم فقط. */
    public static String statusTextArabic(boolean enabled, int sdkInt, boolean permissionGranted) {
        switch (statusCode(enabled, sdkInt, permissionGranted)) {
            case STATE_EXACT_ACTIVE:
                return permissionRequired(sdkInt)
                        ? "الحالة: التذكير الدقيق مفعّل وإذن النظام ممنوح — "
                                + "ترنّ التذكيرات في ساعتها المضبوطة."
                        : "الحالة: التذكير الدقيق مفعّل — على إصدار أندرويد "
                                + "هذا لا يحتاج إذناً خاصاً، وترنّ التذكيرات "
                                + "في ساعتها المضبوطة.";
            case STATE_ENABLED_NO_PERMISSION:
                return "الحالة: مفعّل لكن إذن النظام غير ممنوح — يعمل "
                        + "حالياً بتذكير غير دقيق وقد يتأخر قليلاً مع "
                        + "توفير الطاقة.";
            case STATE_OFF:
            default:
                return "الحالة: التذكير الدقيق متوقف — التذكيرات غير "
                        + "دقيقة وقد تتأخر قليلاً مع توفير الطاقة.";
        }
    }
}
