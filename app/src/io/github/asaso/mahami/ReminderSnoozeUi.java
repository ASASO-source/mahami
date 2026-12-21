package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.Date;

/**
 * حوار الغفوة المرنة داخل التطبيق (0.6.25): 10 دقائق/ساعة/غداً صباحاً من قائمة المهمة، وهي الخيارات
 * نفسها التي يقدّم الإشعار أول اثنين منها مباشرة لحدّ أزراره الثلاثة (إكمال + غفوتان). الغفوة تؤجل
 * التنبيه فقط: لا تغيّر موعد التذكير الأصلي ولا تكرار المهمة، ومحلية لهذا الجهاز
 * (ReminderScheduler.snooze).
 */
public final class ReminderSnoozeUi {
    private ReminderSnoozeUi() {}

    /**
     * يعرض خيارات الغفوة لمهمة لها تذكير، مع وقت غفوة قائمة إن وجدت. after يُستدعى بعد غفوة ناجحة
     * (تحديث القائمة في مكانها)؛ التأكيد للمستخدم هنا بوقت التذكير الجديد.
     */
    public static void show(
            final BaseActivity activity, int dialogTheme, final Task task, final Runnable after) {
        if (activity == null || task == null || task.done || task.reminderAt <= 0) {
            return;
        }
        String[] labels = new String[ReminderSoundLogic.SNOOZE_COUNT];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = activity.t(ReminderSoundLogic.snoozeNameAr(i));
        }
        AlertDialog.Builder builder =
                new AlertDialog.Builder(activity, dialogTheme)
                        .setTitle(activity.t("غفوة التذكير"))
                        .setItems(
                                labels,
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int which) {
                                        long until =
                                                ReminderScheduler.snooze(
                                                        activity, task.uuid, which);
                                        if (until > 0) {
                                            String when =
                                                    DateFormat.getDateTimeInstance(
                                                                    DateFormat.MEDIUM,
                                                                    DateFormat.SHORT)
                                                            .format(new Date(until));
                                            Toast.makeText(
                                                            activity,
                                                            I18n.tf(
                                                                    activity,
                                                                    "سيذكّرك التطبيق في %s",
                                                                    when),
                                                            Toast.LENGTH_LONG)
                                                    .show();
                                            if (after != null) {
                                                after.run();
                                            }
                                        }
                                    }
                                })
                        .setNegativeButton(activity.t("إلغاء"), null);
        long snoozedUntil = ReminderScheduler.snoozedUntil(activity, task);
        if (snoozedUntil > 0) {
            String when =
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(new Date(snoozedUntil));
            builder.setMessage(
                    I18n.tf(
                            activity,
                            "غفوة قائمة حتى %s؛ اختيار جديد يستبدلها. موعد التذكير الأصلي وتكرار"
                                + " المهمة لا يتغيّران بالغفوة.",
                            when));
        }
        builder.show();
    }
}
