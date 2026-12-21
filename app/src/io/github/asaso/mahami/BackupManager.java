package io.github.asaso.mahami;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * نسخة احتياطية محلية (SAF): مهام كاملة بحقول 4.0 + محادثة مساعدي + إعدادات غير حساسة فقط.
 *
 * <p>ضمانات صارمة: لا مفاتيح API، لا PIN ولا تجزئته/ملحه، لا URI مزامنة — الإعدادات تمرّ عبر قائمة
 * سماح (whitelist) في {@link #sanitizeSettings} عند البناء وعند التحليل معاً، فحتى لو حُقنت مفاتيح
 * سرية في ملف وارد لا تُطبَّق ولا تُعاد كتابتها.
 *
 * <p>دوال البناء/التحليل/التنقية خالصة (بلا أندرويد) وقابلة لاختبار JVM؛ دوال SAF/قاعدة البيانات في
 * أسفل الملف.
 */
public final class BackupManager {

    private BackupManager() {}

    private static String tr(Context context, String arabic) {
        return I18n.t(context, arabic);
    }

    private static String tf(Context context, String template, Object... args) {
        return I18n.tf(context, template, args);
    }

    public static final int BACKUP_VERSION = 4;
    private static final int MAX_BYTES = 10 * 1024 * 1024;

    /** إعدادات غير حساسة مسموح بها في النسخة — أي مفتاح آخر يُحذف. */
    private static final Set<String> BOOL_KEYS = new HashSet<>();

    private static final Set<String> INT_KEYS = new HashSet<>();

    static {
        BOOL_KEYS.add("dark_mode");
        BOOL_KEYS.add("haptics");
        BOOL_KEYS.add("pomo_auto_break");
        BOOL_KEYS.add("pomo_auto_work");
        BOOL_KEYS.add("block_enabled");
        INT_KEYS.add("sort_mode");
        INT_KEYS.add("pomo_work");
        INT_KEYS.add("pomo_short");
        INT_KEYS.add("pomo_long");
        INT_KEYS.add("pomo_rounds");
        INT_KEYS.add("daily_goal");
    }

    public static class BackupData {
        public final List<Task> tasks;
        public final List<ChatMessage> chat;

        /** 6.3: إلغاءات طلب رد مساعدي (chat_cancelled) إن وُجدت. */
        public final List<String> chatCancelled;

        public final Map<String, Object> settings;
        public final long exportedAt;
        public final boolean isBackupFile; // kind=backup (مقابل ملف مزامنة عادي)

        BackupData(
                List<Task> tasks,
                List<ChatMessage> chat,
                Map<String, Object> settings,
                long exportedAt,
                boolean isBackupFile) {
            this(tasks, chat, settings, exportedAt, isBackupFile, null);
        }

        BackupData(
                List<Task> tasks,
                List<ChatMessage> chat,
                Map<String, Object> settings,
                long exportedAt,
                boolean isBackupFile,
                List<String> chatCancelled) {
            this.tasks = tasks;
            this.chat = chat;
            this.chatCancelled = SyncJson.capChatCancelled(chatCancelled);
            this.settings = settings;
            this.exportedAt = exportedAt;
            this.isBackupFile = isBackupFile;
        }

        public int visibleTaskCount() {
            int n = 0;
            for (Task t : tasks) if (!t.deleted) n++;
            return n;
        }
    }

    public static class ImportReport {
        public int tasksChanged;
        public int chatAdded;
        public boolean replaced;
        public String message = "";
    }

    // ================= منطق خالص (JVM) =================

    public static String defaultFileName(long epochMs) {
        return "mahami-backup-"
                + new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(epochMs))
                + ".json";
    }

    /**
     * تنقية الإعدادات بقائمة سماح + تقييد قيم. تُستخدم عند التصدير والاستيراد. القيم المقبولة:
     * Boolean / Number / String(language) / List<String>(blocked_packages).
     */
    public static Map<String, Object> sanitizeSettings(Map<String, ?> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw == null) return out;
        for (Map.Entry<String, ?> e : raw.entrySet()) {
            String key = e.getKey();
            Object value = e.getValue();
            if (key == null || value == null) continue;
            if (BOOL_KEYS.contains(key)) {
                Boolean b = asBool(value);
                if (b != null) out.put(key, b);
            } else if (INT_KEYS.contains(key)) {
                Integer n = asInt(value);
                if (n != null) out.put(key, clampInt(key, n));
            } else if ("language".equals(key)) {
                if ("en".equals(value)
                        || "ar".equals(value)
                        || "fr".equals(value)
                        || "es".equals(value)
                        || "tr".equals(value)
                        || "ur".equals(value)) {
                    out.put(key, value);
                }
            } else if ("category_icon_styles".equals(key) && value instanceof String) {
                String json = ((String) value).trim();
                if (json.length() <= 200000) {
                    // تنقية بمنطق الأنماط نفسه: التالف يُسقط
                    // عنصرياً ولا يدخل النسخة كما هو أبداً.
                    Map<String, CategoryIconLogic.Style> styles =
                            CategoryIconLogic.stylesFromJson(json).styles;
                    if (!styles.isEmpty()) {
                        out.put(key, CategoryIconLogic.stylesToJson(styles));
                    }
                }
            } else if ("blocked_packages".equals(key) && value instanceof List) {
                List<String> pkgs = new ArrayList<>();
                for (Object item : (List<?>) value) {
                    if (item instanceof String) {
                        String pkg = ((String) item).trim();
                        if (pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
                                && !pkgs.contains(pkg)) {
                            pkgs.add(pkg);
                        }
                    }
                    if (pkgs.size() >= 200) break;
                }
                out.put(key, pkgs);
            }
            // أي مفتاح آخر (api_key/pin/sync_uri/...) يُسقَط بصمت وبلا استثناء.
        }
        return out;
    }

    private static Boolean asBool(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).doubleValue() != 0;
        if (v instanceof String) {
            String s = ((String) v).trim();
            if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        }
        return null;
    }

    private static Integer asInt(Object v) {
        if (v instanceof Number) return (int) Math.round(((Number) v).doubleValue());
        if (v instanceof String) {
            try {
                return Integer.valueOf(((String) v).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static int clampInt(String key, int n) {
        if ("sort_mode".equals(key)) return clamp(n, 0, 4);
        if ("pomo_work".equals(key)) return clamp(n, 1, 240);
        if ("pomo_short".equals(key) || "pomo_long".equals(key)) return clamp(n, 1, 120);
        if ("pomo_rounds".equals(key)) return clamp(n, 1, 12);
        if ("daily_goal".equals(key)) return clamp(n, 5, 1440);
        return n;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** بناء JSON النسخة الاحتياطية من مهام + محادثة + إعدادات (تُنقّى هنا). */
    public static String buildBackupJson(
            List<Task> tasks, List<ChatMessage> chat, Map<String, ?> settings, long exportedAt) {
        return buildBackupJson(tasks, chat, settings, exportedAt, null);
    }

    public static String buildBackupJson(
            List<Task> tasks,
            List<ChatMessage> chat,
            Map<String, ?> settings,
            long exportedAt,
            List<String> chatCancelled) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"app\": \"mahami\",\n");
        sb.append("  \"kind\": \"backup\",\n");
        sb.append("  \"version\": ").append(BACKUP_VERSION).append(",\n");
        sb.append("  \"exported_at\": ").append(exportedAt).append(",\n");
        sb.append("  \"tasks\": [");
        // مهمة بلا uuid لا تُسقط صامتاً من النسخة: SyncJson.merge
        // ينهار الصفوف بلا معرّف، فتأخذ نسختها معرّفاً جديداً هنا
        // (دون لمس أصل المستدعي). مسار التطبيق يصلح الهوية في
        // القاعدة قبل التصدير أصلاً؛ هذا دفاع أخير ضد فقدان صامت.
        List<Task> identified = new ArrayList<>();
        if (tasks != null) {
            for (Task task : tasks) {
                if (task == null) continue;
                Task copy = task.copy();
                if (copy.uuid == null || copy.uuid.trim().isEmpty()) {
                    copy.uuid = UUID.randomUUID().toString();
                }
                identified.add(copy);
            }
        }
        List<Task> safeTasks = SyncJson.merge(identified, null);
        for (int i = 0; i < safeTasks.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\n    ").append(taskToJson(safeTasks.get(i)));
        }
        if (!safeTasks.isEmpty()) sb.append("\n  ");
        sb.append("]");
        if (chat != null && !chat.isEmpty()) {
            List<ChatMessage> capped = SyncJson.capChat(chat);
            sb.append(",\n  \"chat\": [");
            for (int i = 0; i < capped.size(); i++) {
                ChatMessage m = capped.get(i);
                if (i > 0) sb.append(",");
                sb.append("\n    {\"id\": ").append(SyncJson.quote(m.uuid));
                sb.append(", \"role\": ")
                        .append(SyncJson.quote("user".equals(m.role) ? "user" : "muse"));
                sb.append(", \"text\": ").append(SyncJson.quote(m.text == null ? "" : m.text));
                sb.append(", \"created_at\": ").append(m.createdAt).append("}");
            }
            sb.append("\n  ]");
        }
        List<String> cancelled = SyncJson.capChatCancelled(chatCancelled);
        if (!cancelled.isEmpty()) {
            sb.append(",\n  \"chat_cancelled\": [");
            for (int i = 0; i < cancelled.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(SyncJson.quote(cancelled.get(i)));
            }
            sb.append("]");
        }
        Map<String, Object> clean = sanitizeSettings(settings);
        sb.append(",\n  \"settings\": {");
        boolean first = true;
        for (Map.Entry<String, Object> e : clean.entrySet()) {
            if (!first) sb.append(",");
            first = false;
            sb.append("\n    ").append(SyncJson.quote(e.getKey())).append(": ");
            Object v = e.getValue();
            if (v instanceof List) {
                sb.append("[");
                List<?> list = (List<?>) v;
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(SyncJson.quote(String.valueOf(list.get(i))));
                }
                sb.append("]");
            } else if (v instanceof String) {
                sb.append(SyncJson.quote((String) v));
            } else {
                sb.append(v); // Boolean / Integer
            }
        }
        if (!clean.isEmpty()) sb.append("\n  ");
        sb.append("}\n}\n");
        return sb.toString();
    }

    /** مهمة بحقول 4.0 كاملة (تشمل completed_at الذي لا يحمله ملف المزامنة). */
    private static String taskToJson(Task t) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\": ").append(SyncJson.quote(t.uuid));
        sb.append(", \"title\": ").append(SyncJson.quote(t.title == null ? "" : t.title));
        sb.append(", \"notes\": ").append(SyncJson.quote(t.notes == null ? "" : t.notes));
        sb.append(", \"priority\": ").append(t.priority);
        sb.append(", \"due_date\": ")
                .append(t.dueDate == null ? "null" : SyncJson.quote(t.dueDate));
        sb.append(", \"completed\": ").append(t.done);
        sb.append(", \"deleted\": ").append(t.deleted);
        sb.append(", \"focus_minutes\": ").append(t.focusMinutes);
        sb.append(", \"created_at\": ").append(t.createdAt);
        sb.append(", \"updated_at\": ").append(t.updatedAt);
        sb.append(", \"completed_at\": ").append(t.completedAt);
        if (t.reminderAt > 0) sb.append(", \"reminder_at\": ").append(t.reminderAt);
        if (t.reminderAdvanceMinutes >= 0) {
            sb.append(", \"reminder_advance_minutes\": ")
                    .append(ReminderTimingLogic.sanitizeTaskAdvance(t.reminderAdvanceMinutes));
        }
        if (t.isRecurring()) {
            sb.append(", \"recurrence\": ").append(SyncJson.quote(t.recurrence));
            sb.append(", \"recurrence_interval\": ").append(Math.max(1, t.recurrenceInterval));
        }
        if (t.category != null && !t.category.trim().isEmpty())
            sb.append(", \"category\": ").append(SyncJson.quote(t.category.trim()));
        if (t.tags != null && !t.tags.trim().isEmpty())
            sb.append(", \"tags\": ").append(SyncJson.quote(t.tags.trim()));
        if (t.sortOrder != 0) sb.append(", \"sort_order\": ").append(t.sortOrder);
        // كانا يضيعان من النسخة الاحتياطية رغم قراءتهما عند الاستيراد
        if (t.project != null && !t.project.trim().isEmpty())
            sb.append(", \"project\": ").append(SyncJson.quote(t.project.trim()));
        if (t.attachmentNames != null && !t.attachmentNames.trim().isEmpty())
            sb.append(", \"attachment_names\": ").append(SyncJson.quote(t.attachmentNames.trim()));
        if (t.subtasks != null && !t.subtasks.isEmpty()) {
            sb.append(", \"subtasks\": [");
            for (int j = 0; j < t.subtasks.size(); j++) {
                Task.Subtask sub = t.subtasks.get(j);
                if (j > 0) sb.append(", ");
                sb.append("{\"id\": ").append(SyncJson.quote(sub.id == null ? "" : sub.id));
                sb.append(", \"title\": ")
                        .append(SyncJson.quote(sub.title == null ? "" : sub.title));
                sb.append(", \"done\": ").append(sub.done).append("}");
            }
            sb.append("]");
        }
        return sb.append("}").toString();
    }

    /**
     * تحليل نسخة احتياطية والتحقق منها. يقبل أيضاً ملف مزامنة عادياً (tasks/chat بلا settings) حتى
     * لا يعلق المستخدم. يرمي IllegalArgumentException برسالة عربية عند أي خلل، دون لمس البيانات.
     */
    public static BackupData parseBackup(String text, long now) {
        return parseBackup(text, now, "ar");
    }

    public static BackupData parseBackup(String text, long now, String lang) {
        SyncJson.SyncData data = SyncJson.parseSync(text, now, lang); // يتحقق من المهام
        String json = SyncJson.extractJson(text);
        Map<String, Object> settings = new LinkedHashMap<>();
        long exportedAt = now;
        boolean isBackup = false;
        if (json != null) {
            Object root = new SyncJson.Parser(json, lang).parse();
            if (root instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) root;
                isBackup = "backup".equals(map.get("kind"));
                Object at = map.get("exported_at");
                if (at instanceof Number && ((Number) at).longValue() > 0) {
                    exportedAt = ((Number) at).longValue();
                }
                Object settingsObj = map.get("settings");
                if (settingsObj instanceof Map) {
                    Map<String, Object> raw = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : ((Map<?, ?>) settingsObj).entrySet()) {
                        if (e.getKey() instanceof String) {
                            raw.put((String) e.getKey(), e.getValue());
                        }
                    }
                    settings = sanitizeSettings(raw);
                }
                overlayCompletedAt(map, data.tasks);
            }
        }
        // صفوف مكررة بنفس uuid في ملف وارد (يدوي/تالف) تنهار
        // للأحدث بقاعدة الدمج نفسها قبل المعاينة والاستبدال؛
        // بلا هذا كان الاستبدال يبقي أول صف ويُسقط الأحدث صامتاً
        // على فهرس uuid الفريد. المحادثة كذلك باتحاد المعرّفات.
        List<Task> dedupedTasks = SyncJson.merge(data.tasks, null);
        List<ChatMessage> dedupedChat = SyncJson.mergeChat(null, data.chat);
        return new BackupData(
                dedupedTasks, dedupedChat, settings, exportedAt, isBackup, data.chatCancelled);
    }

    /** SyncJson لا يقرأ completed_at؛ نستعيده من النص الخام حسب uuid. */
    private static void overlayCompletedAt(Map<?, ?> root, List<Task> tasks) {
        Object tasksObj = root.get("tasks");
        if (!(tasksObj instanceof List)) return;
        Map<String, Long> byId = new LinkedHashMap<>();
        for (Object item : (List<?>) tasksObj) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) item;
            Object id = m.get("id");
            Object completedAt = m.get("completed_at");
            if (id instanceof String && completedAt instanceof Number) {
                byId.put((String) id, ((Number) completedAt).longValue());
            }
        }
        for (Task t : tasks) {
            Long v = byId.get(t.uuid);
            if (v != null && v > 0) t.completedAt = v;
        }
    }

    /** فحص دفاعي: هل يحوي النص مفاتيح سرية معروفة؟ (للاختبارات والتحذير) */
    public static boolean containsSecretKeys(String json) {
        if (json == null) return false;
        String lower = json.toLowerCase(Locale.US);
        String[] needles = {
            "\"api_key\"", "\"apikey\"", "\"pin\"", "\"lock_pin",
            "\"salt\"", "\"sync_uri\"", "\"token\"", "\"password\"",
            "\"secret\"", "content://"
        };
        for (String needle : needles) {
            if (lower.contains(needle)) return true;
        }
        return false;
    }

    // ================= أندرويد: إعدادات/قاعدة بيانات =================

    /** جمع الإعدادات غير الحساسة الحالية (لا مفاتيح، لا PIN، لا URI). */
    public static Map<String, Object> collectSettings(Context context) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("dark_mode", AppPrefs.isDark(context));
        map.put("language", AppPrefs.language(context));
        map.put("sort_mode", AppPrefs.sortMode(context));
        map.put("haptics", AppPrefs.haptics(context));
        PomodoroLogic.Settings pomo = AppPrefs.pomodoroSettings(context);
        map.put("pomo_work", pomo.workMinutes);
        map.put("pomo_short", pomo.shortBreakMinutes);
        map.put("pomo_long", pomo.longBreakMinutes);
        map.put("pomo_rounds", pomo.roundsBeforeLong);
        map.put("pomo_auto_break", pomo.autoStartBreak);
        map.put("pomo_auto_work", pomo.autoStartWork);
        map.put("daily_goal", AppPrefs.dailyGoalMinutes(context));
        map.put("block_enabled", AppPrefs.blockEnabled(context));
        map.put("blocked_packages", new ArrayList<>(AppPrefs.blockedPackages(context)));
        Map<String, CategoryIconLogic.Style> iconStyles = AgentStore.iconStyles(context);
        if (!iconStyles.isEmpty()) {
            map.put("category_icon_styles", CategoryIconLogic.stylesToJson(iconStyles));
        }
        return sanitizeSettings(map);
    }

    /**
     * تطبيق إعدادات واردة (منقّاة سلفاً) دون لمس القفل/المفاتيح/الربط. يعيد عدد إعدادات
     * الحظر/المؤقّت التي رفضها قفل التعديل الصارم (6.13-beta) فلا يكون الاستيراد تجاوزاً له.
     */
    public static int applySettings(Context context, Map<String, Object> settings) {
        if (settings == null || settings.isEmpty()) return 0;
        int skippedLocked = 0;
        PomodoroLogic.Settings pomo = AppPrefs.pomodoroSettings(context);
        boolean pomoTouched = false;
        for (Map.Entry<String, Object> e : settings.entrySet()) {
            String key = e.getKey();
            Object v = e.getValue();
            if ("dark_mode".equals(key)) AppPrefs.setDark(context, (Boolean) v);
            else if ("language".equals(key)) AppPrefs.setLanguage(context, (String) v);
            else if ("sort_mode".equals(key)) AppPrefs.setSortMode(context, (Integer) v);
            else if ("haptics".equals(key)) AppPrefs.setHaptics(context, (Boolean) v);
            else if ("daily_goal".equals(key)) AppPrefs.setDailyGoalMinutes(context, (Integer) v);
            else if ("block_enabled".equals(key)) {
                if (!AppPrefs.setBlockEnabled(context, (Boolean) v)) {
                    skippedLocked++;
                }
            } else if ("blocked_packages".equals(key) && v instanceof List) {
                Set<String> pkgs = new HashSet<>();
                for (Object item : (List<?>) v) pkgs.add(String.valueOf(item));
                if (!AppPrefs.setBlockedPackages(context, pkgs)) {
                    skippedLocked++;
                }
            } else if ("pomo_work".equals(key)) {
                pomo.workMinutes = (Integer) v;
                pomoTouched = true;
            } else if ("pomo_short".equals(key)) {
                pomo.shortBreakMinutes = (Integer) v;
                pomoTouched = true;
            } else if ("pomo_long".equals(key)) {
                pomo.longBreakMinutes = (Integer) v;
                pomoTouched = true;
            } else if ("pomo_rounds".equals(key)) {
                pomo.roundsBeforeLong = (Integer) v;
                pomoTouched = true;
            } else if ("pomo_auto_break".equals(key)) {
                pomo.autoStartBreak = (Boolean) v;
                pomoTouched = true;
            } else if ("pomo_auto_work".equals(key)) {
                pomo.autoStartWork = (Boolean) v;
                pomoTouched = true;
            } else if ("category_icon_styles".equals(key) && v instanceof String) {
                Map<String, CategoryIconLogic.Style> incoming =
                        CategoryIconLogic.stylesFromJson((String) v).styles;
                if (!incoming.isEmpty()) {
                    AgentStore.saveIconStyles(
                            context,
                            CategoryIconLogic.mergeStyles(
                                    AgentStore.iconStyles(context), incoming));
                }
            }
        }
        if (pomoTouched && !AppPrefs.setPomodoroSettings(context, pomo)) {
            skippedLocked++;
        }
        return skippedLocked;
    }

    /**
     * فحص سلامة ذاتي: يبني نسخة احتياطية من البيانات الحالية ويعيد قراءتها ويتحقق من تطابق عدد
     * المهام وغياب الأسرار، دون كتابة أي ملف أو تغيير أي بيانات.
     */
    public static String healthCheck(Context context) {
        TaskDb db = new TaskDb(context);
        int taskCount;
        try {
            taskCount = db.getAllForSync().size();
        } finally {
            db.close();
        }
        String json = exportJson(context);
        BackupData parsed = parseBackup(json, System.currentTimeMillis());
        boolean ok =
                parsed != null && parsed.tasks.size() == taskCount && !containsSecretKeys(json);
        return (ok ? "✓ " : "✗ ")
                + "المهام: "
                + taskCount
                + "\n"
                + (parsed != null && parsed.tasks.size() == taskCount ? "✓" : "✗")
                + " النسخة الاحتياطية تُبنى وتُقرأ كاملة"
                + "\n"
                + (!containsSecretKeys(json) ? "✓" : "✗")
                + " لا مفاتيح أو أسرار في النسخة"
                + "\nحجم النسخة: "
                + Math.max(1, json.length() / 1024)
                + " كيلوبايت";
    }

    public static String exportJson(Context context) {
        TaskDb db = new TaskDb(context);
        try {
            db.repairMissingIdentity(System.currentTimeMillis());
            return buildBackupJson(
                    db.getAllForSync(),
                    db.chatFor("claude", SyncJson.CHAT_CAP),
                    collectSettings(context),
                    System.currentTimeMillis(),
                    SyncJson.mergeChatCancelled(
                            AppPrefs.chatCancelledIds(context), db.cancelledChatIds()));
        } finally {
            db.close();
        }
    }

    /**
     * تطبيق استيراد: دمج (الأحدث يفوز + اتحاد محادثة) أو استبدال كامل. يُستدعى من خيط خلفي. بعده
     * تحديث التذكيرات/الودجت وتعليم المزامنة.
     */
    public static ImportReport applyImport(Context context, BackupData data, boolean replace) {
        ImportReport report = new ImportReport();
        report.replaced = replace;
        TaskDb db = new TaskDb(context);
        try {
            if (replace) {
                db.replaceAllTasks(data.tasks);
                report.tasksChanged = data.tasks.size();
                db.clearChat("claude");
                int added = 0;
                for (ChatMessage m : data.chat) {
                    m.provider = "claude";
                    m.read = true;
                    if (data.chatCancelled.contains(m.uuid)) {
                        m.cancelled = true;
                    }
                    db.insertChat(m);
                    added++;
                }
                report.chatAdded = added;
            } else {
                List<Task> local = db.getAllForSync();
                List<Task> merged = SyncJson.merge(local, data.tasks);
                report.tasksChanged = SyncJson.countChanges(local, merged);
                // نحتاج كتابة completed_at أيضاً حتى لو لم يتغيّر المحتوى الظاهر.
                for (Task t : merged) db.upsertFromSync(t);
                report.chatAdded = db.mergeAssistantChat(data.chat, data.chatCancelled);
            }
        } finally {
            db.close();
        }
        AppPrefs.setChatCancelledIds(
                context,
                SyncJson.mergeChatCancelled(
                        AppPrefs.chatCancelledIds(context), data.chatCancelled));
        int skippedLocked = applySettings(context, data.settings);
        TaskActions.refreshSystem(context);
        SyncManager.markDirty(context);
        report.message =
                replace
                        ? tf(
                                context,
                                "تم الاستبدال: %s مهمة و%s رسالة محادثة",
                                data.visibleTaskCount(),
                                data.chat.size())
                        : tf(
                                context,
                                "تم الدمج: تغيّرت %s مهمة وأُضيفت %s رسالة محادثة",
                                report.tasksChanged,
                                report.chatAdded);
        if (skippedLocked > 0) {
            report.message +=
                    tr(
                            context,
                            ". لم تُطبَّق إعدادات الحظر/المؤقّت من الملف لأن الوضع الصارم يقفل"
                                + " التعديل حتى تنتهي مرحلة التركيز");
        }
        return report;
    }

    // ================= أندرويد: SAF وواجهة =================

    public interface Callback {
        void onResult(boolean success, String message);
    }

    public static void launchExport(Activity activity, int requestCode) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, defaultFileName(System.currentTimeMillis()));
        try {
            activity.startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            Toast.makeText(
                            activity,
                            tr(activity, "لا يوجد تطبيق ملفات متاح لحفظ النسخة"),
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    public static void launchImport(Activity activity, int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(
                Intent.EXTRA_MIME_TYPES,
                new String[] {"application/json", "text/plain", "application/octet-stream"});
        try {
            activity.startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            Toast.makeText(
                            activity,
                            tr(activity, "لا يوجد تطبيق ملفات متاح لاختيار النسخة"),
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    /** كتابة النسخة إلى URI مختار (خيط خلفي) ثم رد على الخيط الرئيسي. */
    public static void exportToUriAsync(
            final Context context, final Uri uri, final Callback callback) {
        final Context app = context.getApplicationContext();
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    String json = exportJson(app);
                                    OutputStream out =
                                            app.getContentResolver().openOutputStream(uri, "wt");
                                    if (out == null)
                                        throw new IllegalStateException(
                                                tr(app, "تعذّر فتح الملف للكتابة"));
                                    try {
                                        out.write(json.getBytes(StandardCharsets.UTF_8));
                                        out.flush();
                                    } finally {
                                        out.close();
                                    }
                                    deliver(
                                            callback,
                                            true,
                                            tr(
                                                    app,
                                                    "حُفظت النسخة الاحتياطية (بلا مفاتيح API ولا"
                                                        + " رقم قفل)"));
                                } catch (Exception e) {
                                    deliver(
                                            callback,
                                            false,
                                            tf(app, "تعذّر حفظ النسخة: %s", safeMessage(e)));
                                }
                            }
                        })
                .start();
    }

    /** قراءة وتحليل ملف وارد (خيط خلفي) ثم معاينة على الخيط الرئيسي. */
    public static void readAndPreviewAsync(
            final BaseActivity activity, final Uri uri, final Runnable onApplied) {
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                String error = null;
                                BackupData data = null;
                                try {
                                    String text = readText(activity, uri);
                                    data =
                                            parseBackup(
                                                    text,
                                                    System.currentTimeMillis(),
                                                    AppPrefs.language(activity));
                                } catch (IllegalArgumentException e) {
                                    error = e.getMessage();
                                } catch (Exception e) {
                                    error = tf(activity, "تعذّرت قراءة الملف: %s", safeMessage(e));
                                }
                                final String finalError = error;
                                final BackupData finalData = data;
                                new Handler(Looper.getMainLooper())
                                        .post(
                                                new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        if (activity.isFinishing()) return;
                                                        if (finalData == null) {
                                                            Toast.makeText(
                                                                            activity,
                                                                            finalError == null
                                                                                    ? tr(
                                                                                            activity,
                                                                                            "ملف غير"
                                                                                                + " صالح")
                                                                                    : finalError,
                                                                            Toast.LENGTH_LONG)
                                                                    .show();
                                                        } else {
                                                            showImportPreview(
                                                                    activity, finalData, onApplied);
                                                        }
                                                    }
                                                });
                            }
                        })
                .start();
    }

    private static String readText(Context context, Uri uri) throws Exception {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) throw new IllegalStateException(tr(context, "تعذّر فتح الملف"));
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_BYTES) {
                    throw new IllegalArgumentException(
                            tr(context, "الملف أكبر من الحد المسموح (10MB)"));
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }

    /** معاينة قبل أي تغيير: دمج أو استبدال (بتأكيد صريح) أو إلغاء. */
    public static void showImportPreview(
            final BaseActivity activity, final BackupData data, final Runnable onApplied) {
        String lang = AppPrefs.language(activity);
        String pattern =
                "ar".equals(lang) || "ur".equals(lang)
                        ? "EEEE، d MMMM yyyy، HH:mm"
                        : "EEEE, d MMMM yyyy, HH:mm";
        String when =
                new SimpleDateFormat(pattern, I18n.localeFor(lang))
                        .format(new Date(data.exportedAt));
        StringBuilder msg = new StringBuilder();
        msg.append(
                tr(
                        activity,
                        data.isBackupFile ? "نسخة احتياطية من «مهامي»" : "ملف بيانات «مهامي»"));
        msg.append("\n").append(tf(activity, "تاريخ النسخة: %s", when));
        int deleted = data.tasks.size() - data.visibleTaskCount();
        msg.append("\n")
                .append(
                        deleted > 0
                                ? tf(
                                        activity,
                                        "المهام: %s (+%s محذوفة)",
                                        data.visibleTaskCount(),
                                        deleted)
                                : tf(activity, "المهام: %s", data.visibleTaskCount()));
        msg.append("\n").append(tf(activity, "رسائل محادثة قديمة محفوظة: %s", data.chat.size()));
        if (!data.settings.isEmpty()) {
            msg.append("\n")
                    .append(
                            tf(
                                    activity,
                                    "إعدادات غير حساسة: %s (مظهر/لغة/فرز/بومودورو/حظر)",
                                    data.settings.size()));
        }
        msg.append("\n\n")
                .append(
                        tr(
                                activity,
                                "«دمج» يبقي مهامك الحالية ويدمج الوارد (الأحدث يفوز). «استبدال»"
                                    + " يمحو المهام والمحادثة الحالية ويضع النسخة مكانها. لا تحوي"
                                    + " النسخة مفاتيح API ولا رقم قفل في أي حال."));
        new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(tr(activity, "معاينة الاستيراد"))
                .setMessage(msg.toString())
                .setPositiveButton(
                        tr(activity, "دمج"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                applyImportAsync(activity, data, false, onApplied);
                            }
                        })
                .setNeutralButton(
                        tr(activity, "استبدال…"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                confirmReplace(activity, data, onApplied);
                            }
                        })
                .setNegativeButton(tr(activity, "إلغاء"), null)
                .show();
    }

    private static void confirmReplace(
            final BaseActivity activity, final BackupData data, final Runnable onApplied) {
        new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(tr(activity, "استبدال كامل؟"))
                .setMessage(
                        tf(
                                activity,
                                "ستُحذف كل مهامك وسجلات محادثتك الحالية على هذا الجهاز وتحلّ النسخة"
                                    + " المستوردة مكانها (%s مهمة). إن كان الربط مع Drive قائماً"
                                    + " فستُزامَن النتيجة إليه. لا يمكن التراجع. متابعة؟",
                                data.visibleTaskCount()))
                .setPositiveButton(
                        tr(activity, "نعم، استبدل"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                applyImportAsync(activity, data, true, onApplied);
                            }
                        })
                .setNegativeButton(tr(activity, "إلغاء"), null)
                .show();
    }

    private static void applyImportAsync(
            final BaseActivity activity,
            final BackupData data,
            final boolean replace,
            final Runnable onApplied) {
        Toast.makeText(activity, tr(activity, "جارٍ الاستيراد…"), Toast.LENGTH_SHORT).show();
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                String message;
                                boolean ok;
                                try {
                                    ImportReport report = applyImport(activity, data, replace);
                                    message = report.message;
                                    ok = true;
                                } catch (Exception e) {
                                    message = tf(activity, "تعذّر الاستيراد: %s", safeMessage(e));
                                    ok = false;
                                }
                                final String finalMessage = message;
                                final boolean finalOk = ok;
                                new Handler(Looper.getMainLooper())
                                        .post(
                                                new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        if (activity.isFinishing()) return;
                                                        Toast.makeText(
                                                                        activity,
                                                                        finalMessage,
                                                                        finalOk
                                                                                ? Toast.LENGTH_LONG
                                                                                : Toast.LENGTH_LONG)
                                                                .show();
                                                        if (finalOk) {
                                                            // مزامنة فورية إن كان الربط قائماً
                                                            // (وإلا علامة انتظار).
                                                            if (SyncManager.isLinked(activity)) {
                                                                SyncManager.syncNowAsync(
                                                                        activity,
                                                                        new SyncManager.Callback() {
                                                                            @Override
                                                                            public void onResult(
                                                                                    boolean success,
                                                                                    String msg,
                                                                                    int changed) {
                                                                                if (!activity
                                                                                        .isFinishing()) {
                                                                                    Toast.makeText(
                                                                                                    activity,
                                                                                                    msg,
                                                                                                    Toast
                                                                                                            .LENGTH_SHORT)
                                                                                            .show();
                                                                                }
                                                                                if (onApplied
                                                                                        != null)
                                                                                    onApplied.run();
                                                                            }
                                                                        });
                                                            } else if (onApplied != null) {
                                                                onApplied.run();
                                                            }
                                                        }
                                                    }
                                                });
                            }
                        })
                .start();
    }

    private static void deliver(final Callback callback, final boolean ok, final String message) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper())
                .post(
                        new Runnable() {
                            @Override
                            public void run() {
                                callback.onResult(ok, message);
                            }
                        });
    }

    private static String safeMessage(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
}
