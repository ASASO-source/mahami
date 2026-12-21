package io.github.asaso.mahami;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * تقويم الجهاز (5.0) بأقل صلاحيات ممكنة: - قراءة مواعيد يوم من Calendar Provider بصلاحية
 * READ_CALENDAR اختيارية تُطلب وقت الحاجة فقط (المانيفست يعلنها، والتطبيق يعمل كاملاً دونها). -
 * إنشاء حدث من مهمة عبر Intent إدراج (ACTION_INSERT) يفتح تطبيق تقويم المستخدم ليؤكد بنفسه — دون
 * WRITE_CALENDAR إطلاقاً، فلا نكتب في تقويم المستخدم من ورائه ولا نطلب صلاحية كتابة. كل النتائج
 * تحمل رسالة عربية جاهزة للعرض عند غياب تقويم/رفض صلاحية.
 *
 * <p>واجهة الدمج (تستدعيها أي شاشة، مثلاً CalendarActivity): if
 * (!DeviceCalendar.hasReadPermission(ctx)) DeviceCalendar.requestReadPermission(activity, REQ); //
 * ثم في // onRequestPermissionsResult: DeviceCalendar.isGrantedResult(...) DeviceCalendar.DayResult
 * r = DeviceCalendar.eventsToday(ctx); if (r.permissionNeeded) ... else if (r.errorAr != null)
 * toast(r.errorAr) else اعرض r.events (title/beginAt/endAt/allDay/calendarName/location)
 * DeviceCalendar.openInsertEvent(activity, task); // يعيد false + رسالة
 */
public final class DeviceCalendar {
    private DeviceCalendar() {}

    /** رمز طلب مقترح لنتائج onRequestPermissionsResult عند الدمج. */
    public static final int REQUEST_READ_CALENDAR = 5010;

    public static final String MSG_PERMISSION_NEEDED =
            "لرؤية مواعيد تقويم جهازك اليوم، اسمح للتطبيق بقراءة التقويم. "
                    + "القراءة اختيارية ولا تُستخدم إلا لعرض مواعيدك هنا.";
    public static final String MSG_PERMISSION_DENIED =
            "لم يُسمح بقراءة التقويم، فلا تظهر مواعيد الجهاز. "
                    + "يمكنك السماح لاحقاً من إعدادات أندرويد > التطبيقات > مهامي > الأذونات.";
    public static final String MSG_NO_CALENDAR =
            "لا يوجد تطبيق تقويم أو تقويم متاح على هذا الجهاز.";
    public static final String MSG_READ_FAILED =
            "تعذّرت قراءة مواعيد التقويم الآن. حاول مجدداً بعد قليل.";
    public static final String MSG_NO_EVENTS_TODAY = "لا مواعيد في تقويم جهازك اليوم.";
    public static final String MSG_INSERT_UNAVAILABLE =
            "لا يوجد تطبيق تقويم على الجهاز لإضافة الحدث إليه.";

    /** موعد واحد من تقويم الجهاز (بيانات عرض فقط). */
    public static class Event {
        public long eventId;
        public String title = "";
        public long beginAt; // epoch-ms
        public long endAt; // epoch-ms
        public boolean allDay;
        public String calendarName = "";
        public String location = "";

        /** سطر وقت عربي مختصر: «طوال اليوم» أو «09:30 – 10:30». */
        public String timeLabelAr() {
            return timeLabel("ar");
        }

        public String timeLabel(String lang) {
            if (allDay) return I18n.translate(lang, "طوال اليوم");
            SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.US);
            String begin = fmt.format(beginAt);
            if (endAt <= beginAt) return begin;
            return begin + " – " + fmt.format(endAt);
        }
    }

    /** نتيجة قراءة يوم: أحداث، أو حاجة لصلاحية، أو رسالة عربية للعرض. */
    public static class DayResult {
        public final List<Event> events = new ArrayList<>();
        public boolean permissionNeeded;

        /** رسالة عربية جاهزة للعرض، أو null عند نجاح فيه أحداث. */
        public String messageAr;
    }

    // ---------- صلاحية القراءة الاختيارية ----------

    public static boolean hasReadPermission(Context context) {
        return context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** هل يفضّل شرح سبب الصلاحية قبل طلبها مجدداً (رفض سابق دون حظر نهائي). */
    public static boolean shouldExplainPermission(Activity activity) {
        return activity.shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR);
    }

    /** طلب الصلاحية عند الحاجة فقط؛ النتيجة تصل onRequestPermissionsResult. */
    public static void requestReadPermission(Activity activity, int requestCode) {
        activity.requestPermissions(new String[] {Manifest.permission.READ_CALENDAR}, requestCode);
    }

    /** تفسير نتيجة onRequestPermissionsResult لهذا الطلب. */
    public static boolean isGrantedResult(String[] permissions, int[] grantResults) {
        if (permissions == null || grantResults == null) return false;
        for (int i = 0; i < permissions.length && i < grantResults.length; i++) {
            if (Manifest.permission.READ_CALENDAR.equals(permissions[i])) {
                return grantResults[i] == PackageManager.PERMISSION_GRANTED;
            }
        }
        return false;
    }

    // ---------- قراءة مواعيد يوم ----------

    public static DayResult eventsToday(Context context) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return eventsForDay(context, cal.getTimeInMillis());
    }

    /**
     * مواعيد اليوم الذي يبدأ عند dayStartMs (منتصف الليل المحلي)، مرتبة بوقت البدء، شاملة المتكررة
     * (Instances). لا ترمي استثناءات: غياب الصلاحية/التقويم يعود في DayResult برسالة عربية.
     */
    public static DayResult eventsForDay(Context context, long dayStartMs) {
        DayResult result = new DayResult();
        if (!hasReadPermission(context)) {
            result.permissionNeeded = true;
            result.messageAr = MSG_PERMISSION_NEEDED;
            return result;
        }
        long dayEndMs = dayStartMs + 24L * 60 * 60 * 1000;
        Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, dayStartMs);
        ContentUris.appendId(builder, dayEndMs);
        String[] projection = {
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.EVENT_LOCATION,
        };
        Cursor cursor = null;
        try {
            cursor =
                    context.getContentResolver()
                            .query(
                                    builder.build(),
                                    projection,
                                    null,
                                    null,
                                    CalendarContract.Instances.BEGIN + " ASC");
            if (cursor == null) {
                result.messageAr = MSG_NO_CALENDAR;
                return result;
            }
            while (cursor.moveToNext()) {
                Event e = new Event();
                e.eventId = cursor.getLong(0);
                e.title = orEmpty(cursor.getString(1));
                if (e.title.trim().isEmpty()) e.title = "(بدون عنوان)";
                e.beginAt = cursor.getLong(2);
                e.endAt = cursor.getLong(3);
                e.allDay = cursor.getInt(4) != 0;
                e.calendarName = orEmpty(cursor.getString(5));
                e.location = orEmpty(cursor.getString(6));
                result.events.add(e);
            }
        } catch (SecurityException denied) {
            // سُحبت الصلاحية بين الفحص والقراءة
            result.events.clear();
            result.permissionNeeded = true;
            result.messageAr = MSG_PERMISSION_DENIED;
            return result;
        } catch (Exception failed) {
            result.events.clear();
            result.messageAr = MSG_READ_FAILED;
            return result;
        } finally {
            if (cursor != null) cursor.close();
        }
        if (result.events.isEmpty()) result.messageAr = MSG_NO_EVENTS_TODAY;
        return result;
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    // ---------- إنشاء حدث من مهمة دون صلاحية كتابة ----------

    /**
     * Intent إدراج حدث في تطبيق تقويم المستخدم (يؤكد/يعدّل هناك بنفسه). الوقت: تذكير المهمة إن
     * وُجد، وإلا تاريخ استحقاقها 09:00–10:00، وإلا بعد ساعة من الآن لمدة ساعة.
     */
    public static Intent buildInsertEventIntent(Task task) {
        long begin;
        long end;
        if (task != null && task.reminderAt > 0) {
            begin = task.reminderAt;
            end = begin + 60L * 60 * 1000;
        } else {
            long dueDay = parseDueDayStart(task == null ? null : task.dueDate);
            if (dueDay > 0) {
                begin = dueDay + 9L * 60 * 60 * 1000;
                end = begin + 60L * 60 * 1000;
            } else {
                begin = System.currentTimeMillis() + 60L * 60 * 1000;
                end = begin + 60L * 60 * 1000;
            }
        }
        Intent intent = new Intent(Intent.ACTION_INSERT);
        intent.setData(CalendarContract.Events.CONTENT_URI);
        intent.putExtra(
                CalendarContract.Events.TITLE,
                task == null || task.title == null ? "" : task.title);
        if (task != null && task.notes != null && !task.notes.trim().isEmpty()) {
            intent.putExtra(CalendarContract.Events.DESCRIPTION, task.notes);
        }
        intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin);
        intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end);
        return intent;
    }

    /**
     * فتح شاشة إضافة الحدث. يعيد null عند النجاح، أو رسالة عربية للعرض عند غياب تطبيق تقويم (بدل
     * رمي ActivityNotFoundException للواجهة).
     */
    public static String openInsertEvent(Activity activity, Task task) {
        try {
            activity.startActivity(buildInsertEventIntent(task));
            return null;
        } catch (ActivityNotFoundException e) {
            return MSG_INSERT_UNAVAILABLE;
        }
    }

    /** منتصف ليل يوم yyyy-MM-dd محلياً، أو -1 إن غاب/فسد التاريخ. */
    static long parseDueDayStart(String dueDate) {
        if (dueDate == null || dueDate.trim().isEmpty()) return -1;
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            fmt.setLenient(false);
            Calendar cal = Calendar.getInstance();
            cal.setTime(fmt.parse(dueDate.trim()));
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        } catch (Exception e) {
            return -1;
        }
    }
}
