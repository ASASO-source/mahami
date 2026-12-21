package io.github.asaso.mahami;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * غلاف Android لتنبيه فوات التذكير (0.6.25): تخزين محلي لحالة كل تذكير (سُلّم/منتظر قرار
 * المستخدم/عولج/أُشعِر به)، كشف الفائت عند فتح التطبيق وعند الإقلاع، إشعار ملخص واحد عند الإقلاع،
 * وإجراءات إعادة الجدولة/التجاهل لبطاقة الشاشة الرئيسية. القرارات النقية والعتبات في
 * MissedReminderLogic.
 *
 * <p>الحالة محلية فقط (لا مزامنة ولا نسخة احتياطية): التسليم والفوات شأنا هذا الجهاز. كل فائت
 * يُشعَر به مرة واحدة ويبقى في البطاقة حتى يختار المستخدم إعادة جدولة أو تجاهلاً، فلا يعود بعد
 * قراره ولا يتكرر إشعاره عند كل إقلاع/فتح. إكمال المهمة أو حذفها أو غفوتها (تغيّر موعدها) يُسقطها
 * تلقائياً.
 */
public final class MissedReminders {
    private MissedReminders() {}

    /** معرّف إشعار ملخص الفائت (خارج نطاق إشعارات المهام 7000+). */
    static final int NOTIFICATION_ID = 6997;

    private static final String PREFS_FILE = "missed_reminders_v625";
    private static final String KEY_DELIVERED = "delivered_keys";
    private static final String KEY_PENDING = "pending_keys";
    private static final String KEY_HANDLED = "handled_keys";
    private static final String KEY_NOTIFIED = "notified_keys";

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
    }

    private static Set<String> readSet(Context context, String name) {
        Set<String> raw = prefs(context).getStringSet(name, null);
        return raw == null ? new LinkedHashSet<String>() : new LinkedHashSet<>(raw);
    }

    private static void writeSets(
            Context context,
            Set<String> delivered,
            List<String> pending,
            Set<String> handled,
            Set<String> notified) {
        prefs(context)
                .edit()
                .putStringSet(KEY_DELIVERED, delivered)
                .putStringSet(KEY_PENDING, new LinkedHashSet<>(pending))
                .putStringSet(KEY_HANDLED, handled)
                .putStringSet(KEY_NOTIFIED, notified)
                .apply();
    }

    /**
     * تسجيل تسليم فعلي: ظهر إشعار التذكير (ولو متأخراً بعد العتبة) فلا يُعدّ فائتاً ولا يبقى
     * منتظراً في البطاقة. يُستدعى من ReminderReceiver عند نشر الإشعار.
     */
    public static synchronized void markDelivered(Context context, String uuid, long reminderAt) {
        String key = MissedReminderLogic.key(uuid, reminderAt);
        if (key == null) return;
        long now = System.currentTimeMillis();
        Set<String> delivered = MissedReminderLogic.pruneKeys(readSet(context, KEY_DELIVERED), now);
        List<String> pending = new ArrayList<>(readSet(context, KEY_PENDING));
        Set<String> handled = MissedReminderLogic.pruneKeys(readSet(context, KEY_HANDLED), now);
        Set<String> notified = MissedReminderLogic.pruneKeys(readSet(context, KEY_NOTIFIED), now);
        delivered.add(key);
        boolean wasPending = pending.remove(key);
        writeSets(context, delivered, pending, handled, notified);
        if (wasPending && pending.isEmpty()) cancelNotification(context);
    }

    /**
     * كشف الفائت وتحديث قائمة الانتظار، وإرجاع مهامها مرتبة بالموعد الأصلي. آمن للاستدعاء المتكرر
     * (فتح/عودة/إقلاع): لا إشعار هنا ولا تكرار، والمنتظر الصالح يبقى كما هو.
     */
    public static synchronized List<Task> detectPending(Context context) {
        long now = System.currentTimeMillis();
        Set<String> rawDelivered = readSet(context, KEY_DELIVERED);
        Set<String> rawHandled = readSet(context, KEY_HANDLED);
        Set<String> rawNotified = readSet(context, KEY_NOTIFIED);
        Set<String> delivered = MissedReminderLogic.pruneKeys(rawDelivered, now);
        Set<String> handled = MissedReminderLogic.pruneKeys(rawHandled, now);
        Set<String> notified = MissedReminderLogic.pruneKeys(rawNotified, now);
        List<String> pending = new ArrayList<>(readSet(context, KEY_PENDING));

        TaskDb db = new TaskDb(context);
        List<Task> candidates;
        java.util.Map<String, Task> byKey = new java.util.HashMap<>();
        Set<String> validPending = new LinkedHashSet<>();
        try {
            candidates = db.tasksWithPastReminders(now);
            for (Task t : candidates) {
                String key = MissedReminderLogic.key(t.uuid, t.reminderAt);
                if (key != null) byKey.put(key, t);
            }
            // صلاحية المنتظر: مهمته قائمة مفتوحة بنفس الموعد
            // الأصلي ولم تُسلّم ولم تُعالج بقرار سابق.
            for (String key : pending) {
                if (!MissedReminderLogic.isValidKey(key)) continue;
                if (delivered.contains(key) || handled.contains(key)) {
                    continue;
                }
                Task t = byKey.get(key);
                if (t == null) {
                    t = db.getByUuid(MissedReminderLogic.keyUuid(key));
                }
                if (t == null || t.done || t.deleted) continue;
                if (!key.equals(MissedReminderLogic.key(t.uuid, t.reminderAt))) {
                    continue;
                }
                validPending.add(key);
                byKey.put(key, t);
            }
        } finally {
            db.close();
        }

        // مؤجل لساعات الهدوء ليس فائتاً بعد: تسليمه قادم عند
        // نهاية الهدوء (ومعاد تسليحه عند الإقلاع/المزامنة)،
        // فلا بطاقة ولا إشعار فوات يسبقانه. إن سُلّم لاحقاً
        // أغلقه markDelivered كالمعتاد.
        List<Task> detectable = new ArrayList<>();
        for (Task t : candidates) {
            if (!isDeferredForQuiet(context, t)) detectable.add(t);
        }
        java.util.Iterator<String> validIt = validPending.iterator();
        while (validIt.hasNext()) {
            Task t = byKey.get(validIt.next());
            if (t != null && isDeferredForQuiet(context, t)) {
                validIt.remove();
            }
        }
        List<String> detected =
                MissedReminderLogic.detectMissedKeys(detectable, now, delivered, handled);
        List<String> merged = MissedReminderLogic.mergePending(pending, detected, validPending);
        // الكشف يُستدعى مع كل تحديث للشاشة الرئيسية: لا كتابة
        // تخزين إن لم يتغيّر شيء فعلياً.
        if (!merged.equals(pending)
                || !delivered.equals(rawDelivered)
                || !handled.equals(rawHandled)
                || !notified.equals(rawNotified)) {
            writeSets(context, delivered, merged, handled, notified);
        }

        List<Task> out = new ArrayList<>();
        for (String key : merged) {
            Task t = byKey.get(key);
            if (t != null) out.add(t);
        }
        return out;
    }

    /**
     * عند الإقلاع: اكشف، وإن وُجد فائت لم يُشعَر به انشر إشعار ملخص واحداً بعدد المنتظر كله ثم علّم
     * الكل مُشعَراً به، فلا يتكرر عند إقلاع تالٍ. البطاقة داخل التطبيق تبقى حتى يختار المستخدم. مع
     * إخفاء العناوين والقفل: عدد فقط بلا عناوين ولا مواعيد، ورؤية خاصة على شاشة القفل.
     *
     * @return عدد الفائت المنتظر (للتسجيل/الاختبار اليدوي)
     */
    public static synchronized int checkAndNotify(Context context) {
        List<Task> pending = detectPending(context);
        if (pending.isEmpty()) return 0;
        List<String> pendingKeys = new ArrayList<>();
        for (Task t : pending) {
            pendingKeys.add(MissedReminderLogic.key(t.uuid, t.reminderAt));
        }
        Set<String> notified = readSet(context, KEY_NOTIFIED);
        if (MissedReminderLogic.keysToNotify(pendingKeys, notified).isEmpty()) {
            return pending.size();
        }
        postSummaryNotification(context, pending);
        notified.addAll(pendingKeys);
        prefs(context).edit().putStringSet(KEY_NOTIFIED, notified).apply();
        return pending.size();
    }

    /** هل لهذه المهمة تنبيه مؤجل قائم لنهاية ساعات الهدوء؟ */
    private static boolean isDeferredForQuiet(Context context, Task t) {
        if (t == null || t.uuid == null) return false;
        ReminderTimingStore.State state = ReminderTimingStore.loadState(context, t.uuid);
        return state != null
                && state.baseReminderAt == t.reminderAt
                && state.deferredAt > 0
                && state.deferredKind != ReminderTimingStore.DEFERRED_NONE;
    }

    private static void postSummaryNotification(Context context, List<Task> pending) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ReminderReceiver.ensureChannel(context);
        boolean hide = AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context);
        String title = I18n.tf(context, "تذكيرات فائتة (%s)", pending.size());
        String body =
                hide
                        ? I18n.t(context, "افتح «مهامي» لعرض التفاصيل")
                        : I18n.t(
                                context,
                                "فات موعد هذه التذكيرات ولم تصل في وقتها. أعد جدولتها أو تجاهلها.");

        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("open_missed_reminders", true);
        PendingIntent openPi =
                PendingIntent.getActivity(
                        context,
                        "missed_reminders".hashCode(),
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder =
                Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(context, ReminderReceiver.CHANNEL_ID)
                        : new Notification.Builder(context);
        builder.setSmallIcon(R.drawable.ic_stat_focus)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setVisibility(
                        hide ? Notification.VISIBILITY_PRIVATE : Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openPi);
        if (!hide) {
            Notification.InboxStyle inbox = new Notification.InboxStyle();
            inbox.setBigContentTitle(title);
            for (Task t : pending) {
                inbox.addLine(t.title + " — " + formatOriginal(context, t.reminderAt));
            }
            inbox.setSummaryText(body);
            builder.setStyle(inbox);
        }
        try {
            nm.notify(NOTIFICATION_ID, builder.build());
        } catch (Exception ignored) {
            // إذن إشعارات مرفوض ونحوه: البطاقة عند الفتح هي البديل
        }
    }

    private static void cancelNotification(Context context) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
    }

    /** الموعد الأصلي بصيغة قصيرة بلغة الواجهة: «5 ديسمبر 09:30». */
    public static String formatOriginal(Context context, long reminderAt) {
        return new SimpleDateFormat("d MMM HH:mm", I18n.localeFor(AppPrefs.language(context)))
                .format(new Date(reminderAt));
    }

    /**
     * تجاهل فائت بقرار المستخدم: لا يعود أبداً لهذا الموعد، ويُلغى أي منبّه متأخر ما يزال مسلّحاً
     * حتى لا يرنّ بعد التجاهل. موعد المهمة نفسه لا يتغيّر (لا مساس ببياناته).
     */
    public static synchronized void dismiss(Context context, String uuid, long reminderAt) {
        String key = MissedReminderLogic.key(uuid, reminderAt);
        if (key == null) return;
        long now = System.currentTimeMillis();
        Set<String> delivered = MissedReminderLogic.pruneKeys(readSet(context, KEY_DELIVERED), now);
        List<String> pending = new ArrayList<>(readSet(context, KEY_PENDING));
        Set<String> handled = MissedReminderLogic.pruneKeys(readSet(context, KEY_HANDLED), now);
        Set<String> notified = MissedReminderLogic.pruneKeys(readSet(context, KEY_NOTIFIED), now);
        handled.add(key);
        pending.remove(key);
        writeSets(context, delivered, pending, handled, notified);
        ReminderScheduler.cancel(context, uuid);
        if (pending.isEmpty()) cancelNotification(context);
    }

    /** تجاهل كل المنتظر دفعة واحدة (زر البطاقة). */
    public static synchronized void dismissAll(Context context) {
        List<Task> pending = detectPending(context);
        for (Task t : pending) dismiss(context, t.uuid, t.reminderAt);
    }

    /**
     * إعادة جدولة فائت لموعد جديد بقرار المستخدم: يُحفظ الموعد في المهمة (يصمد بعد الإقلاع ويدخل
     * المزامنة كأي تعديل) ويُسلّح منبّهه بالمسار المعتاد (دقيق/غير دقيق كما اختار)، ويُغلق الفائت
     * الأصلي فلا يعود. يعيد false إن تغيّرت المهمة تحت البطاقة (أُكملت/حُذفت/تغيّر موعدها).
     */
    public static synchronized boolean reschedule(
            Context context, String uuid, long originalAt, long newAt) {
        if (uuid == null || newAt <= System.currentTimeMillis()) {
            return false;
        }
        TaskDb db = new TaskDb(context);
        Task t;
        try {
            t = db.getByUuid(uuid);
            if (t == null || t.done || t.deleted || t.reminderAt != originalAt) {
                return false;
            }
            t.reminderAt = newAt;
            db.update(t);
        } finally {
            db.close();
        }
        ReminderScheduler.schedule(context, t);
        // إغلاق الفائت الأصلي بعد نجاح الجدولة فقط
        String key = MissedReminderLogic.key(uuid, originalAt);
        long now = System.currentTimeMillis();
        Set<String> delivered = MissedReminderLogic.pruneKeys(readSet(context, KEY_DELIVERED), now);
        List<String> pending = new ArrayList<>(readSet(context, KEY_PENDING));
        Set<String> handled = MissedReminderLogic.pruneKeys(readSet(context, KEY_HANDLED), now);
        Set<String> notified = MissedReminderLogic.pruneKeys(readSet(context, KEY_NOTIFIED), now);
        if (key != null) handled.add(key);
        pending.remove(key);
        writeSets(context, delivered, pending, handled, notified);
        if (pending.isEmpty()) cancelNotification(context);
        SyncManager.markDirty(context);
        return true;
    }
}
