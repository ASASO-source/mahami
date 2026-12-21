package io.github.asaso.mahami;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * إكمال مهمة بضغطة من ودجت الشاشة الرئيسية (5.0). غير مُصدَّر (exported=false في المانيفست): لا
 * يستقبله إلا PendingIntent الودجت نفسه، فلا يستطيع تطبيق آخر إكمال مهام المستخدم. الإكمال يمر عبر
 * TaskActions.setDone حتى تُنشأ نسخة المهمة المتكررة التالية وتُلغى/تُجدول التذكيرات وتُعلَّم
 * المزامنة ويُحدَّث الودجت.
 */
public class WidgetActionReceiver extends BroadcastReceiver {

    public static final String ACTION_COMPLETE_TASK = "io.github.asaso.mahami.action.WIDGET_COMPLETE_TASK";
    public static final String EXTRA_TASK_UUID = "widget_task_uuid";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_COMPLETE_TASK.equals(intent.getAction())) {
            return;
        }
        // ودجت قديم لم يُحدَّث بعد تفعيل إخفاء العناوين عند القفل:
        // لا إكمال من شاشة رئيسية مقفلة المحتوى، حدّث الودجت فقط.
        if (AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context)) {
            TasksWidgetProvider.refreshAll(context);
            return;
        }
        String uuid = intent.getStringExtra(EXTRA_TASK_UUID);
        if (uuid == null || uuid.isEmpty()) {
            TasksWidgetProvider.refreshAll(context);
            return;
        }
        Task task;
        TaskDb db = new TaskDb(context);
        try {
            task = db.getByUuid(uuid);
        } finally {
            db.close();
        }
        if (task == null || task.deleted || task.done) {
            // أُكملت/حُذفت من مكان آخر؛ الودجت يحتاج تحديثاً فقط
            TasksWidgetProvider.refreshAll(context);
            return;
        }
        TaskActions.setDone(context, task, true); // يحدّث الودجت داخلياً أيضاً
        Toast.makeText(context, I18n.t(context, "أُكملت المهمة ✓"), Toast.LENGTH_SHORT).show();
        TasksWidgetProvider.refreshAll(context);
    }
}
