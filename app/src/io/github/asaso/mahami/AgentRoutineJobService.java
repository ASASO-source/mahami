package io.github.asaso.mahami;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/**
 * روتينات ذكاء مجدولة (6.0): فحص دوري عبر JobScheduler، وتشغيل الروتين المستحق بمزوّده وصلاحياته.
 * قيود النظام (توفير الطاقة) قد تؤخر التشغيل؛ الروتين الفائت يُنفَّذ عند أول فحص لاحق أو عند فتح
 * شاشة المساعد، ويُعلَّم بصدق في الإشعار. روتين قديم بمزوّد «مساعدي» الملغي (6.4) يعمل بمزوّد API
 * الافتراضي ويُحدَّث مزوّده المحفوظ.
 */
public class AgentRoutineJobService extends JobService {

    private static final int JOB_ID = 6101;
    private static final String CHANNEL_ID = "agent_routines";

    public static void schedule(Context context) {
        JobScheduler scheduler =
                (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) return;
        JobInfo job =
                new JobInfo.Builder(
                                JOB_ID, new ComponentName(context, AgentRoutineJobService.class))
                        .setPeriodic(60 * 60 * 1000L)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPersisted(true)
                        .build();
        scheduler.schedule(job);
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context context = getApplicationContext();
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    runDueRoutines(context);
                                } finally {
                                    jobFinished(params, false);
                                }
                            }
                        })
                .start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }

    /** تشغيل كل روتين مستحق؛ يعيد عدد ما بدأ تشغيله. */
    public static int runDueRoutines(final Context context) {
        long now = System.currentTimeMillis();
        List<AgentRoutines.Routine> routines = AgentStore.routines(context);
        List<AgentRoutines.Routine> due = AgentRoutines.dueRoutines(routines, now);
        int started = 0;
        for (final AgentRoutines.Routine routine : due) {
            boolean missed = AgentRoutines.isMissed(routine, now);
            AgentRoutines.markRun(routine, now);
            AgentStore.saveRoutines(context, routines);
            started++;
            runRoutine(context, routines, routine, missed);
        }
        return started;
    }

    private static void runRoutine(
            final Context context,
            final List<AgentRoutines.Routine> routines,
            final AgentRoutines.Routine routine,
            final boolean missed) {
        String provider = routine.provider;
        if (provider == null || AiLogic.isAssistantSyncSetting(provider)) {
            // 6.4: أُلغي مزوّد مساعدي؛ الروتين القديم يعمل بالافتراضي.
            provider =
                    AiLogic.resolveDefaultProvider(
                            provider,
                            AppPrefs.get(context).getString("ai_last_api_provider", null),
                            hasKey(context, AiLogic.PROVIDER_META),
                            hasKey(context, AiLogic.PROVIDER_GEMINI),
                            hasKey(context, AiLogic.PROVIDER_OPENAI));
            routine.provider = provider;
            AgentStore.saveRoutines(context, routines);
        }
        CustomProviders.Provider custom = null;
        String customId = AiLogic.customIdFromSetting(provider);
        if (customId != null) {
            custom = CustomProviders.find(context, customId);
            if (custom == null || !custom.enabled) {
                notifyUser(
                        context,
                        routine,
                        I18n.tf(
                                context,
                                "روتين «%s»: المزوّد المخصص محذوف أو معطّل.",
                                routine.name));
                return;
            }
        }
        String keyStoreName = customId == null ? provider : CustomProviders.keyStoreName(customId);
        String key = SecureKeyStore.getKey(context, keyStoreName);
        boolean keyOptional = custom != null && custom.isLocal();
        if ((key == null || key.trim().isEmpty()) && !keyOptional) {
            notifyUser(
                    context,
                    routine,
                    I18n.tf(
                            context,
                            "روتين «%s»: لا مفتاح API محفوظ للمزوّد، فلم يُشغَّل.",
                            routine.name));
            return;
        }
        String system =
                AgentActions.systemInstruction(AgentActions.todayString(System.currentTimeMillis()))
                        + "\n\nمهام المستخدم الحالية:\n"
                        + AiLogic.buildTasksContext(visibleTasks(context));
        AiClient.Callback callback =
                new AiClient.Callback() {
                    @Override
                    public void onSuccess(String text) {
                        AgentExecutor.Outcome outcome =
                                AgentExecutor.executeReply(context, routine.provider, text);
                        notifyUser(
                                context,
                                routine,
                                I18n.tf(
                                        context,
                                        "روتين «%s»%s: %s",
                                        routine.name,
                                        missed ? I18n.t(context, " (نُفّذ متأخراً عن موعده)") : "",
                                        outcome.summaryAr));
                    }

                    @Override
                    public void onError(String arabicMessage) {
                        notifyUser(
                                context,
                                routine,
                                I18n.tf(
                                        context,
                                        "روتين «%s» تعذّر: %s",
                                        routine.name,
                                        arabicMessage));
                    }
                };
        if (custom != null) {
            AiClient.sendCustomAsync(context, custom, key, system, routine.instructions, callback);
        } else {
            String model = AppPrefs.aiModel(context, provider);
            AiClient.sendAsync(
                    context, provider, model, key, system, routine.instructions, callback);
        }
    }

    private static boolean hasKey(Context context, String provider) {
        String key = SecureKeyStore.getKey(context, provider);
        return key != null && !key.trim().isEmpty();
    }

    private static List<Task> visibleTasks(Context context) {
        TaskDb db = new TaskDb(context);
        try {
            return db.getVisibleTasks();
        } finally {
            db.close();
        }
    }

    private static void notifyUser(Context context, AgentRoutines.Routine routine, String text) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL_ID,
                            I18n.t(context, "روتينات الذكاء"),
                            NotificationManager.IMPORTANCE_DEFAULT);
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, AssistantActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending =
                PendingIntent.getActivity(
                        context,
                        routine.id == null ? 0 : routine.id.hashCode(),
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder =
                Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(context, CHANNEL_ID)
                        : new Notification.Builder(context);
        // نص الروتين قد يذكر عناوين مهام؛ إخفاء العناوين مع القفل
        // يجعل الإشعار عاماً
        boolean hide = AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context);
        String shownText = hide ? I18n.t(context, "افتح «مهامي» لعرض النتيجة") : text;
        Notification notification =
                builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentTitle(I18n.t(context, "مهامي — روتين ذكاء"))
                        .setContentText(shownText)
                        .setStyle(new Notification.BigTextStyle().bigText(shownText))
                        .setVisibility(
                                hide
                                        ? android.app.Notification.VISIBILITY_PRIVATE
                                        : android.app.Notification.VISIBILITY_PUBLIC)
                        .setContentIntent(pending)
                        .setAutoCancel(true)
                        .build();
        manager.notify(
                6100 + Math.abs(routine.id == null ? 0 : routine.id.hashCode() % 100),
                notification);
    }
}
