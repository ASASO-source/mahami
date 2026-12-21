package io.github.asaso.mahami;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;

/**
 * خدمة أمامية لصوت خلفية التركيز (6.6-beta، نوع mediaPlayback): لازمة لاستمرار الصوت المولّد أثناء
 * قفل الشاشة/الخلفية بأمان على targetSdk 36؛ دونها قد يقتل النظام العملية فيتوقف الصوت عشوائياً.
 * تبدأ فقط بضغطة المستخدم من شاشة التركيز (مقدمة)، وإشعارها واضح بزر تشغيل/إيقاف، وتتوقف عند إغلاق
 * التطبيق من التطبيقات الحديثة. الإيقاف المؤقت للاستراحة/تركيز الصوت يبقي الخدمة قائمة صامتة حتى
 * يستأنف دون بدء خدمة من الخلفية (محظور على أندرويد 12+) عند عودة العمل أو تركيز الصوت.
 *
 * <p>0.6.33: ما دامت الخدمة نشطة تُجدول أيضاً انتقال نهاية المرحلة بمعالج داخلي فيطلق في وقته ما
 * دام المعالج مستيقظاً (صوت يعمل/شاشة مضيئة) ولو تأخر منبّه النظام؛ المنبّه الدقيق/غير الدقيق في
 * FocusStore احتياطي دائم يوقظ الجهاز من النوم، فلا WakeLock طوال الجلسة ولا اعتماد على مسار واحد،
 * وعدم التكرار بمفتاح المرحلة في AmbientEngine وبآلة حالات FocusStore المتزامنة.
 */
public class FocusSoundService extends Service {

    public static final String ACTION_START = "io.github.asaso.mahami.SOUND_START";
    public static final String ACTION_TOGGLE = "io.github.asaso.mahami.SOUND_TOGGLE";
    public static final String ACTION_STOP = "io.github.asaso.mahami.SOUND_STOP";

    private static final String CHANNEL_ID = "focus_sound";
    private static final int NOTIFICATION_ID = 7003;

    public static final int STATE_STOPPED = 0;
    public static final int STATE_PLAYING = 1;

    /** أُوقف مؤقتاً أثناء الاستراحة؛ يستأنف عند عودة العمل. */
    public static final int STATE_PAUSED_AUTO = 2;

    /** أُوقف مؤقتاً لتركيز الصوت (مكالمة/تطبيق آخر/سماعات). */
    public static final int STATE_PAUSED_FOCUS = 3;

    private static volatile int state = STATE_STOPPED;
    private static volatile FocusSoundService instance;

    private AmbientEngine engine;
    private BroadcastReceiver noisyReceiver;

    // معالج انتقال نهاية المرحلة المرتبط بحياة الخدمة (0.6.33)
    private final Handler phaseHandler = new Handler(Looper.getMainLooper());
    private final Runnable phaseTransitionRunnable =
            new Runnable() {
                @Override
                public void run() {
                    FocusStore.AdvanceResult result =
                            FocusStore.advanceIfDue(FocusSoundService.this);
                    if (result.transitions > 0) {
                        // من انتقل أولاً يُشعِر؛ إن سبقه المنبّه أو
                        // الشاشة فلا انتقال هنا ولا إشعار مكرر
                        FocusStore.notifyTransition(FocusSoundService.this, result);
                    }
                    if (instance == FocusSoundService.this && state != STATE_STOPPED) {
                        schedulePhaseTransition();
                    }
                }
            };

    /**
     * إعادة جدولة انتقال المرحلة من حالة FocusStore الحالية: يُستدعى عند تسليح/إلغاء منبّه نهاية
     * المرحلة وعند بدء الخدمة/استئنافها، فتبقى الجدولتان متزامنتين دائماً. بلا خدمة نشطة لا شيء —
     * المنبّه الاحتياطي وحده يكفي.
     */
    public static void refreshPhaseSchedule() {
        FocusSoundService running = instance;
        if (running != null) running.schedulePhaseTransition();
    }

    /** إلغاء جدولة انتقال الخدمة (إيقاف مؤقت/إنهاء جلسة). */
    public static void cancelPhaseSchedule() {
        FocusSoundService running = instance;
        if (running != null) running.cancelPhaseTransition();
    }

    private void schedulePhaseTransition() {
        phaseHandler.removeCallbacks(phaseTransitionRunnable);
        if (state == STATE_STOPPED) return;
        long endAt = FocusStore.endAtMillis(this);
        if (!FocusAlarmLogic.shouldScheduleHandler(FocusStore.isRunning(this), endAt)) {
            return;
        }
        phaseHandler.postDelayed(
                phaseTransitionRunnable,
                FocusAlarmLogic.handlerDelayMs(endAt, System.currentTimeMillis()));
    }

    private void cancelPhaseTransition() {
        phaseHandler.removeCallbacks(phaseTransitionRunnable);
    }

    public static int state() {
        return state;
    }

    public static boolean isActive() {
        return state != STATE_STOPPED && instance != null;
    }

    // ---------- واجهة ثابتة لبقية التطبيق ----------

    /**
     * تشغيل من واجهة أمامية فقط (ضغطة مستخدم). إن كانت الخدمة قائمة متوقفة مؤقتاً تستأنف مباشرة دون
     * Intent جديد.
     */
    public static void startAmbient(Context context) {
        FocusSoundService running = instance;
        if (running != null) {
            running.resumeManually();
            return;
        }
        Intent intent = new Intent(context, FocusSoundService.class);
        intent.setAction(ACTION_START);
        // minSdk 26: startForegroundService متاح دائماً، والنداء
        // من شاشة ظاهرة بضغطة مستخدم فلا يصطدم بحظر الخلفية.
        context.startForegroundService(intent);
    }

    /** إيقاف كامل؛ لا يبدأ خدمة من الخلفية لمجرد إيقافها. */
    public static void stopAmbient(Context context) {
        FocusSoundService running = instance;
        if (running != null) running.stopSelfCleanly();
    }

    /** زر الواجهة: تشغيل/استئناف أو إيقاف كامل. */
    public static void toggleAmbient(Context context) {
        if (state == STATE_PLAYING) {
            stopAmbient(context);
        } else {
            startAmbient(context);
        }
    }

    /** تحديث المزيج أثناء التشغيل (الحفظ يتم في الواجهة). */
    public static void updateMix(Context context, SoundLogic.Mix mix) {
        FocusSoundService running = instance;
        if (running != null && running.engine != null) {
            running.engine.updateMix(mix);
        }
    }

    /**
     * إعادة نشر الإشعار الجاري بلغة الواجهة الحالية عند تغيير اللغة (0.6.14)؛ لا خدمة قائمة = لا
     * شيء، ولا بدء خدمة من الخلفية لمجرد تحديث نص.
     */
    public static void refreshNotificationLanguage() {
        FocusSoundService running = instance;
        if (running != null) running.updateNotification();
    }

    /** قرار الإيقاف التلقائي عند انتقال مرحلة (من AmbientEngine). */
    public static void applyAmbientAction(Context context, int action) {
        FocusSoundService running = instance;
        if (running == null) return;
        switch (action) {
            case SoundLogic.AMBIENT_PAUSE_FOR_BREAK:
                if (state == STATE_PLAYING) {
                    state = STATE_PAUSED_AUTO;
                    if (running.engine != null) {
                        running.engine.setPausedByService(true);
                    }
                    running.updateNotification();
                }
                break;
            case SoundLogic.AMBIENT_STOP:
                running.stopSelfCleanly();
                break;
            case SoundLogic.AMBIENT_RESUME:
                resumeIfAutoPaused(context);
                break;
            default:
                break;
        }
        // الانتقال غيّر نهاية المرحلة التالية أو أوقف الخدمة:
        // إعادة الجدولة من الحالة الجديدة (أو لا شيء إن توقفت)
        if (instance == running) running.schedulePhaseTransition();
    }

    /** استئناف ما أُوقف للاستراحة عند بدء العمل (تلقائياً أو يدوياً). */
    public static void resumeIfAutoPaused(Context context) {
        FocusSoundService running = instance;
        if (running == null || state != STATE_PAUSED_AUTO) return;
        state = STATE_PLAYING;
        if (running.engine != null) {
            running.engine.setPausedByService(false);
        }
        running.updateNotification();
        running.schedulePhaseTransition();
    }

    /** نسيان حالة الإيقاف للاستراحة دون إيقاف الصوت نفسه. */
    public static void clearAutoPaused(Context context) {
        if (state == STATE_PAUSED_AUTO) {
            // الجلسة انتهت والصوت باقٍ بطلب المستخدم: يعود يعمل
            // بدل بقائه صامتاً بلا سبب.
            resumeIfAutoPaused(context);
        }
    }

    // ---------- دورة حياة الخدمة ----------

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ensureChannel(this);
        engine = new AmbientEngine(this, AmbientEngine.loadMix(this));
        engine.setFocusCallback(
                new AmbientEngine.FocusCallback() {
                    @Override
                    public void onFocusPaused(boolean resumable) {
                        if (state == STATE_PLAYING) {
                            state = STATE_PAUSED_FOCUS;
                            updateNotification();
                        }
                    }

                    @Override
                    public void onFocusRestored() {
                        if (state != STATE_PAUSED_FOCUS) return;
                        // عاد التركيز أثناء استراحة مع إيقاف تلقائي لها:
                        // يبقى صامتاً حتى عودة العمل بدل الانفجار في الاستراحة.
                        if (PomodoroLogic.isBreak(FocusStore.currentPhase(FocusSoundService.this))
                                && AmbientEngine.autoStopMode(FocusSoundService.this)
                                        == SoundLogic.AUTO_STOP_AT_BREAK
                                && engine != null) {
                            state = STATE_PAUSED_AUTO;
                            engine.setPausedByService(true);
                        } else {
                            state = STATE_PLAYING;
                        }
                        updateNotification();
                    }
                });
        // فصل السماعات: إيقاف مؤقت بدل انفجار الصوت من المكبر.
        noisyReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (state == STATE_PLAYING && engine != null) {
                            state = STATE_PAUSED_FOCUS;
                            engine.setPausedByService(true);
                            updateNotification();
                        }
                    }
                };
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(noisyReceiver, filter);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        // خدمة أمامية بدأت بـ startForegroundService يجب أن تنادي
        // startForeground فوراً مهما كان الإجراء، حتى الإيقاف.
        startForegroundWithNotification();
        // جدولة انتقال المرحلة مرتبطة بالخدمة النشطة (0.6.33)؛
        // مسارات الإيقاف أدناه تلغيها في stopSelfCleanly
        schedulePhaseTransition();
        if (ACTION_STOP.equals(action)) {
            stopSelfCleanly();
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE.equals(action)) {
            if (state == STATE_PLAYING) {
                stopSelfCleanly();
            } else {
                resumeManually();
            }
            return START_NOT_STICKY;
        }
        // ACTION_START أو إعادة تشغيل بلا إجراء: بدء/استئناف
        if (state == STATE_STOPPED) {
            engine.updateMix(AmbientEngine.loadMix(this));
            if (engine.start()) {
                state = STATE_PLAYING;
                updateNotification();
            } else {
                Toast.makeText(this, I18n.t(this, "تعذّر تشغيل الصوت الآن"), Toast.LENGTH_SHORT)
                        .show();
                stopSelfCleanly();
            }
        } else if (state != STATE_PLAYING) {
            resumeManually();
        }
        schedulePhaseTransition();
        return START_NOT_STICKY;
    }

    private void resumeManually() {
        if (engine == null) return;
        // مصدر الحالة الموحّد (6.8): كل بدء/استئناف يقرأ المزيج
        // المحفوظ المعروض في الواجهة، فلا يعمل صوت بمزيج قديم
        // بينما المنزلقات تعرض قيماً أخرى (ملاحظة 0٪).
        engine.updateMix(AmbientEngine.loadMix(this));
        if (state == STATE_STOPPED) {
            if (!engine.start()) {
                Toast.makeText(this, I18n.t(this, "تعذّر تشغيل الصوت الآن"), Toast.LENGTH_SHORT)
                        .show();
                stopSelfCleanly();
                return;
            }
        } else if (!engine.resumeManually()) {
            Toast.makeText(this, I18n.t(this, "تعذّر تشغيل الصوت الآن"), Toast.LENGTH_SHORT).show();
            return;
        }
        state = STATE_PLAYING;
        updateNotification();
        schedulePhaseTransition();
    }

    private void stopSelfCleanly() {
        state = STATE_STOPPED;
        cancelPhaseTransition();
        AmbientEngine.stopTone();
        if (engine != null) engine.stop();
        stopForeground(true);
        stopSelf();
    }

    /** سحب التطبيق من التطبيقات الحديثة = إغلاق: إيقاف نظيف. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopSelfCleanly();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        state = STATE_STOPPED;
        cancelPhaseTransition();
        if (instance == this) instance = null;
        if (noisyReceiver != null) {
            try {
                unregisterReceiver(noisyReceiver);
            } catch (Exception ignored) {
            }
            noisyReceiver = null;
        }
        if (engine != null) {
            engine.stop();
            engine = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------- الإشعار ----------

    private void startForegroundWithNotification() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification() {
        NotificationManager nm =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || state == STATE_STOPPED) return;
        try {
            nm.notify(NOTIFICATION_ID, buildNotification());
        } catch (SecurityException ignored) {
            // إذن الإشعارات مرفوض: الخدمة تعمل والإشعار مخفي
        }
    }

    private Notification buildNotification() {
        String text;
        if (state == STATE_PAUSED_AUTO) {
            text = I18n.t(this, "متوقف مؤقتاً أثناء الاستراحة");
        } else if (state == STATE_PAUSED_FOCUS) {
            text = I18n.t(this, "متوقف مؤقتاً — تطبيق آخر يستخدم الصوت");
        } else {
            text = I18n.t(this, "يعمل الآن — اضغط لفتح التركيز");
        }
        Intent open = new Intent(this, FocusActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content =
                PendingIntent.getActivity(
                        this,
                        NOTIFICATION_ID,
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent toggle = new Intent(this, FocusSoundService.class);
        toggle.setAction(ACTION_TOGGLE);
        PendingIntent toggleIntent =
                PendingIntent.getService(
                        this,
                        NOTIFICATION_ID + 1,
                        toggle,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String toggleLabel =
                state == STATE_PLAYING ? I18n.t(this, "إيقاف الصوت") : I18n.t(this, "تشغيل الصوت");
        boolean darkMode = AppPrefs.isDark(this);
        int accent = BackgroundLogic.palette(UiPrefs.theme(this, darkMode), darkMode).teal;
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_focus)
                .setColor(accent)
                .setContentTitle(I18n.t(this, "صوت التركيز"))
                .setContentText(text)
                .setContentIntent(content)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(
                        new Notification.Action.Builder(
                                        Icon.createWithResource(this, R.drawable.ic_stat_focus),
                                        toggleLabel,
                                        toggleIntent)
                                .build())
                .build();
    }

    private static void ensureChannel(Context context) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        I18n.t(context, "صوت التركيز"),
                        NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(I18n.t(context, "صوت خلفية مولّد أثناء التركيز"));
        channel.setSound(null, null);
        channel.enableVibration(false);
        nm.createNotificationChannel(channel);
    }
}
