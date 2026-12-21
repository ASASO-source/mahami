package io.github.asaso.mahami;

import java.util.List;

/**
 * الوصف العربي لإجراءات الوكيل وحالة المهام (نُقل حرفياً من AgentActions في 6.2-beta لتقليل حجم
 * الملف؛ منطق نقي بلا Android). الواجهة العامة تبقى عبر مغلّفات AgentActions بنفس الأسماء والسلوك.
 * نسخ lang تترجم القوالب عبر I18n.translate؛ القديمة عربية كما كانت.
 */
final class AgentActionFormat {
    private AgentActionFormat() {}

    static String f(String lang, String template, Object... args) {
        String translated = I18n.translate(lang, template);
        if (args == null || args.length == 0) return translated;
        try {
            return String.format(I18n.localeFor(lang), translated, args);
        } catch (RuntimeException e) {
            return translated;
        }
    }

    public static String priorityLabelAr(int priority) {
        return priorityLabel(priority, "ar");
    }

    public static String priorityLabel(int priority, String lang) {
        if (priority >= 2) return I18n.translate(lang, "أولوية عالية");
        if (priority <= 0) return I18n.translate(lang, "أولوية منخفضة");
        return I18n.translate(lang, "أولوية متوسطة");
    }

    public static String recurrenceLabelAr(String recurrence, int interval) {
        return recurrenceLabel(recurrence, interval, "ar");
    }

    public static String recurrenceLabel(String recurrence, int interval, String lang) {
        if ("daily".equals(recurrence)) {
            return I18n.translate(lang, "يومياً");
        }
        if ("weekly".equals(recurrence)) {
            return I18n.translate(lang, "أسبوعياً");
        }
        if ("monthly".equals(recurrence)) {
            return I18n.translate(lang, "شهرياً");
        }
        if ("every_n".equals(recurrence)) {
            return f(lang, "كل %s أيام", Math.max(1, interval));
        }
        return I18n.translate(lang, "بدون تكرار");
    }

    static String titleOf(String taskId, List<Task> tasks) {
        return titleOf(taskId, tasks, "ar");
    }

    static String titleOf(String taskId, List<Task> tasks, String lang) {
        if (tasks != null && taskId != null) {
            for (Task t : tasks) {
                if (t != null && taskId.equals(t.uuid)) {
                    return "«" + safeTitle(t, lang) + "»";
                }
            }
        }
        return f(lang, "المهمة %s", taskId);
    }

    /** وصف عربي لإجراء واحد للمعاينة؛ tasks اختيارية لحلّ العناوين. */
    public static String describeAction(AgentActions.Action a, List<Task> tasks) {
        return describeAction(a, tasks, "ar");
    }

    public static String describeAction(AgentActions.Action a, List<Task> tasks, String lang) {
        if (a == null || a.type == null) {
            return I18n.translate(lang, "(إجراء غير معروف)");
        }
        switch (a.type) {
            case CREATE:
                {
                    StringBuilder sb = new StringBuilder(f(lang, "إنشاء «%s»", a.title));
                    appendFieldSummary(sb, a, lang);
                    if (!a.subtasks.isEmpty()) {
                        sb.append(f(lang, "، %s مهام فرعية", a.subtasks.size()));
                    }
                    return sb.toString();
                }
            case UPDATE:
                {
                    StringBuilder sb =
                            new StringBuilder(f(lang, "تحديث %s", titleOf(a.taskId, tasks, lang)));
                    appendFieldSummary(sb, a, lang);
                    return sb.toString();
                }
            case COMPLETE:
                return f(lang, "إكمال %s", titleOf(a.taskId, tasks, lang));
            case UNCOMPLETE:
                return f(lang, "إلغاء إكمال %s", titleOf(a.taskId, tasks, lang));
            case SOFT_DELETE:
                return f(lang, "حذف (قابل للاستعادة) %s", titleOf(a.taskId, tasks, lang));
            case RESTORE:
                return f(lang, "استعادة %s", titleOf(a.taskId, tasks, lang));
            case POSTPONE:
                return a.postponeDays != null
                        ? f(
                                lang,
                                "تأجيل %s بمقدار %s يوم",
                                titleOf(a.taskId, tasks, lang),
                                a.postponeDays)
                        : f(lang, "تأجيل %s إلى %s", titleOf(a.taskId, tasks, lang), a.dueDate);
            case RESCHEDULE:
                return f(lang, "إعادة جدولة %s إلى %s", titleOf(a.taskId, tasks, lang), a.dueDate);
            case SUBTASK_ADD:
                return f(
                        lang,
                        "إضافة مهمة فرعية «%s» إلى %s",
                        a.title,
                        titleOf(a.taskId, tasks, lang));
            case SUBTASK_UPDATE:
                {
                    StringBuilder sb =
                            new StringBuilder(
                                    f(
                                            lang,
                                            "تحديث مهمة فرعية في %s",
                                            titleOf(a.taskId, tasks, lang)));
                    if (a.title != null) sb.append(f(lang, " إلى «%s»", a.title));
                    if (a.subtaskDone != null) {
                        sb.append(
                                I18n.translate(
                                        lang, a.subtaskDone ? " وإكمالها" : " وإلغاء إكمالها"));
                    }
                    return sb.toString();
                }
            case SUBTASK_COMPLETE:
                return f(
                        lang,
                        Boolean.FALSE.equals(a.subtaskDone)
                                ? "إلغاء إكمال مهمة فرعية في %s"
                                : "إكمال مهمة فرعية في %s",
                        titleOf(a.taskId, tasks, lang));
            case SPLIT:
                {
                    StringBuilder sb =
                            new StringBuilder(
                                    f(lang, "تقسيم %s إلى:", titleOf(a.taskId, tasks, lang)));
                    for (String sub : a.subtasks) {
                        sb.append(" «").append(sub).append("»");
                    }
                    return sb.toString();
                }
            case MERGE_DUPLICATES:
                {
                    StringBuilder dups = new StringBuilder();
                    for (int i = 0; i < a.duplicateTaskIds.size(); i++) {
                        if (i > 0) dups.append(I18n.translate(lang, " و"));
                        dups.append(titleOf(a.duplicateTaskIds.get(i), tasks, lang));
                    }
                    return f(
                            lang,
                            "دمج %s في %s (المكررة تُحذف حذفاً قابلاً للاستعادة)",
                            dups.toString(),
                            titleOf(a.keepTaskId, tasks, lang));
                }
            case BULK:
                // وصف الفلتر من SmartFilters (ملف مسار آخر) يبقى كما هو.
                return f(
                                lang,
                                "جماعي: %s — %s",
                                bulkOpLabel(a.bulkOp, lang),
                                a.filter == null ? "" : a.filter.describe(lang))
                        + bulkFieldSummary(a, lang);
            default:
                if (AgentBrokerLogic.isBrokerType(a.type)) {
                    return AgentBrokerLogic.describeAr(a);
                }
                return I18n.translate(lang, "(إجراء غير معروف)");
        }
    }

    public static String bulkOpLabelAr(AgentActions.BulkOp op) {
        return bulkOpLabel(op, "ar");
    }

    public static String bulkOpLabel(AgentActions.BulkOp op, String lang) {
        if (op == null) return I18n.translate(lang, "(عملية غير معروفة)");
        switch (op) {
            case UPDATE:
                return I18n.translate(lang, "تحديث");
            case COMPLETE:
                return I18n.translate(lang, "إكمال");
            case UNCOMPLETE:
                return I18n.translate(lang, "إلغاء إكمال");
            case POSTPONE:
                return I18n.translate(lang, "تأجيل");
            case RESCHEDULE:
                return I18n.translate(lang, "إعادة جدولة");
            case SOFT_DELETE:
                return I18n.translate(lang, "حذف قابل للاستعادة");
            default:
                return I18n.translate(lang, "(عملية غير معروفة)");
        }
    }

    static void appendFieldSummary(StringBuilder sb, AgentActions.Action a) {
        appendFieldSummary(sb, a, "ar");
    }

    static void appendFieldSummary(StringBuilder sb, AgentActions.Action a, String lang) {
        if (a.type == AgentActions.ActionType.UPDATE && a.title != null) {
            sb.append(f(lang, "، عنوان جديد «%s»", a.title));
        }
        if (a.dueDate != null) sb.append(f(lang, "، استحقاق %s", a.dueDate));
        if (a.clearDueDate) {
            sb.append(I18n.translate(lang, "، مسح الاستحقاق"));
        }
        if (a.reminderAt != null) {
            sb.append(f(lang, "، تذكير %s", AgentActions.formatDateTime(a.reminderAt)));
        }
        if (a.clearReminder) {
            sb.append(I18n.translate(lang, "، مسح التذكير"));
        }
        if (a.priority != null) {
            sb.append("، ").append(priorityLabel(a.priority, lang));
        }
        if (a.recurrence != null) {
            sb.append(
                    f(
                            lang,
                            "، تكرار %s",
                            recurrenceLabel(
                                    a.recurrence,
                                    a.recurrenceInterval == null ? 1 : a.recurrenceInterval,
                                    lang)));
        }
        if (a.category != null) {
            sb.append(
                    a.category.isEmpty()
                            ? I18n.translate(lang, "، مسح التصنيف")
                            : f(lang, "، تصنيف %s", a.category));
        }
        if (a.project != null) {
            sb.append(
                    a.project.isEmpty()
                            ? I18n.translate(lang, "، مسح المشروع")
                            : f(lang, "، مشروع %s", a.project));
        }
        if (a.tags != null) {
            sb.append(
                    a.tags.isEmpty()
                            ? I18n.translate(lang, "، مسح الوسوم")
                            : f(lang, "، وسوم %s", a.tags));
        }
        if (a.notes != null) {
            sb.append(
                    I18n.translate(
                            lang, a.notes.isEmpty() ? "، مسح الملاحظات" : "، ملاحظات محدّثة"));
        }
    }

    static String bulkFieldSummary(AgentActions.Action a) {
        return bulkFieldSummary(a, "ar");
    }

    static String bulkFieldSummary(AgentActions.Action a, String lang) {
        StringBuilder sb = new StringBuilder();
        if (a.bulkOp == AgentActions.BulkOp.POSTPONE && a.postponeDays != null) {
            sb.append(f(lang, " بمقدار %s يوم", a.postponeDays));
        }
        if (a.dueDate != null) sb.append(f(lang, " إلى %s", a.dueDate));
        if (a.bulkOp == AgentActions.BulkOp.UPDATE) {
            appendFieldSummary(sb, a, lang);
        }
        return sb.toString();
    }

    /** حالة مهمة مضغوطة عربياً لسجل قبل/بعد. */
    public static String describeTaskState(Task t) {
        return describeTaskState(t, "ar");
    }

    public static String describeTaskState(Task t, String lang) {
        if (t == null) return I18n.translate(lang, "لا وجود");
        StringBuilder sb = new StringBuilder("«").append(safeTitle(t, lang)).append("»");
        sb.append(
                I18n.translate(lang, t.deleted ? " — محذوفة" : t.done ? " — مكتملة" : " — مفتوحة"));
        sb.append("، ").append(priorityLabel(t.priority, lang));
        if (AgentActions.isValidDate(t.dueDate)) {
            sb.append(f(lang, "، استحقاق %s", t.dueDate));
        }
        if (t.reminderAt > 0) {
            sb.append(f(lang, "، تذكير %s", AgentActions.formatDateTime(t.reminderAt)));
        }
        if (t.isRecurring()) {
            sb.append(
                    f(
                            lang,
                            "، تكرار %s",
                            recurrenceLabel(t.recurrence, t.recurrenceInterval, lang)));
        }
        if (t.project != null && !t.project.trim().isEmpty()) {
            sb.append(f(lang, "، مشروع %s", t.project.trim()));
        }
        if (t.category != null && !t.category.trim().isEmpty()) {
            sb.append(f(lang, "، تصنيف %s", t.category.trim()));
        }
        if (t.tags != null && !t.tags.trim().isEmpty()) {
            sb.append(f(lang, "، وسوم %s", t.tags.trim()));
        }
        if (t.subtasks != null && !t.subtasks.isEmpty()) {
            sb.append(f(lang, "، مهام فرعية %s/%s", t.subtasksDone(), t.subtasks.size()));
        }
        return sb.toString();
    }

    static String safeTitle(Task t) {
        return safeTitle(t, "ar");
    }

    static String safeTitle(Task t, String lang) {
        return t.title == null || t.title.trim().isEmpty()
                ? I18n.translate(lang, "(بلا عنوان)")
                : t.title.trim();
    }

    static String joinAr(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append("، ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
