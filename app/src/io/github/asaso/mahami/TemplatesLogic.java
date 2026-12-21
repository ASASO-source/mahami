package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.UUID;

/**
 * منطق قوالب المهام/المشاريع خالص لإصدار 6.0 (بلا أندرويد، قابل للاختبار على JVM): نموذج قالب بمهام
 * وإزاحات أيام نسبية، قوالب عربية جاهزة، إنشاء مهام حقيقية من قالب بتاريخ بداية، وبناء قالب من مهام
 * موجودة، وتسلسل/تحليل JSON لقوالب المستخدم (التخزين على المنسق).
 *
 * <p>اتفاقات موثقة: - dueOffsetDays نسبي لتاريخ البداية (0 = يوم البداية، سالب = قبله)، وnull يعني
 * مهمة بلا استحقاق. - instantiate ينشئ مهام جديدة كلياً (uuid جديد، مفتوحة، sortOrder بترتيب
 * القالب) ولا يلمس القالب. مشروع المهام: projectOverride إن مُرّر (حتى فارغاً = بلا مشروع)، وإلا
 * project القالب، وإلا اسم القالب نفسه (القالب يولّد مشروعه). تصنيف المهمة: تصنيفها الخاص وإلا
 * تصنيف القالب. - تاريخ بداية فاسد في instantiate يقع على اليوم (تسامح مقصود على نمط بقية المنطق)؛
 * validate يبلّغ عن مشاكل القالب قبلها. - JSON: {"version":1,"templates":[...]} ويُقبل أيضاً جذر
 * مصفوفة. التحليل متسامح على مستوى العناصر: قالب/مهمة فاسدة تُتخطى مع تسجيل خطأ عربي في
 * ParseResult.errors ولا تُسقط البقية. القيم خارج النطاق تُقصّ (أولوية 0..2، إزاحة ‎-365..3650‎،
 * أطوال نصوص). - builtIn لا يُحفظ في JSON: ما يُقرأ منه قوالب مستخدم دائماً.
 */
public final class TemplatesLogic {

    private TemplatesLogic() {}

    public static final int MAX_TEMPLATES = 100;
    public static final int MAX_TASKS_PER_TEMPLATE = 100;
    public static final int MAX_SUBTASKS_PER_TASK = 30;
    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_NOTES_LENGTH = 1000;
    public static final int MAX_LABEL_LENGTH = 50;
    public static final int MIN_OFFSET_DAYS = -365;
    public static final int MAX_OFFSET_DAYS = 3650;

    // ================= النموذج =================

    /** مهمة داخل قالب (خطواتها = مهام فرعية عند الإنشاء). */
    public static class TemplateTask {
        public String title = "";
        public String notes = "";

        /** 0 منخفضة، 1 متوسطة، 2 عالية. */
        public int priority = 1;

        /** إزاحة أيام عن تاريخ البداية، أو null = بلا استحقاق. */
        public Integer dueOffsetDays;

        public String category = "";
        public String tags = "";

        /** none/daily/weekly/monthly/every_n */
        public String recurrence = RecurrenceLogic.NONE;

        public int recurrenceInterval = 1;
        public final List<String> subtasks = new ArrayList<>();

        public TemplateTask() {}

        public TemplateTask(String title, int priority, Integer dueOffsetDays, String... subtasks) {
            this.title = title;
            this.priority = priority;
            this.dueOffsetDays = dueOffsetDays;
            if (subtasks != null) {
                for (String subtask : subtasks) this.subtasks.add(subtask);
            }
        }

        public TemplateTask copy() {
            TemplateTask copy = new TemplateTask();
            copy.title = title;
            copy.notes = notes;
            copy.priority = priority;
            copy.dueOffsetDays = dueOffsetDays;
            copy.category = category;
            copy.tags = tags;
            copy.recurrence = recurrence;
            copy.recurrenceInterval = recurrenceInterval;
            copy.subtasks.addAll(subtasks);
            return copy;
        }
    }

    public static class Template {
        public String id = "";
        public String name = "";
        public String description = "";

        /** مشروع المهام المنشأة (فارغ = اسم القالب). */
        public String project = "";

        /** تصنيف افتراضي لمهام القالب. */
        public String category = "";

        public boolean builtIn;
        public final List<TemplateTask> tasks = new ArrayList<>();

        public Template() {}

        public Template(
                String id, String name, String description, String project, String category) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.project = project;
            this.category = category;
        }

        public Template add(TemplateTask task) {
            if (task != null) tasks.add(task);
            return this;
        }

        public Template copy() {
            Template copy = new Template(id, name, description, project, category);
            copy.builtIn = builtIn;
            for (TemplateTask task : tasks) copy.tasks.add(task.copy());
            return copy;
        }
    }

    // ================= قوالب جاهزة =================

    /** أربعة قوالب عربية جاهزة (نسخ جديدة كل استدعاء، آمنة للتعديل). */
    public static List<Template> builtInTemplates() {
        List<Template> out = new ArrayList<>();

        Template study =
                new Template(
                        "builtin-study",
                        "خطة مذاكرة امتحان",
                        "تحضير منظم لامتحان خلال أسبوعين",
                        "دراسة",
                        "دراسة");
        study.builtIn = true;
        study.add(
                new TemplateTask(
                        "حصر المنهج وتقسيمه على الأيام",
                        2,
                        0,
                        "قائمة بالدروس/الفصول",
                        "توزيعها على أيام المذاكرة"));
        study.add(new TemplateTask("مذاكرة الجزء الأول وحل تدريباته", 2, 1));
        study.add(new TemplateTask("مذاكرة الجزء الثاني وحل تدريباته", 2, 3));
        study.add(
                new TemplateTask(
                        "حل امتحان سابق كامل بتوقيت حقيقي", 2, 6, "تصحيح ومراجعة الأخطاء"));
        study.add(new TemplateTask("مراجعة الملخصات والنقاط الصعبة", 1, 9));
        study.add(
                new TemplateTask(
                        "مراجعة خفيفة أخيرة وتجهيز الأدوات",
                        1,
                        13,
                        "بطاقة/رقم الجلوس",
                        "أدوات الكتابة",
                        "نوم مبكر"));
        out.add(study);

        Template work =
                new Template(
                        "builtin-work",
                        "إطلاق مشروع عمل",
                        "خطوات إطلاق مشروع أو تسليم عمل مهم",
                        "عمل",
                        "شغل");
        work.builtIn = true;
        work.add(new TemplateTask("تحديد الهدف والنطاق ومعايير النجاح", 2, 0));
        work.add(
                new TemplateTask(
                        "تقسيم العمل وتوزيع المسؤوليات",
                        2,
                        1,
                        "قائمة مهام",
                        "مسؤول وموعد لكل مهمة"));
        work.add(new TemplateTask("اجتماع انطلاق مع الفريق/العميل", 1, 2));
        work.add(
                new TemplateTask(
                        "نقطة مراجعة منتصف الطريق",
                        2,
                        7,
                        "ما أُنجز",
                        "ما تأخر ولماذا",
                        "تعديل الخطة"));
        work.add(new TemplateTask("مراجعة الجودة قبل التسليم", 2, 12));
        work.add(new TemplateTask("التسليم وجمع الملاحظات", 2, 14));
        work.add(new TemplateTask("توثيق الدروس المستفادة", 0, 16));
        out.add(work);

        Template travel =
                new Template(
                        "builtin-travel", "تحضير سفر", "تجهيزات رحلة قبل موعدها", "سفر", "شخصي");
        travel.builtIn = true;
        travel.add(new TemplateTask("حجز الطيران/النقل والإقامة", 2, -21));
        travel.add(
                new TemplateTask(
                        "التحقق من الجواز والتأشيرة والتأمين",
                        2,
                        -14,
                        "صلاحية الجواز",
                        "متطلبات التأشيرة"));
        travel.add(new TemplateTask("قائمة أغراض الحقيبة", 1, -7));
        travel.add(new TemplateTask("تجهيز العملة والشرائح والبطاقات", 1, -3));
        travel.add(
                new TemplateTask(
                        "حزم الحقيبة ووزنها", 2, -1, "وثائق السفر", "أدوية أساسية", "شواحن"));
        travel.add(new TemplateTask("التوجه للمطار/محطة الانطلاق", 2, 0));
        out.add(travel);

        Template home =
                new Template(
                        "builtin-home",
                        "ترتيب وصيانة المنزل",
                        "جولة ترتيب وصيانة دورية للمنزل",
                        "منزل",
                        "منزل");
        home.builtIn = true;
        home.add(new TemplateTask("فرز غرفة المعيشة والتخلص من الزائد", 1, 0));
        home.add(new TemplateTask("تنظيف المطبخ وفرز المؤن منتهية الصلاحية", 1, 1));
        home.add(
                new TemplateTask(
                        "فحص السباكة والكهرباء والتسريبات",
                        2,
                        2,
                        "حنفيات",
                        "مصابيح محترقة",
                        "فلاتر"));
        home.add(new TemplateTask("غسل/تبديل الستائر والمفروشات الموسمية", 0, 4));
        home.add(new TemplateTask("شراء نواقص المنزل والمنظفات", 1, 5));
        TemplateTask weekly = new TemplateTask("مراجعة أسبوعية سريعة للمنزل", 0, 7);
        weekly.recurrence = RecurrenceLogic.WEEKLY;
        home.add(weekly);
        out.add(home);

        return out;
    }

    // ================= الإنشاء من قالب =================

    /** إنشاء مهام القالب بتاريخ بداية yyyy-MM-dd (مشروع القالب/اسمه). */
    public static List<Task> instantiate(Template template, String startDate, long now) {
        return instantiate(template, startDate, now, null, "ar");
    }

    /** كما instantiate؛ مهام القالب المدمج تُترجم بلغة الواجهة عند الإنشاء. */
    public static List<Task> instantiate(
            Template template, String startDate, long now, String projectOverride, String lang) {
        List<Task> out = instantiateRaw(template, startDate, now, projectOverride);
        if (template != null && template.builtIn && lang != null && !"ar".equals(lang)) {
            // العناوين/الخطوات/المشروع/التصنيف المدمجة مفاتيح ترجمة؛
            // بيانات المستخدم (قالب غير مدمج) لا تُلمس أبداً.
            for (Task task : out) {
                task.title = I18n.translate(lang, task.title);
                if (task.notes != null && !task.notes.isEmpty()) {
                    task.notes = I18n.translate(lang, task.notes);
                }
                if (task.project != null && !task.project.isEmpty()) {
                    task.project = I18n.translate(lang, task.project);
                }
                if (task.category != null && !task.category.isEmpty()) {
                    task.category = I18n.translate(lang, task.category);
                }
                if (task.subtasks != null) {
                    for (Task.Subtask subtask : task.subtasks) {
                        subtask.title = I18n.translate(lang, subtask.title);
                    }
                }
            }
        }
        return out;
    }

    /**
     * مثل instantiate مع تجاوز المشروع: null = قاعدة القالب، أي نص آخر (حتى فارغ) يُستخدم كما هو
     * بعد القصّ. قالب null/بلا مهام صالحة يعيد قائمة فارغة. مهام بعنوان فارغ تُتخطى.
     */
    public static List<Task> instantiate(
            Template template, String startDate, long now, String projectOverride) {
        return instantiate(template, startDate, now, projectOverride, "ar");
    }

    private static List<Task> instantiateRaw(
            Template template, String startDate, long now, String projectOverride) {
        List<Task> out = new ArrayList<>();
        if (template == null) return out;
        Calendar start = RecurrenceLogic.parseDate(startDate);
        if (start == null || !isValidDate(startDate)) {
            start = RecurrenceLogic.parseDate(RecurrenceLogic.todayString(now));
        }
        String project =
                projectOverride != null
                        ? projectOverride.trim()
                        : firstNonEmpty(template.project, template.name);
        int order = 0;
        for (TemplateTask templateTask : template.tasks) {
            if (templateTask == null
                    || templateTask.title == null
                    || templateTask.title.trim().isEmpty()) {
                continue;
            }
            Task task = new Task();
            task.id = 0;
            task.uuid = UUID.randomUUID().toString();
            task.title = templateTask.title.trim();
            task.notes = templateTask.notes == null ? "" : templateTask.notes.trim();
            task.priority = clampPriority(templateTask.priority);
            if (templateTask.dueOffsetDays != null) {
                Calendar due = (Calendar) start.clone();
                due.add(Calendar.DAY_OF_MONTH, clampOffset(templateTask.dueOffsetDays));
                task.dueDate = RecurrenceLogic.formatDate(due);
            }
            task.done = false;
            task.deleted = false;
            task.createdAt = now;
            task.updatedAt = now;
            task.category = firstNonEmpty(templateTask.category, template.category);
            task.tags = templateTask.tags == null ? "" : templateTask.tags.trim();
            task.project = project;
            task.recurrence = validRecurrence(templateTask.recurrence);
            task.recurrenceInterval = Math.max(1, Math.min(365, templateTask.recurrenceInterval));
            task.sortOrder = order++;
            task.subtasks = new ArrayList<>();
            for (String subtask : templateTask.subtasks) {
                if (subtask == null || subtask.trim().isEmpty()) continue;
                task.subtasks.add(
                        new Task.Subtask(UUID.randomUUID().toString(), subtask.trim(), false));
            }
            out.add(task);
        }
        return out;
    }

    /**
     * بناء قالب مستخدم من مهام موجودة («حفظ كقالب»): الإزاحة = الفرق بالأيام بين baseDate واستحقاق
     * المهمة (بلا استحقاق صالح = null)، المحذوفة تُتخطى، حالة الإكمال لا تُحفظ. مشروع/تصنيف القالب
     * من أول مهمة تحمل قيمة. baseDate فاسد = اليوم.
     */
    public static Template templateFromTasks(
            String name, List<Task> tasks, String baseDate, long now) {
        Template template = new Template();
        template.id = UUID.randomUUID().toString();
        template.name = name == null ? "" : name.trim();
        template.builtIn = false;
        String base = isValidDate(baseDate) ? baseDate : RecurrenceLogic.todayString(now);
        if (tasks != null) {
            for (Task task : tasks) {
                if (task == null
                        || task.deleted
                        || task.title == null
                        || task.title.trim().isEmpty()) {
                    continue;
                }
                if (template.project.isEmpty()
                        && task.project != null
                        && !task.project.trim().isEmpty()) {
                    template.project = task.project.trim();
                }
                if (template.category.isEmpty()
                        && task.category != null
                        && !task.category.trim().isEmpty()) {
                    template.category = task.category.trim();
                }
                TemplateTask templateTask = new TemplateTask();
                templateTask.title = task.title.trim();
                templateTask.notes = task.notes == null ? "" : task.notes.trim();
                templateTask.priority = clampPriority(task.priority);
                templateTask.dueOffsetDays =
                        isValidDate(task.dueDate)
                                ? (int) RecurrenceLogic.daysBetween(base, task.dueDate)
                                : null;
                templateTask.category = task.category == null ? "" : task.category.trim();
                templateTask.tags = task.tags == null ? "" : task.tags.trim();
                templateTask.recurrence = validRecurrence(task.recurrence);
                templateTask.recurrenceInterval =
                        Math.max(1, Math.min(365, task.recurrenceInterval));
                if (task.subtasks != null) {
                    for (Task.Subtask subtask : task.subtasks) {
                        if (subtask != null
                                && subtask.title != null
                                && !subtask.title.trim().isEmpty()) {
                            templateTask.subtasks.add(subtask.title.trim());
                        }
                    }
                }
                template.tasks.add(templateTask);
            }
        }
        return template;
    }

    /** أخطاء تحقق عربية للقالب (فارغة = صالح للإنشاء/الحفظ). */
    public static List<String> validate(Template template) {
        List<String> errors = new ArrayList<>();
        if (template == null) {
            errors.add("القالب مفقود");
            return errors;
        }
        if (template.name == null || template.name.trim().isEmpty()) {
            errors.add("اسم القالب فارغ");
        } else if (template.name.trim().length() > MAX_NAME_LENGTH) {
            errors.add("اسم القالب أطول من " + MAX_NAME_LENGTH + " حرف");
        }
        if (template.tasks.isEmpty()) {
            errors.add("القالب بلا مهام");
        }
        if (template.tasks.size() > MAX_TASKS_PER_TEMPLATE) {
            errors.add("مهام القالب أكثر من " + MAX_TASKS_PER_TEMPLATE);
        }
        for (int i = 0; i < template.tasks.size(); i++) {
            TemplateTask task = template.tasks.get(i);
            String prefix = "مهمة القالب " + (i + 1) + ": ";
            if (task == null || task.title == null || task.title.trim().isEmpty()) {
                errors.add(prefix + "العنوان فارغ");
                continue;
            }
            if (task.title.trim().length() > MAX_TITLE_LENGTH) {
                errors.add(prefix + "العنوان أطول من " + MAX_TITLE_LENGTH + " حرف");
            }
            if (task.priority < 0 || task.priority > 2) {
                errors.add(prefix + "الأولوية خارج 0..2");
            }
            if (task.dueOffsetDays != null
                    && (task.dueOffsetDays < MIN_OFFSET_DAYS
                            || task.dueOffsetDays > MAX_OFFSET_DAYS)) {
                errors.add(prefix + "إزاحة الأيام خارج النطاق");
            }
            if (task.subtasks.size() > MAX_SUBTASKS_PER_TASK) {
                errors.add(prefix + "الخطوات أكثر من " + MAX_SUBTASKS_PER_TASK);
            }
        }
        return errors;
    }

    // ================= JSON =================

    public static class ParseResult {
        public final List<Template> templates = new ArrayList<>();

        /** أخطاء/تخطيات بالعربية؛ القوالب الصالحة في templates رغمها. */
        public final List<String> errors = new ArrayList<>();

        public boolean ok() {
            return errors.isEmpty();
        }
    }

    /** تسلسل قوالب (المستخدم عادة) إلى JSON قابل للحفظ. */
    public static String toJson(List<Template> templates) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":1,\"templates\":[");
        boolean first = true;
        if (templates != null) {
            for (Template template : templates) {
                if (template == null) continue;
                if (!first) sb.append(',');
                first = false;
                appendTemplateJson(sb, template);
            }
        }
        return sb.append("]}").toString();
    }

    public static String toJson(Template template) {
        List<Template> single = new ArrayList<>();
        if (template != null) single.add(template);
        return toJson(single);
    }

    private static void appendTemplateJson(StringBuilder sb, Template template) {
        sb.append("{\"id\":").append(V6Json.quote(safe(template.id)));
        sb.append(",\"name\":").append(V6Json.quote(safe(template.name)));
        sb.append(",\"description\":").append(V6Json.quote(safe(template.description)));
        sb.append(",\"project\":").append(V6Json.quote(safe(template.project)));
        sb.append(",\"category\":").append(V6Json.quote(safe(template.category)));
        sb.append(",\"tasks\":[");
        boolean first = true;
        for (TemplateTask task : template.tasks) {
            if (task == null) continue;
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"title\":").append(V6Json.quote(safe(task.title)));
            sb.append(",\"notes\":").append(V6Json.quote(safe(task.notes)));
            sb.append(",\"priority\":").append(clampPriority(task.priority));
            sb.append(",\"due_offset_days\":")
                    .append(
                            task.dueOffsetDays == null
                                    ? "null"
                                    : String.valueOf(clampOffset(task.dueOffsetDays)));
            sb.append(",\"category\":").append(V6Json.quote(safe(task.category)));
            sb.append(",\"tags\":").append(V6Json.quote(safe(task.tags)));
            sb.append(",\"recurrence\":").append(V6Json.quote(validRecurrence(task.recurrence)));
            sb.append(",\"recurrence_interval\":")
                    .append(Math.max(1, Math.min(365, task.recurrenceInterval)));
            sb.append(",\"subtasks\":[");
            boolean firstSub = true;
            for (String subtask : task.subtasks) {
                if (subtask == null) continue;
                if (!firstSub) sb.append(',');
                firstSub = false;
                sb.append(V6Json.quote(subtask));
            }
            sb.append("]}");
        }
        sb.append("]}");
    }

    /**
     * تحليل JSON قوالب متسامحاً (انظر اتفاقات الترويسة). نص فارغ يعيد نتيجة فارغة بلا أخطاء (أول
     * تشغيل)؛ JSON فاسد بنيوياً يعيد خطأ واحداً وقائمة فارغة.
     */
    public static ParseResult fromJson(String json) {
        ParseResult result = new ParseResult();
        if (json == null || json.trim().isEmpty()) return result;
        Object root;
        try {
            root = V6Json.parse(json);
        } catch (IllegalArgumentException e) {
            result.errors.add("JSON القوالب غير صالح: " + e.getMessage());
            return result;
        }
        List<Object> rawTemplates = V6Json.asArray(root);
        if (rawTemplates == null) {
            java.util.Map<String, Object> map = V6Json.asObject(root);
            if (map != null) rawTemplates = V6Json.asArray(map.get("templates"));
        }
        if (rawTemplates == null) {
            result.errors.add("JSON القوالب بلا مصفوفة templates");
            return result;
        }
        for (int i = 0; i < rawTemplates.size(); i++) {
            if (result.templates.size() >= MAX_TEMPLATES) {
                result.errors.add("تجاوز عدد القوالب الحد " + MAX_TEMPLATES + " — تُخطي الباقي");
                break;
            }
            Template template = parseTemplate(rawTemplates.get(i), i + 1, result.errors);
            if (template != null) result.templates.add(template);
        }
        return result;
    }

    /** اختصار: القوالب الصالحة فقط (الأخطاء تُهمل). */
    public static List<Template> parseTemplates(String json) {
        return fromJson(json).templates;
    }

    private static Template parseTemplate(Object raw, int index, List<String> errors) {
        java.util.Map<String, Object> map = V6Json.asObject(raw);
        String prefix = "قالب " + index + ": ";
        if (map == null) {
            errors.add(prefix + "ليس كائن JSON — تُخطي");
            return null;
        }
        Template template = new Template();
        template.id = V6Json.clamp(V6Json.str(map, "id", ""), 64);
        if (template.id.isEmpty()) {
            template.id = UUID.randomUUID().toString();
        }
        template.name = V6Json.clamp(V6Json.str(map, "name", ""), MAX_NAME_LENGTH);
        template.description = V6Json.clamp(V6Json.str(map, "description", ""), MAX_NOTES_LENGTH);
        template.project = V6Json.clamp(V6Json.str(map, "project", ""), MAX_LABEL_LENGTH);
        template.category = V6Json.clamp(V6Json.str(map, "category", ""), MAX_LABEL_LENGTH);
        template.builtIn = false;
        if (template.name.isEmpty()) {
            errors.add(prefix + "الاسم فارغ — تُخطي");
            return null;
        }
        List<Object> rawTasks = V6Json.asArray(map.get("tasks"));
        if (rawTasks == null) {
            errors.add(prefix + "بلا مصفوفة مهام — تُخطي");
            return null;
        }
        for (int i = 0; i < rawTasks.size(); i++) {
            if (template.tasks.size() >= MAX_TASKS_PER_TEMPLATE) {
                errors.add(
                        prefix
                                + "تجاوزت المهام الحد "
                                + MAX_TASKS_PER_TEMPLATE
                                + " — تُخطي الباقي");
                break;
            }
            TemplateTask task = parseTemplateTask(rawTasks.get(i));
            if (task == null) {
                errors.add(prefix + "مهمة " + (i + 1) + " فاسدة/فارغة العنوان — تُخطيت");
            } else {
                template.tasks.add(task);
            }
        }
        if (template.tasks.isEmpty()) {
            errors.add(prefix + "بلا مهام صالحة — تُخطي");
            return null;
        }
        return template;
    }

    private static TemplateTask parseTemplateTask(Object raw) {
        java.util.Map<String, Object> map = V6Json.asObject(raw);
        if (map == null) return null;
        TemplateTask task = new TemplateTask();
        task.title = V6Json.clamp(V6Json.str(map, "title", ""), MAX_TITLE_LENGTH);
        if (task.title.isEmpty()) return null;
        task.notes = V6Json.clamp(V6Json.str(map, "notes", ""), MAX_NOTES_LENGTH);
        task.priority = clampPriority(V6Json.integer(map, "priority", 1));
        Object offset = map.get("due_offset_days");
        task.dueOffsetDays =
                offset instanceof Number
                        ? clampOffset((int) Math.round(((Number) offset).doubleValue()))
                        : null;
        task.category = V6Json.clamp(V6Json.str(map, "category", ""), MAX_LABEL_LENGTH);
        task.tags = V6Json.clamp(V6Json.str(map, "tags", ""), MAX_LABEL_LENGTH * 2);
        task.recurrence = validRecurrence(V6Json.str(map, "recurrence", RecurrenceLogic.NONE));
        task.recurrenceInterval =
                Math.max(1, Math.min(365, V6Json.integer(map, "recurrence_interval", 1)));
        List<Object> rawSubtasks = V6Json.asArray(map.get("subtasks"));
        if (rawSubtasks != null) {
            for (Object item : rawSubtasks) {
                if (task.subtasks.size() >= MAX_SUBTASKS_PER_TASK) break;
                if (item instanceof String) {
                    String subtask = V6Json.clamp((String) item, MAX_TITLE_LENGTH);
                    if (!subtask.isEmpty()) task.subtasks.add(subtask);
                }
            }
        }
        return task;
    }

    // ================= أدوات =================

    static int clampPriority(int priority) {
        return Math.max(0, Math.min(2, priority));
    }

    static int clampOffset(int offset) {
        return Math.max(MIN_OFFSET_DAYS, Math.min(MAX_OFFSET_DAYS, offset));
    }

    static String validRecurrence(String recurrence) {
        if (RecurrenceLogic.DAILY.equals(recurrence)
                || RecurrenceLogic.WEEKLY.equals(recurrence)
                || RecurrenceLogic.MONTHLY.equals(recurrence)
                || RecurrenceLogic.EVERY_N.equals(recurrence)) {
            return recurrence;
        }
        return RecurrenceLogic.NONE;
    }

    private static String firstNonEmpty(String a, String b) {
        if (a != null && !a.trim().isEmpty()) return a.trim();
        return b == null ? "" : b.trim();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static boolean isValidDate(String date) {
        if (date == null || date.length() != 10) return false;
        Calendar cal = RecurrenceLogic.parseDate(date);
        return cal != null && date.equals(RecurrenceLogic.formatDate(cal));
    }
}
