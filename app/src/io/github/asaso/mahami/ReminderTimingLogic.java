package io.github.asaso.mahami;

/**
 * منطق نقي لتوقيت التذكيرات (0.6.25): تنبيه مبكر قبل الموعد وتذكير متكرر إن لم يستجب المستخدم. بلا
 * أي اعتماد على Android حتى يُختبر على JVM (V0625ReminderTimingTest)؛ الحفظ في ReminderTimingStore
 * والجدولة الفعلية في ReminderScheduler والعرض في ReminderReceiver.
 *
 * <p>قرار التصميم (موثّق في الواجهة أيضاً): التنبيه المبكر إضافة لا بديل — يرنّ تنبيه إضافي قبل
 * الموعد بالمدة المختارة، ويبقى تذكير الموعد نفسه في وقته كما كان. «عند الموعد فقط» (0) يعني لا
 * تنبيه مبكر. لكل مهمة اختيارها، وغياب الاختيار (-1) يعني الافتراضي العام من الإعدادات (افتراضياً
 * 0، فلا يتغيّر سلوك مستخدم قائم).
 *
 * <p>التذكير المتكرر: بعد تذكير الموعد، إن لم يُكمل المستخدم المهمة ولم يغفُ ولم يفتحها، يتكرر
 * التنبيه كل فاصل مختار حتى عدد أقصى من المرات الإضافية ثم يتوقف نهائياً — لا حلقة لا نهائية أبداً.
 * الإكمال/الحذف/الغفوة/فتح المهمة توقفه فوراً (ReminderScheduler).
 */
public final class ReminderTimingLogic {
    private ReminderTimingLogic() {}

    /** اختيار المهمة: اتباع الافتراضي العام من الإعدادات. */
    public static final int ADVANCE_INHERIT = -1;

    /** لا تنبيه مبكر: تذكير الموعد فقط (السلوك القائم). */
    public static final int ADVANCE_NONE = 0;

    /** خيارات الافتراضي العام (دقائق قبل الموعد) بترتيب العرض. */
    public static final int[] ADVANCE_VALUES = {0, 10, 60, 1440};

    /** خيارات المهمة الواحدة: الافتراضي العام أولاً ثم القيم نفسها. */
    public static final int[] TASK_ADVANCE_VALUES = {-1, 0, 10, 60, 1440};

    /** فواصل التكرار المعروضة (دقائق)؛ 0 يعني متوقفاً (الافتراضي). */
    public static final int[] REPEAT_INTERVAL_VALUES = {0, 15, 30, 60};

    /** حدود المرات الإضافية المعروضة. */
    public static final int[] REPEAT_MAX_VALUES = {1, 3, 5, 10};

    public static final int DEFAULT_REPEAT_MAX = 3;

    /** سقف أمان لأي مدة واردة من مزامنة/نسخة: أسبوع كحد أقصى. */
    public static final int MAX_ADVANCE_MINUTES = 7 * 1440;

    /** سقف أمان لعدد المرات الإضافية مهما ورد من أي مصدر. */
    public static final int MAX_REPEAT_COUNT = 10;

    /** تطبيع اختيار مهمة وارد: سالب = اتباع العام، وبسقف أسبوع. */
    public static int sanitizeTaskAdvance(int minutes) {
        if (minutes < 0) return ADVANCE_INHERIT;
        return Math.min(minutes, MAX_ADVANCE_MINUTES);
    }

    /** تطبيع الافتراضي العام: لا سالب فيه، وبسقف أسبوع. */
    public static int sanitizeDefaultAdvance(int minutes) {
        if (minutes <= 0) return ADVANCE_NONE;
        return Math.min(minutes, MAX_ADVANCE_MINUTES);
    }

    /** الفاصل صالح فقط إن كان من الخيارات المعروضة؛ غيره = متوقف. */
    public static int sanitizeRepeatInterval(int minutes) {
        for (int v : REPEAT_INTERVAL_VALUES) {
            if (v == minutes) return v;
        }
        return 0;
    }

    /** حد المرات: 0 يعني لا تكرار، وبسقف أمان صارم. */
    public static int sanitizeRepeatMax(int count) {
        if (count <= 0) return 0;
        return Math.min(count, MAX_REPEAT_COUNT);
    }

    /** المدة الفعلية لمهمة: اختيارها إن وُجد، وإلا الافتراضي العام. */
    public static int effectiveAdvanceMinutes(int taskAdvance, int defaultAdvance) {
        int task = sanitizeTaskAdvance(taskAdvance);
        if (task >= 0) return task;
        return sanitizeDefaultAdvance(defaultAdvance);
    }

    /**
     * لحظة التنبيه المبكر (epoch-ms)، أو 0 إن لا تنبيه مبكر أو لا موعد أصلاً. قد تكون في الماضي
     * (مهمة قريبة)؛ الجدولة تتجاهل الماضي ولا تُطلق تنبيهاً متأخراً مفاجئاً.
     */
    public static long earlyFireAt(long reminderAt, int advanceMinutes) {
        if (reminderAt <= 0 || advanceMinutes <= 0) return 0;
        return reminderAt - advanceMinutes * 60000L;
    }

    /**
     * لحظة التكرار التالي، أو 0 إن انتهت السلسلة: فاصل متوقف، أو حدّ صفري، أو استُنفدت المرات
     * الإضافية. repeatsDone عدد مرات التكرار التي رنّت فعلاً (لا يشمل تذكير الموعد نفسه)، فمجموع
     * التنبيهات الأقصى = 1 + maxRepeats دائماً.
     */
    public static long nextRepeatAt(
            long lastNotifiedAt, int intervalMinutes, int repeatsDone, int maxRepeats) {
        int interval = sanitizeRepeatInterval(intervalMinutes);
        int max = sanitizeRepeatMax(maxRepeats);
        if (lastNotifiedAt <= 0 || interval <= 0 || max <= 0) return 0;
        if (repeatsDone < 0 || repeatsDone >= max) return 0;
        return lastNotifiedAt + interval * 60000L;
    }

    /**
     * هل تستمر سلسلة التكرار؟ تتوقف نهائياً بالإكمال أو الحذف أو الاستجابة (فتح المهمة/الغفوة) أو
     * استنفاد الحد أو إيقاف الخيار — أيٌّ منها يكفي وحده.
     */
    public static boolean shouldRepeat(
            boolean done,
            boolean deleted,
            boolean acknowledged,
            int intervalMinutes,
            int repeatsDone,
            int maxRepeats) {
        if (done || deleted || acknowledged) return false;
        return nextRepeatAt(1L, intervalMinutes, repeatsDone, maxRepeats) > 0;
    }

    /** موضع قيمة في خيارات العرض، أو fallback إن لم تكن منها. */
    public static int indexOf(int[] values, int value, int fallback) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) return i;
        }
        return fallback;
    }

    /** تسمية عربية (مفتاح I18n) لخيار مدة قبل الموعد. */
    public static String advanceLabelAr(int minutes) {
        switch (minutes) {
            case ADVANCE_INHERIT:
                return "حسب الإعداد العام";
            case 0:
                return "عند الموعد فقط";
            case 10:
                return "قبل 10 دقائق من الموعد";
            case 60:
                return "قبل ساعة من الموعد";
            case 1440:
                return "قبل يوم من الموعد";
            default:
                return "قبل %s دقيقة من الموعد";
        }
    }

    /** نص جسم إشعار التنبيه المبكر (مفتاح I18n) بحسب المدة. */
    public static String earlyBodyAr(int minutes) {
        switch (minutes) {
            case 10:
                return "تذكير مبكر: الموعد بعد 10 دقائق";
            case 60:
                return "تذكير مبكر: الموعد بعد ساعة";
            case 1440:
                return "تذكير مبكر: الموعد بعد يوم";
            default:
                return "تذكير مبكر: الموعد بعد %s دقيقة";
        }
    }

    /** تسمية عربية (مفتاح I18n) لخيار فاصل التكرار. */
    public static String repeatIntervalLabelAr(int minutes) {
        switch (minutes) {
            case 0:
                return "متوقف";
            case 15:
                return "كل 15 دقيقة";
            case 30:
                return "كل 30 دقيقة";
            case 60:
                return "كل ساعة";
            default:
                return "كل %s دقيقة";
        }
    }
}
