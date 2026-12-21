package io.github.asaso.mahami;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * ودجت الشاشة الرئيسية (5.0): عدد مهام «اليوم» المتبقية بالتعريف الموحّد (TodayLogic: متأخرة/مستحقة
 * اليوم/ تنبيهها اليوم ولو استحقاقها لاحقاً) وأول 5 مهام، لكل منها زر إكمال ✓ بضغطة
 * (WidgetActionReceiver) وضغط العنوان يفتح المهمة، وأزرار «+ مهمة» و«صوت» و«تركيز». يُحدَّث دورياً
 * كل 30 دقيقة (widget_tasks_info.xml) وفورياً عبر refreshAll بعد أي تغيير محلي وبعد الإكمال من
 * الودجت نفسه، وعند تغيير حجمه.
 *
 * <p>الخصوصية: إن كان قفل التطبيق مفعّلاً وإخفاء العناوين مفعّلاً يُعرض العدد فقط — بلا عناوين وبلا
 * أزرار إكمال (والمستقبِل يرفض الإكمال أيضاً إن وصلته ضغطة من ودجت قديم). الألوان تتبع
 * AppPrefs.isDark.
 *
 * <p>واجهة الدمج: زر الصوت يفتح MainActivity بـ extras: "voice_add" = true و "quick_add" = true على
 * MainActivity.handleIntent قراءة voice_add واستدعاء startVoiceInput (حتى يتم ذلك يفتح الزر الإضافة
 * السريعة مركّزة كالمعتاد).
 */
public class TasksWidgetProvider extends AppWidgetProvider {

    public static final String EXTRA_VOICE_ADD = "voice_add";
    private static final int MAX_ROWS = 5;

    private static final int[] ROW_IDS = {
        R.id.widget_row1, R.id.widget_row2, R.id.widget_row3, R.id.widget_row4, R.id.widget_row5
    };
    private static final int[] TASK_IDS = {
        R.id.widget_task1,
        R.id.widget_task2,
        R.id.widget_task3,
        R.id.widget_task4,
        R.id.widget_task5
    };
    private static final int[] DONE_IDS = {
        R.id.widget_done1,
        R.id.widget_done2,
        R.id.widget_done3,
        R.id.widget_done4,
        R.id.widget_done5
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        try {
            for (int id : appWidgetIds) {
                manager.updateAppWidget(id, buildViews(context));
            }
        } catch (Exception ignored) {
            // التحديث الدوري التالي يعيد المحاولة؛ لا انهيار من ودجت
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(
            Context context, AppWidgetManager manager, int appWidgetId, Bundle newOptions) {
        try {
            manager.updateAppWidget(appWidgetId, buildViews(context));
        } catch (Exception ignored) {
            // كما في onUpdate
        }
    }

    /** تحديث كل نسخ الودجت (يستدعيه TaskActions بعد أي تغيير). */
    public static void refreshAll(Context context) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            if (manager == null) return;
            int[] ids =
                    manager.getAppWidgetIds(new ComponentName(context, TasksWidgetProvider.class));
            if (ids == null || ids.length == 0) return;
            RemoteViews views = buildViews(context);
            for (int id : ids) {
                manager.updateAppWidget(id, views);
            }
        } catch (Exception ignored) {
            // ودجت لا يجب أن يُسقط التطبيق؛ التحديث الدوري يعيد المحاولة
        }
    }

    private static RemoteViews buildViews(Context context) {
        boolean dark = AppPrefs.isDark(context);
        // ألوان اللوحة الافتراضية 6.7 (داكن عميق/نهاري نظيف)؛
        // الأسطح المدوّرة موارد drawable بنفس الألوان وحدودها.
        int inkColor = Color.parseColor(dark ? "#F4F7FC" : "#101828");
        int mutedColor = Color.parseColor(dark ? "#AEBDD1" : "#52607A");
        int accentColor = Color.parseColor(dark ? "#2DD4BF" : "#0F766E");
        int borderColor = Color.parseColor(dark ? "#33465F" : "#C9D4E3");
        int onAccent = dark ? BackgroundLogic.ON_ACCENT_DARK : Color.WHITE;
        int surfaceRes = dark ? R.drawable.widget_surface_dark : R.drawable.widget_surface_light;
        int accentRes = dark ? R.drawable.widget_accent_dark : R.drawable.widget_accent_light;
        int chipRes = dark ? R.drawable.widget_chip_dark : R.drawable.widget_chip_light;

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_tasks);
        views.setInt(R.id.widget_root, "setBackgroundResource", surfaceRes);
        // اتجاه الودجت يتبع لغة الواجهة وفرض الاتجاه اليدوي
        boolean rtl =
                DisplayLogic.isRtl(UiPrefs.display(context).direction, AppPrefs.language(context));
        views.setInt(
                R.id.widget_root,
                "setLayoutDirection",
                rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        views.setInt(R.id.widget_divider, "setBackgroundColor", borderColor);
        views.setInt(R.id.widget_count, "setBackgroundResource", chipRes);
        views.setTextColor(R.id.widget_title, inkColor);
        views.setTextColor(R.id.widget_count, accentColor);
        views.setTextViewText(R.id.widget_title, I18n.t(context, "مهامي"));

        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        List<Task> tasks;
        boolean dataUnavailable = false;
        TaskDb db = new TaskDb(context);
        try {
            // مهام «اليوم» بالتعريف الموحّد وترتيبه
            // الافتراضي نفسه كفلتر «اليوم» حرفياً
            tasks = db.query(TaskDb.FILTER_TODAY, "", today, today, null, TaskDb.SORT_SMART);
            if (tasks == null) tasks = new java.util.ArrayList<Task>();
        } catch (Exception e) {
            // غياب/تلف البيانات لحظياً: ودجت فارغ صادق بدل تعليق/انهيار
            tasks = new java.util.ArrayList<Task>();
            dataUnavailable = true;
        } finally {
            db.close();
        }
        // معرّفات فريدة في العرض حتى لو تكرر صف في الاستعلام
        tasks = DuplicateLogic.uniqueByUuid(tasks);
        // الودجت يعرض «متبقي اليوم»: مهام اليوم الصارمة غير المكتملة فقط،
        // فلا تُعدّ المكتملة متبقية ولا تظهر بزر إكمال.
        java.util.List<Task> remaining = new java.util.ArrayList<>();
        for (Task task : tasks) {
            if (!task.done) remaining.add(task);
        }
        tasks = remaining;

        int count = tasks.size();
        views.setTextViewText(
                R.id.widget_count,
                count == 0
                        ? I18n.t(context, "يومك خفيف")
                        : I18n.tf(context, "متبقي اليوم: %s", count));

        boolean hideTitles =
                AppPrefs.lockEnabled(context) && AppPrefs.hideTitlesWhenLocked(context);

        for (int i = 0; i < MAX_ROWS; i++) {
            if (hideTitles || i >= count) {
                views.setViewVisibility(ROW_IDS[i], View.GONE);
                // إفراغ النص والوصف فلا يبقى عنوان مقروء لقارئ شاشة
                // أو في لقطة ودجت قديمة عند إخفاء العناوين مع القفل
                views.setTextViewText(TASK_IDS[i], "");
                views.setContentDescription(TASK_IDS[i], "");
                views.setContentDescription(DONE_IDS[i], "");
                continue;
            }
            Task task = tasks.get(i);
            views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
            views.setTextColor(TASK_IDS[i], i == 0 ? inkColor : mutedColor);
            String title = task.title == null ? "" : task.title;
            views.setTextViewText(TASK_IDS[i], title);
            views.setInt(DONE_IDS[i], "setBackgroundResource", accentRes);
            views.setTextColor(DONE_IDS[i], onAccent);
            views.setContentDescription(DONE_IDS[i], I18n.tf(context, "إكمال: %s", title));

            // إكمال بضغطة: Intent مميز بالبيانات حتى لا تتداخل الصفوف
            // (مساواة Intent تتجاهل الـ extras، لذا الـ data تحمل uuid).
            Intent doneIntent = new Intent(context, WidgetActionReceiver.class);
            doneIntent.setAction(WidgetActionReceiver.ACTION_COMPLETE_TASK);
            doneIntent.setData(Uri.parse("mahami://widget/complete/" + Uri.encode(task.uuid)));
            doneIntent.putExtra(WidgetActionReceiver.EXTRA_TASK_UUID, task.uuid);
            views.setOnClickPendingIntent(
                    DONE_IDS[i],
                    PendingIntent.getBroadcast(
                            context,
                            200 + i,
                            doneIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

            // ضغط العنوان يفتح المهمة في القائمة
            Intent openTask = new Intent(context, MainActivity.class);
            openTask.setData(Uri.parse("mahami://widget/open/" + Uri.encode(task.uuid)));
            openTask.putExtra("open_task_uuid", task.uuid);
            openTask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            views.setOnClickPendingIntent(
                    TASK_IDS[i],
                    PendingIntent.getActivity(
                            context,
                            300 + i,
                            openTask,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        if (hideTitles) {
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE);
            views.setTextColor(R.id.widget_empty, mutedColor);
            views.setTextViewText(
                    R.id.widget_empty, I18n.t(context, "العناوين مخفية لأن قفل التطبيق مفعّل"));
        } else if (count == 0) {
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE);
            views.setTextColor(R.id.widget_empty, mutedColor);
            views.setTextViewText(
                    R.id.widget_empty,
                    I18n.t(context, dataUnavailable ? "المهام غير متاحة الآن" : "لا مهام لليوم"));
        } else {
            views.setViewVisibility(R.id.widget_empty, View.GONE);
        }

        // أزرار: إضافة سريعة، إضافة صوتية، تركيز؛ ونقر الجسم يفتح القائمة
        views.setTextViewText(R.id.widget_add, I18n.t(context, "+ مهمة"));
        views.setTextViewText(R.id.widget_voice, I18n.t(context, "صوت"));
        views.setTextViewText(R.id.widget_focus, I18n.t(context, "تركيز"));
        views.setInt(R.id.widget_add, "setBackgroundResource", accentRes);
        views.setTextColor(R.id.widget_add, onAccent);
        views.setInt(R.id.widget_voice, "setBackgroundResource", chipRes);
        views.setTextColor(R.id.widget_voice, inkColor);
        views.setInt(R.id.widget_focus, "setBackgroundResource", chipRes);
        views.setTextColor(R.id.widget_focus, inkColor);

        Intent addIntent = new Intent(context, MainActivity.class);
        addIntent.putExtra("quick_add", true);
        addIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(
                R.id.widget_add,
                PendingIntent.getActivity(
                        context,
                        101,
                        addIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent voiceIntent = new Intent(context, MainActivity.class);
        voiceIntent.setData(Uri.parse("mahami://widget/voice"));
        voiceIntent.putExtra(EXTRA_VOICE_ADD, true);
        voiceIntent.putExtra("quick_add", true);
        voiceIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(
                R.id.widget_voice,
                PendingIntent.getActivity(
                        context,
                        103,
                        voiceIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent focusIntent = new Intent(context, FocusActivity.class);
        focusIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(
                R.id.widget_focus,
                PendingIntent.getActivity(
                        context,
                        102,
                        focusIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                        context,
                        100,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        return views;
    }
}
