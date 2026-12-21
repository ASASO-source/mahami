import io.github.asaso.mahami.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** اختبارات طبقة 4.0 الأساسية: حقول جديدة، محادثة، تكرار، PIN. */
public class V4CoreTest {
    static int passed = 0;

    static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
    }

    static Task base(String uuid, long updated) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = "مهمة";
        t.notes = "";
        t.priority = 1;
        t.createdAt = updated;
        t.updatedAt = updated;
        return t;
    }

    public static void main(String[] args) {
        long now = 1797600000000L;

        // حقول 4.0 ذهاباً وإياباً
        Task t = base("u1", now);
        t.dueDate = "2026-12-20";
        t.reminderAt = now + 3600000L;
        t.recurrence = "every_n";
        t.recurrenceInterval = 3;
        t.category = "شغل";
        t.tags = "عاجل,عميل";
        t.sortOrder = 7;
        t.subtasks.add(new Task.Subtask("s1", "خطوة أولى", true));
        t.subtasks.add(new Task.Subtask("s2", "خطوة ثانية", false));
        String json = SyncJson.exportJson(Arrays.asList(t), null, now);
        check(json.contains("\"version\": 3"), "version 3");
        List<Task> parsed = SyncJson.parseTasks(json, now);
        check(parsed.size() == 1 && parsed.get(0).sameContent(t), "v4 fields roundtrip");

        // توافق خلفي: ملف 3.0 بلا حقول جديدة
        String v3 =
                "{\"app\":\"mahami\",\"version\":2,\"exported_at\":"
                        + now
                        + ",\"tasks\":[{\"id\":\"u2\",\"title\":\"قديمة\",\"priority\":2,"
                        + "\"due_date\":null,\"completed\":false,\"deleted\":false,"
                        + "\"focus_minutes\":5,\"created_at\":"
                        + now
                        + ",\"updated_at\":"
                        + now
                        + "}]}";
        List<Task> old = SyncJson.parseTasks(v3, now);
        check(
                old.size() == 1
                        && old.get(0).reminderAt == 0
                        && "none".equals(old.get(0).recurrence)
                        && old.get(0).subtasks.isEmpty(),
                "v3 backward compat");

        // وسوم كقائمة وتكرار غير صالح يُنظَّف
        String weird =
                "{\"app\":\"mahami\",\"tasks\":[{\"id\":\"u3\",\"title\":\"س\","
                        + "\"recurrence\":\"hourly\",\"tags\":[\"أ\",\"ب\"],\"updated_at\":"
                        + now
                        + "}]}";
        Task w = SyncJson.parseTasks(weird, now).get(0);
        check("none".equals(w.recurrence) && "أ,ب".equals(w.tags), "sanitize fields");

        // محادثة: تصدير/تحليل/اتحاد/سقف
        ChatMessage m1 = new ChatMessage("c1", "claude", "user", "مرحبا", now);
        ChatMessage m2 = new ChatMessage("c2", "claude", "assistant", "أهلاً", now + 1000);
        String withChat = SyncJson.exportJson(Arrays.asList(t), Arrays.asList(m1, m2), now);
        SyncJson.SyncData data = SyncJson.parseSync(withChat, now);
        check(
                data.chat.size() == 2
                        && "assistant".equals(data.chat.get(1).role)
                        && "أهلاً".equals(data.chat.get(1).text),
                "chat roundtrip muse role");
        ChatMessage m3 = new ChatMessage("c3", "claude", "user", "جديد", now + 2000);
        List<ChatMessage> merged = SyncJson.mergeChat(Arrays.asList(m1, m2), Arrays.asList(m2, m3));
        check(merged.size() == 3 && "c3".equals(merged.get(2).uuid), "chat union");
        List<ChatMessage> many = new ArrayList<>();
        for (int i = 0; i < 150; i++)
            many.add(new ChatMessage("x" + i, "claude", "user", "t" + i, now + i));
        check(
                SyncJson.capChat(many).size() == 100
                        && "x50".equals(SyncJson.capChat(many).get(0).uuid),
                "chat cap 100");

        // دمج مهام بحقول جديدة: الأحدث يفوز، focus لا يتراجع
        Task local = base("u9", now);
        local.focusMinutes = 50;
        local.category = "شغل";
        Task remote = base("u9", now + 5000);
        remote.focusMinutes = 10;
        remote.category = "دراسة";
        remote.reminderAt = now + 9999;
        Task winner = SyncJson.merge(Arrays.asList(local), Arrays.asList(remote)).get(0);
        check(
                "دراسة".equals(winner.category)
                        && winner.focusMinutes == 50
                        && winner.reminderAt == now + 9999,
                "merge v4 fields");

        // تكرار: تقدم التواريخ
        check("2026-12-21".equals(RecurrenceLogic.advanceDate("2026-12-20", "daily", 1)), "daily");
        check(
                "2026-12-27".equals(RecurrenceLogic.advanceDate("2026-12-20", "weekly", 1)),
                "weekly");
        check(
                "2027-01-31".equals(RecurrenceLogic.advanceDate("2026-12-31", "monthly", 1)),
                "monthly clamp");
        check(
                "2026-12-23".equals(RecurrenceLogic.advanceDate("2026-12-20", "every_n", 3)),
                "every_n");

        // نسخة تالية: معرّف حتمي، خطوات تُصفَّر، تذكير يُزاح، تاريخ مستقبلي
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 18, 12, 0, 0);
        long fixedNow = cal.getTimeInMillis();
        Task rec = base("rec1", fixedNow);
        rec.dueDate = "2026-12-18";
        rec.reminderAt = fixedNow + 3600000L;
        rec.recurrence = "daily";
        rec.focusMinutes = 25;
        rec.subtasks.add(new Task.Subtask("s1", "خطوة", true));
        Task next = RecurrenceLogic.nextOccurrence(rec, fixedNow);
        check(
                next != null
                        && "2026-12-19".equals(next.dueDate)
                        && next.focusMinutes == 0
                        && !next.done
                        && !next.subtasks.get(0).done
                        && next.reminderAt == rec.reminderAt + 86400000L,
                "next occurrence");
        Task next2 = RecurrenceLogic.nextOccurrence(rec, fixedNow);
        check(
                next.uuid.equals(next2.uuid) && !next.uuid.equals(rec.uuid),
                "deterministic next uuid");
        // متأخرة جداً: تتقدم حتى اليوم أو بعده
        Task overdue = base("rec2", fixedNow);
        overdue.dueDate = "2026-12-01";
        overdue.recurrence = "weekly";
        Task on = RecurrenceLogic.nextOccurrence(overdue, fixedNow);
        check(on.dueDate.compareTo("2026-12-18") >= 0, "overdue advances to future");
        check(
                RecurrenceLogic.nextOccurrence(base("x", fixedNow), fixedNow) == null,
                "non-recurring null");

        // PIN
        PinLogic.PinRecord pin = PinLogic.create("1234");
        check(PinLogic.verify("1234", pin.saltB64, pin.hashB64), "pin verify ok");
        check(!PinLogic.verify("9999", pin.saltB64, pin.hashB64), "pin verify reject");
        check(
                !pin.hashB64.contains("1234")
                        && PinLogic.isValidPin("123456")
                        && !PinLogic.isValidPin("12")
                        && !PinLogic.isValidPin("abcd"),
                "pin rules");
        PinLogic.PinRecord pin2 = PinLogic.create("1234");
        check(!pin.saltB64.equals(pin2.saltB64), "pin salt random");

        // لا أسرار في تصدير المزامنة
        check(!json.contains("api") && !json.toLowerCase().contains("pin"), "no secrets in sync");

        // خطوات فرعية ترميز DB
        String subJson = SyncJson.subtasksToJson(t.subtasks);
        check(
                SyncJson.subtasksFromJson(subJson).size() == 2
                        && SyncJson.subtasksFromJson("").isEmpty()
                        && SyncJson.subtasksFromJson("تالف").isEmpty(),
                "subtasks codec");

        System.out.println("V4CoreTest: " + passed + " passed");
    }
}
