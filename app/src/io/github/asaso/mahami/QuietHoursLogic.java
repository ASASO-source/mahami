package io.github.asaso.mahami;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * منطق نقي لساعات الهدوء (0.6.25): نافذة يومية يختار المستخدم بدايتها ونهايتها (قد تعبر منتصف الليل
 * مثل 22:00–07:00) لا تُزعج فيها التذكيرات، باستثناء المهام العالية الأولوية التي تنبّه طبيعياً
 * دائماً. بلا أي اعتماد على Android حتى يُختبر على JVM (V0625ReminderTimingTest)؛ الحفظ في
 * ReminderTimingStore والتطبيق في ReminderReceiver/ReminderScheduler.
 *
 * <p>قواعد دقيقة: - البداية شاملة والنهاية غير شاملة: عند 22:00 تماماً يبدأ الهدوء، وعند 07:00
 * تماماً ينتهي ويعود التنبيه طبيعياً. - بداية تساوي النهاية تعني نافذة فارغة (لا هدوء) حتى مع تفعيل
 * الخيار، فلا يُحبس المستخدم في هدوء دائم بالخطأ. - لبقية المهام اختيار واضح: تأجيل صامت حتى نهاية
 * الهدوء، أو إشعار فوري بلا صوت ولا اهتزاز. - التذكير المتكرر يتوقف مؤقتاً أثناء الهدوء (لغير
 * العالية) في الوضعين معاً ويستأنف عند نهاية الهدوء، فلا تُستنفد مراته صامتاً أثناء النوم ولا يرنّ
 * في منتصفه.
 */
public final class QuietHoursLogic {
    private QuietHoursLogic() {}

    /** تأجيل التنبيه صامتاً حتى نهاية الهدوء (الافتراضي). */
    public static final int MODE_DEFER = 0;

    /** إشعار فوري بلا صوت ولا اهتزاز أثناء الهدوء. */
    public static final int MODE_SILENT = 1;

    // قرارات التنبيه عند لحظة الرنين
    public static final int DECISION_NORMAL = 0;
    public static final int DECISION_SILENT = 1;
    public static final int DECISION_DEFER = 2;

    /** أولوية عالية (Task.priority) مستثناة من الهدوء دائماً. */
    public static final int HIGH_PRIORITY = 2;

    public static final int DEFAULT_START_MINUTE = 22 * 60;
    public static final int DEFAULT_END_MINUTE = 7 * 60;

    /** تطبيع دقيقة من اليوم واردة من أي مصدر إلى 0..1439. */
    public static int sanitizeMinuteOfDay(int minute, int fallback) {
        if (minute < 0 || minute >= 1440) return fallback;
        return minute;
    }

    /**
     * هل الدقيقة داخل الهدوء؟ بداية شاملة ونهاية غير شاملة، ونافذة عابرة منتصف الليل حين البداية
     * بعد النهاية، وبداية تساوي النهاية = لا هدوء أبداً.
     */
    public static boolean isQuietMinute(int minuteOfDay, int startMinute, int endMinute) {
        int minute = sanitizeMinuteOfDay(minuteOfDay, -1);
        if (minute < 0) return false;
        int start = sanitizeMinuteOfDay(startMinute, DEFAULT_START_MINUTE);
        int end = sanitizeMinuteOfDay(endMinute, DEFAULT_END_MINUTE);
        if (start == end) return false;
        if (start < end) return minute >= start && minute < end;
        return minute >= start || minute < end;
    }

    /** هل اللحظة داخل الهدوء بتوقيت المنطقة المعطاة؟ */
    public static boolean isQuietAt(long epochMs, int startMinute, int endMinute, TimeZone zone) {
        if (epochMs <= 0) return false;
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(epochMs);
        int minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        return isQuietMinute(minute, startMinute, endMinute);
    }

    /**
     * قرار التنبيه: طبيعي خارج الهدوء أو للعالية الأولوية أو عند إيقاف الخيار؛ وداخل الهدوء لغير
     * العالية بحسب الوضع المختار.
     */
    public static int decision(boolean enabled, int priority, boolean quiet, int mode) {
        if (!enabled || !quiet || priority >= HIGH_PRIORITY) {
            return DECISION_NORMAL;
        }
        return mode == MODE_SILENT ? DECISION_SILENT : DECISION_DEFER;
    }

    /**
     * لحظة نهاية الهدوء الجارية (epoch-ms) إن كانت اللحظة داخل الهدوء، وإلا 0. النهاية عند الدقيقة
     * المختارة تماماً بصفر ثوانٍ، اليوم أو غداً بحسب العبور، مع احترام التوقيت الصيفي عبر Calendar.
     */
    public static long quietEndAt(long epochMs, int startMinute, int endMinute, TimeZone zone) {
        if (!isQuietAt(epochMs, startMinute, endMinute, zone)) return 0;
        int end = sanitizeMinuteOfDay(endMinute, DEFAULT_END_MINUTE);
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(epochMs);
        cal.set(Calendar.HOUR_OF_DAY, end / 60);
        cal.set(Calendar.MINUTE, end % 60);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= epochMs) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return cal.getTimeInMillis();
    }

    /**
     * ضبط لحظة تكرار مرشحة: إن وقعت داخل الهدوء لغير العالية أُجّلت لنهاية الهدوء (إيقاف مؤقت لا
     * استنفاد)، وإلا بقيت كما هي. العالية لا تتأثر أبداً.
     */
    public static long adjustRepeatAt(
            long candidateMs,
            boolean enabled,
            int priority,
            int startMinute,
            int endMinute,
            TimeZone zone) {
        if (candidateMs <= 0 || !enabled || priority >= HIGH_PRIORITY) {
            return candidateMs;
        }
        long end = quietEndAt(candidateMs, startMinute, endMinute, zone);
        return end > 0 ? end : candidateMs;
    }
}
