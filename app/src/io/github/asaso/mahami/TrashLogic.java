package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * منطق سلة مهملات خالص لإصدار 6.0 (بلا أندرويد، قابل للاختبار على JVM).
 *
 * <p>نموذج البيانات الحالي لا يحوي حقل deletedAt: الحذف الناعم في TaskDb يضع deleted=1 ويرفع
 * updated_at إلى لحظة الحذف، لذا {@code updatedAt} للمهمة المحذوفة هو طابع الحذف المعتمد هنا
 * (deletedAtOf). قيد معروف: أي كتابة لاحقة على سجل tombstone (لا تحدث في المسارات الحالية) كانت
 * ستزيح هذا الطابع؛ إن أُضيف حقل deletedAt مستقبلاً يُبدَّل هنا فقط.
 *
 * <p>مبدأ صارم: لا حذف نهائي تلقائي صامت هنا إطلاقاً. الدوال تحدّد فقط المرشحين المنتهية صلاحيتهم
 * (expired) ليعرضهم المنسق/الواجهة على المستخدم ويقرر هو التنظيف. تنبيه مزامنة: إزالة tombstone
 * نهائياً قبل انتشار الحذف لبقية الأجهزة قد تُحيي المهمة من جهاز آخر عند المزامنة؛ قرار التطهير
 * وتوقيته على المنسق.
 *
 * <p>كل الدوال نقية (نسخ معدّلة، الأصل لا يُلمس) وتأخذ {@code now} صراحة.
 */
public final class TrashLogic {

    private TrashLogic() {}

    /** مدة الاحتفاظ الافتراضية قبل اعتبار المحذوفة منتهية الصلاحية. */
    public static final int DEFAULT_RETENTION_DAYS = 30;

    private static final long DAY_MS = 86400000L;

    // ================= الاستعلام =================

    public static boolean isInTrash(Task task) {
        return task != null && task.deleted;
    }

    /**
     * طابع حذف المهمة (epoch-ms) أو 0 إن لم تكن محذوفة/غير معروفة الطابع. انظر ملاحظة updatedAt في
     * ترويسة الملف.
     */
    public static long deletedAtOf(Task task) {
        if (!isInTrash(task) || task.updatedAt <= 0) return 0;
        return task.updatedAt;
    }

    /**
     * محتوى السلة: المحذوفة ناعماً فقط، الأحدث حذفاً أولاً (تعادل الطابع: الأحدث إنشاءً ثم
     * العنوان). القائمة جديدة لكن عناصرها مراجع الأصل (للعرض)؛ عدّل عبر restore/softDelete.
     */
    public static List<Task> trash(List<Task> tasks) {
        List<Task> out = new ArrayList<>();
        if (tasks != null) {
            for (Task task : tasks) {
                if (isInTrash(task)) out.add(task);
            }
        }
        Collections.sort(
                out,
                new Comparator<Task>() {
                    @Override
                    public int compare(Task a, Task b) {
                        long delA = deletedAtOf(a);
                        long delB = deletedAtOf(b);
                        if (delA != delB) return delA > delB ? -1 : 1;
                        if (a.createdAt != b.createdAt) {
                            return a.createdAt > b.createdAt ? -1 : 1;
                        }
                        return safeTitle(a).compareTo(safeTitle(b));
                    }
                });
        return out;
    }

    public static int trashCount(List<Task> tasks) {
        int n = 0;
        if (tasks != null) {
            for (Task task : tasks) if (isInTrash(task)) n++;
        }
        return n;
    }

    /** أيام بقاء المهمة في السلة (0 إن ليست فيها/طابعها مجهول/مستقبلي). */
    public static long daysInTrash(Task task, long now) {
        long deletedAt = deletedAtOf(task);
        if (deletedAt <= 0 || now <= deletedAt) return 0;
        return (now - deletedAt) / DAY_MS;
    }

    // ================= الحذف الناعم والاستعادة =================

    /**
     * نسخة محذوفة ناعماً: deleted=true وupdatedAt=now (طابع الحذف). بقية الحقول كما هي
     * (done/completedAt/التذكير محفوظة للاستعادة). المحذوفة أصلاً ترجع نسخة مطابقة دون رفع
     * updatedAt حتى لا يتجدد طابع حذفها. null يعيد null.
     */
    public static Task softDelete(Task task, long now) {
        if (task == null) return null;
        Task copy = task.copy();
        if (!copy.deleted) {
            copy.deleted = true;
            copy.updatedAt = now;
        }
        return copy;
    }

    /**
     * نسخة مستعادة: deleted=false وupdatedAt=now، مع الحفاظ على حالة الإكمال والاستحقاق والتذكير
     * كما كانت قبل الحذف. غير المحذوفة ترجع نسخة مطابقة دون تغيير. null يعيد null.
     */
    public static Task restore(Task task, long now) {
        if (task == null) return null;
        Task copy = task.copy();
        if (copy.deleted) {
            copy.deleted = false;
            copy.updatedAt = now;
        }
        return copy;
    }

    /** استعادة كل محذوفات القائمة (نسخ جديدة؛ غير المحذوفة تُتجاهل). */
    public static List<Task> restoreAll(List<Task> tasks, long now) {
        List<Task> out = new ArrayList<>();
        for (Task task : trash(tasks)) out.add(restore(task, now));
        return out;
    }

    // ================= انتهاء الصلاحية (تحديد فقط، لا حذف) =================

    /** لحظة انتهاء صلاحية محذوفة، أو 0 إن طابع حذفها مجهول. */
    public static long expiresAt(Task task, int retentionDays) {
        long deletedAt = deletedAtOf(task);
        if (deletedAt <= 0) return 0;
        return deletedAt + Math.max(0, retentionDays) * DAY_MS;
    }

    /**
     * هل انتهت صلاحيتها للتنظيف الاختياري؟ محذوفة وطابعها معروف ومرّت مدة الاحتفاظ كاملة (now >=
     * deletedAt + retention). مجهولة الطابع لا تنتهي أبداً (لا تطهير لبيانات لا نعرف عمرها).
     */
    public static boolean isExpired(Task task, long now, int retentionDays) {
        long expires = expiresAt(task, retentionDays);
        return expires > 0 && now >= expires;
    }

    public static boolean isExpired(Task task, long now) {
        return isExpired(task, now, DEFAULT_RETENTION_DAYS);
    }

    /**
     * مرشحو التنظيف الاختياري: المنتهية صلاحيتهم، الأقدم حذفاً أولاً. تحديد فقط — لا يُحذف شيء هنا
     * ولا في أي مكان ضمن هذا الملف.
     */
    public static List<Task> expired(List<Task> tasks, long now, int retentionDays) {
        List<Task> out = new ArrayList<>();
        for (Task task : trash(tasks)) {
            if (isExpired(task, now, retentionDays)) out.add(task);
        }
        Collections.reverse(out); // trash أحدث أولاً؛ هنا أقدم أولاً
        return out;
    }

    public static List<Task> expired(List<Task> tasks, long now) {
        return expired(tasks, now, DEFAULT_RETENTION_DAYS);
    }

    /**
     * محذوفات ستنتهي صلاحيتها خلال withinDays يوماً (غير المنتهية بعد)، الأقرب انتهاءً أولاً —
     * لتنبيه «ستُقترح للتنظيف قريباً» في الواجهة.
     */
    public static List<Task> expiringSoon(
            List<Task> tasks, long now, int retentionDays, int withinDays) {
        long horizon = now + Math.max(0, withinDays) * DAY_MS;
        List<Task> out = new ArrayList<>();
        for (Task task : trash(tasks)) {
            long expires = expiresAt(task, retentionDays);
            if (expires > now && expires <= horizon) out.add(task);
        }
        Collections.sort(
                out,
                new Comparator<Task>() {
                    @Override
                    public int compare(Task a, Task b) {
                        long expA = expiresAt(a, retentionDays);
                        long expB = expiresAt(b, retentionDays);
                        if (expA != expB) return expA < expB ? -1 : 1;
                        return safeTitle(a).compareTo(safeTitle(b));
                    }
                });
        return out;
    }

    // ================= ملخص =================

    public static class TrashSummary {
        public int count;

        /** منتهية الصلاحية للتنظيف الاختياري. */
        public int expiredCount;

        /** أقدم طابع حذف معروف أو 0. */
        public long oldestDeletedAt;

        /** أحدث طابع حذف معروف أو 0. */
        public long newestDeletedAt;

        /** محذوفات بطابع حذف مجهول (updatedAt <= 0). */
        public int unknownAgeCount;
    }

    public static TrashSummary summarize(List<Task> tasks, long now, int retentionDays) {
        TrashSummary summary = new TrashSummary();
        for (Task task : trash(tasks)) {
            summary.count++;
            long deletedAt = deletedAtOf(task);
            if (deletedAt <= 0) {
                summary.unknownAgeCount++;
            } else {
                if (summary.oldestDeletedAt == 0 || deletedAt < summary.oldestDeletedAt) {
                    summary.oldestDeletedAt = deletedAt;
                }
                if (deletedAt > summary.newestDeletedAt) {
                    summary.newestDeletedAt = deletedAt;
                }
            }
            if (isExpired(task, now, retentionDays)) summary.expiredCount++;
        }
        return summary;
    }

    public static TrashSummary summarize(List<Task> tasks, long now) {
        return summarize(tasks, now, DEFAULT_RETENTION_DAYS);
    }

    private static String safeTitle(Task task) {
        return task.title == null ? "" : task.title.trim();
    }
}
