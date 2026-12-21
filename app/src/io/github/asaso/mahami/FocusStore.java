package io.github.asaso.mahami;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * حالة جلسة التركيز (بومودورو أو مؤقّت حر) محفوظة في التفضيلات بالطوابع الزمنية، فتبقى صحيحة عند
 * مغادرة الشاشة أو إغلاق التطبيق. عند انتهاء مرحلة أثناء الغياب تنتقل الآلة للمرحلة التالية وفق
 * الإعدادات (بدء تلقائي أو انتظار تأكيد)، مع سقف لحاق حتى لا تُحتسب ساعات تركيز لم تحدث.
 */
public final class FocusStore {
    private static final String NAME = "mahami_focus";
    public static final String CHANNEL_ID = "focus_timer";
    private static final int ALARM_REQUEST = 7001;
    public static final int NOTIFICATION_ID = 7002;

    public static final int PENDING_NONE = 0;
    public static final int PENDING_FREE_FINISHED = 1;
    public static final int PENDING_WORK_FINISHED = 2;
    public static final int PENDING_CYCLE_COMPLETED = 3;
    public static final int PENDING_BREAK_FINISHED = 4;
    public static final int PENDING_CATCHUP_PAUSED = 5;

    private FocusStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    /** ترحيل جلسة 2.0 (مؤقّت حر لمهمة) إلى صيغة 3.0 دون فقدانها. */
    private static void migrateIfNeeded(Context context) {
        SharedPreferences p = prefs(context);
        if (p.contains("mode")) return;
        if (p.getString("task_uuid", null) != null) {
            p.edit()
                    .putBoolean("active", true)
                    .putInt("mode", PomodoroLogic.MODE_FREE)
                    .putInt("phase", PomodoroLogic.PHASE_WORK)
                    .putInt("completed_rounds", 0)
                    .putLong("phase_id", 1)
                    .putInt(
                            "pending_kind",
                            p.getBoolean("finished_pending", false)
                                    ? PENDING_FREE_FINISHED
                                    : PENDING_NONE)
                    .commit();
        }
    }

    // ---------- قراءة الحالة ----------

    public static boolean hasSession(Context context) {
        migrateIfNeeded(context);
        return prefs(context).getBoolean("active", false);
    }

    public static String taskUuid(Context context) {
        String uuid = prefs(context).getString("task_uuid", null);
        return uuid == null || uuid.isEmpty() ? null : uuid;
    }

    public static String taskTitle(Context context) {
        String title = prefs(context).getString("task_title", "");
        return title == null || title.isEmpty() ? "تركيز عام" : title;
    }

    /** عنوان المهمة للعرض: الافتراضي «تركيز عام» مترجماً، وبيانات المستخدم كما هي. */
    public static String taskTitleDisplay(Context context) {
        String title = prefs(context).getString("task_title", "");
        return title == null || title.isEmpty() ? I18n.t(context, "تركيز عام") : title;
    }

    public static int mode(Context context) {
        migrateIfNeeded(context);
        return prefs(context).getInt("mode", PomodoroLogic.MODE_POMODORO);
    }

    public static int currentPhase(Context context) {
        migrateIfNeeded(context);
        return prefs(context).getInt("phase", PomodoroLogic.PHASE_WORK);
    }

    public static int completedRounds(Context context) {
        return prefs(context).getInt("completed_rounds", 0);
    }

    public static int plannedSeconds(Context context) {
        return prefs(context).getInt("planned_seconds", 25 * 60);
    }

    public static boolean isRunning(Context context) {
        return prefs(context).getBoolean("running", false);
    }

    public static boolean isStarted(Context context) {
        return prefs(context).getBoolean("started", false);
    }

    public static boolean isFinishedPending(Context context) {
        return prefs(context).getBoolean("finished_pending", false);
    }

    public static int pendingKind(Context context) {
        return prefs(context).getInt("pending_kind", PENDING_NONE);
    }

    public static int lastCreditedMinutes(Context context) {
        return prefs(context).getInt("last_credited_minutes", 0);
    }

    /** مرحلة عمل جارية الآن — شرط حظر التطبيقات وعدم الإزعاج. */
    public static boolean isWorkPhaseRunning(Context context) {
        return hasSession(context)
                && isRunning(context)
                && currentPhase(context) == PomodoroLogic.PHASE_WORK;
    }

    public static long remainingMillis(Context context) {
        SharedPreferences p = prefs(context);
        if (!hasSession(context)) return 0;
        if (p.getBoolean("running", false)) {
            return Math.max(0, p.getLong("end_at", 0) - System.currentTimeMillis());
        }
        return Math.max(0, p.getLong("remaining_ms", plannedSeconds(context) * 1000L));
    }

    /** المنقضي بالثواني في المرحلة الحالية (دون الإيقاف المؤقت). */
    public static long elapsedSeconds(Context context) {
        long plannedMs = plannedSeconds(context) * 1000L;
        return Math.max(0, (plannedMs - remainingMillis(context)) / 1000);
    }

    /** الوضع الصارم يمنع الإيقاف/الإنهاء أثناء مرحلة عمل بدأت. */
    public static boolean strictLocked(Context context) {
        return StrictLockLogic.isEditLocked(
                AppPrefs.strictMode(context),
                hasSession(context),
                currentPhase(context) == PomodoroLogic.PHASE_WORK,
                isStarted(context),
                remainingMillis(context));
    }

    /**
     * قفل التعديل الصارم (6.13-beta): أثناء مرحلة عمل صارمة جارية لا تُعدَّل قائمة المحظورة ولا
     * إعدادات الحظر/المؤقّت/مدد المراحل ولا يُطفأ الوضع الصارم نفسه. مشتق من حالة الجلسة المحفوظة
     * في التفضيلات، فيصمد أمام إعادة الفتح والتدوير وإعادة تشغيل العملية، وينتهي بانتهاء مرحلة
     * العمل تلقائياً. الحارس في طبقة البيانات (AppPrefs/FocusStore) لا الواجهة فقط، فلا تجاوزه
     * بالروابط أو المشاركة أو الاستيراد.
     */
    public static boolean editLocked(Context context) {
        return strictLocked(context);
    }

    /** الوقت المتبقي من مرحلة العمل المقفلة (لعرضه عند محاولة التعديل). */
    public static long editLockRemainingMillis(Context context) {
        return editLocked(context) ? remainingMillis(context) : 0;
    }

    /**
     * «قفل على مهامي» فعّال الآن؟ صارم + قفل مفعّل + مرحلة عمل بدأت ولم تنتهِ، مستقلاً عن حظر
     * التطبيقات المختارة. مشتق من التفضيلات فلا تفكه إعادة تشغيل العملية ولا التدوير، وينتهي
     * بانتهاء مرحلة العمل. قراءة فقط: من يحتاج حسم انتقال مستحق أولاً يستدعي advanceIfDue قبلها.
     */
    public static boolean lockOnAppActive(Context context) {
        return LockOnAppLogic.isActive(
                AppPrefs.strictMode(context),
                AppPrefs.lockOnApp(context),
                hasSession(context),
                currentPhase(context) == PomodoroLogic.PHASE_WORK,
                isStarted(context),
                remainingMillis(context));
    }

    /** معرّف المرحلة الحالية (يتغير كل انتقال) لتثبيت مرة/مرحلة. */
    public static long phaseId(Context context) {
        return prefs(context).getLong("phase_id", 0);
    }

    /** لحظة نهاية المرحلة الجارية (0 إن لا مرحلة جارية). */
    public static long endAtMillis(Context context) {
        return isRunning(context) ? prefs(context).getLong("end_at", 0) : 0;
    }

    // ---------- إنشاء الجلسات ----------

    /** مؤقّت حر (توافق 2.0). uuid قد يكون null لتركيز عام. */
    public static void newSession(Context context, String uuid, String title, int plannedSeconds) {
        newFreeSession(context, uuid, title, plannedSeconds);
    }

    public static boolean newFreeSession(
            Context context, String uuid, String title, int plannedSeconds) {
        if (editLocked(context)) return false;
        cancelAlarm(context);
        restoreDnd(context);
        prefs(context)
                .edit()
                .clear()
                .putBoolean("active", true)
                .putInt("mode", PomodoroLogic.MODE_FREE)
                .putInt("phase", PomodoroLogic.PHASE_WORK)
                .putString("task_uuid", uuid == null ? "" : uuid)
                .putString("task_title", title == null ? "" : title)
                .putInt("planned_seconds", plannedSeconds)
                .putLong("remaining_ms", plannedSeconds * 1000L)
                .putInt("completed_rounds", 0)
                .putLong("phase_id", System.currentTimeMillis())
                .commit();
        return true;
    }

    public static boolean newPomodoroSession(Context context, String uuid, String title) {
        if (editLocked(context)) return false;
        PomodoroLogic.Settings settings = AppPrefs.pomodoroSettings(context);
        cancelAlarm(context);
        restoreDnd(context);
        int planned = settings.workMinutes * 60;
        prefs(context)
                .edit()
                .clear()
                .putBoolean("active", true)
                .putInt("mode", PomodoroLogic.MODE_POMODORO)
                .putInt("phase", PomodoroLogic.PHASE_WORK)
                .putString("task_uuid", uuid == null ? "" : uuid)
                .putString("task_title", title == null ? "" : title)
                .putInt("planned_seconds", planned)
                .putLong("remaining_ms", planned * 1000L)
                .putInt("completed_rounds", 0)
                .putLong("phase_id", System.currentTimeMillis())
                .commit();
        return true;
    }

    public static boolean setPlanned(Context context, int plannedSeconds) {
        if (isStarted(context) || editLocked(context)) return false;
        prefs(context)
                .edit()
                .putInt("planned_seconds", plannedSeconds)
                .putLong("remaining_ms", plannedSeconds * 1000L)
                .commit();
        return true;
    }

    // ---------- التحكم ----------

    public static boolean start(Context context) {
        if (!hasSession(context)) return false;
        long remaining = remainingMillis(context);
        if (remaining <= 0) remaining = plannedSeconds(context) * 1000L;
        long endAt = System.currentTimeMillis() + remaining;
        prefs(context)
                .edit()
                .putLong("end_at", endAt)
                .putBoolean("running", true)
                .putBoolean("started", true)
                .putBoolean("finished_pending", false)
                .putInt("pending_kind", PENDING_NONE)
                .commit();
        scheduleAlarm(context, endAt);
        applyDnd(context);
        // صوت الثواني يبدأ مع العدّ إن فعّله المستخدم (0.6.33)
        TickSoundService.sync(context);
        return true;
    }

    public static boolean pause(Context context) {
        if (!isRunning(context)) return false;
        if (strictLocked(context)) return false;
        long remaining = remainingMillis(context);
        prefs(context)
                .edit()
                .putLong("remaining_ms", remaining)
                .putLong("end_at", 0)
                .putBoolean("running", false)
                .commit();
        cancelAlarm(context);
        applyDnd(context);
        TickSoundService.sync(context);
        return true;
    }

    public static boolean clear(Context context) {
        if (editLocked(context)) return false;
        cancelAlarm(context);
        restoreDnd(context);
        prefs(context).edit().clear().commit();
        TickSoundService.sync(context);
        return true;
    }

    public static void clearFinishedPending(Context context) {
        prefs(context)
                .edit()
                .putBoolean("finished_pending", false)
                .putInt("pending_kind", PENDING_NONE)
                .commit();
    }

    /** تخطي الاستراحة الحالية إلى مرحلة العمل التالية. */
    public static synchronized boolean skipBreak(Context context) {
        if (!hasSession(context) || !PomodoroLogic.isBreak(currentPhase(context))) return false;
        PomodoroLogic.Settings settings = AppPrefs.pomodoroSettings(context);
        int rounds =
                currentPhase(context) == PomodoroLogic.PHASE_LONG_BREAK
                        ? 0
                        : completedRounds(context);
        int planned = settings.workMinutes * 60;
        cancelAlarm(context);
        prefs(context)
                .edit()
                .putInt("phase", PomodoroLogic.PHASE_WORK)
                .putInt("completed_rounds", rounds)
                .putInt("planned_seconds", planned)
                .putLong("remaining_ms", planned * 1000L)
                .putLong("end_at", 0)
                .putBoolean("running", false)
                .putBoolean("started", false)
                .putBoolean("finished_pending", false)
                .putInt("pending_kind", PENDING_NONE)
                .putLong("phase_id", prefs(context).getLong("phase_id", 0) + 1)
                .commit();
        applyDnd(context);
        return true;
    }

    /** إعادة تعيين المرحلة الحالية مع تسجيل دقائق العمل الكاملة المنقضية. */
    public static synchronized boolean resetCurrentPhase(Context context) {
        if (!hasSession(context) || strictLocked(context)) return false;
        if (currentPhase(context) == PomodoroLogic.PHASE_WORK && isStarted(context)) {
            int minutes = (int) (elapsedSeconds(context) / 60);
            if (minutes > 0) creditPhase(context, minutes, System.currentTimeMillis());
        }
        cancelAlarm(context);
        prefs(context)
                .edit()
                .putLong("remaining_ms", plannedSeconds(context) * 1000L)
                .putLong("end_at", 0)
                .putBoolean("running", false)
                .putBoolean("started", false)
                .putBoolean("finished_pending", false)
                .putInt("pending_kind", PENDING_NONE)
                .putLong("phase_id", prefs(context).getLong("phase_id", 0) + 1)
                .commit();
        applyDnd(context);
        return true;
    }

    /**
     * إنهاء الجلسة مبكراً مع تسجيل دقائق العمل الكاملة. يعيد الدقائق المسجلة، أو -1 إن منعه الوضع
     * الصارم.
     */
    public static synchronized int endSessionEarly(Context context) {
        if (!hasSession(context)) return 0;
        if (strictLocked(context)) return -1;
        int minutes = 0;
        if (currentPhase(context) == PomodoroLogic.PHASE_WORK && isStarted(context)) {
            minutes = (int) (elapsedSeconds(context) / 60);
            if (minutes > 0) creditPhase(context, minutes, System.currentTimeMillis());
        }
        clear(context);
        return minutes;
    }

    /** توافق 2.0: إنهاء وتسجيل الدقائق الكاملة. */
    public static synchronized int creditElapsedAndClear(Context context) {
        return endSessionEarly(context);
    }

    // ---------- انتقالات المراحل ----------

    public static final class AdvanceResult {
        public int transitions = 0;

        /** وضع الجلسة وقت الانتقال (بومودورو/حر) لنغمة الحدث. */
        public int mode = PomodoroLogic.MODE_POMODORO;

        public int lastFinishedPhase = PomodoroLogic.PHASE_WORK;
        public int nextPhase = PomodoroLogic.PHASE_WORK;
        public boolean cycleCompleted = false;
        public boolean waitingForUser = false;
        public int creditedMinutes = 0;

        /** معرّف آخر مرحلة منتهية — مفتاح عدم تكرار نغمتها. */
        public long finishedPhaseId = 0;
    }

    /**
     * يقدّم آلة الحالات إن انتهت المرحلة الجارية (أو مراحل متسلسلة بالبدء التلقائي أثناء الغياب،
     * بسقف دورة كاملة + مرحلة). دقائق العمل تُسجَّل مرة واحدة لكل مرحلة (حارس phase_id).
     */
    public static synchronized AdvanceResult advanceIfDue(Context context) {
        return advanceIfDue(context, null);
    }

    /**
     * كما advanceIfDue مع ردّ اكتمال التنبيه (0.6.33): يُستدعى مرة واحدة بالضبط — فوراً إن لا
     * انتقال، أو بعد انتهاء نغمة الانتقال/اهتزازه إن حدث — حتى يبقي مستقبِل المنبّه العملية
     * وWakeLock المؤقت حيّين حتى تكتمل النغمة عند انطفاء الشاشة بدل سقوطها بنوم المعالج أو قتل
     * العملية.
     */
    public static synchronized AdvanceResult advanceIfDue(Context context, Runnable alertDone) {
        AdvanceResult result = new AdvanceResult();
        migrateIfNeeded(context);
        // ترحيل علمَي الصوت/الاهتزاز القديمين قبل أي تنبيه حتى
        // لا يرنّ رنين النظام القديم مع نغمات 6.6 (AmbientEngine).
        AmbientEngine.ensureMigrated(context);
        result.mode = mode(context);
        SharedPreferences p = prefs(context);
        if (!hasSession(context) || !p.getBoolean("running", false)) {
            runAlertDone(alertDone);
            return result;
        }
        long now = System.currentTimeMillis();
        if (now < p.getLong("end_at", 0)) {
            runAlertDone(alertDone);
            return result;
        }

        PomodoroLogic.Settings settings = AppPrefs.pomodoroSettings(context);
        int cap =
                mode(context) == PomodoroLogic.MODE_POMODORO
                        ? PomodoroLogic.maxCatchUpPhases(settings)
                        : 1;

        while (p.getBoolean("running", false)
                && System.currentTimeMillis() >= p.getLong("end_at", 0)
                && result.transitions < cap) {
            int finishedPhase = currentPhase(context);
            result.finishedPhaseId = p.getLong("phase_id", 0);
            long phaseEnd = p.getLong("end_at", now);
            int planned = plannedSeconds(context);
            result.lastFinishedPhase = finishedPhase;
            result.transitions++;

            int rounds = completedRounds(context);
            if (finishedPhase == PomodoroLogic.PHASE_WORK) {
                int minutes = Math.max(1, Math.round(planned / 60f));
                result.creditedMinutes += creditPhase(context, minutes, phaseEnd);
                if (mode(context) == PomodoroLogic.MODE_POMODORO) rounds++;
            }

            if (mode(context) == PomodoroLogic.MODE_FREE) {
                p.edit()
                        .putBoolean("running", false)
                        .putLong("remaining_ms", 0)
                        .putLong("end_at", 0)
                        .putBoolean("finished_pending", true)
                        .putInt("pending_kind", PENDING_FREE_FINISHED)
                        .commit();
                result.nextPhase = finishedPhase;
                result.waitingForUser = true;
                break;
            }

            PomodoroLogic.Transition transition =
                    PomodoroLogic.afterPhase(finishedPhase, rounds, settings);
            result.nextPhase = transition.nextPhase;
            result.cycleCompleted = transition.cycleCompleted;
            int nextPlanned = PomodoroLogic.durationMinutes(transition.nextPhase, settings) * 60;
            boolean canChain = transition.autoStart && result.transitions < cap;
            SharedPreferences.Editor editor =
                    p.edit()
                            .putInt("phase", transition.nextPhase)
                            .putInt("completed_rounds", transition.completedWorkRounds)
                            .putInt("planned_seconds", nextPlanned)
                            .putLong("phase_id", p.getLong("phase_id", 0) + 1);
            if (canChain) {
                editor.putBoolean("running", true)
                        .putBoolean("started", true)
                        .putLong("end_at", phaseEnd + nextPlanned * 1000L)
                        .putLong("remaining_ms", nextPlanned * 1000L)
                        .putBoolean("finished_pending", false)
                        .putInt("pending_kind", PENDING_NONE);
            } else {
                int pending;
                if (transition.autoStart) pending = PENDING_CATCHUP_PAUSED;
                else if (transition.cycleCompleted) pending = PENDING_CYCLE_COMPLETED;
                else if (finishedPhase == PomodoroLogic.PHASE_WORK) pending = PENDING_WORK_FINISHED;
                else pending = PENDING_BREAK_FINISHED;
                editor.putBoolean("running", false)
                        .putBoolean("started", false)
                        .putLong("end_at", 0)
                        .putLong("remaining_ms", nextPlanned * 1000L)
                        .putBoolean("finished_pending", true)
                        .putInt("pending_kind", pending);
                result.waitingForUser = true;
            }
            editor.commit();
        }

        if (isRunning(context)) {
            scheduleAlarm(context, p.getLong("end_at", 0));
        } else {
            cancelAlarm(context);
        }
        applyDnd(context);
        // تنبيه مركزي واحد لكل انتقال مهما كان المستدعي (شاشة
        // التركيز/الرئيسية/منبّه الخلفية): نغمة المرحلة واهتزازها
        // وإيقاف/استئناف صوت الخلفية (6.6-beta).
        AmbientEngine.onTransition(context, result, alertDone);
        // مرحلة منتظرة توقف الثواني، وبدء تلقائي تالٍ يبقيها
        TickSoundService.sync(context);
        return result;
    }

    /** ردّ اكتمال التنبيه بأمان: null أو استثناء منه لا يكسر المؤقّت. */
    static void runAlertDone(Runnable alertDone) {
        if (alertDone == null) return;
        try {
            alertDone.run();
        } catch (Exception ignored) {
        }
    }

    /** توافق 2.0: true إن حدث انتقال واحد على الأقل. */
    public static synchronized boolean finishIfDue(Context context) {
        return advanceIfDue(context).transitions > 0;
    }

    /** يسجّل دقائق مرحلة عمل مرة واحدة فقط. يعيد المسجَّل فعلياً. */
    private static int creditPhase(Context context, int minutes, long endedAt) {
        SharedPreferences p = prefs(context);
        long phaseId = p.getLong("phase_id", 0);
        if (minutes <= 0 || p.getLong("credited_phase_id", -1) == phaseId) return 0;
        p.edit()
                .putLong("credited_phase_id", phaseId)
                .putInt("last_credited_minutes", minutes)
                .commit();
        String uuid = taskUuid(context);
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(endedAt));
        TaskDb db = new TaskDb(context);
        try {
            db.recordFocusSession(
                    uuid, taskTitle(context), minutes, PomodoroLogic.PHASE_WORK, endedAt, day);
            if (uuid != null) db.addFocusMinutes(uuid, minutes);
        } finally {
            db.close();
        }
        if (SyncManager.isLinked(context)) {
            SyncManager.syncNowAsync(context, null);
        }
        return minutes;
    }

    // ---------- عدم الإزعاج ----------

    /**
     * يفعّل «عدم الإزعاج» (أولوية فقط) أثناء مرحلة عمل جارية إن طلب المستخدم ومنح إذن سياسة
     * الإشعارات، ويعيده لوضعه السابق بعدها.
     */
    public static void applyDnd(Context context) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        SharedPreferences p = prefs(context);
        boolean shouldBeOn =
                PomodoroLogic.dndShouldBeOn(
                        AppPrefs.dndDuringFocus(context),
                        currentPhase(context),
                        isRunning(context));
        try {
            if (shouldBeOn && nm.isNotificationPolicyAccessGranted()) {
                if (!p.getBoolean("dnd_applied", false)) {
                    p.edit()
                            .putInt("dnd_previous_filter", nm.getCurrentInterruptionFilter())
                            .putBoolean("dnd_applied", true)
                            .commit();
                }
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            } else if (p.getBoolean("dnd_applied", false)) {
                restoreDnd(context);
            }
        } catch (SecurityException ignored) {
            // الإذن غير ممنوح — المؤقّت يعمل كالمعتاد
        }
    }

    private static void restoreDnd(Context context) {
        SharedPreferences p = prefs(context);
        if (!p.getBoolean("dnd_applied", false)) return;
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        int previous = p.getInt("dnd_previous_filter", NotificationManager.INTERRUPTION_FILTER_ALL);
        p.edit().putBoolean("dnd_applied", false).commit();
        if (nm == null) return;
        try {
            if (nm.isNotificationPolicyAccessGranted()) {
                nm.setInterruptionFilter(previous);
            }
        } catch (SecurityException ignored) {
        }
    }

    public static boolean hasDndAccess(Context context) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationPolicyAccessGranted();
    }

    // ---------- المنبّه والإشعار ----------

    private static PendingIntent alarmIntent(Context context) {
        Intent intent = new Intent(context, FocusAlarmReceiver.class);
        return PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * تسليح منبّه نهاية المرحلة الاحتياطي (0.6.33): دقيق يوقظ الجهاز من النوم العميق في لحظة
     * النهاية إن مُنح إذن النظام (أندرويد 12+؛ قبله لا إذن خاص)، وإلا غير دقيق قد تؤخره مهلة توفير
     * الطاقة — القرار النقي في FocusAlarmLogic ويُفحص الإذن عند كل جدولة لأنه قابل للسحب أي وقت. إن
     * سُحب بين الفحص والجدولة رجعنا لغير الدقيق بصدق دون إسقاط الانتقال. وبالتوازي تُحدَّث جدولة
     * معالج الخدمة الأمامية إن كانت نشطة، فيطلق من يصل أولاً الانتقال ويجد الثاني الحالة قد تحركت.
     */
    public static void scheduleAlarm(Context context, long endAt) {
        if (endAt <= 0) {
            cancelAlarm(context);
            return;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            int kind =
                    FocusAlarmLogic.alarmKind(
                            Build.VERSION.SDK_INT, exactAlarmGranted(context), endAt);
            boolean armed = false;
            if (kind == FocusAlarmLogic.ALARM_EXACT) {
                try {
                    am.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP, endAt, alarmIntent(context));
                    armed = true;
                } catch (SecurityException revoked) {
                    // سُحب الإذن بين الفحص والجدولة: نكمل بغير الدقيق
                }
            }
            if (!armed) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, alarmIntent(context));
            }
        }
        FocusSoundService.refreshPhaseSchedule();
    }

    public static void cancelAlarm(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(alarmIntent(context));
        // إلغاء صريح لا إعادة جدولة: بعض المستدعين يلغون قبل
        // مسح حالة الجلسة، فقراءة الحالة القديمة تعيد تسليح
        // معالج الخدمة لنهاية لم تعد قائمة
        FocusSoundService.cancelPhaseSchedule();
    }

    /**
     * إعادة تسليح منبّه المرحلة الجارية بالمسار الحالي: بعد إقلاع الجهاز/تغيّر الوقت (المنبّهات لا
     * تصمد) وبعد منح إذن المنبّه الدقيق (ترقية غير الدقيق فوراً دون انتظار نهاية المرحلة). بلا جلسة
     * جارية لا شيء.
     */
    public static void rescheduleIfRunning(Context context) {
        if (hasSession(context) && isRunning(context)) {
            scheduleAlarm(context, endAtMillis(context));
        }
    }

    /** هل المنبّه الدقيق مسموح الآن؟ قبل أندرويد 12 نعم دائماً. */
    public static boolean exactAlarmGranted(Context context) {
        if (!FocusAlarmLogic.exactPermissionRequired(Build.VERSION.SDK_INT)) {
            return true;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /** هل بطارية التطبيق غير مقيدة بتوفير طاقة النظام؟ */
    public static boolean ignoringBatteryOptimizations(Context context) {
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    /**
     * Intent قائمة استثناءات البطارية في إعدادات النظام، يفتحه المستخدم بنفسه من شرح الاعتمادية
     * ليجعل بطارية «مهامي» غير مقيدة. لا إذن خاصاً لهذا المسار عمداً: طلب الاستثناء المباشر يحتاج
     * إذناً مقيداً بسياسات المتاجر، والقائمة تحقق الغرض بفعل صريح من المستخدم.
     */
    public static Intent batterySettingsIntent() {
        return new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
    }

    /** Intent صفحة بيانات التطبيق — احتياطي إن غابت قائمة البطارية. */
    public static Intent appDetailsSettingsIntent(Context context) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + context.getPackageName()));
        return intent;
    }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        I18n.t(context, "مؤقّت التركيز"),
                        NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(I18n.t(context, "تنبيه عند انتهاء مرحلة تركيز أو استراحة"));
        channel.enableVibration(true);
        nm.createNotificationChannel(channel);
    }

    /** إشعار انتقال مرحلة (عمل/استراحة/دورة/مؤقّت حر). */
    public static void notifyTransition(Context context, AdvanceResult result) {
        String title;
        String body;
        String shownTitle = taskTitleDisplay(context);
        if (mode(context) == PomodoroLogic.MODE_FREE) {
            title = I18n.t(context, "انتهت جلسة التركيز");
            body = I18n.tf(context, "أنجزت وقت التركيز على: %s", shownTitle);
        } else if (result.cycleCompleted) {
            title = I18n.t(context, "أكملت دورة بومودورو كاملة");
            body = I18n.tf(context, "أحسنت! جاهز لدورة جديدة على: %s", shownTitle);
        } else if (result.lastFinishedPhase == PomodoroLogic.PHASE_WORK) {
            title = I18n.t(context, "انتهت مرحلة التركيز");
            String phase = I18n.t(context, PomodoroLogic.phaseLabel(result.nextPhase));
            body =
                    result.waitingForUser
                            ? I18n.tf(context, "وقت %s — افتح التطبيق لبدئها", phase)
                            : I18n.tf(context, "بدأت %s. ابتعد عن الشاشة قليلاً", phase);
        } else {
            title = I18n.t(context, "انتهت الاستراحة");
            body =
                    result.waitingForUser
                            ? I18n.tf(context, "جاهز لجولة تركيز جديدة على: %s", shownTitle)
                            : I18n.tf(context, "بدأت جولة تركيز جديدة على: %s", shownTitle);
        }
        notify(context, title, body);
    }

    /** توافق 2.0. */
    public static void notifyFinished(Context context) {
        AdvanceResult result = new AdvanceResult();
        result.lastFinishedPhase = PomodoroLogic.PHASE_WORK;
        result.nextPhase = currentPhase(context);
        result.waitingForUser = true;
        notifyTransition(context, result);
    }

    private static void notify(Context context, String title, String body) {
        // جسم الإشعار قد يحوي عنوان المهمة؛ إخفاء العناوين مع القفل
        // يجعله عاماً ويخفيه على شاشة القفل
        boolean hide = AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context);
        if (hide) body = I18n.t(context, "افتح «مهامي» لعرض التفاصيل");
        ensureChannel(context);
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent open = new Intent(context, FocusActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content =
                PendingIntent.getActivity(
                        context,
                        NOTIFICATION_ID,
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        // لون الإشعار من لوحة الثيم (استراحة كهرماني/عمل تمييز)
        // ونص موسّع بنفس الجسم حتى لا يُقصّ عنوان مهمة طويل.
        boolean darkMode = AppPrefs.isDark(context);
        BackgroundLogic.Palette palette =
                BackgroundLogic.palette(UiPrefs.theme(context, darkMode), darkMode);
        int accent = PomodoroLogic.isBreak(currentPhase(context)) ? palette.amber : palette.teal;
        Notification notification =
                new Notification.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_stat_focus)
                        .setColor(accent)
                        .setContentTitle(title)
                        .setContentText(body)
                        .setStyle(new Notification.BigTextStyle().bigText(body))
                        .setContentIntent(content)
                        .setAutoCancel(true)
                        .setVisibility(
                                hide
                                        ? Notification.VISIBILITY_PRIVATE
                                        : Notification.VISIBILITY_PUBLIC)
                        .setCategory(Notification.CATEGORY_ALARM)
                        .build();
        try {
            nm.notify(NOTIFICATION_ID, notification);
        } catch (SecurityException ignored) {
            // إذن الإشعارات مرفوض — الصوت والاهتزاز يكفيان
        }
    }
}
