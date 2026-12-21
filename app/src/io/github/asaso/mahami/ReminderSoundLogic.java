package io.github.asaso.mahami;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * منطق نقي لنغمة تذكير المهام واهتزازها والغفوة المرنة (0.6.25). بلا أي اعتماد على Android حتى
 * يُختبر على JVM (V0625ReminderSoundSnoozeTest)؛ الحفظ والتشغيل الفعلي في ReminderAlert، والجدولة
 * في ReminderScheduler، والعرض في ReminderReceiver/SettingsActivity.
 *
 * <p>قرار القناة/الصوت (موثّق في الواجهة أيضاً): قناة إشعار واحدة صامتة بلا اهتزاز (CHANNEL_ID)
 * والتطبيق نفسه يشغّل النغمة المختارة ويهتز عند وصول التذكير. السبب: صوت/اهتزاز قناة أندرويد لا
 * يتغيّران بعد إنشائها، فربط كل اختيار بقناة يعني قنوات متراكمة في إعدادات النظام ولا تحكّم بمستوى
 * الصوت من التطبيق؛ والتشغيل الذاتي يجعل المعاينة مطابقة للواقع ويطبّق مستوى الصوت فعلاً. المقايضة:
 * التشغيل الذاتي يجب أن يحترم يدوياً وضع الصامت/ الاهتزاز و«عدم الإزعاج» (alertDecision أدناه)،
 * وبقاء العملية أثناء النغمة القصيرة مضمون بـ goAsync في المستقبِل. القناة القديمة
 * (LEGACY_CHANNEL_ID) بصوت النظام الافتراضي تُحذف فقط إن لم يخصّصها المستخدم في إعدادات النظام
 * (legacyChannelDeletable)، وإلا بقيت كما هي دون مساس بإعداداته وإن لم تعد مستعملة.
 *
 * <p>النغمات تسجيلات حقيقية CC0/ملك عام من assets/tones (موثقة في LICENSES/ASSETS.md)؛ لا أصوات
 * مولّدة هنا أبداً: فشل تشغيل أصل يعني صمتاً آمناً لا بديلاً مولّداً.
 *
 * <p>الغفوة لا تكتب فوق reminder_at الأصلي أبداً: تُحفظ محلياً مربوطة بوقت التذكير الأصلي
 * (encodeSnooze) حتى لا تنزاح نسخة المهمة المتكررة التالية (RecurrenceLogic يشتق تذكيرها من
 * reminder_at)، وحتى يُلغى أثرها تلقائياً إن عدّل المستخدم وقت التذكير نفسه. الغفوة محلية لهذا
 * الجهاز فقط ولا تدخل المزامنة.
 */
public final class ReminderSoundLogic {
    private ReminderSoundLogic() {}

    // ---------- قناة الإشعار ----------

    /** القناة الصامتة الوحيدة لتذكيرات المهام منذ 0.6.25. */
    public static final String CHANNEL_ID = "task_reminders_alert";

    /** قناة ما قبل 0.6.25 (صوت نظام افتراضي من القناة نفسها). */
    public static final String LEGACY_CHANNEL_ID = "task_reminders";

    /**
     * هل يجوز حذف القناة القديمة؟ فقط إن طابقت ما أنشأه التطبيق حرفياً (أهمية عالية، صوت افتراضي،
     * بلا اهتزاز، بلا تجاوز «عدم الإزعاج»، بلا إخفاء من شاشة القفل): أي اختلاف يعني أن المستخدم
     * خصّصها في إعدادات النظام فلا تُحذف إعداداته.
     */
    public static boolean legacyChannelDeletable(
            boolean importanceHigh,
            boolean soundIsDefault,
            boolean vibrationEnabled,
            boolean bypassDnd,
            boolean lockscreenHidden) {
        return importanceHigh
                && soundIsDefault
                && !vibrationEnabled
                && !bypassDnd
                && !lockscreenHidden;
    }

    // ---------- اختيارات النغمة ----------

    public static final int TONE_SYSTEM = 0;
    public static final int TONE_TING_BELL = 1;
    public static final int TONE_TRAIN_CHIME = 2;
    public static final int TONE_AGOGO_BELL = 3;
    public static final int TONE_TIME_SIGNAL = 4;
    public static final int TONE_BEEP = 5;
    public static final int TONE_SILENT = 6;

    /**
     * صوت مخصص قصير من جهاز المستخدم (0.6.33): ملف محلي خاص بالتطبيق عبر SAF، يُشغَّل هنا كالنغمات
     * وبنفس المستوى والاهتزاز واحترام الصامت/عدم الإزعاج؛ غياب ملفه يرجع لصوت النظام
     * (CustomSoundLogic).
     */
    public static final int TONE_CUSTOM = 7;

    public static final int TONE_COUNT = 8;

    /** الافتراضي صوت النظام: لا يتغيّر سلوك مستخدم قائم تلقائياً. */
    public static final int DEFAULT_TONE = TONE_SYSTEM;

    /** الافتراضي 100%: كامل مستوى صوت إشعارات النظام كما قبل. */
    public static final int DEFAULT_VOLUME = 100;

    /** أسماء النغمات بالعربية (مفاتيح I18n) بترتيب المعرّفات. */
    public static final String[] TONE_NAMES_AR = {
        "صوت إشعارات النظام",
        "جرس معدني",
        "رنين قطار",
        "جرس أغوغو",
        "إشارة وقت",
        "تنبيه قصير",
        "صامت",
        "صوت مخصص من جهازي"
    };

    /**
     * أصول النغمات الحقيقية في assets بترتيب المعرّفات؛ null لصوت النظام (يُقرأ من RingtoneManager)
     * وللصامت (لا تشغيل أصلاً).
     */
    public static final String[] TONE_ASSETS = {
        null,
        "tones/tone_ting_bell.ogg",
        "tones/tone_train_chime.ogg",
        "tones/tone_agogo_bell.ogg",
        "tones/tone_time_signal.ogg",
        "tones/tone_beep.ogg",
        null,
        null
    }; // المخصص: ملف محلي لا أصل في assets

    public static int sanitizeTone(int tone) {
        return tone < 0 || tone >= TONE_COUNT ? DEFAULT_TONE : tone;
    }

    public static String toneNameAr(int tone) {
        return TONE_NAMES_AR[sanitizeTone(tone)];
    }

    /** مسار الأصل لنغمة، أو null لصوت النظام/الصامت. */
    public static String toneAsset(int tone) {
        return TONE_ASSETS[sanitizeTone(tone)];
    }

    public static int sanitizeVolume(int volume) {
        return Math.max(0, Math.min(100, volume));
    }

    /**
     * كسب التشغيل من مستوى 0..100: تربيعي كـ SoundLogic.levelToGain حتى تكون الدرجات الدنيا مسموعة
     * التدرج، و100 = كامل المستوى.
     */
    public static float volumeGain(int volume) {
        double x = sanitizeVolume(volume) / 100.0;
        return (float) (x * x);
    }

    // ---------- الاهتزاز ----------

    public static final int VIBRATE_NONE = 0;
    public static final int VIBRATE_LIGHT = 1;
    public static final int VIBRATE_DOUBLE = 2;
    public static final int VIBRATE_STRONG = 3;
    public static final int VIBRATE_COUNT = 4;

    /** الافتراضي بلا اهتزاز: القناة القديمة لم تهتز افتراضياً. */
    public static final int DEFAULT_VIBRATE = VIBRATE_NONE;

    /** أسماء أنماط الاهتزاز بالعربية (مفاتيح I18n). */
    public static final String[] VIBRATE_NAMES_AR = {
        "بدون اهتزاز", "اهتزاز خفيف", "اهتزاز مزدوج", "اهتزاز قوي"
    };

    public static int sanitizeVibrate(int pattern) {
        return pattern < 0 || pattern >= VIBRATE_COUNT ? DEFAULT_VIBRATE : pattern;
    }

    public static String vibrateNameAr(int pattern) {
        return VIBRATE_NAMES_AR[sanitizeVibrate(pattern)];
    }

    /**
     * نمط اهتزاز (انتظار/اهتزاز بالمللي ثانية بالتناوب، بصيغة VibrationEffect.createWaveform) أو
     * null لبلا اهتزاز.
     */
    public static long[] vibrationPattern(int pattern) {
        switch (sanitizeVibrate(pattern)) {
            case VIBRATE_LIGHT:
                return new long[] {0, 120};
            case VIBRATE_DOUBLE:
                return new long[] {0, 150, 120, 150};
            case VIBRATE_STRONG:
                return new long[] {0, 400, 150, 400};
            default:
                return null;
        }
    }

    // ---------- قرار التنبيه: صامت/اهتزاز/عدم إزعاج ----------

    // قيم تعكس AudioManager حتى يمرّرها ReminderAlert كما هي.
    public static final int RINGER_SILENT = 0;
    public static final int RINGER_VIBRATE = 1;
    public static final int RINGER_NORMAL = 2;
    // قيم تعكس NotificationManager.INTERRUPTION_FILTER_*.
    public static final int FILTER_UNKNOWN = 0;
    public static final int FILTER_ALL = 1;

    public static final int ALERT_NONE = 0;
    public static final int ALERT_SOUND = 1;
    public static final int ALERT_VIBRATE = 2;
    public static final int ALERT_SOUND_AND_VIBRATE = 3;

    /**
     * ما يفعله تنبيه تذكير فعلي (لا معاينة): «عدم الإزعاج» يكتم الصوت والاهتزاز معاً ما لم تكن
     * القناة مخوّلة بتجاوزه من إعدادات النظام؛ الوضع الصامت يكتم الاثنين؛ وضع الاهتزاز يكتم الصوت
     * ويبقي اهتزاز النمط المختار؛ والنغمة الصامتة أو مستوى صفر لا صوت لهما أبداً. filterUnknown
     * يُعامل كالسماح (النظام لم يعلن كتماً) حتى لا يصمت تذكير بلا سبب.
     */
    public static int alertDecision(
            int tone,
            int volume,
            int vibrate,
            int ringerMode,
            int interruptionFilter,
            boolean channelBypassesDnd) {
        boolean dnd = interruptionFilter != FILTER_ALL && interruptionFilter != FILTER_UNKNOWN;
        if (dnd && !channelBypassesDnd) return ALERT_NONE;
        if (ringerMode == RINGER_SILENT) return ALERT_NONE;
        boolean sound =
                sanitizeTone(tone) != TONE_SILENT
                        && sanitizeVolume(volume) > 0
                        && ringerMode == RINGER_NORMAL;
        boolean buzz = sanitizeVibrate(vibrate) != VIBRATE_NONE;
        if (sound && buzz) return ALERT_SOUND_AND_VIBRATE;
        if (sound) return ALERT_SOUND;
        if (buzz) return ALERT_VIBRATE;
        return ALERT_NONE;
    }

    public static boolean decisionPlaysSound(int decision) {
        return decision == ALERT_SOUND || decision == ALERT_SOUND_AND_VIBRATE;
    }

    public static boolean decisionVibrates(int decision) {
        return decision == ALERT_VIBRATE || decision == ALERT_SOUND_AND_VIBRATE;
    }

    // ---------- الغفوة المرنة ----------

    public static final int SNOOZE_10_MIN = 0;
    public static final int SNOOZE_1_HOUR = 1;
    public static final int SNOOZE_TOMORROW_MORNING = 2;
    public static final int SNOOZE_COUNT = 3;

    /** ساعة «غداً صباحاً» بالتوقيت المحلي. */
    public static final int MORNING_HOUR = 8;

    /** تسميات خيارات الغفوة بالعربية (مفاتيح I18n) بترتيبها. */
    public static final String[] SNOOZE_NAMES_AR = {"غفوة 10 دقائق", "غفوة ساعة", "غداً صباحاً"};

    public static int sanitizeSnooze(int option) {
        return option < 0 || option >= SNOOZE_COUNT ? SNOOZE_1_HOUR : option;
    }

    public static String snoozeNameAr(int option) {
        return SNOOZE_NAMES_AR[sanitizeSnooze(option)];
    }

    /**
     * لحظة التذكير بعد الغفوة. الأساس الأحدث من الآن ووقت التذكير الأصلي: من الإشعار (الوقت مضى)
     * تُحسب المدة من الآن، ومن داخل التطبيق قبل الموعد تؤجّل الموعد نفسه فلا تتقدّم الغفوة به
     * أبداً. «غداً صباحاً» = 08:00 محلياً في اليوم التالي ليوم الأساس (حرفياً غداً ولو كان الأساس
     * بعد منتصف الليل بقليل)، وتُحسب بتقويم المنطقة الزمنية فيصحّ عبور منتصف الليل وتبدّل التوقيت
     * الصيفي.
     */
    public static long snoozeTarget(int option, long now, long reminderAt, TimeZone zone) {
        long base = Math.max(now, reminderAt);
        switch (sanitizeSnooze(option)) {
            case SNOOZE_10_MIN:
                return base + 10L * 60000L;
            case SNOOZE_TOMORROW_MORNING:
                Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
                cal.setTimeInMillis(base);
                cal.add(Calendar.DAY_OF_MONTH, 1);
                cal.set(Calendar.HOUR_OF_DAY, MORNING_HOUR);
                cal.set(Calendar.MINUTE, 0);
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
                return cal.getTimeInMillis();
            case SNOOZE_1_HOUR:
            default:
                return base + 3600000L;
        }
    }

    // ---------- حفظ الغفوة مربوطة بالأصل ----------

    /**
     * ترميز غفوة محفوظة: "until|baseReminderAt". الربط بالأصل يجعل تعديل وقت التذكير أو إلغاءه يبطل
     * الغفوة تلقائياً بدل أن تطغى على وقت جديد اختاره المستخدم قصداً.
     */
    public static String encodeSnooze(long until, long baseReminderAt) {
        return until + "|" + baseReminderAt;
    }

    /** فكّ غفوة محفوظة إلى {until, base} أو null لأي تلف/غياب. */
    public static long[] decodeSnooze(String encoded) {
        if (encoded == null) return null;
        int cut = encoded.indexOf('|');
        if (cut <= 0 || cut == encoded.length() - 1) return null;
        try {
            long until = Long.parseLong(encoded.substring(0, cut));
            long base = Long.parseLong(encoded.substring(cut + 1));
            if (until <= 0 || base <= 0) return null;
            return new long[] {until, base};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * لحظة التذكير الفعلية للجدولة: الغفوة إن كانت مستقبلية ومربوطة بوقت التذكير الحالي نفسه، وإلا
     * وقت التذكير الأصلي. غفوة مضت (رنّت أو فاتت أثناء إطفاء) لا تُحيى من جديد.
     */
    public static long effectiveReminderAt(long reminderAt, String encodedSnooze, long now) {
        long[] snooze = decodeSnooze(encodedSnooze);
        if (snooze != null && snooze[1] == reminderAt && snooze[0] > now) {
            return snooze[0];
        }
        return reminderAt;
    }

    /**
     * هل الغفوة المحفوظة ميتة وتستحق التنظيف؟ مربوطة بوقت لم يعد وقت التذكير، أو مضت لحظتها. غياب
     * الغفوة ليس موتاً.
     */
    public static boolean snoozeStale(long reminderAt, String encodedSnooze, long now) {
        if (encodedSnooze == null) return false;
        long[] snooze = decodeSnooze(encodedSnooze);
        if (snooze == null) return true;
        return snooze[1] != reminderAt || snooze[0] <= now;
    }
}
