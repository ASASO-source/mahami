package io.github.asaso.mahami;

import android.content.Context;

/**
 * إجراءات مهام مركزية تستخدمها الواجهة والإشعارات والودجت حتى لا تتفرع قواعد
 * التكرار/التذكير/المزامنة. كل تغيير محلي يعلّم المزامنة «بانتظار الرفع» ويحدّث التذكيرات والودجت.
 */
public final class TaskActions {
    private TaskActions() {}

    public static class CompleteResult {
        public Task nextOccurrence; // النسخة التالية إن كانت متكررة
    }

    /**
     * تعليم مهمة كمكتملة/غير مكتملة. عند إكمال متكررة تُنشأ النسخة التالية (معرّف حتمي يمنع
     * التكرار). يعيد النسخة المنشأة أو null.
     */
    public static Task setDone(Context context, Task task, boolean done) {
        TaskDb db = new TaskDb(context);
        Task next = null;
        try {
            Task current = db.getByUuid(task.uuid);
            if (current == null) current = task;
            boolean wasDone = current.done;
            db.setDoneByUuid(current.uuid, done);
            if (done && !wasDone && current.isRecurring() && !current.deleted) {
                next = RecurrenceLogic.nextOccurrence(current, System.currentTimeMillis());
                if (next != null && db.getByUuid(next.uuid) == null) {
                    db.insert(next);
                } else {
                    next = null;
                }
            }
        } finally {
            db.close();
        }
        if (done) {
            // الإكمال يوقف التكرار والتأجيل فوراً (0.6.25)؛
            // إلغاء الإكمال يعيد الجدولة عبر afterLocalChange.
            ReminderScheduler.cancel(context, task.uuid);
            // وإشعارها الظاهر وملخص مجموعته (0.6.25 تجميع)
            ReminderReceiver.cancelForTask(context, task.uuid);
        }
        afterLocalChange(context);
        return next;
    }

    public static void delete(Context context, Task task) {
        TaskDb db = new TaskDb(context);
        try {
            db.delete(task.id);
        } finally {
            db.close();
        }
        ReminderScheduler.cancel(context, task.uuid);
        ReminderReceiver.cancelForTask(context, task.uuid);
        afterLocalChange(context);
    }

    /** تراجع عن حذف/إكمال: يستعيد لقطة المهمة كما كانت تماماً. */
    public static void restore(Context context, Task snapshot) {
        TaskDb db = new TaskDb(context);
        try {
            Task copy = snapshot.copy();
            copy.updatedAt = System.currentTimeMillis();
            db.upsertFromSync(copy);
        } finally {
            db.close();
        }
        afterLocalChange(context);
    }

    public static void afterLocalChange(Context context) {
        SyncManager.markDirty(context);
        refreshSystem(context);
    }

    /** تحديث التذكيرات والودجت بما يعكس قاعدة البيانات الحالية. */
    public static void refreshSystem(Context context) {
        try {
            ReminderScheduler.rescheduleAll(context);
        } catch (Exception ignored) {
            // التذكير لا يجب أن يُسقط إجراء المستخدم
        }
        try {
            TasksWidgetProvider.refreshAll(context);
        } catch (Exception ignored) {
            // الودجت اختياري
        }
    }
}
