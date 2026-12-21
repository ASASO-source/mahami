import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.List;

/** اختبارات JVM لمنطق المزامنة والدمج: javac + java (انظر README). */
public class SyncJsonTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static Task task(String uuid, String title, long updatedAt) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = title;
        t.notes = "";
        t.priority = 1;
        t.createdAt = 1000;
        t.updatedAt = updatedAt;
        return t;
    }

    public static void main(String[] args) {
        // 1) تصدير ثم استيراد: عربي + علامات اقتباس + أسطر جديدة
        Task a = task("uuid-a", "مراجعة \"البريد\"\nصباحاً", 1700000000000L);
        a.notes = "ملاحظة \\ مهمة";
        a.priority = 2;
        a.dueDate = "2026-12-20";
        a.focusMinutes = 25;
        List<Task> one = new ArrayList<>();
        one.add(a);
        String json = SyncJson.exportJson(one, 1700000001000L);
        List<Task> back = SyncJson.parseTasks(json, 9999);
        check(back.size() == 1, "roundtrip count");
        check(back.get(0).title.equals(a.title), "roundtrip title/escapes");
        check(back.get(0).notes.equals(a.notes), "roundtrip notes");
        check(
                back.get(0).priority == 2 && "2026-12-20".equals(back.get(0).dueDate),
                "roundtrip priority/due");
        check(back.get(0).focusMinutes == 25, "roundtrip focus");
        check(back.get(0).updatedAt == 1700000000000L, "roundtrip updated_at");

        // 2) استخراج JSON من نص ملصوق مع شرح وأسوار كود
        String pasted = "هذه مهامك:\n```json\n" + json + "```\nبالتوفيق";
        check(SyncJson.parseTasks(pasted, 1).size() == 1, "extract from pasted text");

        // 3) الأحدث يفوز، والأقدم لا يطغى
        Task localNew = task("u1", "العنوان الجديد", 2000);
        Task remoteOld = task("u1", "العنوان القديم", 1000);
        List<Task> merged = SyncJson.merge(list(localNew), list(remoteOld));
        check("العنوان الجديد".equals(merged.get(0).title), "newer local wins");
        Task remoteNew = task("u1", "تعديل ÙØ³Ø§Ø¹Ø¯Ù", 3000);
        merged = SyncJson.merge(list(localNew), list(remoteNew));
        check("تعديل ÙØ³Ø§Ø¹Ø¯Ù".equals(merged.get(0).title), "newer remote wins");

        // 4) الحذف ينتشر ولا تعود المهمة
        Task alive = task("u2", "ستُحذف", 1000);
        Task tomb = task("u2", "ستُحذف", 2000);
        tomb.deleted = true;
        merged = SyncJson.merge(list(alive), list(tomb));
        check(merged.get(0).deleted, "tombstone propagates");
        // نسخة قديمة حية بعد الحذف لا تُحييها
        merged = SyncJson.merge(merged, list(alive));
        check(merged.get(0).deleted, "old copy does not resurrect");
        // تعادل زمني: الحذف يفوز
        Task tombTie = task("u2", "ستُحذف", 1000);
        tombTie.deleted = true;
        check(SyncJson.merge(list(alive), list(tombTie)).get(0).deleted, "tie: deleted wins");

        // 5) دقائق التركيز لا تتراجع عند فوز نسخة أحدث بلا تركيز
        Task withFocus = task("u3", "تركيز", 1000);
        withFocus.focusMinutes = 50;
        Task editedNoFocus = task("u3", "تركيز (معدّلة)", 2000);
        editedNoFocus.focusMinutes = 0;
        merged = SyncJson.merge(list(withFocus), list(editedNoFocus));
        check(merged.get(0).focusMinutes == 50, "focus minutes preserved (max)");
        check("تركيز (معدّلة)".equals(merged.get(0).title), "title from newer");

        // 6) مهمة جديدة من ÙØ³Ø§Ø¹Ø¯Ù بلا id تحصل على UUID
        String noId =
                "{\"app\":\"mahami\",\"version\":2,\"tasks\":[{\"title\":\"جديدة من ÙØ³Ø§Ø¹Ø¯Ù\","
                    + "\"priority\":2,\"due_date\":null,\"completed\":false,\"updated_at\":1700000005000}]}";
        List<Task> imported = SyncJson.parseTasks(noId, 6000);
        check(
                imported.get(0).uuid != null && imported.get(0).uuid.length() > 10,
                "missing id gets uuid");
        check(imported.get(0).createdAt == 1700000005000L, "created defaults to updated");

        // 7) أوقات ISO تُقبل
        String iso =
                "{\"tasks\":[{\"id\":\"x\",\"title\":\"t\","
                        + "\"updated_at\":\"2026-12-18T10:00:00Z\"}]}";
        check(SyncJson.parseTasks(iso, 1).get(0).updatedAt == 1797588000000L, "ISO time parsed");

        // 8) JSON تالف يُرفض برسالة ولا يمر
        check(throwsArabic("{\"tasks\": [}"), "corrupt json rejected");
        check(throwsArabic("{\"app\":\"other\",\"tasks\":[]}"), "wrong app rejected");
        check(throwsArabic("{\"tasks\":[{\"title\":\"\"}]}"), "empty title rejected");
        check(
                throwsArabic("{\"tasks\":[{\"title\":\"x\",\"due_date\":\"20-12-2026\"}]}"),
                "bad due date rejected");
        check(throwsArabic("لا يوجد JSON هنا"), "no json rejected");

        // 9) countChanges
        List<Task> before = list(task("c1", "أ", 1000));
        List<Task> after = list(task("c1", "أ", 1000), task("c2", "ب", 1000));
        check(SyncJson.countChanges(before, after) == 1, "countChanges new task");
        check(SyncJson.countChanges(before, before) == 0, "countChanges none");

        System.out.println("\nكل الاختبارات نجحت: " + passed);
    }

    private static List<Task> list(Task... tasks) {
        List<Task> l = new ArrayList<>();
        for (Task t : tasks) l.add(t);
        return l;
    }

    private static boolean throwsArabic(String text) {
        try {
            SyncJson.parseTasks(text, 1);
            return false;
        } catch (IllegalArgumentException e) {
            return e.getMessage() != null && !e.getMessage().isEmpty();
        }
    }
}
