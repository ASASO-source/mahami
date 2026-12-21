package io.github.asaso.mahami;

/**
 * منطق نقي لصوت حركة الثواني وصوت الإشعار المخصصين (0.6.33، مسار 2). بلا اعتماد على Android حتى
 * يُختبر على JVM (V0633CustomSoundsTest)؛ النسخ من SAF والحفظ المحلي في CustomSoundStore، وتشغيل
 * الثواني في TickSoundService، وربط الإشعار بالتذكيرات في ReminderAlert.
 *
 * <p>الافتراضي لحركة الثواني تسجيل حقيقي قائم أصلاً في assets/tones (تنبيه قصير، CC0 موثق في
 * LICENSES/ASSETS.md) فلا ملف جديد ولا صوت مولّد. الصوت المخصص من جهاز المستخدم يُنسخ لملفات
 * التطبيق الخاصة بسقوف صارمة (حجم/مدة) ويبقى محلياً: لا مزامنة ولا نسخة احتياطية لملفات الصوت
 * أبداً، كأصوات التركيز المحلية.
 *
 * <p>حركة الثواني مطفأة افتراضياً، ولا تعمل إلا أثناء عدّ تنازلي جارٍ فعلاً، وتحترم الوضع
 * الصامت/الاهتزاز و«عدم الإزعاج» ما لم يفعّل المستخدم صراحة خيار التجاوز.
 */
public final class CustomSoundLogic {
    private CustomSoundLogic() {}

    // ---------- الخانات ----------

    public static final int SLOT_TICK = 0;
    public static final int SLOT_NOTIFICATION = 1;
    public static final int SLOT_COUNT = 2;

    public static boolean isValidSlot(int slot) {
        return slot >= 0 && slot < SLOT_COUNT;
    }

    /** اسم ملف الخانة داخل مجلد الأصوات المخصصة الخاص. */
    public static String slotFileName(int slot) {
        return slot == SLOT_NOTIFICATION ? "notification.audio" : "tick.audio";
    }

    // ---------- سقوف الاستيراد الآمنة ----------

    /** سقف حجم أي صوت مخصص قصير: 2MiB. */
    public static final long MAX_CUSTOM_BYTES = 2L * 1024 * 1024;

    /** أقصر مدة مقبولة: دونها نقرة/تلف لا صوت مقصود. */
    public static final long MIN_DURATION_MS = 50;

    /** حركة الثواني: ثانيتان كحد أقصى حتى لا تتراكب النبضات. */
    public static final long MAX_TICK_DURATION_MS = 2000;

    /** الإشعار: خمس ثوانٍ كسقف نغمة التذكير القائم. */
    public static final long MAX_NOTIFICATION_DURATION_MS = 5000;

    public static long maxDurationMs(int slot) {
        return slot == SLOT_NOTIFICATION ? MAX_NOTIFICATION_DURATION_MS : MAX_TICK_DURATION_MS;
    }

    public static final int IMPORT_OK = 0;
    public static final int IMPORT_TOO_LARGE = 1;
    public static final int IMPORT_TOO_LONG = 2;
    public static final int IMPORT_TOO_SHORT = 3;
    public static final int IMPORT_UNSUPPORTED = 4;
    public static final int IMPORT_ERROR = 5;

    /**
     * حسم قبول ملف مخصص بعد فحصه: حجم موجب ضمن السقف، ومدة معروفة (موجبة) بين الحدين لخانته. مدة
     * مجهولة (صفر/سالبة من فاحص الصيغة) تُرفض كغير مدعومة بدل قبول ملف قد يكون طويلاً بلا حد فعلي.
     */
    public static int validateImport(int slot, long bytes, long durationMs) {
        if (!isValidSlot(slot)) return IMPORT_ERROR;
        if (bytes <= 0) return IMPORT_UNSUPPORTED;
        if (bytes > MAX_CUSTOM_BYTES) return IMPORT_TOO_LARGE;
        if (durationMs <= 0) return IMPORT_UNSUPPORTED;
        if (durationMs < MIN_DURATION_MS) return IMPORT_TOO_SHORT;
        if (durationMs > maxDurationMs(slot)) {
            return IMPORT_TOO_LONG;
        }
        return IMPORT_OK;
    }

    // ---------- حركة الثواني: افتراضيات وقرار ----------

    /** مطفأة افتراضياً: لا صوت جديد على مستخدم قائم. */
    public static final boolean DEFAULT_TICK_ENABLED = false;

    /** مستوى ابتدائي خفيف مستقل عن بقية المستويات. */
    public static final int DEFAULT_TICK_VOLUME = 35;

    /** احترام الصامت/عدم الإزعاج افتراضياً بلا تجاوز. */
    public static final boolean DEFAULT_TICK_OVERRIDE = false;

    /**
     * أصل حركة الثواني الافتراضي: «تنبيه قصير» الحقيقي القائم (0.64ث، CC0، موثق في
     * LICENSES/ASSETS.md).
     */
    public static final String DEFAULT_TICK_ASSET = "tones/tone_beep.ogg";

    /** اسم الافتراضي بمفتاح I18n القائم نفسه. */
    public static final String DEFAULT_TICK_NAME_AR = "تنبيه قصير";

    public static int sanitizeVolume(int volume) {
        return Math.max(0, Math.min(100, volume));
    }

    /** كسب تربيعي كـ ReminderSoundLogic.volumeGain. */
    public static float volumeGain(int volume) {
        double x = sanitizeVolume(volume) / 100.0;
        return (float) (x * x);
    }

    /**
     * هل تُسمع نبضة ثانية الآن؟ فقط إن فعّلها المستخدم وبمستوى موجب وأثناء جلسة بعدّ تنازلي جارٍ
     * فعلاً (جلسة موجودة + جارية + متبقٍّ موجب)، ولا مكالمة. الصامت/الاهتزاز/«عدم الإزعاج» يكتمونها
     * ما لم يفعّل المستخدم خيار التجاوز صراحة. قيم ringer/filter تعكس ReminderSoundLogic حتى
     * يمرّرها المشغّل كما هي، والمجهول من مرشح المقاطعة يُعامل كالسماح.
     */
    public static boolean shouldTick(
            boolean enabled,
            int volume,
            boolean hasSession,
            boolean running,
            long remainingMs,
            int ringerMode,
            int interruptionFilter,
            boolean overrideSilent,
            boolean inCall) {
        if (!enabled || sanitizeVolume(volume) <= 0) return false;
        if (!hasSession || !running || remainingMs <= 0) {
            return false;
        }
        if (inCall) return false;
        if (overrideSilent) return true;
        boolean dnd =
                interruptionFilter != ReminderSoundLogic.FILTER_ALL
                        && interruptionFilter != ReminderSoundLogic.FILTER_UNKNOWN;
        if (dnd) return false;
        return ringerMode == ReminderSoundLogic.RINGER_NORMAL;
    }

    /**
     * هل تستحق خدمة الثواني البقاء قائمة؟ نفس شرط الجلسة الجارية دون شرط الصامت: كتم مؤقت
     * (صامت/مكالمة) يبقي الخدمة صامتة لتستأنف النبض عند زواله، بينما إطفاء الخيار أو إيقاف/انتهاء
     * الجلسة ينهيها فوراً.
     */
    public static boolean tickServiceShouldRun(
            boolean enabled, int volume, boolean hasSession, boolean running, long remainingMs) {
        return enabled && sanitizeVolume(volume) > 0 && hasSession && running && remainingMs > 0;
    }

    /**
     * تأخير النبضة التالية حتى حدّ الثانية التالي في العدّ التنازلي نفسه (لا ساعة الحائط): عند
     * متبقٍّ 10.3ث النبضة بعد 300ms حين يعرض العدّاد 10، وعند حدّ مضبوط تماماً بعد ثانية كاملة.
     * متبقٍّ منتهٍ لا نبضة له فيعيد ثانية (المستدعي يوقف الخدمة قبلها أصلاً).
     */
    public static long nextTickDelayMs(long remainingMs) {
        if (remainingMs <= 0) return 1000L;
        long intoSecond = remainingMs % 1000L;
        return intoSecond == 0 ? 1000L : intoSecond;
    }

    /**
     * مصدر حركة الثواني الفعلي: المخصص فقط إن اختاره المستخدم وملفه موجود فعلاً، وإلا الافتراضي
     * الحقيقي. حذف/فساد الملف لا يترك نبضة شبحية صامتة بلا تفسير.
     */
    public static boolean useCustomTick(boolean customSelected, boolean customPresent) {
        return customSelected && customPresent;
    }

    // ---------- صوت الإشعار المخصص ----------

    /**
     * نغمة التذكير الفعلية: المخصص المختار بلا ملف موجود (حُذف/فُسد) يرجع لصوت إشعارات النظام بدل
     * صمت مفاجئ، وبقية الاختيارات كما هي.
     */
    public static int resolveNotificationTone(int tone, boolean customPresent) {
        int clean = ReminderSoundLogic.sanitizeTone(tone);
        if (clean == ReminderSoundLogic.TONE_CUSTOM && !customPresent) {
            return ReminderSoundLogic.TONE_SYSTEM;
        }
        return clean;
    }
}
