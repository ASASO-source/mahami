package io.github.asaso.mahami;

/**
 * منطق قائمة الصلاحيات المنبثقة (0.6.34) النقي: متى تظهر تلقائياً، وما حالة كل صف وزرّه، دون أي
 * اعتماد على Android فيُختبر على JVM. القراءة الفعلية لحالات النظام وبناء الحوار في
 * PermissionsPromptUi.
 *
 * <p>قواعد العرض التلقائي: - مرة واحدة لكل «حقبة» إصدار كبرى (major.minor من اسم الإصدار): التثبيت
 * الأول والترقية إلى 0.6.34 (أول إصدار فيه القائمة، بلا علامة محفوظة) يريانها مرة، و0.6.35 ونحوها
 * لا يعيدانها، و0.7.0 أو 1.0 يعيدانها إن نقصت صلاحية أساسية. الإغلاق/التخطي يحفظ الحقبة فلا إزعاج
 * عند كل فتح، وإعادة الفتح اليدوية من الإعدادات دائماً. - لا تظهر قبل إتمام معالج الإعداد الأول
 * (تظهر بعده في الرئيسية)، ولا فوق قفل التطبيق، ولا أثناء قفل صارم على «مهامي»، ولا فوق رابط وارد
 * (ودجت/إشعار) له معالجة خاصة؛ كلها تأجيل لا إلغاء: العلامة لا تُحفظ فيظهر العرض عند أول فتح عادي
 * تالٍ. - المحفّزات الأساسية فقط: إشعارات، تنبيه دقيق، بطارية، ميكروفون. إمكانية الوصول اختيارية
 * للحظر وحده فلا تحفّز وحدها (من لا يريد الحظر لا يُزعج)، والملفات بلا إذن عام أصلاً (منتقي نظام)
 * فلا تنقص أبداً.
 */
public final class PermissionsPromptLogic {
    private PermissionsPromptLogic() {}

    // صفوف القائمة بترتيب العرض
    public static final int ROW_NOTIFICATIONS = 0;
    public static final int ROW_EXACT_ALERTS = 1;
    public static final int ROW_BATTERY = 2;
    public static final int ROW_MICROPHONE = 3;
    public static final int ROW_FILES = 4;
    public static final int ROW_ACCESSIBILITY = 5;
    public static final int ROW_COUNT = 6;

    // حالات الصف المعروضة
    public static final int STATE_ON = 0;
    public static final int STATE_OFF = 1;

    /** لا إذن مطلوب أصلاً (ملفات عبر منتقي النظام). */
    public static final int STATE_NOT_NEEDED = 2;

    /** إذن النظام ممنوح لكن خيار التطبيق نفسه متوقف. */
    public static final int STATE_GRANTED_BUT_OFF = 3;

    // أفعال زر الصف
    public static final int ACTION_NONE = 0;

    /** طلب إذن وقت تشغيل مباشر (إشعارات/ميكروفون). */
    public static final int ACTION_REQUEST_RUNTIME = 1;

    /** فتح صفحة إعدادات نظام (دقيق/بطارية/وصول/رفض دائم). */
    public static final int ACTION_OPEN_SYSTEM = 2;

    /** تفعيل خيار التذكير الدقيق داخل التطبيق نفسه. */
    public static final int ACTION_ENABLE_EXACT_TOGGLE = 3;

    /** أول إصدار يحتاج إذن إشعارات وقت تشغيل (أندرويد 13). */
    public static final int NOTIFICATIONS_PERMISSION_SDK = 33;

    /** أول إصدار يحتاج إذن منبّه دقيق (أندرويد 12). */
    public static final int EXACT_PERMISSION_SDK = 31;

    /**
     * حقبة إصدار كبرى من اسم الإصدار: major*100+minor. "0.6.34"→6 و"0.7.0"→7 و"1.0"→100؛ اللاحقات
     * ("-beta") تُتجاهل، وغير القابل للقراءة يعيد 0.
     */
    public static int epochForVersionName(String versionName) {
        if (versionName == null) return 0;
        String v = versionName.trim();
        int major = leadingNumber(v, 0);
        if (major < 0) return 0;
        int dot = v.indexOf('.');
        int minor = dot >= 0 ? leadingNumber(v, dot + 1) : 0;
        if (minor < 0) minor = 0;
        return major * 100 + minor;
    }

    /** رقم في بداية المقطع عند الموضع، أو -1 إن لا رقم. */
    private static int leadingNumber(String v, int from) {
        int i = from;
        long value = 0;
        boolean any = false;
        while (i < v.length()) {
            char c = v.charAt(i);
            if (c < '0' || c > '9') break;
            value = value * 10 + (c - '0');
            if (value > 100000) return 100000;
            any = true;
            i++;
        }
        return any ? (int) value : -1;
    }

    /** هل الصف وحده يبرر ظهور القائمة تلقائياً إن نقص؟ */
    public static boolean triggersPrompt(int row) {
        return row == ROW_NOTIFICATIONS
                || row == ROW_EXACT_ALERTS
                || row == ROW_BATTERY
                || row == ROW_MICROPHONE;
    }

    /** الإشعارات ناقصة فقط على أندرويد 13+ بلا إذن. */
    public static boolean notificationsMissing(int sdkInt, boolean granted) {
        return sdkInt >= NOTIFICATIONS_PERMISSION_SDK && !granted;
    }

    /**
     * التنبيه الدقيق ناقص فقط إن غاب إذن النظام على أندرويد 12+. إيقاف خيار التطبيق مع إذن ممنوح
     * اختيار مقصود لا نقص، فلا يحفّز القائمة وحده.
     */
    public static boolean exactMissing(int sdkInt, boolean permissionGranted) {
        return sdkInt >= EXACT_PERMISSION_SDK && !permissionGranted;
    }

    /** عدد المحفّزات الناقصة (للعرض والملخص). */
    public static int missingTriggerCount(
            boolean notifications, boolean exact, boolean battery, boolean microphone) {
        int count = 0;
        if (notifications) count++;
        if (exact) count++;
        if (battery) count++;
        if (microphone) count++;
        return count;
    }

    /**
     * قرار العرض التلقائي الكامل. shownEpoch هي الحقبة المحفوظة عند آخر إغلاق/تخطٍّ (-1 إن لم تُعرض
     * قط). أي حارس مانع (معالج/قفل/رابط وارد/حوار قائم) يؤجّل دون حفظ علامة.
     */
    public static boolean shouldPrompt(
            int shownEpoch,
            int currentEpoch,
            boolean onboardingDone,
            boolean lockRequired,
            boolean strictLockActive,
            boolean entryIntentBusy,
            int missingTriggers,
            boolean alreadyShowing) {
        if (alreadyShowing) return false;
        if (!onboardingDone) return false;
        if (lockRequired || strictLockActive) return false;
        if (entryIntentBusy) return false;
        if (missingTriggers <= 0) return false;
        return currentEpoch > shownEpoch;
    }

    /**
     * فعل صف إذن وقت تشغيل: ممنوح فلا زر؛ لم يُطلب قط أو يسمح النظام بإعادة الطلب (rationale) فطلب
     * مباشر؛ رُفض رفضاً دائماً فالطلب الصامت لا يفعل شيئاً والزر يفتح إعدادات النظام بدلاً منه
     * بصدق.
     */
    public static int runtimeAction(boolean granted, boolean askedBefore, boolean rationale) {
        if (granted) return ACTION_NONE;
        if (!askedBefore || rationale) {
            return ACTION_REQUEST_RUNTIME;
        }
        return ACTION_OPEN_SYSTEM;
    }

    /**
     * حالة صف التنبيه الدقيق: مفعّل فعلاً فقط إن الخيار يعمل والإذن قائم (أو لا إذن لازماً قبل
     * أندرويد 12)؛ إذن ممنوح وخيار متوقف حالة مميزة تُشرح ولا تُخفى.
     */
    public static int exactState(int sdkInt, boolean permissionGranted, boolean toggleOn) {
        boolean permissionOk = sdkInt < EXACT_PERMISSION_SDK || permissionGranted;
        if (toggleOn && permissionOk) return STATE_ON;
        if (permissionOk) return STATE_GRANTED_BUT_OFF;
        return STATE_OFF;
    }

    /**
     * فعل صف التنبيه الدقيق: غياب إذن النظام يفتح صفحته (ومعه يُفعَّل خيار التطبيق بضغطة المستخدم
     * نفسها حتى يكتمل التفعيل برحلة واحدة)؛ إذن قائم وخيار متوقف يُفعَّل من هنا مباشرة؛ مفعّل فعلاً
     * فلا زر.
     */
    public static int exactAction(int sdkInt, boolean permissionGranted, boolean toggleOn) {
        if (exactMissing(sdkInt, permissionGranted)) {
            return ACTION_OPEN_SYSTEM;
        }
        if (!toggleOn) return ACTION_ENABLE_EXACT_TOGGLE;
        return ACTION_NONE;
    }

    /** حالة صف البطارية: غير مقيدة = مفعّلة. */
    public static int batteryState(boolean ignoringOptimizations) {
        return ignoringOptimizations ? STATE_ON : STATE_OFF;
    }

    /**
     * فعل صف البطارية: قائمة استثناءات النظام فقط، بلا إذن طلب استثناء مباشر المقيد بسياسات
     * المتاجر.
     */
    public static int batteryAction(boolean ignoringOptimizations) {
        return ignoringOptimizations ? ACTION_NONE : ACTION_OPEN_SYSTEM;
    }

    /** حالة صف الملفات: منتقي نظام، لا إذن عام أبداً. */
    public static int filesState() {
        return STATE_NOT_NEEDED;
    }

    /** حالة صف إمكانية الوصول (اختيارية للحظر فقط). */
    public static int accessibilityState(boolean serviceEnabled) {
        return serviceEnabled ? STATE_ON : STATE_OFF;
    }

    /**
     * فعل صف إمكانية الوصول: صفحة النظام دائماً، تفعيلاً أو تعطيلاً، لأن التطبيق لا يستطيع تغييرها
     * بنفسه.
     */
    public static int accessibilityAction() {
        return ACTION_OPEN_SYSTEM;
    }

    /**
     * ارتفاع الحوار العائم: 92٪ من ارتفاع الشاشة بسقف، فيبقى بهامش آمن من شريطي النظام في العمودي
     * والأفقي معاً والمحتوى الأوسط وحده يتمرّر.
     */
    public static int dialogHeightPx(int screenHeightPx, int capPx) {
        if (screenHeightPx <= 0) return capPx;
        int pct = (int) (screenHeightPx * 92L / 100L);
        return capPx > 0 ? Math.min(pct, capPx) : pct;
    }
}
