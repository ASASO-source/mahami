package io.github.asaso.mahami;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * يستقبل منبّه نهاية مرحلة بومودورو/تركيز الاحتياطي: انتقال + إشعار + اهتزاز + نغمة. 0.6.33: لا
 * يعود فوراً كما كان — goAsync مع WakeLock جزئي مؤقت وخيط خلفي يبقي العملية والمعالج حيّين حتى
 * تكتمل النغمة عند انطفاء الشاشة، ثم يُحرَّر كل شيء؛ بلا هذا كان النظام ينام أو يقتل العملية في
 * منتصف فكّ النغمة/تشغيلها فتسقط. إن سبقه معالج الخدمة الأمامية أو الشاشة إلى الانتقال فلا انتقال
 * هنا ولا نغمة مكررة (آلة حالات متزامنة + مفتاح مرحلة في AmbientEngine).
 */
public class FocusAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        final PowerManager.WakeLock wakeLock =
                AmbientEngine.acquireToneWakeLock(app, FocusAlarmLogic.receiverWakeLockTimeoutMs());
        Thread thread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    final CountDownLatch alertDone = new CountDownLatch(1);
                                    FocusStore.AdvanceResult result =
                                            FocusStore.advanceIfDue(
                                                    app,
                                                    new Runnable() {
                                                        @Override
                                                        public void run() {
                                                            alertDone.countDown();
                                                        }
                                                    });
                                    if (result.transitions > 0) {
                                        FocusStore.notifyTransition(app, result);
                                        if (AppPrefs.focusVibrate(app)) vibrate(app);
                                        if (AppPrefs.focusSound(app)) playSound(app);
                                    }
                                    // انتظار اكتمال النغمة (أو ردّ فوري إن لا
                                    // انتقال/لا نغمة) بسقف أمان: ردّ الاكتمال
                                    // مضمون مرة واحدة من advanceIfDue، والسقف
                                    // يحمي من علوق أي مسار غير متوقع
                                    alertDone.await(25, TimeUnit.SECONDS);
                                } catch (Exception ignored) {
                                    // الانتقال نفسه محفوظ في FocusStore وسيُلحق
                                    // عند أي فتح/منبّه تالٍ؛ لا نسقط المستقبِل
                                } finally {
                                    AmbientEngine.releaseToneWakeLock(wakeLock);
                                    pending.finish();
                                }
                            }
                        },
                        "mahami-focus-alarm");
        thread.setDaemon(true);
        thread.start();
    }

    public static void vibrate(Context context) {
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) return;
        long[] pattern = {0, 400, 200, 400, 200, 600};
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
        } else {
            vibrator.vibrate(pattern, -1);
        }
    }

    /**
     * رنين نظام قديم (علم مطفأ بعد ترحيل 6.6، يبقى احتياطاً): WakeLock مؤقت حتى إيقاف الرنين حتى لا
     * ينام المعالج في منتصفه عند انطفاء الشاشة.
     */
    public static void playSound(Context context) {
        final PowerManager.WakeLock wakeLock =
                AmbientEngine.acquireToneWakeLock(context, FocusAlarmLogic.wakeLockTimeoutMs(6000));
        try {
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri == null) {
                AmbientEngine.releaseToneWakeLock(wakeLock);
                return;
            }
            final Ringtone ringtone = RingtoneManager.getRingtone(context, uri);
            if (ringtone == null) {
                AmbientEngine.releaseToneWakeLock(wakeLock);
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.setLooping(false);
            }
            ringtone.setAudioAttributes(
                    new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
            ringtone.play();
            // إيقاف الصوت بعد ثوانٍ حتى لا يستمر إن كان نغمة طويلة.
            new android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed(
                            new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        ringtone.stop();
                                    } catch (Exception ignored) {
                                    }
                                    AmbientEngine.releaseToneWakeLock(wakeLock);
                                }
                            },
                            6000);
        } catch (Exception ignored) {
            AmbientEngine.releaseToneWakeLock(wakeLock);
            // الصوت اختياري؛ الإشعار والاهتزاز وصلا
        }
    }
}
