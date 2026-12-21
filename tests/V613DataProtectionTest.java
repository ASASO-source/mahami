import io.github.asaso.mahami.BackupManager;
import io.github.asaso.mahami.ChatMessage;
import io.github.asaso.mahami.DeviceChecklistLogic;
import io.github.asaso.mahami.DuplicateLogic;
import io.github.asaso.mahami.I18n;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * اختبارات JVM لحماية البيانات (6.13-beta): - نسخة احتياطية كاملة ذهاباً وإياباً بكل الحقول، دمجاً
 * واستبدالاً، بلا تسرب مفاتيح API/PIN/URI مزامنة، وبلا إسقاط صامت. - كشف/دمج مكررات بموافقة وتراجع
 * (محاكاة لقطة OrganizeActivity): خطوات/مرفقات/دقائق تركيز محفوظة، ولا حذف صامت، ولا جسر
 * تصنيف/مشروع متعارض عبر مهمة فارغة النطاق. - قائمة فحص الجهاز في المساعدة بست لغات كاملة البنود.
 * ترحيل قاعدة البيانات الحقيقي في tests/db_migration_test.py. التشغيل:
 * tests/run-v613-data-protection.sh
 */
public class V613DataProtectionTest {
    private static int passed = 0;
    private static final long NOW = 1797600000000L;
    private static final long DAY = 24L * 3600000L;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static Task rich(String uuid, String title) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = title;
        t.notes = "ملاحظات \"مقتبسة\" \\ وسطر\nجديد\tوتبويب 😀";
        t.priority = 2;
        t.dueDate = "2026-12-25";
        t.done = true;
        t.deleted = false;
        t.focusMinutes = 135;
        t.createdAt = NOW - 10 * DAY;
        t.updatedAt = NOW - DAY;
        t.completedAt = NOW - DAY - 5000;
        t.reminderAt = NOW + 2 * DAY;
        t.recurrence = "every_n";
        t.recurrenceInterval = 3;
        t.category = "دراسة";
        t.tags = "امتحان, عاجل";
        t.sortOrder = -7L;
        t.project = "جامعة";
        t.attachmentNames = "ملخص.pdf, تمارين.pdf";
        t.subtasks.add(new Task.Subtask("sub-1", "فصل \"١\"", true));
        t.subtasks.add(new Task.Subtask("sub-2", "فصل ٢\nفرعي", false));
        return t;
    }

    private static Task plain(String uuid, String title, long createdAt) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = title;
        t.notes = "";
        t.priority = 1;
        t.createdAt = createdAt;
        t.updatedAt = createdAt;
        return t;
    }

    private static Task byUuid(List<Task> tasks, String uuid) {
        for (Task t : tasks) if (uuid.equals(t.uuid)) return t;
        return null;
    }

    public static void main(String[] args) {
        backupRoundTrip();
        backupImportMergeReplace();
        backupLegacyAndDefects();
        duplicatesProtection();
        deviceChecklist();
        System.out.println("V613DataProtectionTest: " + passed + " passed");
    }

    // ================= نسخة احتياطية: ذهاب وإياب كامل =================

    private static Map<String, Object> allSettingsWithSecrets() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("dark_mode", Boolean.TRUE);
        s.put("haptics", Boolean.FALSE);
        s.put("pomo_auto_break", Boolean.TRUE);
        s.put("pomo_auto_work", Boolean.FALSE);
        s.put("block_enabled", Boolean.TRUE);
        s.put("sort_mode", 4);
        s.put("pomo_work", 45);
        s.put("pomo_short", 8);
        s.put("pomo_long", 25);
        s.put("pomo_rounds", 5);
        s.put("daily_goal", 200);
        s.put("language", "ur");
        s.put("blocked_packages", Arrays.asList("com.whatsapp", "com.google.android.youtube"));
        // أسرار يجب ألا تظهر أبداً مهما مرّرها المستدعي
        s.put("api_key", "sk-SECRET-API-VALUE");
        s.put("gemini_api_key", "AIzaSECRETVALUE");
        s.put("openai_api_key", "sk-OPENAI-SECRET");
        s.put("custom_provider_key", "CUSTOM-SECRET");
        s.put("pin", "97531");
        s.put("lock_pin_hash", "PIN-HASH-VALUE");
        s.put("lock_pin_salt", "PIN-SALT-VALUE");
        s.put("sync_uri", "content://drive/SECRET-DOC");
        s.put("token", "TOKEN-VALUE");
        s.put("password", "PASSWORD-VALUE");
        s.put("oauth_refresh_token", "REFRESH-VALUE");
        return s;
    }

    private static void backupRoundTrip() {
        Task rich = rich("rich-1", "مهمة كاملة \"أ\"");
        Task tomb = plain("tomb-1", "محذوفة ناعماً", NOW - 20 * DAY);
        tomb.deleted = true;
        tomb.updatedAt = NOW - 2 * DAY;
        tomb.focusMinutes = 20;
        Task minimal = plain("min-1", "بسيطة", NOW - DAY);
        minimal.dueDate = null;
        minimal.recurrence = "none";

        List<ChatMessage> chat =
                Arrays.asList(
                        new ChatMessage(
                                "chat-1", "claude", "user", "سؤال \"قديم\"\nبسطرين", NOW - 3 * DAY),
                        new ChatMessage(
                                "chat-2",
                                "claude",
                                "assistant",
                                "جواب قديم 😀",
                                NOW - 3 * DAY + 1000));
        List<String> cancelled = Arrays.asList("chat-2", "chat-gone");

        String json =
                BackupManager.buildBackupJson(
                        Arrays.asList(rich, tomb, minimal),
                        chat,
                        allSettingsWithSecrets(),
                        NOW,
                        cancelled);

        String[] secretValues = {
            "sk-SECRET-API-VALUE",
            "AIzaSECRETVALUE",
            "sk-OPENAI-SECRET",
            "CUSTOM-SECRET",
            "PIN-HASH-VALUE",
            "PIN-SALT-VALUE",
            "SECRET-DOC",
            "TOKEN-VALUE",
            "PASSWORD-VALUE",
            "REFRESH-VALUE",
            "content://"
        };
        for (String secret : secretValues) {
            check(!json.contains(secret), "backup leaks no " + secret);
        }
        check(!json.contains("\"97531\""), "backup leaks no PIN value");
        check(!BackupManager.containsSecretKeys(json), "backup has no secret keys at all");

        BackupManager.BackupData data = BackupManager.parseBackup(json, NOW + 1000);
        check(data.isBackupFile && data.exportedAt == NOW, "backup header round-trip");
        check(
                data.tasks.size() == 3 && data.visibleTaskCount() == 2,
                "backup keeps tombstone + visible tasks");
        Task restoredRich = byUuid(data.tasks, "rich-1");
        check(
                restoredRich != null && rich.sameContent(restoredRich),
                "rich task every field round-trip (sameContent)");
        check(
                restoredRich.completedAt == rich.completedAt
                        && restoredRich.reminderAt == rich.reminderAt
                        && restoredRich.sortOrder == -7L
                        && "every_n".equals(restoredRich.recurrence)
                        && restoredRich.recurrenceInterval == 3,
                "completed/reminder/sort/recurrence preserved");
        check(
                restoredRich.subtasks.size() == 2
                        && restoredRich.subtasks.get(0).done
                        && "sub-2".equals(restoredRich.subtasks.get(1).id),
                "subtask ids/titles/done preserved");
        check(
                "جامعة".equals(restoredRich.project)
                        && restoredRich.attachmentNames.contains("تمارين.pdf")
                        && restoredRich.focusMinutes == 135,
                "project/attachments/focus preserved");
        Task restoredTomb = byUuid(data.tasks, "tomb-1");
        check(
                restoredTomb != null && restoredTomb.deleted && restoredTomb.focusMinutes == 20,
                "tombstone preserved as tombstone");
        Task restoredMin = byUuid(data.tasks, "min-1");
        check(
                restoredMin != null
                        && restoredMin.dueDate == null
                        && !restoredMin.done
                        && restoredMin.subtasks.isEmpty(),
                "minimal task defaults preserved");

        check(
                data.chat.size() == 2
                        && "user".equals(data.chat.get(0).role)
                        && "assistant".equals(data.chat.get(1).role)
                        && data.chat.get(0).text.contains("بسطرين")
                        && data.chat.get(1).createdAt == NOW - 3 * DAY + 1000,
                "chat round-trip roles/text/timestamps");
        check(data.chatCancelled.equals(cancelled), "chat_cancelled round-trip");

        Map<String, Object> s = data.settings;
        check(s.size() == 13, "only allowlisted settings survive: " + s.keySet());
        check(
                Boolean.TRUE.equals(s.get("dark_mode"))
                        && Boolean.FALSE.equals(s.get("haptics"))
                        && Boolean.TRUE.equals(s.get("block_enabled")),
                "bool settings round-trip");
        check(
                Integer.valueOf(45).equals(s.get("pomo_work"))
                        && Integer.valueOf(200).equals(s.get("daily_goal"))
                        && Integer.valueOf(4).equals(s.get("sort_mode")),
                "int settings round-trip");
        check("ur".equals(s.get("language")), "language setting round-trip");
        Object pkgs = s.get("blocked_packages");
        check(pkgs instanceof List && ((List<?>) pkgs).size() == 2, "blocked packages round-trip");
        for (String key :
                new String[] {"api_key", "pin", "lock_pin_hash", "sync_uri", "token", "password"}) {
            check(!s.containsKey(key), "parsed settings drop " + key);
        }

        // جولة ثانية: إعادة تصدير المستعاد لا تفقد شيئاً إضافياً
        String json2 =
                BackupManager.buildBackupJson(
                        data.tasks, data.chat, data.settings, NOW + DAY, data.chatCancelled);
        BackupManager.BackupData data2 = BackupManager.parseBackup(json2, NOW + DAY);
        check(
                data2.tasks.size() == 3
                        && rich.sameContent(byUuid(data2.tasks, "rich-1"))
                        && data2.settings.equals(data.settings)
                        && data2.chat.size() == 2
                        && data2.chatCancelled.equals(cancelled),
                "second round-trip is lossless/idempotent");

        // كل لغات الواجهة الست تنجو في إعداد اللغة
        for (String lang : I18n.LANGUAGES) {
            Map<String, Object> one = new HashMap<>();
            one.put("language", lang);
            check(
                    lang.equals(BackupManager.sanitizeSettings(one).get("language")),
                    "backup language kept: " + lang);
        }
    }

    // ================= استيراد: دمج واستبدال =================

    private static void backupImportMergeReplace() {
        Task localOnly = plain("local-1", "محلية فقط", NOW - 5 * DAY);
        Task localNewer = plain("shared-1", "محلية أحدث", NOW - 5 * DAY);
        localNewer.updatedAt = NOW - 1000;
        localNewer.notes = "لا تُستبدل بنسخة أقدم";
        Task localOlder = plain("shared-2", "محلية أقدم", NOW - 5 * DAY);
        localOlder.updatedAt = NOW - 2 * DAY;
        List<Task> local = Arrays.asList(localOnly, localNewer, localOlder);

        Task importedOlder = plain("shared-1", "واردة أقدم", NOW - 5 * DAY);
        importedOlder.updatedAt = NOW - DAY;
        Task importedNewer = rich("shared-2", "واردة أحدث غنية");
        importedNewer.createdAt = NOW - 5 * DAY;
        importedNewer.updatedAt = NOW - 500;
        Task importedOnly = plain("imported-1", "واردة فقط", NOW - DAY);
        Task importedTomb = plain("local-1", "محلية فقط", NOW - 5 * DAY);
        importedTomb.deleted = true;
        importedTomb.updatedAt = NOW - 100;

        String json =
                BackupManager.buildBackupJson(
                        Arrays.asList(importedOlder, importedNewer, importedOnly, importedTomb),
                        null,
                        null,
                        NOW);
        BackupManager.BackupData data = BackupManager.parseBackup(json, NOW);

        // محاكاة applyImport دمجاً: SyncJson.merge(local, imported)
        List<Task> merged = SyncJson.merge(local, data.tasks);
        check(merged.size() == 4, "merge import: union of ids");
        check(
                "محلية أحدث".equals(byUuid(merged, "shared-1").title),
                "merge import: local newer not rolled back");
        Task winner = byUuid(merged, "shared-2");
        check(
                "واردة أحدث غنية".equals(winner.title)
                        && winner.focusMinutes == 135
                        && winner.subtasks.size() == 2
                        && "جامعة".equals(winner.project),
                "merge import: imported newer wins with all fields");
        check(byUuid(merged, "imported-1") != null, "merge import: imported-only added");
        check(byUuid(merged, "local-1").deleted, "merge import: imported tombstone deletes");
        check(
                SyncJson.countChanges(local, merged) >= 2,
                "merge import: changes counted for report");

        // محاكاة الاستبدال: النتيجة هي النسخة حرفياً، بلا بقايا محلية
        List<Task> replaced = data.tasks;
        check(
                replaced.size() == 4
                        && byUuid(replaced, "shared-1") != null
                        && "واردة أقدم".equals(byUuid(replaced, "shared-1").title),
                "replace import: backup wins exactly, local edits gone");
        check(
                byUuid(replaced, "local-1").deleted && byUuid(replaced, "imported-1") != null,
                "replace import: only backup ids remain");
    }

    // ================= صيغ قديمة وعيوب مُصلحة =================

    private static void backupLegacyAndDefects() {
        // ملف مزامنة قديم (v2): حقول أساسية فقط + done بدل completed
        String legacy =
                "{\"app\":\"mahami\",\"version\":2,"
                        + "\"exported_at\":"
                        + (NOW - DAY)
                        + ",\"tasks\":[{"
                        + "\"id\":\"old-1\",\"title\":\"قديمة\",\"notes\":\"ن\","
                        + "\"priority\":0,\"due_date\":\"2026-12-20\","
                        + "\"done\":true,\"deleted\":false,\"focus_minutes\":15,"
                        + "\"created_at\":"
                        + (NOW - 9 * DAY)
                        + ",\"updated_at\":"
                        + (NOW - 8 * DAY)
                        + "}]}";
        BackupManager.BackupData old = BackupManager.parseBackup(legacy, NOW);
        Task oldTask = old.tasks.get(0);
        check(
                !old.isBackupFile
                        && oldTask.done
                        && oldTask.focusMinutes == 15
                        && oldTask.reminderAt == 0
                        && "none".equals(oldTask.recurrence)
                        && oldTask.category.isEmpty()
                        && oldTask.project.isEmpty()
                        && old.settings.isEmpty(),
                "legacy sync file imports with safe defaults");

        // وسوم كقائمة وخطوات كنصوص (صيغ واردة متسامحة)
        String tolerant =
                "{\"app\":\"mahami\",\"kind\":\"backup\","
                        + "\"tasks\":[{\"id\":\"tol-1\",\"title\":\"متسامحة\","
                        + "\"tags\":[\"أ\",\"ب\"],\"subtasks\":[\"خطوة نصية\"],"
                        + "\"created_at\":"
                        + NOW
                        + ",\"updated_at\":"
                        + NOW
                        + "}]}";
        Task tol = BackupManager.parseBackup(tolerant, NOW).tasks.get(0);
        check(
                "أ,ب".equals(tol.tags)
                        && tol.subtasks.size() == 1
                        && "خطوة نصية".equals(tol.subtasks.get(0).title),
                "tolerant tags/subtasks forms import");

        // عيب مُصلح: صفوف مكررة بنفس uuid تنهار للأحدث لا للأول
        String dupFile =
                "{\"app\":\"mahami\",\"kind\":\"backup\","
                        + "\"exported_at\":"
                        + NOW
                        + ",\"tasks\":["
                        + "{\"id\":\"dup\",\"title\":\"أقدم\",\"focus_minutes\":10,"
                        + "\"created_at\":"
                        + (NOW - DAY)
                        + ",\"updated_at\":"
                        + (NOW - DAY)
                        + "},"
                        + "{\"id\":\"dup\",\"title\":\"أحدث\",\"notes\":\"غنية\","
                        + "\"focus_minutes\":50,\"created_at\":"
                        + (NOW - DAY)
                        + ",\"updated_at\":"
                        + NOW
                        + "}],"
                        + "\"chat\":["
                        + "{\"id\":\"c1\",\"role\":\"user\",\"text\":\"أ\","
                        + "\"created_at\":"
                        + NOW
                        + "},"
                        + "{\"id\":\"c1\",\"role\":\"user\",\"text\":\"أ\","
                        + "\"created_at\":"
                        + NOW
                        + "}]}";
        BackupManager.BackupData dup = BackupManager.parseBackup(dupFile, NOW);
        check(
                dup.tasks.size() == 1
                        && "أحدث".equals(dup.tasks.get(0).title)
                        && dup.tasks.get(0).focusMinutes == 50,
                "duplicate uuid rows collapse to newest (replace-safe)");
        check(dup.chat.size() == 1, "duplicate chat ids collapse (preview count exact)");

        // عيب مُصلح: مهمة بلا uuid لا تُسقط صامتاً من بناء النسخة
        Task noUuid = plain(null, "بلا معرّف لا تضيع", NOW - DAY);
        String built = BackupManager.buildBackupJson(Arrays.asList(noUuid), null, null, NOW);
        check(
                built.contains("بلا معرّف لا تضيع") && noUuid.uuid == null,
                "uuid-less task kept in backup, caller not mutated");
        check(
                BackupManager.parseBackup(built, NOW).tasks.size() == 1,
                "uuid-less task restores as one task");

        // ملف محقون بأسرار في الإعدادات: تُسقط عند التحليل أيضاً
        String injected =
                "{\"app\":\"mahami\",\"kind\":\"backup\","
                        + "\"tasks\":[],\"settings\":{\"language\":\"fr\","
                        + "\"api_key\":\"sk-INJECTED\",\"lock_pin_salt\":\"S\","
                        + "\"sync_uri\":\"content://evil\"}}";
        BackupManager.BackupData inj = BackupManager.parseBackup(injected, NOW);
        check(
                "fr".equals(inj.settings.get("language")) && inj.settings.size() == 1,
                "injected secrets dropped on parse, legit kept");

        // ملف تالف يرفض كاملاً دون بيانات جزئية
        boolean rejected = false;
        try {
            BackupManager.parseBackup("{\"app\":\"mahami\",\"tasks\":[{\"id\":\"x\"}]}", NOW);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check(rejected, "corrupt backup rejected whole");
    }

    // ================= مكررات: كشف/دمج/تراجع =================

    private static void duplicatesProtection() {
        // عيب مُصلح: فارغ النطاق لا يجسر تصنيفين/مشروعين متعارضين
        Task study = plain("b1", "مذاكرة", NOW - 5 * DAY);
        study.dueDate = "2026-12-20";
        study.category = "دراسة";
        Task emptyScope = plain("b2", "مذاكرة", NOW - 4 * DAY);
        emptyScope.dueDate = "2026-12-20";
        Task work = plain("b3", "مذاكرة", NOW - 3 * DAY);
        work.dueDate = "2026-12-20";
        work.category = "عمل";
        List<List<Task>> bridged =
                DuplicateLogic.findLikelyDuplicates(Arrays.asList(study, emptyScope, work));
        boolean noBridge = true;
        for (List<Task> g : bridged) if (g.size() > 2) noBridge = false;
        check(
                noBridge && bridged.size() == 1,
                "empty scope does not bridge conflicting categories");

        Task uni = plain("b4", "مذاكرة", NOW - 5 * DAY);
        uni.dueDate = "2026-12-20";
        uni.project = "جامعة";
        Task emptyProj = plain("b5", "مذاكرة", NOW - 4 * DAY);
        emptyProj.dueDate = "2026-12-20";
        Task company = plain("b6", "مذاكرة", NOW - 3 * DAY);
        company.dueDate = "2026-12-20";
        company.project = "شركة";
        List<List<Task>> bridgedP =
                DuplicateLogic.findLikelyDuplicates(Arrays.asList(uni, emptyProj, company));
        boolean noBridgeP = true;
        for (List<Task> g : bridgedP) if (g.size() > 2) noBridgeP = false;
        check(
                noBridgeP && bridgedP.size() == 1,
                "empty scope does not bridge conflicting projects");

        // فارغ + ممتلئ واحد ما زال مجموعة (سلوك مقصود)
        check(
                DuplicateLogic.findLikelyDuplicates(Arrays.asList(study, emptyScope)).size() == 1,
                "empty + filled scope still grouped");

        // كشف فقط: لا حذف ولا تعديل صامت للأصول
        List<Task> snapshot = Arrays.asList(study.copy(), emptyScope.copy(), work.copy());
        DuplicateLogic.findLikelyDuplicates(Arrays.asList(study, emptyScope, work));
        check(
                study.sameContent(snapshot.get(0))
                        && emptyScope.sameContent(snapshot.get(1))
                        && !study.deleted
                        && !emptyScope.deleted
                        && !work.deleted,
                "detection mutates/deletes nothing");

        // تطبيع عربي: تشكيل وهمزات وة/ه ولاحقة نسخة تُكتشف
        Task a1 = plain("n1", "إعدادُ المذكّرة", NOW - 2 * DAY);
        a1.dueDate = "2026-12-21";
        Task a2 = plain("n2", "اعداد المذكره (نسخة)", NOW - DAY);
        a2.dueDate = "2026-12-21";
        check(
                DuplicateLogic.findLikelyDuplicates(Arrays.asList(a1, a2)).size() == 1,
                "arabic normalization variants detected");

        // دمج ثلاث نسخ: كل شيء محفوظ
        Task k1 = plain("k1", "مشروع التخرج", NOW - 9 * DAY);
        k1.dueDate = "2026-12-25";
        k1.category = "دراسة";
        k1.focusMinutes = 30;
        k1.notes = "ملاحظة أولى";
        k1.subtasks.add(new Task.Subtask("s1", "بحث", false));
        k1.attachmentNames = "خطة.pdf";
        Task k2 = plain("k2", "مشروع التخرج", NOW - 5 * DAY);
        k2.dueDate = "2026-12-25";
        k2.project = "جامعة";
        k2.focusMinutes = 90;
        k2.priority = 2;
        k2.tags = "تخرج";
        k2.notes = "ملاحظة ثانية";
        k2.subtasks.add(new Task.Subtask("s2", "بحث", true));
        k2.subtasks.add(new Task.Subtask("s3", "عرض", false));
        k2.attachmentNames = "خطة.pdf, عرض.pptx";
        k2.reminderAt = NOW + DAY;
        k2.recurrence = "weekly";
        k2.recurrenceInterval = 2;
        Task k3 = plain("k3", "مشروع التخرج", NOW - DAY);
        k3.dueDate = "2026-12-25";
        k3.category = "دراسة";
        k3.project = "جامعة";
        k3.focusMinutes = 45;
        k3.subtasks.add(new Task.Subtask("s4", "توثيق", true));
        k3.attachmentNames = "صور.zip";
        k3.reminderAt = NOW + 2 * DAY;

        List<Task> group = Arrays.asList(k3, k1, k2);
        List<Task> originals = Arrays.asList(k1.copy(), k2.copy(), k3.copy());
        // لقطة التراجع كما في OrganizeActivity قبل الدمج
        List<Task> undoSnapshot = new ArrayList<>();
        for (Task t : group) undoSnapshot.add(t.copy());

        DuplicateLogic.MergeResult result = DuplicateLogic.mergeGroup(group, NOW);
        check(result != null && "k1".equals(result.keeper.uuid), "merge keeps oldest identity");
        check(result.keeper.focusMinutes == 90, "merge focus = max preserved (no double count)");
        check(result.keeper.subtasks.size() == 3, "merge subtasks union of three copies");
        boolean researchDone = false;
        for (Task.Subtask s : result.keeper.subtasks) {
            if ("بحث".equals(s.title)) researchDone = s.done;
        }
        check(researchDone, "merge subtask done is OR");
        check(
                result.keeper.attachmentNames.contains("خطة.pdf")
                        && result.keeper.attachmentNames.contains("عرض.pptx")
                        && result.keeper.attachmentNames.contains("صور.zip"),
                "merge attachment names union of three copies");
        check(
                result.keeper.notes.contains("ملاحظة أولى")
                        && result.keeper.notes.contains("ملاحظة ثانية")
                        && "تخرج".equals(result.keeper.tags)
                        && result.keeper.priority == 2
                        && "دراسة".equals(result.keeper.category)
                        && "جامعة".equals(result.keeper.project),
                "merge notes/tags/priority/category/project preserved");
        check(
                result.keeper.reminderAt == NOW + DAY
                        && "weekly".equals(result.keeper.recurrence)
                        && result.keeper.recurrenceInterval == 2
                        && "2026-12-25".equals(result.keeper.dueDate),
                "merge nearest reminder/recurrence/due preserved");
        check(
                result.removed.size() == 2
                        && result.removed.get(0).deleted
                        && result.removed.get(1).deleted
                        && result.removed.get(0).reminderAt == 0,
                "removed copies are soft tombstones, not erased");
        boolean removedFieldsKept = false;
        for (Task r : result.removed) {
            if ("k2".equals(r.uuid)) {
                removedFieldsKept =
                        r.focusMinutes == 90
                                && r.subtasks.size() == 2
                                && r.attachmentNames.contains("عرض.pptx");
            }
        }
        check(removedFieldsKept, "tombstone retains fields for restore/undo");
        check(
                k1.sameContent(originals.get(0))
                        && k2.sameContent(originals.get(1))
                        && k3.sameContent(originals.get(2)),
                "merge does not mutate originals");
        result.keeper.subtasks.clear();
        check(
                k1.subtasks.size() == 1 && k2.subtasks.size() == 2,
                "merge result shares no subtask list with originals");

        // تراجع: إعادة اللقطة بطابع أحدث تعيد النسخ كما كانت
        List<Task> restored = new ArrayList<>();
        for (Task t : undoSnapshot) {
            Task copy = t.copy();
            copy.updatedAt = NOW + 1000;
            restored.add(copy);
        }
        check(
                restored.size() == 3
                        && !byUuid(restored, "k1").deleted
                        && !byUuid(restored, "k2").deleted
                        && byUuid(restored, "k2").focusMinutes == 90
                        && byUuid(restored, "k3").subtasks.size() == 1,
                "undo snapshot restores all copies intact");
        check(
                DuplicateLogic.findLikelyDuplicates(restored).size() == 1,
                "after undo group is detectable again (nothing lost)");

        // رفض الدمج غير الآمن
        check(DuplicateLogic.mergeGroup(Arrays.asList(k1), NOW) == null, "merge single refused");
        Task dead = plain("dead", "مشروع التخرج", NOW);
        dead.deleted = true;
        check(
                DuplicateLogic.mergeGroup(Arrays.asList(k1, dead), NOW) == null,
                "merge with only tombstone partner refused");
    }

    // ================= قائمة فحص الجهاز =================

    private static void deviceChecklist() {
        Set<String> titles = new HashSet<>();
        Set<String> bodies = new HashSet<>();
        for (String lang : I18n.LANGUAGES) {
            String title = DeviceChecklistLogic.title(lang);
            String body = DeviceChecklistLogic.body(lang);
            check(title != null && title.trim().length() > 5, "checklist title present: " + lang);
            check(body != null && body.length() > 400, "checklist body substantial: " + lang);
            titles.add(title);
            bodies.add(body);
            for (int i = 1; i <= 6; i++) {
                check(body.contains(i + ")"), "checklist item " + i + " present: " + lang);
            }
        }
        check(
                titles.size() == 6 && bodies.size() == 6,
                "checklist fully distinct in six languages");
        check(
                DeviceChecklistLogic.body("xx").equals(DeviceChecklistLogic.body("ar"))
                        && DeviceChecklistLogic.title(null)
                                .equals(DeviceChecklistLogic.title("ar")),
                "unknown language falls back to arabic");
        check(
                DeviceChecklistLogic.body("en-US").equals(DeviceChecklistLogic.body("en")),
                "regional language code normalized");

        String ar = DeviceChecklistLogic.body("ar");
        for (String word :
                new String[] {
                    "التذكيرات",
                    "توفير الطاقة",
                    "الودجت",
                    "البصمة",
                    "الحظر",
                    "السحب",
                    "الميكروفون",
                    "لقطة"
                }) {
            check(ar.contains(word), "arabic checklist covers: " + word);
        }
        String en = DeviceChecklistLogic.body("en").toLowerCase();
        for (String word :
                new String[] {
                    "reminder",
                    "battery",
                    "widget",
                    "fingerprint",
                    "blocking",
                    "swipe",
                    "microphone",
                    "screenshot"
                }) {
            check(en.contains(word), "english checklist covers: " + word);
        }
    }
}
