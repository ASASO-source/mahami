package io.github.asaso.mahami;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;

/**
 * خدمة أمامية لصوت حركة الثواني أثناء العدّ التنازلي (0.6.33، نوع mediaPlayback كصوت خلفية
 * التركيز): نبضة قصيرة كل ثانية بمستوى مستقل، افتراضيها التسجيل الحقيقي «تنبيه قصير» أو صوت مخصص
 * قصير من جهاز المستخدم.
 *
 * <p>لا تعمل خارج جلسة أبداً: sync يبدأها فقط عند تفعيل الخيار وجلسة جارية فعلاً، وكل نبضة تعيد فحص
 * الجلسة والمتبقي والصامت/«عدم الإزعاج»/المكالمة قبل أن تُسمع (CustomSoundLogic.shouldTick)،
 * وانتهاء/إيقاف الجلسة ينهي الخدمة. تبدأ من واجهة أمامية فقط (بدء جلسة أو تفعيل الخيار أثناءها) فلا
 * تصطدم بحظر بدء الخدمات من الخلفية، وإشعارها واضح بزر إيقاف صوت الثواني، وتتوقف عند إغلاق التطبيق
 * من التطبيقات الحديثة كصوت الخلفية.
 */
public class TickSoundService extends Service {

    public static final String ACTION_START = "io.github.asaso.mahami.TICK_START";
    public static final String ACTION_STOP = "io.github.asaso.mahami.TICK_STOP";

    private static final String CHANNEL_ID = "tick_sound";
    private static final int NOTIFICATION_ID = 7004;

    private static volatile TickSoundService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private String loadedSignature = "";
    private boolean looping;

    private final Runnable tickRunnable =
            new Runnable() {
                @Override
                public void run() {
                    // looping تبقى true أثناء الخطوة: مزامنة انتقال
                    // مرحلة داخل advanceIfDue تستدعي refresh، ولو
                    // رأت الحلقة متوقفة لجدولت نبضة ثانية مزدوجة
                    step();
                }
            };

    // ---------- واجهة ثابتة لبقية التطبيق ----------

    /**
     * مزامنة الخدمة مع الحالة الفعلية: بدء إن فعّل المستخدم صوت الثواني وجلسة عدّ تنازلي جارية
     * الآن، وإيقاف في غير ذلك. آمنة من أي خيط/سياق: بدء خدمة أمامية محظور من الخلفية يُبتلع بهدوء
     * ويُعاد عند فتح شاشة التركيز أو بدء جلسة من الواجهة.
     */
    public static void sync(Context context) {
        Context app = context.getApplicationContext();
        boolean shouldRun =
                CustomSoundLogic.tickServiceShouldRun(
                        CustomSoundStore.tickEnabled(app),
                        CustomSoundStore.tickVolume(app),
                        FocusStore.hasSession(app),
                        FocusStore.isRunning(app),
                        FocusStore.remainingMillis(app));
        TickSoundService running = instance;
        if (!shouldRun) {
            if (running != null) running.stopSelfCleanly();
            return;
        }
        if (running != null) {
            running.refresh();
            return;
        }
        try {
            Intent intent = new Intent(app, TickSoundService.class);
            intent.setAction(ACTION_START);
            app.startForegroundService(intent);
        } catch (Exception ignored) {
            // بدء من الخلفية محظور على أندرويد 12+: لا نبضة
            // حتى يفتح المستخدم التركيز/يبدأ من الواجهة
        }
    }

    /** إعادة نشر الإشعار بلغة الواجهة الحالية عند تغييرها. */
    public static void refreshNotificationLanguage() {
        TickSoundService running = instance;
        if (running != null) running.updateNotification();
    }

    public static boolean isActive() {
        return instance != null;
    }

    // ---------- معاينة من الواجهة ----------

    private static MediaPlayer previewPlayer;

    /**
     * معاينة نبضة واحدة بضغطة صريحة بمستوى الثواني الحالي ومصدرها الحالي، تُسمع حتى في الصامت
     * كمعاينة نغمة التذكير (النبض الفعلي يحترمه؛ موضّح في الواجهة).
     */
    public static synchronized void previewTick(Context context) {
        Context app = context.getApplicationContext();
        stopPreviewLocked();
        MediaPlayer mp = new MediaPlayer();
        try {
            mp.setAudioAttributes(
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
            setTickDataSource(app, mp);
            float gain = CustomSoundLogic.volumeGain(Math.max(1, CustomSoundStore.tickVolume(app)));
            mp.setVolume(gain, gain);
            mp.setOnCompletionListener(
                    new MediaPlayer.OnCompletionListener() {
                        @Override
                        public void onCompletion(MediaPlayer done) {
                            synchronized (TickSoundService.class) {
                                if (previewPlayer == done) {
                                    stopPreviewLocked();
                                }
                            }
                        }
                    });
            mp.prepare();
            previewPlayer = mp;
            mp.start();
        } catch (Exception e) {
            try {
                mp.release();
            } catch (Exception ignored) {
            }
            if (previewPlayer == mp) previewPlayer = null;
        }
    }

    private static void stopPreviewLocked() {
        if (previewPlayer != null) {
            try {
                previewPlayer.stop();
            } catch (Exception ignored) {
            }
            try {
                previewPlayer.release();
            } catch (Exception ignored) {
            }
            previewPlayer = null;
        }
    }

    /** مصدر النبضة: المخصص المختار الموجود، وإلا الافتراضي. */
    private static void setTickDataSource(Context app, MediaPlayer mp) throws Exception {
        if (CustomSoundStore.tickUsesCustom(app)) {
            File file = CustomSoundStore.customFile(app, CustomSoundLogic.SLOT_TICK);
            mp.setDataSource(file.getAbsolutePath());
            return;
        }
        AssetFileDescriptor afd = app.getAssets().openFd(CustomSoundLogic.DEFAULT_TICK_ASSET);
        try {
            mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
        } finally {
            afd.close();
        }
    }

    // ---------- دورة حياة الخدمة ----------

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ensureChannel(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        // خدمة أمامية بدأت بـ startForegroundService يجب أن
        // تنادي startForeground فوراً مهما كان الإجراء
        startForegroundWithNotification();
        if (ACTION_STOP.equals(action)) {
            // زر الإشعار يطفئ الخيار نفسه لا الخدمة فقط،
            // فلا تعود النبضة عند مزامنة تالية بلا طلب
            CustomSoundStore.setTickEnabled(this, false);
            stopSelfCleanly();
            return START_NOT_STICKY;
        }
        refresh();
        return START_NOT_STICKY;
    }

    /** إعادة فحص فورية: بدء الحلقة أو إيقاف الخدمة. */
    private void refresh() {
        if (!CustomSoundLogic.tickServiceShouldRun(
                CustomSoundStore.tickEnabled(this),
                CustomSoundStore.tickVolume(this),
                FocusStore.hasSession(this),
                FocusStore.isRunning(this),
                FocusStore.remainingMillis(this))) {
            stopSelfCleanly();
            return;
        }
        updateNotification();
        if (!looping) {
            looping = true;
            handler.postDelayed(
                    tickRunnable,
                    CustomSoundLogic.nextTickDelayMs(FocusStore.remainingMillis(this)));
        }
    }

    /**
     * خطوة نبضة عند حدّ ثانية من العدّ التنازلي: حسم أي انتقال مرحلة مستحق أولاً (نغمته المركزية
     * أولى من النبضة فلا تتراكبان)، ثم فحص كامل قبل الإسماع، ثم جدولة الحدّ التالي من المتبقي
     * الفعلي فلا انجراف.
     */
    private void step() {
        FocusStore.AdvanceResult result = FocusStore.advanceIfDue(this);
        if (!CustomSoundLogic.tickServiceShouldRun(
                CustomSoundStore.tickEnabled(this),
                CustomSoundStore.tickVolume(this),
                FocusStore.hasSession(this),
                FocusStore.isRunning(this),
                FocusStore.remainingMillis(this))) {
            stopSelfCleanly();
            return;
        }
        if (result.transitions == 0
                && CustomSoundLogic.shouldTick(
                        CustomSoundStore.tickEnabled(this),
                        CustomSoundStore.tickVolume(this),
                        FocusStore.hasSession(this),
                        FocusStore.isRunning(this),
                        FocusStore.remainingMillis(this),
                        ringerMode(this),
                        interruptionFilter(this),
                        CustomSoundStore.tickOverrideSilent(this),
                        inCall(this))) {
            playTick();
        }
        looping = true;
        handler.postDelayed(
                tickRunnable, CustomSoundLogic.nextTickDelayMs(FocusStore.remainingMillis(this)));
    }

    /**
     * إسماع نبضة واحدة من مشغّل مهيأ سلفاً (لا إنشاء كل ثانية): يعاد تحميله فقط عند تغيّر
     * المصدر/التجاوز، ونبضة جديدة تقطع بقية سابقتها إن طالت عن ثانية. فشل المخصص يرجع للافتراضي
     * الحقيقي مرة، وفشله صمت آمن بلا صوت مولّد بديل.
     */
    private void playTick() {
        try {
            String signature = signature();
            if (player == null || !signature.equals(loadedSignature)) {
                loadPlayer(signature);
            }
            if (player == null) return;
            float gain = CustomSoundLogic.volumeGain(CustomSoundStore.tickVolume(this));
            player.setVolume(gain, gain);
            if (player.isPlaying()) {
                player.seekTo(0);
            } else {
                player.seekTo(0);
                player.start();
            }
        } catch (Exception e) {
            releasePlayer();
            // مصدر مخصص فاسد: نبضة افتراضية بدل صمت دائم
            if (CustomSoundStore.tickUsesCustom(this)) {
                CustomSoundStore.setTickCustomSelected(this, false);
                try {
                    loadPlayer(signature());
                    if (player != null) {
                        float gain = CustomSoundLogic.volumeGain(CustomSoundStore.tickVolume(this));
                        player.setVolume(gain, gain);
                        player.start();
                    }
                } catch (Exception ignored) {
                    releasePlayer();
                }
            }
        }
    }

    private String signature() {
        boolean custom = CustomSoundStore.tickUsesCustom(this);
        long stamp =
                custom
                        ? CustomSoundStore.customFile(this, CustomSoundLogic.SLOT_TICK)
                                .lastModified()
                        : 0;
        return (custom ? "custom" : "default")
                + "@"
                + stamp
                + ":"
                + (CustomSoundStore.tickOverrideSilent(this) ? "alarm" : "notification");
    }

    private void loadPlayer(String signature) throws Exception {
        releasePlayer();
        MediaPlayer mp = new MediaPlayer();
        int usage =
                CustomSoundStore.tickOverrideSilent(this)
                        ? AudioAttributes.USAGE_ALARM
                        : AudioAttributes.USAGE_NOTIFICATION;
        mp.setAudioAttributes(
                new AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
        setTickDataSource(this, mp);
        mp.setOnErrorListener(
                new MediaPlayer.OnErrorListener() {
                    @Override
                    public boolean onError(MediaPlayer err, int what, int extra) {
                        if (player == err) releasePlayer();
                        return true;
                    }
                });
        mp.prepare();
        player = mp;
        loadedSignature = signature;
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            try {
                player.release();
            } catch (Exception ignored) {
            }
            player = null;
        }
        loadedSignature = "";
    }

    private static int ringerMode(Context context) {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return ReminderSoundLogic.RINGER_NORMAL;
        int mode = am.getRingerMode();
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            return ReminderSoundLogic.RINGER_SILENT;
        }
        if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            return ReminderSoundLogic.RINGER_VIBRATE;
        }
        return ReminderSoundLogic.RINGER_NORMAL;
    }

    private static int interruptionFilter(Context context) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return ReminderSoundLogic.FILTER_UNKNOWN;
        try {
            return nm.getCurrentInterruptionFilter();
        } catch (Exception e) {
            return ReminderSoundLogic.FILTER_UNKNOWN;
        }
    }

    private static boolean inCall(Context context) {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        int mode = am.getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION;
    }

    private void stopSelfCleanly() {
        handler.removeCallbacks(tickRunnable);
        looping = false;
        releasePlayer();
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
        handler.removeCallbacks(tickRunnable);
        looping = false;
        releasePlayer();
        if (instance == this) instance = null;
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
        if (nm == null) return;
        try {
            nm.notify(NOTIFICATION_ID, buildNotification());
        } catch (SecurityException ignored) {
            // إذن الإشعارات مرفوض: الخدمة تعمل والإشعار مخفي
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, FocusActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content =
                PendingIntent.getActivity(
                        this,
                        NOTIFICATION_ID,
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, TickSoundService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopIntent =
                PendingIntent.getService(
                        this,
                        NOTIFICATION_ID + 1,
                        stop,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        boolean darkMode = AppPrefs.isDark(this);
        int accent = BackgroundLogic.palette(UiPrefs.theme(this, darkMode), darkMode).teal;
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_focus)
                .setColor(accent)
                .setContentTitle(I18n.t(this, "صوت حركة الثواني"))
                .setContentText(I18n.t(this, "يعمل أثناء العدّ التنازلي فقط"))
                .setContentIntent(content)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(
                        new Notification.Action.Builder(
                                        Icon.createWithResource(this, R.drawable.ic_stat_focus),
                                        I18n.t(this, "إيقاف صوت الثواني"),
                                        stopIntent)
                                .build())
                .build();
    }

    private static void ensureChannel(Context context) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        I18n.t(context, "صوت حركة الثواني"),
                        NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(I18n.t(context, "نبضة كل ثانية أثناء عدّ التركيز التنازلي"));
        channel.setSound(null, null);
        channel.enableVibration(false);
        nm.createNotificationChannel(channel);
    }
}
