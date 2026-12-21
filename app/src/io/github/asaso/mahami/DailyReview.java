package io.github.asaso.mahami;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * خطة صباحية ومراجعة مسائية محلياً من المهام (دون حاجة لمفتاح ذكاء): إشعاران اختياريان بوقت قابل
 * للضبط، ونصّهما متاح أيضاً داخل التطبيق.
 */
public final class DailyReview {
    public static final String EXTRA_KIND = "daily_review_kind";
    public static final int KIND_MORNING = 1;
    public static final int KIND_EVENING = 2;
    private static final String CHANNEL = "daily_review";

    private DailyReview() {}

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
    }

    public static String morningText(Context context) {
        TaskDb db = new TaskDb(context);
        try {
            String today = today();
            // «اليوم» بالتعريف الموحّد نفسه (TodayLogic عبر
            // فلتر اليوم): متأخرة أو مستحقة اليوم أو
            // تذكيرها اليوم ولو استحقاقها لاحقاً، فلا يختلف
            // عدّ الصباح عن الدرج والودجت والقائمة.
            List<Task> todayTasks =
                    db.query(TaskDb.FILTER_TODAY, "", today, today, null, TaskDb.SORT_SMART);
            int overdue = 0, high = 0;
            for (Task t : todayTasks) {
                if ((t.todayReasons & TodayLogic.REASON_OVERDUE) != 0) {
                    overdue++;
                }
            }
            for (Task t : db.getVisibleTasks()) {
                if (!t.done && t.priority == 2) high++;
            }
            StringBuilder top = new StringBuilder();
            int shown = 0;
            for (Task t : todayTasks) {
                if (shown >= 3) break;
                top.append("\n• ").append(t.title);
                if ((t.todayReasons & TodayLogic.REASON_OVERDUE) != 0) {
                    top.append(" (").append(I18n.t(context, "متأخرة")).append(")");
                } else if ((t.todayReasons & TodayLogic.REASON_REMINDER_TODAY) != 0
                        && (t.todayReasons & TodayLogic.REASON_DUE_TODAY) == 0) {
                    top.append(" (").append(I18n.t(context, "تذكير اليوم")).append(")");
                }
                shown++;
            }
            StringBuilder sb = new StringBuilder(I18n.t(context, "صباح الخير ☀️ خطة يومك:"));
            sb.append("\n")
                    .append(
                            I18n.tf(
                                    context,
                                    "مهام اليوم: %s، متأخرة: %s، أولوية عالية: %s.",
                                    todayTasks.size(),
                                    overdue,
                                    high));
            if (shown > 0) {
                sb.append("\n").append(I18n.t(context, "ابدأ بهذه:")).append(top);
            } else {
                sb.append("\n")
                        .append(I18n.t(context, "لا مهام لليوم — يوم خفيف، أضف ما تريد إنجازه."));
            }
            sb.append("\n").append(I18n.t(context, "اقتراح: جلسة تركيز 25 دقيقة لأهم مهمة أولاً."));
            return sb.toString();
        } finally {
            db.close();
        }
    }

    public static String eveningText(Context context) {
        TaskDb db = new TaskDb(context);
        try {
            String today = today();
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            int doneToday = db.completedSince(cal.getTimeInMillis());
            int focus = db.focusMinutesOn(today);
            // المتبقي لليوم بالتعريف الموحّد نفسه،
            // والمتأخرة جزء استحقاقي منه.
            List<Task> todayTasks =
                    db.query(TaskDb.FILTER_TODAY, "", today, today, null, TaskDb.SORT_SMART);
            int remaining = todayTasks.size(), overdue = 0;
            StringBuilder left = new StringBuilder();
            int shown = 0;
            for (Task t : todayTasks) {
                if ((t.todayReasons & TodayLogic.REASON_OVERDUE) != 0) {
                    overdue++;
                }
                if (shown < 3) {
                    left.append("\n• ").append(t.title);
                    shown++;
                }
            }
            StringBuilder sb = new StringBuilder(I18n.t(context, "مراجعة مسائية 🌙"));
            sb.append("\n")
                    .append(
                            I18n.tf(
                                    context,
                                    "أنجزت اليوم: %s مهمة، وتركيزك %s دقيقة.",
                                    doneToday,
                                    focus));
            if (remaining > 0) {
                sb.append("\n")
                        .append(
                                I18n.tf(
                                        context,
                                        "تبقّى لليوم: %s (منها متأخرة: %s):",
                                        remaining,
                                        overdue))
                        .append(left);
                sb.append("\n")
                        .append(I18n.t(context, "رحّل ما لم يعد مهماً لغدٍ حتى تبدأ صافياً."));
            } else {
                sb.append("\n")
                        .append(I18n.t(context, "لا شيء متبقياً لليوم — أحسنت، أغلق يومك براحة."));
            }
            return sb.toString();
        } finally {
            db.close();
        }
    }

    /** جدولة/إلغاء الإشعارين حسب الإعدادات؛ تُستدعى عند الفتح والإقلاع وتغيير الإعداد. */
    public static void reschedule(Context context) {
        scheduleOne(
                context,
                KIND_MORNING,
                UiPrefs.morningEnabled(context),
                UiPrefs.morningHour(context),
                UiPrefs.morningMinute(context),
                7101);
        scheduleOne(
                context,
                KIND_EVENING,
                UiPrefs.eveningEnabled(context),
                UiPrefs.eveningHour(context),
                UiPrefs.eveningMinute(context),
                7102);
    }

    private static void scheduleOne(
            Context context, int kind, boolean enabled, int hour, int minute, int requestCode) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, Receiver.class);
        intent.putExtra(EXTRA_KIND, kind);
        PendingIntent pi =
                PendingIntent.getBroadcast(
                        context,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (!enabled) {
            am.cancel(pi);
            return;
        }
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        } catch (Exception ignored) {
        }
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            int kind = intent.getIntExtra(EXTRA_KIND, KIND_MORNING);
            boolean morning = kind == KIND_MORNING;
            String title = I18n.t(context, morning ? "خطة يومك" : "مراجعة مسائية");
            // إخفاء العناوين مع القفل يسري هنا أيضاً: النص الكامل
            // يحوي عناوين مهام، فالإشعار عام والمحتوى داخل التطبيق
            boolean hide = AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context);
            String body =
                    hide
                            ? I18n.t(context, "افتح «مهامي» لعرض التفاصيل")
                            : (morning ? morningText(context) : eveningText(context));
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                if (Build.VERSION.SDK_INT >= 26) {
                    nm.createNotificationChannel(
                            new NotificationChannel(
                                    CHANNEL,
                                    I18n.t(context, "الخطة اليومية"),
                                    NotificationManager.IMPORTANCE_DEFAULT));
                }
                Intent open = new Intent(context, MainActivity.class);
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent pi =
                        PendingIntent.getActivity(
                                context,
                                7100 + kind,
                                open,
                                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                Notification.Builder b =
                        Build.VERSION.SDK_INT >= 26
                                ? new Notification.Builder(context, CHANNEL)
                                : new Notification.Builder(context);
                b.setSmallIcon(R.drawable.ic_stat_focus)
                        .setContentTitle(title)
                        .setContentText(body.split("\n")[0])
                        .setStyle(new Notification.BigTextStyle().bigText(body))
                        .setVisibility(
                                hide
                                        ? Notification.VISIBILITY_PRIVATE
                                        : Notification.VISIBILITY_PUBLIC)
                        .setContentIntent(pi)
                        .setAutoCancel(true);
                try {
                    nm.notify(7100 + kind, b.build());
                } catch (Exception ignored) {
                }
            }
            reschedule(context);
        }
    }
}
