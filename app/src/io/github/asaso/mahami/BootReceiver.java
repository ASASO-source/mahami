package io.github.asaso.mahami;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** بعد إعادة تشغيل الجهاز: إعادة جدولة التذكيرات ومؤقّت التركيز وتحديث الودجت. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                // منح إذن المنبّه الدقيق (6.2): أعد جدولة التذكيرات دقيقة فوراً
                || "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
                        .equals(action)) {
            TaskActions.refreshSystem(context);
            // مؤقّت تركيز جارٍ (0.6.33): منبّه نهاية مرحلته لا
            // يصمد أمام إعادة التشغيل/تغيّر الوقت، ومنح إذن
            // المنبّه الدقيق يرقّيه من غير الدقيق فوراً
            try {
                FocusStore.rescheduleIfRunning(context);
            } catch (Exception ignored) {
            }
            // فوات التذكير (0.6.25): بعد إعادة الجدولة اكشف ما
            // فات أثناء إيقاف الجهاز وأشعِر بملخص واحد فقط؛
            // البطاقة داخل التطبيق تبقى حتى قرار المستخدم.
            try {
                MissedReminders.checkAndNotify(context);
            } catch (Exception ignored) {
                // كشف الفائت لا يجب أن يُسقط بقية الإقلاع
            }
            DailyReview.reschedule(context);
            SyncManager.schedulePeriodicSync(context);
            SyncManager.maybeAutoBackupAsync(context);
        }
    }
}
