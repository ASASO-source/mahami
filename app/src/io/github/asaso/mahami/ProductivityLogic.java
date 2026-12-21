package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * منطق إنتاجية خالص لإصدار 5.0 (بلا أندرويد وبلا قاعدة بيانات، قابل للاختبار على JVM): عادات،
 * مشاريع، إحصائيات أعمق، خطة صباحية ومراجعة مسائية محلياً، وتحليل/تحقق إجراءات مساعد مقترحة من رد
 * نموذج ذكاء.
 *
 * <p>كل الدوال تأخذ {@code now} (epoch-ms) صراحة ولا تقرأ ساعة النظام، وتتحمل null في القوائم
 * والعناصر. المهام المحذوفة (deleted) تُستبعد دائماً من الإحصائيات والخطط.
 *
 * <p>اتفاقات موثقة: - سلسلة العادة الحالية تبقى حية إن أُنجزت أمس ولم تُنجز اليوم بعد. - نسبة
 * الالتزام لN يوم = أيام إنجاز مميزة في آخر N يوم (شاملاً اليوم) مقسومة على N. التواريخ المستقبلية
 * وغير الصالحة تُتجاهل. - أسبوع الإحصائيات يبدأ الاثنين (ISO) وينتهي الأحد. - دقائق جلسة التركيز
 * تُقسَّم على الساعات التي تعبرها فعلياً، وعدد جلسات الساعة = الجلسات التي بدأت فيها. تُقصّ الجلسة
 * عند 1440 دقيقة كحد أقصى حمايةً من بيانات فاسدة. - إجراءات المساعد لا تُنفَّذ هنا إطلاقاً: تحليل
 * وتحقق ومعاينة فقط، والواجهة مسؤولة عن التنفيذ بعد تأكيد المستخدم.
 */
public final class ProductivityLogic {

    private ProductivityLogic() {}

    public static final String NO_PROJECT = "بدون مشروع";
    public static final String NO_CATEGORY = "بدون تصنيف";

    // حدود تحقق إجراءات المساعد
    public static final int MAX_ACTIONS = 10;
    public static final int MAX_REPLY_LENGTH = 20000;
    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_NOTES_LENGTH = 1000;
    public static final int MAX_LABEL_LENGTH = 50;
    public static final int MAX_SUBTASKS = 10;
    public static final int MAX_SUBTASK_LENGTH = 120;
    public static final int MAX_POSTPONE_DAYS = 365;

    // ================= العادات =================

    public static class HabitStats {
        public int currentStreak;
        public int longestStreak;
        public int totalDays;
        public boolean doneToday;
        public int doneLast7;
        public int doneLast30;

        /** 0..1 */
        public double adherence7;

        /** 0..1 */
        public double adherence30;

        /** yyyy-MM-dd أو null إن لا إنجاز سابق/حالي. */
        public String lastDoneDate;
    }

    /** إحصائيات عادة من تواريخ إنجاز yyyy-MM-dd (تكرارات وتواريخ مستقبلية/فاسدة تُتجاهل). */
    public static HabitStats habitStats(Collection<String> completionDates, long now) {
        TreeSet<Long> days = dayIndexes(completionDates, now);
        HabitStats stats = new HabitStats();
        long today = dayIndexOf(now);
        stats.totalDays = days.size();
        stats.doneToday = days.contains(today);
        stats.currentStreak = currentStreak(days, today);
        stats.longestStreak = longestStreak(days);
        stats.doneLast7 = countInWindow(days, today, 7);
        stats.doneLast30 = countInWindow(days, today, 30);
        stats.adherence7 = stats.doneLast7 / 7.0;
        stats.adherence30 = stats.doneLast30 / 30.0;
        if (!days.isEmpty()) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(now);
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            cal.add(Calendar.DAY_OF_MONTH, (int) (days.last() - today));
            stats.lastDoneDate = RecurrenceLogic.formatDate(cal);
        }
        return stats;
    }

    /** نفس habitStats لكن من طوابع زمنية epoch-ms لإنجازات. */
    public static HabitStats habitStatsFromTimestamps(Collection<Long> completionTimes, long now) {
        List<String> dates = new ArrayList<>();
        if (completionTimes != null) {
            for (Long t : completionTimes) {
                if (t != null && t > 0) {
                    dates.add(RecurrenceLogic.todayString(t));
                }
            }
        }
        return habitStats(dates, now);
    }

    public static int currentStreak(Collection<String> completionDates, long now) {
        return habitStats(completionDates, now).currentStreak;
    }

    public static int longestStreak(Collection<String> completionDates, long now) {
        return habitStats(completionDates, now).longestStreak;
    }

    /** نسبة التزام 0..1 خلال آخر windowDays يوماً شاملاً اليوم. */
    public static double adherenceRate(
            Collection<String> completionDates, int windowDays, long now) {
        int window = Math.max(1, windowDays);
        TreeSet<Long> days = dayIndexes(completionDates, now);
        return countInWindow(days, dayIndexOf(now), window) / (double) window;
    }

    public static boolean doneToday(Collection<String> completionDates, long now) {
        return habitStats(completionDates, now).doneToday;
    }

    private static TreeSet<Long> dayIndexes(Collection<String> dates, long now) {
        TreeSet<Long> days = new TreeSet<>();
        long today = dayIndexOf(now);
        if (dates != null) {
            for (String date : dates) {
                Calendar cal = RecurrenceLogic.parseDate(date);
                if (cal == null) continue;
                long idx = Math.round(cal.getTimeInMillis() / 86400000.0);
                if (idx <= today) days.add(idx);
            }
        }
        return days;
    }

    private static long dayIndexOf(long epochMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(epochMs);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return Math.round(cal.getTimeInMillis() / 86400000.0);
    }

    private static int currentStreak(TreeSet<Long> days, long today) {
        long start = days.contains(today) ? today : today - 1;
        if (!days.contains(start)) return 0;
        int streak = 0;
        while (days.contains(start - streak)) streak++;
        return streak;
    }

    private static int longestStreak(TreeSet<Long> days) {
        int best = 0;
        int run = 0;
        long prev = Long.MIN_VALUE;
        for (Long day : days) {
            run = (day == prev + 1) ? run + 1 : 1;
            if (run > best) best = run;
            prev = day;
        }
        return best;
    }

    private static int countInWindow(TreeSet<Long> days, long today, int window) {
        int count = 0;
        for (Long day : days) {
            if (day > today - window && day <= today) count++;
        }
        return count;
    }

    // ================= المشاريع والتصنيفات =================

    public static class ProjectStats {
        public String project;
        public int total;
        public int done;
        public int open;
        public int overdue;
        public int highPriorityOpen;

        /** 0..1 */
        public double completionRate;

        /** أقرب استحقاق مفتوح yyyy-MM-dd أو null. */
        public String nextDueDate;

        /** مهام المشروع مرتبة بالأولوية ثم الاستحقاق. */
        public final List<Task> tasks = new ArrayList<>();

        public int completionPercent() {
            return (int) Math.round(completionRate * 100);
        }
    }

    /**
     * تجميع المهام بمشروع (الفارغ = «بدون مشروع») مرتباً: الأكثر تأخراً ثم الأكثر مهام مفتوحة ثم
     * الاسم.
     */
    public static List<ProjectStats> projectStats(List<Task> tasks, long now) {
        String today = RecurrenceLogic.todayString(now);
        Map<String, ProjectStats> byProject = new LinkedHashMap<>();
        for (Task task : liveTasks(tasks)) {
            String name = trimOr(task.project, NO_PROJECT);
            ProjectStats stats = byProject.get(name);
            if (stats == null) {
                stats = new ProjectStats();
                stats.project = name;
                byProject.put(name, stats);
            }
            stats.tasks.add(task);
            stats.total++;
            if (task.done) {
                stats.done++;
            } else {
                stats.open++;
                if (task.priority >= 2) stats.highPriorityOpen++;
                if (isValidDate(task.dueDate)) {
                    if (task.dueDate.compareTo(today) < 0) stats.overdue++;
                    if (stats.nextDueDate == null
                            || task.dueDate.compareTo(stats.nextDueDate) < 0) {
                        stats.nextDueDate = task.dueDate;
                    }
                }
            }
        }
        List<ProjectStats> out = new ArrayList<>(byProject.values());
        for (ProjectStats stats : out) {
            stats.completionRate = stats.total == 0 ? 0 : stats.done / (double) stats.total;
            Collections.sort(stats.tasks, TASK_ORDER);
        }
        Collections.sort(
                out,
                new Comparator<ProjectStats>() {
                    @Override
                    public int compare(ProjectStats a, ProjectStats b) {
                        if (a.overdue != b.overdue) return b.overdue - a.overdue;
                        if (a.open != b.open) return b.open - a.open;
                        return a.project.compareTo(b.project);
                    }
                });
        return out;
    }

    public static class CategoryStats {
        public String category;
        public int total;
        public int done;
        public int open;

        /** حصة التصنيف من كل المهام 0..1. */
        public double share;

        /** 0..1 */
        public double completionRate;
    }

    /** توزيع التصنيفات مرتباً بالأكثر مهام (الفارغ = «بدون تصنيف»). */
    public static List<CategoryStats> categoryDistribution(List<Task> tasks) {
        Map<String, CategoryStats> byCategory = new LinkedHashMap<>();
        int grandTotal = 0;
        for (Task task : liveTasks(tasks)) {
            String name = trimOr(task.category, NO_CATEGORY);
            CategoryStats stats = byCategory.get(name);
            if (stats == null) {
                stats = new CategoryStats();
                stats.category = name;
                byCategory.put(name, stats);
            }
            stats.total++;
            grandTotal++;
            if (task.done) stats.done++;
            else stats.open++;
        }
        List<CategoryStats> out = new ArrayList<>(byCategory.values());
        for (CategoryStats stats : out) {
            stats.share = grandTotal == 0 ? 0 : stats.total / (double) grandTotal;
            stats.completionRate = stats.total == 0 ? 0 : stats.done / (double) stats.total;
        }
        Collections.sort(
                out,
                new Comparator<CategoryStats>() {
                    @Override
                    public int compare(CategoryStats a, CategoryStats b) {
                        if (a.total != b.total) return b.total - a.total;
                        return a.category.compareTo(b.category);
                    }
                });
        return out;
    }

    // ================= إحصائيات عامة وأسبوعية =================

    public static class Summary {
        public int total;
        public int done;
        public int open;
        public int overdue;
        public int dueToday;
        public int highPriorityOpen;
        public int focusMinutesTotal;

        /** 0..1 */
        public double completionRate;
    }

    public static Summary summarize(List<Task> tasks, long now) {
        String today = RecurrenceLogic.todayString(now);
        Summary summary = new Summary();
        for (Task task : liveTasks(tasks)) {
            summary.total++;
            summary.focusMinutesTotal += Math.max(0, task.focusMinutes);
            if (task.done) {
                summary.done++;
            } else {
                summary.open++;
                if (task.priority >= 2) summary.highPriorityOpen++;
                if (isValidDate(task.dueDate)) {
                    if (task.dueDate.compareTo(today) < 0) summary.overdue++;
                    else if (task.dueDate.equals(today)) summary.dueToday++;
                }
            }
        }
        summary.completionRate = summary.total == 0 ? 0 : summary.done / (double) summary.total;
        return summary;
    }

    /** معدل إكمال عام 0..1 (منجز / كل المهام الحية). */
    public static double completionRate(List<Task> tasks) {
        int total = 0;
        int done = 0;
        for (Task task : liveTasks(tasks)) {
            total++;
            if (task.done) done++;
        }
        return total == 0 ? 0 : done / (double) total;
    }

    public static class WeekStats {
        /** اثنين الأسبوع yyyy-MM-dd. */
        public String weekStart;

        /** أحد الأسبوع yyyy-MM-dd. */
        public String weekEnd;

        public int completed;
    }

    /**
     * إنجاز أسبوعي لآخر {@code weeks} أسبوعاً (الأقدم أولاً، والأخير الأسبوع الحالي) بحسب
     * completedAt. الأسبوع يبدأ الاثنين.
     */
    public static List<WeekStats> weeklyCompletion(List<Task> tasks, long now, int weeks) {
        int count = Math.max(1, Math.min(52, weeks));
        Calendar monday = Calendar.getInstance();
        monday.setTimeInMillis(now);
        monday.set(Calendar.HOUR_OF_DAY, 0);
        monday.set(Calendar.MINUTE, 0);
        monday.set(Calendar.SECOND, 0);
        monday.set(Calendar.MILLISECOND, 0);
        int dow = monday.get(Calendar.DAY_OF_WEEK); // الأحد=1 … السبت=7
        int sinceMonday = (dow + 5) % 7; // الاثنين=0 … الأحد=6
        monday.add(Calendar.DAY_OF_MONTH, -sinceMonday);

        List<WeekStats> out = new ArrayList<>();
        List<Task> live = liveTasks(tasks);
        for (int i = count - 1; i >= 0; i--) {
            Calendar start = (Calendar) monday.clone();
            start.add(Calendar.DAY_OF_MONTH, -7 * i);
            Calendar end = (Calendar) start.clone();
            end.add(Calendar.DAY_OF_MONTH, 6);
            WeekStats stats = new WeekStats();
            stats.weekStart = RecurrenceLogic.formatDate(start);
            stats.weekEnd = RecurrenceLogic.formatDate(end);
            for (Task task : live) {
                if (!task.done || task.completedAt <= 0) continue;
                String doneDate = RecurrenceLogic.todayString(task.completedAt);
                if (doneDate.compareTo(stats.weekStart) >= 0
                        && doneDate.compareTo(stats.weekEnd) <= 0) {
                    stats.completed++;
                }
            }
            out.add(stats);
        }
        return out;
    }

    // ================= ساعات التركيز =================

    public static class FocusSession {
        public long startedAt;
        public int minutes;
        public String title;

        public FocusSession() {}

        public FocusSession(long startedAt, int minutes) {
            this.startedAt = startedAt;
            this.minutes = minutes;
        }

        public FocusSession(long startedAt, int minutes, String title) {
            this.startedAt = startedAt;
            this.minutes = minutes;
            this.title = title;
        }
    }

    public static class HourStats {
        public int hour; // 0..23
        public int totalMinutes;

        /** جلسات بدأت في هذه الساعة. */
        public int sessions;

        public double avgMinutesPerSession() {
            return sessions == 0 ? 0 : totalMinutes / (double) sessions;
        }

        public String label() {
            return String.format(Locale.US, "%02d:00", hour);
        }
    }

    /** دقائق تركيز لكل ساعة يوم [24] مع تقسيم الجلسات العابرة للساعات. */
    public static int[] focusMinutesByHour(List<FocusSession> sessions) {
        int[] byHour = new int[24];
        if (sessions == null) return byHour;
        for (FocusSession session : sessions) {
            if (session == null || session.startedAt <= 0 || session.minutes <= 0) {
                continue;
            }
            int remaining = Math.min(session.minutes, 1440);
            long cursor = session.startedAt;
            while (remaining > 0) {
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(cursor);
                int hour = cal.get(Calendar.HOUR_OF_DAY);
                int toNextHour = 60 - cal.get(Calendar.MINUTE);
                int chunk = Math.min(remaining, toNextHour);
                byHour[hour] += chunk;
                remaining -= chunk;
                cursor += chunk * 60000L;
            }
        }
        return byHour;
    }

    /** أفضل ساعات التركيز (دقائق تنازلياً) حتى topN ساعة فيها تركيز. */
    public static List<HourStats> bestFocusHours(List<FocusSession> sessions, int topN) {
        int[] byHour = focusMinutesByHour(sessions);
        int[] started = new int[24];
        if (sessions != null) {
            for (FocusSession session : sessions) {
                if (session == null || session.startedAt <= 0 || session.minutes <= 0) {
                    continue;
                }
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(session.startedAt);
                started[cal.get(Calendar.HOUR_OF_DAY)]++;
            }
        }
        List<HourStats> out = new ArrayList<>();
        for (int hour = 0; hour < 24; hour++) {
            if (byHour[hour] <= 0) continue;
            HourStats stats = new HourStats();
            stats.hour = hour;
            stats.totalMinutes = byHour[hour];
            stats.sessions = started[hour];
            out.add(stats);
        }
        Collections.sort(
                out,
                new Comparator<HourStats>() {
                    @Override
                    public int compare(HourStats a, HourStats b) {
                        if (a.totalMinutes != b.totalMinutes) {
                            return b.totalMinutes - a.totalMinutes;
                        }
                        return a.hour - b.hour;
                    }
                });
        int limit = Math.max(0, topN);
        if (out.size() > limit) return new ArrayList<>(out.subList(0, limit));
        return out;
    }

    // ================= خطة صباحية ومراجعة مسائية =================

    public static class MorningPlan {
        public final List<Task> overdue = new ArrayList<>();
        public final List<Task> today = new ArrayList<>();

        /** أهم حتى 3 مهام (متأخرة/اليوم/عالية الأولوية) مرتبة. */
        public final List<Task> priorities = new ArrayList<>();

        /** مهمة مقترحة لأول جلسة تركيز أو null. */
        public Task suggestedFocus;

        public String text;
    }

    public static class EveningReview {
        public final List<Task> doneToday = new ArrayList<>();

        /** مفتوحة مستحقة اليوم أو قبلها. */
        public final List<Task> remaining = new ArrayList<>();

        /** ما يُقترح ترحيله لغداً (= remaining مرتبة بالأولوية). */
        public final List<Task> carryOver = new ArrayList<>();

        public int dueTomorrow;
        public String text;
    }

    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String tf(String lang, String template, Object... args) {
        String translated = tr(lang, template);
        try {
            return String.format(I18n.localeFor(lang), translated, args);
        } catch (Exception e) {
            return translated;
        }
    }

    public static MorningPlan morningPlan(List<Task> tasks, long now) {
        return morningPlan(tasks, now, "ar");
    }

    public static MorningPlan morningPlan(List<Task> tasks, long now, String lang) {
        String today = RecurrenceLogic.todayString(now);
        MorningPlan plan = new MorningPlan();
        List<Task> candidates = new ArrayList<>();
        for (Task task : liveTasks(tasks)) {
            if (task.done) continue;
            boolean isOverdue = isValidDate(task.dueDate) && task.dueDate.compareTo(today) < 0;
            boolean isToday = today.equals(task.dueDate);
            if (isOverdue) plan.overdue.add(task);
            if (isToday) plan.today.add(task);
            if (isOverdue || isToday || task.priority >= 2) candidates.add(task);
        }
        Collections.sort(plan.overdue, TASK_ORDER);
        Collections.sort(plan.today, TASK_ORDER);
        Collections.sort(candidates, TASK_ORDER);
        for (int i = 0; i < Math.min(3, candidates.size()); i++) {
            plan.priorities.add(candidates.get(i));
        }
        plan.suggestedFocus = candidates.isEmpty() ? null : candidates.get(0);
        plan.text = buildMorningText(plan, now, lang);
        return plan;
    }

    public static String morningPlanText(List<Task> tasks, long now) {
        return morningPlan(tasks, now).text;
    }

    public static String morningPlanText(List<Task> tasks, long now, String lang) {
        return morningPlan(tasks, now, lang).text;
    }

    public static EveningReview eveningReview(List<Task> tasks, long now) {
        return eveningReview(tasks, now, "ar");
    }

    public static EveningReview eveningReview(List<Task> tasks, long now, String lang) {
        String today = RecurrenceLogic.todayString(now);
        Calendar tomorrowCal = Calendar.getInstance();
        tomorrowCal.setTimeInMillis(now);
        tomorrowCal.add(Calendar.DAY_OF_MONTH, 1);
        String tomorrow = RecurrenceLogic.formatDate(tomorrowCal);
        EveningReview review = new EveningReview();
        for (Task task : liveTasks(tasks)) {
            if (task.done) {
                if (task.completedAt > 0
                        && today.equals(RecurrenceLogic.todayString(task.completedAt))) {
                    review.doneToday.add(task);
                }
            } else {
                if (isValidDate(task.dueDate) && task.dueDate.compareTo(today) <= 0) {
                    review.remaining.add(task);
                }
                if (tomorrow.equals(task.dueDate)) review.dueTomorrow++;
            }
        }
        Collections.sort(review.doneToday, TASK_ORDER);
        Collections.sort(review.remaining, TASK_ORDER);
        review.carryOver.addAll(review.remaining);
        review.text = buildEveningText(review, now, lang);
        return review;
    }

    public static String eveningReviewText(List<Task> tasks, long now) {
        return eveningReview(tasks, now).text;
    }

    public static String eveningReviewText(List<Task> tasks, long now, String lang) {
        return eveningReview(tasks, now, lang).text;
    }

    private static String buildMorningText(MorningPlan plan, long now, String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append(tf(lang, "خطة الصباح — %s", dayLabel(now, lang))).append('\n');
        if (plan.overdue.isEmpty() && plan.today.isEmpty() && plan.priorities.isEmpty()) {
            sb.append(
                    tr(
                            lang,
                            "لا مهام متأخرة أو مستحقة اليوم. يوم خفيف — "
                                    + "اختر مهمة واحدة مهمة وابدأ بها."));
            return sb.toString();
        }
        appendTaskSection(sb, "متأخرة", plan.overdue, now, true, lang);
        appendTaskSection(sb, "اليوم", plan.today, now, false, lang);
        if (!plan.priorities.isEmpty()) {
            sb.append(tr(lang, "أهم الأولويات:\n"));
            for (int i = 0; i < plan.priorities.size(); i++) {
                Task task = plan.priorities.get(i);
                sb.append(i + 1)
                        .append(". ")
                        .append(safeTitle(task, lang))
                        .append(" (")
                        .append(priorityLabel(task.priority, lang))
                        .append(")\n");
            }
        }
        if (plan.suggestedFocus != null) {
            sb.append(
                    tf(
                            lang,
                            "تركيز مقترح: ابدأ بـ«%s» في جلسة تركيز 25 دقيقة.",
                            safeTitle(plan.suggestedFocus, lang)));
        }
        return trimTrailingNewline(sb);
    }

    private static String buildEveningText(EveningReview review, long now, String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append(tf(lang, "مراجعة المساء — %s", dayLabel(now, lang))).append('\n');
        appendTaskSection(sb, "أُنجز اليوم", review.doneToday, now, false, lang);
        appendTaskSection(sb, "تبقّى", review.remaining, now, true, lang);
        if (review.carryOver.isEmpty()) {
            sb.append(tr(lang, "يُرحَّل لغداً: لا شيء — أنهيت المستحق اليوم.\n"));
        } else {
            sb.append(
                    tf(
                            lang,
                            "يُرحَّل لغداً: %s مهمة، ابدأ غداً بـ«%s».\n",
                            review.carryOver.size(),
                            safeTitle(review.carryOver.get(0), lang)));
        }
        sb.append(tf(lang, "مستحق غداً: %s مهمة.", review.dueTomorrow));
        return trimTrailingNewline(sb);
    }

    private static void appendTaskSection(
            StringBuilder sb,
            String title,
            List<Task> tasks,
            long now,
            boolean showOverdueDays,
            String lang) {
        sb.append(tf(lang, "%s (%s):\n", tr(lang, title), tasks.size()));
        if (tasks.isEmpty()) {
            sb.append(tr(lang, "- لا شيء\n"));
            return;
        }
        String today = RecurrenceLogic.todayString(now);
        int shown = Math.min(5, tasks.size());
        for (int i = 0; i < shown; i++) {
            Task task = tasks.get(i);
            sb.append("- ").append(safeTitle(task, lang));
            if (showOverdueDays && isValidDate(task.dueDate) && task.dueDate.compareTo(today) < 0) {
                long days = RecurrenceLogic.daysBetween(task.dueDate, today);
                sb.append(tf(lang, days == 1 ? " (متأخرة %s يوم)" : " (متأخرة %s أيام)", days));
            } else if (task.reminderAt > 0
                    && today.equals(RecurrenceLogic.todayString(task.reminderAt))) {
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(task.reminderAt);
                sb.append(" (")
                        .append(
                                String.format(
                                        Locale.US,
                                        "%02d:%02d",
                                        cal.get(Calendar.HOUR_OF_DAY),
                                        cal.get(Calendar.MINUTE)))
                        .append(")");
            }
            sb.append('\n');
        }
        if (tasks.size() > shown) {
            sb.append(tf(lang, "- …و%s أخرى\n", tasks.size() - shown));
        }
    }

    public static String priorityLabelAr(int priority) {
        return priorityLabel(priority, "ar");
    }

    public static String priorityLabel(int priority, String lang) {
        if (priority >= 2) return tr(lang, "أولوية عالية");
        if (priority <= 0) return tr(lang, "أولوية منخفضة");
        return tr(lang, "أولوية متوسطة");
    }

    private static String dayLabel(long now, String lang) {
        String[] names = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        return tr(lang, names[cal.get(Calendar.DAY_OF_WEEK) - 1])
                + " "
                + RecurrenceLogic.formatDate(cal);
    }

    private static String safeTitle(Task task, String lang) {
        return task.title == null || task.title.trim().isEmpty()
                ? tr(lang, "(بلا عنوان)")
                : task.title.trim();
    }

    private static String trimTrailingNewline(StringBuilder sb) {
        String text = sb.toString();
        while (text.endsWith("\n")) text = text.substring(0, text.length() - 1);
        return text;
    }

    // ================= إجراءات المساعد المقترحة =================

    public enum ActionType {
        ADD,
        POSTPONE,
        SPLIT,
        RESCHEDULE,
        COMPLETE
    }

    public static class AssistantAction {
        public ActionType type;

        /** uuid المهمة المستهدفة (كل الأنواع عدا ADD). */
        public String taskId;

        /** عنوان مهمة جديدة (ADD). */
        public String title;

        /** yyyy-MM-dd أو null. */
        public String dueDate;

        /** epoch-ms أو null. */
        public Long reminderAt;

        /** 0..2 أو null. */
        public Integer priority;

        public String category;
        public String project;
        public String notes;

        /** أيام تأجيل (POSTPONE بصيغة days) أو null. */
        public Integer postponeDays;

        /** مهام فرعية (SPLIT، أو اختيارية في ADD). */
        public final List<String> subtasks = new ArrayList<>();
    }

    public static class ActionParseResult {
        public final List<AssistantAction> actions = new ArrayList<>();

        /** أخطاء تحقق بالعربية؛ الإجراءات الفاسدة مستبعدة من actions. */
        public final List<String> errors = new ArrayList<>();

        /** true فقط إن لا أخطاء ويوجد إجراء واحد على الأقل. */
        public boolean ok() {
            return errors.isEmpty() && !actions.isEmpty();
        }

        /** معاينة نصية عربية للإجراءات والأخطاء لعرضها قبل أي تنفيذ. */
        public String previewText() {
            return previewText("ar");
        }

        public String previewText(String lang) {
            StringBuilder sb = new StringBuilder();
            if (actions.isEmpty()) {
                sb.append(tr(lang, "لا إجراءات صالحة مقترحة."));
            } else {
                sb.append(tf(lang, "إجراءات مقترحة (%s):", actions.size()));
                for (int i = 0; i < actions.size(); i++) {
                    sb.append('\n')
                            .append(i + 1)
                            .append(". ")
                            .append(previewAction(actions.get(i), lang));
                }
            }
            if (!errors.isEmpty()) {
                sb.append(tf(lang, "\nأخطاء تحقق (%s):", errors.size()));
                for (String error : errors) sb.append("\n- ").append(error);
            }
            return sb.toString();
        }
    }

    public static String previewAction(AssistantAction action) {
        return previewAction(action, "ar");
    }

    public static String previewAction(AssistantAction action, String lang) {
        if (action == null || action.type == null) {
            return tr(lang, "(إجراء غير معروف)");
        }
        switch (action.type) {
            case ADD:
                {
                    StringBuilder sb = new StringBuilder(tf(lang, "إضافة «%s»", action.title));
                    if (action.dueDate != null) {
                        sb.append(tf(lang, " بتاريخ %s", action.dueDate));
                    }
                    if (action.priority != null) {
                        sb.append(tf(lang, "، %s", priorityLabel(action.priority, lang)));
                    }
                    if (action.category != null) {
                        sb.append(tf(lang, "، تصنيف %s", tr(lang, action.category)));
                    }
                    if (action.project != null) {
                        sb.append(tf(lang, "، مشروع %s", action.project));
                    }
                    if (!action.subtasks.isEmpty()) {
                        sb.append(tf(lang, "، %s مهام فرعية", action.subtasks.size()));
                    }
                    return sb.toString();
                }
            case POSTPONE:
                return action.postponeDays != null
                        ? tf(
                                lang,
                                "تأجيل المهمة %s بمقدار %s يوم",
                                action.taskId,
                                action.postponeDays)
                        : tf(lang, "تأجيل المهمة %s إلى %s", action.taskId, action.dueDate);
            case SPLIT:
                {
                    StringBuilder sb =
                            new StringBuilder(tf(lang, "تقسيم المهمة %s إلى:", action.taskId));
                    for (String subtask : action.subtasks) {
                        sb.append(" «").append(subtask).append("»");
                    }
                    return sb.toString();
                }
            case RESCHEDULE:
                return tf(lang, "إعادة جدولة المهمة %s إلى %s", action.taskId, action.dueDate);
            case COMPLETE:
                return tf(lang, "إكمال المهمة %s", action.taskId);
            default:
                return tr(lang, "(إجراء غير معروف)");
        }
    }

    /**
     * تحليل رد نموذج يحوي إجراءات JSON. الصيغ المقبولة: {@code {"actions":[...]}} أو مصفوفة مباشرة
     * {@code [...]}، مع أو بلا أسوار ```json ونص محيط. أنواع الإجراءات: add / postpone / split /
     * reschedule / complete (مرادفات: create, delay, move, done).
     *
     * <p>تحقق صارم: حقول مسموحة فقط لكل نوع، حدود طول وعدد، تواريخ حقيقية غير ماضية، أولوية 0..2،
     * لا إجراءين على نفس المهمة في دفعة واحدة. الإجراء الفاسد يُستبعد ويُسجَّل خطؤه؛ تجاوز
     * MAX_ACTIONS أو طول الرد يرفض الدفعة كلها.
     */
    public static ActionParseResult parseAssistantActions(String modelReply, long now) {
        return parseAssistantActions(modelReply, null, now);
    }

    /** مثل parseAssistantActions مع التحقق أن taskId موجود ضمن knownTaskIds (إن لم يكن null). */
    public static ActionParseResult parseAssistantActions(
            String modelReply, Set<String> knownTaskIds, long now) {
        ActionParseResult result = new ActionParseResult();
        if (modelReply == null || modelReply.trim().isEmpty()) {
            result.errors.add("رد النموذج فارغ");
            return result;
        }
        if (modelReply.length() > MAX_REPLY_LENGTH) {
            result.errors.add("رد النموذج أطول من الحد المسموح (" + MAX_REPLY_LENGTH + " حرف)");
            return result;
        }
        String json = extractJson(modelReply);
        if (json == null) {
            result.errors.add("لا JSON إجراءات في رد النموذج");
            return result;
        }
        Object root;
        try {
            root = new JsonParser(json).parse();
        } catch (JsonException e) {
            result.errors.add("JSON غير صالح: " + e.getMessage());
            return result;
        }
        List<?> rawActions;
        if (root instanceof List) {
            rawActions = (List<?>) root;
        } else if (root instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) root;
            for (Object key : map.keySet()) {
                if (!"actions".equals(key) && !"message".equals(key)) {
                    result.errors.add("حقل غير مسموح في الرد: " + key);
                }
            }
            Object actionsValue = map.get("actions");
            if (!(actionsValue instanceof List)) {
                result.errors.add("حقل actions مفقود أو ليس مصفوفة");
                return result;
            }
            rawActions = (List<?>) actionsValue;
        } else {
            result.errors.add("جذر JSON يجب أن يكون كائناً أو مصفوفة إجراءات");
            return result;
        }
        if (rawActions.isEmpty()) {
            result.errors.add("لا إجراءات مقترحة");
            return result;
        }
        if (rawActions.size() > MAX_ACTIONS) {
            result.errors.add(
                    "عدد الإجراءات "
                            + rawActions.size()
                            + " يتجاوز الحد الأقصى "
                            + MAX_ACTIONS
                            + " — رُفضت الدفعة كلها");
            return result;
        }
        Set<String> seenTaskIds = new HashSet<>();
        for (int i = 0; i < rawActions.size(); i++) {
            AssistantAction action =
                    validateAction(
                            rawActions.get(i),
                            i + 1,
                            knownTaskIds,
                            seenTaskIds,
                            now,
                            result.errors);
            if (action != null) result.actions.add(action);
        }
        return result;
    }

    private static AssistantAction validateAction(
            Object raw,
            int index,
            Set<String> knownTaskIds,
            Set<String> seenTaskIds,
            long now,
            List<String> errors) {
        String prefix = "إجراء " + index + ": ";
        if (!(raw instanceof Map)) {
            errors.add(prefix + "ليس كائن JSON");
            return null;
        }
        Map<?, ?> map = (Map<?, ?>) raw;
        Object typeValue = map.get("type");
        if (!(typeValue instanceof String)) {
            errors.add(prefix + "حقل type مفقود أو ليس نصاً");
            return null;
        }
        ActionType type = parseActionType(((String) typeValue).trim().toLowerCase(Locale.US));
        if (type == null) {
            errors.add(prefix + "نوع إجراء غير معروف: " + typeValue);
            return null;
        }
        Set<String> allowed = allowedFields(type);
        for (Object key : map.keySet()) {
            if (!allowed.contains(key)) {
                errors.add(prefix + "حقل غير مسموح لهذا النوع: " + key);
                return null;
            }
        }
        AssistantAction action = new AssistantAction();
        action.type = type;
        int errorsBefore = errors.size();

        if (type != ActionType.ADD) {
            action.taskId = stringField(map, "taskId", true, 128, prefix, errors);
            if (action.taskId != null) {
                if (containsWhitespaceOrControl(action.taskId)) {
                    errors.add(prefix + "taskId يحوي فراغات أو رموز تحكم");
                } else if (knownTaskIds != null && !knownTaskIds.contains(action.taskId)) {
                    errors.add(prefix + "taskId غير موجود: " + action.taskId);
                } else if (!seenTaskIds.add(action.taskId)) {
                    errors.add(prefix + "إجراء آخر على نفس المهمة في الدفعة: " + action.taskId);
                }
            }
        }

        switch (type) {
            case ADD:
                action.title = stringField(map, "title", true, MAX_TITLE_LENGTH, prefix, errors);
                action.dueDate = dueDateField(map, false, now, prefix, errors);
                action.reminderAt = reminderField(map, action.dueDate, now, prefix, errors);
                action.priority = priorityField(map, prefix, errors);
                action.category =
                        stringField(map, "category", false, MAX_LABEL_LENGTH, prefix, errors);
                action.project =
                        stringField(map, "project", false, MAX_LABEL_LENGTH, prefix, errors);
                action.notes = stringField(map, "notes", false, MAX_NOTES_LENGTH, prefix, errors);
                subtasksField(map, false, action, prefix, errors);
                break;
            case POSTPONE:
                {
                    boolean hasDays = map.containsKey("days");
                    boolean hasDue = map.containsKey("dueDate");
                    if (hasDays == hasDue) {
                        errors.add(prefix + "التأجيل يحتاج days أو dueDate واحداً فقط");
                    } else if (hasDays) {
                        Long days = integralField(map, "days", prefix, errors);
                        if (days != null) {
                            if (days < 1 || days > MAX_POSTPONE_DAYS) {
                                errors.add(prefix + "days خارج النطاق 1.." + MAX_POSTPONE_DAYS);
                            } else {
                                action.postponeDays = days.intValue();
                            }
                        }
                    } else {
                        action.dueDate = dueDateField(map, true, now, prefix, errors);
                    }
                    break;
                }
            case SPLIT:
                subtasksField(map, true, action, prefix, errors);
                break;
            case RESCHEDULE:
                action.dueDate = dueDateField(map, true, now, prefix, errors);
                action.reminderAt = reminderField(map, action.dueDate, now, prefix, errors);
                break;
            case COMPLETE:
                break;
        }
        return errors.size() == errorsBefore ? action : null;
    }

    private static ActionType parseActionType(String type) {
        if ("add".equals(type) || "create".equals(type)) return ActionType.ADD;
        if ("postpone".equals(type) || "delay".equals(type)) return ActionType.POSTPONE;
        if ("split".equals(type)) return ActionType.SPLIT;
        if ("reschedule".equals(type) || "move".equals(type)) return ActionType.RESCHEDULE;
        if ("complete".equals(type) || "done".equals(type)) return ActionType.COMPLETE;
        return null;
    }

    private static Set<String> allowedFields(ActionType type) {
        Set<String> allowed = new HashSet<>();
        allowed.add("type");
        switch (type) {
            case ADD:
                allowed.add("title");
                allowed.add("dueDate");
                allowed.add("reminderAt");
                allowed.add("priority");
                allowed.add("category");
                allowed.add("project");
                allowed.add("notes");
                allowed.add("subtasks");
                break;
            case POSTPONE:
                allowed.add("taskId");
                allowed.add("days");
                allowed.add("dueDate");
                break;
            case SPLIT:
                allowed.add("taskId");
                allowed.add("subtasks");
                break;
            case RESCHEDULE:
                allowed.add("taskId");
                allowed.add("dueDate");
                allowed.add("reminderAt");
                break;
            case COMPLETE:
                allowed.add("taskId");
                break;
        }
        return allowed;
    }

    private static String stringField(
            Map<?, ?> map,
            String key,
            boolean required,
            int maxLength,
            String prefix,
            List<String> errors) {
        Object value = map.get(key);
        if (value == null) {
            if (required) errors.add(prefix + "حقل " + key + " مطلوب");
            return null;
        }
        if (!(value instanceof String)) {
            errors.add(prefix + "حقل " + key + " يجب أن يكون نصاً");
            return null;
        }
        String text = ((String) value).trim();
        if (text.isEmpty()) {
            errors.add(prefix + "حقل " + key + " فارغ");
            return null;
        }
        if (text.length() > maxLength) {
            errors.add(prefix + "حقل " + key + " أطول من " + maxLength + " حرف");
            return null;
        }
        if (containsControl(text)) {
            errors.add(prefix + "حقل " + key + " يحوي رموز تحكم");
            return null;
        }
        return text;
    }

    private static String dueDateField(
            Map<?, ?> map, boolean required, long now, String prefix, List<String> errors) {
        String dueDate = stringField(map, "dueDate", required, 10, prefix, errors);
        if (dueDate == null) return null;
        if (!isValidDate(dueDate)) {
            errors.add(prefix + "dueDate ليس تاريخاً حقيقياً بصيغة yyyy-MM-dd: " + dueDate);
            return null;
        }
        if (dueDate.compareTo(RecurrenceLogic.todayString(now)) < 0) {
            errors.add(prefix + "dueDate في الماضي: " + dueDate);
            return null;
        }
        return dueDate;
    }

    private static Long reminderField(
            Map<?, ?> map, String dueDate, long now, String prefix, List<String> errors) {
        if (!map.containsKey("reminderAt")) return null;
        Long reminderAt = integralField(map, "reminderAt", prefix, errors);
        if (reminderAt == null) return null;
        long maxReminder = now + 1826L * 86400000L; // نحو 5 سنوات
        if (reminderAt < now) {
            errors.add(prefix + "reminderAt في الماضي");
            return null;
        }
        if (reminderAt > maxReminder) {
            errors.add(prefix + "reminderAt بعيد جداً (أكثر من 5 سنوات)");
            return null;
        }
        if (dueDate != null && RecurrenceLogic.todayString(reminderAt).compareTo(dueDate) > 0) {
            errors.add(prefix + "reminderAt بعد تاريخ الاستحقاق");
            return null;
        }
        return reminderAt;
    }

    private static Integer priorityField(Map<?, ?> map, String prefix, List<String> errors) {
        Object value = map.get("priority");
        if (value == null) return null;
        if (value instanceof String) {
            String text = ((String) value).trim().toLowerCase(Locale.US);
            if ("high".equals(text) || "عالية".equals(text)) return 2;
            if ("medium".equals(text) || "متوسطة".equals(text)) return 1;
            if ("low".equals(text) || "منخفضة".equals(text)) return 0;
            errors.add(prefix + "priority نصية غير معروفة: " + value);
            return null;
        }
        Long priority = integralField(map, "priority", prefix, errors);
        if (priority == null) return null;
        if (priority < 0 || priority > 2) {
            errors.add(prefix + "priority خارج النطاق 0..2");
            return null;
        }
        return priority.intValue();
    }

    private static void subtasksField(
            Map<?, ?> map,
            boolean required,
            AssistantAction action,
            String prefix,
            List<String> errors) {
        Object value = map.get("subtasks");
        if (value == null) {
            if (required) errors.add(prefix + "حقل subtasks مطلوب");
            return;
        }
        if (!(value instanceof List)) {
            errors.add(prefix + "حقل subtasks يجب أن يكون مصفوفة نصوص");
            return;
        }
        List<?> list = (List<?>) value;
        int min = required ? 2 : 1;
        if (list.size() < min || list.size() > MAX_SUBTASKS) {
            errors.add(prefix + "عدد subtasks يجب أن يكون " + min + ".." + MAX_SUBTASKS);
            return;
        }
        Set<String> seen = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof String)) {
                errors.add(prefix + "كل مهمة فرعية يجب أن تكون نصاً");
                return;
            }
            String text = ((String) item).trim();
            if (text.isEmpty() || text.length() > MAX_SUBTASK_LENGTH || containsControl(text)) {
                errors.add(prefix + "مهمة فرعية فارغة أو طويلة أو فاسدة");
                return;
            }
            if (!seen.add(text)) {
                errors.add(prefix + "مهمة فرعية مكررة: " + text);
                return;
            }
            action.subtasks.add(text);
        }
    }

    private static Long integralField(
            Map<?, ?> map, String key, String prefix, List<String> errors) {
        Object value = map.get(key);
        if (!(value instanceof JsonNumber) || !((JsonNumber) value).isIntegral()) {
            errors.add(prefix + "حقل " + key + " يجب أن يكون عدداً صحيحاً");
            return null;
        }
        try {
            return ((JsonNumber) value).longValue();
        } catch (NumberFormatException e) {
            errors.add(prefix + "حقل " + key + " خارج نطاق الأعداد الصحيحة");
            return null;
        }
    }

    private static boolean containsControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c == 0x7F) return true;
        }
        return false;
    }

    private static boolean containsWhitespaceOrControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c < 0x20 || c == 0x7F) return true;
        }
        return false;
    }

    /** استخراج أول JSON (كائن/مصفوفة) من رد قد يحوي أسواراً أو نصاً محيطاً. */
    private static String extractJson(String reply) {
        String text = reply.trim();
        int objStart = text.indexOf('{');
        int arrStart = text.indexOf('[');
        int start;
        char close;
        if (objStart < 0 && arrStart < 0) return null;
        if (arrStart < 0 || (objStart >= 0 && objStart < arrStart)) {
            start = objStart;
            close = '}';
        } else {
            start = arrStart;
            close = ']';
        }
        int end = text.lastIndexOf(close);
        if (end <= start) return null;
        return text.substring(start, end + 1);
    }

    // ---- محلل JSON صارم صغير (بلا مكتبات) ----

    private static class JsonException extends Exception {
        JsonException(String message) {
            super(message);
        }
    }

    private static class JsonNumber {
        private final String raw;

        JsonNumber(String raw) {
            this.raw = raw;
        }

        boolean isIntegral() {
            return raw.indexOf('.') < 0 && raw.indexOf('e') < 0 && raw.indexOf('E') < 0;
        }

        long longValue() {
            return Long.parseLong(raw);
        }
    }

    private static class JsonParser {
        private final String text;
        private int pos;

        JsonParser(String text) {
            this.text = text;
        }

        Object parse() throws JsonException {
            Object value = parseValue(0);
            skipWhitespace();
            if (pos != text.length()) {
                throw new JsonException("محتوى زائد بعد JSON عند الموضع " + pos);
            }
            return value;
        }

        private Object parseValue(int depth) throws JsonException {
            if (depth > 10) throw new JsonException("تداخل JSON أعمق من المسموح");
            skipWhitespace();
            if (pos >= text.length()) throw new JsonException("نهاية مفاجئة");
            char c = text.charAt(pos);
            if (c == '{') return parseObject(depth);
            if (c == '[') return parseArray(depth);
            if (c == '"') return parseString();
            if (c == 't') return parseLiteral("true", Boolean.TRUE);
            if (c == 'f') return parseLiteral("false", Boolean.FALSE);
            if (c == 'n') return parseLiteral("null", null);
            if (c == '-' || (c >= '0' && c <= '9')) return parseNumber();
            throw new JsonException("رمز غير متوقع '" + c + "' عند الموضع " + pos);
        }

        private Map<String, Object> parseObject(int depth) throws JsonException {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (consume('}')) return map;
            while (true) {
                skipWhitespace();
                if (pos >= text.length() || text.charAt(pos) != '"') {
                    throw new JsonException("مفتاح كائن غير نصي عند الموضع " + pos);
                }
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue(depth + 1);
                if (map.containsKey(key)) {
                    throw new JsonException("مفتاح مكرر: " + key);
                }
                map.put(key, value);
                skipWhitespace();
                if (consume('}')) return map;
                expect(',');
            }
        }

        private List<Object> parseArray(int depth) throws JsonException {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (consume(']')) return list;
            while (true) {
                list.add(parseValue(depth + 1));
                skipWhitespace();
                if (consume(']')) return list;
                expect(',');
            }
        }

        private String parseString() throws JsonException {
            StringBuilder sb = new StringBuilder();
            pos++; // "
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw new JsonException("رمز تحكم غير مهرب في نص");
                if (c == '\\') {
                    if (pos >= text.length()) break;
                    char esc = text.charAt(pos++);
                    switch (esc) {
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
                            if (pos + 4 > text.length()) {
                                throw new JsonException("هروب \\u ناقص");
                            }
                            String hex = text.substring(pos, pos + 4);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw new JsonException("هروب \\u غير صالح");
                            }
                            pos += 4;
                            break;
                        default:
                            throw new JsonException("هروب غير صالح: \\" + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new JsonException("نص غير منتهٍ");
        }

        private JsonNumber parseNumber() throws JsonException {
            int start = pos;
            if (pos < text.length() && text.charAt(pos) == '-') pos++;
            if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                throw new JsonException("عدد غير صالح عند الموضع " + start);
            }
            if (text.charAt(pos) == '0') {
                pos++;
            } else {
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && text.charAt(pos) == '.') {
                pos++;
                if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                    throw new JsonException("عدد غير صالح عند الموضع " + start);
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                pos++;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-'))
                    pos++;
                if (pos >= text.length() || !Character.isDigit(text.charAt(pos))) {
                    throw new JsonException("عدد غير صالح عند الموضع " + start);
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            }
            return new JsonNumber(text.substring(start, pos));
        }

        private Object parseLiteral(String literal, Object value) throws JsonException {
            if (text.regionMatches(pos, literal, 0, literal.length())) {
                pos += literal.length();
                return value;
            }
            throw new JsonException("قيمة غير صالحة عند الموضع " + pos);
        }

        private void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++;
                else break;
            }
        }

        private boolean consume(char c) {
            if (pos < text.length() && text.charAt(pos) == c) {
                pos++;
                return true;
            }
            return false;
        }

        private void expect(char c) throws JsonException {
            if (!consume(c)) {
                throw new JsonException("توقعت '" + c + "' عند الموضع " + pos);
            }
        }
    }

    // ================= أدوات مشتركة =================

    /** أولوية تنازلياً، ثم استحقاق تصاعدياً (بلا تاريخ أخيراً)، ثم الأقدم. */
    private static final Comparator<Task> TASK_ORDER =
            new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    if (a.priority != b.priority) return b.priority - a.priority;
                    String dueA = isValidDate(a.dueDate) ? a.dueDate : "9999-12-31";
                    String dueB = isValidDate(b.dueDate) ? b.dueDate : "9999-12-31";
                    int byDue = dueA.compareTo(dueB);
                    if (byDue != 0) return byDue;
                    long remA = a.reminderAt > 0 ? a.reminderAt : Long.MAX_VALUE;
                    long remB = b.reminderAt > 0 ? b.reminderAt : Long.MAX_VALUE;
                    if (remA != remB) return remA < remB ? -1 : 1;
                    if (a.createdAt != b.createdAt) return a.createdAt < b.createdAt ? -1 : 1;
                    return safeTitle(a, "ar").compareTo(safeTitle(b, "ar"));
                }
            };

    private static List<Task> liveTasks(List<Task> tasks) {
        List<Task> live = new ArrayList<>();
        if (tasks != null) {
            for (Task task : tasks) {
                if (task != null && !task.deleted) live.add(task);
            }
        }
        return live;
    }

    private static String trimOr(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    private static boolean isValidDate(String date) {
        if (date == null || date.length() != 10) return false;
        Calendar cal = RecurrenceLogic.parseDate(date);
        return cal != null && date.equals(RecurrenceLogic.formatDate(cal));
    }
}
