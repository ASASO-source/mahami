package io.github.asaso.mahami;

/**
 * منطق بحث مهام العلوي الخالص (0.6.29) بلا أي اعتماد على Android، قابل للاختبار على JVM: حالة واحدة
 * (مطوي/مفتوح + نص) وانتقالات فتح/مسح/إغلاق لبحث «مهامي» وحده داخل صف ترويستها. أُلغي بحث التركيز/
 * المساعد/الإحصائيات وتوجيه نصه إلى «مهامي» كلياً؛ الدرج وحده مشترك بين الصفحات الأربع. الربط
 * بالحقل ولوحة المفاتيح والميكروفون في TopSearchUi، ومعنى النص فلترة فورية عند مضيف «مهامي».
 *
 * <p>قواعد ثابتة: - الإغلاق الافتراضي يمسح النص صراحة فلا يبقى فلتر خفي يخفي مهام دون سبب ظاهر،
 * والعنوان يعود. - المسح يفرّغ النص ويبقي البحث مفتوحاً مركّزاً. - الميكروفون داخل البحث المفتوح
 * فقط، ونتيجته تُدرج في الحقل للمراجعة/التعديل: لا إرسال تلقائي أبداً (عقد الإدخال الصوتي القائم).
 * - استعادة نص محفوظ تفتح البحث ظاهراً فلا نص عامل مخفي، دون فرض لوحة مفاتيح على المستخدم.
 */
public final class TopSearchLogic {

    private TopSearchLogic() {}

    /** تطبيع نص وارد: null يصبح فارغاً، والباقي كما هو. */
    public static String normalize(String query) {
        return query == null ? "" : query;
    }

    /**
     * فعل زر الرجوع في «مهامي» مع درج وبحث: الدرج المفتوح يُغلق أولاً، ثم البحث المفتوح يُغلق
     * (ويمسح ويعيد العنوان)، وإلا الرجوع العادي للشاشة. قيم: "drawer"/ "search"/null.
     */
    public static String backAction(boolean drawerOpen, boolean searchExpanded) {
        if (drawerOpen) return "drawer";
        if (searchExpanded) return "search";
        return null;
    }

    /**
     * حالة بحث علوي واحدة. كل انتقال يعيد هل تغيّرت الحالة فعلاً حتى لا تُعاد إعادة بناء/إشعارات
     * بلا تغيير (ثبات تمرير وواجهة).
     */
    public static final class State {
        private boolean expanded;
        private String query = "";

        /** حالة من نص مستعاد: نص غير فارغ يعني مفتوحاً. */
        public State(String restoredQuery) {
            restore(restoredQuery, false);
        }

        public State() {
            this("");
        }

        public boolean isExpanded() {
            return expanded;
        }

        public String query() {
            return query;
        }

        /** زر مسح ظاهر فقط ونص موجود والصف مفتوح. */
        public boolean clearVisible() {
            return expanded && !query.isEmpty();
        }

        /** الميكروفون داخل الصف المفتوح فقط. */
        public boolean micVisible() {
            return expanded;
        }

        /** زر إغلاق الصف ظاهر ما دام مفتوحاً. */
        public boolean closeVisible() {
            return expanded;
        }

        /** فتح الصف (النص الحالي يبقى كما هو). */
        public boolean open() {
            if (expanded) return false;
            expanded = true;
            return true;
        }

        /**
         * إغلاق الصف؛ clearQuery الافتراضي في الواجهة true فلا فلتر خفي. الإبقاء على النص خيار صريح
         * للمضيف وحده (لا تستخدمه الواجهة افتراضاً).
         */
        public boolean close(boolean clearQuery) {
            boolean changed = expanded || (clearQuery && !query.isEmpty());
            expanded = false;
            if (clearQuery) query = "";
            return changed;
        }

        /** طيّ/فتح بزر الترويسة: الطيّ يمسح دائماً. */
        public boolean toggle() {
            return expanded ? close(true) : open();
        }

        /** مسح النص مع بقاء الصف مفتوحاً مركّزاً. */
        public boolean clear() {
            if (query.isEmpty()) return false;
            query = "";
            return true;
        }

        /**
         * نص جديد من الحقل/الميكروفون/وارد: يحدّث الحالة دون تغيير الفتح/الطيّ (الكتابة لا تطوي
         * الصف، والمسح اليدوي لا يغلقه).
         */
        public boolean setQuery(String newQuery) {
            String normalized = normalize(newQuery);
            if (normalized.equals(query)) return false;
            query = normalized;
            return true;
        }

        /**
         * استعادة محفوظة: نص غير فارغ يفتح ظاهراً حتى لو حُفظ مطوياً خطأً، فلا بحث عامل مخفي أبداً.
         */
        public void restore(String restoredQuery, boolean restoredExpanded) {
            query = normalize(restoredQuery);
            expanded = restoredExpanded || !query.isEmpty();
        }
    }
}
