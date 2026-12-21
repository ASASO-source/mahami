package io.github.asaso.mahami;

/**
 * منطق اعتمادية أصوات مؤقّت التركيز عند انطفاء الشاشة (0.6.33) — نقي بلا اعتماد على أندرويد حتى
 * يُختبر على JVM.
 *
 * <p>التصميم ثلاث طبقات لا تمنع نوم الجهاز طوال الجلسة: 1) خدمة أمامية نشطة (صوت الخلفية): معالج
 * داخلها يطلق الانتقال في وقته ما دام المعالج مستيقظاً (الصوت يعمل أو الشاشة مضيئة) —
 * FocusSoundService. 2) AlarmManager/PendingIntent احتياطي دائماً: منبّه دقيق
 * setExactAndAllowWhileIdle إن مُنح إذن النظام (أندرويد 12+) فيوقظ الجهاز من النوم العميق في لحظة
 * نهاية المرحلة، وإلا منبّه غير دقيق setAndAllowWhileIdle قد تؤخره مهلة توفير الطاقة —
 * FocusStore.scheduleAlarm. 3) WakeLock جزئي مؤقت أثناء النغمة فقط (فكّها وتشغيلها) حتى لا ينام
 * المعالج في منتصفها، ويُحرَّر فور انتهائها أو بمهلة أمان — AmbientEngine/FocusAlarmReceiver.
 *
 * <p>عدم تكرار النغمة من مسارين: كل تنبيه مرحلة له مفتاح (معرّف المرحلة المنتهية + حدث النغمة)
 * يُسجَّل قبل التشغيل في قائمة أخيرة صغيرة محفوظة؛ أي مسار ثانٍ (معالج الخدمة، المنبّه، نبضة
 * الشاشة) يصل بالمفتاح نفسه يُرفض صامتاً. آلة الحالات نفسها (FocusStore.advanceIfDue المتزامنة) خط
 * الدفاع الأول: من ينتقل أولاً يحرّك الحالة فلا يجد الثاني انتقالاً مستحقاً أصلاً.
 */
public final class FocusAlarmLogic {

    private FocusAlarmLogic() {}

    // ---------- قرار نوع المنبّه الاحتياطي ----------

    public static final int ALARM_NONE = 0;
    public static final int ALARM_EXACT = 1;
    public static final int ALARM_INEXACT = 2;

    /** أندرويد 12 (API 31) فأحدث: المنبّه الدقيق يحتاج إذن نظام. */
    public static boolean exactPermissionRequired(int sdkInt) {
        return sdkInt >= 31;
    }

    /**
     * هل نستخدم المنبّه الدقيق؟ قبل أندرويد 12 لا إذن خاص أصلاً فالدقيق متاح دائماً؛ ومن 12 فأحدث
     * فقط إن منحه المستخدم بنفسه من إعدادات النظام (قابل للسحب أي وقت، فيُفحص عند كل جدولة ولا
     * يُخزَّن).
     */
    public static boolean useExactAlarm(int sdkInt, boolean permissionGranted) {
        return !exactPermissionRequired(sdkInt) || permissionGranted;
    }

    /**
     * نوع المنبّه لنهاية مرحلة: بلا نهاية (endAt<=0) لا منبّه، ونهاية ماضية تُجدول فوراً بنفس النوع
     * حتى يُلحق الانتقال بدل سقوطه (النظام يطلق المنبّه الماضي مباشرة).
     */
    public static int alarmKind(int sdkInt, boolean permissionGranted, long endAtMillis) {
        if (endAtMillis <= 0) return ALARM_NONE;
        return useExactAlarm(sdkInt, permissionGranted) ? ALARM_EXACT : ALARM_INEXACT;
    }

    // ---------- معالج الخدمة الأمامية ----------

    /** هل تُجدول الخدمة الأمامية انتقالاً داخلياً الآن؟ */
    public static boolean shouldScheduleHandler(boolean running, long endAtMillis) {
        return running && endAtMillis > 0;
    }

    /**
     * تأخير معالج الخدمة حتى نهاية المرحلة: صفر إن استحقت أصلاً (إلحاق فوري عند عودة المعالج من
     * النوم)، ولا قيمة سالبة أبداً. المعالج يتوقف مع نوم المعالج عمداً — إيقاظ الجهاز مهمة المنبّه
     * الاحتياطي لا منع النوم طوال الجلسة.
     */
    public static long handlerDelayMs(long endAtMillis, long nowMillis) {
        if (endAtMillis <= 0) return 0;
        return Math.max(0L, endAtMillis - nowMillis);
    }

    // ---------- عدم تكرار النغمة (idempotency) ----------

    /** أقصى مفاتيح تنبيه أخيرة محفوظة لمنع التكرار. */
    public static final int RECENT_ALERT_KEYS_MAX = 8;

    /**
     * مفتاح تنبيه مرحلة: معرّف المرحلة المنتهية (يتغير كل انتقال) + حدث النغمة. بدء مرحلة يدوياً
     * ونهايتها حدثان مختلفان ولو اشتركا في المرحلة، فلا يحجب أحدهما الآخر.
     */
    public static String alertKey(long phaseId, int event) {
        return phaseId + ":" + event;
    }

    /** هل هذا المفتاح جديد (لم يُنبَّه به في القائمة الأخيرة)؟ */
    public static boolean shouldAlert(String recentKeysCsv, String key) {
        if (key == null || key.isEmpty()) return true;
        if (recentKeysCsv == null || recentKeysCsv.isEmpty()) return true;
        String[] parts = recentKeysCsv.split(",");
        for (String part : parts) {
            if (key.equals(part.trim())) return false;
        }
        return true;
    }

    /**
     * تسجيل مفتاح في القائمة الأخيرة (الأحدث أخيراً) بسقف RECENT_ALERT_KEYS_MAX: تكرار المفتاح نفسه
     * لا يضيف نسخة ولا يغيّر الترتيب، والأقدم يسقط عند تجاوز السقف فقط.
     */
    public static String recordAlert(String recentKeysCsv, String key) {
        if (key == null || key.isEmpty()) {
            return recentKeysCsv == null ? "" : recentKeysCsv;
        }
        if (!shouldAlert(recentKeysCsv, key)) return recentKeysCsv;
        StringBuilder out = new StringBuilder();
        if (recentKeysCsv != null && !recentKeysCsv.isEmpty()) {
            String[] parts = recentKeysCsv.split(",");
            int keepFrom = Math.max(0, parts.length - (RECENT_ALERT_KEYS_MAX - 1));
            for (int i = keepFrom; i < parts.length; i++) {
                String part = parts[i].trim();
                if (part.isEmpty()) continue;
                if (out.length() > 0) out.append(',');
                out.append(part);
            }
        }
        if (out.length() > 0) out.append(',');
        out.append(key);
        return out.toString();
    }

    // ---------- مهلة WakeLock المؤقت ----------

    /**
     * مهلة WakeLock النغمة: مدتها + هامش فكّ وتجهيز، بسقف أمان صارم حتى لا يبقى الجهاز مستيقظاً لو
     * علق التشغيل. يُحرَّر فعلياً عند انتهاء النغمة قبل المهلة عادة؛ المهلة شبكة أمان لا مدة احتجاز
     * مقصودة.
     */
    public static long wakeLockTimeoutMs(long toneDurationMs) {
        long timeout = Math.max(0L, toneDurationMs) + 5000L;
        return Math.max(5000L, Math.min(25000L, timeout));
    }

    /** مهلة WakeLock مستقبِل المنبّه حتى اكتمال التنبيه. */
    public static long receiverWakeLockTimeoutMs() {
        return 30000L;
    }

    // ---------- نصوص الشرح والحالة (مفاتيح I18n) ----------

    public static final String TITLE_AR = "اعتمادية أصوات المؤقّت عند انطفاء الشاشة";

    public static final String EXPLANATION_AR =
            "عند انطفاء الشاشة يوقظ منبّه نهاية المرحلة الجهاز في "
                    + "وقته، ويبقى مستيقظاً ثواني النغمة فقط ثم يعود "
                    + "للنوم — لا يُمنع نومه طوال الجلسة. المنبّه الدقيق "
                    + "يحتاج إذن نظام تمنحه بنفسك (أندرويد 12+)؛ بدونه "
                    + "يعمل منبّه غير دقيق قد تؤخره مهلة توفير الطاقة "
                    + "دقائق. جعل بطارية «مهامي» غير مقيدة يساعد خصوصاً "
                    + "على أجهزة بقيود طاقة صارمة من الشركة المصنّعة، "
                    + "لكن بعضها قد يؤخر التنبيه رغم ذلك، وإيقاف التطبيق "
                    + "قسراً من إعدادات النظام يلغي كل منبّهاته حتى تفتحه "
                    + "من جديد. صوت النغمة يتبع مستوى صوت المنبّه في "
                    + "الجهاز، وقد يسكته «عدم الإزعاج» بحسب إعداداته.";

    /** حالة إذن المنبّه الدقيق الفعلية الآن، بصدق. */
    public static String exactStatusArabic(int sdkInt, boolean permissionGranted) {
        if (!exactPermissionRequired(sdkInt)) {
            return "المنبّه الدقيق: متاح — على إصدار أندرويد هذا "
                    + "لا يحتاج إذناً خاصاً، وترنّ نغمات المراحل "
                    + "في وقتها ولو انطفأت الشاشة.";
        }
        if (permissionGranted) {
            return "المنبّه الدقيق: إذن النظام ممنوح — ترنّ نغمات "
                    + "المراحل في وقتها ولو انطفأت الشاشة.";
        }
        return "المنبّه الدقيق: إذن النظام غير ممنوح — تعمل "
                + "النغمات بمنبّه غير دقيق قد يتأخر مع توفير "
                + "الطاقة عند انطفاء الشاشة.";
    }

    /** هل يلزم عرض زر منح إذن المنبّه الدقيق؟ */
    public static boolean needsExactPermission(int sdkInt, boolean permissionGranted) {
        return exactPermissionRequired(sdkInt) && !permissionGranted;
    }

    /** حالة استثناء البطارية الفعلية الآن، بصدق. */
    public static String batteryStatusArabic(boolean ignoringOptimizations) {
        if (ignoringOptimizations) {
            return "بطارية «مهامي»: غير مقيدة — لا يقيّدها توفير " + "طاقة النظام.";
        }
        return "بطارية «مهامي»: مقيدة بتوفير الطاقة — قد يؤخر "
                + "النظام أو الشركة المصنّعة نغمات المراحل عند "
                + "انطفاء الشاشة الطويل.";
    }
}
