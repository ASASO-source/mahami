package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * حفظ محلي لإعدادات توقيت التذكير (0.6.25) وحالة سلسلة التكرار/ التأجيل لكل مهمة. ملف
 * SharedPreferences خاص بهذه الميزة على نمط تفضيل التذكير الدقيق في ReminderScheduler: لا يدخل
 * المزامنة ولا النسخة الاحتياطية، ولا يلمس AppPrefs. اختيار التنبيه المبكر لكل مهمة وحده يُحفظ مع
 * المهمة (Task.reminderAdvanceMinutes) ويُزامَن اختيارياً؛ أما الافتراضي العام والتكرار والهدوء فهي
 * تفضيلات جهاز محلية.
 *
 * <p>حالة السلسلة تُحفظ بـ commit حتى تصمد بعد موت العملية وإعادة الإقلاع: baseReminderAt يربط
 * الحالة بموعد التذكير الذي بدأت منه، فأي تغيير للموعد (غفوة/تعديل) يُبطلها تلقائياً عند أول جدولة،
 * ولا تستمر سلسلة لمهمة تغيّر موعدها أو أُكملت أو حُذفت.
 */
public final class ReminderTimingStore {
    private ReminderTimingStore() {}

    private static final String PREFS_FILE = "reminder_timing_v625";
    private static final String KEY_DEFAULT_ADVANCE = "default_advance_min";
    private static final String KEY_REPEAT_INTERVAL = "repeat_interval_min";
    private static final String KEY_REPEAT_MAX = "repeat_max_count";
    private static final String KEY_QUIET_ENABLED = "quiet_enabled";
    private static final String KEY_QUIET_START = "quiet_start_min";
    private static final String KEY_QUIET_END = "quiet_end_min";
    private static final String KEY_QUIET_MODE = "quiet_mode";
    private static final String STATE_PREFIX = "state.";

    /** نوع التنبيه المؤجل بسبب الهدوء. */
    public static final int DEFERRED_NONE = 0;

    public static final int DEFERRED_MAIN = 1;
    public static final int DEFERRED_EARLY = 2;

    /** حالة سلسلة مهمة واحدة: تكرار جارٍ و/أو تنبيه مؤجل للهدوء. */
    public static final class State {
        public long baseReminderAt;
        public int repeatsDone;
        public long nextRepeatAt;
        public long deferredAt;
        public int deferredKind;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
    }

    // ---------- إعدادات عامة (افتراضيات لا تغيّر سلوكاً قائماً) ----------

    public static int defaultAdvanceMinutes(Context context) {
        return ReminderTimingLogic.sanitizeDefaultAdvance(
                prefs(context).getInt(KEY_DEFAULT_ADVANCE, 0));
    }

    public static void setDefaultAdvanceMinutes(Context context, int minutes) {
        prefs(context)
                .edit()
                .putInt(KEY_DEFAULT_ADVANCE, ReminderTimingLogic.sanitizeDefaultAdvance(minutes))
                .commit();
    }

    /** فاصل التكرار بالدقائق؛ 0 = متوقف (الافتراضي). */
    public static int repeatIntervalMinutes(Context context) {
        return ReminderTimingLogic.sanitizeRepeatInterval(
                prefs(context).getInt(KEY_REPEAT_INTERVAL, 0));
    }

    public static void setRepeatIntervalMinutes(Context context, int minutes) {
        prefs(context)
                .edit()
                .putInt(KEY_REPEAT_INTERVAL, ReminderTimingLogic.sanitizeRepeatInterval(minutes))
                .commit();
    }

    public static int repeatMaxCount(Context context) {
        return ReminderTimingLogic.sanitizeRepeatMax(
                prefs(context).getInt(KEY_REPEAT_MAX, ReminderTimingLogic.DEFAULT_REPEAT_MAX));
    }

    public static void setRepeatMaxCount(Context context, int count) {
        prefs(context)
                .edit()
                .putInt(KEY_REPEAT_MAX, ReminderTimingLogic.sanitizeRepeatMax(count))
                .commit();
    }

    public static boolean quietEnabled(Context context) {
        return prefs(context).getBoolean(KEY_QUIET_ENABLED, false);
    }

    public static void setQuietEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_QUIET_ENABLED, enabled).commit();
    }

    public static int quietStartMinute(Context context) {
        return QuietHoursLogic.sanitizeMinuteOfDay(
                prefs(context).getInt(KEY_QUIET_START, QuietHoursLogic.DEFAULT_START_MINUTE),
                QuietHoursLogic.DEFAULT_START_MINUTE);
    }

    public static int quietEndMinute(Context context) {
        return QuietHoursLogic.sanitizeMinuteOfDay(
                prefs(context).getInt(KEY_QUIET_END, QuietHoursLogic.DEFAULT_END_MINUTE),
                QuietHoursLogic.DEFAULT_END_MINUTE);
    }

    public static void setQuietStartMinute(Context context, int minute) {
        prefs(context)
                .edit()
                .putInt(
                        KEY_QUIET_START,
                        QuietHoursLogic.sanitizeMinuteOfDay(
                                minute, QuietHoursLogic.DEFAULT_START_MINUTE))
                .commit();
    }

    public static void setQuietEndMinute(Context context, int minute) {
        prefs(context)
                .edit()
                .putInt(
                        KEY_QUIET_END,
                        QuietHoursLogic.sanitizeMinuteOfDay(
                                minute, QuietHoursLogic.DEFAULT_END_MINUTE))
                .commit();
    }

    public static int quietMode(Context context) {
        int mode = prefs(context).getInt(KEY_QUIET_MODE, QuietHoursLogic.MODE_DEFER);
        return mode == QuietHoursLogic.MODE_SILENT
                ? QuietHoursLogic.MODE_SILENT
                : QuietHoursLogic.MODE_DEFER;
    }

    public static void setQuietMode(Context context, int mode) {
        prefs(context)
                .edit()
                .putInt(
                        KEY_QUIET_MODE,
                        mode == QuietHoursLogic.MODE_SILENT
                                ? QuietHoursLogic.MODE_SILENT
                                : QuietHoursLogic.MODE_DEFER)
                .commit();
    }

    // ---------- حالة سلسلة لكل مهمة ----------

    private static String key(String uuid, String field) {
        return STATE_PREFIX + uuid + "." + field;
    }

    /** حالة المهمة أو null إن لا سلسلة ولا تأجيل لها. */
    public static State loadState(Context context, String uuid) {
        if (uuid == null) return null;
        SharedPreferences p = prefs(context);
        long base = p.getLong(key(uuid, "base"), 0);
        if (base <= 0) return null;
        State s = new State();
        s.baseReminderAt = base;
        s.repeatsDone = Math.max(0, p.getInt(key(uuid, "done"), 0));
        s.nextRepeatAt = p.getLong(key(uuid, "next"), 0);
        s.deferredAt = p.getLong(key(uuid, "deferredAt"), 0);
        s.deferredKind = p.getInt(key(uuid, "deferredKind"), DEFERRED_NONE);
        return s;
    }

    public static void saveState(Context context, String uuid, State s) {
        if (uuid == null || s == null) return;
        prefs(context)
                .edit()
                .putLong(key(uuid, "base"), s.baseReminderAt)
                .putInt(key(uuid, "done"), Math.max(0, s.repeatsDone))
                .putLong(key(uuid, "next"), s.nextRepeatAt)
                .putLong(key(uuid, "deferredAt"), s.deferredAt)
                .putInt(key(uuid, "deferredKind"), s.deferredKind)
                .commit();
    }

    public static void clearState(Context context, String uuid) {
        if (uuid == null) return;
        prefs(context)
                .edit()
                .remove(key(uuid, "base"))
                .remove(key(uuid, "done"))
                .remove(key(uuid, "next"))
                .remove(key(uuid, "deferredAt"))
                .remove(key(uuid, "deferredKind"))
                .commit();
    }

    /**
     * حالات كل المهام ذات السلسلة دفعة واحدة (uuid إلى حالة)، لتعريف «اليوم» (TodayLogic عبر
     * TaskDb): تكرار قادم اليوم أو تنبيه مؤجل لليوم يُظهر مهمته مرة واحدة، والربط بالموعد الأصلي
     * يتحقق منه التقييم نفسه.
     */
    public static Map<String, State> statesByUuid(Context context) {
        Map<String, State> out = new java.util.HashMap<>();
        for (String uuid : stateUuids(context)) {
            State state = loadState(context, uuid);
            if (state != null) out.put(uuid, state);
        }
        return out;
    }

    /**
     * معرّفات المهام ذات حالة محفوظة (تكرار/تأجيل)، لإعادة تسليحها بعد الإقلاع حتى إن مضى موعد
     * تذكيرها الأصلي فلا تظهر في مهام التذكيرات المستقبلية.
     */
    public static List<String> stateUuids(Context context) {
        List<String> out = new ArrayList<>();
        Map<String, ?> all = prefs(context).getAll();
        for (String k : all.keySet()) {
            if (k.startsWith(STATE_PREFIX) && k.endsWith(".base")) {
                String uuid = k.substring(STATE_PREFIX.length(), k.length() - ".base".length());
                if (!uuid.isEmpty() && !out.contains(uuid)) out.add(uuid);
            }
        }
        return out;
    }
}
