package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * منطق لوحة كانبان خالص لإصدار 6.0 (بلا أندرويد، قابل للاختبار على JVM): تجميع المهام في أعمدة حسب
 * الحالة الزمنية أو حسب المشروع، وترتيب داخل العمود، وحساب أثر نقل مهمة إلى عمود آخر كدالة نقية
 * ترجع نسخة معدّلة دون لمس الأصل — الحفظ والمزامنة والتذكيرات على الواجهة/المنسق.
 *
 * <p>اتفاقات موثقة: - المهام المحذوفة ناعماً (deleted) والعناصر null تُستبعد دائماً. - عمود الحالة:
 * المكتملة في «مكتمل» مهما كان استحقاقها؛ تاريخ استحقاق فاسد/فارغ يُعامل كـ«بلا تاريخ». - الترتيب
 * داخل العمود: sortOrder اليدوي تصاعدياً أولاً (حتى يعمل السحب داخل العمود)، ثم الأولوية تنازلياً،
 * ثم الاستحقاق تصاعدياً (بلا تاريخ أخيراً)، ثم التذكير، ثم الأقدم إنشاءً، ثم العنوان. في أعمدة
 * المشاريع تُدفع المكتملة لآخر العمود (الأحدث إكمالاً أولاً بينها) حتى لا تزاحم المفتوحة. - النقل
 * لا يلمس reminderAt إطلاقاً (لا حذف صامت لتذكير)؛ إن صار التذكير في الماضي يتجاهله مجدول التذكيرات
 * أصلاً، والواجهة حرة في اقتراح تعديله. - النقل إلى العمود الحالي نفسه بلا تغيير فعلي يرجع نسخة
 * مطابقة دون رفع updatedAt، حتى لا تتولد تغييرات مزامنة وهمية. - كل الدوال تأخذ {@code now}
 * (epoch-ms) صراحة ولا تقرأ ساعة النظام.
 */
public final class KanbanLogic {

    private KanbanLogic() {}

    /** اسم عمود/قيمة «بدون مشروع» (نفس قيمة ProductivityLogic.NO_PROJECT). */
    public static final String NO_PROJECT = "بدون مشروع";

    /** أعمدة الحالة الزمنية بترتيب العرض. */
    public enum Column {
        OVERDUE("overdue", "متأخر"),
        TODAY("today", "اليوم"),
        UPCOMING("upcoming", "قادم"),
        NO_DATE("no_date", "بلا تاريخ"),
        DONE("done", "مكتمل");

        private final String key;
        private final String labelAr;

        Column(String key, String labelAr) {
            this.key = key;
            this.labelAr = labelAr;
        }

        /** مفتاح ثابت للتخزين/الواجهة. */
        public String key() {
            return key;
        }

        public String labelAr() {
            return labelAr;
        }

        /** من مفتاح key() أو null إن غير معروف. */
        public static Column fromKey(String key) {
            if (key == null) return null;
            for (Column column : values()) {
                if (column.key.equals(key)) return column;
            }
            return null;
        }
    }

    /** عمود لوحة واحد: حالة زمنية (column != null) أو مشروع (project). */
    public static class KanbanColumn {
        /** مفتاح ثابت: Column.key() أو اسم المشروع (NO_PROJECT للفارغ). */
        public String key;

        /** عنوان العرض بالعربية/اسم المشروع. */
        public String title;

        /** عمود الحالة، أو null إن كان عمود مشروع. */
        public Column column;

        /** اسم المشروع (NO_PROJECT للفارغ)، أو null إن كان عمود حالة. */
        public String project;

        public final List<Task> tasks = new ArrayList<>();

        public int count() {
            return tasks.size();
        }

        public int openCount() {
            int n = 0;
            for (Task task : tasks) if (!task.done) n++;
            return n;
        }

        public int doneCount() {
            int n = 0;
            for (Task task : tasks) if (task.done) n++;
            return n;
        }

        public int highPriorityOpenCount() {
            int n = 0;
            for (Task task : tasks) {
                if (!task.done && task.priority >= 2) n++;
            }
            return n;
        }
    }

    // ================= التصنيف والتجميع =================

    /** عمود الحالة لمهمة، أو null إن كانت null/محذوفة (لا تظهر في اللوحة). */
    public static Column columnOf(Task task, long now) {
        if (task == null || task.deleted) return null;
        if (task.done) return Column.DONE;
        if (!isValidDate(task.dueDate)) return Column.NO_DATE;
        String today = RecurrenceLogic.todayString(now);
        int cmp = task.dueDate.compareTo(today);
        if (cmp < 0) return Column.OVERDUE;
        if (cmp == 0) return Column.TODAY;
        return Column.UPCOMING;
    }

    /**
     * لوحة الحالة: خمسة أعمدة دائماً بترتيب Column (حتى الفارغة، لترسمها الواجهة)، مهام كل عمود
     * مرتبة بـ COLUMN_ORDER.
     */
    public static List<KanbanColumn> boardByStatus(List<Task> tasks, long now) {
        Map<Column, KanbanColumn> byColumn = new LinkedHashMap<>();
        for (Column column : Column.values()) {
            KanbanColumn boardColumn = new KanbanColumn();
            boardColumn.key = column.key();
            boardColumn.title = column.labelAr();
            boardColumn.column = column;
            byColumn.put(column, boardColumn);
        }
        // معرّفات فريدة في العرض: نفس uuid وارد مرتين (إعادة تحميل أو
        // دمج قوائم) لا يصنع بطاقتين؛ المكررات الحقيقية بمعرّفات
        // مختلفة تبقى ظاهرة وتُعلَّم في الواجهة كمكررة محتملة.
        for (Task task : DuplicateLogic.uniqueByUuid(tasks)) {
            Column column = columnOf(task, now);
            if (column != null) byColumn.get(column).tasks.add(task);
        }
        List<KanbanColumn> out = new ArrayList<>(byColumn.values());
        for (KanbanColumn boardColumn : out) {
            Collections.sort(boardColumn.tasks, COLUMN_ORDER);
        }
        return out;
    }

    /** لوحة المشاريع شاملة المكتملة (في آخر كل عمود). */
    public static List<KanbanColumn> boardByProject(List<Task> tasks, long now) {
        return boardByProject(tasks, now, true);
    }

    /**
     * لوحة المشاريع: عمود لكل مشروع موجود فعلياً (الفارغ = «بدون مشروع»)، مرتبة: الأكثر مهام مفتوحة
     * أولاً ثم الاسم، و«بدون مشروع» أخيراً دائماً. لا أعمدة فارغة هنا (لا قائمة مشاريع معروفة
     * مسبقاً). {@code now} محفوظ لتوحيد التوقيع مع boardByStatus.
     */
    public static List<KanbanColumn> boardByProject(
            List<Task> tasks, long now, boolean includeDone) {
        Map<String, KanbanColumn> byProject = new LinkedHashMap<>();
        {
            for (Task task : DuplicateLogic.uniqueByUuid(tasks)) {
                if (task.deleted) continue;
                if (task.done && !includeDone) continue;
                String name = projectName(task);
                KanbanColumn boardColumn = byProject.get(name);
                if (boardColumn == null) {
                    boardColumn = new KanbanColumn();
                    boardColumn.key = name;
                    boardColumn.title = name;
                    boardColumn.project = name;
                    byProject.put(name, boardColumn);
                }
                boardColumn.tasks.add(task);
            }
        }
        List<KanbanColumn> out = new ArrayList<>(byProject.values());
        for (KanbanColumn boardColumn : out) {
            Collections.sort(boardColumn.tasks, PROJECT_COLUMN_ORDER);
        }
        Collections.sort(
                out,
                new Comparator<KanbanColumn>() {
                    @Override
                    public int compare(KanbanColumn a, KanbanColumn b) {
                        boolean aNone = NO_PROJECT.equals(a.project);
                        boolean bNone = NO_PROJECT.equals(b.project);
                        if (aNone != bNone) return aNone ? 1 : -1;
                        if (a.openCount() != b.openCount()) {
                            return b.openCount() - a.openCount();
                        }
                        return a.project.compareTo(b.project);
                    }
                });
        return out;
    }

    /** اسم مشروع المهمة للعرض/التجميع (الفارغ = NO_PROJECT). */
    public static String projectName(Task task) {
        if (task == null || task.project == null || task.project.trim().isEmpty()) {
            return NO_PROJECT;
        }
        return task.project.trim();
    }

    // ================= النقل =================

    /**
     * أثر نقل مهمة إلى عمود حالة آخر، كنسخة معدّلة (الأصل لا يُلمس): - OVERDUE: فتح المهمة
     * واستحقاقها أمس (إن لم تكن متأخرة أصلاً؛ المتأخرة أصلاً يبقى تاريخها). - TODAY: فتحها
     * واستحقاقها اليوم. - UPCOMING: فتحها؛ إن كان استحقاقها مستقبلياً صالحاً يبقى، وإلا غداً. -
     * NO_DATE: فتحها وحذف الاستحقاق (التذكير يبقى كما هو). - DONE: إكمالها بـ completedAt = now
     * (المكتملة أصلاً تحتفظ بـ completedAt الأصلي)، والاستحقاق يبقى. الفتح من DONE يصفّر
     * completedAt. updatedAt يرتفع إلى now فقط إن تغيّر شيء فعلياً. مهمة محذوفة/ null أو هدف null
     * يعيد null.
     */
    public static Task moveToColumn(Task task, Column target, long now) {
        if (task == null || task.deleted || target == null) return null;
        Task moved = task.copy();
        String today = RecurrenceLogic.todayString(now);
        switch (target) {
            case OVERDUE:
                moved.done = false;
                moved.completedAt = 0;
                if (!isValidDate(moved.dueDate) || moved.dueDate.compareTo(today) >= 0) {
                    moved.dueDate = shiftDate(now, -1);
                }
                break;
            case TODAY:
                moved.done = false;
                moved.completedAt = 0;
                moved.dueDate = today;
                break;
            case UPCOMING:
                moved.done = false;
                moved.completedAt = 0;
                if (!isValidDate(moved.dueDate) || moved.dueDate.compareTo(today) <= 0) {
                    moved.dueDate = shiftDate(now, 1);
                }
                break;
            case NO_DATE:
                moved.done = false;
                moved.completedAt = 0;
                moved.dueDate = null;
                break;
            case DONE:
                if (!moved.done) {
                    moved.done = true;
                    moved.completedAt = now;
                }
                break;
        }
        if (!moved.sameContent(task)) moved.updatedAt = now;
        return moved;
    }

    /**
     * أثر نقل مهمة إلى مشروع آخر كنسخة معدّلة: الاسم يُقصّ، وnull/فارغ/ «بدون مشروع» تعني إخلاء
     * المشروع (""). updatedAt يرتفع فقط عند تغيير فعلي. مهمة محذوفة/null تعيد null.
     */
    public static Task moveToProject(Task task, String project, long now) {
        if (task == null || task.deleted) return null;
        Task moved = task.copy();
        String target = project == null ? "" : project.trim();
        if (NO_PROJECT.equals(target)) target = "";
        moved.project = target;
        if (!moved.sameContent(task)) moved.updatedAt = now;
        return moved;
    }

    /**
     * نقل مركّب (سحب في لوحة مشروع×حالة مثلاً): أي من الهدفين null يعني «لا تغيير في هذا البعد».
     * يعيد null للمهمة المحذوفة/null.
     */
    public static Task applyMove(Task task, Column targetColumn, String targetProject, long now) {
        if (task == null || task.deleted) return null;
        Task moved = task.copy();
        if (targetColumn != null) {
            moved = moveToColumn(moved, targetColumn, now);
        }
        if (targetProject != null) {
            moved = moveToProject(moved, targetProject, now);
        }
        return moved;
    }

    /**
     * هل سيغيّر النقلُ المهمةَ فعلياً؟ لتعطيل زر/تأكيد في الواجهة. (مقارنة محتوى بعد النقل، بلا
     * اعتبار updatedAt وحده تغييراً.)
     */
    public static boolean moveChangesTask(Task task, Column target, long now) {
        Task moved = moveToColumn(task, target, now);
        if (moved == null) return false;
        Task probe = moved.copy();
        probe.updatedAt = task.updatedAt;
        return !probe.sameContent(task);
    }

    // ================= الترتيب والأدوات =================

    /**
     * ترتيب داخل عمود حالة: sortOrder اليدوي، أولوية تنازلياً، استحقاق تصاعدياً (بلا تاريخ أخيراً)،
     * تذكير، إنشاء، عنوان.
     */
    public static final Comparator<Task> COLUMN_ORDER =
            new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    if (a.sortOrder != b.sortOrder) {
                        return a.sortOrder < b.sortOrder ? -1 : 1;
                    }
                    if (a.priority != b.priority) return b.priority - a.priority;
                    String dueA = isValidDate(a.dueDate) ? a.dueDate : "9999-12-31";
                    String dueB = isValidDate(b.dueDate) ? b.dueDate : "9999-12-31";
                    int byDue = dueA.compareTo(dueB);
                    if (byDue != 0) return byDue;
                    long remA = a.reminderAt > 0 ? a.reminderAt : Long.MAX_VALUE;
                    long remB = b.reminderAt > 0 ? b.reminderAt : Long.MAX_VALUE;
                    if (remA != remB) return remA < remB ? -1 : 1;
                    if (a.createdAt != b.createdAt) {
                        return a.createdAt < b.createdAt ? -1 : 1;
                    }
                    return safeTitle(a).compareTo(safeTitle(b));
                }
            };

    /** ترتيب داخل عمود مشروع: المفتوحة (COLUMN_ORDER) ثم المكتملة. */
    public static final Comparator<Task> PROJECT_COLUMN_ORDER =
            new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    if (a.done != b.done) return a.done ? 1 : -1;
                    if (a.done && a.completedAt != b.completedAt) {
                        return a.completedAt > b.completedAt ? -1 : 1;
                    }
                    return COLUMN_ORDER.compare(a, b);
                }
            };

    /** نسخة مرتبة من قائمة بترتيب العمود (الأصل لا يُلمس). */
    public static List<Task> sorted(List<Task> tasks) {
        List<Task> out = DuplicateLogic.uniqueByUuid(tasks);
        Collections.sort(out, COLUMN_ORDER);
        return out;
    }

    private static String shiftDate(long now, int days) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.add(Calendar.DAY_OF_MONTH, days);
        return RecurrenceLogic.formatDate(cal);
    }

    /** تاريخ yyyy-MM-dd حقيقي (يشاركه EisenhowerLogic، 0.6.26). */
    static boolean isValidDate(String date) {
        if (date == null || date.length() != 10) return false;
        Calendar cal = RecurrenceLogic.parseDate(date);
        return cal != null && date.equals(RecurrenceLogic.formatDate(cal));
    }

    /** عنوان مقصوص آمن للترتيب (يشاركه EisenhowerLogic، 0.6.26). */
    static String safeTitle(Task task) {
        return task.title == null ? "" : task.title.trim();
    }
}
