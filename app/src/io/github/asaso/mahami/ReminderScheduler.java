package io.github.asaso.mahami;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/**
 * جدولة تذكيرات المهام. الافتراضي (والسلوك القائم) منبّه غير دقيق setAndAllowWhileIdle دون أي إذن
 * خاص، وقد يتأخر قليلاً مع توفير الطاقة الشديد — موضّح للمستخدم في الإعدادات والمساعدة.
 *
 * <p>6.2-beta: خيار اختياري «تذكير دقيق بالساعة» (متوقف افتراضياً، ReminderLogic) يبدّل إلى
 * setExactAndAllowWhileIdle فقط إن فعّله المستخدم وكان الإذن ممنوحاً (أندرويد 12+؛ قبله لا إذن
 * خاص). إن غاب الإذن أو سُحب بين الفحص والجدولة رجعنا لغير الدقيق بصدق دون إسقاط التذكير. كل
 * المسارات تمر هنا: الجدولة العادية، الغفوة ساعة، النسخة التالية من المتكررة (عبر
 * TaskActions.refreshSystem)، وإعادة الجدولة بعد الإقلاع/المزامنة — فيسري القرار نفسه عليها كلها.
 *
 * <p>التفضيل في SharedPreferences خاصة بهذا الملف (لا AppPrefs) حتى يبقى نطاق الميزة محصوراً؛ لا
 * يدخل المزامنة ولا النسخة الاحتياطية.
 */
public final class ReminderScheduler {
    private ReminderScheduler() {}

    public static final String ACTION_REMIND = "io.github.asaso.mahami.ACTION_REMIND";
    public static final String ACTION_COMPLETE = "io.github.asaso.mahami.ACTION_COMPLETE";
    public static final String ACTION_SNOOZE = "io.github.asaso.mahami.ACTION_SNOOZE";
    // 0.6.25 غفوة مرنة: إجراء مستقل لعشر دقائق (هوية PendingIntent
    // لا تشمل extras، فلا يكفي تمرير المدة في extra)؛ ACTION_SNOOZE
    // يبقى غفوة الساعة كما كان لإشعارات قائمة قبل التحديث.
    public static final String ACTION_SNOOZE_10MIN = "io.github.asaso.mahami.ACTION_SNOOZE_10MIN";
    // 0.6.25: إجراءات منفصلة حتى لا تتصادم PendingIntents (هويتها
    // لا تشمل extras): تنبيه مبكر إضافي، تكرار إن لم يستجب، وتنبيه
    // مؤجل لنهاية ساعات الهدوء.
    public static final String ACTION_REMIND_EARLY = "io.github.asaso.mahami.ACTION_REMIND_EARLY";
    public static final String ACTION_REMIND_REPEAT = "io.github.asaso.mahami.ACTION_REMIND_REPEAT";
    public static final String ACTION_REMIND_DEFERRED = "io.github.asaso.mahami.ACTION_REMIND_DEFERRED";
    // 0.6.25 (تجميع الإشعارات): سحب إشعار عضو من المجموعة أو
    // سحب الملخص نفسه، لتحديث عدّ الملخص دون بعث ملخص مسحوب.
    public static final String ACTION_DISMISSED = "io.github.asaso.mahami.ACTION_REMINDER_DISMISSED";
    public static final String ACTION_SUMMARY_DISMISSED =
            "io.github.asaso.mahami.ACTION_REMINDER_SUMMARY_DISMISSED";
    public static final String EXTRA_UUID = "task_uuid";

    private static final String PREFS_FILE = "reminder_prefs_v62";
    private static final String KEY_EXACT_ENABLED = "exact_reminders_enabled";
    // 0.6.25: غفوة كل مهمة محلياً "snooze_<uuid>" بصيغة
    // ReminderSoundLogic.encodeSnooze (حتى|الأصل)؛ لا تُزامَن ولا
    // تكتب فوق reminder_at فلا تنزاح المتكررة التالية.
    private static final String KEY_SNOOZE_PREFIX = "snooze_";

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
    }

    /** هل فعّل المستخدم خيار التذكير الدقيق؟ (متوقف افتراضياً) */
    public static boolean isExactEnabled(Context context) {
        return prefs(context).getBoolean(KEY_EXACT_ENABLED, ReminderLogic.DEFAULT_ENABLED);
    }

    /**
     * حفظ الخيار وإعادة جدولة كل التذكيرات المستقبلية فوراً بالمسار الجديد، حتى لا تبقى منبّهات
     * مسلّحة بالوضع القديم. commit لا apply: قرار المستخدم يجب أن يصمد إن قُتلت العملية بعده
     * مباشرة.
     */
    public static void setExactEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_EXACT_ENABLED, enabled).commit();
        rescheduleAll(context);
    }

    /**
     * هل المنبّه الدقيق مسموح الآن؟ قبل أندرويد 12 لا إذن خاص أصلاً فالجواب نعم؛ ومن 12 فأحدث نسأل
     * النظام كل مرة (الإذن قابل للسحب في أي لحظة، فلا تخزين مؤقت للحالة).
     */
    public static boolean exactPermissionGranted(Context context) {
        if (!ReminderLogic.permissionRequired(Build.VERSION.SDK_INT)) {
            return true;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /** حالة العرض الحالية للإعدادات (ReminderLogic.STATE_*). */
    public static int exactState(Context context) {
        return ReminderLogic.statusCode(
                isExactEnabled(context), Build.VERSION.SDK_INT, exactPermissionGranted(context));
    }

    /** نص حالة عربي صادق لما يحدث فعلياً الآن. */
    public static String exactStatusText(Context context) {
        return ReminderLogic.statusTextArabic(
                isExactEnabled(context), Build.VERSION.SDK_INT, exactPermissionGranted(context));
    }

    /** هل يلزم عرض زر منح الإذن من إعدادات النظام؟ */
    public static boolean needsExactPermission(Context context) {
        return ReminderLogic.needsPermissionRequest(
                isExactEnabled(context), Build.VERSION.SDK_INT, exactPermissionGranted(context));
    }

    /**
     * Intent صفحة «المنبّهات والتذكيرات» في إعدادات النظام لحزمتنا. يُفتح بفعل صريح من المستخدم فقط
     * (زر/حوار في الإعدادات)، ولا يُستدعى إلا على أندرويد 12+ حيث توجد الصفحة والإذن.
     */
    public static Intent exactAlarmSettingsIntent(Context context) {
        Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
        intent.setData(Uri.parse("package:" + context.getPackageName()));
        return intent;
    }

    private static PendingIntent pending(Context context, String action, String uuid) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction(action);
        intent.putExtra(EXTRA_UUID, uuid);
        // data فريد لكل مهمة+إجراء حتى لا تتصادم PendingIntents
        intent.setData(Uri.parse("mahami://reminder/" + action + "/" + uuid));
        return PendingIntent.getBroadcast(
                context,
                (action + uuid).hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** تسليح منبّه واحد بمسار الدقة نفسه لكل أنواع التذكير. */
    private static void setAlarm(
            Context context, AlarmManager am, long when, PendingIntent operation) {
        boolean exact =
                ReminderLogic.useExactAlarm(
                        isExactEnabled(context),
                        Build.VERSION.SDK_INT,
                        !ReminderLogic.permissionRequired(Build.VERSION.SDK_INT)
                                || am.canScheduleExactAlarms());
        if (exact) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, operation);
                return;
            } catch (SecurityException revoked) {
                // سُحب الإذن بين الفحص والجدولة: لا نسقط التذكير،
                // نكمل بالمسار غير الدقيق أدناه.
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, operation);
    }

    /** إلغاء منبّهات المهمة الأربعة دون مسح حالة السلسلة المحفوظة. */
    private static void cancelAlarms(Context context, String uuid) {
        if (uuid == null) return;
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(pending(context, ACTION_REMIND, uuid));
        am.cancel(pending(context, ACTION_REMIND_EARLY, uuid));
        am.cancel(pending(context, ACTION_REMIND_REPEAT, uuid));
        am.cancel(pending(context, ACTION_REMIND_DEFERRED, uuid));
    }

    /**
     * جدولة تذكير مهمة: تذكير الموعد كما كان، وتنبيه مبكر إضافي قبله إن اختير (للمهمة أو افتراضياً
     * عاماً)، وإعادة تسليح سلسلة تكرار/تأجيل هدوء قائمة إن طابقت الموعد الحالي — فتصمد بعد موت
     * العملية والإقلاع والمزامنة. تغيير الموعد (غفوة/ تعديل) يُبطل السلسلة القديمة، والإكمال/الحذف
     * ينهيها.
     */
    public static void schedule(Context context, Task task) {
        if (task == null || task.uuid == null) return;
        cancelAlarms(context, task.uuid);
        ReminderTimingStore.State state = ReminderTimingStore.loadState(context, task.uuid);
        if (task.deleted || task.done || task.reminderAt <= 0) {
            if (state != null) {
                ReminderTimingStore.clearState(context, task.uuid);
            }
            clearSnooze(context, task.uuid);
            return;
        }
        if (state != null && state.baseReminderAt != task.reminderAt) {
            // موعد جديد (تعديل): سلسلة الموعد القديم انتهت.
            ReminderTimingStore.clearState(context, task.uuid);
            state = null;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long now = System.currentTimeMillis();
        // 0.6.25 غفوة مرنة: لحظة التذكير الفعلية هي الغفوة
        // المستقبلية المربوطة بالموعد الحالي إن وجدت، وإلا الموعد
        // نفسه؛ reminder_at لا يتغيّر أبداً بالغفوة.
        String encodedSnooze = encodedSnooze(context, task.uuid);
        if (ReminderSoundLogic.snoozeStale(task.reminderAt, encodedSnooze, now)) {
            // غفوة رنّت اليوم وربطها سليم تبقى حتى نهاية
            // اليوم سجلاً لسبب ظهورها في «اليوم»
            // (TodayLogic) فلا تغادره بعد رنينها؛ لا
            // تُسلَّح من جديد لأن effectiveReminderAt
            // يتجاهل الماضي، وتُنظَّف في أول جدولة غداً
            // أو عند تعديل الموعد/الإكمال/الحذف.
            long[] decoded = ReminderSoundLogic.decodeSnooze(encodedSnooze);
            boolean firedToday =
                    decoded != null
                            && decoded[1] == task.reminderAt
                            && TodayLogic.isSameLocalDay(decoded[0], now, TimeZone.getDefault());
            if (!firedToday) {
                clearSnooze(context, task.uuid);
                encodedSnooze = null;
            }
        }
        long effectiveAt =
                ReminderSoundLogic.effectiveReminderAt(task.reminderAt, encodedSnooze, now);
        boolean snoozed = effectiveAt != task.reminderAt;
        if (snoozed && state != null) {
            // الغفوة استجابة صريحة: سلسلة تكرار/تأجيل الموعد
            // الأصلي تتوقف، والتنبيه القادم هو الغفوة وحدها.
            ReminderTimingStore.clearState(context, task.uuid);
            state = null;
        }
        if (effectiveAt > now) {
            setAlarm(context, am, effectiveAt, pending(context, ACTION_REMIND, task.uuid));
            if (!snoozed) {
                int advance =
                        ReminderTimingLogic.effectiveAdvanceMinutes(
                                task.reminderAdvanceMinutes,
                                ReminderTimingStore.defaultAdvanceMinutes(context));
                long earlyAt = ReminderTimingLogic.earlyFireAt(task.reminderAt, advance);
                // مبكر مضى وقته لا يُطلق متأخراً؛ تذكير الموعد قادم.
                // ومع غفوة قائمة لا مبكر: الغفوة أجّلت التنبيه قصداً.
                if (earlyAt > now) {
                    setAlarm(
                            context, am, earlyAt, pending(context, ACTION_REMIND_EARLY, task.uuid));
                }
            }
        }
        if (state == null) return;
        if (state.deferredAt > 0 && state.deferredKind != ReminderTimingStore.DEFERRED_NONE) {
            // مؤجل هدوء قائم: يُسلَّح في وقته، وإن فات أثناء إغلاق
            // الجهاز/إيقاف الهدوء رنّ قريباً والمستقبِل يعيد فحص
            // الهدوء قبل العرض فلا إزعاج داخلها.
            long when = state.deferredAt > now ? state.deferredAt : now + 5000L;
            setAlarm(context, am, when, pending(context, ACTION_REMIND_DEFERRED, task.uuid));
        }
        if (state.nextRepeatAt > 0) {
            int interval = ReminderTimingStore.repeatIntervalMinutes(context);
            int max = ReminderTimingStore.repeatMaxCount(context);
            if (!ReminderTimingLogic.shouldRepeat(
                    task.done, task.deleted, false, interval, state.repeatsDone, max)) {
                // أُوقف التكرار أو استُنفد حده: لا إعادة إحياء.
                state.nextRepeatAt = 0;
                if (state.deferredAt > 0) {
                    ReminderTimingStore.saveState(context, task.uuid, state);
                } else {
                    ReminderTimingStore.clearState(context, task.uuid);
                }
            } else {
                long when = state.nextRepeatAt > now ? state.nextRepeatAt : now + 5000L;
                setAlarm(context, am, when, pending(context, ACTION_REMIND_REPEAT, task.uuid));
            }
        }
    }

    /** إلغاء كامل: المنبّهات الأربعة وحالة السلسلة والغفوة معاً. */
    public static void cancel(Context context, String uuid) {
        cancelAlarms(context, uuid);
        ReminderTimingStore.clearState(context, uuid);
        clearSnooze(context, uuid);
    }

    /**
     * استجابة المستخدم بفتح المهمة: يوقف التكرار ويلغي أي تنبيه مؤجل للهدوء، دون مساس بتذكير موعد
     * لم يحن بعد.
     */
    public static void acknowledge(Context context, String uuid) {
        if (uuid == null) return;
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pending(context, ACTION_REMIND_REPEAT, uuid));
            am.cancel(pending(context, ACTION_REMIND_DEFERRED, uuid));
        }
        ReminderTimingStore.clearState(context, uuid);
    }

    /**
     * إعادة جدولة كل التذكيرات (بعد إقلاع/مزامنة/استيراد/تغيّر إعدادات التوقيت): المستقبلية، وذوات
     * سلسلة تكرار/تأجيل قائمة ولو مضى موعدها الأصلي حتى لا تضيع بعد الإقلاع.
     */
    public static void rescheduleAll(Context context) {
        TaskDb db = new TaskDb(context);
        try {
            Set<String> handled = new HashSet<>();
            List<Task> tasks = db.tasksWithFutureReminders(System.currentTimeMillis());
            for (Task t : tasks) {
                schedule(context, t);
                if (t.uuid != null) handled.add(t.uuid);
            }
            for (String uuid : ReminderTimingStore.stateUuids(context)) {
                if (handled.contains(uuid)) continue;
                Task t = db.getByUuid(uuid);
                if (t == null) {
                    cancel(context, uuid);
                } else {
                    schedule(context, t);
                    handled.add(uuid);
                }
            }
            // 0.6.25: مهام مغفوة مضى موعدها الأصلي لا تظهر في
            // المستقبلية ولا في حالات السلسلة؛ غفوتها تصمد بعد
            // الإقلاع/المزامنة من هنا.
            for (String uuid : snoozeUuids(context)) {
                if (handled.contains(uuid)) continue;
                Task t = db.getByUuid(uuid);
                if (t == null) {
                    cancel(context, uuid);
                } else {
                    schedule(context, t);
                }
            }
        } finally {
            db.close();
        }
    }

    /**
     * بدء سلسلة التكرار بعد عرض تذكير الموعد (طبيعياً أو صامتاً أو مؤجلاً لنهاية الهدوء). بلا
     * فاصل/حدّ لا سلسلة أصلاً.
     */
    public static void onMainNotified(Context context, Task task, long notifiedAt) {
        int interval = ReminderTimingStore.repeatIntervalMinutes(context);
        int max = ReminderTimingStore.repeatMaxCount(context);
        long next = ReminderTimingLogic.nextRepeatAt(notifiedAt, interval, 0, max);
        if (next <= 0) {
            ReminderTimingStore.clearState(context, task.uuid);
            return;
        }
        ReminderTimingStore.State state = new ReminderTimingStore.State();
        state.baseReminderAt = task.reminderAt;
        state.repeatsDone = 0;
        state.nextRepeatAt =
                QuietHoursLogic.adjustRepeatAt(
                        next,
                        ReminderTimingStore.quietEnabled(context),
                        task.priority,
                        ReminderTimingStore.quietStartMinute(context),
                        ReminderTimingStore.quietEndMinute(context),
                        TimeZone.getDefault());
        ReminderTimingStore.saveState(context, task.uuid, state);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            setAlarm(
                    context,
                    am,
                    state.nextRepeatAt,
                    pending(context, ACTION_REMIND_REPEAT, task.uuid));
        }
    }

    /**
     * بعد عرض تكرار: عدّه، وجدولة التالي إن بقيت مرات، وإلا إنهاء السلسلة نهائياً. يعيد رقم التكرار
     * المعروض (1..الحد).
     */
    public static int onRepeatNotified(Context context, Task task, long notifiedAt) {
        ReminderTimingStore.State state = ReminderTimingStore.loadState(context, task.uuid);
        int done = state == null ? 1 : state.repeatsDone + 1;
        int interval = ReminderTimingStore.repeatIntervalMinutes(context);
        int max = ReminderTimingStore.repeatMaxCount(context);
        long next = ReminderTimingLogic.nextRepeatAt(notifiedAt, interval, done, max);
        if (next <= 0 || state == null) {
            ReminderTimingStore.clearState(context, task.uuid);
            return done;
        }
        state.repeatsDone = done;
        state.nextRepeatAt =
                QuietHoursLogic.adjustRepeatAt(
                        next,
                        ReminderTimingStore.quietEnabled(context),
                        task.priority,
                        ReminderTimingStore.quietStartMinute(context),
                        ReminderTimingStore.quietEndMinute(context),
                        TimeZone.getDefault());
        state.deferredAt = 0;
        state.deferredKind = ReminderTimingStore.DEFERRED_NONE;
        ReminderTimingStore.saveState(context, task.uuid, state);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            setAlarm(
                    context,
                    am,
                    state.nextRepeatAt,
                    pending(context, ACTION_REMIND_REPEAT, task.uuid));
        }
        return done;
    }

    /**
     * تأجيل تنبيه وقع داخل الهدوء إلى نهايتها (وضع التأجيل). المبكر الذي تنتهي الهدوء بعد موعده لا
     * يُؤجل: تذكير الموعد المؤجل للنهاية نفسها يكفي، فلا تنبيهان متطابقان.
     */
    public static boolean deferForQuietHours(
            Context context, Task task, int deferredKind, long now) {
        long end =
                QuietHoursLogic.quietEndAt(
                        now,
                        ReminderTimingStore.quietStartMinute(context),
                        ReminderTimingStore.quietEndMinute(context),
                        TimeZone.getDefault());
        if (end <= now) return false;
        if (deferredKind == ReminderTimingStore.DEFERRED_EARLY && end >= task.reminderAt) {
            return false;
        }
        ReminderTimingStore.State state = new ReminderTimingStore.State();
        state.baseReminderAt = task.reminderAt;
        state.deferredAt = end;
        state.deferredKind = deferredKind;
        ReminderTimingStore.saveState(context, task.uuid, state);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            setAlarm(context, am, end, pending(context, ACTION_REMIND_DEFERRED, task.uuid));
        }
        return true;
    }

    /**
     * إيقاف التكرار مؤقتاً أثناء الهدوء: يُرحَّل لنهايتها دون أن يُعرض أو يُحسب من مراته، فيستأنف
     * بعدها إن لم يستجب المستخدم.
     */
    public static void pauseRepeatForQuietHours(Context context, Task task, long now) {
        ReminderTimingStore.State state = ReminderTimingStore.loadState(context, task.uuid);
        if (state == null || state.baseReminderAt != task.reminderAt) return;
        long end =
                QuietHoursLogic.quietEndAt(
                        now,
                        ReminderTimingStore.quietStartMinute(context),
                        ReminderTimingStore.quietEndMinute(context),
                        TimeZone.getDefault());
        if (end <= now) return;
        state.nextRepeatAt = end;
        ReminderTimingStore.saveState(context, task.uuid, state);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            setAlarm(context, am, end, pending(context, ACTION_REMIND_REPEAT, task.uuid));
        }
    }

    // ---------- 0.6.25: غفوة مرنة ----------

    private static String encodedSnooze(Context context, String uuid) {
        if (uuid == null) return null;
        return prefs(context).getString(KEY_SNOOZE_PREFIX + uuid, null);
    }

    private static void clearSnooze(Context context, String uuid) {
        if (uuid == null) return;
        prefs(context).edit().remove(KEY_SNOOZE_PREFIX + uuid).apply();
    }

    private static java.util.List<String> snoozeUuids(Context context) {
        java.util.List<String> uuids = new java.util.ArrayList<>();
        for (String key : prefs(context).getAll().keySet()) {
            if (key.startsWith(KEY_SNOOZE_PREFIX) && key.length() > KEY_SNOOZE_PREFIX.length()) {
                uuids.add(key.substring(KEY_SNOOZE_PREFIX.length()));
            }
        }
        return uuids;
    }

    /**
     * كل الغفوات المحفوظة الصالحة الترميز: uuid إلى {حتى، الموعد الأصلي المربوطة به}. يقرأها تعريف
     * «اليوم» (TodayLogic عبر TaskDb) حتى تُظهر غفوة لحظتها اليوم مهمتها مرة واحدة؛ الربط بالأصل
     * يتحقق منه التقييم مقابل موعد المهمة الحالي، فالغفوة الميتة بتعديل الموعد لا تُظهر شيئاً.
     */
    public static java.util.Map<String, long[]> snoozeStates(Context context) {
        java.util.Map<String, long[]> out = new java.util.HashMap<>();
        for (String uuid : snoozeUuids(context)) {
            long[] decoded = ReminderSoundLogic.decodeSnooze(encodedSnooze(context, uuid));
            if (decoded != null) out.put(uuid, decoded);
        }
        return out;
    }

    /**
     * لحظة غفوة قائمة مستقبلية لمهمة (للعرض في حوار الغفوة)، أو 0 إن لا غفوة سارية مربوطة بموعدها
     * الحالي.
     */
    public static long snoozedUntil(Context context, Task task) {
        if (task == null || task.uuid == null) return 0;
        long now = System.currentTimeMillis();
        long effective =
                ReminderSoundLogic.effectiveReminderAt(
                        task.reminderAt, encodedSnooze(context, task.uuid), now);
        return effective != task.reminderAt && effective > now ? effective : 0;
    }

    /**
     * غفوة مرنة (ReminderSoundLogic.SNOOZE_*): يعيد جدولة تنبيه الموعد إلى لحظة الغفوة ويحفظها
     * محلياً مربوطة بالموعد الأصلي، دون كتابة reminder_at ودون مزامنة — فلا تنزاح النسخة التالية من
     * مهمة متكررة، ويبطل أثرها إن عدّل المستخدم الموعد نفسه، وتصمد بعد الإقلاع عبر rescheduleAll.
     * الغفوة استجابة: توقف سلسلة التكرار وأي تأجيل هدوء قائم. يعيد لحظة التذكير الجديدة، أو 0 إن
     * تعذّرت (مهمة منجزة/ محذوفة/بلا تذكير أصلاً).
     */
    public static long snooze(Context context, String uuid, int option) {
        TaskDb db = new TaskDb(context);
        Task t;
        try {
            t = db.getByUuid(uuid);
        } finally {
            db.close();
        }
        if (t == null || t.done || t.deleted || t.reminderAt <= 0) {
            return 0;
        }
        long now = System.currentTimeMillis();
        long until =
                ReminderSoundLogic.snoozeTarget(option, now, t.reminderAt, TimeZone.getDefault());
        // commit لا apply: الغفوة قرار يجب أن يصمد إن قُتلت
        // العملية فور ضغط زر الإشعار.
        prefs(context)
                .edit()
                .putString(
                        KEY_SNOOZE_PREFIX + uuid,
                        ReminderSoundLogic.encodeSnooze(until, t.reminderAt))
                .commit();
        acknowledge(context, uuid);
        schedule(context, t);
        return until;
    }

    /** غفوة ساعة (توافق الإشعارات القائمة والنداءات القديمة). */
    public static void snoozeOneHour(Context context, String uuid) {
        snooze(context, uuid, ReminderSoundLogic.SNOOZE_1_HOUR);
    }
}
