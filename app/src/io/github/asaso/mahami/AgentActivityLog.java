package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * سجل نشاط وكيل الذكاء 6.0: نموذج محلي نقي (تسلسل/تحليل JSON بلا Android). المنسّق يحفظ النص الناتج
 * حيث يشاء (SharedPreferences/ ملف) ويعيد تحليله عند العرض أو التراجع.
 *
 * <p>الصيغة: {"version":1,"entries":[{id,batchId,at,provider,actionType,
 * taskUuid,taskTitle,beforeAr,afterAr,undone,undoneAt}, ...]} التحليل متسامح: الإدخالات الفاسدة
 * تُتخطى ولا تُسقط السجل كله، ويقبل أيضاً مصفوفة مجردة من إصدارات أقدم.
 */
public final class AgentActivityLog {
    private AgentActivityLog() {}

    public static final int VERSION = 1;
    public static final int DEFAULT_CAP = 200;
    public static final int MAX_CAP = 1000;
    public static final int MAX_PROVIDER_LENGTH = 80;
    public static final int MAX_TEXT_LENGTH = 600;

    public static class Entry {
        public String id;
        public String batchId;
        public long at;
        public String provider = "";

        /** اسم نوع الإجراء (ActionType.name) أو "" إن غير معروف. */
        public String actionType = "";

        public String taskUuid = "";
        public String taskTitle = "";
        public String beforeAr = "";
        public String afterAr = "";
        public boolean undone;
        public long undoneAt;

        public String descriptionAr() {
            return description("ar");
        }

        public String description(String lang) {
            String base = beforeAr + " ← " + afterAr;
            return undone ? base + I18n.translate(lang, " (تم التراجع)") : base;
        }

        public Entry copy() {
            Entry e = new Entry();
            e.id = id;
            e.batchId = batchId;
            e.at = at;
            e.provider = provider;
            e.actionType = actionType;
            e.taskUuid = taskUuid;
            e.taskTitle = taskTitle;
            e.beforeAr = beforeAr;
            e.afterAr = afterAr;
            e.undone = undone;
            e.undoneAt = undoneAt;
            return e;
        }
    }

    /** إدخال جديد بمعرّف مولّد ونصوص مقصوصة آمنة للعرض. */
    public static Entry newEntry(
            String batchId,
            long at,
            String provider,
            String actionType,
            String taskUuid,
            String taskTitle,
            String beforeAr,
            String afterAr) {
        Entry e = new Entry();
        e.id = UUID.randomUUID().toString();
        e.batchId = clean(batchId, 128);
        e.at = at;
        e.provider = clean(provider, MAX_PROVIDER_LENGTH);
        e.actionType = clean(actionType, 40);
        e.taskUuid = clean(taskUuid, 128);
        e.taskTitle = clean(taskTitle, AgentActions.MAX_TITLE_LENGTH);
        e.beforeAr = clean(beforeAr, MAX_TEXT_LENGTH);
        e.afterAr = clean(afterAr, MAX_TEXT_LENGTH);
        return e;
    }

    /** تحويل نتيجة تطبيق ناجحة إلى إدخالات سجل (واحد لكل تغيير). */
    public static List<Entry> fromApplyResult(AgentActions.ApplyResult result, String provider) {
        List<Entry> entries = new ArrayList<>();
        if (result == null || !result.ok) return entries;
        for (AgentActions.Change change : result.changes) {
            entries.add(
                    newEntry(
                            result.batchId,
                            result.appliedAt,
                            provider,
                            change.action == null || change.action.type == null
                                    ? ""
                                    : change.action.type.name(),
                            change.taskUuid,
                            change.taskTitle,
                            change.beforeAr,
                            change.afterAr));
        }
        return entries;
    }

    /**
     * إضافة إدخالات إلى سجل وقصّه لآخر cap إدخال (الأحدث أخيراً). يعيد قائمة جديدة ولا يعدّل
     * الممرّرة.
     */
    public static List<Entry> appendCapped(List<Entry> log, List<Entry> additions, int cap) {
        List<Entry> merged = new ArrayList<>();
        if (log != null) {
            for (Entry e : log) if (e != null) merged.add(e);
        }
        if (additions != null) {
            for (Entry e : additions) if (e != null) merged.add(e);
        }
        return trimToCap(merged, cap);
    }

    public static List<Entry> appendCapped(List<Entry> log, Entry addition, int cap) {
        List<Entry> additions = new ArrayList<>();
        if (addition != null) additions.add(addition);
        return appendCapped(log, additions, cap);
    }

    /** قصّ لآخر cap (مقيّد بـ 1..MAX_CAP)؛ يعيد قائمة جديدة. */
    public static List<Entry> trimToCap(List<Entry> log, int cap) {
        int limit = cap <= 0 ? DEFAULT_CAP : Math.min(cap, MAX_CAP);
        List<Entry> out = new ArrayList<>();
        if (log == null) return out;
        int from = Math.max(0, log.size() - limit);
        for (int i = from; i < log.size(); i++) {
            if (log.get(i) != null) out.add(log.get(i));
        }
        return out;
    }

    /** تعليم كل إدخالات دفعة كمتراجَع عنها؛ يعيد عدد المعدّلة. */
    public static int markBatchUndone(List<Entry> log, String batchId, long now) {
        if (log == null || batchId == null) return 0;
        int changed = 0;
        for (Entry e : log) {
            if (e != null && batchId.equals(e.batchId) && !e.undone) {
                e.undone = true;
                e.undoneAt = now;
                changed++;
            }
        }
        return changed;
    }

    public static List<Entry> entriesForBatch(List<Entry> log, String batchId) {
        List<Entry> out = new ArrayList<>();
        if (log != null && batchId != null) {
            for (Entry e : log) {
                if (e != null && batchId.equals(e.batchId)) out.add(e);
            }
        }
        return out;
    }

    /** أحدث الدفعات أولاً للعرض: معرّفات دفعات فريدة بترتيب تنازلي زمنياً. */
    public static List<String> recentBatchIds(List<Entry> log, int limit) {
        List<String> out = new ArrayList<>();
        if (log == null) return out;
        for (int i = log.size() - 1; i >= 0 && out.size() < limit; i--) {
            Entry e = log.get(i);
            if (e != null
                    && e.batchId != null
                    && !e.batchId.isEmpty()
                    && !out.contains(e.batchId)) {
                out.add(e.batchId);
            }
        }
        return out;
    }

    // ================= JSON =================

    public static String toJson(List<Entry> log) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":").append(VERSION).append(",\"entries\":[");
        boolean first = true;
        if (log != null) {
            for (Entry e : log) {
                if (e == null) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append('{');
                appendField(sb, "id", e.id, true);
                appendField(sb, "batchId", e.batchId, false);
                sb.append(",\"at\":").append(e.at);
                appendField(sb, "provider", e.provider, false);
                appendField(sb, "actionType", e.actionType, false);
                appendField(sb, "taskUuid", e.taskUuid, false);
                appendField(sb, "taskTitle", e.taskTitle, false);
                appendField(sb, "beforeAr", e.beforeAr, false);
                appendField(sb, "afterAr", e.afterAr, false);
                sb.append(",\"undone\":").append(e.undone);
                sb.append(",\"undoneAt\":").append(e.undoneAt);
                sb.append('}');
            }
        }
        sb.append("]}");
        return sb.toString();
    }

    private static void appendField(StringBuilder sb, String key, String value, boolean first) {
        if (!first) sb.append(',');
        sb.append(AgentActions.quoteJson(key))
                .append(':')
                .append(AgentActions.quoteJson(value == null ? "" : value));
    }

    /**
     * تحليل سجل محفوظ؛ null/فارغ/فاسد كلياً يعيد قائمة فارغة، والإدخالات الفاسدة فرادى تُتخطى.
     * الناتج مقصوص لـ MAX_CAP.
     */
    public static List<Entry> parseJson(String json) {
        List<Entry> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        Object root;
        try {
            root = AgentActions.parseJsonRaw(json.trim());
        } catch (AgentActions.JsonException e) {
            return out;
        }
        List<?> rawEntries = null;
        if (root instanceof List) {
            rawEntries = (List<?>) root;
        } else if (root instanceof Map) {
            Object entries = ((Map<?, ?>) root).get("entries");
            if (entries instanceof List) rawEntries = (List<?>) entries;
        }
        if (rawEntries == null) return out;
        for (Object raw : rawEntries) {
            Entry entry = parseEntry(raw);
            if (entry != null) out.add(entry);
        }
        return trimToCap(out, MAX_CAP);
    }

    private static Entry parseEntry(Object raw) {
        if (!(raw instanceof Map)) return null;
        Map<?, ?> map = (Map<?, ?>) raw;
        Entry e = new Entry();
        e.id = text(map, "id", 128);
        e.batchId = text(map, "batchId", 128);
        Long at = number(map, "at");
        if (e.batchId.isEmpty() || at == null || at <= 0) return null;
        if (e.id.isEmpty()) e.id = UUID.randomUUID().toString();
        e.at = at;
        e.provider = text(map, "provider", MAX_PROVIDER_LENGTH);
        e.actionType = text(map, "actionType", 40);
        e.taskUuid = text(map, "taskUuid", 128);
        e.taskTitle = text(map, "taskTitle", AgentActions.MAX_TITLE_LENGTH);
        e.beforeAr = text(map, "beforeAr", MAX_TEXT_LENGTH);
        e.afterAr = text(map, "afterAr", MAX_TEXT_LENGTH);
        Object undone = map.get("undone");
        e.undone = Boolean.TRUE.equals(undone);
        Long undoneAt = number(map, "undoneAt");
        e.undoneAt = e.undone && undoneAt != null ? undoneAt : 0;
        return e;
    }

    private static String text(Map<?, ?> map, String key, int maxLength) {
        Object value = map.get(key);
        if (!(value instanceof String)) return "";
        return clean((String) value, maxLength);
    }

    private static Long number(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof AgentActions.JsonNumber)
                || !((AgentActions.JsonNumber) value).isIntegral()) {
            return null;
        }
        try {
            return ((AgentActions.JsonNumber) value).longValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** قصّ + إزالة رموز التحكم (عدا لا شيء) لأمان العرض/التخزين. */
    private static String clean(String value, int maxLength) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder();
        String trimmed = value.trim();
        for (int i = 0; i < trimmed.length() && sb.length() < maxLength; i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                if (c == '\n' || c == '\t') sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }
}
