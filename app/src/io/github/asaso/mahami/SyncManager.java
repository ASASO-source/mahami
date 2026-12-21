package io.github.asaso.mahami;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * مزامنة مهام «مهامي» عبر ملف JSON واحد يختاره المستخدم في Google Drive (Storage Access Framework).
 * لا بيانات اعتماد داخل التطبيق: تطبيق Drive نفسه يرفع الملف وينزّله، ومساعد خارجي (عبر واتساب
 * مثلاً) قد يقرأ مهام الملف ويكتبها عبر حساب المستخدم.
 *
 * <p>أُلغي مزوّد محادثة «مساعدي» داخل التطبيق لعدم موثوقية تأخر رفع/تنزيل Drive. حقول chat
 * وchat_cancelled وassistant_ping_at باقية في صيغة الملف للتوافق الرجعي فقط: لا تُعرض ولا تُدمج في
 * سجل محلي ولا تُكتب رسائل جديدة، وعند إعادة كتابة الملف تُحفظ قيمها كما قُرئت منه تماماً حتى لا
 * تُمحى بيانات قديمة. الاستثناء الوحيد assistant_ping_at عند «اختبار ملف المزامنة» الصريح. سجل
 * محادثة مساعدي المحلي القديم يبقى في قاعدة البيانات غير معروض.
 *
 * <p>المزامنة: كل تغيير محلي يجدول مزامنة بعد تجميع ~3 ثوانٍ، مزامنة عند العودة للمقدمة، إعادة
 * محاولة تلقائية بتراجع أسي، كتابة قسرية يدوية تُحدّث exported_at كإثبات حياة، تحقق بقراءة راجعة
 * بعد كل كتابة، حالة تفصيلية وسجل قصير منقّى، إشعار فشل متكرر مرة واحدة، JobScheduler دوري ~6
 * ساعات، ونسخ احتياطي تلقائي مجدول لوجهة SAF واحدة. القرارات الخالصة في {@link SyncLogic}.
 */
public final class SyncManager {

    public static final String SYNC_FILE_NAME = "mahami-tasks.json";
    public static final String AUTO_BACKUP_FILE_NAME = "mahami-auto-backup.json";
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_BACKUP_BYTES = 10 * 1024 * 1024;

    static final int PERIODIC_JOB_ID = 5101;
    private static final int FAILURE_NOTIFICATION_ID = 5102;
    private static final String CHANNEL_ID = "sync_status";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // تجميع/إعادة محاولة على الخيط الرئيسي؛ التنفيذ نفسه على EXECUTOR وحده
    // حتى لا تتسابق قراءة/دمج/كتابة مع استيراد أو نسخ احتياطي.
    private static Context appRef;
    private static boolean periodicEnsured = false;

    private static final Object LOCK = new Object();
    private static boolean syncRunning = false;
    private static boolean rerunRequested = false;
    private static boolean rerunForce = false;

    /** 6.2: تجاوز كشف التباعد لجولة تالية أكّدها المستخدم في الشاشة فقط. */
    private static boolean rerunBypassDivergence = false;

    private static String rerunReason = "";

    /** ping اختبار ملف مزامنة صريح بانتظار كتابة متحقق منها. */
    private static volatile long pendingSyncFilePingAt = 0;

    private static final List<Callback> waitingCallbacks = new ArrayList<>();

    private SyncManager() {}

    private static String lang(Context context) {
        return AppPrefs.language(context);
    }

    private static String tr(Context context, String arabic) {
        return I18n.t(context, arabic);
    }

    private static String tf(Context context, String template, Object... args) {
        return I18n.tf(context, template, args);
    }

    /** سبب داخلي عربي ثابت للمنطق؛ يُترجم عند كتابته في السجل الظاهر. */
    private static String reasonLabel(Context context, String reason) {
        return reason == null ? "" : tr(context, reason);
    }

    public interface Callback {
        void onResult(boolean success, String message, int changedCount);
    }

    private static Context app(Context context) {
        Context app = context.getApplicationContext();
        appRef = app;
        return app;
    }

    public static boolean isLinked(Context context) {
        String uri = AppPrefs.syncUri(context);
        return uri != null && !uri.isEmpty();
    }

    /** اسم الملف المرتبط للعرض، أو null. */
    public static String linkedFileName(Context context) {
        String uriString = AppPrefs.syncUri(context);
        if (uriString == null) return null;
        String name = fileNameForUri(context, uriString);
        return name != null ? name : SYNC_FILE_NAME;
    }

    /** اسم عرض أي ملف SAF (للمزامنة والنسخ التلقائي)، أو null. */
    public static String fileNameForUri(Context context, String uriString) {
        if (uriString == null) return null;
        try {
            Cursor c =
                    context.getContentResolver()
                            .query(
                                    Uri.parse(uriString),
                                    new String[] {OpenableColumns.DISPLAY_NAME},
                                    null,
                                    null,
                                    null);
            if (c != null) {
                String name = c.moveToFirst() ? c.getString(0) : null;
                c.close();
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Exception ignored) {
            // الاسم للعرض فقط
        }
        return null;
    }

    // ---------- جدولة: تغيير محلي / مقدمة / يدوي ----------

    /**
     * تغيير محلي: عدّ معلقة + جدولة مزامنة بعد تجميع ~3 ثوانٍ. (قبل 5.0 كان يعلّم فقط، فبقي ملف
     * Drive قديماً حتى فتح/يدوي.)
     */
    public static void markDirty(Context context) {
        Context app = app(context);
        if (isLinked(app)) {
            AppPrefs.incrementSyncPending(app);
            ensurePeriodicSync(app);
        }
        if (isLinked(app) || autoBackupEnabled(app)) {
            scheduleDebounced(app);
        }
    }

    private static final Runnable DEBOUNCE_RUNNABLE =
            new Runnable() {
                @Override
                public void run() {
                    Context app = appRef;
                    if (app == null) return;
                    if (isLinked(app)) requestSync(app, false, null, "تغيير محلي");
                    maybeAutoBackupAsync(app);
                }
            };

    private static void scheduleDebounced(Context app) {
        appRef = app;
        MAIN.removeCallbacks(DEBOUNCE_RUNNABLE);
        MAIN.postDelayed(DEBOUNCE_RUNNABLE, SyncLogic.DEBOUNCE_MS);
    }

    /**
     * العودة للمقدمة (onResume): زامن إن توجد معلقات أو مرّت مدة، وتأكد من جدولة الدوري، وافحص
     * استحقاق النسخ التلقائي. يعيد true إن بدأت مزامنة فعلاً.
     */
    public static boolean syncOnForeground(Context context) {
        return syncOnForeground(context, null);
    }

    public static boolean syncOnForeground(Context context, Callback callback) {
        Context app = app(context);
        ensurePeriodicSync(app);
        maybeAutoBackupAsync(app);
        if (!isLinked(app)) return false;
        if (!SyncLogic.shouldSyncOnForeground(
                System.currentTimeMillis(),
                AppPrefs.syncLastAttemptAt(app),
                AppPrefs.syncPendingCount(app))) {
            return false;
        }
        MAIN.removeCallbacks(DEBOUNCE_RUNNABLE);
        requestSync(app, false, callback, "عودة للمقدمة");
        return true;
    }

    /** مغادرة الشاشة (onPause): ادفع المعلقات فوراً بدل انتظار التجميع. */
    public static void flushPendingSync(Context context) {
        Context app = app(context);
        if (!isLinked(app) || AppPrefs.syncPendingCount(app) <= 0) return;
        MAIN.removeCallbacks(DEBOUNCE_RUNNABLE);
        requestSync(app, false, null, "مغادرة الشاشة");
    }

    /** مزامنة تلقائية/استطلاع (توافق قديم): بلا كتابة قسرية. */
    public static void syncNowAsync(Context context, Callback callback) {
        syncNowAsync(context, callback, false);
    }

    public static void syncNowAsync(Context context, Callback callback, boolean forceWrite) {
        requestSync(app(context), forceWrite, callback, forceWrite ? "قسرية" : "تلقائية");
    }

    /**
     * «مزامنة الآن» اليدوية: كتابة قسرية افتراضياً حتى لو تطابق المحتوى، فيتحدّث exported_at ويظهر
     * إثبات حياة بدل طابع قديم مضلّل. يمكن إيقاف القسر من إعدادات شاشة مزامنة المهام.
     */
    public static void syncManualAsync(Context context, Callback callback) {
        syncManualAsync(context, callback, false);
    }

    /**
     * يدوية مع تجاوز تباعد أكّده المستخدم صراحة في شاشة مزامنة المهام (6.2). التجاوز لجولة واحدة
     * فقط؛ أي قراءة لاحقة لملف متباعد تُوقف مجدداً. الكتابة قسرية عند التجاوز حتى يُحدَّث الملف
     * المؤكد بهوية المحلي.
     */
    public static void syncManualAsync(
            Context context, Callback callback, boolean bypassDivergence) {
        Context app = app(context);
        MAIN.removeCallbacks(DEBOUNCE_RUNNABLE);
        MAIN.removeCallbacks(RETRY_RUNNABLE);
        requestSync(
                app,
                bypassDivergence || AppPrefs.syncForceWriteManual(app),
                callback,
                "يدوية",
                bypassDivergence);
    }

    /** رد فحص التباعد التفاعلي قبل مزامنة يدوية/ربط/اختبار ملف. */
    public interface DivergenceCallback {
        void onResult(boolean divergent, String reasonAr);
    }

    /**
     * فحص تباعد قبل مسار تفاعلي لعرض تأكيد في الشاشة. لا يدمج المهام ولا يكتب ولا يمسّ حقول
     * التوافق. خطأ قراءة/تحليل أو ملف فارغ/غير مربوط = غير متباعد هنا، فتُظهر المزامنة نفسها الخطأ
     * الحقيقي بدل حوار مضلّل. يسجّل هوية القراءة لتعرضها الشاشة حتى لو ألغى المستخدم.
     */
    public static void checkDivergenceAsync(
            final Context context, final DivergenceCallback callback) {
        final Context app = app(context);
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        boolean divergent = false;
                        String reason = "";
                        try {
                            if (isLinked(app)) {
                                String remoteText = readSyncFile(app);
                                if (remoteText != null && !remoteText.trim().isEmpty()) {
                                    SyncJson.SyncData data =
                                            SyncJson.parseSync(
                                                    remoteText,
                                                    System.currentTimeMillis(),
                                                    lang(app));
                                    recordReadIdentity(app, remoteText, data);
                                    SyncLogic.Divergence d = decideDivergence(app, data);
                                    divergent = d.divergent;
                                    reason = d.reasonAr;
                                }
                            }
                        } catch (Exception ignored) {
                            // المزامنة التالية تصنّف الخطأ وتعرضه؛ لا حوار تباعد هنا
                        }
                        final boolean resultDivergent = divergent;
                        final String resultReason = reason;
                        MAIN.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (callback != null) {
                                            callback.onResult(resultDivergent, resultReason);
                                        }
                                    }
                                });
                    }
                });
    }

    /**
     * «اختبار ملف المزامنة»: يكتب assistant_ping_at الآن عبر مسار المزامنة القائم نفسه (قراءة/دمج
     * مهام/كتابة قسرية/تحقق بقراءة راجعة)، فيثبت أن التطبيق يصل لهذا الملف فعلاً ويكتب فيه. القيمة
     * تُقارن بما يراه أي طرف خارجي يقرأ الملف نفسه (عبر واتساب مثلاً)؛ اختلافها = ملفان مختلفان
     * بنفس الاسم. هذا الاختبار الوحيد الذي يحدّث حقل توافق، وبطلب صريح من المستخدم.
     */
    public static void testSyncFileAsync(
            Context context, final Callback callback, boolean bypassDivergence) {
        final Context app = app(context);
        MAIN.removeCallbacks(DEBOUNCE_RUNNABLE);
        MAIN.removeCallbacks(RETRY_RUNNABLE);
        pendingSyncFilePingAt = System.currentTimeMillis();
        requestSync(
                app,
                true,
                new Callback() {
                    @Override
                    public void onResult(boolean success, String message, int changed) {
                        if (callback == null) return;
                        if (success) {
                            message =
                                    tf(
                                            app,
                                            "كُتب اختبار ملف المزامنة وتُحقق منه:"
                                                + " assistant_ping_at=%s، بصمة %s. قارن القيمة بما"
                                                + " يراه الطرف الذي يقرأ الملف.",
                                            AppPrefs.syncAssistantPingAt(app),
                                            AppPrefs.syncIdentityFingerprint(app));
                        }
                        callback.onResult(success, message, changed);
                    }
                },
                "اختبار ملف المزامنة",
                bypassDivergence);
    }

    /** بعد ربط ملف: جدولة الدوري، ومزامنة فورية إن طُلبت (ملف موجود). */
    public static void onLinked(Context context, boolean syncImmediately) {
        Context app = app(context);
        periodicEnsured = false;
        ensurePeriodicSync(app);
        AppPrefs.appendSyncLog(app, SyncLogic.LOG_LINK, true, tr(app, "رُبط ملف المزامنة"));
        if (syncImmediately) requestSync(app, false, null, "بعد الربط");
    }

    /**
     * مزامنة حاجبة لخدمة JobScheduler (تُستدعى من خيط خلفي لا الرئيسي). تمرّ عبر نفس مسار
     * التجميع/التسلسل، فلا تتسابق مع مزامنة جارية.
     */
    public static boolean syncBlocking(Context context, boolean forceWrite, String reason) {
        final Context app = app(context);
        if (!isLinked(app)) return true; // لا شيء لفعله، ليست فشلاً
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] ok = {false};
        requestSync(
                app,
                forceWrite,
                new Callback() {
                    @Override
                    public void onResult(boolean success, String message, int changed) {
                        ok[0] = success;
                        latch.countDown();
                    }
                },
                reason);
        try {
            latch.await(2, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ok[0];
    }

    // ---------- تجميع الطلبات المتزامنة ----------

    private static void requestSync(Context app, boolean force, Callback callback, String reason) {
        requestSync(app, force, callback, reason, false);
    }

    private static void requestSync(
            final Context app,
            final boolean force,
            final Callback callback,
            final String reason,
            final boolean bypassDivergence) {
        appRef = app;
        synchronized (LOCK) {
            if (syncRunning) {
                // مزامنة جارية: اطلب جولة تالية وادمج القسر/الردود بدل التكديس
                rerunRequested = true;
                rerunForce = rerunForce || force;
                rerunBypassDivergence = rerunBypassDivergence || bypassDivergence;
                rerunReason = reason;
                if (callback != null) waitingCallbacks.add(callback);
                return;
            }
            syncRunning = true;
        }
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        boolean runForce = force;
                        boolean runBypass = bypassDivergence;
                        String runReason = reason;
                        List<Callback> callbacks = new ArrayList<>();
                        if (callback != null) callbacks.add(callback);
                        while (true) {
                            Result r = syncNowInternal(app, runForce, runReason, runBypass);
                            for (Callback cb : callbacks) deliver(cb, r);
                            synchronized (LOCK) {
                                if (!rerunRequested) {
                                    syncRunning = false;
                                    return;
                                }
                                runForce = rerunForce;
                                runBypass = rerunBypassDivergence;
                                runReason = rerunReason;
                                callbacks = new ArrayList<>(waitingCallbacks);
                                waitingCallbacks.clear();
                                rerunRequested = false;
                                rerunForce = false;
                                rerunBypassDivergence = false;
                                rerunReason = "";
                            }
                        }
                    }
                });
    }

    private static final Runnable RETRY_RUNNABLE =
            new Runnable() {
                @Override
                public void run() {
                    Context app = appRef;
                    if (app != null && isLinked(app)) {
                        requestSync(app, false, null, "إعادة تلقائية");
                    }
                }
            };

    private static void scheduleRetry(Context app, int failures, int errorKind) {
        if (!SyncLogic.shouldAutoRetry(failures, errorKind)) return;
        long delay = SyncLogic.backoffDelayMs(failures);
        appRef = app;
        MAIN.removeCallbacks(RETRY_RUNNABLE);
        MAIN.postDelayed(RETRY_RUNNABLE, delay);
        AppPrefs.appendSyncLog(
                app,
                SyncLogic.LOG_RETRY,
                false,
                tf(
                        app,
                        "محاولة تلقائية بعد %s ثانية (فشل متتالٍ %s)",
                        Math.max(1, delay / 1000),
                        failures));
    }

    // ---------- JobScheduler الدوري ----------

    public static boolean autoBackupEnabled(Context context) {
        return AppPrefs.autoBackupUri(context) != null
                && AppPrefs.autoBackupIntervalDays(context) != SyncLogic.AUTO_BACKUP_OFF;
    }

    private static void ensurePeriodicSync(Context app) {
        if (periodicEnsured) return;
        if (schedulePeriodicSync(app)) periodicEnsured = true;
    }

    /**
     * جدولة دورية ~6 ساعات (مرونة ساعة). بلا شرط شبكة صارم عمداً: الملف SAF محلي عبر مزوّد Drive،
     * فالكتابة/القراءة والنسخ الاحتياطي ممكنة دون اتصال، وتطبيق Drive نفسه يرفع عند عودة الشبكة؛
     * اشتراط NETWORK كان سيؤجل حتى الكتابة المحلية وإثبات الحياة بلا فائدة. setPersisted يعتمد إذن
     * RECEIVE_BOOT_COMPLETED الموجود أصلاً. تُجدول عند الربط/الفتح/تفعيل النسخ، وتُلغى عند فك الربط
     * وتعطيل النسخ.
     */
    public static boolean schedulePeriodicSync(Context context) {
        Context app = app(context);
        if (!isLinked(app) && !autoBackupEnabled(app)) return false;
        try {
            JobScheduler scheduler =
                    (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return false;
            JobInfo job =
                    new JobInfo.Builder(
                                    PERIODIC_JOB_ID, new ComponentName(app, SyncJobService.class))
                            .setPeriodic(SyncLogic.PERIODIC_INTERVAL_MS, SyncLogic.PERIODIC_FLEX_MS)
                            .setPersisted(true)
                            .setBackoffCriteria(
                                    15L * 60L * 1000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                            .build();
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
        } catch (Exception e) {
            // غياب إعلان الخدمة في manifest قبل الدمج مثلاً: لا نسقط التطبيق
            return false;
        }
    }

    public static void cancelPeriodicSync(Context context) {
        periodicEnsured = false;
        try {
            JobScheduler scheduler =
                    (JobScheduler)
                            context.getApplicationContext()
                                    .getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) scheduler.cancel(PERIODIC_JOB_ID);
        } catch (Exception ignored) {
            // الإلغاء أفضل جهد
        }
    }

    // ---------- كتابة فقط / استيراد (توافق قديم) ----------

    /** كتابة فقط — تُستخدم مباشرة بعد إنشاء ملف جديد فارغ في Drive. */
    public static void writeOnlyAsync(final Context context, final Callback callback) {
        final Context app = app(context);
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        Result r;
                        if (!isLinked(app)) {
                            r =
                                    new Result(
                                            false,
                                            tr(
                                                    app,
                                                    "غير مربوط بعد — اربط ملف Drive من شاشة «مزامنة"
                                                        + " المهام»"),
                                            0);
                            deliver(callback, r);
                            return;
                        }
                        int pendingAtStart = AppPrefs.syncPendingCount(app);
                        try {
                            // ملف جديد فارغ: لا قيم توافق مقروءة لحفظها،
                            // ولا تُنسخ محادثة قديمة محلية إليه.
                            writeExportVerified(app, null);
                            int remaining = AppPrefs.settleSyncPending(app, pendingAtStart);
                            String msg =
                                    tr(app, "تم إنشاء ملف المزامنة وكتابة مهامك فيه والتحقق منها");
                            AppPrefs.setSyncDivergenceFingerprint(app, "");
                            AppPrefs.recordSyncSuccess(app, true, false, msg);
                            AppPrefs.appendSyncLog(
                                    app,
                                    SyncLogic.LOG_UPLOAD,
                                    true,
                                    tf(app, "كتابة أولى متحقق منها؛ معلقات متبقية %s", remaining));
                            onSyncSuccessSideEffects(app);
                            r = new Result(true, msg, 0);
                        } catch (Exception e) {
                            SyncLogic.ErrorInfo info = classify(app, e);
                            String msg = info.messageAr();
                            recordFailure(app, info, "كتابة أولى");
                            r = new Result(false, msg, 0);
                        }
                        deliver(callback, r);
                    }
                });
    }

    /** استيراد JSON ملصوق ودمج مهامه فقط، ثم مزامنة إن كان الربط قائماً. */
    public static void importJsonAsync(
            final Context context, final String text, final Callback callback) {
        final Context app = app(context);
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        Result r;
                        try {
                            SyncJson.SyncData data =
                                    SyncJson.parseSync(text, System.currentTimeMillis(), lang(app));
                            // حقول توافق المحادثة في الملصوق لا تُعرض ولا
                            // تُدمج محلياً؛ مزامنة Drive التالية تحفظ قيم
                            // ملفها المقروء كما هي.
                            int changed = mergeIntoDb(app, data.tasks).changed;
                            String msg =
                                    changed > 0
                                            ? tf(app, "تم الاستيراد: حُدّثت %s مهمة", changed)
                                            : tr(app, "تم الاستيراد: لا تغييرات جديدة");
                            if (isLinked(app)) {
                                // المستورد يحتاج رفعاً: علّم معلقة فيكتب المسار حتماً
                                AppPrefs.incrementSyncPending(app);
                                Result sync = syncNowInternal(app, false, "استيراد", false);
                                if (!sync.success) {
                                    msg =
                                            tf(
                                                    app,
                                                    "%s، لكن تعذّرت مزامنة Drive: %s",
                                                    msg,
                                                    sync.message);
                                    deliver(callback, new Result(false, msg, changed));
                                    return;
                                }
                            }
                            r = new Result(true, msg, changed);
                        } catch (IllegalArgumentException e) {
                            // نص ملصوق تالف: خطأ إدخال لا فشل مزامنة، لا يُحتسب
                            r = new Result(false, e.getMessage(), 0);
                        } catch (Exception e) {
                            r = new Result(false, classify(app, e).messageAr(), 0);
                        }
                        deliver(callback, r);
                    }
                });
    }

    // ---------- منطق المزامنة (خيط خلفي وحيد) ----------

    private static class Result {
        final boolean success;
        final String message;
        final int changed;

        Result(boolean success, String message, int changed) {
            this.success = success;
            this.message = message;
            this.changed = changed;
        }
    }

    /** الكتابة لم تظهر في القراءة الراجعة (نسخة Drive قديمة غالباً). */
    private static class VerifyException extends Exception {
        VerifyException() {
            super("لم تظهر الكتابة عند التحقق منها في الملف");
        }
    }

    /** ملف مقروء متباعد؛ يُوقف قبل أي دمج مهام أو كتابة. */
    private static class DivergenceException extends Exception {
        final String shortFingerprint;

        DivergenceException(String reasonAr, String shortFingerprint) {
            super(reasonAr);
            this.shortFingerprint = shortFingerprint;
        }
    }

    /** قرار التباعد من بيانات مقروءة + المحلي + آخر كتابة معروفة. */
    private static SyncLogic.Divergence decideDivergence(Context app, SyncJson.SyncData data) {
        TaskDb db = new TaskDb(app);
        int localRecords;
        try {
            localRecords = SyncLogic.countRecords(db.getAllForSync());
        } finally {
            db.close();
        }
        long lastKnownWriteAt =
                Math.max(AppPrefs.syncLastUploadAt(app), AppPrefs.syncIdentityExportedAt(app));
        return SyncLogic.decideDivergence(
                localRecords,
                SyncLogic.countRecords(data.tasks),
                data.exportedAt,
                lastKnownWriteAt,
                lang(app));
    }

    /**
     * حفظ هوية ما قُرئ فعلاً لعرضها في الشاشة (أعداد ظاهرة + بصمة). يعيد true إن بدا الملف المقروء
     * قديماً قياساً بآخر كتابة/أعلى طابع معروف (Drive لم ينزّل الأحدث بعد).
     */
    private static boolean recordReadIdentity(
            Context app, String remoteText, SyncJson.SyncData data) {
        AppPrefs.recordSyncReadIdentity(
                app,
                SyncLogic.countOpen(data.tasks),
                SyncLogic.countVisible(data.tasks),
                SyncLogic.shortFingerprint(remoteText),
                data.exportedAt);
        return AppPrefs.recordSyncChatRead(
                app, data.chat.size(), ChatFormat.latestAssistantAt(data.chat), data.exportedAt);
    }

    private static Result syncNowInternal(
            Context app, boolean forceWrite, String reason, boolean bypassDivergence) {
        if (!isLinked(app)) {
            return new Result(
                    false, tr(app, "غير مربوط بعد — اربط ملف Drive من شاشة «مزامنة المهام»"), 0);
        }
        // كبح المزامنة التلقائية المتكررة أثناء
        // التراجع بعد فشل، حتى لا يهزم إعادة المحاولة المجدولة ولا
        // يغرق السجل/العدّاد. التغيير المحلي واليدوي والمقدمة تتجاوز.
        if ("تلقائية".equals(reason)) {
            int failures = AppPrefs.syncConsecutiveFailures(app);
            long lastErrorAt = AppPrefs.syncLastErrorAt(app);
            if (failures > 0
                    && lastErrorAt > 0
                    && System.currentTimeMillis() - lastErrorAt
                            < SyncLogic.backoffDelayMs(failures)) {
                String last = AppPrefs.lastSyncError(app);
                return new Result(
                        false,
                        last == null || last.isEmpty()
                                ? tr(app, "بانتظار إعادة المحاولة التلقائية")
                                : last,
                        0);
            }
        }
        int pendingAtStart = AppPrefs.syncPendingCount(app);
        AppPrefs.setSyncLastAttemptAt(app, System.currentTimeMillis());
        int changed = 0;
        try {
            String remoteText = readSyncFile(app);
            boolean remoteEmpty = remoteText == null || remoteText.trim().isEmpty();
            boolean remoteUpToDate = false;
            boolean staleRead = false;
            // حقول توافق المحادثة كما قُرئت من هذا الملف، تُعاد
            // كتابتها كما هي تماماً (null = ملف فارغ/جديد بلا قيم).
            SyncJson.SyncData preserved = null;
            if (!remoteEmpty) {
                SyncJson.SyncData data =
                        SyncJson.parseSync(remoteText, System.currentTimeMillis(), lang(app));
                preserved = data;
                staleRead = recordReadIdentity(app, remoteText, data);
                // كشف تباعد قبل دمج المهام/الكتابة: في الخلفية يُوقف
                // هنا وتظهر حالة واضحة؛ التجاوز بتأكيد الشاشة فقط.
                if (!bypassDivergence) {
                    SyncLogic.Divergence divergence = decideDivergence(app, data);
                    if (divergence.divergent) {
                        throw new DivergenceException(
                                divergence.reasonAr, SyncLogic.shortFingerprint(remoteText));
                    }
                    // ملف محلي أقدم من المعروف: الكتابة فوقه قد تطغى على
                    // تعديل سحابي لم يُنزَّل بعد، فلا نكتب حتى ينزّل
                    // Drive الأحدث (أو يؤكد المستخدم الدمج من الشاشة).
                    if (staleRead) {
                        String msg =
                                tr(
                                        app,
                                        "الملف على جهازك أقدم من آخر نسخة معروفة، فلم أكتب فوقه حتى"
                                            + " لا يضيع تعديل لم يُنزَّل بعد. افتح تطبيق Google"
                                            + " Drive وانتظر تنزيل الملف ثم زامِن مجدداً.");
                        recordFailure(
                                app,
                                SyncLogic.errorInfo(SyncLogic.ERROR_DRIVE, lang(app)),
                                reason,
                                msg);
                        return new Result(false, msg, changed);
                    }
                }
                MergeOutcome outcome = mergeIntoDb(app, data.tasks);
                changed += outcome.changed;
                // أنماط أيقونات واردة تدمج LWW لكل اسم؛ غيابها
                // في ملف قديم لا يمحو المحلي (0.6.28).
                if (!data.categoryIconStyles.isEmpty()) {
                    Map<String, CategoryIconLogic.Style> mergedStyles =
                            CategoryIconLogic.mergeStyles(
                                    AgentStore.iconStyles(app), data.categoryIconStyles);
                    AgentStore.saveIconStyles(app, mergedStyles);
                }
                // لا نعيد كتابة الملف إن طابقت مهامه نتيجة الدمج
                // ولا اختبار ملف معلّقاً، إلا قسراً أو لمعلقات.
                // حقول التوافق لا تدخل القرار: تُحفظ كما قُرئت.
                remoteUpToDate =
                        SyncJson.countChanges(data.tasks, outcome.merged) == 0
                                && pendingSyncFilePingAt <= data.assistantPingAt
                                && CategoryIconLogic.stylesToJson(AgentStore.iconStyles(app))
                                        .equals(
                                                CategoryIconLogic.stylesToJson(
                                                        data.categoryIconStyles));
            }
            boolean wrote = false;
            if (SyncLogic.shouldWrite(remoteUpToDate, forceWrite, pendingAtStart, remoteEmpty)) {
                writeExportVerified(app, preserved);
                wrote = true;
            }
            int remaining =
                    wrote
                            ? AppPrefs.settleSyncPending(app, pendingAtStart)
                            : AppPrefs.syncPendingCount(app);
            String msg;
            if (changed > 0) {
                msg = tf(app, "تمت المزامنة: حُدّثت %s مهمة", changed);
            } else if (wrote) {
                msg = tr(app, "تمت المزامنة: كُتب الملف وتُحقق منه");
            } else {
                msg = tr(app, "تمت المزامنة: الملف محدّث أصلاً");
            }
            AppPrefs.setSyncDivergenceFingerprint(app, "");
            AppPrefs.recordSyncSuccess(app, wrote, true, msg);
            if (wrote) {
                AppPrefs.appendSyncLog(
                        app,
                        SyncLogic.LOG_UPLOAD,
                        true,
                        changed > 0
                                ? tf(
                                        app,
                                        "%s؛ كتابة متحقق منها؛ معلقات متبقية %s؛ وارد %s",
                                        reasonLabel(app, reason),
                                        remaining,
                                        changed)
                                : tf(
                                        app,
                                        "%s؛ كتابة متحقق منها؛ معلقات متبقية %s",
                                        reasonLabel(app, reason),
                                        remaining));
            } else if (changed > 0 || !"تلقائية".equals(reason)) {
                // مزامنة تلقائية ناجحة بلا تغيير لا تُسجَّل حتى لا تطرد الأحداث
                // المهمة من السجل القصير خلال دقائق
                AppPrefs.appendSyncLog(
                        app,
                        SyncLogic.LOG_DOWNLOAD,
                        true,
                        changed > 0
                                ? tf(
                                        app,
                                        "%s؛ قراءة ودمج بلا كتابة لازمة؛ وارد %s",
                                        reasonLabel(app, reason),
                                        changed)
                                : tf(
                                        app,
                                        "%s؛ قراءة ودمج بلا كتابة لازمة",
                                        reasonLabel(app, reason)));
            }
            TaskActions.refreshSystem(app);
            onSyncSuccessSideEffects(app);
            maybeAutoBackupAsync(app);
            return new Result(true, msg, changed);
        } catch (DivergenceException e) {
            // تباعد: لا دمج ولا كتابة ولا مساس بالمحلي. نفس الملف المشتبه
            // عند كل مزامنة خلفية لا يعيد عدّ الفشل/الإشعار؛ الحالة تبقى.
            SyncLogic.ErrorInfo info = SyncLogic.errorInfo(SyncLogic.ERROR_DIVERGENCE, lang(app));
            String msg = e.getMessage() + " " + info.messageAr();
            boolean sameSuspect =
                    e.shortFingerprint != null
                            && e.shortFingerprint.equals(AppPrefs.syncDivergenceFingerprint(app))
                            && AppPrefs.syncLastErrorKind(app) == SyncLogic.ERROR_DIVERGENCE;
            AppPrefs.setSyncDivergenceFingerprint(app, e.shortFingerprint);
            if (!sameSuspect) {
                recordFailure(app, info, reason, msg);
            }
            return new Result(false, msg, 0);
        } catch (Exception e) {
            // محتوى تالف: لا نكتب فوقه ولا نمسّ المحلي (الدمج لم يبدأ).
            // فشل كتابة/تحقق: المعلقات تبقى كما هي لرفع تالٍ.
            SyncLogic.ErrorInfo info = classify(app, e);
            String msg = info.messageAr();
            if (info.kind == SyncLogic.ERROR_CORRUPT
                    && e.getMessage() != null
                    && !e.getMessage().isEmpty()) {
                msg += " (" + SyncLogic.sanitizeForLog(e.getMessage()) + ")";
            }
            recordFailure(app, info, reason);
            return new Result(false, msg, changed);
        }
    }

    private static SyncLogic.ErrorInfo classify(Context app, Exception e) {
        String lang = lang(app);
        if (e instanceof SecurityException) {
            return SyncLogic.classifyError(true, false, false, e.getMessage(), lang);
        }
        if (e instanceof FileNotFoundException) {
            return SyncLogic.classifyError(false, true, false, e.getMessage(), lang);
        }
        if (e instanceof IllegalArgumentException) {
            return SyncLogic.classifyError(false, false, true, e.getMessage(), lang);
        }
        if (e instanceof VerifyException) {
            return SyncLogic.errorInfo(SyncLogic.ERROR_DRIVE, lang);
        }
        if (e instanceof DivergenceException) {
            return SyncLogic.errorInfo(SyncLogic.ERROR_DIVERGENCE, lang);
        }
        return SyncLogic.classifyError(
                false, false, false, e.getClass().getSimpleName() + " " + e.getMessage(), lang);
    }

    private static void recordFailure(Context app, SyncLogic.ErrorInfo info, String reason) {
        recordFailure(app, info, reason, info.messageAr());
    }

    private static void recordFailure(
            Context app, SyncLogic.ErrorInfo info, String reason, String message) {
        int failures = AppPrefs.recordSyncFailure(app, info.kind, message);
        AppPrefs.appendSyncLog(
                app,
                SyncLogic.LOG_ERROR,
                false,
                tf(
                        app,
                        "%s؛ %s؛ فشل متتالٍ %s",
                        reasonLabel(app, reason),
                        SyncLogic.errorKindLabel(info.kind, lang(app)),
                        failures));
        if (SyncLogic.shouldNotifyFailure(failures, AppPrefs.syncFailureNotified(app))) {
            notifyRepeatedFailure(app, info, failures);
            AppPrefs.setSyncFailureNotified(app, true);
        }
        scheduleRetry(app, failures, info.kind);
    }

    private static void onSyncSuccessSideEffects(Context app) {
        MAIN.removeCallbacks(RETRY_RUNNABLE);
        try {
            NotificationManager nm =
                    (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(FAILURE_NOTIFICATION_ID);
        } catch (Exception ignored) {
            // إلغاء الإشعار أفضل جهد
        }
    }

    /** إشعار واحد عند فشل متكرر (3+) حتى النجاح التالي. */
    private static void notifyRepeatedFailure(Context app, SyncLogic.ErrorInfo info, int failures) {
        try {
            NotificationManager nm =
                    (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel =
                        new NotificationChannel(
                                CHANNEL_ID,
                                tr(app, "حالة المزامنة"),
                                NotificationManager.IMPORTANCE_DEFAULT);
                channel.setDescription(tr(app, "تنبيه عند تكرار فشل مزامنة ملف Drive"));
                nm.createNotificationChannel(channel);
            }
            Intent open = new Intent(app, SyncActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent content =
                    PendingIntent.getActivity(
                            app,
                            FAILURE_NOTIFICATION_ID,
                            open,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? new Notification.Builder(app, CHANNEL_ID)
                            : new Notification.Builder(app);
            Notification notification =
                    builder.setSmallIcon(R.drawable.ic_stat_focus)
                            .setContentTitle(tf(app, "تعذّرت مزامنة «مهامي» %s مرات", failures))
                            .setContentText(tf(app, "%s. %s", info.titleAr, info.fixAr))
                            .setStyle(new Notification.BigTextStyle().bigText(info.messageAr()))
                            .setContentIntent(content)
                            .setAutoCancel(true)
                            .setVisibility(
                                    AppPrefs.lockEnabled(app) && AppPrefs.hideTitlesWhenLocked(app)
                                            ? Notification.VISIBILITY_PRIVATE
                                            : Notification.VISIBILITY_PUBLIC)
                            .build();
            nm.notify(FAILURE_NOTIFICATION_ID, notification);
        } catch (Exception ignored) {
            // رفض إذن الإشعارات لا يعطّل المزامنة؛ الحالة ظاهرة في الشاشة
        }
    }

    private static class MergeOutcome {
        final int changed;
        final List<Task> merged;

        MergeOutcome(int changed, List<Task> merged) {
            this.changed = changed;
            this.merged = merged;
        }
    }

    /** يدمج مهام واردة في قاعدة البيانات ويعيد عدد ما تغيّر فعلياً والنتيجة. */
    private static MergeOutcome mergeIntoDb(Context app, List<Task> remote) {
        TaskDb db = new TaskDb(app);
        try {
            int repaired = db.repairMissingIdentity(System.currentTimeMillis());
            List<Task> local = db.getAllForSync();
            SyncJson.MergeResult result = SyncJson.mergeWithStats(local, remote);
            List<Task> merged = result.tasks;
            AppPrefs.recordSyncMergeDiagnostic(
                    app,
                    result.stats.conflicts,
                    result.stats.tieConflicts,
                    result.stats.filledFields,
                    result.stats.duplicateRows,
                    repaired);
            int changed = SyncJson.countChanges(local, merged);
            if (changed > 0) {
                for (Task t : merged) db.upsertFromSync(t);
            }
            return new MergeOutcome(changed, merged);
        } finally {
            db.close();
        }
    }

    private static String readSyncFile(Context app) throws Exception {
        return readText(app, Uri.parse(AppPrefs.syncUri(app)), MAX_BYTES);
    }

    private static String readText(Context app, Uri uri, int maxBytes) throws Exception {
        ContentResolver resolver = app.getContentResolver();
        InputStream in = resolver.openInputStream(uri);
        if (in == null) throw new FileNotFoundException(tr(app, "تعذّر فتح الملف"));
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > maxBytes) {
                    throw new IllegalArgumentException(tr(app, "الملف أكبر من الحد المسموح"));
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }

    private static void writeText(Context app, Uri uri, String text) throws Exception {
        OutputStream out = app.getContentResolver().openOutputStream(uri, "wt");
        if (out == null) throw new FileNotFoundException(tr(app, "تعذّر فتح الملف للكتابة"));
        try {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } finally {
            out.close();
        }
    }

    /**
     * كتابة تصدير المزامنة ثم قراءة راجعة والتحقق بالبصمة/exported_at. preserved: بيانات الملف
     * المقروء في هذه الجولة؛ حقول توافقها (chat/chat_cancelled/assistant_ping_at) تُكتب كما هي
     * تماماً. null لملف جديد/تصدير يدوي: بلا محادثة وبلا إلغاءات.
     */
    private static String writeExportVerified(Context app, SyncJson.SyncData preserved)
            throws Exception {
        Uri uri = Uri.parse(AppPrefs.syncUri(app));
        ExportBundle bundle = buildExport(app, preserved);
        String json = bundle.json;
        writeText(app, uri, json);
        String readBack = readText(app, uri, MAX_BYTES);
        boolean verified = SyncLogic.verifyWrite(json, readBack);
        if (!verified) {
            AppPrefs.appendSyncLog(
                    app,
                    SyncLogic.LOG_VERIFY,
                    false,
                    tf(
                            app,
                            "لم تظهر الكتابة في القراءة الراجعة بعد (بصمة متوقعة %s)",
                            SyncLogic.shortFingerprint(json)));
            throw new VerifyException();
        }
        AppPrefs.recordSyncWriteIdentity(
                app,
                bundle.openCount,
                bundle.totalCount,
                SyncLogic.shortFingerprint(json),
                bundle.exportedAt);
        if (bundle.pingAt > 0) {
            AppPrefs.setSyncAssistantPingAt(app, bundle.pingAt);
        }
        if (pendingSyncFilePingAt <= bundle.pingAt) {
            pendingSyncFilePingAt = 0;
        }
        return json;
    }

    /** تصدير واحد مع أعداده وطابعه، حتى لا تختلف الهوية عن المكتوب فعلاً. */
    private static class ExportBundle {
        final String json;
        final int openCount;
        final int totalCount;
        final long exportedAt;
        final long pingAt;

        ExportBundle(String json, int openCount, int totalCount, long exportedAt, long pingAt) {
            this.json = json;
            this.openCount = openCount;
            this.totalCount = totalCount;
            this.exportedAt = exportedAt;
            this.pingAt = pingAt;
        }
    }

    private static ExportBundle buildExport(Context app, SyncJson.SyncData preserved) {
        TaskDb db = new TaskDb(app);
        try {
            // هوية ثابتة قبل أي تصدير حتى لا يولّد غياب uuid مكررات
            db.repairMissingIdentity(System.currentTimeMillis());
            List<Task> all = db.getAllForSync();
            long exportedAt = System.currentTimeMillis();
            // توافق فقط: قيم الملف المقروء كما هي، أو فارغة لملف
            // جديد/تصدير يدوي. لا رسائل جديدة ولا سجل محلي قديم.
            // ping اختبار صريح معلّق هو الاستثناء الوحيد.
            List<ChatMessage> chat =
                    preserved == null ? new ArrayList<ChatMessage>() : preserved.chat;
            List<String> cancelled =
                    preserved == null ? new ArrayList<String>() : preserved.chatCancelled;
            long pingAt =
                    Math.max(
                            preserved == null ? 0L : preserved.assistantPingAt,
                            pendingSyncFilePingAt);
            String json =
                    SyncJson.exportJson(
                            all, chat, exportedAt, pingAt, cancelled, AgentStore.iconStyles(app));
            return new ExportBundle(
                    json,
                    SyncLogic.countOpen(all),
                    SyncLogic.countVisible(all),
                    exportedAt,
                    pingAt);
        } finally {
            db.close();
        }
    }

    private static void deliver(final Callback callback, final Result r) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onResult(r.success, r.message, r.changed);
                    }
                });
    }

    // ---------- نسخ احتياطي تلقائي مجدول ----------

    /**
     * المنطق هنا لا في BackupManager (لا نعدّله): نبني النسخة بدالته العامة exportJson — قائمة سماح
     * صارمة، أبداً مفاتيح API ولا PIN ولا رابط مزامنة — ونكتبها فوق ملف SAF واحد اختاره المستخدم
     * ونتحقق بقراءة راجعة. الفاصل يومي/أسبوعي/معطّل.
     */
    public static void setAutoBackupDestination(
            Context context, String uriString, String displayName, int intervalDays) {
        Context app = app(context);
        AppPrefs.setAutoBackup(app, uriString, displayName, intervalDays);
        periodicEnsured = false;
        ensurePeriodicSync(app);
        AppPrefs.appendSyncLog(
                app,
                SyncLogic.LOG_BACKUP,
                true,
                tf(
                        app,
                        "فُعّل النسخ التلقائي %s",
                        SyncLogic.backupIntervalLabel(intervalDays, lang(app))));
        // لا تشغيل فوري هنا: المستدعي قد يريد runAutoBackupAsync بردّ
        // ظاهر لإثبات الوجهة؛ وإلا سيلتقطه فحص المقدمة/الدوري لاستحقاقه.
    }

    public static void setAutoBackupInterval(Context context, int intervalDays) {
        Context app = app(context);
        AppPrefs.setAutoBackup(app, null, null, intervalDays);
        periodicEnsured = false;
        ensurePeriodicSync(app);
        maybeAutoBackupAsync(app);
    }

    public static void disableAutoBackup(Context context) {
        Context app = app(context);
        String uriString = AppPrefs.autoBackupUri(app);
        if (uriString != null) {
            try {
                app.getContentResolver()
                        .releasePersistableUriPermission(
                                Uri.parse(uriString),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
                // الإذن غير موجود أصلاً
            }
        }
        AppPrefs.clearAutoBackupDestination(app);
        AppPrefs.appendSyncLog(
                app, SyncLogic.LOG_BACKUP, true, tr(app, "عُطّل النسخ التلقائي وحُذفت وجهته"));
        if (!isLinked(app)) cancelPeriodicSync(app);
    }

    /** فحص استحقاق النسخ التلقائي وتنفيذه إن حان (غير حاجب). */
    public static void maybeAutoBackupAsync(Context context) {
        final Context app = app(context);
        if (!SyncLogic.isAutoBackupDue(
                System.currentTimeMillis(),
                AppPrefs.autoBackupLastAt(app),
                AppPrefs.autoBackupIntervalDays(app),
                AppPrefs.autoBackupUri(app) != null)) {
            return;
        }
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        // إعادة فحص داخل الخيط: ربما نُفّذ للتو من مسار آخر
                        if (SyncLogic.isAutoBackupDue(
                                System.currentTimeMillis(),
                                AppPrefs.autoBackupLastAt(app),
                                AppPrefs.autoBackupIntervalDays(app),
                                AppPrefs.autoBackupUri(app) != null)) {
                            runAutoBackupInternal(app, "تلقائي مجدول");
                        }
                    }
                });
    }

    /** نسخ تلقائي فوري بطلب المستخدم (لإثبات الوجهة)، إن وُجدت وجهة. */
    public static void runAutoBackupAsync(final Context context, final Callback callback) {
        final Context app = app(context);
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        deliver(callback, runAutoBackupInternal(app, "يدوي"));
                    }
                });
    }

    /** نسخ حاجب لخدمة JobScheduler؛ true إن لم يحن أو نجح. */
    public static boolean maybeAutoBackupBlocking(Context context) {
        final Context app = app(context);
        if (!SyncLogic.isAutoBackupDue(
                System.currentTimeMillis(),
                AppPrefs.autoBackupLastAt(app),
                AppPrefs.autoBackupIntervalDays(app),
                AppPrefs.autoBackupUri(app) != null)) {
            return true;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] ok = {false};
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        ok[0] = runAutoBackupInternal(app, "دوري").success;
                        latch.countDown();
                    }
                });
        try {
            latch.await(2, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ok[0];
    }

    private static Result runAutoBackupInternal(Context app, String reason) {
        String uriString = AppPrefs.autoBackupUri(app);
        if (uriString == null) {
            return new Result(false, tr(app, "لا وجهة نسخ تلقائي مختارة بعد"), 0);
        }
        try {
            // BackupManager.exportJson: مهام+محادثة+إعدادات غير حساسة فقط
            String json = BackupManager.exportJson(app);
            Uri uri = Uri.parse(uriString);
            writeText(app, uri, json);
            String readBack = readText(app, uri, MAX_BACKUP_BYTES);
            if (!SyncLogic.verifyWrite(json, readBack)) {
                throw new VerifyException();
            }
            String msg =
                    tr(
                            app,
                            "حُفظ النسخ الاحتياطي التلقائي وتُحقق منه (بلا مفاتيح API ولا رقم"
                                + " قفل)");
            AppPrefs.recordAutoBackupResult(app, true, msg);
            AppPrefs.appendSyncLog(
                    app,
                    SyncLogic.LOG_BACKUP,
                    true,
                    tf(app, "%s؛ كتابة متحقق منها", reasonLabel(app, reason)));
            return new Result(true, msg, 0);
        } catch (Exception e) {
            SyncLogic.ErrorInfo info = classify(app, e);
            String msg =
                    tf(app, "تعذّر النسخ الاحتياطي التلقائي: %s. %s", info.titleAr, info.fixAr);
            AppPrefs.recordAutoBackupResult(app, false, msg);
            AppPrefs.appendSyncLog(
                    app,
                    SyncLogic.LOG_BACKUP,
                    false,
                    tf(
                            app,
                            "%s؛ %s",
                            reasonLabel(app, reason),
                            SyncLogic.errorKindLabel(info.kind, lang(app))));
            return new Result(false, msg, 0);
        }
    }

    // ---------- تصدير ومشاركة وحالة ----------

    /** تصدير يدوي للنسخ/المشاركة: مهام فقط، بلا محادثة توافقية قديمة. */
    public static String exportJson(Context context) {
        return buildExport(app(context), null).json;
    }

    /** نص مقروء + كتلة JSON لإرساله إلى مساعدك عبر واتساب مثلاً. */
    public static String shareText(Context context) {
        TaskDb db = new TaskDb(context);
        try {
            List<Task> all = db.getAllForSync();
            StringBuilder sb = new StringBuilder();
            sb.append(tr(context, "مهامي من تطبيق «مهامي»:\n"));
            String[] priorities = {
                tr(context, "منخفضة"), tr(context, "متوسطة"), tr(context, "عالية")
            };
            int shown = 0;
            for (Task t : all) {
                if (t.deleted) continue;
                shown++;
                sb.append(t.done ? "✓ " : "○ ").append(t.title);
                sb.append(tf(context, " (أولوية %s", priorities[t.priority]));
                if (t.dueDate != null) {
                    sb.append(tf(context, "، تستحق %s", t.dueDate));
                }
                if (t.focusMinutes > 0) {
                    sb.append(tf(context, "، تركيز %s د", t.focusMinutes));
                }
                sb.append(")\n");
                if (t.notes != null && !t.notes.trim().isEmpty()) {
                    sb.append("   ").append(t.notes.trim()).append("\n");
                }
            }
            if (shown == 0) sb.append(tr(context, "(لا توجد مهام بعد)\n"));
            sb.append(tr(context, "\n--- بيانات المزامنة (JSON) ---\n"));
            sb.append(SyncJson.exportJson(all, null, System.currentTimeMillis()));
            return sb.toString();
        } finally {
            db.close();
        }
    }

    public static String formatLastSync(Context context) {
        long at = AppPrefs.lastSyncAt(context);
        if (at <= 0) return tr(context, "لم تتم مزامنة ناجحة بعد");
        String lang = lang(context);
        String pattern =
                "ar".equals(lang) || "ur".equals(lang)
                        ? "EEEE، d MMMM، HH:mm"
                        : "EEEE, d MMMM, HH:mm";
        String when = new SimpleDateFormat(pattern, I18n.localeFor(lang)).format(new Date(at));
        return tf(context, "آخر مزامنة ناجحة: %s", when);
    }

    public static int pendingCount(Context context) {
        return AppPrefs.syncPendingCount(context);
    }

    /** حالة تفصيلية للعرض (رفع/تنزيل/معلقات/فشل) — بلا روابط ملفات. */
    public static String detailedStatusText(Context context) {
        String text =
                SyncLogic.formatDetailedStatus(
                        System.currentTimeMillis(),
                        isLinked(context),
                        AppPrefs.syncLastUploadAt(context),
                        AppPrefs.syncLastDownloadAt(context),
                        AppPrefs.syncPendingCount(context),
                        AppPrefs.syncConsecutiveFailures(context),
                        AppPrefs.syncLastErrorKind(context),
                        lang(context));
        String diagnostic = AppPrefs.syncMergeDiagnosticText(context);
        return diagnostic.isEmpty() ? text : text + "\n" + diagnostic;
    }

    /**
     * هوية الملف المرتبط للعرض والنسخ (6.2): اسم وبصمة قصيرة وأعداد آخر كتابة ناجحة ووقتا آخر كتابة
     * وقراءة وحالة — بلا URI ولا أسرار. تُلحق هوية آخر قراءة فعلية إن اختلفت عن آخر كتابة (ملف
     * آخر/قديم؟).
     */
    public static String identityReportText(Context context) {
        Context app = app(context);
        String report =
                SyncLogic.buildSyncReport(
                        linkedFileName(app),
                        isLinked(app),
                        AppPrefs.syncIdentityOpen(app),
                        AppPrefs.syncIdentityTotal(app),
                        AppPrefs.syncLastUploadAt(app),
                        AppPrefs.syncLastDownloadAt(app),
                        AppPrefs.syncIdentityFingerprint(app),
                        AppPrefs.syncPendingCount(app),
                        AppPrefs.syncConsecutiveFailures(app),
                        AppPrefs.syncLastErrorKind(app),
                        AppPrefs.syncAssistantPingAt(app),
                        lang(app));
        int readTotal = AppPrefs.syncReadTotal(app);
        String readFingerprint = AppPrefs.syncReadFingerprint(app);
        if (isLinked(app)
                && readTotal >= 0
                && readFingerprint != null
                && !readFingerprint.isEmpty()
                && !readFingerprint.equals(AppPrefs.syncIdentityFingerprint(app))) {
            report +=
                    "\n"
                            + (AppPrefs.syncReadAt(app) > 0
                                    ? tf(
                                            app,
                                            "آخر ملف قُرئ فعلاً: %s مفتوحة من %s كلية، بصمة %s"
                                                + " (%s)",
                                            AppPrefs.syncReadOpen(app),
                                            readTotal,
                                            readFingerprint,
                                            SyncLogic.formatAbsolute(
                                                    AppPrefs.syncReadAt(app), lang(app)))
                                    : tf(
                                            app,
                                            "آخر ملف قُرئ فعلاً: %s مفتوحة من %s كلية، بصمة %s",
                                            AppPrefs.syncReadOpen(app),
                                            readTotal,
                                            readFingerprint));
        }
        return report;
    }

    public static String syncLogText(Context context) {
        return SyncLogic.formatLog(SyncLogic.parseLog(AppPrefs.syncLog(context)), lang(context));
    }

    /** نص سجل قابل للمشاركة التشخيصية: حالة + أحداث منقّاة فقط. */
    public static String shareLogText(Context context) {
        return tr(context, "سجل مزامنة «مهامي» (أحداث تقنية فقط، بلا مهام ولا أسرار)\n")
                + detailedStatusText(context)
                + "\n\n"
                + syncLogText(context);
    }

    /** فك الربط وتحرير إذن الملف وإلغاء الجدولة (يبقى النسخ التلقائي). */
    public static void unlink(Context context) {
        Context app = app(context);
        pendingSyncFilePingAt = 0; // اختبار معلّق يخص الملف القديم
        MAIN.removeCallbacks(DEBOUNCE_RUNNABLE);
        MAIN.removeCallbacks(RETRY_RUNNABLE);
        String uriString = AppPrefs.syncUri(app);
        if (uriString != null) {
            try {
                app.getContentResolver()
                        .releasePersistableUriPermission(
                                Uri.parse(uriString),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
                // الإذن غير موجود أصلاً — لا مشكلة
            }
        }
        AppPrefs.clearSync(app);
        AppPrefs.appendSyncLog(app, SyncLogic.LOG_LINK, true, tr(app, "فُكّ ربط ملف المزامنة"));
        if (!autoBackupEnabled(app)) {
            cancelPeriodicSync(app);
        } else {
            periodicEnsured = false;
            ensurePeriodicSync(app);
        }
    }
}
