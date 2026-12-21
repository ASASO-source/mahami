package io.github.asaso.mahami;

/**
 * منطق القائمة الجانبية (Drawer) الخالص لشاشة «مهامي» (0.6.27) بلا أي اعتماد على Android، قابل
 * للاختبار على JVM: عناصر الدرج ووجهاتها القائمة وعدّاداتها، نقل أزرار الترويسة الخمسة وسطر الحالة
 * إليه دون فقدان وظيفة، وهندسة سحب الحافة وتمييزه عن سحب الأقسام الأربع وسحب بطاقة المهمة. الربط
 * باللمس والحركة والعرض في MainActivity؛ فتح تبويب بعينه في «تنظيم» عبر extras يقرأها
 * OrganizeActivity من الثوابت هنا حتى لا يختلف المرسل والمستقبل أبداً.
 *
 * <p>الوجهات كلها قائمة أصلاً، لا ميزة مخترعة: - اليوم: فلتر «اليوم» القائم في الشاشة نفسها. -
 * صندوق الوارد: لا وجهة حرفية بهذا الاسم في التطبيق؛ أقرب عرض صادق من البيانات القائمة هو المهام
 * المفتوحة بلا مشروع وبلا موعد استحقاق (لم تُنظَّم بعد)، يُعرض في القائمة نفسها بفلتر مشتق
 * (isInboxTask) لا بنموذج أو حقل جديد. - المشاريع/المجلدات: «تنظيم» تبويب كانبان بوضع «حسب المشروع»
 * (المجلدات هي المشاريع في نموذج البيانات). - التقويم: CalendarActivity كما كان زر الترويسة. -
 * الفلاتر: «تنظيم» تبويب «فلاتر ذكية». - سلة المهملات: «تنظيم» تبويب «المهملات». - المزامنة: حالة
 * المزامنة القائمة + مزامنة يدوية (SyncManager.syncManualAsync) وفتح SyncActivity كما كان زر 🔗. -
 * الإعدادات والتبديل الليلي/النهاري كما كانا في الترويسة حرفياً. زر «تنظيم» 🗂 القديم وجهته
 * OrganizeActivity نفسها، وتفتحها عناصر المشاريع/الفلاتر/المهملات على تبويباتها
 * (كانبان/قوالب/آيزنهاور تبقى في تبويبات الشاشة نفسها).
 */
public final class DrawerLogic {

    private DrawerLogic() {}

    // ---------- عناصر الدرج بترتيب العرض ----------
    public static final String ITEM_TODAY = "today";
    public static final String ITEM_INBOX = "inbox";
    public static final String ITEM_PROJECTS = "projects";
    public static final String ITEM_CALENDAR = "calendar";
    public static final String ITEM_FILTERS = "filters";
    public static final String ITEM_TRASH = "trash";
    public static final String ITEM_SYNC = "sync";
    public static final String ITEM_SETTINGS = "settings";
    public static final String ITEM_THEME = "theme";

    /** منتقي اللغة المشترك (0.6.29): آخر القسم السفلي. */
    public static final String ITEM_LANGUAGE = "language";

    /** العناصر بترتيب ظهورها في الدرج من الأعلى. */
    public static final String[] ITEMS = {
        ITEM_TODAY, ITEM_INBOX, ITEM_PROJECTS, ITEM_CALENDAR,
        ITEM_FILTERS, ITEM_TRASH, ITEM_SYNC, ITEM_SETTINGS,
        ITEM_THEME, ITEM_LANGUAGE
    };

    /**
     * مفاتيح تسميات العناصر العربية (تُترجم بـ t() عند العرض) بنفس ترتيب ITEMS. تسمية الثيم
     * ديناميكية (ليلي/نهاري) فمفتاحها هنا هو مفتاح الوضع النهاري الافتراضي، والواجهة تختار بين
     * المفتاحين القائمين.
     */
    public static final String[] LABEL_KEYS = {
        "اليوم",
        "صندوق الوارد",
        "المشاريع",
        "التقويم",
        "فلاتر ذكية",
        "سلة المهملات",
        "مزامنة المهام",
        "الإعدادات",
        "التبديل إلى الوضع النهاري",
        "اللغة"
    };

    /** رموز العناصر بنفس ترتيب ITEMS (الثيم يتبدل مع الوضع). */
    public static final String[] GLYPHS = {
        "📌", "📥", "🗂", "📅", "🎚️", "🗑", "🔗", "⚙️", "☀️", "🌐"
    };

    /**
     * وجهة كل عنصر بوصف ثابت قابل للاختبار: شاشة قائمة وتبويب/فلتر داخلها، لا وجهة مخترعة. بنفس
     * ترتيب ITEMS.
     */
    public static final String[] DESTINATIONS = {
        "main:filter_today",
        "main:inbox_unorganized",
        "organize:kanban_by_project",
        "calendar",
        "organize:filters",
        "organize:trash",
        "sync:status_manual_and_screen",
        "settings",
        "theme_toggle",
        "language_picker"
    };

    /** موضع عنصر في الدرج، أو -1 لغير المعروف. */
    public static int indexOf(String item) {
        if (item == null) return -1;
        for (int i = 0; i < ITEMS.length; i++) {
            if (ITEMS[i].equals(item)) return i;
        }
        return -1;
    }

    public static boolean isItem(String item) {
        return indexOf(item) >= 0;
    }

    /** مفتاح تسمية عنصر، أو null لغير المعروف. */
    public static String labelKey(String item) {
        int i = indexOf(item);
        return i >= 0 ? LABEL_KEYS[i] : null;
    }

    /** وجهة عنصر القائمة، أو null لغير المعروف. */
    public static String destination(String item) {
        int i = indexOf(item);
        return i >= 0 ? DESTINATIONS[i] : null;
    }

    // ---------- نقل الترويسة دون فقدان وظيفة ----------
    // أزرار الترويسة الخمسة المربعة وسطر الحالة الطويل
    // أُزيلت من أعلى «مهامي» في 0.6.27؛ كل وظيفة منها
    // متاحة في الدرج (أو صفحتها) كما في هذا الجرد، ويفشل
    // الاختبار إن غاب أي صف أو أشار لعنصر درج غير موجود.

    /** معرّفات ما أُزيل من الترويسة بترتيبها القديم. */
    public static final String[] HEADER_REMOVED = {
        "organize_button", "calendar_button", "sync_button",
        "settings_button", "theme_button", "status_line",
        "beta_badge"
    };

    /**
     * عنصر الدرج الذي انتقلت إليه كل وظيفة مزالة (بنفس ترتيب HEADER_REMOVED): تنظيم تفتحه عناصر
     * المشاريع/ الفلاتر/المهملات على تبويباته، وسطر الحالة صار عدّادات الدرج وحالة مزامنته، والشارة
     * في ترويسة الدرج نفسها (لا عنصر قابل للضغط: "drawer_header").
     */
    public static final String[] HEADER_MOVED_TO = {
        ITEM_PROJECTS,
        ITEM_CALENDAR,
        ITEM_SYNC,
        ITEM_SETTINGS,
        ITEM_THEME,
        ITEM_SYNC,
        "drawer_header"
    };

    /** أين ذهبت وظيفة ترويسة مزالة، أو null لغير المعروفة. */
    public static String movedTo(String headerControl) {
        if (headerControl == null) return null;
        for (int i = 0; i < HEADER_REMOVED.length; i++) {
            if (HEADER_REMOVED[i].equals(headerControl)) {
                return HEADER_MOVED_TO[i];
            }
        }
        return null;
    }

    // ---------- تبويبات «تنظيم» وextras الفتح ----------
    // نفس قيم تبويبات OrganizeActivity القائمة؛ الشاشة
    // تعرّف ثوابتها من هنا حتى لا ينحرف الطرفان.
    public static final int ORGANIZE_TAB_KANBAN = 0;
    public static final int ORGANIZE_TAB_TRASH = 1;
    public static final int ORGANIZE_TAB_TEMPLATES = 2;
    public static final int ORGANIZE_TAB_FILTERS = 3;
    public static final int ORGANIZE_TAB_EISENHOWER = 4;
    public static final int ORGANIZE_TAB_COUNT = 5;

    /** extra تبويب «تنظيم» المطلوب فتحه من الدرج. */
    public static final String EXTRA_ORGANIZE_TAB = "organize_tab";

    /** extra وضع كانبان «حسب المشروع» لعنصر المشاريع. */
    public static final String EXTRA_ORGANIZE_BY_PROJECT = "organize_by_project";

    /** تبويب «تنظيم» لعنصر درج، أو -1 إن لم تكن وجهته «تنظيم» أصلاً. */
    public static int organizeTabFor(String item) {
        if (ITEM_PROJECTS.equals(item)) {
            return ORGANIZE_TAB_KANBAN;
        }
        if (ITEM_FILTERS.equals(item)) {
            return ORGANIZE_TAB_FILTERS;
        }
        if (ITEM_TRASH.equals(item)) {
            return ORGANIZE_TAB_TRASH;
        }
        return -1;
    }

    /** حصر تبويب وارد من extra داخل حدود التبويبات القائمة. */
    public static int clampOrganizeTab(int tab, int fallback) {
        if (tab < 0 || tab >= ORGANIZE_TAB_COUNT) {
            return Math.max(0, Math.min(ORGANIZE_TAB_COUNT - 1, fallback));
        }
        return tab;
    }

    // ---------- صندوق الوارد والعدّادات ----------

    /**
     * مهمة صندوق وارد: مفتوحة غير محذوفة بلا مشروع وبلا موعد استحقاق (لم تُنظَّم بعد). مشتقة من
     * حقول قائمة فقط؛ استعلام TaskDb.drawerCounts يطابقها حرفياً وفلتر القائمة في MainActivity
     * يستخدمها نفسها فلا يختلف العدّاد عن المعروض.
     */
    public static boolean isInboxTask(
            boolean done, boolean deleted, String project, String dueDate) {
        return !done
                && !deleted
                && (project == null || project.trim().isEmpty())
                && (dueDate == null || dueDate.trim().isEmpty());
    }

    /** عدّادات الدرج من استعلام واحد (TaskDb.drawerCounts). */
    public static final class Counts {
        /**
         * مهام «اليوم» بالتعريف الموحّد (TodayLogic: متأخرة/مستحقة اليوم/تنبيهها اليوم) كفلتر
         * «اليوم» نفسه حرفياً.
         */
        public int today;

        /** مفتوحة بلا مشروع وبلا موعد (isInboxTask). */
        public int inbox;

        /** مفتوحة داخل مشروع ما. */
        public int projects;

        /** مفتوحة لها موعد استحقاق (تظهر في التقويم). */
        public int calendar;

        /** محذوفة ناعماً في سلة المهملات. */
        public int trash;

        /** فلاتر ذكية: مدمجة + محفوظة المستخدم. */
        public int filters;
    }

    /**
     * عدّاد عنصر درج، أو -1 إن لم يناسبه عدّاد مهام (مزامنة/إعدادات/ثيم/لغة: حالتها نص لا عدد
     * مهام). العدّادات السالبة الواردة تُحصر لصفر.
     */
    public static int countFor(String item, Counts counts) {
        if (counts == null) return -1;
        int value;
        if (ITEM_TODAY.equals(item)) value = counts.today;
        else if (ITEM_INBOX.equals(item)) value = counts.inbox;
        else if (ITEM_PROJECTS.equals(item)) {
            value = counts.projects;
        } else if (ITEM_CALENDAR.equals(item)) {
            value = counts.calendar;
        } else if (ITEM_FILTERS.equals(item)) {
            value = counts.filters;
        } else if (ITEM_TRASH.equals(item)) value = counts.trash;
        else return -1;
        return Math.max(0, value);
    }

    /**
     * هل عنصر الدرج هو العرض الحالي في القائمة؟ (اليوم/ الوارد فقط؛ بقية العناصر وجهات خارجية لا
     * حالة عرض). filterToday تعني فلتر «اليوم» مفعّلاً وinboxMode عرض الوارد المشتق؛ الوارد يسبق إن
     * اجتمعا خطأً.
     */
    public static boolean isSelected(String item, boolean filterToday, boolean inboxMode) {
        if (ITEM_INBOX.equals(item)) return inboxMode;
        if (ITEM_TODAY.equals(item)) {
            return filterToday && !inboxMode;
        }
        return false;
    }

    // ---------- هندسة اللوحة وسحب الحافة ----------
    // الحافة ضيقة عمداً (20dp): سحب بطاقة مهمة يبدأ عادة
    // من جسم البطاقة لا من شريط الحافة، وسحب الأقسام
    // الأربع يحتاج 18dp أفقية غالبة (SwipeNavLogic) بينما
    // الدرج يلتقط حركته عند 12dp من الحافة فقط فيسبقه
    // هناك وحده، واتجاه فتحه من «مهامي» هو اتجاه «لا قسم
    // سابق» أصلاً (أول قسم) فلا يسرق تنقّلاً حقيقياً.
    // حدّ صريح: إيماءة رجوع النظام من الحافة قد تسبق
    // الدرج على بعض الأجهزة؛ زر القائمة أعلى الشاشة هو
    // الطريق المضمون دائماً.

    /** عرض شريط حافة بدء سحب الدرج (dp) من جهة البداية. */
    public static final float EDGE_WIDTH_DP = 20f;

    /** حركة أفقية دنيا لالتقاط سحب الدرج (dp). */
    public static final float ENGAGE_DISTANCE_DP = 12f;

    /** غلبة أفقية لازمة للالتقاط: |dx| >= النسبة × |dy|. */
    public static final float ENGAGE_RATIO = 1.6f;

    /** حركة عمودية غالبة تُلغي تتبع الدرج لهذه اللمسة. */
    public static final float VERTICAL_CANCEL_DP = 18f;

    /** كسر فتح يكفي وحده للاستقرار مفتوحاً عند الإفلات. */
    public static final float OPEN_FRACTION = 0.5f;

    /** كسر أدنى مع قذف سريع بنفس الاتجاه يكفي للاستقرار. */
    public static final float FLING_MIN_FRACTION = 0.15f;

    /** سرعة قذف كافية مع الكسر الأدنى (dp/ثانية). */
    public static final float FLING_MIN_VELOCITY_DPS = 450f;

    /** أقصى تعتيم للخلفية خلف الدرج المفتوح كاملاً. */
    public static final float SCRIM_MAX_ALPHA = 0.45f;

    /** مدة حركة فتح/إغلاق الدرج (ms) قبل تقليل الحركة. */
    public static final long ANIMATION_MS = 240L;

    /**
     * عرض لوحة الدرج (dp): 84٪ من الشاشة بسقف 320dp وحد أدنى 240dp، مع إبقاء 56dp على الأقل من
     * الخلفية ظاهرة للضغط خارجها حتى على أضيق الشاشات.
     */
    public static int panelWidthDp(int screenWidthDp) {
        int width = Math.round(screenWidthDp * 0.84f);
        width = Math.max(240, Math.min(320, width));
        int maxWithScrim = screenWidthDp - 56;
        if (maxWithScrim > 0) {
            width = Math.min(width, maxWithScrim);
        }
        return Math.max(1, width);
    }

    /**
     * هل بدأت اللمسة داخل شريط حافة الدرج؟ الحافة هي جهة البداية: يميناً في RTL ويساراً في LTR. xDp
     * وwidthDp بإحداثيات الشاشة الفيزيائية من اليسار.
     */
    public static boolean startsAtEdge(float xDp, float widthDp, boolean rtl) {
        if (widthDp <= 0 || xDp < 0 || xDp > widthDp) {
            return false;
        }
        return rtl ? xDp >= widthDp - EDGE_WIDTH_DP : xDp <= EDGE_WIDTH_DP;
    }

    /** إشارة dx الفيزيائية التي تفتح الدرج (+1 يميناً/ -1 يساراً): من حافة البداية نحو الداخل. */
    public static int openSign(boolean rtl) {
        return rtl ? -1 : 1;
    }

    /**
     * هل بدأت حركة سحب درج مقصودة باتجاه الفتح؟ (للدرج المغلق من الحافة) مسافة دنيا أصغر من عتبة
     * سحب الأقسام (18dp) فيسبقه عند الحافة وحدها، وغلبة أفقية واضحة فلا تُسرق نقرة ولا تمرير عمودي.
     */
    public static boolean shouldEngageOpen(float dxDp, float dyDp, boolean rtl) {
        return shouldEngage(dxDp, dyDp, openSign(rtl));
    }

    /**
     * هل بدأت حركة سحب إغلاق مقصودة؟ (للدرج المفتوح من اللوحة أو خلفيتها) عكس اتجاه الفتح تماماً.
     */
    public static boolean shouldEngageClose(float dxDp, float dyDp, boolean rtl) {
        return shouldEngage(dxDp, dyDp, -openSign(rtl));
    }

    private static boolean shouldEngage(float dxDp, float dyDp, int sign) {
        float ax = Math.abs(dxDp);
        return Math.signum(dxDp) == sign
                && ax >= ENGAGE_DISTANCE_DP
                && ax >= ENGAGE_RATIO * Math.abs(dyDp);
    }

    /** هل غلبت الحركة العمودية بحيث يُلغى تتبع الدرج لهذه اللمسة نهائياً (تمرير قائمة)؟ */
    public static boolean verticalDominant(float dxDp, float dyDp) {
        float ay = Math.abs(dyDp);
        return ay >= VERTICAL_CANCEL_DP && ay >= Math.abs(dxDp);
    }

    /** حصر كسر فتح الدرج داخل 0..1 (NaN يعني مغلقاً). */
    public static float clampFraction(float fraction) {
        if (Float.isNaN(fraction) || fraction < 0f) return 0f;
        return Math.min(1f, fraction);
    }

    /**
     * كسر الفتح أثناء سحب: يبدأ من كسر اللمسة الأولى ويتبع الإصبع نسبة لعرض اللوحة، محصوراً 0..1
     * فلا تتجاوز اللوحة موضعها المفتوح ولا تخترق الحافة.
     */
    public static float fractionForDrag(
            float startFraction, float dxDp, float panelWidthDp, boolean rtl) {
        if (panelWidthDp <= 0) return clampFraction(startFraction);
        float moved = openSign(rtl) * dxDp / panelWidthDp;
        return clampFraction(startFraction + moved);
    }

    /**
     * قرار الإفلات: هل يستقر الدرج مفتوحاً؟ كسر نصف فأكثر يكفي وحده، أو كسر صغير مع قذف سريع نحو
     * الفتح؛ قذف سريع نحو الإغلاق يغلق مهما كان الكسر (سحب ثم ردّ). velocityTowardOpenDps موجبة نحو
     * الفتح وسالبة نحو الإغلاق (تحويلها من السرعة الفيزيائية على الواجهة).
     */
    public static boolean settleOpen(float fraction, float velocityTowardOpenDps) {
        float f = clampFraction(fraction);
        if (velocityTowardOpenDps <= -FLING_MIN_VELOCITY_DPS) {
            return false;
        }
        if (f >= OPEN_FRACTION) return true;
        return f >= FLING_MIN_FRACTION && velocityTowardOpenDps >= FLING_MIN_VELOCITY_DPS;
    }

    /**
     * إزاحة اللوحة الفيزيائية (dp) لكسر فتح: مغلقة تماماً خارج حافة البداية (يميناً في RTL ويساراً
     * في LTR) ومفتوحة عند صفر.
     */
    public static float translationDp(float fraction, float panelWidthDp, boolean rtl) {
        float hidden = (1f - clampFraction(fraction)) * Math.max(0f, panelWidthDp);
        return rtl ? hidden : -hidden;
    }

    /** شفافية تعتيم الخلفية لكسر فتح (0..SCRIM_MAX_ALPHA). */
    public static float scrimAlpha(float fraction) {
        return SCRIM_MAX_ALPHA * clampFraction(fraction);
    }

    /**
     * هل نقطة اللمس فوق لوحة الدرج المفتوحة فيزيائياً؟ (لتمييز ضغط الخلفية المُغلق عن تفاعل اللوحة)
     */
    public static boolean isOverPanel(float xDp, float widthDp, float panelWidthDp, boolean rtl) {
        if (widthDp <= 0 || panelWidthDp <= 0) return false;
        return rtl ? xDp >= widthDp - panelWidthDp : xDp <= panelWidthDp;
    }

    // ---------- درج موحّد للصفحات الأربع (0.6.28) ----------
    // ITEMS أعلاه يبقى الجرد الكنسي ووجهاته كما في 0.6.27
    // حتى لا تنكسر اختبارات/روابط قائمة؛ العرض الموحّد
    // الجديد (DrawerUi) يقسمه فقط: وجهات مهام رئيسية في
    // الأعلى، وقسم سفلي ثابت الترتيب إعدادات/مزامنة/
    // نهاري-ليلي/لغة (0.6.29) تفصل بينه وبين الرئيسي وبين عناصره
    // فواصل. الهوية والعدّادات والوجهات نفسها في
    // «مهامي/التركيز/المساعد/الإحصائيات» حرفياً.

    /** أقسام الصفحات الأربع كما في SwipeNavLogic.SECTIONS. */
    public static final String SECTION_TASKS = "tasks";

    public static final String SECTION_FOCUS = "focus";
    public static final String SECTION_ASSISTANT = "assistant";
    public static final String SECTION_STATS = "stats";

    /** وجهات الدرج الرئيسية بترتيب العرض العلوي. */
    public static final String[] PRIMARY_ITEMS = {
        ITEM_TODAY, ITEM_INBOX, ITEM_PROJECTS, ITEM_CALENDAR, ITEM_FILTERS, ITEM_TRASH
    };

    /**
     * القسم السفلي الثابت بترتيب العرض (0.6.29): إعدادات/مزامنة/ثيم/لغة، خارج تمرير العناصر
     * الرئيسية فلا يفيض أسفل اللوحة أبداً.
     */
    public static final String[] FOOTER_ITEMS = {
        ITEM_SETTINGS, ITEM_SYNC, ITEM_THEME, ITEM_LANGUAGE
    };

    /**
     * extra عنصر درج يُفتح في «مهامي» عند اختياره من صفحة أخرى (اليوم/صندوق الوارد): قيمة
     * ITEM_TODAY أو ITEM_INBOX، يقرأها MainActivity في onCreate/ onNewIntent بعد فحص القفل ثم
     * يزيلها فلا تتكرر.
     */
    public static final String EXTRA_DRAWER_ITEM = "drawer_item";

    /** هل القسم إحدى الصفحات الأربع الرئيسية؟ */
    public static boolean isMainSection(String section) {
        return SECTION_TASKS.equals(section)
                || SECTION_FOCUS.equals(section)
                || SECTION_ASSISTANT.equals(section)
                || SECTION_STATS.equals(section);
    }

    /** هل العنصر من القسم السفلي (إعدادات/مزامنة/ثيم/لغة)؟ */
    public static boolean isFooterItem(String item) {
        for (String footer : FOOTER_ITEMS) {
            if (footer.equals(item)) return true;
        }
        return false;
    }

    /** هل العنصر من وجهات المهام الرئيسية العلوية؟ */
    public static boolean isPrimaryItem(String item) {
        for (String primary : PRIMARY_ITEMS) {
            if (primary.equals(item)) return true;
        }
        return false;
    }

    /**
     * هل يسبق العنصرَ فاصلٌ في العرض الموحّد؟ فاصل قبل القسم السفلي كله وبين كل عنصرين سفليين، ولا
     * فواصل بين الوجهات الرئيسية فتبقى مجموعة واحدة هادئة.
     */
    public static boolean dividerBefore(String item) {
        return isFooterItem(item);
    }

    /**
     * نص شارة عدّاد ناعمة: العدد نفسه حتى 99 ثم «99+» فلا تتمدد الشارة ولا تزاحم التسمية؛
     * السالب/الصفر «0» (تُعرض خافتة في الواجهة لا مخفية، فيبقى موضع الشارات ثابتاً بين الصفحات
     * والحالات).
     */
    public static String badgeText(int count) {
        if (count <= 0) return "0";
        return count > 99 ? "99+" : String.valueOf(count);
    }

    /** هل شارة العنصر خافتة (عدّاد صفر)؟ */
    public static boolean badgeMuted(int count) {
        return count <= 0;
    }

    // ---------- قياس ارتفاعات اللوحة (0.6.29) ----------
    // البنية: ترويسة + تمرير رئيسي بوزن 1 (الستة فقط) +
    // عمود سفلي ثابت خارج التمرير الرئيسي. كان القسم
    // السفلي داخل التمرير نفسه مع فاصل مرن معطّل
    // فيفيض أسفل اللوحة. الآن السفلي
    // ظاهر دائماً بسقف نحو 45٪ من ارتفاع اللوحة؛ إن
    // ضاق الارتفاع (أفقي/خط كبير) تمرّر داخلياً وحده
    // بدل خنق الرئيسي، ويبقى للرئيسي منفذ موجب دائماً.

    /** سقف ارتفاع القسم السفلي من ارتفاع اللوحة. */
    public static final float FOOTER_MAX_FRACTION = 0.45f;

    /** أدنى منفذ رئيسي محفوظ (dp) متى اتسع المتاح. */
    public static final int PRIMARY_MIN_VIEWPORT_DP = 52;

    /**
     * سقف ارتفاع منفذ القسم السفلي (dp): الأصغر من 45٪ اللوحة وما يتبقى بعد الترويسة وحجز منفذ
     * رئيسي أدنى (52dp أو ثلث المتاح أيهما أصغر، فلا يصير السفلي صفراً في لوحة شديدة القصر).
     */
    public static int footerCapDp(int panelHeightDp, int headerHeightDp) {
        int panel = Math.max(0, panelHeightDp);
        int available = Math.max(0, panel - Math.max(0, headerHeightDp));
        int reserve = Math.min(PRIMARY_MIN_VIEWPORT_DP, available / 3);
        int fractionCap = Math.round(panel * FOOTER_MAX_FRACTION);
        return Math.max(0, Math.min(fractionCap, available - reserve));
    }

    /** ارتفاع منفذ القسم السفلي الفعلي (dp): محتواه كاملاً إن اتسع، وإلا السقف فيُمرَّر داخلياً. */
    public static int footerViewportDp(int panelHeightDp, int headerHeightDp, int footerContentDp) {
        return Math.min(Math.max(0, footerContentDp), footerCapDp(panelHeightDp, headerHeightDp));
    }

    /** هل يحتاج القسم السفلي تمريراً داخلياً؟ */
    public static boolean footerNeedsScroll(
            int panelHeightDp, int headerHeightDp, int footerContentDp) {
        return footerContentDp > footerViewportDp(panelHeightDp, headerHeightDp, footerContentDp);
    }

    /**
     * ارتفاع منفذ التمرير الرئيسي (dp) بعد الترويسة والسفلي: موجب متى بقي متاح بعد الترويسة، فالستة
     * الرئيسية تُمرَّر ولا تُخنق لصفر.
     */
    public static int primaryViewportDp(
            int panelHeightDp, int headerHeightDp, int footerContentDp) {
        int available = Math.max(0, panelHeightDp - Math.max(0, headerHeightDp));
        return Math.max(
                0, available - footerViewportDp(panelHeightDp, headerHeightDp, footerContentDp));
    }

    /**
     * تسمية عنصر اللغة الديناميكية: «اللغة: الاسم • رمز» بكلمات مترجمة يمررها العرض (اسم أصلي/حسب
     * الهاتف/حزمة مضافة)؛ فارغ الاسم أو الرمز يُحذف فلا فواصل يتيمة.
     */
    public static String languageLabel(String languageWord, String name, String code) {
        StringBuilder sb = new StringBuilder();
        if (languageWord != null && !languageWord.trim().isEmpty()) {
            sb.append(languageWord.trim()).append(": ");
        }
        if (name != null && !name.trim().isEmpty()) {
            sb.append(name.trim());
        }
        if (code != null && !code.trim().isEmpty()) {
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') {
                sb.append(" • ");
            }
            sb.append(code.trim());
        }
        return sb.toString().trim();
    }

    /**
     * عنصر درج صالح وارد من extra لفتحه في «مهامي»، أو null: اليوم/الوارد فقط لهما عرض داخل القائمة
     * نفسها؛ بقية العناصر وجهات تُفتح مباشرة من أي صفحة فلا تُمرَّر عبر MainActivity أبداً.
     */
    public static String mainLaunchItem(String extraValue) {
        return ITEM_TODAY.equals(extraValue) || ITEM_INBOX.equals(extraValue) ? extraValue : null;
    }

    // تحكيم سحب الحافة مع سحب الأقسام: اتجاه فتح الدرج
    // من حافة البداية هو دائماً اتجاه «القسم السابق»
    // (RTL: سحب يساراً من اليمين؛ LTR: سحب يميناً من
    // اليسار). في «مهامي» لا قسم سابق فلا تعارض؛ في
    // الصفحات الثلاث الأخرى يملك الدرج شريط الحافة
    // الضيق وحده (20dp) ويلتقط عند 12dp قبل عتبة
    // الأقسام (18dp)، وسحب الأقسام يبقى كاملاً من أي
    // بدء خارج الشريط وفي الاتجاهين. إن تجاوزت الحركة
    // عتبة الأقسام دون التقاط درج (قطرية ثم أفقية) تُترك
    // اللمسة للأقسام/البطاقة نهائياً فلا سرقة متأخرة.

    /**
     * هل يجوز بدء تتبع سحب حافة درج مغلق لهذه اللمسة؟ صفحة رئيسية + بدء داخل شريط الحافة + مضيف غير
     * محظور (قفل تطبيق/قفل صارم/بثّ يمنع الفتح).
     */
    public static boolean canCaptureEdge(
            String section, float xDp, float widthDp, boolean rtl, boolean hostBlocked) {
        return !hostBlocked && isMainSection(section) && startsAtEdge(xDp, widthDp, rtl);
    }

    /**
     * هل اتجاه فتح الدرج هو اتجاه قسم سابق موجود فعلاً في هذه الصفحة؟ (كل الصفحات عدا «مهامي»
     * أولها.)
     */
    public static boolean edgeDirectionIsPrevious(String section) {
        return isMainSection(section) && !SECTION_TASKS.equals(section);
    }

    /**
     * هل تُهجر متابعة حافة الدرج لهذه اللمسة نهائياً؟ عمودية غالبة (تمرير)، أو أفقية بلغت عتبة سحب
     * الأقسام دون أن يلتقطها الدرج، أو أفقية عكسية واضحة (قسم تالٍ/سحب بطاقة)؛ بعدها لا يتدخل الدرج
     * في اللمسة نفسها مهما تغيّر اتجاهها.
     */
    public static boolean shouldAbandonEdgeTracking(float dxDp, float dyDp, boolean rtl) {
        if (verticalDominant(dxDp, dyDp)) return true;
        float ax = Math.abs(dxDp);
        if (ax < ENGAGE_DISTANCE_DP) return false;
        boolean towardOpen = Math.signum(dxDp) == openSign(rtl);
        if (!towardOpen) return ax >= ENGAGE_DISTANCE_DP;
        return ax >= SwipeNavLogic.ENGAGE_DISTANCE_DP && !shouldEngageOpen(dxDp, dyDp, rtl);
    }

    /**
     * هل يجب منع سحب الأقسام الآن بسبب الدرج؟ مفتوح أو يُسحب أو في منتصف حركته: الحركة للدرج وحده،
     * والمحتوى خلفه لا يتنقّل ولا يهتز.
     */
    public static boolean blocksSectionSwipe(boolean open, float fraction, boolean engaged) {
        return open || engaged || fraction > 0f;
    }
}
