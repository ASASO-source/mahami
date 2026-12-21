import io.github.asaso.mahami.BackupManager;
import io.github.asaso.mahami.BlockLogic;
import io.github.asaso.mahami.DuplicateLogic;
import io.github.asaso.mahami.KanbanLogic;
import io.github.asaso.mahami.PinLogic;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * اختبارات JVM لسلامة البيانات: كشف مكررات محتملة ودمجها دون فقدان، منع مضاعفة عرض الكانبان بنفس
 * المعرّف، إصلاح updated_at وحل تعارضات المزامنة، قرار القفل، صحة خدمة إمكانية الوصول، وخلو
 * التصدير/النسخ من المفاتيح. التشغيل: javac مع بقية المصادر ثم java DataIntegrityTest (README).
 */
public class DataIntegrityTest {
    private static int passed = 0;
    private static final long NOW = 1797600000000L;
    private static final long DAY = 24L * 3600000L;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static Task task(
            String uuid,
            String title,
            String due,
            String category,
            String project,
            long createdAt) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = title;
        t.notes = "";
        t.priority = 1;
        t.dueDate = due;
        t.category = category;
        t.project = project;
        t.createdAt = createdAt;
        t.updatedAt = createdAt;
        return t;
    }

    public static void main(String[] args) {
        // ---------- كشف مكررات محتملة ----------
        Task study1 = task("s1", "مذاكرة رياضيات", "2026-12-20", "دراسة", "جامعة", NOW - 5 * DAY);
        Task study2 = task("s2", "مذاكرة رياضيات", "2026-12-20", "دراسة", "جامعة", NOW - DAY);
        Task otherDue = task("s3", "مذاكرة رياضيات", "2026-12-27", "دراسة", "جامعة", NOW - DAY);
        Task otherProject = task("s4", "مذاكرة رياضيات", "2026-12-20", "دراسة", "عمل", NOW - DAY);
        Task emptyScope = task("s5", "مراجعة فيزياء", "2026-12-21", "", "", NOW - 2 * DAY);
        Task filledScope = task("s6", "مراجعة فيزياء", "2026-12-21", "دراسة", "", NOW - DAY);
        Task deletedDup = task("s7", "مذاكرة رياضيات", "2026-12-20", "دراسة", "جامعة", NOW - DAY);
        deletedDup.deleted = true;
        List<Task> tasks =
                Arrays.asList(
                        study1,
                        study2,
                        otherDue,
                        otherProject,
                        emptyScope,
                        filledScope,
                        deletedDup);
        List<List<Task>> groups = DuplicateLogic.findLikelyDuplicates(tasks);
        check(groups.size() == 2, "likely duplicates: two groups only");
        check(
                groups.get(0).size() == 2 && "s1".equals(groups.get(0).get(0).uuid),
                "likely duplicates: oldest first, diff due/project excluded");
        check(
                DuplicateLogic.likelyDuplicateUuids(tasks).contains("s2")
                        && !DuplicateLogic.likelyDuplicateUuids(tasks).contains("s3")
                        && !DuplicateLogic.likelyDuplicateUuids(tasks).contains("s4")
                        && !DuplicateLogic.likelyDuplicateUuids(tasks).contains("s7"),
                "likely duplicate uuids exclude legit/deleted");
        check(DuplicateLogic.findLikelyDuplicates(null).isEmpty(), "likely duplicates null-safe");

        // نفس المعرّف مكرر في القائمة = تكرار عرض لا مجموعة مكررات
        Task sameUuidNewer = study1.copy();
        sameUuidNewer.updatedAt = NOW;
        sameUuidNewer.notes = "أحدث";
        List<Task> displayDup = Arrays.asList(study1, sameUuidNewer);
        check(
                DuplicateLogic.uniqueByUuid(displayDup).size() == 1
                        && "أحدث".equals(DuplicateLogic.uniqueByUuid(displayDup).get(0).notes),
                "uniqueByUuid keeps newest of same id");
        check(
                DuplicateLogic.findLikelyDuplicates(displayDup).isEmpty(),
                "same uuid is not a likely-duplicate group");

        // ---------- كانبان بلا مضاعفة عرض ----------
        List<Task> boardInput = new ArrayList<>(tasks);
        boardInput.add(study1.copy());
        boardInput.add(study2.copy());
        int cards = 0;
        java.util.Set<String> cardUuids = new java.util.HashSet<>();
        for (KanbanLogic.KanbanColumn col : KanbanLogic.boardByStatus(boardInput, NOW)) {
            cards += col.count();
            for (Task t : col.tasks) cardUuids.add(t.uuid);
        }
        check(
                cards == cardUuids.size() && cards == 6,
                "kanban status: unique cards despite repeated input");
        int projectCards = 0;
        for (KanbanLogic.KanbanColumn col : KanbanLogic.boardByProject(boardInput, NOW)) {
            projectCards += col.count();
        }
        check(projectCards == 6, "kanban project: unique cards");

        // ---------- دمج مجموعة دون فقدان ----------
        Task keeper = task("k1", "مذاكرة رياضيات", "2026-12-20", "دراسة", "جامعة", NOW - 5 * DAY);
        keeper.focusMinutes = 30;
        keeper.subtasks.add(new Task.Subtask("a", "فصل 1", false));
        keeper.attachmentNames = "ملخص.pdf";
        keeper.notes = "ملاحظة أولى";
        Task richer = task("k2", "مذاكرة رياضيات", "2026-12-20", "دراسة", "جامعة", NOW - DAY);
        richer.focusMinutes = 75;
        richer.priority = 2;
        richer.subtasks.add(new Task.Subtask("b", "فصل 1", true));
        richer.subtasks.add(new Task.Subtask("c", "فصل 2", false));
        richer.attachmentNames = "ملخص.pdf, تمارين.pdf";
        richer.notes = "ملاحظة ثانية";
        richer.tags = "امتحان";
        richer.reminderAt = NOW + DAY;
        DuplicateLogic.MergeResult merged =
                DuplicateLogic.mergeGroup(Arrays.asList(richer, keeper), NOW);
        check(merged != null && "k1".equals(merged.keeper.uuid), "merge keeps oldest identity");
        check(merged.keeper.focusMinutes == 75, "merge focus minutes = max, not lost/summed");
        check(
                merged.keeper.subtasks.size() == 2 && merged.keeper.subtasks.get(0).done,
                "merge subtasks union with done OR");
        check(
                merged.keeper.attachmentNames.contains("ملخص.pdf")
                        && merged.keeper.attachmentNames.contains("تمارين.pdf"),
                "merge attachment names union");
        check(
                merged.keeper.notes.contains("ملاحظة أولى")
                        && merged.keeper.notes.contains("ملاحظة ثانية"),
                "merge notes union");
        check(
                merged.keeper.priority == 2
                        && "امتحان".equals(merged.keeper.tags)
                        && merged.keeper.reminderAt == NOW + DAY,
                "merge priority/tags/reminder");
        check(
                merged.removed.size() == 1
                        && merged.removed.get(0).deleted
                        && merged.removed.get(0).reminderAt == 0
                        && merged.removed.get(0).updatedAt == NOW,
                "merge removed are soft-deleted tombstones");
        check(!keeper.deleted && keeper.focusMinutes == 30, "merge does not mutate originals");
        check(
                DuplicateLogic.mergeGroup(Arrays.asList(keeper), NOW) == null,
                "merge single task refused");

        Task doneCopy = task("d1", "مهمة", null, "", "", NOW - DAY);
        doneCopy.done = true;
        doneCopy.completedAt = NOW - 1000;
        Task openCopy = task("d2", "مهمة", null, "", "", NOW);
        DuplicateLogic.MergeResult mixed =
                DuplicateLogic.mergeGroup(Arrays.asList(doneCopy, openCopy), NOW);
        check(
                mixed != null && !mixed.keeper.done,
                "merge mixed done/open stays open (work not hidden)");

        // ---------- updated_at: إكمال الناقص فقط ----------
        check(
                SyncJson.repairUpdatedAt(NOW - DAY, NOW - 2 * DAY, NOW, NOW) == NOW - DAY,
                "repair keeps valid updated_at");
        check(
                SyncJson.repairUpdatedAt(0, NOW - 2 * DAY, NOW, NOW) == NOW - 2 * DAY,
                "repair missing from created_at");
        check(
                SyncJson.repairUpdatedAt(0, 0, NOW - DAY, NOW) == NOW - DAY,
                "repair missing from exported_at");
        check(
                SyncJson.repairUpdatedAt(0, 0, 0, NOW) == NOW,
                "repair missing falls back to now last");
        check(
                SyncJson.repairUpdatedAt(NOW + 30 * DAY, NOW, NOW, NOW) == NOW,
                "repair clamps absurd future updated_at");

        String missingUpdated =
                "{\"app\":\"mahami\",\"exported_at\":"
                        + (NOW - DAY)
                        + ",\"tasks\":[{\"id\":\"m1\","
                        + "\"title\":\"قديمة\",\"created_at\":"
                        + (NOW - 3 * DAY)
                        + "}]}";
        Task parsed = SyncJson.parseTasks(missingUpdated, NOW).get(0);
        check(parsed.updatedAt == NOW - 3 * DAY, "parse missing updated_at does not invent now");

        // ---------- تعارضات المزامنة ----------
        Task local = task("c1", "محلية", "2026-12-20", "", "", NOW - 5 * DAY);
        local.updatedAt = NOW - DAY;
        local.notes = "";
        local.focusMinutes = 10;
        Task remote = task("c1", "واردة أحدث", null, "دراسة", "جامعة", NOW - 5 * DAY);
        remote.updatedAt = NOW;
        remote.notes = "ملاحظة واردة";
        remote.focusMinutes = 40;
        remote.subtasks.add(new Task.Subtask("x", "خطوة", false));
        SyncJson.MergeResult syncMerged =
                SyncJson.mergeWithStats(Arrays.asList(local), Arrays.asList(remote));
        Task winner = syncMerged.tasks.get(0);
        check(
                syncMerged.tasks.size() == 1 && "واردة أحدث".equals(winner.title),
                "sync merge newest wins");
        check("2026-12-20".equals(winner.dueDate), "sync merge fills missing due from loser only");
        check(
                winner.focusMinutes == 40 && winner.subtasks.size() == 1,
                "sync merge keeps max focus and subtasks");
        check(
                syncMerged.stats.conflicts == 1 && syncMerged.stats.filledFields >= 1,
                "sync merge stats counted");

        Task tieLocal = task("t1", "تعادل", null, "", "", NOW - DAY);
        tieLocal.updatedAt = NOW;
        Task tieRemote = task("t1", "تعادل", null, "", "", NOW - DAY);
        tieRemote.updatedAt = NOW;
        tieRemote.deleted = true;
        Task tieWinner = SyncJson.merge(Arrays.asList(tieLocal), Arrays.asList(tieRemote)).get(0);
        check(tieWinner.deleted, "sync tie: tombstone wins");

        Task dupRow1 = task("r1", "صف", null, "", "", NOW - DAY);
        Task dupRow2 = task("r1", "صف أحدث", null, "", "", NOW - DAY);
        dupRow2.updatedAt = NOW;
        SyncJson.MergeResult collapsed =
                SyncJson.mergeWithStats(Arrays.asList(dupRow1, dupRow2), null);
        check(
                collapsed.tasks.size() == 1
                        && collapsed.stats.duplicateRows == 1
                        && "صف أحدث".equals(collapsed.tasks.get(0).title),
                "sync duplicate rows collapse with stats");
        check(SyncJson.merge(null, null).isEmpty(), "sync merge null-safe");

        // completed_at ينجو من round-trip المزامنة
        Task doneTask = task("done1", "منجزة", null, "", "", NOW - DAY);
        doneTask.done = true;
        doneTask.completedAt = NOW - 5000;
        String exported = SyncJson.exportJson(Arrays.asList(doneTask, doneTask.copy()), null, NOW);
        List<Task> roundTrip = SyncJson.parseTasks(exported, NOW);
        check(
                roundTrip.size() == 1 && roundTrip.get(0).completedAt == NOW - 5000,
                "sync export dedupes ids and keeps completed_at");

        // ---------- لا مفاتيح في تصدير/نسخ ----------
        check(!BackupManager.containsSecretKeys(exported), "sync export has no secret keys");
        Map<String, Object> settings = new HashMap<>();
        settings.put("api_key", "sk-testsecretvalue");
        settings.put("lock_pin_hash", "hashvalue");
        settings.put("sync_uri", "content://secret");
        settings.put("dark_mode", true);
        settings.put("language", "fr");
        String backup = BackupManager.buildBackupJson(Arrays.asList(doneTask), null, settings, NOW);
        check(
                !backup.contains("sk-testsecretvalue")
                        && !backup.contains("hashvalue")
                        && !backup.contains("content://secret")
                        && backup.contains("\"language\": \"fr\""),
                "backup allowlist drops secrets, keeps language");
        Task withProject = task("p1", "مشروع", null, "دراسة", "جامعة", NOW - DAY);
        withProject.attachmentNames = "a.pdf";
        String backup2 = BackupManager.buildBackupJson(Arrays.asList(withProject), null, null, NOW);
        Task restored = BackupManager.parseBackup(backup2, NOW).tasks.get(0);
        check(
                "جامعة".equals(restored.project) && "a.pdf".equals(restored.attachmentNames),
                "backup keeps project and attachment names");

        // ---------- قرار القفل ----------
        check(
                !PinLogic.shouldRequireLock(false, false, 0, 0, 0, NOW),
                "lock disabled never required");
        check(
                PinLogic.shouldRequireLock(true, false, 0, 0, 60000, NOW),
                "lock required on fresh process");
        check(
                !PinLogic.shouldRequireLock(true, true, 0, NOW - DAY, 0, NOW),
                "rotation/internal nav does not relock unlocked session");
        check(
                PinLogic.shouldRequireLock(true, true, NOW - 1000, NOW - DAY, 0, NOW),
                "lock immediate after real background");
        check(
                !PinLogic.shouldRequireLock(true, true, NOW - 1000, NOW - DAY, 60000, NOW),
                "lock waits for timeout");
        check(
                PinLogic.shouldRequireLock(true, true, NOW - 61000, NOW - DAY, 60000, NOW),
                "lock after timeout elapsed");
        check(
                !PinLogic.shouldRequireLock(true, true, NOW - 61000, NOW - 500, 0, NOW),
                "unlock grace prevents lock loop");

        // ---------- صحة خدمة إمكانية الوصول ----------
        check(
                BlockLogic.isServiceListed(
                        "com.x/com.x.Svc:io.github.asaso.mahami/.FocusAccessibilityService",
                        "io.github.asaso.mahami",
                        "io.github.asaso.mahami.FocusAccessibilityService"),
                "service listed short form");
        check(
                BlockLogic.isServiceListed(
                        "io.github.asaso.mahami/io.github.asaso.mahami.FocusAccessibilityService",
                        "io.github.asaso.mahami",
                        "io.github.asaso.mahami.FocusAccessibilityService"),
                "service listed full form");
        check(
                !BlockLogic.isServiceListed(
                        null, "io.github.asaso.mahami", "io.github.asaso.mahami.FocusAccessibilityService"),
                "service listed null-safe");
        check(
                BlockLogic.serviceHealth(true, false, true, 3)
                        == BlockLogic.SERVICE_ENABLED_NOT_RUNNING,
                "service enabled but killed detected");
        check(
                BlockLogic.serviceHealth(false, false, true, 3) == BlockLogic.SERVICE_NOT_ENABLED,
                "service not enabled detected");
        check(BlockLogic.serviceHealth(true, true, true, 3) == BlockLogic.SERVICE_OK, "service ok");
        check(
                BlockLogic.serviceHealthTextAr(BlockLogic.SERVICE_ENABLED_NOT_RUNNING)
                        .contains("توفير الطاقة"),
                "service stopped diagnostic explains cause");

        System.out.println("DataIntegrityTest: " + passed + " passed");
    }
}
