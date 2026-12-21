import io.github.asaso.mahami.ChatMessage;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.SyncLogic;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * اختبارات JVM لهوية المزامنة 6.2-beta: بصمة قصيرة وتقرير بلا أسرار، قرار تباعد (أقل بكثير/أقدم
 * بكثير/طبيعي)، وping ينجو من round-trip والدمج وإعادة الكتابة دون كسر المهام أو chat. التشغيل:
 * javac مع بقية المصادر ثم java V62SyncIdentityTest (انظر README).
 */
public class V62SyncIdentityTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static Task task(
            String uuid, String title, boolean done, boolean deleted, long updatedAt) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = title;
        t.notes = "";
        t.priority = 1;
        t.done = done;
        t.deleted = deleted;
        t.createdAt = 1000;
        t.updatedAt = updatedAt;
        return t;
    }

    public static void main(String[] args) {
        long now = 1700000000000L;
        long day = 24L * 3600000L;

        // ---------- بصمة قصيرة ----------
        String jsonA = "{\"app\":\"mahami\",\"exported_at\":" + now + ",\"tasks\":[]}";
        String jsonB = "{\"app\":\"mahami\",\"exported_at\":" + (now + 1) + ",\"tasks\":[]}";
        String shortA = SyncLogic.shortFingerprint(jsonA);
        check(
                shortA.length() == 14 && shortA.charAt(4) == '-' && shortA.charAt(9) == '-',
                "short fingerprint grouped 4-4-4");
        check(shortA.equals(SyncLogic.shortFingerprint(jsonA)), "short fingerprint stable");
        check(
                !shortA.equals(SyncLogic.shortFingerprint(jsonB)),
                "short fingerprint differs on change");
        check(
                SyncLogic.fingerprint(jsonA).startsWith(shortA.replace("-", "")),
                "short is prefix of full sha256");
        check(
                "—".equals(SyncLogic.shortFingerprint(null))
                        && "—".equals(SyncLogic.shortFingerprint("")),
                "short fingerprint empty placeholder");

        // ---------- عدّادات الهوية ----------
        List<Task> tasks =
                Arrays.asList(
                        task("a", "مفتوحة", false, false, now),
                        task("b", "مكتملة", true, false, now),
                        task("c", "محذوفة", false, true, now),
                        task("d", "مفتوحة 2", false, false, now));
        check(SyncLogic.countOpen(tasks) == 2, "count open excludes done/deleted");
        check(SyncLogic.countVisible(tasks) == 3, "count visible excludes deleted");
        check(SyncLogic.countRecords(tasks) == 4, "count records includes tombstones");
        check(
                SyncLogic.countOpen(null) == 0 && SyncLogic.countRecords(null) == 0,
                "counts null-safe");

        // ---------- تقرير مزامنة بلا أسرار ----------
        String report =
                SyncLogic.buildSyncReportAr(
                        "mahami-tasks.json",
                        true,
                        20,
                        27,
                        now - 3600000L,
                        now - 60000L,
                        shortA,
                        0,
                        0,
                        SyncLogic.ERROR_NONE,
                        now - 30000L);
        check(report.contains("mahami-tasks.json"), "report has file name");
        check(report.contains(shortA), "report has short fingerprint");
        check(report.contains("20 مفتوحة من 27 كلية"), "report has counts");
        check(report.contains("آخر كتابة ناجحة"), "report has last write");
        check(report.contains("آخر قراءة ناجحة"), "report has last read");
        check(report.contains("assistant_ping_at"), "report has ping field");
        check(report.contains(String.valueOf(now - 30000L)), "report has ping value");
        check(!report.contains("content://") && !report.contains("http"), "report has no uri");
        check(
                !report.contains("مفتوحة 2") && !report.contains("\"tasks\""),
                "report has no task content");

        // اسم ملف ملوّث برابط/مفتاح يُنقّى ولا يتسرب
        String dirtyReport =
                SyncLogic.buildSyncReportAr(
                        "content://com.google.android.apps.docs/document/abc123"
                                + " sk-abcdefgh12345678",
                        true,
                        -1,
                        -1,
                        0,
                        0,
                        "",
                        3,
                        2,
                        SyncLogic.ERROR_DIVERGENCE,
                        0);
        check(!dirtyReport.contains("content://"), "report redacts content uri");
        check(!dirtyReport.contains("sk-abcdefgh"), "report redacts api key");
        check(dirtyReport.contains("غير معروفة بعد"), "report unknown counts before first write");
        check(dirtyReport.contains("ملف آخر/قديم"), "report divergence state label");
        check(
                "mahami-tasks.json"
                        .equals(
                                SyncLogic.sanitizeFileNameForReport(
                                        "/Drive/مهامي/mahami-tasks.json")),
                "report file name strips path");
        String unlinked =
                SyncLogic.buildSyncReportAr(
                        "mahami-tasks.json",
                        false,
                        -1,
                        -1,
                        0,
                        0,
                        "",
                        0,
                        0,
                        SyncLogic.ERROR_NONE,
                        0);
        check(unlinked.contains("غير مربوط"), "report unlinked state");

        // ---------- قرار التباعد: عدد أقل بكثير ----------
        SyncLogic.Divergence incident = SyncLogic.decideDivergence(27, 2, now - day, now);
        check(
                incident.divergent && incident.countSuspect && !incident.staleSuspect,
                "divergence 27 local vs 2 remote");
        check(
                incident.reasonAr.contains("ملف آخر/قديم")
                        && incident.reasonAr.contains("27")
                        && incident.reasonAr.contains("2"),
                "divergence reason has counts");
        check(
                !SyncLogic.decideDivergence(27, 25, now, now).divergent,
                "normal similar counts no divergence");
        check(
                !SyncLogic.decideDivergence(27, 14, now, now).divergent,
                "remote just over half no divergence");
        check(
                SyncLogic.decideDivergence(10, 4, now, now).countSuspect,
                "boundary local 10 remote 4 diverges");
        check(
                !SyncLogic.decideDivergence(10, 5, now, now).divergent,
                "boundary remote exactly half no divergence");
        check(
                !SyncLogic.decideDivergence(9, 0, now, now).divergent,
                "small local never count-diverges");
        check(!SyncLogic.decideDivergence(0, 0, now, now).divergent, "empty both no divergence");
        check(
                !SyncLogic.decideDivergence(27, 30, now, now).divergent,
                "remote larger no divergence");

        // ---------- قرار التباعد: أقدم بكثير ----------
        SyncLogic.Divergence stale = SyncLogic.decideDivergence(27, 27, now - 8 * day, now);
        check(
                stale.divergent && stale.staleSuspect && !stale.countSuspect,
                "divergence exported 8 days before last write");
        check(stale.reasonAr.contains("أقدم"), "stale reason wording");
        check(
                !SyncLogic.decideDivergence(27, 27, now - 6 * day, now).divergent,
                "exported 6 days older still normal");
        check(
                !SyncLogic.decideDivergence(27, 27, -1, now).divergent,
                "missing exported_at no stale divergence");
        check(
                !SyncLogic.decideDivergence(27, 27, now - 30 * day, 0).divergent,
                "no known last write (first link) no stale divergence");
        SyncLogic.Divergence both = SyncLogic.decideDivergence(27, 2, now - 30 * day, now);
        check(both.countSuspect && both.staleSuspect, "both suspects together");
        check(
                SyncLogic.errorInfo(SyncLogic.ERROR_DIVERGENCE).action
                        == SyncLogic.ACTION_CONFIRM_MERGE,
                "divergence fix = review and confirm merge");
        check(!SyncLogic.isRetryable(SyncLogic.ERROR_DIVERGENCE), "divergence not auto-retried");
        check(
                SyncLogic.classifyMessage("يبدو أن هذا ملف آخر/قديم").kind
                        == SyncLogic.ERROR_DIVERGENCE,
                "classify divergence message");

        // ---------- ping: كتابة وقراءة وتوافق رجعي ----------
        ChatMessage msg = new ChatMessage("m1", "claude", "user", "مرحباً", now);
        List<Task> one = new ArrayList<>();
        one.add(task("p1", "مهمة ping", false, false, now));
        long ping = now + 12345L;
        String withPing = SyncJson.exportJson(one, Arrays.asList(msg), now + 20000L, ping);
        check(
                withPing.contains("\"assistant_ping_at\": " + ping),
                "export writes assistant_ping_at");
        SyncJson.SyncData parsed = SyncJson.parseSync(withPing, now);
        check(parsed.assistantPingAt == ping, "ping roundtrip value");
        check(parsed.exportedAt == now + 20000L, "exported_at parsed in SyncData");
        check(
                parsed.tasks.size() == 1 && "مهمة ping".equals(parsed.tasks.get(0).title),
                "ping does not break tasks");
        check(parsed.chat.size() == 1, "ping does not break chat");
        check(SyncLogic.extractAssistantPingAt(withPing) == ping, "extract assistant_ping_at");
        check(
                SyncJson.parseTasks(withPing, now).size() == 1,
                "old task parser tolerates ping field");

        String noPing = SyncJson.exportJson(one, Arrays.asList(msg), now);
        check(
                !noPing.contains("assistant_ping_at"),
                "no ping field when never tested (backward compatible)");
        SyncJson.SyncData oldFile = SyncJson.parseSync(noPing, now);
        check(oldFile.assistantPingAt == 0, "old file ping defaults to 0");
        check(SyncLogic.extractAssistantPingAt(noPing) == -1, "extract missing ping = -1");

        // ملف قديم مكتوب يدوياً بلا الحقلين الجديدين
        String legacy =
                "{\"app\":\"mahami\",\"version\":2,\"tasks\":["
                        + "{\"id\":\"x\",\"title\":\"قديمة\",\"updated_at\":"
                        + now
                        + "}]}";
        SyncJson.SyncData legacyData = SyncJson.parseSync(legacy, now);
        check(
                legacyData.assistantPingAt == 0 && legacyData.exportedAt == 0,
                "legacy file without stamps parses with zeros");

        // ---------- ping: الدمج الأحدث يفوز ولا يضيع عند إعادة الكتابة ----------
        check(
                SyncJson.mergeAssistantPingAt(ping, 0) == ping,
                "merge ping local survives remote absence");
        check(SyncJson.mergeAssistantPingAt(0, ping) == ping, "merge ping remote adopted");
        check(
                SyncJson.mergeAssistantPingAt(ping, ping + 999) == ping + 999,
                "merge ping newest wins");
        check(
                SyncJson.mergeAssistantPingAt(ping + 999, ping) == ping + 999,
                "merge ping older remote does not rewind");
        check(SyncJson.mergeAssistantPingAt(0, 0) == 0, "merge ping both absent");

        // محاكاة مسار SyncManager: قراءة ملف فيه ping، دمج مع محلي بلا
        // ping، ثم إعادة كتابة — يجب أن يبقى الحقل بنفس القيمة.
        long mergedPing = SyncJson.mergeAssistantPingAt(0, parsed.assistantPingAt);
        String rewritten = SyncJson.exportJson(parsed.tasks, parsed.chat, now + 60000L, mergedPing);
        check(
                SyncJson.parseSync(rewritten, now).assistantPingAt == ping,
                "ping survives merge and rewrite");

        // والعكس: ping محلي أحدث لا يمحوه ملف مقروء أقدم بلا ping
        long mergedPing2 = SyncJson.mergeAssistantPingAt(ping, oldFile.assistantPingAt);
        String rewritten2 =
                SyncJson.exportJson(oldFile.tasks, oldFile.chat, now + 60000L, mergedPing2);
        check(
                SyncJson.parseSync(rewritten2, now).assistantPingAt == ping,
                "local ping survives rewrite over old file");

        System.out.println("\nكل اختبارات V62SyncIdentity نجحت: " + passed);
    }
}
