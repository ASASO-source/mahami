package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.List;

public class Task {
    public long id;
    public String uuid;
    public String title;
    public String notes;
    public int priority; // 0 منخفضة, 1 متوسطة, 2 عالية
    public String dueDate; // yyyy-MM-dd or null
    public boolean done;
    public boolean deleted; // tombstone
    public int focusMinutes;
    public long createdAt;
    public long updatedAt;
    // ---- 4.0 ----
    public long completedAt;
    public long reminderAt; // epoch-ms, 0 = لا تذكير
    // 0.6.25: تنبيه مبكر إضافي قبل الموعد بالدقائق؛ -1 = حسب
    // الإعداد العام، 0 = عند الموعد فقط. لا يلغي تذكير الموعد.
    public int reminderAdvanceMinutes = -1;
    public String recurrence; // none/daily/weekly/monthly/every_n
    public int recurrenceInterval = 1;
    public String category = "";
    public String tags = "";
    public List<Subtask> subtasks = new ArrayList<>();
    public long sortOrder;
    // ---- 5.0 ----
    public String project = "";
    public String attachmentNames = ""; // أسماء وصفية فقط؛ الملفات محلية
    // ---- عابر: تقييم «اليوم» (TodayLogic) ----
    // يملؤه TaskDb عند الاستعلام لتعرض البطاقة سبب
    // الظهور من التقييم نفسه؛ لا يُحفظ ولا يُزامَن ولا
    // يدخل sameContent، فتغيّره لا يعني تعديل المهمة.
    public transient int todayReasons;
    public transient long todayAlertAt;
    public transient long todayReminderLabelAt;

    public static class Subtask {
        public String id;
        public String title;
        public boolean done;

        public Subtask() {}

        public Subtask(String id, String title, boolean done) {
            this.id = id;
            this.title = title;
            this.done = done;
        }

        public Subtask copy() {
            return new Subtask(id, title, done);
        }
    }

    public boolean isRecurring() {
        return recurrence != null && !recurrence.isEmpty() && !"none".equals(recurrence);
    }

    public int subtasksDone() {
        int n = 0;
        if (subtasks != null) for (Subtask s : subtasks) if (s.done) n++;
        return n;
    }

    public Task copy() {
        Task t = new Task();
        t.id = id;
        t.uuid = uuid;
        t.title = title;
        t.notes = notes;
        t.priority = priority;
        t.dueDate = dueDate;
        t.done = done;
        t.deleted = deleted;
        t.focusMinutes = focusMinutes;
        t.createdAt = createdAt;
        t.updatedAt = updatedAt;
        t.completedAt = completedAt;
        t.reminderAt = reminderAt;
        t.reminderAdvanceMinutes = reminderAdvanceMinutes;
        t.recurrence = recurrence;
        t.recurrenceInterval = recurrenceInterval;
        t.category = category;
        t.tags = tags;
        t.sortOrder = sortOrder;
        t.project = project;
        t.attachmentNames = attachmentNames;
        t.todayReasons = todayReasons;
        t.todayAlertAt = todayAlertAt;
        t.todayReminderLabelAt = todayReminderLabelAt;
        t.subtasks = new ArrayList<>();
        if (subtasks != null) for (Subtask s : subtasks) t.subtasks.add(s.copy());
        return t;
    }

    public boolean sameContent(Task o) {
        if (o == null) return false;
        if (!(eq(uuid, o.uuid)
                && eq(title, o.title)
                && eq(notes, o.notes)
                && priority == o.priority
                && eq(dueDate, o.dueDate)
                && done == o.done
                && deleted == o.deleted
                && focusMinutes == o.focusMinutes
                && createdAt == o.createdAt
                && updatedAt == o.updatedAt
                && completedAt == o.completedAt
                && reminderAt == o.reminderAt
                && reminderAdvanceMinutes == o.reminderAdvanceMinutes
                && eq(normRecurrence(recurrence), normRecurrence(o.recurrence))
                && Math.max(1, recurrenceInterval) == Math.max(1, o.recurrenceInterval)
                && eq(category, o.category)
                && eq(tags, o.tags)
                && sortOrder == o.sortOrder
                && eq(project, o.project)
                && eq(attachmentNames, o.attachmentNames))) return false;
        List<Subtask> a = subtasks == null ? new ArrayList<Subtask>() : subtasks;
        List<Subtask> b = o.subtasks == null ? new ArrayList<Subtask>() : o.subtasks;
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!eq(a.get(i).id, b.get(i).id)
                    || !eq(a.get(i).title, b.get(i).title)
                    || a.get(i).done != b.get(i).done) return false;
        }
        return true;
    }

    static String normRecurrence(String r) {
        return r == null || r.isEmpty() ? "none" : r;
    }

    private static boolean eq(String a, String b) {
        if (a == null) return b == null || b.isEmpty();
        if (b == null) return a.isEmpty();
        return a.equals(b);
    }
}
