package io.github.asaso.mahami;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/**
 * نغمة تذكير المهام واهتزازها (0.6.25): اختيار المستخدم (نغمة حقيقية من assets/tones أو صوت إشعارات
 * النظام أو صامت، مستوى صوت، نمط اهتزاز) محفوظ محلياً فقط في mahami_reminder_alert — لا مزامنة ولا
 * نسخة احتياطية، كأصوات التركيز.
 *
 * <p>آلية التنبيه (قرار موثّق في ReminderSoundLogic): قناة إشعار واحدة صامتة بلا اهتزاز، والتطبيق
 * يشغّل النغمة بنفسه عند وصول التذكير عبر MediaPlayer من الأصل مباشرة (لا نسخ لملف ولا FileProvider
 * ولا أصوات مولّدة؛ فشل التشغيل صمت آمن). هكذا يطبَّق مستوى الصوت فعلاً وتطابق المعاينةُ الواقعَ،
 * ولا تتراكم قنوات بحسب الاختيار في إعدادات النظام. المقايضة الصادقة: نحترم يدوياً الوضع
 * الصامت/الاهتزاز و«عدم الإزعاج» (ما لم يخوّل المستخدم القناة بتجاوزه من إعدادات النظام)، ونبقي
 * عملية المستقبِل حية أثناء النغمة القصيرة بـ goAsync.
 */
public final class ReminderAlert {
    private ReminderAlert() {}

    private static final String PREFS = "mahami_reminder_alert";
    private static final String KEY_TONE = "tone";
    private static final String KEY_VOLUME = "volume";
    private static final String KEY_VIBRATE = "vibrate";

    /** سقف مدة نغمة التذكير: تنبيه خفيف لا رنين ممتد. */
    private static final int MAX_TONE_MS = 5000;

    private static final int FADE_MS = 400;

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int tone(Context context) {
        return ReminderSoundLogic.sanitizeTone(
                prefs(context).getInt(KEY_TONE, ReminderSoundLogic.DEFAULT_TONE));
    }

    public static void setTone(Context context, int tone) {
        prefs(context).edit().putInt(KEY_TONE, ReminderSoundLogic.sanitizeTone(tone)).apply();
    }

    public static int volume(Context context) {
        return ReminderSoundLogic.sanitizeVolume(
                prefs(context).getInt(KEY_VOLUME, ReminderSoundLogic.DEFAULT_VOLUME));
    }

    public static void setVolume(Context context, int volume) {
        prefs(context).edit().putInt(KEY_VOLUME, ReminderSoundLogic.sanitizeVolume(volume)).apply();
    }

    public static int vibrate(Context context) {
        return ReminderSoundLogic.sanitizeVibrate(
                prefs(context).getInt(KEY_VIBRATE, ReminderSoundLogic.DEFAULT_VIBRATE));
    }

    public static void setVibrate(Context context, int pattern) {
        prefs(context)
                .edit()
                .putInt(KEY_VIBRATE, ReminderSoundLogic.sanitizeVibrate(pattern))
                .apply();
    }

    // ---------- قناة الإشعار الصامتة ----------

    /**
     * يضمن قناة التذكيرات الصامتة (أهمية عالية للظهور، بلا صوت ولا اهتزاز من القناة: التنبيه من
     * التطبيق نفسه)، وينظّف القناة القديمة فقط إن لم يخصّصها المستخدم في إعدادات النظام. قناة قائمة
     * لا تُعاد كتابة أهميتها/إعداداتها أبداً: أندرويد يديرها بعد إنشائها والمستخدم يعدّلها من
     * النظام.
     */
    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (nm.getNotificationChannel(ReminderSoundLogic.CHANNEL_ID) == null) {
            NotificationChannel channel =
                    new NotificationChannel(
                            ReminderSoundLogic.CHANNEL_ID,
                            I18n.t(context, "تذكيرات المهام"),
                            NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription(I18n.t(context, "تنبيه عند وقت تذكير مهمة"));
            channel.setSound(null, null);
            channel.enableVibration(false);
            nm.createNotificationChannel(channel);
        }
        cleanupLegacyChannel(context, nm);
    }

    private static void cleanupLegacyChannel(Context context, NotificationManager nm) {
        try {
            NotificationChannel legacy =
                    nm.getNotificationChannel(ReminderSoundLogic.LEGACY_CHANNEL_ID);
            if (legacy == null) return;
            Uri defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            Uri sound = legacy.getSound();
            boolean soundIsDefault =
                    sound == null ? defaultSound == null : sound.equals(defaultSound);
            int visibility = legacy.getLockscreenVisibility();
            boolean lockscreenHidden =
                    visibility == Notification.VISIBILITY_PRIVATE
                            || visibility == Notification.VISIBILITY_SECRET;
            if (ReminderSoundLogic.legacyChannelDeletable(
                    legacy.getImportance() == NotificationManager.IMPORTANCE_HIGH,
                    soundIsDefault,
                    legacy.shouldVibrate(),
                    legacy.canBypassDnd(),
                    lockscreenHidden)) {
                nm.deleteNotificationChannel(ReminderSoundLogic.LEGACY_CHANNEL_ID);
            }
            // مخصّصة من المستخدم: تبقى كما هي دون مساس، وإن لم
            // تعد مستعملة؛ حذفها كان سيمحو إعداداته في النظام.
        } catch (Exception ignored) {
            // التنظيف تجميلي؛ الإشعار نفسه لا يتوقف عليه
        }
    }

    // ---------- التنبيه والمعاينة ----------

    /**
     * تنبيه تذكير فعلي وفق الاختيار المحفوظ، محترماً الصامت/ الاهتزاز/«عدم الإزعاج»/المكالمة.
     * onDone يُستدعى مرة واحدة عند انتهاء النغمة أو فوراً إن لا نغمة (المستقبِل يحرّر goAsync
     * عنده)؛ قد يُستدعى على الخيط الرئيسي.
     */
    public static void playAlert(final Context context, final Runnable onDone) {
        final Context app = context.getApplicationContext();
        ensureChannel(app);
        int effectiveTone =
                CustomSoundLogic.resolveNotificationTone(
                        tone(app),
                        CustomSoundStore.hasCustom(app, CustomSoundLogic.SLOT_NOTIFICATION));
        int decision =
                ReminderSoundLogic.alertDecision(
                        effectiveTone,
                        volume(app),
                        vibrate(app),
                        ringerMode(app),
                        interruptionFilter(app),
                        channelBypassesDnd(app));
        if (ReminderSoundLogic.decisionVibrates(decision)) {
            vibrateNow(app, vibrate(app));
        }
        if (!ReminderSoundLogic.decisionPlaysSound(decision) || inCall(app)) {
            runDone(onDone);
            return;
        }
        playTone(app, effectiveTone, volume(app), false, onDone);
    }

    /**
     * معاينة من الإعدادات بضغطة صريحة: تُسمع النغمة المختارة بمستواها الحالي ويهتز النمط المختار،
     * حتى لو كان الهاتف صامتاً/في «عدم الإزعاج» (التنبيه الفعلي يحترمهما؛ موضّح في الإعدادات).
     * الصامت لا صوت له في المعاينة أيضاً.
     */
    public static void preview(Context context) {
        Context app = context.getApplicationContext();
        if (vibrate(app) != ReminderSoundLogic.VIBRATE_NONE) {
            vibrateNow(app, vibrate(app));
        }
        int effectiveTone =
                CustomSoundLogic.resolveNotificationTone(
                        tone(app),
                        CustomSoundStore.hasCustom(app, CustomSoundLogic.SLOT_NOTIFICATION));
        if (effectiveTone == ReminderSoundLogic.TONE_SILENT || volume(app) <= 0) {
            stop();
            return;
        }
        playTone(app, effectiveTone, volume(app), true, null);
    }

    /**
     * معاينة الصوت المخصص نفسه من صفّه في الإعدادات ولو لم يكن النغمة المختارة حالياً، بمستوى
     * التذكير واهتزازه القائمين؛ بلا ملف مخصص تعاين الاختيار الحالي.
     */
    public static void previewCustom(Context context) {
        Context app = context.getApplicationContext();
        if (!CustomSoundStore.hasCustom(app, CustomSoundLogic.SLOT_NOTIFICATION)) {
            preview(app);
            return;
        }
        if (vibrate(app) != ReminderSoundLogic.VIBRATE_NONE) {
            vibrateNow(app, vibrate(app));
        }
        if (volume(app) <= 0) {
            stop();
            return;
        }
        playTone(app, ReminderSoundLogic.TONE_CUSTOM, volume(app), true, null);
    }

    /** معاينة نمط اهتزاز وحده عند اختياره في الإعدادات. */
    public static void previewVibration(Context context, int pattern) {
        vibrateNow(context.getApplicationContext(), pattern);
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

    private static boolean channelBypassesDnd(Context context) {
        if (Build.VERSION.SDK_INT < 26) return false;
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;
        NotificationChannel channel = nm.getNotificationChannel(ReminderSoundLogic.CHANNEL_ID);
        return channel != null && channel.canBypassDnd();
    }

    private static boolean inCall(Context context) {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        int mode = am.getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION;
    }

    private static void vibrateNow(Context context, int pattern) {
        long[] waveform = ReminderSoundLogic.vibrationPattern(pattern);
        if (waveform == null) return;
        try {
            Vibrator vibrator;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager manager =
                        (VibratorManager)
                                context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vibrator = manager == null ? null : manager.getDefaultVibrator();
            } else {
                vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vibrator == null || !vibrator.hasVibrator()) return;
            vibrator.vibrate(VibrationEffect.createWaveform(waveform, -1));
        } catch (Exception ignored) {
            // الاهتزاز اختياري؛ النغمة والإشعار وصلا
        }
    }

    // ---------- تشغيل نغمة واحدة ----------

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static MediaPlayer player;
    private static Runnable pendingDone;
    private static Runnable stopRunnable;
    private static AudioFocusRequest focusRequest;
    private static AudioManager focusManager;

    /**
     * يشغّل نغمة واحدة (أصل حقيقي أو صوت نظام) بمستوى الصوت، بسقف MAX_TONE_MS وتلاشٍ أخير قصير.
     * نغمة جديدة توقف السابقة وتحرّر منتظرها. أي فشل صمت آمن مع تحرير onDone.
     */
    private static synchronized void playTone(
            Context app, int tone, int volume, boolean preview, Runnable onDone) {
        playToneInternal(app, tone, volume, preview, onDone, true);
    }

    private static synchronized void playToneInternal(
            Context app,
            int tone,
            int volume,
            boolean preview,
            Runnable onDone,
            boolean allowCustomFallback) {
        stopLocked();
        MediaPlayer mp = new MediaPlayer();
        try {
            int filter = interruptionFilter(app);
            boolean mutedBySystem =
                    ringerMode(app) != ReminderSoundLogic.RINGER_NORMAL
                            || (filter != ReminderSoundLogic.FILTER_ALL
                                    && filter != ReminderSoundLogic.FILTER_UNKNOWN);
            int usage =
                    preview && mutedBySystem
                            ? AudioAttributes.USAGE_ALARM
                            : AudioAttributes.USAGE_NOTIFICATION;
            AudioAttributes attrs =
                    new AudioAttributes.Builder()
                            .setUsage(usage)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
            mp.setAudioAttributes(attrs);
            String asset = ReminderSoundLogic.toneAsset(tone);
            if (tone == ReminderSoundLogic.TONE_CUSTOM) {
                // صوت مخصص قصير من جهاز المستخدم (0.6.33):
                // ملف خاص بالتطبيق، بنفس السقف والتلاشي
                // والمستوى؛ فساده يرجع لصوت النظام أدناه
                mp.setDataSource(
                        CustomSoundStore.customFile(app, CustomSoundLogic.SLOT_NOTIFICATION)
                                .getAbsolutePath());
            } else if (asset != null) {
                AssetFileDescriptor afd = app.getAssets().openFd(asset);
                try {
                    mp.setDataSource(
                            afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                } finally {
                    afd.close();
                }
            } else {
                Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                if (uri == null) {
                    mp.release();
                    runDone(onDone);
                    return;
                }
                mp.setDataSource(app, uri);
            }
            float gain = ReminderSoundLogic.volumeGain(volume);
            mp.setVolume(gain, gain);
            mp.setOnCompletionListener(
                    new MediaPlayer.OnCompletionListener() {
                        @Override
                        public void onCompletion(MediaPlayer done) {
                            synchronized (ReminderAlert.class) {
                                if (player == done) stopLocked();
                            }
                        }
                    });
            mp.setOnErrorListener(
                    new MediaPlayer.OnErrorListener() {
                        @Override
                        public boolean onError(MediaPlayer err, int what, int extra) {
                            synchronized (ReminderAlert.class) {
                                if (player == err) stopLocked();
                            }
                            return true;
                        }
                    });
            mp.prepare();
            player = mp;
            pendingDone = onDone;
            requestDuck(app, attrs);
            mp.start();
            scheduleStopLocked(gain);
        } catch (Exception e) {
            try {
                mp.release();
            } catch (Exception ignored) {
            }
            if (player == mp) {
                player = null;
                pendingDone = null;
            }
            if (allowCustomFallback && tone == ReminderSoundLogic.TONE_CUSTOM) {
                // ملف مخصص فاسد/محذوف بين الفحص والتشغيل:
                // صوت النظام بدل صمت، ومنتظر الإنهاء يبقى
                // مربوطاً بالمحاولة الثانية لا يُحرَّر مبكراً
                playToneInternal(
                        app, ReminderSoundLogic.TONE_SYSTEM, volume, preview, onDone, false);
                return;
            }
            runDone(onDone);
        }
    }

    /** إيقاف أي نغمة جارية وتحرير منتظرها. */
    public static synchronized void stop() {
        stopLocked();
    }

    private static void scheduleStopLocked(final float gain) {
        final MediaPlayer current = player;
        stopRunnable =
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (ReminderAlert.class) {
                            if (player != current) return;
                            // تلاشٍ أخير بدل قطع مفاجئ عند السقف
                            fadeStepLocked(current, gain, 4);
                        }
                    }
                };
        MAIN.postDelayed(stopRunnable, MAX_TONE_MS - FADE_MS);
    }

    private static void fadeStepLocked(
            final MediaPlayer current, final float gain, final int stepsLeft) {
        if (player != current) return;
        if (stepsLeft <= 0) {
            stopLocked();
            return;
        }
        float g = gain * stepsLeft / 5f;
        try {
            current.setVolume(g, g);
        } catch (Exception ignored) {
        }
        MAIN.postDelayed(
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (ReminderAlert.class) {
                            fadeStepLocked(current, gain, stepsLeft - 1);
                        }
                    }
                },
                FADE_MS / 5);
    }

    private static void stopLocked() {
        if (stopRunnable != null) {
            MAIN.removeCallbacks(stopRunnable);
            stopRunnable = null;
        }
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
        abandonDuck();
        Runnable done = pendingDone;
        pendingDone = null;
        runDone(done);
    }

    private static void runDone(Runnable done) {
        if (done == null) return;
        try {
            done.run();
        } catch (Exception ignored) {
        }
    }

    /** خفض صوت غيرنا مؤقتاً أثناء النغمة القصيرة، كإشعارات النظام. */
    private static void requestDuck(Context app, AudioAttributes attrs) {
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            focusRequest =
                    new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                            .setAudioAttributes(attrs)
                            .build();
            focusManager = am;
            am.requestAudioFocus(focusRequest);
        } catch (Exception ignored) {
            focusRequest = null;
            focusManager = null;
        }
    }

    private static void abandonDuck() {
        try {
            if (focusManager != null && focusRequest != null) {
                focusManager.abandonAudioFocusRequest(focusRequest);
            }
        } catch (Exception ignored) {
        }
        focusRequest = null;
        focusManager = null;
    }
}
