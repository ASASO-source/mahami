import io.github.asaso.mahami.BackupManager;
import io.github.asaso.mahami.ChatMessage;
import io.github.asaso.mahami.PinLogic;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * اختبارات JVM لمنطق 4.0: نسخة احتياطية (بناء/تحليل/عدم تسرب أسرار) + PIN.
 *
 * <p>التجميع والتشغيل: BackupManager يحوي دوال أندرويد أيضاً بجانب الخالصة، لذا يُجمَّع التطبيق
 * أولاً ضد android.jar (كما في build.sh، دون APK) ثم الاختبار ضد ناتجه، ويُشغَّل مع android.jar في
 * المسار (لا تُستدعى أي دالة أندرويد فعلياً؛ يلزم فقط لتحميل الكلاسات):
 * JAR=toolchain/android-sdk/platforms/android-36/android.jar find app/src build/gen -name '*.java'
 * > /tmp/srcs.txt javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $JAR \ -d
 * /tmp/v4app @/tmp/srcs.txt javac -encoding UTF-8 -cp /tmp/v4app -d /tmp/v4test
 * tests/V4BackupTest.java java -cp /tmp/v4test:/tmp/v4app:$JAR V4BackupTest
 */
public class V4BackupTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static Task richTask() {
        Task t = new Task();
        t.uuid = "uuid-rich";
        t.title = "مهمة \"مقتبسة\" مع \\ وسطر\nجديد";
        t.notes = "ملاحظات";
        t.priority = 2;
        t.dueDate = "2026-12-20";
        t.done = true;
        t.deleted = false;
        t.focusMinutes = 75;
        t.createdAt = 1766000001000L;
        t.updatedAt = 1766000005000L;
        t.completedAt = 1766000004500L;
        t.reminderAt = 9999999999999L;
        t.recurrence = "weekly";
        t.recurrenceInterval = 2;
        t.category = "شغل";
        t.tags = "عاجل,تقرير";
        t.sortOrder = 42L;
        t.subtasks.add(new Task.Subtask("s1", "خطوة أولى", true));
        t.subtasks.add(new Task.Subtask("s2", "خطوة ثانية", false));
        return t;
    }

    public static void main(String[] args) {
        pinTests();
        backupRoundTripTests();
        secretTests();
        sanitizeTests();
        parseRobustnessTests();
        System.out.println("\nنجحت كل اختبارات 4.0 (نسخ احتياطي + PIN): " + passed);
    }

    private static void pinTests() {
        check(PinLogic.isValidPin("1234"), "pin 4 digits valid");
        check(PinLogic.isValidPin("12345678"), "pin 8 digits valid");
        check(!PinLogic.isValidPin("123"), "pin 3 digits invalid");
        check(!PinLogic.isValidPin("123456789"), "pin 9 digits invalid");
        check(!PinLogic.isValidPin("12a4"), "pin letters invalid");
        check(!PinLogic.isValidPin(""), "pin empty invalid");
        check(!PinLogic.isValidPin(null), "pin null invalid");

        PinLogic.PinRecord rec = PinLogic.create("1357");
        check(rec.saltB64 != null && rec.hashB64 != null, "pin record has salt+hash");
        check(
                !rec.hashB64.contains("1357") && !rec.saltB64.contains("1357"),
                "pin record does not contain the pin");
        check(PinLogic.verify("1357", rec.saltB64, rec.hashB64), "pin verify correct");
        check(!PinLogic.verify("1358", rec.saltB64, rec.hashB64), "pin verify wrong");
        check(!PinLogic.verify(null, rec.saltB64, rec.hashB64), "pin verify null");
        check(!PinLogic.verify("1357", null, null), "pin verify null record");
        check(!PinLogic.verify("1357", "!!bad-base64!!", rec.hashB64), "pin verify corrupt salt");
        PinLogic.PinRecord rec2 = PinLogic.create("1357");
        check(!rec.saltB64.equals(rec2.saltB64), "pin salt is random per record");
    }

    private static Map<String, Object> sampleSettings() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("dark_mode", Boolean.FALSE);
        s.put("language", "en");
        s.put("sort_mode", 3);
        s.put("haptics", Boolean.TRUE);
        s.put("pomo_work", 50);
        s.put("pomo_short", 10);
        s.put("pomo_long", 30);
        s.put("pomo_rounds", 3);
        s.put("pomo_auto_break", Boolean.FALSE);
        s.put("pomo_auto_work", Boolean.TRUE);
        s.put("daily_goal", 180);
        s.put("block_enabled", Boolean.TRUE);
        s.put("blocked_packages", Arrays.asList("com.whatsapp", "com.google.android.youtube"));
        return s;
    }

    private static void backupRoundTripTests() {
        Task deleted = new Task();
        deleted.uuid = "uuid-deleted";
        deleted.title = "محذوفة";
        deleted.deleted = true;
        deleted.createdAt = 1766000001000L;
        deleted.updatedAt = 1766000006000L;

        List<ChatMessage> chat = new ArrayList<>();
        chat.add(new ChatMessage("c1", "claude", "user", "مرحباً ÙØ³Ø§Ø¹Ø¯Ù", 1766000002000L));
        chat.add(
                new ChatMessage("c2", "claude", "assistant", "أهلاً! مهامك جاهزة", 1766000003000L));

        long exportedAt = 1766000000000L;
        String json =
                BackupManager.buildBackupJson(
                        Arrays.asList(richTask(), deleted), chat, sampleSettings(), exportedAt);

        check(json.contains("\"kind\": \"backup\""), "backup kind marker");
        check(json.contains("\"version\": 4"), "backup version 4");
        check(
                BackupManager.defaultFileName(exportedAt).matches("mahami-backup-\\d{8}\\.json"),
                "backup file name pattern: " + BackupManager.defaultFileName(exportedAt));

        BackupManager.BackupData data = BackupManager.parseBackup(json, exportedAt + 1000);
        check(data.isBackupFile, "parsed as backup file");
        check(data.exportedAt == exportedAt, "exported_at round-trip");
        check(data.tasks.size() == 2, "tasks count round-trip");
        check(data.visibleTaskCount() == 1, "visible count excludes tombstone");
        check(data.chat.size() == 2, "chat count round-trip");
        check(
                "user".equals(data.chat.get(0).role) && "assistant".equals(data.chat.get(1).role),
                "chat roles round-trip");
        check("مرحباً ÙØ³Ø§Ø¹Ø¯Ù".equals(data.chat.get(0).text), "chat text round-trip");

        Task t = null;
        for (Task candidate : data.tasks) {
            if ("uuid-rich".equals(candidate.uuid)) t = candidate;
        }
        check(t != null, "rich task present");
        check(t.title.contains("مقتبسة") && t.title.contains("\n"), "title escaping round-trip");
        check(
                t.done && t.priority == 2 && "2026-12-20".equals(t.dueDate),
                "basic fields round-trip");
        check(
                t.focusMinutes == 75
                        && t.createdAt == 1766000001000L
                        && t.updatedAt == 1766000005000L,
                "focus/timestamps round-trip");
        check(t.completedAt == 1766000004500L, "completed_at round-trip (4.0 field)");
        check(t.reminderAt == 9999999999999L, "reminder_at round-trip");
        check("weekly".equals(t.recurrence) && t.recurrenceInterval == 2, "recurrence round-trip");
        check("شغل".equals(t.category) && "عاجل,تقرير".equals(t.tags), "category/tags round-trip");
        check(t.sortOrder == 42L, "sort_order round-trip");
        check(
                t.subtasks.size() == 2
                        && t.subtasks.get(0).done
                        && "خطوة ثانية".equals(t.subtasks.get(1).title),
                "subtasks round-trip");

        Map<String, Object> s = data.settings;
        check(Boolean.FALSE.equals(s.get("dark_mode")), "setting dark_mode");
        check("en".equals(s.get("language")), "setting language");
        check(Integer.valueOf(3).equals(s.get("sort_mode")), "setting sort_mode");
        check(Integer.valueOf(50).equals(s.get("pomo_work")), "setting pomo_work");
        check(Integer.valueOf(180).equals(s.get("daily_goal")), "setting daily_goal");
        Object pkgs = s.get("blocked_packages");
        check(
                pkgs instanceof List
                        && ((List<?>) pkgs).size() == 2
                        && ((List<?>) pkgs).contains("com.whatsapp"),
                "setting blocked_packages");

        // ملف مزامنة عادي يُقبل أيضاً (بلا إعدادات) حتى لا يعلق المستخدم.
        String syncJson = SyncJson.exportJson(Arrays.asList(richTask()), chat, exportedAt);
        BackupManager.BackupData fromSync = BackupManager.parseBackup(syncJson, exportedAt);
        check(
                !fromSync.isBackupFile && fromSync.tasks.size() == 1 && fromSync.settings.isEmpty(),
                "plain sync file accepted as import");
    }

    private static void secretTests() {
        // حتى لو مرّر المستدعي أسراراً بالخطأ، قائمة السماح تسقطها.
        Map<String, Object> dirty = sampleSettings();
        dirty.put("api_key", "sk-SECRET-VALUE-123");
        dirty.put("gemini_api_key", "AIzaSECRET");
        dirty.put("pin", "1357");
        dirty.put("lock_pin_hash", "HASHVALUE");
        dirty.put("lock_pin_salt", "SALTVALUE");
        dirty.put("sync_uri", "content://com.google.android.apps.docs/document/abc");
        dirty.put("token", "TOKVALUE");
        dirty.put("password", "PASSVALUE");

        String json =
                BackupManager.buildBackupJson(
                        Arrays.asList(richTask()), null, dirty, 1766000000000L);
        check(!json.contains("sk-SECRET-VALUE-123"), "no api key value in backup");
        check(!json.contains("AIzaSECRET"), "no gemini key value in backup");
        check(
                !json.contains("HASHVALUE") && !json.contains("SALTVALUE"),
                "no pin hash/salt in backup");
        check(!json.contains("content://"), "no sync uri in backup");
        check(
                !json.contains("TOKVALUE") && !json.contains("PASSVALUE"),
                "no token/password in backup");
        check(!BackupManager.containsSecretKeys(json), "containsSecretKeys clean on own backup");

        // ملف وارد محقون بأسرار: لا تُطبَّق ولا تبقى في الإعدادات المحللة.
        String injected =
                "{\"app\":\"mahami\",\"kind\":\"backup\",\"version\":4,"
                        + "\"exported_at\":1766000000000,\"tasks\":[],\"settings\":{"
                        + "\"dark_mode\":true,\"api_key\":\"sk-INJECTED\","
                        + "\"lock_pin_hash\":\"INJECTEDHASH\","
                        + "\"sync_uri\":\"content://evil/1\"}}";
        BackupManager.BackupData data = BackupManager.parseBackup(injected, 1766000000000L);
        check(
                Boolean.TRUE.equals(data.settings.get("dark_mode")),
                "injected file: legit setting kept");
        check(
                !data.settings.containsKey("api_key")
                        && !data.settings.containsKey("lock_pin_hash")
                        && !data.settings.containsKey("sync_uri"),
                "injected file: secret settings dropped");
        check(
                BackupManager.containsSecretKeys(injected),
                "containsSecretKeys detects injected file");
    }

    private static void sanitizeTests() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("sort_mode", 99);
        raw.put("pomo_work", 10000);
        raw.put("daily_goal", 1);
        raw.put("language", "fr");
        raw.put("dark_mode", "true");
        raw.put("haptics", "maybe");
        raw.put(
                "blocked_packages",
                Arrays.asList("com.whatsapp", "not a package!", "com.whatsapp", "", 42));
        raw.put("unknown_key", "x");
        Map<String, Object> clean = BackupManager.sanitizeSettings(raw);
        check(Integer.valueOf(4).equals(clean.get("sort_mode")), "sort_mode clamped");
        check(Integer.valueOf(240).equals(clean.get("pomo_work")), "pomo_work clamped");
        check(Integer.valueOf(5).equals(clean.get("daily_goal")), "daily_goal clamped");
        check("fr".equals(clean.get("language")), "supported language kept (6.4 fr/es/tr/ur)");
        Map<String, Object> badLang = new LinkedHashMap<>();
        badLang.put("language", "de");
        check(
                !BackupManager.sanitizeSettings(badLang).containsKey("language"),
                "unsupported language dropped");
        check(Boolean.TRUE.equals(clean.get("dark_mode")), "bool string coerced");
        check(!clean.containsKey("haptics"), "invalid bool dropped");
        Object pkgs = clean.get("blocked_packages");
        check(
                pkgs instanceof List && ((List<?>) pkgs).size() == 1,
                "blocked_packages validated+deduped");
        check(!clean.containsKey("unknown_key"), "unknown key dropped");
        check(BackupManager.sanitizeSettings(null).isEmpty(), "null settings -> empty");
    }

    private static void parseRobustnessTests() {
        expectFailure("ليس JSON أصلاً", "garbage rejected");
        expectFailure("{\"app\":\"other\",\"tasks\":[]}", "foreign app rejected");
        expectFailure("{\"app\":\"mahami\"}", "missing tasks rejected");
        expectFailure(
                "{\"app\":\"mahami\",\"tasks\":[{\"id\":\"x\"}]}", "task without title rejected");

        BackupManager.BackupData empty =
                BackupManager.parseBackup(
                        "{\"app\":\"mahami\",\"kind\":\"backup\",\"version\":4,"
                                + "\"exported_at\":1766000000000,\"tasks\":[]}",
                        1766000000000L);
        check(
                empty.tasks.isEmpty() && empty.chat.isEmpty() && empty.visibleTaskCount() == 0,
                "empty backup parses");
    }

    private static void expectFailure(String text, String name) {
        try {
            BackupManager.parseBackup(text, 1766000000000L);
            throw new AssertionError("فشل (لم يُرفض): " + name);
        } catch (IllegalArgumentException expected) {
            passed++;
            System.out.println("✓ " + name);
        }
    }
}
