import io.github.asaso.mahami.DuplicateLogic;
import io.github.asaso.mahami.KanbanLogic;
import io.github.asaso.mahami.SmartFilters;
import io.github.asaso.mahami.Task;
import io.github.asaso.mahami.TemplatesLogic;
import io.github.asaso.mahami.TrashLogic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * اختبارات JVM لمنطق إنتاجية 6.0 الخالص: كانبان، سلة مهملات، قوالب، فلاتر ذكية، تكرار مهمة واكتشاف
 * مكررات. الزمن الثابت: الجمعة 2026-12-18 الساعة 10:00 بالتوقيت المحلي. التشغيل: javac -encoding
 * UTF-8 -d /tmp/v6test \ app/src/io/github/asaso/mahami/Task.java
 * app/src/io/github/asaso/mahami/RecurrenceLogic.java \ app/src/io/github/asaso/mahami/V6Json.java
 * app/src/io/github/asaso/mahami/KanbanLogic.java \ app/src/io/github/asaso/mahami/TrashLogic.java
 * app/src/io/github/asaso/mahami/DuplicateLogic.java \ app/src/io/github/asaso/mahami/TemplatesLogic.java
 * app/src/io/github/asaso/mahami/SmartFilters.java \ tests/V6ProductivityTest.java ثم: java -cp
 * /tmp/v6test V6ProductivityTest
 */
public class V6ProductivityTest {
    private static int passed = 0;
    private static long NOW;
    private static final long DAY = 86400000L;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month - 1, day, hour, minute, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static Task task(
            String title, String project, String category, int priority, String due, boolean done) {
        Task t = new Task();
        t.uuid = "uuid-" + title;
        t.title = title;
        t.project = project;
        t.category = category;
        t.priority = priority;
        t.dueDate = due;
        t.done = done;
        t.createdAt = NOW - DAY;
        t.updatedAt = NOW - DAY;
        return t;
    }

    private static Task deletedTask(String title, long deletedAt) {
        Task t = task(title, "", "", 1, null, false);
        t.deleted = true;
        t.updatedAt = deletedAt;
        return t;
    }

    public static void main(String[] args) {
        NOW = at(2026, 12, 18, 10, 0);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(NOW);
        check(cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY, "anchor is Friday");

        testKanban();
        testTrash();
        testTemplates();
        testSmartFilters();
        testDuplicates();

        System.out.println("\nنجح " + passed + " اختباراً");
    }

    // ================= كانبان =================

    private static void testKanban() {
        Task overdueHigh = task("تقرير متأخر", "شغل", "شغل", 2, "2026-12-16", false);
        overdueHigh.sortOrder = 5;
        Task overdueLow = task("فاتورة قديمة", "", "", 0, "2026-12-10", false);
        overdueLow.sortOrder = 1;
        Task today = task("اجتماع اليوم", "شغل", "شغل", 1, "2026-12-18", false);
        Task upcoming = task("عرض قادم", "شغل", "شغل", 2, "2026-12-25", false);
        Task noDate = task("فكرة بلا تاريخ", "", "", 1, null, false);
        Task badDate = task("تاريخ فاسد", "", "", 1, "2026-13-40", false);
        Task doneOverdue = task("أنجزت متأخرة", "شغل", "شغل", 1, "2026-12-01", true);
        doneOverdue.completedAt = NOW - DAY;
        Task deleted = task("محذوفة", "شغل", "شغل", 2, "2026-12-18", false);
        deleted.deleted = true;
        List<Task> tasks =
                Arrays.asList(
                        overdueHigh,
                        overdueLow,
                        today,
                        upcoming,
                        noDate,
                        badDate,
                        doneOverdue,
                        deleted);

        check(
                KanbanLogic.columnOf(overdueHigh, NOW) == KanbanLogic.Column.OVERDUE,
                "kanban columnOf overdue");
        check(
                KanbanLogic.columnOf(today, NOW) == KanbanLogic.Column.TODAY,
                "kanban columnOf today");
        check(
                KanbanLogic.columnOf(upcoming, NOW) == KanbanLogic.Column.UPCOMING,
                "kanban columnOf upcoming");
        check(
                KanbanLogic.columnOf(noDate, NOW) == KanbanLogic.Column.NO_DATE
                        && KanbanLogic.columnOf(badDate, NOW) == KanbanLogic.Column.NO_DATE,
                "kanban columnOf no/invalid date");
        check(
                KanbanLogic.columnOf(doneOverdue, NOW) == KanbanLogic.Column.DONE,
                "kanban done beats overdue");
        check(
                KanbanLogic.columnOf(deleted, NOW) == null
                        && KanbanLogic.columnOf(null, NOW) == null,
                "kanban columnOf deleted/null = null");
        check(
                KanbanLogic.Column.fromKey("upcoming") == KanbanLogic.Column.UPCOMING
                        && KanbanLogic.Column.fromKey("nope") == null
                        && KanbanLogic.Column.fromKey(null) == null,
                "kanban Column.fromKey");
        check(
                "متأخر".equals(KanbanLogic.Column.OVERDUE.labelAr())
                        && "مكتمل".equals(KanbanLogic.Column.DONE.labelAr()),
                "kanban column Arabic labels");

        List<KanbanLogic.KanbanColumn> board = KanbanLogic.boardByStatus(tasks, NOW);
        check(board.size() == 5, "kanban status board always 5 columns");
        check(
                "overdue".equals(board.get(0).key)
                        && "today".equals(board.get(1).key)
                        && "upcoming".equals(board.get(2).key)
                        && "no_date".equals(board.get(3).key)
                        && "done".equals(board.get(4).key),
                "kanban column order");
        check(
                board.get(0).count() == 2
                        && board.get(1).count() == 1
                        && board.get(2).count() == 1
                        && board.get(3).count() == 2
                        && board.get(4).count() == 1,
                "kanban column counts (deleted out)");
        check(
                board.get(0).tasks.get(0) == overdueLow && board.get(0).tasks.get(1) == overdueHigh,
                "kanban sortOrder manual first inside column");
        check(
                board.get(0).highPriorityOpenCount() == 1
                        && board.get(4).doneCount() == 1
                        && board.get(4).openCount() == 0,
                "kanban column counters");
        check(
                KanbanLogic.boardByStatus(null, NOW).size() == 5
                        && KanbanLogic.boardByStatus(null, NOW).get(0).count() == 0,
                "kanban null tasks = 5 empty columns");

        // لوحة المشاريع: بدون مشروع أخيراً رغم كثرة مهامه
        List<Task> projectTasks = new ArrayList<>(tasks);
        projectTasks.add(task("حرة 2", "", "", 1, null, false));
        projectTasks.add(task("حرة 3", "  ", "", 1, null, false));
        projectTasks.add(task("مهمة بيت", "بيت", "منزل", 1, "2026-12-19", false));
        List<KanbanLogic.KanbanColumn> byProject = KanbanLogic.boardByProject(projectTasks, NOW);
        check(byProject.size() == 3, "kanban project columns = 3");
        check(
                KanbanLogic.NO_PROJECT.equals(byProject.get(byProject.size() - 1).project),
                "kanban no-project column last despite most open");
        KanbanLogic.KanbanColumn work = null;
        for (KanbanLogic.KanbanColumn column : byProject) {
            if ("شغل".equals(column.project)) work = column;
        }
        check(
                work != null && work.count() == 4 && work.openCount() == 3 && work.doneCount() == 1,
                "kanban work project counts");
        check(
                work != null && work.tasks.get(work.tasks.size() - 1).done,
                "kanban done pushed to project column bottom");
        List<KanbanLogic.KanbanColumn> openOnly =
                KanbanLogic.boardByProject(projectTasks, NOW, false);
        boolean anyDone = false;
        for (KanbanLogic.KanbanColumn column : openOnly) {
            if (column.doneCount() > 0) anyDone = true;
        }
        check(!anyDone, "kanban boardByProject includeDone=false");
        check(KanbanLogic.boardByProject(null, NOW).isEmpty(), "kanban null project board empty");

        // النقل بين أعمدة الحالة
        Task moved = KanbanLogic.moveToColumn(today, KanbanLogic.Column.DONE, NOW);
        check(
                moved.done
                        && moved.completedAt == NOW
                        && "2026-12-18".equals(moved.dueDate)
                        && moved.updatedAt == NOW,
                "kanban move today->done");
        check(!today.done && today.completedAt == 0, "kanban move does not mutate original");
        moved = KanbanLogic.moveToColumn(doneOverdue, KanbanLogic.Column.TODAY, NOW);
        check(
                !moved.done && moved.completedAt == 0 && "2026-12-18".equals(moved.dueDate),
                "kanban move done->today reopens");
        moved = KanbanLogic.moveToColumn(noDate, KanbanLogic.Column.UPCOMING, NOW);
        check("2026-12-19".equals(moved.dueDate), "kanban no-date->upcoming = tomorrow");
        moved = KanbanLogic.moveToColumn(overdueHigh, KanbanLogic.Column.UPCOMING, NOW);
        check("2026-12-19".equals(moved.dueDate), "kanban overdue->upcoming = tomorrow");
        long oldUpdated = upcoming.updatedAt;
        moved = KanbanLogic.moveToColumn(upcoming, KanbanLogic.Column.UPCOMING, NOW);
        check(
                "2026-12-25".equals(moved.dueDate) && moved.updatedAt == oldUpdated,
                "kanban upcoming->upcoming keeps future due, no updatedAt churn");
        check(
                !KanbanLogic.moveChangesTask(upcoming, KanbanLogic.Column.UPCOMING, NOW)
                        && KanbanLogic.moveChangesTask(upcoming, KanbanLogic.Column.TODAY, NOW),
                "kanban moveChangesTask");
        moved = KanbanLogic.moveToColumn(today, KanbanLogic.Column.OVERDUE, NOW);
        check(
                "2026-12-17".equals(moved.dueDate) && !moved.done,
                "kanban today->overdue = yesterday");
        moved = KanbanLogic.moveToColumn(overdueLow, KanbanLogic.Column.OVERDUE, NOW);
        check(
                "2026-12-10".equals(moved.dueDate) && moved.updatedAt == overdueLow.updatedAt,
                "kanban already overdue keeps its date");
        Task withReminder = task("بتذكير", "", "", 1, "2026-12-18", false);
        withReminder.reminderAt = NOW + 3600000L;
        moved = KanbanLogic.moveToColumn(withReminder, KanbanLogic.Column.NO_DATE, NOW);
        check(
                moved.dueDate == null && moved.reminderAt == withReminder.reminderAt,
                "kanban ->no-date clears due, keeps reminder");
        moved = KanbanLogic.moveToColumn(doneOverdue, KanbanLogic.Column.DONE, NOW);
        check(
                moved.completedAt == doneOverdue.completedAt
                        && moved.updatedAt == doneOverdue.updatedAt,
                "kanban done->done keeps original completedAt");
        check(
                KanbanLogic.moveToColumn(deleted, KanbanLogic.Column.TODAY, NOW) == null
                        && KanbanLogic.moveToColumn(null, KanbanLogic.Column.TODAY, NOW) == null
                        && KanbanLogic.moveToColumn(today, null, NOW) == null,
                "kanban move deleted/null = null");

        // النقل بين المشاريع والنقل المركب
        moved = KanbanLogic.moveToProject(today, "  مشروع جديد  ", NOW);
        check(
                "مشروع جديد".equals(moved.project)
                        && moved.updatedAt == NOW
                        && "شغل".equals(today.project),
                "kanban moveToProject trims, pure");
        moved = KanbanLogic.moveToProject(today, KanbanLogic.NO_PROJECT, NOW);
        check("".equals(moved.project), "kanban moveToProject no-project = empty");
        moved = KanbanLogic.moveToProject(today, "شغل", NOW);
        check(moved.updatedAt == today.updatedAt, "kanban moveToProject same project no churn");
        moved = KanbanLogic.applyMove(today, KanbanLogic.Column.DONE, "بيت", NOW);
        check(moved.done && "بيت".equals(moved.project), "kanban applyMove combined");
        moved = KanbanLogic.applyMove(today, null, null, NOW);
        check(moved.sameContent(today), "kanban applyMove no targets = copy");
    }

    // ================= سلة المهملات =================

    private static void testTrash() {
        Task recent = deletedTask("حذفت أمس", NOW - DAY);
        Task old31 = deletedTask("حذفت قبل 31 يوم", NOW - 31 * DAY);
        Task old40 = deletedTask("حذفت قبل 40 يوم", NOW - 40 * DAY);
        Task unknown = deletedTask("مجهولة الطابع", 0);
        Task live = task("حية", "", "", 1, null, false);
        List<Task> tasks = Arrays.asList(old40, live, recent, unknown, old31, null);

        List<Task> trash = TrashLogic.trash(tasks);
        check(
                trash.size() == 4 && TrashLogic.trashCount(tasks) == 4,
                "trash contains deleted only");
        check(
                trash.get(0) == recent
                        && trash.get(1) == old31
                        && trash.get(2) == old40
                        && trash.get(3) == unknown,
                "trash newest deleted first, unknown last");
        check(
                TrashLogic.trash(null).isEmpty() && TrashLogic.trashCount(null) == 0,
                "trash null safe");
        check(
                TrashLogic.isInTrash(recent)
                        && !TrashLogic.isInTrash(live)
                        && !TrashLogic.isInTrash(null),
                "trash isInTrash");
        check(
                TrashLogic.deletedAtOf(recent) == NOW - DAY
                        && TrashLogic.deletedAtOf(live) == 0
                        && TrashLogic.deletedAtOf(unknown) == 0,
                "trash deletedAtOf");
        check(
                TrashLogic.daysInTrash(old40, NOW) == 40
                        && TrashLogic.daysInTrash(live, NOW) == 0
                        && TrashLogic.daysInTrash(recent, NOW - 2 * DAY) == 0,
                "trash daysInTrash");

        check(
                TrashLogic.isExpired(old40, NOW) && TrashLogic.isExpired(old31, NOW),
                "trash expired beyond 30d");
        check(
                TrashLogic.isExpired(deletedTask("بالضبط 30", NOW - 30 * DAY), NOW),
                "trash exactly 30d expired");
        check(
                !TrashLogic.isExpired(deletedTask("29 يوم", NOW - 29 * DAY), NOW)
                        && !TrashLogic.isExpired(recent, NOW)
                        && !TrashLogic.isExpired(unknown, NOW)
                        && !TrashLogic.isExpired(live, NOW),
                "trash not expired: recent/unknown-age/live");
        check(TrashLogic.isExpired(recent, NOW, 0), "trash retention 0 expires immediately");
        List<Task> expired = TrashLogic.expired(tasks, NOW);
        check(
                expired.size() == 2 && expired.get(0) == old40 && expired.get(1) == old31,
                "trash expired oldest first");

        Task soon = deletedTask("تنتهي قريباً", NOW - 25 * DAY);
        List<Task> soonList =
                TrashLogic.expiringSoon(Arrays.asList(recent, soon, old40), NOW, 30, 7);
        check(soonList.size() == 1 && soonList.get(0) == soon, "trash expiringSoon within 7d only");

        // استعادة وحذف ناعم نقيان
        Task doneDeleted = deletedTask("مكتملة محذوفة", NOW - DAY);
        doneDeleted.done = true;
        doneDeleted.completedAt = NOW - 2 * DAY;
        doneDeleted.dueDate = "2026-12-10";
        Task restored = TrashLogic.restore(doneDeleted, NOW);
        check(
                !restored.deleted
                        && restored.updatedAt == NOW
                        && restored.done
                        && restored.completedAt == NOW - 2 * DAY
                        && "2026-12-10".equals(restored.dueDate),
                "trash restore preserves done/due");
        check(doneDeleted.deleted, "trash restore does not mutate original");
        restored = TrashLogic.restore(live, NOW);
        check(
                restored.updatedAt == live.updatedAt && !restored.deleted,
                "trash restore live = unchanged copy");
        check(
                TrashLogic.restore(null, NOW) == null && TrashLogic.softDelete(null, NOW) == null,
                "trash null restore/delete");
        Task soft = TrashLogic.softDelete(live, NOW);
        check(soft.deleted && soft.updatedAt == NOW && !live.deleted, "trash softDelete pure");
        soft = TrashLogic.softDelete(recent, NOW);
        check(soft.updatedAt == NOW - DAY, "trash softDelete already deleted keeps deletion stamp");
        check(TrashLogic.restoreAll(tasks, NOW).size() == 4, "trash restoreAll");

        TrashLogic.TrashSummary summary = TrashLogic.summarize(tasks, NOW);
        check(
                summary.count == 4
                        && summary.expiredCount == 2
                        && summary.unknownAgeCount == 1
                        && summary.oldestDeletedAt == NOW - 40 * DAY
                        && summary.newestDeletedAt == NOW - DAY,
                "trash summary");
    }

    // ================= القوالب =================

    private static void testTemplates() {
        List<TemplatesLogic.Template> builtIns = TemplatesLogic.builtInTemplates();
        check(builtIns.size() == 4, "templates 4 built-ins");
        Set<String> ids = new HashSet<>();
        boolean allValid = true;
        for (TemplatesLogic.Template template : builtIns) {
            ids.add(template.id);
            if (!template.builtIn
                    || template.tasks.size() < 5
                    || !TemplatesLogic.validate(template).isEmpty()) {
                allValid = false;
            }
        }
        check(ids.size() == 4 && allValid, "templates built-ins valid, unique ids");
        builtIns.get(0).tasks.clear();
        check(
                TemplatesLogic.builtInTemplates().get(0).tasks.size() >= 5,
                "templates built-ins fresh copies each call");

        TemplatesLogic.Template study = TemplatesLogic.builtInTemplates().get(0);
        List<Task> created = TemplatesLogic.instantiate(study, "2026-12-20", NOW);
        check(created.size() == study.tasks.size(), "templates instantiate count");
        check("2026-12-20".equals(created.get(0).dueDate), "templates offset 0 = start date");
        check(
                "2027-01-02".equals(created.get(created.size() - 1).dueDate),
                "templates offset 13 crosses year");
        check(
                "دراسة".equals(created.get(0).project) && "دراسة".equals(created.get(0).category),
                "templates project/category applied");
        Set<String> uuids = new HashSet<>();
        boolean orderOk = true;
        for (int i = 0; i < created.size(); i++) {
            uuids.add(created.get(i).uuid);
            if (created.get(i).sortOrder != i
                    || created.get(i).done
                    || created.get(i).deleted
                    || created.get(i).createdAt != NOW) orderOk = false;
        }
        check(uuids.size() == created.size() && orderOk, "templates instantiate uuids/order/flags");
        check(
                created.get(0).subtasks.size() == 2
                        && created.get(0).subtasks.get(0).id != null
                        && !created.get(0).subtasks.get(0).done,
                "templates subtasks copied with ids");

        TemplatesLogic.Template travel = TemplatesLogic.builtInTemplates().get(2);
        created = TemplatesLogic.instantiate(travel, "2026-12-25", NOW);
        check(
                "2026-12-04".equals(created.get(0).dueDate)
                        && "2026-12-25".equals(created.get(created.size() - 1).dueDate),
                "templates negative offsets before start");

        created = TemplatesLogic.instantiate(study, "2026-12-20", NOW, "");
        check("".equals(created.get(0).project), "templates project override empty = no project");
        created = TemplatesLogic.instantiate(study, "2026-12-20", NOW, "امتحان الرياضيات");
        check("امتحان الرياضيات".equals(created.get(0).project), "templates project override used");

        TemplatesLogic.Template noProject =
                new TemplatesLogic.Template("x", "قالب بلا مشروع", "", "", "");
        noProject.add(new TemplatesLogic.TemplateTask("مهمة", 1, null));
        created = TemplatesLogic.instantiate(noProject, "bad-date", NOW);
        check(
                created.size() == 1
                        && created.get(0).dueDate == null
                        && "قالب بلا مشروع".equals(created.get(0).project),
                "templates null offset no due; project falls back to name");
        created = TemplatesLogic.instantiate(noProject, "2026-02-30", NOW);
        check(created.size() == 1, "templates invalid start date tolerated");
        TemplatesLogic.Template withBadStart =
                new TemplatesLogic.Template("y", "قالب", "", "مشروع", "");
        withBadStart.add(new TemplatesLogic.TemplateTask("أولى", 1, 0));
        created = TemplatesLogic.instantiate(withBadStart, "garbage", NOW);
        check(
                "2026-12-18".equals(created.get(0).dueDate),
                "templates invalid start falls back to today");
        check(
                TemplatesLogic.instantiate(null, "2026-12-20", NOW).isEmpty(),
                "templates instantiate null empty");

        TemplatesLogic.Template home = TemplatesLogic.builtInTemplates().get(3);
        created = TemplatesLogic.instantiate(home, "2026-12-20", NOW);
        check(
                "weekly".equals(created.get(created.size() - 1).recurrence),
                "templates recurrence preserved");

        // بناء قالب من مهام موجودة ثم إعادة إنشائه
        Task a = task("خطوة أ", "مشروعي", "شغل", 2, "2026-12-21", false);
        a.subtasks.add(new Task.Subtask("s1", "فرعية", true));
        Task b = task("خطوة ب", "مشروعي", "شغل", 1, null, true);
        Task gone = deletedTask("محذوفة", NOW);
        TemplatesLogic.Template fromTasks =
                TemplatesLogic.templateFromTasks(
                        "قالبي", Arrays.asList(a, b, gone), "2026-12-18", NOW);
        check(
                fromTasks.tasks.size() == 2
                        && !fromTasks.builtIn
                        && "مشروعي".equals(fromTasks.project),
                "templates fromTasks skips deleted");
        check(
                fromTasks.tasks.get(0).dueOffsetDays == 3
                        && fromTasks.tasks.get(1).dueOffsetDays == null
                        && fromTasks.tasks.get(0).subtasks.size() == 1,
                "templates fromTasks offsets/subtasks");
        created = TemplatesLogic.instantiate(fromTasks, "2027-01-01", NOW);
        check(
                "2027-01-04".equals(created.get(0).dueDate)
                        && created.get(1).dueDate == null
                        && !created.get(1).done,
                "templates fromTasks roundtrip instantiate");

        // تحقق
        check(!TemplatesLogic.validate(null).isEmpty(), "templates validate null");
        TemplatesLogic.Template bad = new TemplatesLogic.Template("z", "", "", "", "");
        check(TemplatesLogic.validate(bad).size() >= 2, "templates validate empty name/tasks");
        bad.name = "سيئ";
        TemplatesLogic.TemplateTask badTask = new TemplatesLogic.TemplateTask("مهمة", 9, 99999);
        bad.add(badTask);
        check(TemplatesLogic.validate(bad).size() == 2, "templates validate priority/offset");

        // JSON ذهاباً وإياباً
        TemplatesLogic.Template user =
                new TemplatesLogic.Template(
                        "user-1", "قالب \"خاص\"\nجديد", "وصف", "مشروعي", "شخصي");
        TemplatesLogic.TemplateTask userTask =
                new TemplatesLogic.TemplateTask("مهمة أولى", 2, -3, "خطوة ١", "خطوة ٢");
        userTask.notes = "ملاحظة \"مقتبسة\"";
        userTask.tags = "#عاجل";
        user.add(userTask);
        user.add(new TemplatesLogic.TemplateTask("بلا تاريخ", 0, null));
        String json = TemplatesLogic.toJson(Arrays.asList(user));
        TemplatesLogic.ParseResult parsed = TemplatesLogic.fromJson(json);
        check(
                parsed.ok() && parsed.templates.size() == 1,
                "templates JSON roundtrip ok: " + parsed.errors);
        TemplatesLogic.Template back = parsed.templates.get(0);
        check(
                "قالب \"خاص\"\nجديد".equals(back.name)
                        && !back.builtIn
                        && back.tasks.size() == 2
                        && back.tasks.get(0).dueOffsetDays == -3
                        && back.tasks.get(0).priority == 2
                        && back.tasks.get(0).subtasks.size() == 2
                        && "ملاحظة \"مقتبسة\"".equals(back.tasks.get(0).notes)
                        && back.tasks.get(1).dueOffsetDays == null,
                "templates JSON fields preserved");

        check(
                TemplatesLogic.fromJson("").ok()
                        && TemplatesLogic.fromJson(null).templates.isEmpty(),
                "templates JSON empty = ok empty");
        parsed = TemplatesLogic.fromJson("{not json");
        check(!parsed.ok() && parsed.templates.isEmpty(), "templates JSON garbage rejected");
        parsed =
                TemplatesLogic.fromJson("[{\"name\":\"مصفوفة\",\"tasks\":[{\"title\":\"مهمة\"}]}]");
        check(
                parsed.ok()
                        && parsed.templates.size() == 1
                        && parsed.templates.get(0).tasks.get(0).priority == 1,
                "templates JSON bare array root");
        parsed =
                TemplatesLogic.fromJson(
                        "{\"templates\":["
                                + "{\"name\":\"\",\"tasks\":[{\"title\":\"x\"}]},"
                                + "{\"name\":\"صالح\",\"tasks\":[{\"title\":\"\"},"
                                + "{\"title\":\"مهمة\",\"priority\":9,\"due_offset_days\":99999}]}"
                                + "]}");
        check(
                parsed.templates.size() == 1 && parsed.errors.size() == 2,
                "templates JSON skips invalid, keeps valid");
        check(
                parsed.templates.get(0).tasks.get(0).priority == 2
                        && parsed.templates.get(0).tasks.get(0).dueOffsetDays
                                == TemplatesLogic.MAX_OFFSET_DAYS,
                "templates JSON clamps priority/offset");
        check(
                TemplatesLogic.parseTemplates(
                                TemplatesLogic.toJson((List<TemplatesLogic.Template>) null))
                        .isEmpty(),
                "templates toJson null safe");
    }

    // ================= الفلاتر الذكية =================

    private static void testSmartFilters() {
        Task overdueHigh = task("تقرير متأخر", "شغل", "شغل", 2, "2026-12-16", false);
        overdueHigh.tags = "#عاجل #شغل";
        Task todayMeeting = task("إجتماع الفريق", "شغل", "شغل", 1, "2026-12-18", false);
        todayMeeting.notes = "مناقشة الميزانية";
        Task tomorrow = task("موعد طبيب", "", "صحة", 1, "2026-12-19", false);
        Task weekEdge = task("حد الأسبوع", "", "", 0, "2026-12-24", false);
        Task afterWeek = task("بعد الأسبوع", "", "", 0, "2026-12-25", false);
        Task noDate = task("فكرة", "", "", 2, null, false);
        Task doneTask = task("أنجزت", "شغل", "شغل", 2, "2026-12-18", true);
        Task deleted = task("محذوفة متأخرة", "شغل", "شغل", 2, "2026-12-01", false);
        deleted.deleted = true;
        List<Task> tasks =
                Arrays.asList(
                        overdueHigh,
                        todayMeeting,
                        tomorrow,
                        weekEdge,
                        afterWeek,
                        noDate,
                        doneTask,
                        deleted);

        List<SmartFilters.SmartFilter> builtIns = SmartFilters.builtInFilters();
        check(builtIns.size() == 6, "filters 6 built-ins");
        check(
                SmartFilters.count(builtIns.get(0), tasks, NOW) == 1,
                "filters builtin overdue open = 1 (deleted out)");
        check(
                SmartFilters.count(builtIns.get(1), tasks, NOW) == 1,
                "filters builtin today open = 1 (done out)");
        check(
                SmartFilters.count(builtIns.get(2), tasks, NOW) == 3,
                "filters builtin this week = today+tomorrow+edge");
        check(
                SmartFilters.count(builtIns.get(3), tasks, NOW) == 2,
                "filters builtin high open = 2");
        check(
                SmartFilters.count(builtIns.get(4), tasks, NOW) == 1,
                "filters builtin no-date open = 1");
        check(SmartFilters.count(builtIns.get(5), tasks, NOW) == 1, "filters builtin done = 1");

        SmartFilters.SmartFilter filter = new SmartFilters.SmartFilter("f", "بحث");
        check(
                filter.isEmpty() && SmartFilters.count(filter, tasks, NOW) == 7,
                "filters empty matches all live");
        check(SmartFilters.count(null, tasks, NOW) == 7, "filters null filter matches all live");
        filter.query = "اجتماع";
        check(
                SmartFilters.matches(filter, todayMeeting, NOW)
                        && !SmartFilters.matches(filter, overdueHigh, NOW),
                "filters query Arabic tolerant (hamza)");
        filter.query = "ميزانيه";
        check(
                SmartFilters.matches(filter, todayMeeting, NOW),
                "filters query searches notes, ة/ه tolerant");
        filter = new SmartFilters.SmartFilter("f", "مشروع");
        filter.project = "شغل";
        check(SmartFilters.count(filter, tasks, NOW) == 3, "filters project match");
        filter.project = SmartFilters.NO_PROJECT;
        check(SmartFilters.count(filter, tasks, NOW) == 4, "filters no-project sentinel");
        filter = new SmartFilters.SmartFilter("f", "تصنيف");
        filter.category = SmartFilters.NO_CATEGORY;
        check(SmartFilters.count(filter, tasks, NOW) == 3, "filters no-category sentinel");
        filter = new SmartFilters.SmartFilter("f", "وسم");
        filter.tag = "عاجل";
        check(SmartFilters.matches(filter, overdueHigh, NOW), "filters tag no hash");
        filter.tag = "#عاجل";
        check(SmartFilters.matches(filter, overdueHigh, NOW), "filters tag with hash");
        filter.tag = "عاج";
        check(!SmartFilters.matches(filter, overdueHigh, NOW), "filters tag whole-word only");
        check(SmartFilters.parseTags(overdueHigh).size() == 2, "filters parseTags");
        filter = new SmartFilters.SmartFilter("f", "أولوية");
        filter.minPriority = 1;
        filter.status = SmartFilters.StatusFilter.OPEN;
        check(SmartFilters.count(filter, tasks, NOW) == 4, "filters minPriority+open AND");
        filter = new SmartFilters.SmartFilter("f", "استحقاق");
        filter.due = SmartFilters.DueFilter.TOMORROW;
        check(SmartFilters.count(filter, tasks, NOW) == 1, "filters due tomorrow");
        filter.due = SmartFilters.DueFilter.THIS_WEEK;
        check(
                !SmartFilters.matches(filter, overdueHigh, NOW)
                        && SmartFilters.matches(filter, weekEdge, NOW)
                        && !SmartFilters.matches(filter, afterWeek, NOW),
                "filters this-week boundaries +6 in, +7/overdue out");
        filter.due = SmartFilters.DueFilter.HAS_DATE;
        check(SmartFilters.count(filter, tasks, NOW) == 6, "filters has-date");

        // ترتيب النتائج: أولوية ثم استحقاق
        List<Task> applied =
                SmartFilters.apply(new SmartFilters.SmartFilter("f", "الكل"), tasks, NOW);
        check(
                applied.size() == 7
                        && applied.get(0).priority == 2
                        && "تقرير متأخر".equals(applied.get(0).title),
                "filters apply sorted priority/due");
        check(SmartFilters.apply(null, null, NOW).isEmpty(), "filters apply null safe");
        check(
                !SmartFilters.matches(null, deleted, NOW) && !SmartFilters.matches(null, null, NOW),
                "filters deleted/null never match");

        filter = new SmartFilters.SmartFilter("f", "مركب");
        filter.project = "شغل";
        filter.minPriority = 2;
        filter.due = SmartFilters.DueFilter.OVERDUE;
        filter.status = SmartFilters.StatusFilter.OPEN;
        check(
                filter.describeAr().contains("مشروع شغل") && filter.describeAr().contains("متأخرة"),
                "filters describeAr");
        check(
                "كل المهام".equals(new SmartFilters.SmartFilter("f", "x").describeAr()),
                "filters describeAr empty");
        check(
                SmartFilters.validate(filter).isEmpty()
                        && !SmartFilters.validate(new SmartFilters.SmartFilter()).isEmpty()
                        && !SmartFilters.validate(null).isEmpty(),
                "filters validate");

        // JSON
        SmartFilters.SmartFilter user = new SmartFilters.SmartFilter("user-f", "شغل عاجل");
        user.query = "تقرير";
        user.project = "شغل";
        user.category = "شغل";
        user.tag = "#عاجل";
        user.minPriority = 2;
        user.due = SmartFilters.DueFilter.THIS_WEEK;
        user.status = SmartFilters.StatusFilter.OPEN;
        String json = SmartFilters.toJson(Arrays.asList(user));
        SmartFilters.ParseResult parsed = SmartFilters.fromJson(json);
        check(parsed.ok() && parsed.filters.size() == 1, "filters JSON roundtrip ok");
        SmartFilters.SmartFilter back = parsed.filters.get(0);
        check(
                "شغل عاجل".equals(back.name)
                        && "تقرير".equals(back.query)
                        && "شغل".equals(back.project)
                        && "#عاجل".equals(back.tag)
                        && back.minPriority == 2
                        && back.due == SmartFilters.DueFilter.THIS_WEEK
                        && back.status == SmartFilters.StatusFilter.OPEN
                        && !back.builtIn,
                "filters JSON fields preserved");
        check(
                SmartFilters.fromJson("").ok() && SmartFilters.fromJson(null).filters.isEmpty(),
                "filters JSON empty ok");
        parsed =
                SmartFilters.fromJson(
                        "[{\"name\":\"x\",\"due\":\"bogus\",\"status\":\"bogus\",\"min_priority\":9},{\"query\":\"بلا"
                            + " اسم\"}]");
        check(
                parsed.filters.size() == 1
                        && parsed.errors.size() == 1
                        && parsed.filters.get(0).due == SmartFilters.DueFilter.ANY
                        && parsed.filters.get(0).status == SmartFilters.StatusFilter.ANY
                        && parsed.filters.get(0).minPriority == 2,
                "filters JSON tolerant keys/clamp/skip nameless");
        parsed = SmartFilters.fromJson("{broken");
        check(!parsed.ok() && parsed.filters.isEmpty(), "filters JSON garbage rejected");
    }

    // ================= التكرار والمكررات =================

    private static void testDuplicates() {
        Task original = task("مراجعة التقرير", "شغل", "شغل", 2, "2026-12-20", true);
        original.id = 42;
        original.completedAt = NOW - DAY;
        original.focusMinutes = 50;
        original.subtasks.add(new Task.Subtask("sub-1", "خطوة", true));

        Task copy = DuplicateLogic.duplicate(original, NOW);
        check(
                copy.id == 0
                        && !copy.uuid.equals(original.uuid)
                        && !copy.done
                        && !copy.deleted
                        && copy.completedAt == 0
                        && copy.focusMinutes == 0
                        && copy.createdAt == NOW
                        && copy.updatedAt == NOW,
                "duplicate fresh identity/flags");
        check(
                "مراجعة التقرير (نسخة)".equals(copy.title)
                        && "2026-12-20".equals(copy.dueDate)
                        && "شغل".equals(copy.project),
                "duplicate suffix + fields kept");
        check(
                copy.subtasks.size() == 1
                        && !"sub-1".equals(copy.subtasks.get(0).id)
                        && !copy.subtasks.get(0).done,
                "duplicate subtasks fresh");
        check(original.done && original.focusMinutes == 50, "duplicate does not mutate original");
        Task copyOfCopy = DuplicateLogic.duplicate(copy, NOW);
        check("مراجعة التقرير (نسخة)".equals(copyOfCopy.title), "duplicate suffix does not stack");
        check(DuplicateLogic.duplicate(null, NOW) == null, "duplicate null");

        check(
                "اجتماع الفريق".equals(DuplicateLogic.normalizeTitle("إجتماعُ الفريقِ!")),
                "normalize hamza/diacritics/punctuation");
        check("مدرسه".equals(DuplicateLogic.normalizeTitle("مدرسة")), "normalize ة->ه");
        check(
                "شراء حليب".equals(DuplicateLogic.normalizeTitle("شراء حليب (نسخة)")),
                "normalize strips copy suffix");
        check(
                "".equals(DuplicateLogic.normalizeTitle(null))
                        && "".equals(DuplicateLogic.normalizeTitle("  !!!  ")),
                "normalize empty");

        Task m1 = task("اجتماع الفريق", "", "", 1, null, false);
        m1.createdAt = NOW - 3 * DAY;
        Task m2 = task("إجتماع الفريق", "", "", 1, null, false);
        m2.uuid = "uuid-m2"; // مكرر حقيقي بمعرّف مختلف لا تكرار عرض
        m2.createdAt = NOW - 2 * DAY;
        Task m3 = task("اجتماع الفريق (نسخة)", "", "", 1, null, false);
        m3.createdAt = NOW - DAY;
        Task milk1 = task("شراء حليب", "", "", 1, null, false);
        Task milk2 = task("شراء حليب", "", "", 1, null, false);
        milk2.uuid = "uuid-milk2";
        Task unique = task("مهمة فريدة", "", "", 1, null, false);
        Task deletedDup = deletedTask("شراء حليب", NOW);
        Task emptyTitle = task("", "", "", 1, null, false);
        List<Task> tasks = Arrays.asList(m3, milk1, unique, m1, deletedDup, milk2, m2, emptyTitle);

        List<List<Task>> groups = DuplicateLogic.findDuplicates(tasks);
        check(groups.size() == 2, "duplicates two groups");
        check(
                groups.get(0).size() == 3 && groups.get(0).get(0) == m1,
                "duplicates biggest group first, oldest first inside");
        check(groups.get(1).size() == 2, "duplicates deleted excluded from group");
        check(
                DuplicateLogic.hasDuplicates(tasks)
                        && !DuplicateLogic.hasDuplicates(Arrays.asList(unique))
                        && DuplicateLogic.findDuplicates(null).isEmpty(),
                "duplicates hasDuplicates/null");
        check(DuplicateLogic.duplicatesOf(m1, tasks).size() == 2, "duplicatesOf excludes self");
        check(DuplicateLogic.duplicatesOf(unique, tasks).isEmpty(), "duplicatesOf unique empty");

        check(
                DuplicateLogic.similarity("اجتماع الفريق", "إجتماع الفريق") == 1.0,
                "similarity normalized identical = 1");
        double near = DuplicateLogic.similarity("شراء حليب", "شراء الحليب");
        check(near >= 0.8 && near < 1.0, "similarity near titles >= 0.8: " + near);
        check(
                DuplicateLogic.similarity("شراء حليب", "اجتماع الفريق الأسبوعي") < 0.5,
                "similarity unrelated low");
        check(
                DuplicateLogic.similarity("", "") == 0 && DuplicateLogic.similarity(null, "x") == 0,
                "similarity empty = 0");
        check(
                DuplicateLogic.isSimilar("شراء حليب", "شراء الحليب", 0.8)
                        && !DuplicateLogic.isSimilar("شراء حليب", "اجتماع الفريق", 0.8),
                "isSimilar threshold");

        List<DuplicateLogic.SimilarPair> pairs =
                DuplicateLogic.findSimilar(
                        Arrays.asList(
                                milk1,
                                task("شراء الحليب", "", "", 1, null, false),
                                unique,
                                emptyTitle));
        check(pairs.size() == 1 && pairs.get(0).score >= 0.8, "findSimilar finds near pair only");
        check(DuplicateLogic.findSimilar(null).isEmpty(), "findSimilar null");
        check("80%".equals(DuplicateLogic.similarityLabelAr(0.8)), "similarity label");
    }
}
