package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * منطق مصفوفة آيزنهاور خالص (0.6.26، بلا أندرويد، قابل للاختبار على JVM): اشتقاق أربعة أرباع من
 * بيانات قائمة فقط — لا نموذج بيانات جديد ولا حقل محفوظ؛ كل عرض يعيد الاشتقاق من الأولوية
 * والاستحقاق الحاليين، فتتحرك المهمة بين الأرباع تلقائياً حين تتغير أولويتها أو يقترب موعدها.
 *
 * <p>قاعدة الاشتقاق بالضبط: - «مهم» = أولوية عالية فقط (priority >= 2). المتوسطة (1) هي الافتراضية
 * لكل مهمة جديدة (QuickAddParser/AgentActions)، فشمولها يجعل أغلب المهام «مهمة» ويفرغ المصفوفة من
 * معناها؛ من أراد مهمة في ربع «مهم» يرفع أولويتها لعالية صراحة. قيم أولوية واردة فوق 2 تُعامل
 * كعالية، والسالبة كغير مهمة. - «عاجل» = من «اليوم» بالتعريف الموحّد (TodayLogic): متأخرة أو مستحقة
 * اليوم أو تذكيرها اليوم ولو استحقاقها لاحقاً، بتاريخ الجهاز المحلي من {@code now}. غداً بلا تذكير
 * اليوم ليس عاجلاً بعد. - المهام المفتوحة فقط: المكتملة والمحذوفة ناعماً وnull مستبعدة، ونفس uuid
 * وارد مرتين لا يصنع بطاقتين (DuplicateLogic.uniqueByUuid كما في الكانبان). - الترتيب داخل الربع:
 * الأقرب استحقاقاً أولاً (بلا تاريخ/ فاسد أخيراً)، ثم الأولوية تنازلياً، ثم التذكير الأقرب (بلا
 * تذكير أخيراً)، ثم الأقدم إنشاءً، ثم العنوان — ترتيب حتمي ثابت لا يهتز بين إعادة بناء وأخرى. - كل
 * الدوال تأخذ {@code now} (epoch-ms) صراحة ولا تقرأ ساعة النظام.
 */
public final class EisenhowerLogic {

    private EisenhowerLogic() {}

    /** الأرباع الأربعة بترتيب العرض (الأحمر أولاً). */
    public enum Quadrant {
        DO_FIRST("do_first", "مهم وعاجل", "افعلها الآن"),
        SCHEDULE("schedule", "مهم غير عاجل", "جدولها لوقت لاحق"),
        DELEGATE("delegate", "عاجل غير مهم", "فوّضها أو أنجزها بسرعة"),
        ELIMINATE("eliminate", "غير مهم وغير عاجل", "احذفها أو أجّلها");

        private final String key;
        private final String labelAr;
        private final String hintAr;

        Quadrant(String key, String labelAr, String hintAr) {
            this.key = key;
            this.labelAr = labelAr;
            this.hintAr = hintAr;
        }

        /** مفتاح ثابت لحالة الطيّ/الواجهة. */
        public String key() {
            return key;
        }

        public String labelAr() {
            return labelAr;
        }

        /** إرشاد قصير تحت عنوان الربع (مفتاح I18n عربي). */
        public String hintAr() {
            return hintAr;
        }

        public boolean important() {
            return this == DO_FIRST || this == SCHEDULE;
        }

        public boolean urgent() {
            return this == DO_FIRST || this == DELEGATE;
        }

        /** من مفتاح key() أو null إن غير معروف. */
        public static Quadrant fromKey(String key) {
            if (key == null) return null;
            for (Quadrant quadrant : values()) {
                if (quadrant.key.equals(key)) return quadrant;
            }
            return null;
        }
    }

    /** بطاقة ربع واحد: مهامه مرتبة بـ QUADRANT_ORDER. */
    public static class QuadrantCard {
        public Quadrant quadrant;
        public final List<Task> tasks = new ArrayList<>();

        public int count() {
            return tasks.size();
        }

        public boolean isEmpty() {
            return tasks.isEmpty();
        }
    }

    // ================= الاشتقاق =================

    /** «مهم»: أولوية عالية فقط (المتوسطة افتراضية فلا تُحسب). */
    public static boolean isImportant(Task task) {
        return task != null && task.priority >= 2;
    }

    /** «عاجل»: من «اليوم» بالتعريف الموحّد نفسه. */
    public static boolean isUrgent(Task task, long now) {
        if (task == null || task.done || task.deleted) return false;
        return TodayLogic.evaluateNow(task, now, java.util.TimeZone.getDefault(), null).isToday();
    }

    /** ربع مهمة مفتوحة، أو null إن كانت null/مكتملة/محذوفة (لا تظهر في المصفوفة إطلاقاً). */
    public static Quadrant quadrantOf(Task task, long now) {
        if (task == null || task.done || task.deleted) return null;
        boolean important = isImportant(task);
        boolean urgent = isUrgent(task, now);
        if (important && urgent) return Quadrant.DO_FIRST;
        if (important) return Quadrant.SCHEDULE;
        if (urgent) return Quadrant.DELEGATE;
        return Quadrant.ELIMINATE;
    }

    /**
     * المصفوفة كاملة: أربع بطاقات دائماً بترتيب Quadrant حتى الفارغة (الواجهة تعرض «لا مهام» فيها)،
     * ومهام كل بطاقة مرتبة بـ QUADRANT_ORDER. القائمة الواردة لا تُلمس.
     */
    public static List<QuadrantCard> matrix(List<Task> tasks, long now) {
        List<QuadrantCard> out = new ArrayList<>();
        for (Quadrant quadrant : Quadrant.values()) {
            QuadrantCard card = new QuadrantCard();
            card.quadrant = quadrant;
            out.add(card);
        }
        for (Task task : DuplicateLogic.uniqueByUuid(tasks)) {
            Quadrant quadrant = quadrantOf(task, now);
            if (quadrant != null) {
                out.get(quadrant.ordinal()).tasks.add(task);
            }
        }
        for (QuadrantCard card : out) {
            Collections.sort(card.tasks, QUADRANT_ORDER);
        }
        return out;
    }

    /** مجموع المهام المفتوحة في مصفوفة محسوبة. */
    public static int totalOpen(List<QuadrantCard> matrix) {
        int total = 0;
        if (matrix != null) {
            for (QuadrantCard card : matrix) {
                if (card != null) total += card.count();
            }
        }
        return total;
    }

    // ================= الترتيب =================

    /**
     * ترتيب داخل الربع: استحقاق تصاعدياً (بلا تاريخ/فاسد أخيراً)، أولوية تنازلياً، تذكير تصاعدياً
     * (بلا تذكير أخيراً)، إنشاء تصاعدياً، عنوان.
     */
    public static final Comparator<Task> QUADRANT_ORDER =
            new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    String dueA = KanbanLogic.isValidDate(a.dueDate) ? a.dueDate : "9999-12-31";
                    String dueB = KanbanLogic.isValidDate(b.dueDate) ? b.dueDate : "9999-12-31";
                    int byDue = dueA.compareTo(dueB);
                    if (byDue != 0) return byDue;
                    if (a.priority != b.priority) {
                        return b.priority - a.priority;
                    }
                    long remA = a.reminderAt > 0 ? a.reminderAt : Long.MAX_VALUE;
                    long remB = b.reminderAt > 0 ? b.reminderAt : Long.MAX_VALUE;
                    if (remA != remB) return remA < remB ? -1 : 1;
                    if (a.createdAt != b.createdAt) {
                        return a.createdAt < b.createdAt ? -1 : 1;
                    }
                    return KanbanLogic.safeTitle(a).compareTo(KanbanLogic.safeTitle(b));
                }
            };
}
