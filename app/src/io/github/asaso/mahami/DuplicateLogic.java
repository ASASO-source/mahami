package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * منطق تكرار مهمة واكتشاف المكررات خالص لإصدار 6.0 (بلا أندرويد، قابل للاختبار على JVM). ملف إضافي
 * خارج الأربعة المطلوبة، أُضيف لأن بند الاختبارات اشترط تغطيته إن أُضيف؛ حذفه لا يكسر بقية الملفات
 * عدا اعتماد SmartFilters على normalizeTitle للمطابقة العربية المتسامحة.
 *
 * <p>التطبيع العربي للمقارنة (لا يغيّر النص المعروض أبداً): حذف التشكيل والتطويل، توحيد إ/أ/آ→ا
 * وى→ي وة→ه وؤ→و وئ→ي، حذف علامات الترقيم، ضغط الفراغات، أحرف صغيرة للاتيني، وتجريد لاحقة «(نسخة)»
 * وبادئة «نسخة من» حتى تُكتشف النسخة كمكررة من أصلها.
 */
public final class DuplicateLogic {

    private DuplicateLogic() {}

    /** لاحقة عنوان النسخة المكررة. */
    public static final String COPY_SUFFIX_AR = " (نسخة)";

    /** عتبة التشابه الافتراضية لاعتبار عنوانين «متشابهين». */
    public static final double DEFAULT_SIMILARITY_THRESHOLD = 0.8;

    // ================= تكرار مهمة =================

    /**
     * نسخة جديدة من مهمة جاهزة للإدخال: id=0 وuuid جديد، مفتوحة غير محذوفة،
     * completedAt/focusMinutes مصفّرة، createdAt/updatedAt=now، مهام فرعية منسوخة بمعرّفات جديدة
     * وحالة غير منجزة، وبقية الحقول (استحقاق/تذكير/تكرار/مشروع/تصنيف/وسوم/ملاحظات) كما هي. العنوان
     * تلحقه « (نسخة)» مرة واحدة (لا تتكدس عند تكرار النسخة). الأصل لا يُلمس؛ null يعيد null.
     */
    public static Task duplicate(Task task, long now) {
        return duplicate(task, now, "ar");
    }

    /** مثل duplicate مع لاحقة «(نسخة)» بلغة الواجهة. */
    public static Task duplicate(Task task, long now, String lang) {
        if (task == null) return null;
        Task copy = task.copy();
        copy.id = 0;
        copy.uuid = UUID.randomUUID().toString();
        copy.done = false;
        copy.deleted = false;
        copy.completedAt = 0;
        copy.focusMinutes = 0;
        copy.createdAt = now;
        copy.updatedAt = now;
        String title = copy.title == null ? "" : copy.title.trim();
        String suffix = " " + I18n.translate(lang, "(نسخة)");
        if (!title.endsWith(suffix.trim()) && !title.endsWith(COPY_SUFFIX_AR.trim())) {
            title = title + suffix;
        }
        copy.title = title.trim();
        copy.subtasks = new ArrayList<>();
        if (task.subtasks != null) {
            for (Task.Subtask subtask : task.subtasks) {
                if (subtask == null) continue;
                copy.subtasks.add(
                        new Task.Subtask(UUID.randomUUID().toString(), subtask.title, false));
            }
        }
        return copy;
    }

    // ================= التطبيع =================

    /** عنوان مطبّع للمقارنة/البحث المتسامح (انظر ترويسة الملف). */
    public static String normalizeTitle(String title) {
        if (title == null) return "";
        String text = title.trim();
        // تجريد بادئة/لاحقة النسخ قبل التطبيع الحرفي
        if (text.startsWith("نسخة من ")) {
            text = text.substring("نسخة من ".length());
        }
        // لواحق «(نسخة)» بكل لغات الواجهة حتى تُكشف مكررات
        // أُنشئت بلغة أخرى
        String[] copySuffixes = {
            COPY_SUFFIX_AR.trim(), "(copy)", "(copie)", "(copia)", "(kopya)", "(نقل)"
        };
        for (String suffix : copySuffixes) {
            if (text.endsWith(suffix)) {
                text = text.substring(0, text.length() - suffix.length());
                break;
            }
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x064B && c <= 0x0652) continue; // تشكيل
            if (c == 0x0670 || c == 0x0640) continue; // ألف خنجرية/تطويل
            switch (c) {
                case 'إ':
                case 'أ':
                case 'آ':
                case 'ٱ':
                    c = 'ا';
                    break;
                case 'ى':
                    c = 'ي';
                    break;
                case 'ة':
                    c = 'ه';
                    break;
                case 'ؤ':
                    c = 'و';
                    break;
                case 'ئ':
                    c = 'ي';
                    break;
                default:
                    break;
            }
            if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            } else if (Character.isWhitespace(c)) {
                sb.append(' ');
            }
            // علامات الترقيم والرموز تُحذف
        }
        return sb.toString().trim().replaceAll(" +", " ");
    }

    // ================= اكتشاف المكررات =================

    /**
     * مجموعات مهام حية (غير محذوفة) بعناوين مطبّعة متطابقة، كل مجموعة عنصران فأكثر، مرتبة بالأكبر
     * حجماً ثم العنوان المطبّع. العناوين الفارغة بعد التطبيع تُتجاهل. عناصر المجموعة مراجع الأصل
     * مرتبة بالأقدم إنشاءً (الأصل المرجح أولاً).
     */
    public static List<List<Task>> findDuplicates(List<Task> tasks) {
        Map<String, List<Task>> byTitle = new LinkedHashMap<>();
        if (tasks != null) {
            // المحذوفات تُرشَّح قبل انهيار المعرّف حتى لا تطغى نسخة
            // محذوفة أحدث على حية بنفس المعرّف في قائمة مختلطة
            List<Task> live = new ArrayList<>();
            for (Task task : tasks) {
                if (task != null && !task.deleted) live.add(task);
            }
            for (Task task : uniqueByUuid(live)) {
                String normalized = normalizeTitle(task.title);
                if (normalized.isEmpty()) continue;
                List<Task> group = byTitle.get(normalized);
                if (group == null) {
                    group = new ArrayList<>();
                    byTitle.put(normalized, group);
                }
                group.add(task);
            }
        }
        List<List<Task>> out = new ArrayList<>();
        for (List<Task> group : byTitle.values()) {
            if (group.size() < 2) continue;
            Collections.sort(
                    group,
                    new Comparator<Task>() {
                        @Override
                        public int compare(Task a, Task b) {
                            if (a.createdAt != b.createdAt) {
                                return a.createdAt < b.createdAt ? -1 : 1;
                            }
                            return safeTitle(a).compareTo(safeTitle(b));
                        }
                    });
            out.add(group);
        }
        Collections.sort(
                out,
                new Comparator<List<Task>>() {
                    @Override
                    public int compare(List<Task> a, List<Task> b) {
                        if (a.size() != b.size()) return b.size() - a.size();
                        return normalizeTitle(a.get(0).title)
                                .compareTo(normalizeTitle(b.get(0).title));
                    }
                });
        return out;
    }

    /** مكررات مهمة بعينها ضمن قائمة (بلا نفسها، بلا محذوفات). */
    public static List<Task> duplicatesOf(Task task, List<Task> tasks) {
        List<Task> out = new ArrayList<>();
        if (task == null || tasks == null) return out;
        String normalized = normalizeTitle(task.title);
        if (normalized.isEmpty()) return out;
        for (Task other : tasks) {
            if (other == null || other.deleted || other == task) continue;
            if (task.uuid != null && task.uuid.equals(other.uuid)) continue;
            if (normalized.equals(normalizeTitle(other.title))) out.add(other);
        }
        return out;
    }

    public static boolean hasDuplicates(List<Task> tasks) {
        return !findDuplicates(tasks).isEmpty();
    }

    /**
     * إزالة تكرار العرض فقط: نفس uuid أكثر من مرة في قائمة واحدة (إعادة تحميل/دمج قوائم) يُبقى منه
     * الأحدث updatedAt (وعند التعادل المحذوف يفوز كي لا تعود مهمة محذوفة). مهام بلا uuid تُبقى كلها
     * (لا هوية للمقارنة) عدا نفس المرجع مكرراً. الترتيب الأصلي محفوظ بموضع أول ظهور. هذا لا يمسّ
     * المكررات الحقيقية بمعرّفات مختلفة.
     */
    public static List<Task> uniqueByUuid(List<Task> tasks) {
        List<Task> out = new ArrayList<>();
        Map<String, Integer> indexByUuid = new LinkedHashMap<>();
        if (tasks == null) return out;
        for (Task task : tasks) {
            if (task == null) continue;
            String uuid = task.uuid == null ? "" : task.uuid.trim();
            if (uuid.isEmpty()) {
                if (!out.contains(task)) out.add(task);
                continue;
            }
            Integer index = indexByUuid.get(uuid);
            if (index == null) {
                indexByUuid.put(uuid, out.size());
                out.add(task);
            } else {
                Task existing = out.get(index);
                boolean replace =
                        task.updatedAt > existing.updatedAt
                                || (task.updatedAt == existing.updatedAt
                                        && task.deleted
                                        && !existing.deleted);
                if (replace) out.set(index, task);
            }
        }
        return out;
    }

    // ================= مكررات محتملة (تنظيم/كانبان) =================

    /**
     * مجموعات «مكررة محتملة»: عنوان مطبّع واحد + استحقاق واحد (أو كلاهما بلا تاريخ) + تصنيف ومشروع
     * متوافقان (متطابقان بعد التطبيع أو أحدهما فارغ، دون أن تجسر مهمة فارغة النطاق قيمتين متعارضتين
     * في مجموعة واحدة). أضيق من findDuplicates (العنوان وحده) حتى لا تُعلَّم مهام مشروعة متكررة
     * العنوان بتواريخ/مشاريع مختلفة. مهام حية فقط، وبمعرّفات مختلفة فعلاً (نفس uuid = تكرار عرض
     * يُنهار أولاً). عناصر المجموعة مرتبة بترتيب الحفظ: الأقدم إنشاءً أولاً. الكشف للعرض والتنبيه
     * فقط — لا حذف ولا دمج صامت أبداً؛ الدمج يحتاج موافقة صريحة في الواجهة ثم mergeGroup.
     */
    public static List<List<Task>> findLikelyDuplicates(List<Task> tasks) {
        Map<String, List<Task>> byTitleDue = new LinkedHashMap<>();
        List<Task> liveTasks = new ArrayList<>();
        if (tasks != null) {
            for (Task task : tasks) {
                if (task != null && !task.deleted) liveTasks.add(task);
            }
        }
        for (Task task : uniqueByUuid(liveTasks)) {
            String normalized = normalizeTitle(task.title);
            if (normalized.isEmpty()) continue;
            String due = task.dueDate == null ? "" : task.dueDate.trim();
            String key = normalized + "\u0000" + due;
            List<Task> group = byTitleDue.get(key);
            if (group == null) {
                group = new ArrayList<>();
                byTitleDue.put(key, group);
            }
            group.add(task);
        }
        List<List<Task>> out = new ArrayList<>();
        for (List<Task> group : byTitleDue.values()) {
            if (group.size() < 2) continue;
            // عنقدة بتوافق التصنيف/المشروع على مستوى العنقود كله:
            // فارغ متوافق مع أي قيمة، لكن مهمة فارغة النطاق لا تجسر
            // قيمتين متعارضتين (دراسة + فارغ + عمل) في مجموعة دمج
            // واحدة فيضيع أحد التصنيفين/المشروعين عند الدمج. مهمة
            // تنضم لعنقود فقط إن بقيت قيمه غير الفارغة قيمة واحدة
            // لكل من التصنيف والمشروع بعد انضمامها.
            // الأكمل نطاقاً يبذر العناقيد أولاً حتى لا تبذر مهمة
            // فارغة النطاق عنقوداً يبتلع نطاقين متعارضين.
            Collections.sort(
                    group,
                    new Comparator<Task>() {
                        @Override
                        public int compare(Task a, Task b) {
                            int sa = completenessScore(a);
                            int sb = completenessScore(b);
                            if (sa != sb) return sb - sa;
                            return KEEPER_ORDER.compare(a, b);
                        }
                    });
            List<List<Task>> clusters = new ArrayList<>();
            for (Task task : group) {
                List<Task> home = null;
                for (List<Task> cluster : clusters) {
                    if (clusterCompatible(cluster, task)) {
                        home = cluster;
                        break;
                    }
                }
                if (home == null) {
                    home = new ArrayList<>();
                    clusters.add(home);
                }
                home.add(task);
            }
            for (List<Task> cluster : clusters) {
                if (cluster.size() < 2) continue;
                Collections.sort(cluster, KEEPER_ORDER);
                out.add(cluster);
            }
        }
        Collections.sort(
                out,
                new Comparator<List<Task>>() {
                    @Override
                    public int compare(List<Task> a, List<Task> b) {
                        if (a.size() != b.size()) return b.size() - a.size();
                        return normalizeTitle(a.get(0).title)
                                .compareTo(normalizeTitle(b.get(0).title));
                    }
                });
        return out;
    }

    /**
     * هل تنضم task لعنقود دون تعارض نطاق؟ كل قيمة غير فارغة في العنقود (تصنيفاً ومشروعاً، بعد
     * التطبيع) يجب أن تطابق قيمة المهمة إن كانت غير فارغة؛ الفارغ لا يتعارض مع شيء.
     */
    private static boolean clusterCompatible(List<Task> cluster, Task task) {
        String category = normalizeTitle(task.category);
        String project = normalizeTitle(task.project);
        for (Task member : cluster) {
            String memberCategory = normalizeTitle(member.category);
            if (!category.isEmpty()
                    && !memberCategory.isEmpty()
                    && !category.equals(memberCategory)) return false;
            String memberProject = normalizeTitle(member.project);
            if (!project.isEmpty() && !memberProject.isEmpty() && !project.equals(memberProject))
                return false;
        }
        return true;
    }

    /** معرّفات كل المهام الواقعة في مجموعة مكررة محتملة (لشارة الكانبان). */
    public static Set<String> likelyDuplicateUuids(List<Task> tasks) {
        Set<String> out = new HashSet<>();
        for (List<Task> group : findLikelyDuplicates(tasks)) {
            for (Task task : group) {
                if (task.uuid != null && !task.uuid.trim().isEmpty()) {
                    out.add(task.uuid.trim());
                }
            }
        }
        return out;
    }

    /**
     * درجة اكتمال مهمة للمفاضلة عند الدمج: خطوات ومرفقات وملاحظات وتصنيف/مشروع/وسوم/تذكير/تكرار
     * ودقائق تركيز. الأعلى أكمل.
     */
    public static int completenessScore(Task task) {
        if (task == null) return -1;
        int score = 0;
        if (task.subtasks != null) score += task.subtasks.size() * 3;
        if (!isBlank(task.attachmentNames)) {
            score += splitNames(task.attachmentNames).size() * 3;
        }
        if (!isBlank(task.notes)) score += 2;
        if (!isBlank(task.category)) score += 1;
        if (!isBlank(task.project)) score += 1;
        if (!isBlank(task.tags)) score += 1;
        if (task.dueDate != null && !task.dueDate.trim().isEmpty()) score += 1;
        if (task.reminderAt > 0) score += 1;
        if (task.isRecurring()) score += 1;
        if (task.focusMinutes > 0) score += 2;
        return score;
    }

    /**
     * ترتيب الحفظ: الأقدم إنشاءً أولاً (هويته تبقى)، وعند التعادل أو غياب الطابع الأكمل ثم الأحدث
     * تحديثاً. طابع إنشاء 0 = مجهول فيُعامل كالأحدث لا الأقدم.
     */
    public static final Comparator<Task> KEEPER_ORDER =
            new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    long ca = a.createdAt > 0 ? a.createdAt : Long.MAX_VALUE;
                    long cb = b.createdAt > 0 ? b.createdAt : Long.MAX_VALUE;
                    if (ca != cb) return ca < cb ? -1 : 1;
                    int sa = completenessScore(a);
                    int sb = completenessScore(b);
                    if (sa != sb) return sb - sa;
                    if (a.updatedAt != b.updatedAt) {
                        return a.updatedAt > b.updatedAt ? -1 : 1;
                    }
                    return safeTitle(a).compareTo(safeTitle(b));
                }
            };

    /** المهمة التي ستبقى عند دمج مجموعة (الأقدم/الأكمل)، أو null. */
    public static Task chooseKeeper(List<Task> group) {
        Task best = null;
        if (group != null) {
            for (Task task : group) {
                if (task == null || task.deleted) continue;
                if (best == null || KEEPER_ORDER.compare(task, best) < 0) {
                    best = task;
                }
            }
        }
        return best;
    }

    /** نتيجة دمج مجموعة: الباقية مدمجة + الزائدة محذوفة ناعماً. */
    public static class MergeResult {
        public Task keeper;
        public final List<Task> removed = new ArrayList<>();
    }

    /**
     * دمج مجموعة مكررة في الأقدم/الأكمل دون فقدان: الخطوات اتحاد (الإنجاز OR لنفس الخطوة)، أسماء
     * المرفقات اتحاد، دقائق التركيز الأكبر (لا مجموع حتى لا يتضاعف نفس العمل المسجل على نسختين)،
     * الملاحظات اتحاد كتل مختلفة، الوسوم اتحاد، الأولوية الأعلى، الاستحقاق الأقرب، التذكير أقرب
     * مستقبلي، التصنيف/المشروع أول غير فارغ، التكرار إن وُجد في أي نسخة. «مكتملة» فقط إن اكتملت كل
     * النسخ (نسخة مفتوحة تعني عملاً باقياً لا يُخفى). الزائدة تُحذف ناعماً (tombstone قابل
     * للاستعادة/التراجع) لا نهائياً. الأصول لا تُلمس؛ النتيجة نسخ جاهزة للحفظ. مجموعة بأقل من
     * مهمتين حيتين تعيد null.
     */
    public static MergeResult mergeGroup(List<Task> group, long now) {
        List<Task> live = new ArrayList<>();
        if (group != null) {
            for (Task task : uniqueByUuid(group)) {
                if (!task.deleted) live.add(task);
            }
        }
        if (live.size() < 2) return null;
        Collections.sort(live, KEEPER_ORDER);
        Task keeper = live.get(0);
        List<Task> others = new ArrayList<>(live.subList(1, live.size()));
        MergeResult result = new MergeResult();
        result.keeper = mergeInto(keeper, others, now);
        for (Task other : others) {
            Task tombstone = other.copy();
            tombstone.deleted = true;
            tombstone.reminderAt = 0;
            tombstone.updatedAt = now;
            result.removed.add(tombstone);
        }
        return result;
    }

    /**
     * دمج حقول others في نسخة من keeper (هوية keeper وعنوانه يبقيان، إلا لاحقة «(نسخة)» تُزال إن
     * وُجد عنوان نظيف في نسخة أخرى). تُستخدم أيضاً لدمج الوكيل اليدوي حتى لا يختلف منطقان.
     */
    public static Task mergeInto(Task keeper, List<Task> others, long now) {
        if (keeper == null) return null;
        Task merged = keeper.copy();
        List<Task> all = new ArrayList<>();
        all.add(keeper);
        if (others != null) {
            for (Task other : others) if (other != null) all.add(other);
        }
        // العنوان: نظيف بلا لاحقة نسخة إن أمكن
        if (safeTitle(merged).endsWith(COPY_SUFFIX_AR.trim())) {
            for (Task task : all) {
                String title = safeTitle(task);
                if (!title.isEmpty() && !title.endsWith(COPY_SUFFIX_AR.trim())) {
                    merged.title = title;
                    break;
                }
            }
        }
        // الملاحظات: اتحاد كتل مختلفة بترتيب الأطول أولاً
        List<String> noteBlocks = new ArrayList<>();
        for (Task task : all) {
            String notes = task.notes == null ? "" : task.notes.trim();
            if (!notes.isEmpty() && !noteBlocks.contains(notes)) {
                boolean covered = false;
                for (String block : noteBlocks) {
                    if (block.contains(notes)) {
                        covered = true;
                        break;
                    }
                }
                if (!covered) {
                    noteBlocks.removeIf(
                            new java.util.function.Predicate<String>() {
                                @Override
                                public boolean test(String block) {
                                    return notes.contains(block);
                                }
                            });
                    noteBlocks.add(notes);
                }
            }
        }
        merged.notes = join(noteBlocks, "\n");
        // الخطوات: اتحاد بالعنوان المطبّع، والإنجاز OR
        Map<String, Task.Subtask> subtasks = new LinkedHashMap<>();
        for (Task task : all) {
            if (task.subtasks == null) continue;
            for (Task.Subtask sub : task.subtasks) {
                if (sub == null || isBlank(sub.title)) continue;
                String key = normalizeTitle(sub.title);
                Task.Subtask existing = subtasks.get(key);
                if (existing == null) {
                    subtasks.put(key, sub.copy());
                } else if (sub.done) {
                    existing.done = true;
                }
            }
        }
        merged.subtasks = new ArrayList<>(subtasks.values());
        // الوسوم وأسماء المرفقات: اتحاد بلا تكرار
        merged.tags = join(unionNames(all, true), ", ");
        merged.attachmentNames = join(unionNames(all, false), ", ");
        int focus = 0;
        int priority = merged.priority;
        String due = null;
        long reminder = 0;
        long created = Long.MAX_VALUE;
        long completedAt = 0;
        boolean allDone = true;
        for (Task task : all) {
            focus = Math.max(focus, Math.max(0, task.focusMinutes));
            priority = Math.max(priority, task.priority);
            if (task.dueDate != null
                    && !task.dueDate.trim().isEmpty()
                    && (due == null || task.dueDate.trim().compareTo(due) < 0)) {
                due = task.dueDate.trim();
            }
            if (task.reminderAt > now && (reminder == 0 || task.reminderAt < reminder)) {
                reminder = task.reminderAt;
            }
            if (task.createdAt > 0) created = Math.min(created, task.createdAt);
            if (!task.done) allDone = false;
            completedAt = Math.max(completedAt, task.completedAt);
            if (isBlank(merged.category) && !isBlank(task.category)) {
                merged.category = task.category.trim();
            }
            if (isBlank(merged.project) && !isBlank(task.project)) {
                merged.project = task.project.trim();
            }
            if (!merged.isRecurring() && task.isRecurring()) {
                merged.recurrence = task.recurrence;
                merged.recurrenceInterval = Math.max(1, task.recurrenceInterval);
            }
        }
        merged.focusMinutes = focus;
        merged.priority = Math.max(0, Math.min(2, priority));
        merged.dueDate = due;
        merged.reminderAt = reminder;
        // تذكير بعد الاستحقاق خطأ جدولة قديم؛ لا يُبقى (كما في دمج الوكيل)
        if (reminder > 0 && due != null && reminderDateString(reminder).compareTo(due) > 0) {
            merged.reminderAt = 0;
        }
        merged.done = allDone;
        merged.completedAt = allDone ? completedAt : 0;
        merged.deleted = false;
        if (created != Long.MAX_VALUE) merged.createdAt = created;
        merged.updatedAt = now;
        return merged;
    }

    private static String reminderDateString(long epochMs) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(epochMs);
        return String.format(
                Locale.US,
                "%04d-%02d-%02d",
                cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.MONTH) + 1,
                cal.get(java.util.Calendar.DAY_OF_MONTH));
    }

    private static List<String> unionNames(List<Task> all, boolean tags) {
        Map<String, String> byNormalized = new LinkedHashMap<>();
        for (Task task : all) {
            String raw = tags ? task.tags : task.attachmentNames;
            for (String name : splitNames(raw)) {
                String key = normalizeTitle(name);
                if (!key.isEmpty() && !byNormalized.containsKey(key)) {
                    byNormalized.put(key, name);
                }
            }
        }
        return new ArrayList<>(byNormalized.values());
    }

    /** تقسيم قائمة أسماء/وسوم مفصولة بفواصل (، أو ,). */
    public static List<String> splitNames(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String part : raw.split("[,،]")) {
            String name = part.trim();
            if (!name.isEmpty()) out.add(name);
        }
        return out;
    }

    private static String join(List<String> parts, String separator) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (sb.length() > 0) sb.append(separator);
            sb.append(part);
        }
        return sb.toString();
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    // ================= التشابه =================

    public static class SimilarPair {
        public Task a;
        public Task b;

        /** 0..1 */
        public double score;
    }

    /**
     * درجة تشابه عنوانين 0..1: الأعلى من تشابه كلمات (Jaccard على العنوان المطبّع) ونسبة مسافة
     * تحرير (Levenshtein). التطابق بعد التطبيع = 1. فارغ/فارغ = 0 (لا معنى لتشابه الفراغ).
     */
    public static double similarity(String titleA, String titleB) {
        String a = normalizeTitle(titleA);
        String b = normalizeTitle(titleB);
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 1;
        double jaccard = tokenJaccard(a, b);
        double edit = 1.0 - levenshtein(a, b) / (double) Math.max(a.length(), b.length());
        return Math.max(jaccard, edit);
    }

    public static boolean isSimilar(String titleA, String titleB, double threshold) {
        return similarity(titleA, titleB) >= clampThreshold(threshold);
    }

    /**
     * أزواج مهام حية متشابهة العناوين عند العتبة فأعلى، الأعلى تشابهاً أولاً. يشمل المطابقة تماماً
     * (score=1). كلفة O(n²) على العناوين — مناسبة لقوائم مهام شخصية، لا لآلاف العناصر دون تقسيم.
     */
    public static List<SimilarPair> findSimilar(List<Task> tasks, double threshold) {
        double limit = clampThreshold(threshold);
        List<Task> live = new ArrayList<>();
        if (tasks != null) {
            for (Task task : tasks) {
                if (task != null && !task.deleted && !normalizeTitle(task.title).isEmpty()) {
                    live.add(task);
                }
            }
        }
        List<SimilarPair> out = new ArrayList<>();
        for (int i = 0; i < live.size(); i++) {
            for (int j = i + 1; j < live.size(); j++) {
                double score = similarity(live.get(i).title, live.get(j).title);
                if (score >= limit) {
                    SimilarPair pair = new SimilarPair();
                    pair.a = live.get(i);
                    pair.b = live.get(j);
                    pair.score = score;
                    out.add(pair);
                }
            }
        }
        Collections.sort(
                out,
                new Comparator<SimilarPair>() {
                    @Override
                    public int compare(SimilarPair x, SimilarPair y) {
                        if (x.score != y.score) return x.score > y.score ? -1 : 1;
                        return safeTitle(x.a).compareTo(safeTitle(y.a));
                    }
                });
        return out;
    }

    public static List<SimilarPair> findSimilar(List<Task> tasks) {
        return findSimilar(tasks, DEFAULT_SIMILARITY_THRESHOLD);
    }

    // ================= أدوات =================

    private static double clampThreshold(double threshold) {
        if (Double.isNaN(threshold)) return DEFAULT_SIMILARITY_THRESHOLD;
        return Math.max(0, Math.min(1, threshold));
    }

    private static double tokenJaccard(String a, String b) {
        Set<String> tokensA = new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> tokensB = new HashSet<>(Arrays.asList(b.split(" ")));
        Set<String> intersection = new HashSet<>(tokensA);
        intersection.retainAll(tokensB);
        Set<String> union = new HashSet<>(tokensA);
        union.addAll(tokensB);
        return union.isEmpty() ? 0 : intersection.size() / (double) union.size();
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[b.length()];
    }

    private static String safeTitle(Task task) {
        return task.title == null ? "" : task.title.trim();
    }

    /** تنسيق درجة التشابه كنسبة مئوية للعرض (اختياري للواجهة). */
    public static String similarityLabelAr(double score) {
        int percent = (int) Math.round(Math.max(0, Math.min(1, score)) * 100);
        return String.format(Locale.US, "%d%%", percent);
    }
}
