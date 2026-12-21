package io.github.asaso.mahami;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * جسر عام لأي تطبيق مهام (6.12-beta): استيراد/تصدير JSON وCSV وMarkdown بمنطق خالص قابل للاختبار
 * على JVM. الملفات عبر SAF والمشاركة في {@link TaskBridgeManager} والواجهة في {@link TaskBridgeUi}.
 *
 * <p>قواعد أمان ثابتة: - لا حذف صامت أبداً: غياب مهمة محلية من الملف لا يحذفها؛ الحذف ينتقل فقط
 * بسجل tombstone صريح (deleted=true في JSON «مهامي») ويظهر في المعاينة قبل الدمج. - معاينة قبل
 * الدمج دائماً (جديدة/ستُحدّث/بلا تغيير/محذوفة واردة) وتراجع من خطوة واحدة بعد الاستيراد. - سقوف
 * حجم وعدد وطول، ورفض الثنائي/المضغوط/المتحكمات، وتحييد حقن صيغ CSV عند التصدير. - مطابقة بالمعرّف
 * إن وُجد، وإلا معرّف حتمي من العنوان+الاستحقاق حتى لا تتكرر المهام عند إعادة استيراد الملف نفسه. -
 * وارد بلا طابع تحديث لا يطغى على تعديل محلي: يضيف الجديد ويكمل الحقول الفارغة وحالة الإكمال فقط.
 * وارد بطابع أحدث يفوز.
 */
public final class TaskBridgeLogic {

    private TaskBridgeLogic() {}

    public static final int FORMAT_JSON = 0;
    public static final int FORMAT_CSV = 1;
    public static final int FORMAT_MARKDOWN = 2;

    public static final int MAX_IMPORT_BYTES = 5 * 1024 * 1024;
    public static final int MAX_IMPORT_TASKS = 5000;
    public static final int MAX_TITLE_CHARS = 2000;
    public static final int MAX_NOTES_CHARS = 20000;

    /** حد مشاركة النص عبر Intent (Binder)؛ الأكبر يُحفظ ملفاً عبر SAF. */
    public static final int MAX_SHARE_CHARS = 200000;

    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String f(String lang, String template, Object... args) {
        return AgentActionFormat.f(lang, template, args);
    }

    public static String formatName(int format) {
        return format == FORMAT_JSON ? "JSON" : format == FORMAT_CSV ? "CSV" : "Markdown";
    }

    public static String fileNameFor(int format, long epochMs) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US);
        String day = f.format(new java.util.Date(epochMs));
        return "mahami-tasks-"
                + day
                + (format == FORMAT_JSON ? ".json" : format == FORMAT_CSV ? ".csv" : ".md");
    }

    public static String mimeFor(int format) {
        return format == FORMAT_JSON
                ? "application/json"
                : format == FORMAT_CSV ? "text/csv" : "text/markdown";
    }

    /** تخمين الصيغة من اسم الملف/المحتوى عند الاستيراد. */
    public static int detectFormat(String fileName, String content) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.US);
        if (name.endsWith(".json")) return FORMAT_JSON;
        if (name.endsWith(".csv") || name.endsWith(".tsv")) return FORMAT_CSV;
        if (name.endsWith(".md") || name.endsWith(".markdown") || name.endsWith(".txt"))
            return FORMAT_MARKDOWN;
        String head = content == null ? "" : content.trim();
        if (head.startsWith("{") || head.startsWith("[")) return FORMAT_JSON;
        String firstLine = head.split("\n", 2)[0].toLowerCase(Locale.US);
        if (firstLine.contains("title")
                && (firstLine.contains(",")
                        || firstLine.contains(";")
                        || firstLine.contains("\t"))) {
            return FORMAT_CSV;
        }
        return FORMAT_MARKDOWN;
    }

    // ================= فحص أمان المحتوى =================

    /** يرفض المحتوى الخطر/الضخم قبل أي تحليل. يعيد رسالة عربية أو null إن كان مقبولاً للتحليل. */
    public static String contentErrorAr(byte[] bytes) {
        return contentError(bytes, "ar");
    }

    public static String contentError(byte[] bytes, String lang) {
        if (bytes == null || bytes.length == 0) return tr(lang, "الملف فارغ");
        if (bytes.length > MAX_IMPORT_BYTES) {
            return tr(lang, "الملف أكبر من الحد المسموح (5 ميغابايت). قسّمه أو صدّر جزءاً منه");
        }
        // توقيعات ثنائية/مضغوطة معروفة: ZIP/JAR/APK وGZIP وPDF وصور
        if (bytes.length >= 4
                && bytes[0] == 'P'
                && bytes[1] == 'K'
                && bytes[2] == 3
                && bytes[3] == 4) {
            return tr(
                    lang,
                    "هذا ملف مضغوط (ZIP) لا ملف مهام نصي. فكّ ضغطه أولاً واختر ملف JSON أو CSV أو"
                        + " Markdown داخله");
        }
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0x1f && (bytes[1] & 0xff) == 0x8b) {
            return tr(lang, "هذا ملف مضغوط (GZIP) لا ملف مهام نصي");
        }
        if (bytes.length >= 4
                && bytes[0] == '%'
                && bytes[1] == 'P'
                && bytes[2] == 'D'
                && bytes[3] == 'F') {
            return tr(lang, "هذا ملف PDF؛ الجسر يستورد JSON أو CSV أو Markdown فقط");
        }
        int controls = 0;
        int sample = Math.min(bytes.length, 65536);
        for (int i = 0; i < sample; i++) {
            int b = bytes[i] & 0xff;
            if (b == 0) {
                return tr(lang, "الملف يبدو ثنائياً (يحوي بايتات صفرية) لا نص مهام");
            }
            if (b < 0x20 && b != '\n' && b != '\r' && b != '\t') controls++;
        }
        if (controls > sample / 100 + 4) {
            return tr(lang, "الملف يبدو ثنائياً أو تالفاً (رموز تحكم كثيرة)");
        }
        return null;
    }

    /** فك ترميز UTF-8 مع إزالة BOM. */
    public static String decodeUtf8(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        return text;
    }

    /** تنظيف نص وارد: إزالة رموز التحكم (عدا سطر/تاب) وقصّ الطول. */
    public static String sanitize(String text, int maxChars) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(text.length(), maxChars));
        for (int i = 0; i < text.length() && sb.length() < maxChars; i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\t') sb.append(c);
            else if (c == '\r') {
                /* يُبتلع؛ \n يكفي */
            } else if (c >= 0x20 && c != 0x7f) sb.append(c);
        }
        return sb.toString();
    }

    // ================= نتيجة تحليل وارد =================

    public static final class ImportData {
        public final List<Task> tasks = new ArrayList<>();

        /** هل حملت المهام طوابع تحديث صريحة؟ (يقرر قاعدة الدمج) */
        public boolean hasExplicitTimestamps;

        public int skippedRows;
        public int duplicateRows;
        public String sourceLabel = "";
    }

    /**
     * تحليل محتوى وارد بأي صيغة. يرمي IllegalArgumentException برسالة عربية عند خلل بنيوي، دون لمس
     * أي بيانات محلية.
     */
    public static ImportData parseImport(int format, String content, long now) {
        return parseImport(format, content, now, "ar");
    }

    public static ImportData parseImport(int format, String content, long now, String lang) {
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "الملف فارغ"));
        }
        if (content.length() > MAX_IMPORT_BYTES) {
            throw new IllegalArgumentException(
                    tr(lang, "المحتوى أطول من الحد المسموح (5 ميغابايت)"));
        }
        ImportData data;
        if (format == FORMAT_JSON) data = parseJsonImport(content, now, lang);
        else if (format == FORMAT_CSV) data = parseCsvImport(content, now, lang);
        else data = parseMarkdownImport(content, now, lang);
        if (data.tasks.size() > MAX_IMPORT_TASKS) {
            throw new IllegalArgumentException(
                    f(
                            lang,
                            "عدد المهام في الملف كبير جداً (%s)؛ الحد %s",
                            data.tasks.size(),
                            MAX_IMPORT_TASKS));
        }
        // انهيار المكررات داخل الملف نفسه: الأحدث يفوز
        Map<String, Task> byUuid = new LinkedHashMap<>();
        for (Task t : data.tasks) {
            Task existing = byUuid.get(t.uuid);
            if (existing == null) {
                byUuid.put(t.uuid, t);
            } else {
                data.duplicateRows++;
                if (t.updatedAt >= existing.updatedAt) byUuid.put(t.uuid, t);
            }
        }
        data.tasks.clear();
        data.tasks.addAll(byUuid.values());
        return data;
    }

    /** معرّف حتمي لمهمة واردة بلا معرّف: إعادة الاستيراد لا تكرّر. */
    public static String deterministicUuid(String title, String dueDate, long createdAt) {
        String seed =
                "mahami-bridge|"
                        + (title == null ? "" : title.trim())
                        + "|"
                        + (dueDate == null ? "" : dueDate)
                        + "|"
                        + (createdAt > 0 ? createdAt : 0);
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static Task baseTask(String id, String title, long now) {
        Task t = new Task();
        t.title = sanitize(title == null ? "" : title.trim(), MAX_TITLE_CHARS);
        t.notes = "";
        t.priority = 1;
        t.recurrence = "none";
        t.recurrenceInterval = 1;
        t.category = "";
        t.tags = "";
        t.project = "";
        t.attachmentNames = "";
        t.subtasks = new ArrayList<>();
        t.createdAt = now;
        t.updatedAt = now;
        t.uuid =
                id != null && !id.trim().isEmpty()
                        ? id.trim()
                        : deterministicUuid(t.title, null, 0);
        return t;
    }

    // ---------- JSON: صيغة «مهامي» أو عامة ----------

    private static ImportData parseJsonImport(String content, long now, String lang) {
        String trimmed = content.trim();
        ImportData data = new ImportData();
        if (trimmed.startsWith("{") && trimmed.contains("\"tasks\"")) {
            // صيغة «مهامي» الأصلية (أو نسخة احتياطية تحمل tasks):
            // التحقق الكامل في SyncJson، بما فيه tombstones.
            try {
                List<Task> tasks = SyncJson.parseTasks(content, now, lang);
                data.tasks.addAll(tasks);
                data.hasExplicitTimestamps = true;
                data.sourceLabel = tr(lang, "JSON بصيغة «مهامي»");
                return data;
            } catch (IllegalArgumentException e) {
                // قد تكون JSON عاماً فيه tasks بشكل آخر؛ جرّب العام
                // فقط إن لم تدّعِ أنها من «مهامي».
                if (trimmed.contains("\"app\"")) throw e;
            }
        }
        Object root = ExternalSyncLogic.parseJson(trimmed, lang);
        List<Object> items = null;
        if (root instanceof List) {
            items = ExternalSyncLogic.asList(root);
        } else {
            Map<String, Object> map = ExternalSyncLogic.asMap(root);
            if (map != null) {
                for (String key : new String[] {"tasks", "items", "todos", "data", "results"}) {
                    if (map.get(key) instanceof List) {
                        items = ExternalSyncLogic.asList(map.get(key));
                        break;
                    }
                }
            }
        }
        if (items == null) {
            throw new IllegalArgumentException(
                    tr(lang, "لم أجد قائمة مهام في JSON (مصفوفة أو حقل tasks)"));
        }
        if (items.size() > MAX_IMPORT_TASKS) {
            throw new IllegalArgumentException(
                    f(lang, "عدد المهام في الملف كبير جداً (%s)", items.size()));
        }
        data.sourceLabel = tr(lang, "JSON عام");
        for (Object item : items) {
            Map<String, Object> m = ExternalSyncLogic.asMap(item);
            if (m == null) {
                data.skippedRows++;
                continue;
            }
            String title = firstString(m, "title", "name", "task", "subject", "content", "text");
            if (title == null || title.trim().isEmpty()) {
                data.skippedRows++;
                continue;
            }
            Task t = baseTask(firstString(m, "id", "uuid", "uid"), title, now);
            String notes = firstString(m, "notes", "description", "note", "details", "body");
            t.notes = sanitize(notes == null ? "" : notes, MAX_NOTES_CHARS);
            t.done = parseDone(m);
            t.deleted = truthy(m.get("deleted")) || truthy(m.get("archived_deleted"));
            String due = firstString(m, "due_date", "dueDate", "due", "deadline", "date");
            t.dueDate = normalizeDue(due);
            t.priority =
                    parsePriority(
                            m.get("priority") != null ? m.get("priority") : m.get("importance"));
            String category = firstString(m, "category", "list", "list_name", "project_name");
            t.category = sanitize(category == null ? "" : category, 200);
            String project = firstString(m, "project");
            t.project = sanitize(project == null ? "" : project, 200);
            t.tags = parseTags(m.get("tags") != null ? m.get("tags") : m.get("labels"));
            long created =
                    parseTimeValue(
                            m.get("created_at") != null ? m.get("created_at") : m.get("createdAt"));
            long updated =
                    parseTimeValue(
                            m.get("updated_at") != null ? m.get("updated_at") : m.get("updatedAt"));
            if (created > 0) t.createdAt = created;
            if (updated > 0) {
                t.updatedAt = updated;
                data.hasExplicitTimestamps = true;
            } else {
                t.updatedAt = t.createdAt;
            }
            if (t.uuid.equals(deterministicUuid(t.title, null, 0))) {
                t.uuid = deterministicUuid(t.title, t.dueDate, created > 0 ? created : 0);
            }
            data.tasks.add(t);
        }
        if (data.tasks.isEmpty()) {
            throw new IllegalArgumentException(
                    tr(lang, "لا مهام صالحة في JSON (كل عنصر يحتاج title على الأقل)"));
        }
        return data;
    }

    private static String firstString(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            Object v = map.get(key);
            if (v instanceof String && !((String) v).trim().isEmpty()) {
                return (String) v;
            }
            if (v instanceof Number) return String.valueOf(v);
        }
        return null;
    }

    private static boolean truthy(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).doubleValue() != 0;
        if (v instanceof String) {
            String s = ((String) v).trim().toLowerCase(Locale.US);
            return s.equals("true") || s.equals("1") || s.equals("yes") || s.equals("نعم");
        }
        return false;
    }

    private static boolean parseDone(Map<String, Object> m) {
        if (m.containsKey("completed")) return truthy(m.get("completed"));
        if (m.containsKey("done")) return truthy(m.get("done"));
        if (m.containsKey("is_completed")) return truthy(m.get("is_completed"));
        Object status = m.get("status");
        if (status instanceof String) {
            String s = ((String) status).trim().toLowerCase(Locale.US);
            return s.equals("completed")
                    || s.equals("complete")
                    || s.equals("done")
                    || s.equals("مكتملة")
                    || s.equals("منجزة");
        }
        return false;
    }

    /** تاريخ استحقاق من صيغ شائعة: yyyy-MM-dd أو ISO كامل أو dd/MM/yyyy. */
    public static String normalizeDue(String due) {
        if (due == null) return null;
        String s = due.trim();
        if (s.isEmpty()) return null;
        if (s.length() >= 10 && ExternalSyncLogic.isValidDueDate(s.substring(0, 10))) {
            return s.substring(0, 10);
        }
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})")
                        .matcher(s);
        if (m.find()) {
            String candidate = m.group(3) + "-" + pad2(m.group(2)) + "-" + pad2(m.group(1));
            if (ExternalSyncLogic.isValidDueDate(candidate)) return candidate;
        }
        return null;
    }

    private static String pad2(String s) {
        return s.length() == 1 ? "0" + s : s;
    }

    public static int parsePriority(Object value) {
        if (value instanceof Number) {
            int n = (int) Math.round(((Number) value).doubleValue());
            // بعض التطبيقات 1..4 (Todoist: 4 الأعلى) وبعضها 0..2
            if (n >= 4) return 2;
            if (n == 3) return 2;
            if (n == 2) return 1;
            if (n == 1) return 0;
            return 1;
        }
        if (value instanceof String) {
            String s = ((String) value).trim().toLowerCase(Locale.US);
            if (s.equals("high") || s.equals("عالية") || s.equals("urgent") || s.equals("p1"))
                return 2;
            if (s.equals("low") || s.equals("منخفضة") || s.equals("p4") || s.equals("p3")) return 0;
            if (s.equals("2")) return 2;
            if (s.equals("0")) return 0;
            return 1;
        }
        return 1;
    }

    private static String parseTags(Object value) {
        if (value instanceof List) {
            StringBuilder sb = new StringBuilder();
            for (Object item : (List<?>) value) {
                String tag =
                        item instanceof String
                                ? (String) item
                                : item instanceof Map
                                        ? firstString(
                                                ExternalSyncLogic.asMap(item), "name", "title")
                                        : null;
                if (tag != null && !tag.trim().isEmpty()) {
                    if (sb.length() > 0) sb.append(',');
                    sb.append(sanitize(tag.trim(), 100));
                }
            }
            return sb.toString();
        }
        if (value instanceof String) {
            return sanitize(((String) value).replace(';', ','), 500);
        }
        return "";
    }

    /** طابع زمني من رقم epoch (ثوانٍ/مللي) أو نص ISO. 0 إن غاب. */
    public static long parseTimeValue(Object value) {
        if (value instanceof Number) {
            long n = ((Number) value).longValue();
            if (n <= 0) return 0;
            return n < 100000000000L ? n * 1000L : n;
        }
        if (value instanceof String) {
            String s = ((String) value).trim();
            if (s.matches("\\d+")) {
                try {
                    return parseTimeValue(Double.valueOf(s));
                } catch (Exception ignored) {
                    return 0;
                }
            }
            return ExternalSyncLogic.parseInstant(s, "UTC");
        }
        return 0;
    }

    // ---------- CSV ----------

    public static final String[] CSV_HEADER = {
        "id",
        "title",
        "notes",
        "priority",
        "due_date",
        "completed",
        "category",
        "tags",
        "project",
        "created_at",
        "updated_at"
    };

    /** تصدير CSV (RFC 4180) مع تحييد حقن الصيغ في الخلايا النصية. */
    public static String exportCsv(List<Task> tasks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CSV_HEADER.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(CSV_HEADER[i]);
        }
        sb.append("\r\n");
        if (tasks != null) {
            for (Task t : tasks) {
                if (t == null || t.deleted) continue;
                sb.append(csvCell(t.uuid))
                        .append(',')
                        .append(csvCell(t.title))
                        .append(',')
                        .append(csvCell(t.notes))
                        .append(',')
                        .append(t.priority)
                        .append(',')
                        .append(csvCell(t.dueDate == null ? "" : t.dueDate))
                        .append(',')
                        .append(t.done ? "true" : "false")
                        .append(',')
                        .append(csvCell(t.category))
                        .append(',')
                        .append(csvCell(t.tags))
                        .append(',')
                        .append(csvCell(t.project))
                        .append(',')
                        .append(t.createdAt)
                        .append(',')
                        .append(t.updatedAt)
                        .append("\r\n");
            }
        }
        return sb.toString();
    }

    static String csvCell(String value) {
        String v = value == null ? "" : value;
        // تحييد حقن الصيغ: خلية تبدأ بـ = + - @ تُفتح في جدول بيانات
        // كصيغة؛ بادئة ' تجعلها نصاً وتُزال عند استيرادنا.
        String trimmed = v.trim();
        if (!trimmed.isEmpty()) {
            char first = trimmed.charAt(0);
            if (first == '='
                    || first == '+'
                    || first == '-'
                    || first == '@'
                    || first == '\t'
                    || first == '\r') {
                v = "'" + v;
            }
        }
        boolean quote =
                v.indexOf(',') >= 0
                        || v.indexOf('"') >= 0
                        || v.indexOf('\n') >= 0
                        || v.indexOf('\r') >= 0;
        if (!quote) return v;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    static String uncsvCell(String value) {
        String v = value == null ? "" : value;
        if (v.length() >= 2 && v.charAt(0) == '\'') {
            char second = v.charAt(1);
            if (second == '=' || second == '+' || second == '-' || second == '@') {
                return v.substring(1);
            }
        }
        return v;
    }

    /** تحليل CSV كامل (اقتباس/أسطر داخل الخلايا) إلى صفوف. */
    public static List<List<String>> parseCsvRows(String content, char delimiter) {
        return parseCsvRows(content, delimiter, "ar");
    }

    public static List<List<String>> parseCsvRows(String content, char delimiter, String lang) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        int i = 0;
        int n = content.length();
        while (i < n) {
            char c = content.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && content.charAt(i + 1) == '"') {
                        cell.append('"');
                        i += 2;
                    } else {
                        inQuotes = false;
                        i++;
                    }
                } else {
                    cell.append(c);
                    i++;
                }
            } else if (c == '"' && cell.length() == 0) {
                inQuotes = true;
                i++;
            } else if (c == delimiter) {
                row.add(cell.toString());
                cell.setLength(0);
                i++;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < n && content.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
                i++;
                if (rows.size() > MAX_IMPORT_TASKS + 100) {
                    throw new IllegalArgumentException(tr(lang, "صفوف CSV أكثر من الحد المسموح"));
                }
            } else {
                cell.append(c);
                i++;
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException(tr(lang, "CSV تالف: علامة اقتباس غير مغلقة"));
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    private static char sniffDelimiter(String firstLine) {
        int commas = countChar(firstLine, ',');
        int semis = countChar(firstLine, ';');
        int tabs = countChar(firstLine, '\t');
        if (tabs > commas && tabs >= semis) return '\t';
        if (semis > commas) return ';';
        return ',';
    }

    private static int countChar(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    private static String canonicalColumn(String header) {
        String h =
                header == null
                        ? ""
                        : header.trim().toLowerCase(Locale.US).replace(" ", "_").replace("-", "_");
        if (h.equals("title")
                || h.equals("name")
                || h.equals("task")
                || h.equals("subject")
                || h.equals("العنوان")
                || h.equals("المهمة")) return "title";
        if (h.equals("notes")
                || h.equals("note")
                || h.equals("description")
                || h.equals("details")
                || h.equals("ملاحظات")) return "notes";
        if (h.equals("due_date")
                || h.equals("due")
                || h.equals("deadline")
                || h.equals("date")
                || h.equals("الاستحقاق")) return "due_date";
        if (h.equals("completed")
                || h.equals("done")
                || h.equals("status")
                || h.equals("is_completed")
                || h.equals("مكتملة")) {
            return "completed";
        }
        if (h.equals("priority") || h.equals("importance") || h.equals("الأولوية"))
            return "priority";
        if (h.equals("id") || h.equals("uuid") || h.equals("uid")) return "id";
        if (h.equals("category") || h.equals("list") || h.equals("list_name") || h.equals("تصنيف"))
            return "category";
        if (h.equals("tags") || h.equals("labels") || h.equals("وسوم")) {
            return "tags";
        }
        if (h.equals("project") || h.equals("مشروع")) return "project";
        if (h.equals("created_at") || h.equals("created")) return "created_at";
        if (h.equals("updated_at") || h.equals("updated")) return "updated_at";
        if (h.equals("deleted")) return "deleted";
        return h;
    }

    private static ImportData parseCsvImport(String content, long now, String lang) {
        String firstLine = content.split("\n", 2)[0];
        char delimiter = sniffDelimiter(firstLine);
        List<List<String>> rows = parseCsvRows(content, delimiter, lang);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "ملف CSV فارغ"));
        }
        Map<String, Integer> columns = new LinkedHashMap<>();
        List<String> header = rows.get(0);
        for (int i = 0; i < header.size(); i++) {
            columns.put(canonicalColumn(uncsvCell(header.get(i))), i);
        }
        ImportData data = new ImportData();
        data.sourceLabel = "CSV";
        int startRow = 1;
        if (!columns.containsKey("title")) {
            // بلا ترويسة: العمود الأول عنوان والثاني ملاحظات (أفضل جهد)
            columns.clear();
            columns.put("title", 0);
            if (header.size() > 1) columns.put("notes", 1);
            startRow = 0;
            data.sourceLabel = tr(lang, "CSV بلا ترويسة");
        }
        for (int r = startRow; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String title = cellAt(row, columns.get("title"));
            if (title == null || title.trim().isEmpty()) {
                if (!row.isEmpty() && !String.join("", row).trim().isEmpty()) {
                    data.skippedRows++;
                }
                continue;
            }
            Task t = baseTask(cellAt(row, columns.get("id")), uncsvCell(title), now);
            t.notes =
                    sanitize(
                            uncsvCell(nullToEmpty(cellAt(row, columns.get("notes")))),
                            MAX_NOTES_CHARS);
            t.dueDate = normalizeDue(cellAt(row, columns.get("due_date")));
            String doneCell = cellAt(row, columns.get("completed"));
            t.done =
                    truthy(doneCell)
                            || (doneCell != null
                                    && (doneCell.trim().equalsIgnoreCase("completed")
                                            || doneCell.trim().equals("مكتملة")));
            t.deleted = truthy(cellAt(row, columns.get("deleted")));
            String priorityCell = cellAt(row, columns.get("priority"));
            if (priorityCell != null && !priorityCell.trim().isEmpty()) {
                // CSV «مهامي» (id+updated_at في الترويسة) أولويته
                // 0..2 مباشرة؛ الأجنبي قد يكون 1..4 فيُطبَّع.
                boolean mahamiCsv = columns.containsKey("id") && columns.containsKey("updated_at");
                try {
                    double numeric = Double.parseDouble(priorityCell.trim());
                    t.priority =
                            mahamiCsv
                                    ? Math.max(0, Math.min(2, (int) Math.round(numeric)))
                                    : parsePriority(numeric);
                } catch (Exception e) {
                    t.priority = parsePriority(priorityCell);
                }
            }
            t.category = sanitize(nullToEmpty(cellAt(row, columns.get("category"))), 200);
            t.tags = sanitize(nullToEmpty(cellAt(row, columns.get("tags"))), 500);
            t.project = sanitize(nullToEmpty(cellAt(row, columns.get("project"))), 200);
            long created = parseTimeValue(cellAt(row, columns.get("created_at")));
            long updated = parseTimeValue(cellAt(row, columns.get("updated_at")));
            if (created > 0) t.createdAt = created;
            if (updated > 0) {
                t.updatedAt = updated;
                data.hasExplicitTimestamps = true;
            } else {
                t.updatedAt = t.createdAt;
            }
            if (cellAt(row, columns.get("id")) == null
                    || cellAt(row, columns.get("id")).trim().isEmpty()) {
                t.uuid = deterministicUuid(t.title, t.dueDate, created > 0 ? created : 0);
            }
            data.tasks.add(t);
            if (data.tasks.size() > MAX_IMPORT_TASKS) {
                throw new IllegalArgumentException(tr(lang, "عدد المهام في الملف كبير جداً"));
            }
        }
        if (data.tasks.isEmpty()) {
            throw new IllegalArgumentException(
                    tr(lang, "لا مهام صالحة في CSV (يلزم عمود title أو عمود أول للعناوين)"));
        }
        return data;
    }

    private static String cellAt(List<String> row, Integer index) {
        if (index == null || index < 0 || index >= row.size()) return null;
        return row.get(index);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    // ---------- Markdown ----------

    /**
     * تصدير Markdown مقروءاً لأي تطبيق (قائمة مهام بعلامات اختيار) مع تعليق بيانات وصفية لكل مهمة
     * يحفظ الحقول الدقيقة عند إعادة الاستيراد هنا، وتتجاهله التطبيقات الأخرى.
     */
    public static String exportMarkdown(List<Task> tasks, long exportedAt) {
        return exportMarkdown(tasks, exportedAt, "ar");
    }

    public static String exportMarkdown(List<Task> tasks, long exportedAt, String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append(tr(lang, "# مهامي — تصدير مهام\n\n"));
        if (tasks != null) {
            for (Task t : tasks) {
                if (t == null || t.deleted) continue;
                sb.append("- [").append(t.done ? 'x' : ' ').append("] ");
                sb.append(escapeMarkdownTitle(t.title == null ? "" : t.title.trim()));
                if (t.dueDate != null && ExternalSyncLogic.isValidDueDate(t.dueDate)) {
                    sb.append(" 📅 ").append(t.dueDate);
                }
                if (t.priority >= 2) sb.append(" ⏫");
                else if (t.priority <= 0) sb.append(" 🔽");
                for (String tag : ExternalSyncLogic.splitTags(t.tags)) {
                    sb.append(" #").append(tag.replace(' ', '_'));
                }
                sb.append(" <!-- mahami:");
                sb.append("id=").append(ExternalSyncLogic.pctEncode(t.uuid));
                sb.append(";created=").append(t.createdAt);
                sb.append(";updated=").append(t.updatedAt);
                sb.append(";priority=").append(t.priority);
                if (t.category != null && !t.category.trim().isEmpty()) {
                    sb.append(";category=").append(ExternalSyncLogic.pctEncode(t.category.trim()));
                }
                if (t.project != null && !t.project.trim().isEmpty()) {
                    sb.append(";project=").append(ExternalSyncLogic.pctEncode(t.project.trim()));
                }
                if (t.reminderAt > 0) sb.append(";reminder=").append(t.reminderAt);
                if (t.completedAt > 0) {
                    sb.append(";completed=").append(t.completedAt);
                }
                sb.append(" -->\n");
                if (t.notes != null && !t.notes.trim().isEmpty()) {
                    for (String line : t.notes.trim().split("\n")) {
                        sb.append("  ").append(line.trim()).append('\n');
                    }
                }
                if (t.subtasks != null) {
                    for (Task.Subtask sub : t.subtasks) {
                        sb.append("  - [")
                                .append(sub.done ? 'x' : ' ')
                                .append("] ")
                                .append(
                                        escapeMarkdownTitle(
                                                sub.title == null ? "" : sub.title.trim()))
                                .append('\n');
                    }
                }
            }
        }
        return sb.toString();
    }

    private static String escapeMarkdownTitle(String title) {
        return title.replace("\n", " ").replace("<!--", "< !--");
    }

    /**
     * استيراد Markdown: أسطر `- [ ]`/`- [x]` (وأيضاً `*`/`+`)، صيغة Obsidian Tasks (📅 استحقاق،
     * ⏫/🔼/🔽 أولوية، #وسوم)، أسطر مندرجة للملاحظات والخطوات الفرعية، وتعليق mahami الوصفي إن وُجد.
     * العناوين # تُتجاهل.
     */
    private static ImportData parseMarkdownImport(String content, long now, String lang) {
        ImportData data = new ImportData();
        data.sourceLabel = "Markdown";
        Task current = null;
        String[] lines = content.split("\n", -1);
        for (String rawLine : lines) {
            String line = rawLine.replace("\r", "");
            if (line.trim().isEmpty()) continue;
            int indent = 0;
            while (indent < line.length()
                    && (line.charAt(indent) == ' ' || line.charAt(indent) == '\t')) {
                indent++;
            }
            String trimmed = line.trim();
            if (trimmed.startsWith("#") && !trimmed.startsWith("# ")) {
                // وسم وحده ليس عنواناً؛ تجاهله كسطر
                if (current == null) continue;
            }
            if (trimmed.startsWith("# ")) {
                current = null;
                continue;
            }
            java.util.regex.Matcher taskMatcher =
                    java.util.regex.Pattern.compile("^[-*+]\\s+\\[([ xX])\\]\\s+(.*)$")
                            .matcher(trimmed);
            java.util.regex.Matcher plainMatcher =
                    java.util.regex.Pattern.compile("^[-*+]\\s+(.*)$").matcher(trimmed);
            boolean isTask = taskMatcher.matches();
            boolean isPlain = !isTask && plainMatcher.matches() && indent == 0;
            if (isTask && indent >= 2 && current != null) {
                // خطوة فرعية مندرجة تحت المهمة السابقة
                String subTitle = cleanMarkdownTitle(taskMatcher.group(2));
                if (!subTitle.isEmpty()) {
                    current.subtasks.add(
                            new Task.Subtask(
                                    deterministicUuid(current.uuid + "|" + subTitle, null, 0),
                                    sanitize(subTitle, MAX_TITLE_CHARS),
                                    !" ".equals(taskMatcher.group(1))));
                }
                continue;
            }
            if (isTask || isPlain) {
                String body = isTask ? taskMatcher.group(2) : plainMatcher.group(1);
                boolean done = isTask && !" ".equals(taskMatcher.group(1));
                current = parseMarkdownTaskLine(body, done, now, data);
                if (current != null) {
                    data.tasks.add(current);
                    if (data.tasks.size() > MAX_IMPORT_TASKS) {
                        throw new IllegalArgumentException(
                                tr(lang, "عدد المهام في الملف كبير جداً"));
                    }
                } else {
                    data.skippedRows++;
                }
                continue;
            }
            if (indent >= 2 && current != null) {
                String note = sanitize(trimmed, MAX_NOTES_CHARS);
                current.notes =
                        current.notes.isEmpty()
                                ? note
                                : sanitize(current.notes + "\n" + note, MAX_NOTES_CHARS);
            }
        }
        if (data.tasks.isEmpty()) {
            throw new IllegalArgumentException(
                    tr(lang, "لا مهام في Markdown؛ الصيغة المتوقعة أسطر مثل: - [ ] عنوان المهمة"));
        }
        return data;
    }

    private static Task parseMarkdownTaskLine(
            String body, boolean done, long now, ImportData data) {
        String text = body == null ? "" : body.trim();
        Map<String, String> meta = new LinkedHashMap<>();
        int commentStart = text.indexOf("<!-- mahami:");
        if (commentStart >= 0) {
            int commentEnd = text.indexOf("-->", commentStart);
            String inside =
                    commentEnd > commentStart
                            ? text.substring(commentStart + 12, commentEnd).trim()
                            : "";
            for (String pair : inside.split(";")) {
                int eq = pair.indexOf('=');
                if (eq > 0) {
                    meta.put(
                            pair.substring(0, eq).trim(),
                            ExternalSyncLogic.pctDecode(pair.substring(eq + 1).trim()));
                }
            }
            text = text.substring(0, commentStart).trim();
        }
        // استحقاق Obsidian: 📅 yyyy-MM-dd (وأيضاً ⏳/🛫 تُتجاهل تواريخها)
        String due = null;
        java.util.regex.Matcher dueMatcher =
                java.util.regex.Pattern.compile("📅\\s*(\\d{4}-\\d{2}-\\d{2})").matcher(text);
        if (dueMatcher.find()) {
            due = normalizeDue(dueMatcher.group(1));
            text = dueMatcher.replaceAll("").trim();
        }
        text = text.replaceAll("[⏳🛫✅]\\s*\\d{4}-\\d{2}-\\d{2}", "").trim();
        int priority = 1;
        if (text.contains("⏫") || text.contains("🔺")) priority = 2;
        else if (text.contains("🔽")) priority = 0;
        text = text.replace("⏫", "").replace("🔼", "").replace("🔽", "").replace("🔺", "").trim();
        // وسوم #tag في آخر السطر
        List<String> tags = new ArrayList<>();
        java.util.regex.Matcher tagMatcher =
                java.util.regex.Pattern.compile("(?:^|\\s)#([^\\s#]+)").matcher(text);
        StringBuffer cleaned = new StringBuffer();
        while (tagMatcher.find()) {
            tags.add(tagMatcher.group(1).replace('_', ' '));
            tagMatcher.appendReplacement(cleaned, " ");
        }
        tagMatcher.appendTail(cleaned);
        text = cleaned.toString().replaceAll("\\s+", " ").trim();
        String title = cleanMarkdownTitle(text);
        if (title.isEmpty()) return null;
        Task t = baseTask(meta.get("id"), title, now);
        t.done = done;
        t.dueDate = due;
        t.priority = priority;
        StringBuilder tagText = new StringBuilder();
        for (String tag : tags) {
            if (tagText.length() > 0) tagText.append(',');
            tagText.append(tag);
        }
        t.tags = sanitize(tagText.toString(), 500);
        if (meta.containsKey("priority")) {
            try {
                t.priority = Math.max(0, Math.min(2, Integer.parseInt(meta.get("priority"))));
            } catch (Exception ignored) {
                // أولوية الإيموجي تكفي
            }
        }
        if (meta.containsKey("category")) t.category = meta.get("category");
        if (meta.containsKey("project")) t.project = meta.get("project");
        long created = parseTimeValue(meta.get("created"));
        long updated = parseTimeValue(meta.get("updated"));
        if (created > 0) t.createdAt = created;
        if (updated > 0) {
            t.updatedAt = updated;
            data.hasExplicitTimestamps = true;
        } else {
            t.updatedAt = t.createdAt;
        }
        t.reminderAt = parseTimeValue(meta.get("reminder"));
        t.completedAt = done ? parseTimeValue(meta.get("completed")) : 0;
        if (!meta.containsKey("id")) {
            t.uuid = deterministicUuid(t.title, t.dueDate, created > 0 ? created : 0);
        }
        return t;
    }

    private static String cleanMarkdownTitle(String text) {
        String title = text == null ? "" : text.trim();
        title = title.replaceAll("^\\*\\*(.+)\\*\\*$", "$1");
        title = title.replaceAll("^__(.+)__$", "$1");
        return sanitize(title.trim(), MAX_TITLE_CHARS);
    }

    // ================= المعاينة والدمج والتراجع =================

    public static final class Preview {
        public int incoming;
        public int added;
        public int updated;
        public int unchanged;
        public int incomingDeleted;
        public int localOnlyKept;
        public final List<String> sampleTitles = new ArrayList<>();
    }

    public static final class MergeOutcome {
        public final List<Task> merged = new ArrayList<>();

        /** لقطات ما قبل الدمج للمهام المعدّلة (للتراجع). */
        public final List<Task> undoSnapshots = new ArrayList<>();

        /** معرّفات أُضيفت بهذا الاستيراد (تراجعها = حذف ناعم). */
        public final List<String> undoAddedUuids = new ArrayList<>();

        public final Preview preview = new Preview();
    }

    /**
     * دمج وارد الجسر في المحلي دون حذف صامت: - جديد يُضاف؛ موجود بطابع وارد أحدث يُستبدل حقوله
     * الواردة مع حفظ الحقول المحلية فقط الفارغة وارداً. - موجود بلا طابع وارد صريح: لا طغيان؛ تُكمل
     * الحقول الفارغة محلياً وتُحدّث حالة الإكمال إن اختلفت. - tombstone وارد أحدث يحذف ناعماً (يظهر
     * في المعاينة). - محلي غير موجود في الملف يبقى كما هو دائماً. النتيجة قائمة كاملة جاهزة للكتابة
     * + خطة تراجع.
     */
    public static MergeOutcome mergeBridge(List<Task> local, ImportData incoming, long now) {
        MergeOutcome outcome = new MergeOutcome();
        Map<String, Task> byUuid = new LinkedHashMap<>();
        if (local != null) {
            for (Task t : local) {
                if (t != null && t.uuid != null) byUuid.put(t.uuid, t.copy());
            }
        }
        Preview preview = outcome.preview;
        preview.incoming = incoming.tasks.size();
        for (Task inc : incoming.tasks) {
            Task existing = byUuid.get(inc.uuid);
            if (preview.sampleTitles.size() < 10 && !inc.deleted) {
                preview.sampleTitles.add(inc.title);
            }
            if (existing == null) {
                if (inc.deleted) {
                    // tombstone لمهمة لا نعرفها: لا شيء يُحذف ولا يُضاف
                    preview.unchanged++;
                    continue;
                }
                Task added = inc.copy();
                if (added.createdAt <= 0) added.createdAt = now;
                if (added.updatedAt <= 0) added.updatedAt = added.createdAt;
                byUuid.put(added.uuid, added);
                preview.added++;
                outcome.undoAddedUuids.add(added.uuid);
                continue;
            }
            if (inc.deleted) {
                preview.incomingDeleted++;
                if (!existing.deleted && inc.updatedAt >= existing.updatedAt) {
                    outcome.undoSnapshots.add(existing.copy());
                    existing.deleted = true;
                    existing.updatedAt = Math.max(now, inc.updatedAt);
                    preview.updated++;
                } else {
                    preview.unchanged++;
                }
                continue;
            }
            Task before = existing.copy();
            boolean changed;
            if (incoming.hasExplicitTimestamps && inc.updatedAt > existing.updatedAt) {
                applyIncomingFields(inc, existing);
                existing.updatedAt = inc.updatedAt;
                changed = !before.sameContent(existing);
            } else if (incoming.hasExplicitTimestamps && inc.updatedAt < existing.updatedAt) {
                changed = false; // المحلي أحدث: يبقى
            } else {
                changed = fillMissingFields(inc, existing);
                if (inc.done != existing.done) {
                    existing.done = inc.done;
                    existing.completedAt =
                            inc.done ? (inc.completedAt > 0 ? inc.completedAt : now) : 0;
                    changed = true;
                }
                if (changed) existing.updatedAt = now;
            }
            if (changed) {
                preview.updated++;
                outcome.undoSnapshots.add(before);
            } else {
                preview.unchanged++;
            }
        }
        int localOnly = 0;
        if (local != null) {
            java.util.Set<String> incomingIds = new java.util.HashSet<>();
            for (Task inc : incoming.tasks) incomingIds.add(inc.uuid);
            for (Task t : local) {
                if (t != null && !t.deleted && !incomingIds.contains(t.uuid)) {
                    localOnly++;
                }
            }
        }
        preview.localOnlyKept = localOnly;
        outcome.merged.addAll(byUuid.values());
        return outcome;
    }

    /** استبدال حقول الوارد مع حفظ محلي فقط إن فرغ الوارد. */
    private static void applyIncomingFields(Task inc, Task existing) {
        existing.title = inc.title;
        existing.notes = inc.notes == null ? "" : inc.notes;
        existing.priority = inc.priority;
        existing.dueDate = inc.dueDate;
        existing.done = inc.done;
        existing.deleted = false;
        existing.completedAt = inc.done ? inc.completedAt : 0;
        if (inc.reminderAt > 0) existing.reminderAt = inc.reminderAt;
        if (inc.category != null && !inc.category.trim().isEmpty()) {
            existing.category = inc.category;
        }
        if (inc.tags != null && !inc.tags.trim().isEmpty()) {
            existing.tags = inc.tags;
        }
        if (inc.project != null && !inc.project.trim().isEmpty()) {
            existing.project = inc.project;
        }
        if (inc.subtasks != null && !inc.subtasks.isEmpty()) {
            existing.subtasks = new ArrayList<>();
            for (Task.Subtask sub : inc.subtasks) {
                existing.subtasks.add(sub.copy());
            }
        }
        if (inc.focusMinutes > existing.focusMinutes) {
            existing.focusMinutes = inc.focusMinutes;
        }
        if (inc.createdAt > 0 && inc.createdAt < existing.createdAt) {
            existing.createdAt = inc.createdAt;
        }
    }

    /** إكمال الفارغ محلياً من الوارد فقط؛ يعيد هل تغيّر شيء. */
    private static boolean fillMissingFields(Task inc, Task existing) {
        boolean changed = false;
        if (isBlank(existing.notes) && !isBlank(inc.notes)) {
            existing.notes = inc.notes;
            changed = true;
        }
        if (existing.dueDate == null && inc.dueDate != null) {
            existing.dueDate = inc.dueDate;
            changed = true;
        }
        if (isBlank(existing.category) && !isBlank(inc.category)) {
            existing.category = inc.category;
            changed = true;
        }
        if (isBlank(existing.tags) && !isBlank(inc.tags)) {
            existing.tags = inc.tags;
            changed = true;
        }
        if (isBlank(existing.project) && !isBlank(inc.project)) {
            existing.project = inc.project;
            changed = true;
        }
        if ((existing.subtasks == null || existing.subtasks.isEmpty())
                && inc.subtasks != null
                && !inc.subtasks.isEmpty()) {
            existing.subtasks = new ArrayList<>();
            for (Task.Subtask sub : inc.subtasks) {
                existing.subtasks.add(sub.copy());
            }
            changed = true;
        }
        if (existing.deleted && !inc.deleted) {
            // وارد حيّ بلا طابع لا يُحيي محذوفة محلياً صامتاً
            changed = false;
        }
        return changed;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** نص معاينة واضح قبل الدمج (يُعرض كما هو في الحوار). */
    public static String previewTextAr(ImportData incoming, Preview preview) {
        return previewText(incoming, preview, "ar");
    }

    public static String previewText(ImportData incoming, Preview preview, String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append(f(lang, "المصدر: %s — %s مهمة واردة\n", incoming.sourceLabel, preview.incoming));
        sb.append(f(lang, "• جديدة ستُضاف: %s\n", preview.added));
        sb.append(f(lang, "• موجودة ستُحدّث: %s\n", preview.updated));
        sb.append(f(lang, "• بلا تغيير: %s\n", preview.unchanged));
        if (preview.incomingDeleted > 0) {
            sb.append(
                    f(
                            lang,
                            "• محذوفة واردة (tombstone) ستُحذف محلياً إن كانت أحدث: %s\n",
                            preview.incomingDeleted));
        }
        sb.append(
                f(
                        lang,
                        "• مهامك المحلية غير الموجودة في الملف تبقى كما هي: %s (لا حذف صامت"
                            + " أبداً)\n",
                        preview.localOnlyKept));
        if (incoming.skippedRows > 0) {
            sb.append(f(lang, "• صفوف/عناصر بلا عنوان تُخطّيت: %s\n", incoming.skippedRows));
        }
        if (incoming.duplicateRows > 0) {
            sb.append(f(lang, "• مكررات داخل الملف انهارت للأحدث: %s\n", incoming.duplicateRows));
        }
        if (!incoming.hasExplicitTimestamps) {
            sb.append(
                    tr(
                            lang,
                            "ملاحظة: الملف بلا طوابع تحديث، فلن يطغى على تعديلاتك المحلية؛ يضيف"
                                + " الجديد ويكمل الفارغ وحالة الإكمال فقط.\n"));
        }
        if (!preview.sampleTitles.isEmpty()) {
            sb.append(tr(lang, "\nأمثلة واردة:\n"));
            for (String title : preview.sampleTitles) {
                sb.append("– ").append(title).append('\n');
            }
        }
        sb.append(tr(lang, "\nيمكنك التراجع عن هذا الاستيراد من خطوة واحدة بعده."));
        return sb.toString();
    }

    // ================= ترميز خطة التراجع =================

    /**
     * خطة التراجع تُحفظ ملفاً خاصاً بالتطبيق بصيغة JSON «مهامي» للقطات + قائمة معرّفات المضافة، فلا
     * صيغة جديدة تُصان.
     */
    public static String encodeUndoPlan(MergeOutcome outcome, long at) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"at\":").append(at).append(",\"added\":[");
        for (int i = 0; i < outcome.undoAddedUuids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(SyncJson.quote(outcome.undoAddedUuids.get(i)));
        }
        sb.append("],\"snapshots\":");
        sb.append(SyncJson.exportJson(outcome.undoSnapshots, at).trim());
        return sb.append('}').toString();
    }

    public static final class UndoPlan {
        public long at;
        public final List<String> addedUuids = new ArrayList<>();
        public final List<Task> snapshots = new ArrayList<>();

        public boolean isEmpty() {
            return addedUuids.isEmpty() && snapshots.isEmpty();
        }
    }

    public static UndoPlan decodeUndoPlan(String json, long now) {
        return decodeUndoPlan(json, now, "ar");
    }

    public static UndoPlan decodeUndoPlan(String json, long now, String lang) {
        UndoPlan plan = new UndoPlan();
        if (json == null || json.trim().isEmpty()) return plan;
        Map<String, Object> root = ExternalSyncLogic.asMap(ExternalSyncLogic.parseJson(json, lang));
        if (root == null) return plan;
        Object at = root.get("at");
        plan.at = at instanceof Number ? ((Number) at).longValue() : 0;
        List<Object> added = ExternalSyncLogic.asList(root.get("added"));
        if (added != null) {
            for (Object item : added) {
                if (item instanceof String) plan.addedUuids.add((String) item);
            }
        }
        Object snapshots = root.get("snapshots");
        if (snapshots instanceof Map) {
            // إعادة ترميز الكائن نصاً لتحليله بمحلّل «مهامي» المتحقق
            String text = writeJsonValue(snapshots);
            plan.snapshots.addAll(SyncJson.parseTasks(text, now, lang));
        }
        return plan;
    }

    /** كتابة قيمة JSON محلّلة نصاً (لإعادة تمريرها لمحلّل آخر). */
    public static String writeJsonValue(Object value) {
        StringBuilder sb = new StringBuilder();
        writeJsonValue(value, sb);
        return sb.toString();
    }

    private static void writeJsonValue(Object value, StringBuilder sb) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String) {
            sb.append(SyncJson.quote((String) value));
        } else if (value instanceof Boolean) {
            sb.append(value);
        } else if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (d == Math.floor(d) && !Double.isInfinite(d)) {
                sb.append(String.valueOf((long) d));
            } else {
                sb.append(String.valueOf(d));
            }
        } else if (value instanceof List) {
            sb.append('[');
            List<?> list = (List<?>) value;
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(',');
                writeJsonValue(list.get(i), sb);
            }
            sb.append(']');
        } else if (value instanceof Map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append(SyncJson.quote(String.valueOf(entry.getKey()))).append(':');
                writeJsonValue(entry.getValue(), sb);
            }
            sb.append('}');
        } else {
            sb.append(SyncJson.quote(String.valueOf(value)));
        }
    }

    /** بصمة قصيرة للمحتوى (تشخيص/اختبار فقط). */
    public static String fingerprint(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash =
                    digest.digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                hex.append(String.format(Locale.US, "%02x", hash[i] & 0xff));
            }
            return hex.toString();
        } catch (Exception e) {
            return "0";
        }
    }
}
