package io.github.asaso.mahami;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * صيغة مزامنة «مهامي» (JSON) ومنطق الدمج — كود Java خالص بلا اعتماد على أندرويد حتى يمكن اختباره
 * على JVM مباشرة.
 *
 * <p>الصيغة: {"app":"mahami","version":2,"exported_at":<epoch-ms>,"tasks":[
 * {"id":"<uuid>","title":"...","notes":"...","priority":0|1|2,
 * "due_date":"yyyy-MM-dd"|null,"completed":false,"deleted":false,
 * "focus_minutes":0,"created_at":<epoch-ms>,"updated_at":<epoch-ms>}]}
 */
public final class SyncJson {

    private SyncJson() {}

    // ---------------- التصدير ----------------

    public static String exportJson(List<Task> tasks, long exportedAt) {
        return exportJson(tasks, null, exportedAt);
    }

    /** تصدير: مهام بحقول موسّعة + chat توافقية محفوظة كما قُرئت (آخر 100). */
    public static String exportJson(List<Task> tasks, List<ChatMessage> chat, long exportedAt) {
        return exportJson(tasks, chat, exportedAt, 0L);
    }

    /**
     * تصدير 6.2: مثل السابق + حقل اختياري assistant_ping_at (epoch-ms) لاختبار وصول المساعد الخارجي
     * لنفس الملف. يُكتب فقط إن كان > 0، فالملفات القديمة والقرّاء القدامى لا يتأثرون (حقل إضافي
     * يُتجاهل).
     */
    public static String exportJson(
            List<Task> tasks, List<ChatMessage> chat, long exportedAt, long assistantPingAt) {
        return exportJson(tasks, chat, exportedAt, assistantPingAt, null);
    }

    /**
     * تصدير 6.3: مثل السابق + chat_cancelled اختياري — معرّفات رسائل أُلغي طلب ردها سابقاً، بسقف
     * CHAT_CANCELLED_CAP. يُكتب فقط إن لم يفرغ. منذ إلغاء مزوّد مساعدي: chat وchat_cancelled و
     * assistant_ping_at حقول توافق تُحفظ عند إعادة كتابة الملف كما قُرئت منه تماماً؛ لا تُعرض ولا
     * تُضاف رسائل جديدة (انظر README).
     */
    public static String exportJson(
            List<Task> tasks,
            List<ChatMessage> chat,
            long exportedAt,
            long assistantPingAt,
            List<String> chatCancelled) {
        return exportJson(tasks, chat, exportedAt, assistantPingAt, chatCancelled, null);
    }

    /**
     * تصدير 0.6.28: + category_icon_styles اختياري أعلى مستوى (أيقونة/لون كل تصنيف/مشروع بالاسم).
     * يُكتب فقط إن لم تفرغ الخريطة؛ القرّاء القدامى يتجاهلونه وغيابه في ملف قديم يعني استنتاجاً
     * محلياً لا فقداناً.
     */
    public static String exportJson(
            List<Task> tasks,
            List<ChatMessage> chat,
            long exportedAt,
            long assistantPingAt,
            List<String> chatCancelled,
            Map<String, CategoryIconLogic.Style> iconStyles) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"app\": \"mahami\",\n");
        sb.append("  \"version\": 3,\n");
        sb.append("  \"exported_at\": ").append(exportedAt).append(",\n");
        if (assistantPingAt > 0) {
            sb.append("  \"assistant_ping_at\": ").append(assistantPingAt).append(",\n");
        }
        sb.append("  \"tasks\": [");
        // لا صفّان بنفس المعرّف في الملف أبداً: تكرار وارد في القائمة
        // (دمج/إعادة تحميل) يُنهار لقاعدة الدمج نفسها قبل الكتابة.
        List<Task> uniqueTasks = merge(tasks, null);
        for (int i = 0; i < uniqueTasks.size(); i++) {
            Task t = uniqueTasks.get(i);
            if (i > 0) sb.append(",");
            sb.append("\n    {");
            sb.append("\"id\": ").append(quote(t.uuid));
            sb.append(", \"title\": ").append(quote(t.title == null ? "" : t.title));
            sb.append(", \"notes\": ").append(quote(t.notes == null ? "" : t.notes));
            sb.append(", \"priority\": ").append(t.priority);
            sb.append(", \"due_date\": ").append(t.dueDate == null ? "null" : quote(t.dueDate));
            sb.append(", \"completed\": ").append(t.done);
            sb.append(", \"deleted\": ").append(t.deleted);
            sb.append(", \"focus_minutes\": ").append(t.focusMinutes);
            sb.append(", \"created_at\": ").append(t.createdAt);
            sb.append(", \"updated_at\": ").append(t.updatedAt);
            // اختياري متوافق رجعياً: القرّاء القدامى يتجاهلونه، وبدونه
            // كان وقت الإكمال يضيع عند كل مزامنة.
            if (t.completedAt > 0) {
                sb.append(", \"completed_at\": ").append(t.completedAt);
            }
            if (t.reminderAt > 0) sb.append(", \"reminder_at\": ").append(t.reminderAt);
            // اختياري متوافق رجعياً (0.6.25): غيابه = حسب الإعداد
            // العام، والقرّاء القدامى يتجاهلونه دون كسر الصيغة.
            if (t.reminderAdvanceMinutes >= 0) {
                sb.append(", \"reminder_advance_minutes\": ")
                        .append(ReminderTimingLogic.sanitizeTaskAdvance(t.reminderAdvanceMinutes));
            }
            if (t.isRecurring()) {
                sb.append(", \"recurrence\": ").append(quote(t.recurrence));
                sb.append(", \"recurrence_interval\": ").append(Math.max(1, t.recurrenceInterval));
            }
            if (t.category != null && !t.category.trim().isEmpty())
                sb.append(", \"category\": ").append(quote(t.category.trim()));
            if (t.tags != null && !t.tags.trim().isEmpty())
                sb.append(", \"tags\": ").append(quote(t.tags.trim()));
            if (t.sortOrder != 0) sb.append(", \"sort_order\": ").append(t.sortOrder);
            if (t.project != null && !t.project.trim().isEmpty())
                sb.append(", \"project\": ").append(quote(t.project.trim()));
            if (t.attachmentNames != null && !t.attachmentNames.trim().isEmpty())
                sb.append(", \"attachment_names\": ").append(quote(t.attachmentNames.trim()));
            if (t.subtasks != null && !t.subtasks.isEmpty()) {
                sb.append(", \"subtasks\": [");
                for (int j = 0; j < t.subtasks.size(); j++) {
                    Task.Subtask sub = t.subtasks.get(j);
                    if (j > 0) sb.append(", ");
                    sb.append("{\"id\": ").append(quote(sub.id == null ? "" : sub.id));
                    sb.append(", \"title\": ").append(quote(sub.title == null ? "" : sub.title));
                    sb.append(", \"done\": ").append(sub.done).append("}");
                }
                sb.append("]");
            }
            sb.append("}");
        }
        if (!uniqueTasks.isEmpty()) sb.append("\n  ");
        sb.append("]");
        if (chat != null && !chat.isEmpty()) {
            List<ChatMessage> capped = capChat(chat);
            sb.append(",\n  \"chat\": [");
            for (int i = 0; i < capped.size(); i++) {
                ChatMessage m = capped.get(i);
                if (i > 0) sb.append(",");
                sb.append("\n    {\"id\": ").append(quote(m.uuid));
                sb.append(", \"role\": ").append(quote("user".equals(m.role) ? "user" : "muse"));
                sb.append(", \"text\": ").append(quote(m.text == null ? "" : m.text));
                sb.append(", \"created_at\": ").append(m.createdAt).append("}");
            }
            sb.append("\n  ]");
        }
        if (iconStyles != null && !iconStyles.isEmpty()) {
            sb.append(",\n  \"category_icon_styles\": ")
                    .append(CategoryIconLogic.stylesToJson(iconStyles));
        }
        List<String> cancelled = capChatCancelled(chatCancelled);
        if (!cancelled.isEmpty()) {
            sb.append(",\n  \"chat_cancelled\": [");
            for (int i = 0; i < cancelled.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(quote(cancelled.get(i)));
            }
            sb.append("]");
        }
        sb.append("\n}\n");
        return sb.toString();
    }

    static String quote(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                default:
                    if (ch < 0x20) sb.append(String.format(Locale.US, "\\u%04x", (int) ch));
                    else sb.append(ch);
            }
        }
        return sb.append('"').toString();
    }

    // ---------------- الاستيراد والتحقق ----------------

    /** يستخرج كتلة JSON من نص ملصوق قد يحوي شرحاً أو أسوار كود. */
    public static String extractJson(String text) {
        if (text == null) return null;
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) return null;
        return text.substring(start, end + 1);
    }

    /**
     * يحلّل نص مزامنة ويتحقق منه ويعيد المهام. يرمي IllegalArgumentException برسالة عربية واضحة عند
     * أي خلل، دون لمس البيانات.
     */
    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String f(String lang, String template, Object... args) {
        return AgentActionFormat.f(lang, template, args);
    }

    public static List<Task> parseTasks(String text, long now) {
        return parseTasks(text, now, "ar");
    }

    public static List<Task> parseTasks(String text, long now, String lang) {
        String json = extractJson(text);
        if (json == null) {
            throw new IllegalArgumentException(
                    tr(lang, "لم أجد بيانات JSON في النص. الصق بيانات المزامنة كاملة كما وصلتك."));
        }
        Object root;
        try {
            root = new Parser(json, lang).parse();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    f(
                            lang,
                            "بيانات المزامنة غير سليمة (%s). لم يتغيّر شيء في مهامك.",
                            e.getMessage()));
        }
        if (!(root instanceof Map)) {
            throw new IllegalArgumentException(
                    tr(lang, "صيغة البيانات غير متوقعة: الجذر ليس كائن JSON."));
        }
        Map<?, ?> map = (Map<?, ?>) root;
        Object app = map.get("app");
        if (app != null && !"mahami".equals(app) && !"مهامي".equals(app)) {
            throw new IllegalArgumentException(
                    f(lang, "هذه البيانات ليست من تطبيق «مهامي» (app=%s).", app));
        }
        Object tasksObj = map.get("tasks");
        if (!(tasksObj instanceof List)) {
            throw new IllegalArgumentException(tr(lang, "لا توجد قائمة \"tasks\" في البيانات."));
        }
        List<?> rawTasks = (List<?>) tasksObj;
        if (rawTasks.size() > 5000) {
            throw new IllegalArgumentException(
                    f(lang, "عدد المهام في البيانات كبير جداً (%s).", rawTasks.size()));
        }
        long exportedAt = map.containsKey("exported_at") ? parseTime(map.get("exported_at"), 0) : 0;
        List<Task> out = new ArrayList<>();
        for (int i = 0; i < rawTasks.size(); i++) {
            Object item = rawTasks.get(i);
            if (!(item instanceof Map)) {
                throw new IllegalArgumentException(
                        f(lang, "المهمة رقم %s ليست كائناً صالحاً.", i + 1));
            }
            Map<?, ?> m = (Map<?, ?>) item;
            Task t = new Task();

            Object id = m.get("id");
            if (id == null || (id instanceof String && ((String) id).trim().isEmpty())) {
                t.uuid = UUID.randomUUID().toString();
            } else if (id instanceof String) {
                t.uuid = ((String) id).trim();
            } else {
                throw new IllegalArgumentException(f(lang, "معرّف المهمة رقم %s غير صالح.", i + 1));
            }

            t.deleted = parseBool(m.get("deleted"), false);
            Object title = m.get("title");
            t.title = title instanceof String ? ((String) title).trim() : "";
            if (t.title.isEmpty() && !t.deleted) {
                throw new IllegalArgumentException(f(lang, "المهمة رقم %s بلا عنوان.", i + 1));
            }
            Object notes = m.get("notes");
            t.notes = notes instanceof String ? (String) notes : "";

            t.priority = clamp((int) parseNumber(m.get("priority"), 1), 0, 2);

            Object due = m.get("due_date");
            if (due == null || (due instanceof String && ((String) due).trim().isEmpty())) {
                t.dueDate = null;
            } else if (due instanceof String && isValidDate(((String) due).trim())) {
                t.dueDate = ((String) due).trim();
            } else {
                throw new IllegalArgumentException(
                        f(
                                lang,
                                "تاريخ استحقاق المهمة «%s» غير صالح؛ الصيغة المطلوبة yyyy-MM-dd.",
                                t.title));
            }

            Object completed = m.containsKey("completed") ? m.get("completed") : m.get("done");
            t.done = parseBool(completed, false);
            t.focusMinutes = Math.max(0, (int) parseNumber(m.get("focus_minutes"), 0));
            t.reminderAt = m.containsKey("reminder_at") ? parseTime(m.get("reminder_at"), 0) : 0;
            t.reminderAdvanceMinutes =
                    m.containsKey("reminder_advance_minutes")
                            ? ReminderTimingLogic.sanitizeTaskAdvance(
                                    (int) parseNumber(m.get("reminder_advance_minutes"), -1))
                            : -1;
            Object rec = m.get("recurrence");
            t.recurrence = rec instanceof String ? ((String) rec).trim() : "none";
            if (!t.recurrence.equals("daily")
                    && !t.recurrence.equals("weekly")
                    && !t.recurrence.equals("monthly")
                    && !t.recurrence.equals("every_n")) {
                t.recurrence = "none";
            }
            t.recurrenceInterval =
                    clamp((int) parseNumber(m.get("recurrence_interval"), 1), 1, 365);
            Object cat = m.get("category");
            t.category = cat instanceof String ? ((String) cat).trim() : "";
            Object tags = m.get("tags");
            if (tags instanceof String) t.tags = ((String) tags).trim();
            else if (tags instanceof List) {
                StringBuilder tb = new StringBuilder();
                for (Object tag : (List<?>) tags) {
                    if (tag instanceof String && !((String) tag).trim().isEmpty()) {
                        if (tb.length() > 0) tb.append(",");
                        tb.append(((String) tag).trim());
                    }
                }
                t.tags = tb.toString();
            } else t.tags = "";
            t.sortOrder = (long) parseNumber(m.get("sort_order"), 0);
            Object proj = m.get("project");
            t.project = proj instanceof String ? ((String) proj).trim() : "";
            Object att = m.get("attachment_names");
            t.attachmentNames = att instanceof String ? ((String) att).trim() : "";
            t.subtasks = parseSubtasks(m.get("subtasks"));
            t.completedAt = m.containsKey("completed_at") ? parseTime(m.get("completed_at"), 0) : 0;
            if (!t.done) t.completedAt = 0;
            long rawUpdated = m.containsKey("updated_at") ? parseTime(m.get("updated_at"), 0) : 0;
            long rawCreated = m.containsKey("created_at") ? parseTime(m.get("created_at"), 0) : 0;
            // إكمال الناقص فقط: updated_at غائب لا يُخترع «الآن» فيفوز
            // على تعديلات حقيقية أحدث منه؛ يُستكمل من created_at ثم
            // exported_at ثم الآن أخيراً. وcreated_at الغائب من updated.
            t.updatedAt = repairUpdatedAt(rawUpdated, rawCreated, exportedAt, now);
            t.createdAt = rawCreated > 0 ? rawCreated : t.updatedAt;
            if (t.updatedAt < t.createdAt) t.updatedAt = t.createdAt;
            out.add(t);
        }
        return out;
    }

    public static final int CHAT_CAP = 100;

    public static class SyncData {
        public final List<Task> tasks;
        public final List<ChatMessage> chat;

        /** exported_at كما في الملف؛ 0 إن غاب/غير صالح (6.2 لكشف القِدَم). */
        public final long exportedAt;

        /** assistant_ping_at كما في الملف؛ 0 إن غاب (ملف قديم/لم يُختبر). */
        public final long assistantPingAt;

        /** معرّفات إلغاء توافقية كما في الملف؛ فارغة في الملفات القديمة. */
        public final List<String> chatCancelled;

        /** أنماط أيقونات واردة؛ فارغة في الملفات القديمة. */
        public final Map<String, CategoryIconLogic.Style> categoryIconStyles;

        public SyncData(List<Task> tasks, List<ChatMessage> chat) {
            this(tasks, chat, 0L, 0L);
        }

        public SyncData(
                List<Task> tasks, List<ChatMessage> chat, long exportedAt, long assistantPingAt) {
            this(tasks, chat, exportedAt, assistantPingAt, null);
        }

        public SyncData(
                List<Task> tasks,
                List<ChatMessage> chat,
                long exportedAt,
                long assistantPingAt,
                List<String> chatCancelled) {
            this(tasks, chat, exportedAt, assistantPingAt, chatCancelled, null);
        }

        public SyncData(
                List<Task> tasks,
                List<ChatMessage> chat,
                long exportedAt,
                long assistantPingAt,
                List<String> chatCancelled,
                Map<String, CategoryIconLogic.Style> categoryIconStyles) {
            this.tasks = tasks;
            this.chat = chat;
            this.exportedAt = exportedAt;
            this.assistantPingAt = assistantPingAt;
            this.chatCancelled = capChatCancelled(chatCancelled);
            this.categoryIconStyles =
                    categoryIconStyles == null
                            ? new LinkedHashMap<String, CategoryIconLogic.Style>()
                            : CategoryIconLogic.copyStyles(categoryIconStyles);
        }
    }

    /** دمج اختبار الوصول: الأحدث يفوز، وغيابه (0) لا يمحو قيمة قائمة. */
    public static long mergeAssistantPingAt(long localPingAt, long remotePingAt) {
        return Math.max(Math.max(0L, localPingAt), Math.max(0L, remotePingAt));
    }

    /** سقف معرّفات الإلغاء المحفوظة/المزامنة (آخرها زمنياً بترتيب الإضافة). */
    public static final int CHAT_CANCELLED_CAP = 100;

    /** تنقية قائمة إلغاء: بلا فارغ/مكرر، وبسقف آخر CHAT_CANCELLED_CAP. */
    public static List<String> capChatCancelled(List<String> ids) {
        List<String> out = new ArrayList<>();
        if (ids != null)
            for (String id : ids) {
                if (id == null || id.trim().isEmpty()) continue;
                String clean = id.trim();
                out.remove(clean); // الأحدث موضعاً يفوز عند التكرار
                out.add(clean);
            }
        if (out.size() > CHAT_CANCELLED_CAP) {
            return new ArrayList<>(out.subList(out.size() - CHAT_CANCELLED_CAP, out.size()));
        }
        return out;
    }

    /** دمج إلغاءات باتحاد المعرّفات (المحلي بعد الوارد فيبقى الأحدث). */
    public static List<String> mergeChatCancelled(List<String> local, List<String> remote) {
        List<String> all = new ArrayList<>();
        if (remote != null) all.addAll(remote);
        if (local != null) all.addAll(local);
        return capChatCancelled(all);
    }

    /** يحلّل ملف المزامنة كاملاً: مهام + حقول توافق + طابعا التصدير والping. */
    public static SyncData parseSync(String text, long now) {
        return parseSync(text, now, "ar");
    }

    public static SyncData parseSync(String text, long now, String lang) {
        List<Task> tasks = parseTasks(text, now, lang);
        List<ChatMessage> chat = new ArrayList<>();
        long exportedAt = 0L;
        long assistantPingAt = 0L;
        List<String> chatCancelled = new ArrayList<>();
        Map<String, CategoryIconLogic.Style> iconStyles = new LinkedHashMap<>();
        String json = extractJson(text);
        if (json != null) {
            try {
                Object root = new Parser(json, lang).parse();
                if (root instanceof Map) {
                    Map<?, ?> rootMap = (Map<?, ?>) root;
                    // بلا بديل "الآن": غياب الطابع معلومة لكشف التباعد
                    exportedAt =
                            rootMap.containsKey("exported_at")
                                    ? parseTime(rootMap.get("exported_at"), 0)
                                    : 0L;
                    assistantPingAt =
                            rootMap.containsKey("assistant_ping_at")
                                    ? parseTime(rootMap.get("assistant_ping_at"), 0)
                                    : 0L;
                    Object cancelledObj = rootMap.get("chat_cancelled");
                    if (cancelledObj instanceof List) {
                        for (Object item : (List<?>) cancelledObj) {
                            if (item instanceof String && !((String) item).trim().isEmpty()) {
                                chatCancelled.add(((String) item).trim());
                            }
                        }
                    }
                    Object stylesObj = rootMap.get("category_icon_styles");
                    if (stylesObj instanceof Map) {
                        iconStyles = CategoryIconLogic.stylesFromJson(jsonValue(stylesObj)).styles;
                    }
                    Object chatObj = rootMap.get("chat");
                    if (chatObj instanceof List) {
                        for (Object item : (List<?>) chatObj) {
                            if (!(item instanceof Map)) continue;
                            Map<?, ?> m = (Map<?, ?>) item;
                            Object id = m.get("id");
                            Object txt = m.get("text");
                            if (!(id instanceof String)
                                    || ((String) id).trim().isEmpty()
                                    || !(txt instanceof String)) continue;
                            String role = "user".equals(m.get("role")) ? "user" : "assistant";
                            ChatMessage msg =
                                    new ChatMessage(
                                            ((String) id).trim(),
                                            "claude",
                                            role,
                                            (String) txt,
                                            parseTime(m.get("created_at"), now));
                            msg.read = false;
                            chat.add(msg);
                        }
                    }
                }
            } catch (IllegalArgumentException ignored) {
                // المهام حُلّلت بنجاح؛ محادثة تالفة لا تُسقط المزامنة كلها.
            }
        }
        return new SyncData(
                tasks, capChat(chat), exportedAt, assistantPingAt, chatCancelled, iconStyles);
    }

    /** إعادة كتابة قيمة JSON محللة (لتمرير حقل الأنماط لمنطقه). */
    private static String jsonValue(Object value) {
        if (value == null) return "null";
        if (value instanceof String) return quote((String) value);
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        if (value instanceof List) {
            StringBuilder sb = new StringBuilder("[");
            List<?> list = (List<?>) value;
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(jsonValue(list.get(i)));
            }
            return sb.append("]").toString();
        }
        if (value instanceof Map) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet()) {
                if (!first) sb.append(",");
                first = false;
                sb.append(quote(String.valueOf(e.getKey())))
                        .append(":")
                        .append(jsonValue(e.getValue()));
            }
            return sb.append("}").toString();
        }
        return "null";
    }

    /** دمج محادثة توافقية باتحاد المعرّفات (للنسخ/التوافق)، بسقف CHAT_CAP. */
    public static List<ChatMessage> mergeChat(List<ChatMessage> local, List<ChatMessage> remote) {
        Map<String, ChatMessage> byId = new LinkedHashMap<>();
        if (local != null)
            for (ChatMessage m : local) {
                if (m.uuid != null) byId.put(m.uuid, m);
            }
        if (remote != null)
            for (ChatMessage m : remote) {
                if (m.uuid == null) continue;
                ChatMessage existing = byId.get(m.uuid);
                if (existing == null) byId.put(m.uuid, m);
                else {
                    // أعلام الإلغاء/الإخفاء لا تتراجع عند الدمج
                    existing.cancelled = existing.cancelled || m.cancelled;
                    existing.hidden = existing.hidden || m.hidden;
                }
            }
        List<ChatMessage> out = new ArrayList<>(byId.values());
        java.util.Collections.sort(
                out,
                new java.util.Comparator<ChatMessage>() {
                    @Override
                    public int compare(ChatMessage a, ChatMessage b) {
                        int c = Long.compare(a.createdAt, b.createdAt);
                        return c != 0
                                ? c
                                : String.valueOf(a.uuid).compareTo(String.valueOf(b.uuid));
                    }
                });
        return capChat(out);
    }

    public static List<ChatMessage> capChat(List<ChatMessage> chat) {
        if (chat == null) return new ArrayList<>();
        List<ChatMessage> sorted = new ArrayList<>(chat);
        java.util.Collections.sort(
                sorted,
                new java.util.Comparator<ChatMessage>() {
                    @Override
                    public int compare(ChatMessage a, ChatMessage b) {
                        int c = Long.compare(a.createdAt, b.createdAt);
                        return c != 0
                                ? c
                                : String.valueOf(a.uuid).compareTo(String.valueOf(b.uuid));
                    }
                });
        if (sorted.size() > CHAT_CAP) {
            return new ArrayList<>(sorted.subList(sorted.size() - CHAT_CAP, sorted.size()));
        }
        return sorted;
    }

    public static List<Task.Subtask> parseSubtasks(Object obj) {
        List<Task.Subtask> out = new ArrayList<>();
        if (obj instanceof List) {
            for (Object item : (List<?>) obj) {
                if (item instanceof Map) {
                    Map<?, ?> m = (Map<?, ?>) item;
                    Object title = m.get("title");
                    if (!(title instanceof String) || ((String) title).trim().isEmpty()) continue;
                    Object id = m.get("id");
                    String sid =
                            id instanceof String && !((String) id).trim().isEmpty()
                                    ? ((String) id).trim()
                                    : UUID.randomUUID().toString();
                    out.add(
                            new Task.Subtask(
                                    sid, ((String) title).trim(), parseBool(m.get("done"), false)));
                } else if (item instanceof String && !((String) item).trim().isEmpty()) {
                    out.add(
                            new Task.Subtask(
                                    UUID.randomUUID().toString(), ((String) item).trim(), false));
                }
                if (out.size() >= 100) break;
            }
        }
        return out;
    }

    /** ترميز الخطوات الفرعية لتخزينها في عمود نصي واحد بقاعدة البيانات. */
    public static String subtasksToJson(List<Task.Subtask> subtasks) {
        if (subtasks == null || subtasks.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < subtasks.size(); i++) {
            Task.Subtask sub = subtasks.get(i);
            if (i > 0) sb.append(",");
            sb.append("{\"id\":").append(quote(sub.id == null ? "" : sub.id));
            sb.append(",\"title\":").append(quote(sub.title == null ? "" : sub.title));
            sb.append(",\"done\":").append(sub.done).append("}");
        }
        return sb.append("]").toString();
    }

    public static List<Task.Subtask> subtasksFromJson(String json) {
        if (json == null || json.trim().isEmpty()) return new ArrayList<>();
        try {
            return parseSubtasks(new Parser(json.trim()).parse());
        } catch (IllegalArgumentException e) {
            return new ArrayList<>();
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static boolean isValidDate(String s) {
        if (!s.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        int month = Integer.parseInt(s.substring(5, 7));
        int day = Integer.parseInt(s.substring(8, 10));
        return month >= 1 && month <= 12 && day >= 1 && day <= 31;
    }

    private static boolean parseBool(Object v, boolean fallback) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).doubleValue() != 0;
        if (v instanceof String) return "true".equalsIgnoreCase(((String) v).trim());
        return fallback;
    }

    private static double parseNumber(Object v, double fallback) {
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof String) {
            try {
                return Double.parseDouble(((String) v).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    /** يقبل epoch بالمللي ثانية (رقم) أو نص ISO-8601. */
    private static long parseTime(Object v, long fallback) {
        if (v instanceof Number) {
            long n = ((Number) v).longValue();
            // ثوانٍ بدل مللي ثانية؟ حوّلها.
            if (n > 0 && n < 100000000000L) n *= 1000L;
            return n > 0 ? n : fallback;
        }
        if (v instanceof String) {
            String s = ((String) v).trim();
            String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd"
            };
            for (String p : patterns) {
                try {
                    SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                    f.setLenient(false);
                    if (p.endsWith("'Z'")) f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                    return f.parse(s).getTime();
                } catch (ParseException ignored) {
                    // جرّب النمط التالي
                }
            }
        }
        return fallback;
    }

    // ---------------- الدمج: الأحدث يفوز لكل مهمة ----------------

    /** هامش مستقبل مقبول لاختلاف ساعات الأجهزة قبل قصّ updated_at. */
    public static final long MAX_FUTURE_SKEW_MS = 7L * 24 * 3600 * 1000;

    /**
     * إصلاح updated_at الناقص/الفاسد فقط دون اختراع حداثة: غائب أو صفر/سالب يُستكمل من created_at
     * ثم exported_at ثم now. قيمة مستقبلية بأكثر من أسبوع عن now (ساعة جهاز مختلة) تُقصّ إلى now
     * حتى لا تفوز على كل تعديل لاحق إلى الأبد. قيمة سليمة لا تُمسّ.
     */
    public static long repairUpdatedAt(long updatedAt, long createdAt, long exportedAt, long now) {
        long repaired = updatedAt;
        if (repaired <= 0) repaired = createdAt;
        if (repaired <= 0) repaired = exportedAt;
        if (repaired <= 0) repaired = now;
        // قصّ المستقبل فقط إن كان now طابعاً واقعياً (epoch-ms حديث)؛
        // قيم اختبار صغيرة لا تعني أن كل الطوابع مستقبلية فاسدة
        if (now > 1000000000000L && repaired > now + MAX_FUTURE_SKEW_MS) {
            repaired = now;
        }
        return Math.max(0L, repaired);
    }

    /** إحصاءات دمج واحدة للتشخيص المحلي (لا تدخل ملف المزامنة). */
    public static class MergeStats {
        public int conflicts; // نفس uuid بمحتوى مختلف
        public int tieConflicts; // تعارض بupdated_at متساوٍ
        public int filledFields; // حقول فارغة أُكملت من النسخة الأخرى
        public int duplicateRows; // صفوف زائدة بنفس uuid انهارت
    }

    public static class MergeResult {
        public final List<Task> tasks;
        public final MergeStats stats;

        MergeResult(List<Task> tasks, MergeStats stats) {
            this.tasks = tasks;
            this.stats = stats;
        }
    }

    /**
     * يدمج قائمتين حسب uuid: النسخة الأحدث (updated_at) تفوز، مع الاحتفاظ بأكبر focus_minutes وأقدم
     * created_at حتى لا تضيع دقائق التركيز. عند التعادل يفوز الحذف (tombstone) حتى لا تعود مهمة
     * محذوفة، وإلا الأكمل محتوى، وإلا المحلي (حتمي). الحقول الفارغة في الفائز تُكمل من الخاسر فقط
     * (لا طغيان على قيمة موجودة). صفوف مكررة بنفس uuid داخل أي قائمة تنهار بالقاعدة نفسها.
     */
    public static List<Task> merge(List<Task> local, List<Task> remote) {
        return mergeWithStats(local, remote).tasks;
    }

    public static MergeResult mergeWithStats(List<Task> local, List<Task> remote) {
        MergeStats stats = new MergeStats();
        Map<String, Task> byUuid = collapse(local, stats);
        // التطابق الطبيعي محلي/وارد ليس «صفاً مكرراً»؛ المكرر ما زاد
        // داخل القائمة الواحدة فقط (collapse يعدّه).
        for (Task incoming : collapse(remote, stats).values()) {
            Task existing = byUuid.get(incoming.uuid);
            if (existing == null) {
                byUuid.put(incoming.uuid, incoming);
            } else {
                Task winner = resolveConflict(existing, incoming, stats);
                winner.uuid = incoming.uuid;
                winner.id = existing.id != 0 ? existing.id : incoming.id;
                byUuid.put(incoming.uuid, winner);
            }
        }
        return new MergeResult(new ArrayList<>(byUuid.values()), stats);
    }

    /** انهيار صفوف نفس uuid داخل قائمة واحدة بقاعدة التعارض نفسها. */
    private static Map<String, Task> collapse(List<Task> tasks, MergeStats stats) {
        Map<String, Task> byUuid = new LinkedHashMap<>();
        if (tasks == null) return byUuid;
        for (Task incoming : tasks) {
            if (incoming == null || incoming.uuid == null || incoming.uuid.trim().isEmpty())
                continue;
            String uuid = incoming.uuid.trim();
            Task existing = byUuid.get(uuid);
            if (existing == null) {
                Task copy = incoming.copy();
                copy.uuid = uuid;
                byUuid.put(uuid, copy);
            } else {
                stats.duplicateRows++;
                Task winner = resolveConflict(existing, incoming, stats);
                winner.uuid = uuid;
                winner.id = existing.id != 0 ? existing.id : incoming.id;
                byUuid.put(uuid, winner);
            }
        }
        return byUuid;
    }

    private static Task resolveConflict(Task existing, Task incoming, MergeStats stats) {
        Task a = existing.copy();
        Task b = incoming.copy();
        // إصلاح طوابع ناقصة قبل المقارنة حتى لا يفوز صفر/فراغ صدفة
        a.updatedAt =
                repairUpdatedAt(a.updatedAt, a.createdAt, 0, Math.max(a.updatedAt, b.updatedAt));
        b.updatedAt =
                repairUpdatedAt(b.updatedAt, b.createdAt, 0, Math.max(a.updatedAt, b.updatedAt));
        boolean differ = !a.sameContent(b);
        if (differ) stats.conflicts++;
        Task winner;
        Task loser;
        if (b.updatedAt > a.updatedAt) {
            winner = b;
            loser = a;
        } else if (a.updatedAt > b.updatedAt) {
            winner = a;
            loser = b;
        } else {
            if (differ) stats.tieConflicts++;
            if (b.deleted && !a.deleted) {
                winner = b;
                loser = a;
            } else if (a.deleted && !b.deleted) {
                winner = a;
                loser = b;
            } else if (DuplicateLogic.completenessScore(b) > DuplicateLogic.completenessScore(a)) {
                winner = b;
                loser = a;
            } else {
                winner = a;
                loser = b;
            }
        }
        winner.focusMinutes = Math.max(a.focusMinutes, b.focusMinutes);
        long created =
                Math.min(
                        a.createdAt > 0 ? a.createdAt : Long.MAX_VALUE,
                        b.createdAt > 0 ? b.createdAt : Long.MAX_VALUE);
        winner.createdAt = created == Long.MAX_VALUE ? Math.max(a.updatedAt, b.updatedAt) : created;
        winner.updatedAt = Math.max(a.updatedAt, b.updatedAt);
        if (!winner.deleted) fillMissing(winner, loser, stats);
        return winner;
    }

    /** إكمال الحقول الفارغة في الفائز من الخاسر؛ الموجود لا يُستبدل. */
    private static void fillMissing(Task winner, Task loser, MergeStats stats) {
        if (isBlank(winner.notes) && !isBlank(loser.notes)) {
            winner.notes = loser.notes;
            stats.filledFields++;
        }
        if (isBlank(winner.category) && !isBlank(loser.category)) {
            winner.category = loser.category;
            stats.filledFields++;
        }
        if (isBlank(winner.project) && !isBlank(loser.project)) {
            winner.project = loser.project;
            stats.filledFields++;
        }
        if (isBlank(winner.tags) && !isBlank(loser.tags)) {
            winner.tags = loser.tags;
            stats.filledFields++;
        }
        if (isBlank(winner.attachmentNames) && !isBlank(loser.attachmentNames)) {
            winner.attachmentNames = loser.attachmentNames;
            stats.filledFields++;
        }
        if ((winner.subtasks == null || winner.subtasks.isEmpty())
                && loser.subtasks != null
                && !loser.subtasks.isEmpty()) {
            winner.subtasks = new ArrayList<>();
            for (Task.Subtask sub : loser.subtasks) {
                winner.subtasks.add(sub.copy());
            }
            stats.filledFields++;
        }
        if (winner.dueDate == null && loser.dueDate != null) {
            winner.dueDate = loser.dueDate;
            stats.filledFields++;
        }
        if (winner.reminderAt <= 0 && loser.reminderAt > 0) {
            winner.reminderAt = loser.reminderAt;
            stats.filledFields++;
        }
        if (winner.reminderAdvanceMinutes < 0 && loser.reminderAdvanceMinutes >= 0) {
            winner.reminderAdvanceMinutes = loser.reminderAdvanceMinutes;
            stats.filledFields++;
        }
        if (!winner.isRecurring() && loser.isRecurring()) {
            winner.recurrence = loser.recurrence;
            winner.recurrenceInterval = Math.max(1, loser.recurrenceInterval);
            stats.filledFields++;
        }
        if (winner.done && winner.completedAt <= 0 && loser.completedAt > 0) {
            winner.completedAt = loser.completedAt;
            stats.filledFields++;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** عدد المهام التي تغيّرت فعلياً بين قائمتين (لرسائل الحالة). */
    public static int countChanges(List<Task> before, List<Task> after) {
        Map<String, Task> old = new HashMap<>();
        if (before != null) {
            for (Task t : before)
                if (t != null && t.uuid != null) {
                    old.put(t.uuid, t);
                }
        }
        int changes = 0;
        if (after == null) return 0;
        for (Task t : after) {
            if (t == null) continue;
            Task o = old.get(t.uuid);
            if (o == null || !o.sameContent(t)) changes++;
        }
        return changes;
    }

    // ---------------- محلّل JSON بسيط وآمن ----------------

    static final class Parser {
        // حدود دفاعية ضد ملف/رد خبيث: تعشيش عميق كان يسبب
        // StackOverflowError (لا يلتقطه catch Exception فيسقط
        // التطبيق)، وقوائم ضخمة تستنزف الذاكرة قبل فحص السقوف
        // الأعلى (5000 مهمة). البنية المشروعة عمقها ~4 وعدد
        // قيمها بضع عشرات الآلاف كحد أقصى.
        private static final int MAX_DEPTH = 32;
        private static final int MAX_VALUES = 500000;
        private static final int MAX_STRING_CHARS = 1000000;

        private final String s;
        private final String lang;
        private int pos;
        private int values;

        Parser(String s) {
            this(s, "ar");
        }

        Parser(String s, String lang) {
            this.s = s;
            this.lang = lang;
        }

        Object parse() {
            Object v = value();
            ws();
            if (pos != s.length()) throw error("نص زائد بعد نهاية JSON");
            return v;
        }

        private IllegalArgumentException error(String msg) {
            return new IllegalArgumentException(f(lang, "%s عند الموضع %s", tr(lang, msg), pos));
        }

        private void ws() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++;
                else break;
            }
        }

        private char peek() {
            ws();
            if (pos >= s.length()) throw error("نهاية مفاجئة للبيانات");
            return s.charAt(pos);
        }

        private Object value() {
            return value(0);
        }

        private Object value(int depth) {
            if (depth > MAX_DEPTH) throw error("تداخل JSON أعمق من المسموح");
            if (++values > MAX_VALUES) throw error("JSON أكبر من المسموح");
            char c = peek();
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (c == 't') {
                expect("true");
                return Boolean.TRUE;
            }
            if (c == 'f') {
                expect("false");
                return Boolean.FALSE;
            }
            if (c == 'n') {
                expect("null");
                return null;
            }
            return number();
        }

        private void expect(String literal) {
            if (!s.regionMatches(pos, literal, 0, literal.length())) {
                throw error("قيمة غير متوقعة");
            }
            pos += literal.length();
        }

        private Map<String, Object> object(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            if (peek() == '}') {
                pos++;
                return map;
            }
            while (true) {
                if (peek() != '"') throw error("مفتاح كائن غير صالح");
                String key = string();
                if (peek() != ':') throw error("ينقص ':' بعد المفتاح");
                pos++;
                map.put(key, value(depth + 1));
                char c = peek();
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == '}') {
                    pos++;
                    return map;
                }
                throw error("ينقص ',' أو '}' في الكائن");
            }
        }

        private List<Object> array(int depth) {
            List<Object> list = new ArrayList<>();
            pos++; // [
            if (peek() == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(value(depth + 1));
                char c = peek();
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == ']') {
                    pos++;
                    return list;
                }
                throw error("ينقص ',' أو ']' في القائمة");
            }
        }

        private String string() {
            StringBuilder sb = new StringBuilder();
            pos++; // "
            while (true) {
                if (sb.length() > MAX_STRING_CHARS) {
                    throw error("نص JSON أطول من المسموح");
                }
                if (pos >= s.length()) throw error("نص غير منتهٍ");
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= s.length()) throw error("هروب غير مكتمل");
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            if (pos + 4 > s.length()) throw error("\\u غير مكتمل");
                            try {
                                sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            } catch (NumberFormatException ex) {
                                throw error("\\u غير صالح");
                            }
                            pos += 4;
                            break;
                        default:
                            throw error(f(lang, "هروب غير معروف \\%s", e));
                    }
                } else {
                    sb.append(c);
                }
            }
        }

        private Double number() {
            int start = pos;
            while (pos < s.length() && "-+0123456789.eE".indexOf(s.charAt(pos)) >= 0) pos++;
            if (start == pos) throw error("قيمة غير متوقعة");
            try {
                return Double.valueOf(s.substring(start, pos));
            } catch (NumberFormatException e) {
                throw error("رقم غير صالح");
            }
        }
    }
}
