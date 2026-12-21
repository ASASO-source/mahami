package io.github.asaso.mahami;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * إشعار تذكير مهمة مع إجراءات إكمال/غفوة. 0.6.25: تنبيه مبكر إضافي قبل الموعد، وتكرار محدود إن لم
 * يستجب المستخدم (يتوقف بالإكمال/الغفوة/فتح المهمة)، وساعات هدوء لا تُزعج فيها غير العالية الأولوية
 * (تأجيل لنهاية الهدوء أو إشعار صامت فوري، والتكرار يتوقف مؤقتاً أثناءها ويستأنف بعدها). قرار
 * الهدوء يُفحص عند الرنين نفسه فتسري تغييرات الإعدادات فوراً.
 *
 * <p>تجميع (0.6.25): إشعارات وصلت متقاربة (نافذة دقيقتين، ReminderGroupLogic) تُجمَع بآلية أندرويد
 * الرسمية setGroup مع إشعار ملخص قابل للتوسع يذكر العدد، وتبقى إجراءات كل مهمة (إكمال/غفوة/فتح) على
 * إشعارها عند التوسع. الوحيد يبقى كما هو بلا ملخص، والملخص لا يسرّب عناوين مع إخفائها عند القفل.
 * إكمال/غفوة/سحب عضو يحدّث الملخص أو يزيله إن بقيت واحدة، وملخص سحبه المستخدم لا يُبعث بتحديث لاحق.
 * إعادة نشر عضو سابق لإدخاله المجموعة صامتة (onlyAlertOnce) فلا رنين ثانٍ.
 */
public class ReminderReceiver extends BroadcastReceiver {
    // 0.6.25: قناة صامتة واحدة والتطبيق يشغّل نغمة التذكير
    // واهتزازها بنفسه (ReminderAlert/ReminderSoundLogic)، حتى
    // يطبَّق اختيار النغمة ومستوى الصوت فعلاً ولا تتراكم قنوات.
    public static final String CHANNEL_ID = ReminderSoundLogic.CHANNEL_ID;

    /** قناة صامتة لساعات الهدوء: بلا صوت ولا اهتزاز افتراضياً. */
    public static final String QUIET_CHANNEL_ID = "task_reminders_quiet";

    /** مفتاح مجموعة إشعارات التذكير الرسمية. */
    static final String GROUP_KEY = "mahami_task_reminders";

    /** معرّف إشعار الملخص (خارج نطاق إشعارات المهام 7000+). */
    static final int SUMMARY_NOTIFICATION_ID = 6998;

    /** علامة إشعار تذكير في extras: uuid المهمة صاحبة الإشعار. */
    private static final String EXTRA_NOTIF_UUID = "reminder_uuid";

    private static final String GROUP_PREFS = "reminder_group_v625";
    private static final String KEY_POSTED = "posted_entries";

    private static final int KIND_MAIN = 0;
    private static final int KIND_EARLY = 1;
    private static final int KIND_REPEAT = 2;

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (ReminderScheduler.ACTION_SUMMARY_DISMISSED.equals(action)) {
            // سحب الملخص قرار مستخدم: لا شيء يُنشر الآن، وتحديثات
            // الأعضاء اللاحقة لا تبعثه (فحص نشاطه قبل أي تحديث).
            return;
        }
        String uuid = intent.getStringExtra(ReminderScheduler.EXTRA_UUID);
        if (uuid == null) return;
        if (ReminderScheduler.ACTION_DISMISSED.equals(action)) {
            // سحب إشعار عضو: حدّث عدّ الملخص أو أزله إن بقيت
            // واحدة. سلسلة التكرار لا تُمسّ هنا (قرار مسارها).
            onMemberRemoved(context, uuid);
            return;
        }
        if (ReminderScheduler.ACTION_COMPLETE.equals(action)) {
            // إشعار قديم قبل تفعيل إخفاء العناوين مع القفل: لا إكمال
            // من شاشة مقفلة المحتوى دون فتح التطبيق (كالودجت تماماً)
            if (AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context)) {
                android.widget.Toast.makeText(
                                context,
                                I18n.t(context, "افتح «مهامي» وأدخل الرقم السري لإكمال المهمة"),
                                android.widget.Toast.LENGTH_LONG)
                        .show();
                return;
            }
            TaskDb db = new TaskDb(context);
            Task t;
            try {
                t = db.getByUuid(uuid);
            } finally {
                db.close();
            }
            if (t != null) TaskActions.setDone(context, t, true);
            ReminderAlert.stop();
            cancelNotification(context, uuid);
            onMemberRemoved(context, uuid);
            return;
        }
        if (ReminderScheduler.ACTION_SNOOZE.equals(action)
                || ReminderScheduler.ACTION_SNOOZE_10MIN.equals(action)) {
            // غفوة مباشرة من الإشعار (10 دقائق/ساعة؛ «غداً صباحاً»
            // من قائمة المهمة داخل التطبيق لحدّ أزرار الإشعار
            // الثلاثة). لا تكشف عنواناً فلا تُحجب مع إخفاء
            // العناوين عند القفل، بخلاف الإكمال أعلاه.
            ReminderScheduler.snooze(
                    context,
                    uuid,
                    ReminderScheduler.ACTION_SNOOZE_10MIN.equals(action)
                            ? ReminderSoundLogic.SNOOZE_10_MIN
                            : ReminderSoundLogic.SNOOZE_1_HOUR);
            ReminderAlert.stop();
            cancelNotification(context, uuid);
            onMemberRemoved(context, uuid);
            return;
        }
        // ACTION_REMIND / EARLY / REPEAT / DEFERRED
        TaskDb db = new TaskDb(context);
        Task t;
        try {
            t = db.getByUuid(uuid);
        } finally {
            db.close();
        }
        if (t == null || t.done || t.deleted) {
            // لا إزعاج بعد إكمال/حذف: إنهاء أي سلسلة قائمة.
            ReminderScheduler.cancel(context, uuid);
            cancelNotification(context, uuid);
            onMemberRemoved(context, uuid);
            return;
        }
        long now = System.currentTimeMillis();
        boolean quiet =
                ReminderTimingStore.quietEnabled(context)
                        && QuietHoursLogic.isQuietAt(
                                now,
                                ReminderTimingStore.quietStartMinute(context),
                                ReminderTimingStore.quietEndMinute(context),
                                java.util.TimeZone.getDefault());
        int decision =
                QuietHoursLogic.decision(
                        ReminderTimingStore.quietEnabled(context),
                        t.priority,
                        quiet,
                        ReminderTimingStore.quietMode(context));
        boolean silent = decision == QuietHoursLogic.DECISION_SILENT;

        if (ReminderScheduler.ACTION_REMIND_EARLY.equals(action)) {
            if (decision == QuietHoursLogic.DECISION_DEFER) {
                ReminderScheduler.deferForQuietHours(
                        context, t, ReminderTimingStore.DEFERRED_EARLY, now);
                return;
            }
            showNotification(context, t, KIND_EARLY, silent, 0);
            return;
        }
        if (ReminderScheduler.ACTION_REMIND_REPEAT.equals(action)) {
            ReminderTimingStore.State state = ReminderTimingStore.loadState(context, uuid);
            if (state == null || state.baseReminderAt != t.reminderAt || state.nextRepeatAt <= 0) {
                return; // منبّه قديم لسلسلة انتهت أو تغيّر موعدها
            }
            if (quiet && t.priority < QuietHoursLogic.HIGH_PRIORITY) {
                // الهدوء يوقف التكرار مؤقتاً في الوضعين: لا عرض
                // ولا حساب من مراته، ويستأنف عند نهاية الهدوء.
                ReminderScheduler.pauseRepeatForQuietHours(context, t, now);
                return;
            }
            int index = state.repeatsDone + 1;
            showNotification(context, t, KIND_REPEAT, false, index);
            ReminderScheduler.onRepeatNotified(context, t, now);
            return;
        }
        if (ReminderScheduler.ACTION_REMIND_DEFERRED.equals(action)) {
            ReminderTimingStore.State state = ReminderTimingStore.loadState(context, uuid);
            if (state == null
                    || state.baseReminderAt != t.reminderAt
                    || state.deferredKind == ReminderTimingStore.DEFERRED_NONE) {
                return;
            }
            int kind =
                    state.deferredKind == ReminderTimingStore.DEFERRED_EARLY
                            ? KIND_EARLY
                            : KIND_MAIN;
            if (decision == QuietHoursLogic.DECISION_DEFER) {
                // مُدّدت الهدوء أو تغيّرت: تأجيل جديد لنهايتها.
                ReminderScheduler.deferForQuietHours(context, t, state.deferredKind, now);
                return;
            }
            showNotification(context, t, kind, silent, 0);
            if (kind == KIND_MAIN) {
                ReminderScheduler.onMainNotified(context, t, now);
            } else {
                ReminderTimingStore.clearState(context, uuid);
            }
            return;
        }
        // ACTION_REMIND: تذكير الموعد نفسه
        if (decision == QuietHoursLogic.DECISION_DEFER) {
            ReminderScheduler.deferForQuietHours(
                    context, t, ReminderTimingStore.DEFERRED_MAIN, now);
            return;
        }
        showNotification(context, t, KIND_MAIN, silent, 0);
        ReminderScheduler.onMainNotified(context, t, now);
    }

    /**
     * نشر إشعار تذكير مع قرار التجميع: سابقون نشطون داخل نافذة الدقيقتين يُعاد نشرهم صامتاً داخل
     * المجموعة ويُنشَر الملخص؛ وعضو مجموعة قائمة (تكرار/مبكر لنفس المهمة) يبقى فيها ويُحدَّث عدّها؛
     * وغير ذلك إشعار وحيد كما كان تماماً. التسليم الفعلي (رئيسي/تكرار، لا مبكر) يُسجَّل حتى لا
     * يُعدّ التذكير فائتاً ولو وصل متأخراً عن موعده.
     */
    private void showNotification(
            Context context, Task t, int kind, boolean silent, int repeatIndex) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ensureChannel(context);
        long now = System.currentTimeMillis();
        Map<String, StatusBarNotification> active = activeChildren(context);
        List<Posted> entries = loadPosted(context);
        Map<String, Posted> byUuid = new LinkedHashMap<>();
        List<ReminderGroupLogic.Entry> previous = new ArrayList<>();
        for (Posted e : entries) {
            byUuid.put(e.uuid, e);
            // السابق يُحتسب فقط إن كان إشعاره ما يزال ظاهراً:
            // سُحب أو فُتح فاختفى لا يدخل مجموعة جديدة.
            if (!e.uuid.equals(t.uuid) && active.containsKey(e.uuid)) {
                previous.add(new ReminderGroupLogic.Entry(e.uuid, e.postedAt));
            }
        }
        List<String> members = ReminderGroupLogic.memberUuids(previous, t.uuid, now);
        List<String> groupedActive = groupedChildUuids(active);
        boolean selfWasGrouped = groupedActive.contains(t.uuid);
        boolean group;
        if (ReminderGroupLogic.shouldSummarize(members.size())) {
            group = true;
        } else if (selfWasGrouped && ReminderGroupLogic.shouldSummarize(groupedActive.size())) {
            // تكرار/مبكر لعضو مجموعة قائمة: يبقى عضواً ولو
            // تجاوزت النافذة، والملخص يُحدَّث بالعدد نفسه.
            group = true;
            members = groupedActive;
        } else {
            group = false;
        }
        Posted self = new Posted(t.uuid, now, kind, silent, repeatIndex, group);
        upsertPosted(entries, self);
        byUuid.put(t.uuid, self);
        savePosted(context, prunePosted(entries, active, now, t.uuid));

        if (!group) {
            postChild(context, t, self, false);
            if (selfWasGrouped) {
                // خرج هذا الإشعار من المجموعة بنشره وحيداً:
                // حدّث ملخص الباقين أو أزله إن بقيت واحدة.
                refreshSummaryAfterRemoval(context, t.uuid);
            }
        } else {
            List<Task> memberTasks = new ArrayList<>();
            for (String uuid : members) {
                if (uuid.equals(t.uuid)) {
                    memberTasks.add(t);
                    continue;
                }
                Posted e = byUuid.get(uuid);
                Task member = loadTask(context, uuid);
                if (e == null || member == null || member.done || member.deleted) {
                    cancelNotification(context, uuid);
                    entries.remove(e);
                    continue;
                }
                e.grouped = true;
                // إعادة نشر صامتة بنفس محتوى العضو وإجراءاته
                // ووقته الأصلي، فقط بإضافة المجموعة.
                postChild(context, member, e, true);
                memberTasks.add(member);
            }
            savePosted(context, prunePosted(entries, active, now, t.uuid));
            postChild(context, t, self, false);
            postSummary(context, memberTasks);
        }
        if (kind != KIND_EARLY) {
            MissedReminders.markDelivered(context, t.uuid, t.reminderAt);
        }
        if (!silent) {
            // النغمة/الاهتزاز من التطبيق نفسه (القناة صامتة):
            // goAsync يبقي العملية حية حتى تنتهي النغمة القصيرة.
            // إعادة نشر أعضاء المجموعة صامتاً لا تمر هنا فلا رنين
            // ثانٍ، وإشعار الهدوء الصامت لا يرنّ أصلاً.
            final PendingResult pending = goAsync();
            ReminderAlert.playAlert(
                    context,
                    new Runnable() {
                        @Override
                        public void run() {
                            pending.finish();
                        }
                    });
        }
    }

    /** نشر إشعار عضو واحد (وحيداً أو داخل مجموعة) بمحتواه القائم. */
    private void postChild(Context context, Task t, Posted posted, boolean onlyAlertOnce) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ensureChannel(context);
        int kind = posted.kind;
        boolean silent = posted.silent;
        int repeatIndex = posted.repeatIndex;
        boolean hide = AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context);
        String title = hide ? I18n.t(context, "تذكير مهمة") : t.title;
        String notes = t.notes == null ? "" : t.notes.trim();
        String body;
        if (hide) {
            body = I18n.t(context, "افتح «مهامي» لعرض التفاصيل");
        } else if (kind == KIND_EARLY) {
            int advance =
                    ReminderTimingLogic.effectiveAdvanceMinutes(
                            t.reminderAdvanceMinutes,
                            ReminderTimingStore.defaultAdvanceMinutes(context));
            String label = ReminderTimingLogic.earlyBodyAr(advance);
            body = label.contains("%s") ? I18n.tf(context, label, advance) : I18n.t(context, label);
            if (!notes.isEmpty()) body = body + "\n" + notes;
        } else if (kind == KIND_REPEAT) {
            String label =
                    I18n.tf(
                            context,
                            "تذكير متكرر (%s من %s)",
                            repeatIndex,
                            ReminderTimingStore.repeatMaxCount(context));
            body =
                    notes.isEmpty()
                            ? label + "\n" + I18n.t(context, "حان وقت هذه المهمة")
                            : label + "\n" + notes;
        } else {
            body = notes.isEmpty() ? I18n.t(context, "حان وقت هذه المهمة") : notes;
        }

        // الضغط على الإشعار ينقل للمؤقت مع اختيار المهمة
        // لدراستها مباشرة
        Intent open = new Intent(context, FocusActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra(FocusActivity.EXTRA_TASK_UUID, t.uuid);
        open.putExtra(FocusActivity.EXTRA_TASK_TITLE, title);
        PendingIntent openPi =
                PendingIntent.getActivity(
                        context,
                        ("open" + t.uuid).hashCode(),
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder =
                Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(context, silent ? QUIET_CHANNEL_ID : CHANNEL_ID)
                        : new Notification.Builder(context);
        if (silent) {
            // قبل أندرويد 26 لا قنوات: أولوية منخفضة بلا صوت/اهتزاز.
            builder.setPriority(Notification.PRIORITY_LOW);
            builder.setDefaults(0);
        }
        builder.setSmallIcon(R.drawable.ic_stat_focus)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setVisibility(
                        hide ? Notification.VISIBILITY_PRIVATE : Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openPi)
                .addAction(
                        action(
                                context,
                                ReminderScheduler.ACTION_COMPLETE,
                                t.uuid,
                                I18n.t(context, "إكمال ✓")))
                .addAction(
                        action(
                                context,
                                ReminderScheduler.ACTION_SNOOZE_10MIN,
                                t.uuid,
                                I18n.t(context, "غفوة 10 دقائق")))
                .addAction(
                        action(
                                context,
                                ReminderScheduler.ACTION_SNOOZE,
                                t.uuid,
                                I18n.t(context, "غفوة ساعة")));
        if (posted.grouped) builder.setGroup(GROUP_KEY);
        // إعادة النشر لإدخال المجموعة/إخراجها لا ترنّ ثانية
        builder.setOnlyAlertOnce(onlyAlertOnce);
        builder.setWhen(posted.postedAt);
        Bundle extras = new Bundle();
        extras.putString(EXTRA_NOTIF_UUID, t.uuid);
        builder.addExtras(extras);
        builder.setDeleteIntent(
                dismissPendingIntent(context, ReminderScheduler.ACTION_DISMISSED, t.uuid));
        nm.notify(notificationId(t.uuid), builder.build());
    }

    /**
     * قناتا التذكير؛ إنشاء متكرر آمن. الرئيسية صامتة بلا اهتزاز (ReminderAlert ينشئها وينظّف
     * القديمة غير المخصّصة) لأن التطبيق يشغّل النغمة والاهتزاز بنفسه؛ والصامتة للهدوء بأهمية منخفضة
     * فلا تظهر منبثقة أصلاً.
     */
    static void ensureChannel(Context context) {
        ReminderAlert.ensureChannel(context);
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel quietChannel =
                new NotificationChannel(
                        QUIET_CHANNEL_ID,
                        I18n.t(context, "تذكيرات صامتة (ساعات الهدوء)"),
                        NotificationManager.IMPORTANCE_LOW);
        quietChannel.setDescription(I18n.t(context, "تنبيه بلا صوت ولا اهتزاز أثناء ساعات الهدوء"));
        quietChannel.setSound(null, null);
        quietChannel.enableVibration(false);
        nm.createNotificationChannel(quietChannel);
    }

    /**
     * إشعار ملخص المجموعة: عدد الأعضاء وعناوينهم عند التوسع. مع إخفاء العناوين والقفل عدد فقط وأسطر
     * عامة ورؤية خاصة، فلا يسرّب الملخص ما تخفيه إشعارات الأعضاء نفسها. صامت دائماً (العضو الواصل
     * هو من رنّ) ولا يُلغى بالضغط وحده.
     */
    private void postSummary(Context context, List<Task> members) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (!ReminderGroupLogic.shouldSummarize(members.size())) {
            nm.cancel(SUMMARY_NOTIFICATION_ID);
            return;
        }
        ensureChannel(context);
        boolean hide = AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context);
        String title = I18n.tf(context, "تذكيرات مهام: %s", members.size());
        String body = hide ? I18n.t(context, "افتح «مهامي» لعرض التفاصيل") : members.get(0).title;
        Notification.InboxStyle inbox = new Notification.InboxStyle();
        inbox.setBigContentTitle(title);
        for (Task member : members) {
            inbox.addLine(hide ? I18n.t(context, "تذكير مهمة") : member.title);
        }
        inbox.setSummaryText(body);

        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi =
                PendingIntent.getActivity(
                        context,
                        "reminder_group_summary".hashCode(),
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder =
                Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(context, CHANNEL_ID)
                        : new Notification.Builder(context);
        builder.setSmallIcon(R.drawable.ic_stat_focus)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(inbox)
                .setNumber(members.size())
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(false)
                .setVisibility(
                        hide ? Notification.VISIBILITY_PRIVATE : Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openPi)
                .setDeleteIntent(
                        dismissPendingIntent(
                                context, ReminderScheduler.ACTION_SUMMARY_DISMISSED, "summary"));
        nm.notify(SUMMARY_NOTIFICATION_ID, builder.build());
    }

    /** خروج عضو (إكمال/غفوة/سحب/حذف): امسح سجله وحدّث الملخص. */
    private void onMemberRemoved(Context context, String uuid) {
        removePosted(context, uuid);
        refreshSummaryAfterRemoval(context, uuid);
    }

    /**
     * بعد خروج عضو: إن بقي عضوان فأكثر والملخص ظاهر حدّث عدّه وأسطرته؛ وإن بقيت واحدة أزل الملخص
     * وأعد نشرها وحيدة كما كانت (صامتاً)؛ وإن لم يبقَ شيء أزل الملخص. ملخص سحبه المستخدم لا يُبعث
     * هنا مهما بقي من أعضاء.
     */
    private void refreshSummaryAfterRemoval(Context context, String removedUuid) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        List<String> grouped =
                ReminderGroupLogic.membersAfterRemoval(
                        groupedChildUuids(activeChildren(context)), removedUuid);
        List<Task> valid = new ArrayList<>();
        List<String> validUuids = new ArrayList<>();
        for (String uuid : grouped) {
            Task member = loadTask(context, uuid);
            if (member == null || member.done || member.deleted) {
                cancelNotification(context, uuid);
                removePosted(context, uuid);
                continue;
            }
            valid.add(member);
            validUuids.add(uuid);
        }
        int action =
                ReminderGroupLogic.summaryActionAfterRemoval(
                        valid.size(), isSummaryActive(context));
        if (action == ReminderGroupLogic.SUMMARY_UPDATE) {
            postSummary(context, valid);
            return;
        }
        nm.cancel(SUMMARY_NOTIFICATION_ID);
        if (valid.size() == 1) {
            List<Posted> entries = loadPosted(context);
            for (Posted e : entries) {
                if (e.uuid.equals(validUuids.get(0))) {
                    e.grouped = false;
                    savePosted(context, entries);
                    postChild(context, valid.get(0), e, true);
                    break;
                }
            }
        }
    }

    private Task loadTask(Context context, String uuid) {
        TaskDb db = new TaskDb(context);
        try {
            return db.getByUuid(uuid);
        } finally {
            db.close();
        }
    }

    /** إشعارات التذكير الظاهرة الآن مفتاحها uuid المهمة. */
    private Map<String, StatusBarNotification> activeChildren(Context context) {
        Map<String, StatusBarNotification> out = new LinkedHashMap<>();
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return out;
        try {
            for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (sbn.getId() == SUMMARY_NOTIFICATION_ID) continue;
                Bundle extras = sbn.getNotification().extras;
                String uuid = extras == null ? null : extras.getString(EXTRA_NOTIF_UUID);
                if (uuid != null) out.put(uuid, sbn);
            }
        } catch (Exception ignored) {
            // تعذّر سؤال النظام: يُعامل الواصل كوحيد بلا كسر
        }
        return out;
    }

    /** uuids الأعضاء الظاهرين داخل المجموعة حالياً. */
    private List<String> groupedChildUuids(Map<String, StatusBarNotification> active) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, StatusBarNotification> entry : active.entrySet()) {
            Notification n = entry.getValue().getNotification();
            if (GROUP_KEY.equals(n.getGroup())
                    && (n.flags & Notification.FLAG_GROUP_SUMMARY) == 0) {
                out.add(entry.getKey());
            }
        }
        return out;
    }

    private boolean isSummaryActive(Context context) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;
        try {
            for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (sbn.getId() == SUMMARY_NOTIFICATION_ID) return true;
            }
        } catch (Exception ignored) {
            // مجهول: لا بعث لملخص ربما سحبه المستخدم
        }
        return false;
    }

    private PendingIntent dismissPendingIntent(Context context, String action, String uuid) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction(action);
        intent.putExtra(ReminderScheduler.EXTRA_UUID, uuid);
        intent.setData(android.net.Uri.parse("mahami://reminder/" + action + "/" + uuid));
        return PendingIntent.getBroadcast(
                context,
                (action + uuid).hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------- سجل الإشعارات المنشورة (محلي، للتجميع فقط) ----------

    /** إشعار منشور: ما يلزم لإعادة نشره بنفس المحتوى والوقت. */
    private static final class Posted {
        final String uuid;
        final long postedAt;
        final int kind;
        final boolean silent;
        final int repeatIndex;
        boolean grouped;

        Posted(
                String uuid,
                long postedAt,
                int kind,
                boolean silent,
                int repeatIndex,
                boolean grouped) {
            this.uuid = uuid;
            this.postedAt = postedAt;
            this.kind = kind;
            this.silent = silent;
            this.repeatIndex = repeatIndex;
            this.grouped = grouped;
        }
    }

    private List<Posted> loadPosted(Context context) {
        List<Posted> out = new ArrayList<>();
        Set<String> raw =
                context.getApplicationContext()
                        .getSharedPreferences(GROUP_PREFS, Context.MODE_PRIVATE)
                        .getStringSet(KEY_POSTED, null);
        if (raw == null) return out;
        for (String line : raw) {
            String[] parts = line.split("\\|", -1);
            if (parts.length != 6) continue;
            try {
                out.add(
                        new Posted(
                                parts[0],
                                Long.parseLong(parts[1]),
                                Integer.parseInt(parts[2]),
                                "1".equals(parts[3]),
                                Integer.parseInt(parts[4]),
                                "1".equals(parts[5])));
            } catch (NumberFormatException ignored) {
                // سجل تالف يُتخطى ولا يُسقط الإشعار
            }
        }
        return out;
    }

    private void savePosted(Context context, List<Posted> entries) {
        Set<String> raw = new LinkedHashSet<>();
        for (Posted e : entries) {
            raw.add(
                    e.uuid
                            + "|"
                            + e.postedAt
                            + "|"
                            + e.kind
                            + "|"
                            + (e.silent ? 1 : 0)
                            + "|"
                            + e.repeatIndex
                            + "|"
                            + (e.grouped ? 1 : 0));
        }
        SharedPreferences prefs =
                context.getApplicationContext()
                        .getSharedPreferences(GROUP_PREFS, Context.MODE_PRIVATE);
        prefs.edit().putStringSet(KEY_POSTED, raw).apply();
    }

    private void upsertPosted(List<Posted> entries, Posted self) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).uuid.equals(self.uuid)) {
                entries.set(i, self);
                return;
            }
        }
        entries.add(self);
    }

    private void removePosted(Context context, String uuid) {
        List<Posted> entries = loadPosted(context);
        boolean changed = false;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).uuid.equals(uuid)) {
                entries.remove(i);
                changed = true;
            }
        }
        if (changed) savePosted(context, entries);
    }

    /**
     * حصر السجل: يبقى الظاهر الآن وداخل نافذة التجميع والواصل الجديد، ويُحذف ما اختفى وتجاوز
     * النافذة فلا ينمو بلا حد.
     */
    private List<Posted> prunePosted(
            List<Posted> entries,
            Map<String, StatusBarNotification> active,
            long now,
            String keepUuid) {
        List<Posted> out = new ArrayList<>();
        for (Posted e : entries) {
            if (e.uuid.equals(keepUuid)
                    || active.containsKey(e.uuid)
                    || ReminderGroupLogic.withinWindow(e.postedAt, now)) {
                out.add(e);
            }
        }
        return out;
    }

    private Notification.Action action(Context context, String action, String uuid, String label) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction(action);
        intent.putExtra(ReminderScheduler.EXTRA_UUID, uuid);
        intent.setData(android.net.Uri.parse("mahami://reminder/" + action + "/" + uuid));
        PendingIntent pi =
                PendingIntent.getBroadcast(
                        context,
                        (action + uuid).hashCode(),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, label, pi).build();
    }

    /**
     * إكمال/حذف من داخل التطبيق (TaskActions): ألغِ إشعار المهمة إن كان ظاهراً وحدّث ملخص مجموعته،
     * فلا يبقى إشعار/عدد لمهمة انتهت. آمن إن لم يكن لها إشعار أصلاً.
     */
    static void cancelForTask(Context context, String uuid) {
        if (uuid == null) return;
        ReminderReceiver receiver = new ReminderReceiver();
        receiver.cancelNotification(context, uuid);
        receiver.onMemberRemoved(context, uuid);
    }

    private void cancelNotification(Context context, String uuid) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(notificationId(uuid));
    }

    static int notificationId(String uuid) {
        return 7000 + Math.abs(uuid.hashCode() % 100000);
    }
}
