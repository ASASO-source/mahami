package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * فلاتر ذكية محفوظة خالصة لإصدار 6.0 (بلا أندرويد، قابل للاختبار على JVM): تعريف فلتر مركّب
 * (بحث/مشروع/تصنيف/وسم/أولوية دنيا/حالة استحقاق/حالة إكمال)، تطبيقه على قائمة، فلاتر عربية جاهزة،
 * وتسلسل JSON لفلاتر المستخدم (التخزين على المنسق).
 *
 * <p>اتفاقات موثقة: - كل الشروط AND؛ الحقل الفارغ/null (وminPriority=-1 وANY) يعني «بلا شرط». فلتر
 * بلا أي شرط يطابق كل المهام الحية. - المحذوفة ناعماً لا تطابق أبداً. تاريخ استحقاق فاسد = بلا
 * تاريخ. - THIS_WEEK = من اليوم حتى +6 أيام شاملاً الطرفين (أسبوع متحرك، لا أسبوع تقويمي)؛ المتأخرة
 * لا تدخل فيه (لها OVERDUE). - project/category: قيمة «بدون مشروع»/«بدون تصنيف» تعني الحقل الفارغ
 * تحديداً (قيد: مشروع/تصنيف حقيقي بهذا الاسم يلتبس بها). - البحث والوسم والمشروع/التصنيف بمطابقة
 * عربية متسامحة (DuplicateLogic.normalizeTitle: همزات/تاء مربوطة/تشكيل لا تفرق). البحث جزء من
 * العنوان أو الملاحظات أو المشروع أو التصنيف أو الوسوم. الوسم يطابق وسماً كاملاً من حقل tags (صيغة
 * «#وسم #وسم»، وتُقبل الفواصل) مع/بلا # في الفلتر. - JSON: {"version":1,"filters":[...]} ويُقبل جذر
 * مصفوفة؛ التحليل متسامح عنصرياً كقوالب TemplatesLogic، وbuiltIn لا يُحفظ.
 */
public final class SmartFilters {

    private SmartFilters() {}

    private static String tf(String lang, String template, Object... args) {
        String translated = I18n.translate(lang, template);
        try {
            return String.format(I18n.localeFor(lang), translated, args);
        } catch (Exception e) {
            return translated;
        }
    }

    public static final String NO_PROJECT = "بدون مشروع";
    public static final String NO_CATEGORY = "بدون تصنيف";

    public static final int MAX_FILTERS = 50;
    public static final int MAX_NAME_LENGTH = 60;
    public static final int MAX_QUERY_LENGTH = 100;
    public static final int MAX_LABEL_LENGTH = 50;

    /** شرط الاستحقاق. */
    public enum DueFilter {
        ANY("any", "أي استحقاق"),
        OVERDUE("overdue", "متأخرة"),
        TODAY("today", "اليوم"),
        TOMORROW("tomorrow", "غداً"),
        THIS_WEEK("this_week", "هذا الأسبوع"),
        NO_DATE("no_date", "بلا تاريخ"),
        HAS_DATE("has_date", "لها تاريخ");

        private final String key;
        private final String labelAr;

        DueFilter(String key, String labelAr) {
            this.key = key;
            this.labelAr = labelAr;
        }

        public String key() {
            return key;
        }

        public String labelAr() {
            return labelAr;
        }

        public String label(String lang) {
            return I18n.translate(lang, labelAr);
        }

        /** من مفتاح key()؛ غير المعروف = ANY. */
        public static DueFilter fromKey(String key) {
            if (key != null) {
                for (DueFilter filter : values()) {
                    if (filter.key.equals(key)) return filter;
                }
            }
            return ANY;
        }
    }

    /** شرط الإكمال. */
    public enum StatusFilter {
        ANY("any", "الكل"),
        OPEN("open", "مفتوحة"),
        DONE("done", "مكتملة");

        private final String key;
        private final String labelAr;

        StatusFilter(String key, String labelAr) {
            this.key = key;
            this.labelAr = labelAr;
        }

        public String key() {
            return key;
        }

        public String labelAr() {
            return labelAr;
        }

        public String label(String lang) {
            return I18n.translate(lang, labelAr);
        }

        public static StatusFilter fromKey(String key) {
            if (key != null) {
                for (StatusFilter filter : values()) {
                    if (filter.key.equals(key)) return filter;
                }
            }
            return ANY;
        }
    }

    /** تعريف فلتر محفوظ. */
    public static class SmartFilter {
        public String id = "";
        public String name = "";

        /** نص بحث حر أو فارغ. */
        public String query = "";

        /** مشروع محدد أو NO_PROJECT أو فارغ = أي. */
        public String project = "";

        /** تصنيف محدد أو NO_CATEGORY أو فارغ = أي. */
        public String category = "";

        /** وسم واحد مع/بلا # أو فارغ = أي. */
        public String tag = "";

        /** أولوية دنيا 0..2، و-1 = بلا شرط. */
        public int minPriority = -1;

        public DueFilter due = DueFilter.ANY;
        public StatusFilter status = StatusFilter.ANY;
        public boolean builtIn;

        public SmartFilter() {}

        public SmartFilter(String id, String name) {
            this.id = id;
            this.name = name;
        }

        /** بلا أي شرط فعلي (يطابق كل الحية). */
        public boolean isEmpty() {
            return isBlank(query)
                    && isBlank(project)
                    && isBlank(category)
                    && isBlank(tag)
                    && minPriority < 0
                    && (due == null || due == DueFilter.ANY)
                    && (status == null || status == StatusFilter.ANY);
        }

        public SmartFilter copy() {
            SmartFilter copy = new SmartFilter(id, name);
            copy.query = query;
            copy.project = project;
            copy.category = category;
            copy.tag = tag;
            copy.minPriority = minPriority;
            copy.due = due;
            copy.status = status;
            copy.builtIn = builtIn;
            return copy;
        }

        /** وصف عربي موجز للشروط لعرضه تحت اسم الفلتر. */
        public String describeAr() {
            return describe("ar");
        }

        /** وصف موجز للشروط بلغة الواجهة لعرضه تحت اسم الفلتر. */
        public String describe(String lang) {
            List<String> parts = new ArrayList<>();
            if (!isBlank(query)) {
                parts.add(tf(lang, "بحث «%s»", query.trim()));
            }
            if (!isBlank(project)) {
                parts.add(tf(lang, "مشروع %s", I18n.translate(lang, project.trim())));
            }
            if (!isBlank(category)) {
                parts.add(tf(lang, "تصنيف %s", I18n.translate(lang, category.trim())));
            }
            if (!isBlank(tag)) {
                parts.add(tf(lang, "وسم #%s", stripHash(tag.trim())));
            }
            if (minPriority >= 0) {
                parts.add(
                        I18n.translate(
                                lang,
                                minPriority >= 2
                                        ? "أولوية عالية"
                                        : minPriority == 1 ? "أولوية متوسطة فأعلى" : "أي أولوية"));
            }
            if (due != null && due != DueFilter.ANY) parts.add(due.label(lang));
            if (status != null && status != StatusFilter.ANY) {
                parts.add(status.label(lang));
            }
            if (parts.isEmpty()) return I18n.translate(lang, "كل المهام");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                if (i > 0) sb.append(" • ");
                sb.append(parts.get(i));
            }
            return sb.toString();
        }
    }

    // ================= فلاتر جاهزة =================

    /** ستة فلاتر عربية جاهزة (نسخ جديدة كل استدعاء). */
    public static List<SmartFilter> builtInFilters() {
        List<SmartFilter> out = new ArrayList<>();

        SmartFilter overdue = new SmartFilter("builtin-overdue", "متأخرة");
        overdue.due = DueFilter.OVERDUE;
        overdue.status = StatusFilter.OPEN;
        out.add(overdue);

        SmartFilter today = new SmartFilter("builtin-today", "مستحقة اليوم");
        today.due = DueFilter.TODAY;
        today.status = StatusFilter.OPEN;
        out.add(today);

        SmartFilter week = new SmartFilter("builtin-week", "هذا الأسبوع");
        week.due = DueFilter.THIS_WEEK;
        week.status = StatusFilter.OPEN;
        out.add(week);

        SmartFilter high = new SmartFilter("builtin-high", "أولوية عالية مفتوحة");
        high.minPriority = 2;
        high.status = StatusFilter.OPEN;
        out.add(high);

        SmartFilter noDate = new SmartFilter("builtin-no-date", "بلا تاريخ مفتوحة");
        noDate.due = DueFilter.NO_DATE;
        noDate.status = StatusFilter.OPEN;
        out.add(noDate);

        SmartFilter done = new SmartFilter("builtin-done", "مكتملة");
        done.status = StatusFilter.DONE;
        out.add(done);

        for (SmartFilter filter : out) filter.builtIn = true;
        return out;
    }

    // ================= التطبيق =================

    /** هل تطابق المهمة الفلتر؟ (محذوفة/null = لا؛ فلتر null = الكل الحي) */
    public static boolean matches(SmartFilter filter, Task task, long now) {
        if (task == null || task.deleted) return false;
        if (filter == null) return true;

        StatusFilter status = filter.status == null ? StatusFilter.ANY : filter.status;
        if (status == StatusFilter.OPEN && task.done) return false;
        if (status == StatusFilter.DONE && !task.done) return false;

        if (filter.minPriority >= 0 && task.priority < Math.min(2, filter.minPriority)) {
            return false;
        }

        DueFilter due = filter.due == null ? DueFilter.ANY : filter.due;
        if (due != DueFilter.ANY && !matchesDue(due, task, now)) return false;

        if (!matchesLabel(filter.project, task.project, NO_PROJECT)) {
            return false;
        }
        if (!matchesLabel(filter.category, task.category, NO_CATEGORY)) {
            return false;
        }
        if (!isBlank(filter.tag) && !hasTag(task, filter.tag)) return false;
        if (!isBlank(filter.query) && !matchesQuery(filter.query, task)) {
            return false;
        }
        return true;
    }

    private static boolean matchesDue(DueFilter due, Task task, long now) {
        boolean hasDate = isValidDate(task.dueDate);
        String today = RecurrenceLogic.todayString(now);
        switch (due) {
            case OVERDUE:
                return hasDate && task.dueDate.compareTo(today) < 0;
            case TODAY:
                return hasDate && task.dueDate.equals(today);
            case TOMORROW:
                return hasDate && task.dueDate.equals(shiftDate(now, 1));
            case THIS_WEEK:
                return hasDate
                        && task.dueDate.compareTo(today) >= 0
                        && task.dueDate.compareTo(shiftDate(now, 6)) <= 0;
            case NO_DATE:
                return !hasDate;
            case HAS_DATE:
                return hasDate;
            default:
                return true;
        }
    }

    /**
     * المهام المطابقة مرتبة: أولوية تنازلياً، استحقاق تصاعدياً (بلا تاريخ أخيراً)، تذكير، إنشاء،
     * عنوان (نمط ProductivityLogic). عناصرها مراجع الأصل؛ القائمة جديدة.
     */
    public static List<Task> apply(SmartFilter filter, List<Task> tasks, long now) {
        List<Task> out = new ArrayList<>();
        if (tasks != null) {
            for (Task task : tasks) {
                if (matches(filter, task, now)) out.add(task);
            }
        }
        Collections.sort(out, RESULT_ORDER);
        return out;
    }

    public static int count(SmartFilter filter, List<Task> tasks, long now) {
        int n = 0;
        if (tasks != null) {
            for (Task task : tasks) if (matches(filter, task, now)) n++;
        }
        return n;
    }

    /** وسوم مهمة مفككة (بلا #) من حقل tags. */
    public static List<String> parseTags(Task task) {
        List<String> out = new ArrayList<>();
        if (task == null || task.tags == null) return out;
        for (String part : task.tags.split("[\\s,،;]+")) {
            String tag = stripHash(part.trim());
            if (!tag.isEmpty()) out.add(tag);
        }
        return out;
    }

    public static boolean hasTag(Task task, String tag) {
        if (isBlank(tag)) return false;
        String wanted = DuplicateLogic.normalizeTitle(stripHash(tag.trim()));
        if (wanted.isEmpty()) return false;
        for (String candidate : parseTags(task)) {
            if (wanted.equals(DuplicateLogic.normalizeTitle(candidate))) {
                return true;
            }
        }
        return false;
    }

    /** أخطاء تحقق عربية لفلتر قبل حفظه (فارغة = صالح). */
    public static List<String> validate(SmartFilter filter) {
        List<String> errors = new ArrayList<>();
        if (filter == null) {
            errors.add("الفلتر مفقود");
            return errors;
        }
        if (isBlank(filter.name)) {
            errors.add("اسم الفلتر فارغ");
        } else if (filter.name.trim().length() > MAX_NAME_LENGTH) {
            errors.add("اسم الفلتر أطول من " + MAX_NAME_LENGTH + " حرف");
        }
        if (filter.minPriority < -1 || filter.minPriority > 2) {
            errors.add("الأولوية الدنيا خارج -1..2");
        }
        if (filter.query != null && filter.query.trim().length() > MAX_QUERY_LENGTH) {
            errors.add("نص البحث أطول من " + MAX_QUERY_LENGTH + " حرف");
        }
        return errors;
    }

    // ================= JSON =================

    public static class ParseResult {
        public final List<SmartFilter> filters = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();

        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static String toJson(List<SmartFilter> filters) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":1,\"filters\":[");
        boolean first = true;
        if (filters != null) {
            for (SmartFilter filter : filters) {
                if (filter == null) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append("{\"id\":").append(V6Json.quote(safe(filter.id)));
                sb.append(",\"name\":").append(V6Json.quote(safe(filter.name)));
                sb.append(",\"query\":").append(V6Json.quote(safe(filter.query)));
                sb.append(",\"project\":").append(V6Json.quote(safe(filter.project)));
                sb.append(",\"category\":").append(V6Json.quote(safe(filter.category)));
                sb.append(",\"tag\":").append(V6Json.quote(safe(filter.tag)));
                sb.append(",\"min_priority\":")
                        .append(Math.max(-1, Math.min(2, filter.minPriority)));
                sb.append(",\"due\":")
                        .append(
                                V6Json.quote(
                                        (filter.due == null ? DueFilter.ANY : filter.due).key()));
                sb.append(",\"status\":")
                        .append(
                                V6Json.quote(
                                        (filter.status == null ? StatusFilter.ANY : filter.status)
                                                .key()));
                sb.append('}');
            }
        }
        return sb.append("]}").toString();
    }

    /**
     * تحليل JSON فلاتر متسامحاً: عنصر فاسد/بلا اسم يُتخطى مع خطأ، مفاتيح due/status غير المعروفة
     * تصبح ANY، والقيم تُقصّ للنطاقات. نص فارغ = نتيجة فارغة بلا أخطاء.
     */
    public static ParseResult fromJson(String json) {
        ParseResult result = new ParseResult();
        if (json == null || json.trim().isEmpty()) return result;
        Object root;
        try {
            root = V6Json.parse(json);
        } catch (IllegalArgumentException e) {
            result.errors.add("JSON الفلاتر غير صالح: " + e.getMessage());
            return result;
        }
        List<Object> rawFilters = V6Json.asArray(root);
        if (rawFilters == null) {
            java.util.Map<String, Object> map = V6Json.asObject(root);
            if (map != null) rawFilters = V6Json.asArray(map.get("filters"));
        }
        if (rawFilters == null) {
            result.errors.add("JSON الفلاتر بلا مصفوفة filters");
            return result;
        }
        for (int i = 0; i < rawFilters.size(); i++) {
            if (result.filters.size() >= MAX_FILTERS) {
                result.errors.add("تجاوز عدد الفلاتر الحد " + MAX_FILTERS + " — تُخطي الباقي");
                break;
            }
            java.util.Map<String, Object> map = V6Json.asObject(rawFilters.get(i));
            String prefix = "فلتر " + (i + 1) + ": ";
            if (map == null) {
                result.errors.add(prefix + "ليس كائن JSON — تُخطي");
                continue;
            }
            SmartFilter filter = new SmartFilter();
            filter.id = V6Json.clamp(V6Json.str(map, "id", ""), 64);
            if (filter.id.isEmpty()) {
                filter.id = UUID.randomUUID().toString();
            }
            filter.name = V6Json.clamp(V6Json.str(map, "name", ""), MAX_NAME_LENGTH);
            if (filter.name.isEmpty()) {
                result.errors.add(prefix + "الاسم فارغ — تُخطي");
                continue;
            }
            filter.query = V6Json.clamp(V6Json.str(map, "query", ""), MAX_QUERY_LENGTH);
            filter.project = V6Json.clamp(V6Json.str(map, "project", ""), MAX_LABEL_LENGTH);
            filter.category = V6Json.clamp(V6Json.str(map, "category", ""), MAX_LABEL_LENGTH);
            filter.tag = V6Json.clamp(V6Json.str(map, "tag", ""), MAX_LABEL_LENGTH);
            filter.minPriority = Math.max(-1, Math.min(2, V6Json.integer(map, "min_priority", -1)));
            filter.due = DueFilter.fromKey(V6Json.str(map, "due", "any"));
            filter.status = StatusFilter.fromKey(V6Json.str(map, "status", "any"));
            filter.builtIn = false;
            result.filters.add(filter);
        }
        return result;
    }

    /** اختصار: الفلاتر الصالحة فقط. */
    public static List<SmartFilter> parseFilters(String json) {
        return fromJson(json).filters;
    }

    // ================= أدوات =================

    private static final Comparator<Task> RESULT_ORDER =
            new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    if (a.priority != b.priority) {
                        return b.priority - a.priority;
                    }
                    String dueA = isValidDate(a.dueDate) ? a.dueDate : "9999-12-31";
                    String dueB = isValidDate(b.dueDate) ? b.dueDate : "9999-12-31";
                    int byDue = dueA.compareTo(dueB);
                    if (byDue != 0) return byDue;
                    long remA = a.reminderAt > 0 ? a.reminderAt : Long.MAX_VALUE;
                    long remB = b.reminderAt > 0 ? b.reminderAt : Long.MAX_VALUE;
                    if (remA != remB) return remA < remB ? -1 : 1;
                    if (a.createdAt != b.createdAt) {
                        return a.createdAt < b.createdAt ? -1 : 1;
                    }
                    return safeTitle(a).compareTo(safeTitle(b));
                }
            };

    private static boolean matchesLabel(String wanted, String actual, String emptySentinel) {
        if (isBlank(wanted)) return true;
        String actualTrimmed = actual == null ? "" : actual.trim();
        if (emptySentinel.equals(wanted.trim())) {
            return actualTrimmed.isEmpty();
        }
        return DuplicateLogic.normalizeTitle(wanted)
                .equals(DuplicateLogic.normalizeTitle(actualTrimmed));
    }

    private static boolean matchesQuery(String query, Task task) {
        String needle = DuplicateLogic.normalizeTitle(query);
        if (needle.isEmpty()) return true;
        String haystack =
                DuplicateLogic.normalizeTitle(
                        safe(task.title)
                                + " "
                                + safe(task.notes)
                                + " "
                                + safe(task.project)
                                + " "
                                + safe(task.category)
                                + " "
                                + safe(task.tags));
        return haystack.contains(needle);
    }

    private static String stripHash(String tag) {
        String text = tag == null ? "" : tag.trim();
        while (text.startsWith("#")) text = text.substring(1);
        return text.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String safeTitle(Task task) {
        return task.title == null ? "" : task.title.trim();
    }

    private static String shiftDate(long now, int days) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.add(Calendar.DAY_OF_MONTH, days);
        return RecurrenceLogic.formatDate(cal);
    }

    private static boolean isValidDate(String date) {
        if (date == null || date.length() != 10) return false;
        Calendar cal = RecurrenceLogic.parseDate(date);
        return cal != null && date.equals(RecurrenceLogic.formatDate(cal));
    }
}
