package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * شاشة «تنظيم» (6.0): كانبان، سلة مهملات، قوالب مهام، فلاتر ذكية محفوظة. المنطق النقي في
 * KanbanLogic/TrashLogic/TemplatesLogic/SmartFilters، وهذه الشاشة تعرض وتكتب النتائج في TaskDb مع
 * إعادة جدولة التذكيرات.
 *
 * <p>0.6.26: كل أقسام الشاشة بطاقات أقسام داكنة متناسقة قابلة للطيّ بعدّادات
 * (sectionCard/sectionHeader)، وتبويب خامس «آيزنهاور» بأربعة أرباع مشتقة من الأولوية والاستحقاق فقط
 * (EisenhowerLogic) مع إكمال من البطاقة. حالة الطيّ محفوظة في تفضيلات الشاشة نفسها فتصمد لإعادة
 * التشغيل، وموضع التمرير محفوظ عند كل إعادة بناء (scrollKeeper).
 */
public class OrganizeActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    private CategoryIconView organizeIcon(int kind, String name, int sizeDp) {
        CategoryIconView icon = new CategoryIconView(this);
        icon.setStyle(CategoryIconLogic.resolve(kind, name, AgentStore.iconStyles(this)), surface);
        icon.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
        // ضلع الأيقونة يكبر بحدّ مع الخط الفعّال (0.6.32)
        // فتبقى متناسبة مع اسم القسم/المشروع بجانبها
        int side = CategoryIconLogic.rowIconDp(sizeDp, effectiveFontScale());
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(side), dp(side)));
        return icon;
    }

    private View titledIconRow(int kind, String iconName, String title, float sizeSp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (iconName != null && !iconName.trim().isEmpty()) {
            row.addView(organizeIcon(kind, iconName, 28));
        }
        TextView label = text(title, sizeSp, ink, true);
        label.setSingleLine(false);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        // اسم طويل يُقصّ بنقاط بعد سطرين واسمه الكامل وصفاً
        label.setContentDescription(t(title));
        label.setTooltipText(t(title));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (iconName != null && !iconName.trim().isEmpty()) {
            lp.setMarginStart(dp(CategoryIconLogic.iconLabelGapDp(effectiveFontScale())));
        }
        row.addView(label, lp);
        return row;
    }

    // قيم التبويبات من DrawerLogic (0.6.27): القائمة
    // الجانبية تفتح هذه الشاشة على تبويب بعينه بـ extra،
    // فالمصدر واحد لا ينحرف بين المرسل والمستقبل.
    private static final int TAB_KANBAN = DrawerLogic.ORGANIZE_TAB_KANBAN;
    private static final int TAB_TRASH = DrawerLogic.ORGANIZE_TAB_TRASH;
    private static final int TAB_TEMPLATES = DrawerLogic.ORGANIZE_TAB_TEMPLATES;
    private static final int TAB_FILTERS = DrawerLogic.ORGANIZE_TAB_FILTERS;
    private static final int TAB_EISENHOWER = DrawerLogic.ORGANIZE_TAB_EISENHOWER;

    /** تفضيلات حالة طيّ الأقسام (خاصة بهذه الشاشة وحدها). */
    private static final String SECTION_PREFS = "organize_sections";

    private static final String SECTION_PREFS_COLLAPSED = "collapsed";

    private int tab = TAB_KANBAN;
    private boolean kanbanByProject = false;
    private final java.util.Set<String> collapsedColumns = new java.util.HashSet<String>();

    /** معرّفات مهام في مجموعة مكررة محتملة (شارة على بطاقات الكانبان). */
    private java.util.Set<String> likelyDuplicateUuids = new java.util.HashSet<String>();

    /** لقطة آخر دمج للتراجع: أصول المهام + مرفقات منقولة لكل زائدة. */
    private List<Task> lastMergeSnapshot;

    private final java.util.Map<String, List<Long>> lastMergeAttachments =
            new java.util.LinkedHashMap<String, List<Long>>();

    /**
     * ثبات التمرير (6.12-beta): الهيكل (ترويسة/تبويبات/ ScrollView/عمود/قائمة سفلية) يُبنى مرة
     * واحدة؛ كل تحديث يعيد ملء العمود في مكانه بمرساة محفوظة فلا عودة للأعلى عند طيّ عمود أو نقل
     * مهمة أو حذف. تبديل التبويب وحده محتوى جديد فيبدأ من الأعلى قصداً.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    private LinearLayout shellColumn;
    private final Button[] tabButtons = new Button[5];
    private boolean resumedOnce = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            tab = savedInstanceState.getInt("organizeTab", TAB_KANBAN);
            kanbanByProject = savedInstanceState.getBoolean("organizeByProject", false);
            collapsedColumns.clear();
            collapsedColumns.addAll(
                    ScrollStabilityLogic.decodeKeys(
                            savedInstanceState.getString("organizeCollapsed")));
        } else {
            // تشغيل بارد: حالة الطيّ من تفضيلات الشاشة (0.6.26)
            collapsedColumns.clear();
            collapsedColumns.addAll(
                    ScrollStabilityLogic.decodeKeys(
                            getSharedPreferences(SECTION_PREFS, MODE_PRIVATE)
                                    .getString(SECTION_PREFS_COLLAPSED, "")));
            // فتح من القائمة الجانبية (0.6.27): تبويب مقصود
            // (مشاريع/فلاتر/مهملات) ووضع كانبان حسب المشروع.
            // عند استعادة حالة محفوظة لا تُطبَّق extras قديمة
            // فوق اختيار المستخدم الأحدث داخل الشاشة.
            if (getIntent() != null && getIntent().hasExtra(DrawerLogic.EXTRA_ORGANIZE_TAB)) {
                tab =
                        DrawerLogic.clampOrganizeTab(
                                getIntent().getIntExtra(DrawerLogic.EXTRA_ORGANIZE_TAB, TAB_KANBAN),
                                TAB_KANBAN);
            }
            if (getIntent() != null
                    && getIntent().getBooleanExtra(DrawerLogic.EXTRA_ORGANIZE_BY_PROJECT, false)) {
                kanbanByProject = true;
            }
        }
        if (tab < TAB_KANBAN || tab > TAB_EISENHOWER) tab = TAB_KANBAN;
        scrollKeeper.restoreState(savedInstanceState, "organizeScroll");
        setContentView(buildUi());
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("organizeTab", tab);
        outState.putBoolean("organizeByProject", kanbanByProject);
        outState.putString(
                "organizeCollapsed",
                ScrollStabilityLogic.encodeKeys(new ArrayList<String>(collapsedColumns)));
        scrollKeeper.saveState(outState, "organizeScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!resumedOnce) {
            resumedOnce = true;
        } else {
            rebuild();
        }
    }

    /** تحديث العمود في مكانه بموضع تمرير ومرساة محفوظين. */
    private void rebuild() {
        if (shellColumn == null) {
            setContentView(buildUi());
            return;
        }
        scrollKeeper.beginRebuild(shellColumn);
        updateTabStyles();
        shellColumn.removeAllViews();
        fillColumn(shellColumn);
        scrollKeeper.endRebuild(false);
    }

    /** تبديل تبويب: محتوى جديد يبدأ من الأعلى قصداً بلا اهتزاز. */
    private void rebuildToTop() {
        if (shellColumn == null) {
            setContentView(buildUi());
            return;
        }
        scrollKeeper.beginRebuild(shellColumn);
        updateTabStyles();
        shellColumn.removeAllViews();
        fillColumn(shellColumn);
        scrollKeeper.endRebuild(true, false);
    }

    private void updateTabStyles() {
        for (int i = 0; i < tabButtons.length; i++) {
            if (tabButtons[i] != null) {
                tabButtons[i].setTextColor(tab == i ? teal : ink);
            }
        }
    }

    private void fillColumn(LinearLayout column) {
        if (tab == TAB_KANBAN) buildKanban(column);
        else if (tab == TAB_TRASH) buildTrash(column);
        else if (tab == TAB_TEMPLATES) buildTemplates(column);
        else if (tab == TAB_EISENHOWER) buildEisenhower(column);
        else buildFilters(column);
    }

    // ---------- بطاقات الأقسام (0.6.26) ----------

    /**
     * بطاقة قسم داكنة متناسقة: في الليلي تعبئة أعمق من السطح (بين surface وbg) وحدّ مشتق من لون
     * القسم، وفي النهاري surfaceAlt بالحدّ نفسه — ألوان لوحة الثيم الحالي فقط، بلا لون ثابت قد
     * ينافر ثيماً آخر أو يكسر التباين. الحشوة والزاوية من card() الموحدة.
     */
    private LinearLayout sectionCard(int accent, boolean strong) {
        LinearLayout card = card();
        int fill = dark ? BackgroundLogic.mix(surface, bg, 45) : surfaceAlt;
        card.setBackground(
                roundedBorder(
                        fill,
                        BackgroundLogic.mix(accent, border, 45),
                        DisplayLogic.RADIUS_CARD,
                        strong ? 2 : 1));
        return card;
    }

    /**
     * ترويسة قسم: عنوان واضح (سطران عند خط كبير بدل قصّ) وعدّاد وشيفرون طيّ/فتح، هدف لمس >= 48dp،
     * ووصف لقارئ الشاشة بالعنوان والعدّاد والفعل. يعيد true إن كان القسم مطوياً (عندها لا يضيف
     * المستدعي جسماً). مفتاح الطيّ ثابت مسبوق بـ sec: حتى لا يتصادم اسم مشروع مع قسم.
     */
    private boolean sectionHeader(
            LinearLayout card,
            final String key,
            String titleAr,
            int count,
            int accent,
            boolean collapsible) {
        return sectionHeader(card, key, titleAr, count, accent, collapsible, -1, null);
    }

    private boolean sectionHeader(
            LinearLayout card,
            final String key,
            String titleAr,
            int count,
            int accent,
            boolean collapsible,
            int iconKind,
            String iconName) {
        final boolean collapsed = collapsible && collapsedColumns.contains(key);
        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setLayoutDirection(layoutDir());
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.setMinimumHeight(dp(48));
        // شيفرون المطوي يشير لجهة الفتح: يساراً في RTL ويميناً في LTR
        TextView head =
                text(
                        (collapsible ? (collapsed ? (rtl() ? "◂ " : "▸ ") : "▾ ") : "")
                                + t(titleAr),
                        15,
                        ink,
                        true);
        head.setSingleLine(false);
        head.setMaxLines(2);
        head.setEllipsize(TextUtils.TruncateAt.END);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setTooltipText(t(titleAr));
        if (iconKind >= 0 && iconName != null && !iconName.trim().isEmpty()) {
            headRow.addView(organizeIcon(iconKind, iconName, 28));
        }
        LinearLayout.LayoutParams headLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (iconKind >= 0 && iconName != null && !iconName.trim().isEmpty()) {
            headLp.setMarginStart(dp(CategoryIconLogic.iconLabelGapDp(effectiveFontScale())));
        }
        headRow.addView(head, headLp);
        TextView countBadge = badge(String.valueOf(count), accent);
        // شارة عدّاد بعرض أدنى متناسق مع الخط، داخل إطارها
        countBadge.setMinWidth(dp(CategoryIconLogic.rowIconDp(28, effectiveFontScale())));
        LinearLayout.LayoutParams countLp = lpWrap();
        countLp.setMarginStart(dp(8));
        headRow.addView(countBadge, countLp);
        if (collapsible) {
            headRow.setClickable(true);
            headRow.setFocusable(true);
            headRow.setContentDescription(
                    t(titleAr) + " (" + count + ") — " + t(collapsed ? "فتح القسم" : "طيّ القسم"));
            headRow.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            toggleSection(key);
                        }
                    });
        }
        card.addView(headRow, lpMatch());
        if (!collapsed) {
            LinearLayout.LayoutParams dividerLp = lpMatch();
            dividerLp.topMargin = dp(2);
            dividerLp.bottomMargin = dp(2);
            card.addView(divider(), dividerLp);
        }
        return collapsed;
    }

    /** طيّ/فتح قسم مع حفظ الحالة وإعادة بناء بموضع تمرير ثابت. */
    private void toggleSection(String key) {
        if (collapsedColumns.contains(key)) {
            collapsedColumns.remove(key);
        } else {
            collapsedColumns.add(key);
        }
        getSharedPreferences(SECTION_PREFS, MODE_PRIVATE)
                .edit()
                .putString(
                        SECTION_PREFS_COLLAPSED,
                        ScrollStabilityLogic.encodeKeys(new ArrayList<String>(collapsedColumns)))
                .apply();
        rebuild();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(10), dp(16), dp(4));
        Button back = backButton();
        header.addView(back, lpWrap());
        TextView title = text(t("تنظيم"), 21, ink, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(8));
        header.addView(title, titleLp);
        header.addView(betaBadge(), lpWrap());
        root.addView(header, lpMatch());

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setLayoutDirection(layoutDir());
        tabs.setPadding(dp(12), dp(4), dp(12), dp(4));
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        String[] labels = {"كانبان", "المهملات", "القوالب", "فلاتر ذكية", "آيزنهاور"};
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button b = secondaryButton(labels[i], tab == i ? teal : ink);
            tabButtons[i] = b;
            b.setTextSize(13.5f);
            b.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            if (tab == index) return;
                            tab = index;
                            rebuildToTop();
                        }
                    });
            // عرض أدنى لكل تبويب وصف قابل للتمرير: لا قصّ عند
            // خط كبير أو ترجمة طويلة بدل سحق التبويبات بالتساوي.
            b.setMinimumHeight(dp(48));
            b.setMinWidth(dp(DisplayLogic.chipMinWidthDp(labels[i], effectiveFontScale())));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(dp(6));
            tabs.addView(b, lp);
        }
        root.addView(horizontalScrollRow(tabs, 0), lpMatch());

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setPadding(dp(16), dp(8), dp(16), dp(36));
        scroll.addView(
                column,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // بلا شريط تنقل (0.6.17): شاشة فرعية برجوع واضح.
        shellColumn = column;
        scrollKeeper.attach(scroll, column);
        fillColumn(column);
        // 6.1-beta: حواف النظام لهذه الشاشة (كانت مفقودة فتداخل
        // العنوان مع شريط الحالة والقائمة السفلية مع أزرار النظام).
        applyInsets(root);
        return root;
    }

    private List<Task> allTasks() {
        TaskDb db = new TaskDb(this);
        try {
            return db.getAllForSync();
        } finally {
            db.close();
        }
    }

    private void persist(Task task) {
        TaskDb db = new TaskDb(this);
        try {
            db.upsertFromSync(task);
        } finally {
            db.close();
        }
        ReminderScheduler.schedule(this, task);
        TaskActions.afterLocalChange(this);
        if (SyncManager.isLinked(this)) SyncManager.syncNowAsync(this, null);
    }

    /** حفظ دفعة واحدة بمزامنة واحدة (دمج/تراجع) بدل مزامنة لكل مهمة. */
    private void persistAll(List<Task> tasks) {
        TaskDb db = new TaskDb(this);
        try {
            for (Task task : tasks) db.upsertFromSync(task);
        } finally {
            db.close();
        }
        for (Task task : tasks) ReminderScheduler.schedule(this, task);
        TaskActions.afterLocalChange(this);
        if (SyncManager.isLinked(this)) SyncManager.syncNowAsync(this, null);
    }

    private TextView note(String value) {
        TextView tv = text(value, 12.5f, muted, false);
        tv.setLineSpacing(0, 1.2f);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    // ---------- كانبان ----------

    private void buildKanban(LinearLayout column) {
        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setLayoutDirection(layoutDir());
        Button toggle = secondaryButton(kanbanByProject ? "حسب المشروع" : "حسب الحالة", teal);
        toggle.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        kanbanByProject = !kanbanByProject;
                        rebuild();
                    }
                });
        toggleRow.addView(
                toggle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final boolean vertical = display().kanbanMode == DisplayLogic.KANBAN_VERTICAL;
        Button modeToggle = secondaryButton(vertical ? "أعمدة عمودية" : "أعمدة أفقية", ink);
        LinearLayout.LayoutParams modeLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        modeLp.setMarginStart(dp(8));
        modeToggle.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        DisplayLogic.Settings d = display();
                        d.kanbanMode =
                                vertical
                                        ? DisplayLogic.KANBAN_HORIZONTAL
                                        : DisplayLogic.KANBAN_VERTICAL;
                        UiPrefs.saveDisplay(OrganizeActivity.this, d);
                        rebuild();
                    }
                });
        toggleRow.addView(modeToggle, modeLp);
        column.addView(toggleRow, lpMatch());

        // طريقة عرض تنظيم وكثافة البطاقات (6.6-beta، محفوظة محلياً)
        final int orgView = UiPrefs.organizeView(this);
        LinearLayout viewRow = new LinearLayout(this);
        viewRow.setOrientation(LinearLayout.HORIZONTAL);
        viewRow.setLayoutDirection(layoutDir());
        Button viewButton =
                secondaryButton(
                        tf("%s: %s ▾", t("العرض"), t(BackgroundLogic.ORG_VIEW_NAMES_AR[orgView])),
                        teal);
        viewButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showViewModeDialog(
                                "طريقة عرض تنظيم",
                                BackgroundLogic.ORG_VIEW_NAMES_AR,
                                orgView,
                                new ViewModeChoice() {
                                    @Override
                                    public void onChosen(int index) {
                                        UiPrefs.setOrganizeView(OrganizeActivity.this, index);
                                        rebuild();
                                    }
                                });
                    }
                });
        viewRow.addView(
                viewButton,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final String[] densityNames = {"مدمجة", "متوسطة", "مريحة"};
        Button densityButton =
                secondaryButton(
                        tf(
                                "%s: %s ▾",
                                t("كثافة البطاقات"),
                                t(densityNames[UiPrefs.organizeDensity(this)])),
                        ink);
        LinearLayout.LayoutParams densityLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        densityLp.setMarginStart(dp(8));
        densityButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showViewModeDialog(
                                "كثافة البطاقات",
                                densityNames,
                                UiPrefs.organizeDensity(OrganizeActivity.this),
                                new ViewModeChoice() {
                                    @Override
                                    public void onChosen(int index) {
                                        UiPrefs.setOrganizeDensity(OrganizeActivity.this, index);
                                        rebuild();
                                    }
                                });
                    }
                });
        viewRow.addView(densityButton, densityLp);
        column.addView(viewRow, lpMatchTop(8));

        column.addView(
                note(
                        orgView == BackgroundLogic.ORG_TIMELINE
                                ? "مهامك مرتبة بموعدها: متأخرة ثم اليوم فاللاحقة. اضغط مهمة لنقلها."
                                : orgView == BackgroundLogic.ORG_UNIFIED
                                        ? "كل المهام في قائمة واحدة مرتبة بالموعد والأولوية. اضغط"
                                              + " مهمة لنقلها."
                                        : vertical
                                                ? "اضغط عنوان عمود لطيّه، ومهمة لنقلها بين الأعمدة."
                                                : "مرّر أفقياً بين الأعمدة، واضغط مهمة لنقلها."),
                lpMatchTop(6));

        long now = System.currentTimeMillis();
        List<Task> tasks = allTasks();
        List<List<Task>> duplicateGroups = DuplicateLogic.findLikelyDuplicates(tasks);
        likelyDuplicateUuids = DuplicateLogic.likelyDuplicateUuids(tasks);
        buildDuplicatesCard(column, duplicateGroups);
        if (orgView != BackgroundLogic.ORG_KANBAN) {
            buildTimeline(column, tasks, orgView == BackgroundLogic.ORG_UNIFIED);
            return;
        }
        List<KanbanLogic.KanbanColumn> board =
                kanbanByProject
                        ? KanbanLogic.boardByProject(tasks, now)
                        : KanbanLogic.boardByStatus(tasks, now);

        if (vertical) {
            for (KanbanLogic.KanbanColumn col : board) {
                column.addView(kanbanColumnView(col, true), lpMatchTop(10));
            }
            return;
        }
        int screenDp =
                Math.round(
                        getResources().getDisplayMetrics().widthPixels
                                / getResources().getDisplayMetrics().density);
        int colWidth = DisplayLogic.kanbanColumnWidthDp(screenDp, 32);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.TOP);
        row.setPadding(dp(2), 0, dp(2), dp(4));
        for (KanbanLogic.KanbanColumn col : board) {
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            dp(colWidth), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(10));
            row.addView(kanbanColumnView(col, false), lp);
        }
        HorizontalScrollView hscroll = new HorizontalScrollView(this);
        hscroll.setLayoutDirection(layoutDir());
        hscroll.setHorizontalScrollBarEnabled(false);
        hscroll.setClipToPadding(false);
        hscroll.setPadding(dp(2), 0, dp(2), 0);
        hscroll.addView(row);
        column.addView(hscroll, lpMatchTop(10));
    }

    /** لون تمييز عمود كانبان: متأخر أحمر، اليوم كهرماني، مكتمل زمردي. */
    private int kanbanAccent(KanbanLogic.KanbanColumn col) {
        if (col.column == null) return indigo;
        switch (col.column) {
            case OVERDUE:
                return red;
            case TODAY:
                return amber;
            case DONE:
                return teal;
            case NO_DATE:
                return muted;
            default:
                return teal;
        }
    }

    private View kanbanColumnView(final KanbanLogic.KanbanColumn col, boolean collapsible) {
        int accent = kanbanAccent(col);
        LinearLayout colView =
                sectionCard(accent, col.column == KanbanLogic.Column.OVERDUE && col.count() > 0);
        // مفتاح طيّ مسبوق بـ sec:kanban: (مفتاح الحالة الثابت أو
        // اسم المشروع) حتى لا يتصادم مشروع مع قسم آخر
        String key =
                "sec:kanban:" + (col.column != null ? col.column.key() : "project:" + col.project);
        boolean collapsed =
                sectionHeader(
                        colView,
                        key,
                        col.title,
                        col.count(),
                        accent,
                        collapsible,
                        col.column == null ? CategoryIconLogic.KIND_PROJECT : -1,
                        col.column == null ? col.project : null);
        if (collapsed) return colView;
        if (col.tasks.isEmpty()) {
            colView.addView(note("لا مهام"), lpMatchTop(6));
        }
        for (final Task task : col.tasks) {
            Button b = secondaryButton(taskLabel(task), task.done ? muted : ink);
            applyCardDensity(b);
            b.setSingleLine(false);
            b.setMaxLines(3);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            showMoveDialog(task, col);
                        }
                    });
            colView.addView(b, lpMatchTop(6));
        }
        return colView;
    }

    /** كثافة بطاقة تنظيم: حجم خط وحشوة حسب اختيار المستخدم. */
    private void applyCardDensity(Button b) {
        int density = UiPrefs.organizeDensity(this);
        float size =
                density == DisplayLogic.DENSITY_COMPACT
                        ? 12.5f
                        : density == DisplayLogic.DENSITY_COMFY ? 15f : 13.5f;
        b.setTextSize(size * UiPrefs.fontScale(this));
        int padV =
                density == DisplayLogic.DENSITY_COMPACT
                        ? 4
                        : density == DisplayLogic.DENSITY_COMFY ? 12 : 8;
        b.setPadding(dp(12), dp(padV), dp(12), dp(padV));
        b.setMinimumHeight(dp(48));
    }

    private String dayString(int addDays) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.add(java.util.Calendar.DAY_OF_YEAR, addDays);
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(cal.getTime());
    }

    /**
     * جدول زمني (دلاء موعد) أو قائمة موحدة (كل المهام مرتبة). الضغط على مهمة يفتح حوار النقل نفسه
     * كما في الكانبان.
     */
    private void buildTimeline(LinearLayout column, List<Task> tasks, boolean unified) {
        List<Task> sorted = BackgroundLogic.sortedForTimeline(tasks);
        if (sorted.isEmpty()) {
            column.addView(note("لا مهام"), lpMatchTop(10));
            return;
        }
        if (unified) {
            LinearLayout card = sectionCard(teal, false);
            boolean collapsed =
                    sectionHeader(card, "sec:unified", "قائمة موحدة", sorted.size(), teal, true);
            if (!collapsed) {
                boolean doneHeaderShown = false;
                for (Task task : sorted) {
                    if (task.done && !doneHeaderShown) {
                        doneHeaderShown = true;
                        TextView doneHead = text("المكتملة", 14, muted, true);
                        card.addView(doneHead, lpMatchTop(10));
                    }
                    card.addView(timelineTaskButton(task), lpMatchTop(6));
                }
            }
            column.addView(card, lpMatchTop(10));
            return;
        }
        String today = dayString(0);
        String tomorrow = dayString(1);
        String weekEnd = dayString(7);
        List<List<Task>> buckets = new ArrayList<List<Task>>();
        for (int i = 0; i < BackgroundLogic.BUCKET_COUNT; i++) {
            buckets.add(new ArrayList<Task>());
        }
        for (Task task : sorted) {
            int bucket =
                    BackgroundLogic.timelineBucket(
                            task.dueDate, task.done, today, tomorrow, weekEnd);
            buckets.get(bucket).add(task);
        }
        for (int i = 0; i < buckets.size(); i++) {
            if (buckets.get(i).isEmpty()) continue;
            int accent = i == BackgroundLogic.BUCKET_OVERDUE ? red : teal;
            LinearLayout card = sectionCard(accent, i == BackgroundLogic.BUCKET_OVERDUE);
            boolean collapsed =
                    sectionHeader(
                            card,
                            "sec:timeline:" + i,
                            BackgroundLogic.BUCKET_NAMES_AR[i],
                            buckets.get(i).size(),
                            accent,
                            true);
            if (!collapsed) {
                for (Task task : buckets.get(i)) {
                    card.addView(timelineTaskButton(task), lpMatchTop(6));
                }
            }
            column.addView(card, lpMatchTop(10));
        }
    }

    private Button timelineTaskButton(final Task task) {
        String label = taskLabel(task);
        if (task.priority == 2) label += "\n● " + t("عالية");
        else if (task.priority == 0) label += "\n● " + t("منخفضة");
        Button b = secondaryButton(label, task.done ? muted : ink);
        applyCardDensity(b);
        b.setSingleLine(false);
        b.setMaxLines(4);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showMoveDialog(task, null);
                    }
                });
        return b;
    }

    private String taskLabel(Task task) {
        StringBuilder sb = new StringBuilder();
        sb.append(task.done ? "✓ " : "○ ").append(task.title);
        if (task.priority == 2) sb.append(" 🔴");
        if (task.dueDate != null) sb.append("\n📅 ").append(task.dueDate);
        if (task.project != null && !task.project.isEmpty()) {
            sb.append("\n").append(t("مشروع")).append(": ").append(task.project);
        }
        if (task.uuid != null && likelyDuplicateUuids.contains(task.uuid)) {
            sb.append("\n").append(t("⚠ مكررة محتملة"));
        }
        return sb.toString();
    }

    // ---------- مكررات محتملة: كشف واضح، دمج بموافقة، تراجع ----------

    /**
     * بطاقة تنبيه أعلى الكانبان إن وُجدت مهام بنفس العنوان والاستحقاق وتصنيف/مشروع متوافق بمعرّفات
     * مختلفة (تكرار بيانات حقيقي لا عرض). لا شيء يُحذف أو يُدمج من هنا دون حوار تأكيد صريح لكل
     * مجموعة، وبعد الدمج زر تراجع يعيد اللقطة الأصلية كاملة.
     */
    private void buildDuplicatesCard(LinearLayout column, List<List<Task>> groups) {
        if (groups.isEmpty() && lastMergeSnapshot == null) return;
        LinearLayout card = sectionCard(amber, !groups.isEmpty());
        boolean collapsed =
                sectionHeader(
                        card, "sec:duplicates", "⚠ مكررات محتملة", groups.size(), amber, true);
        if (!collapsed && !groups.isEmpty()) {
            card.addView(
                    infoNote(
                            "مهام مكررة محتملة",
                            "راجع كل مجموعة قبل الدمج.",
                            "مهام بنفس العنوان والاستحقاق والتصنيف/المشروع تقريباً لكن بمعرّفات"
                                + " مختلفة. راجع كل مجموعة وادمجها إن كانت نسخاً فعلاً — لا حذف"
                                + " صامت أبداً."),
                    lpMatchTop(4));
            for (final List<Task> group : groups) {
                Task first = group.get(0);
                StringBuilder label = new StringBuilder();
                label.append(first.title).append(" ×").append(group.size());
                if (first.dueDate != null) {
                    label.append("\n📅 ").append(first.dueDate);
                }
                String scope =
                        first.project != null && !first.project.isEmpty()
                                ? first.project
                                : t(first.category);
                if (scope != null && !scope.isEmpty()) {
                    label.append(" • ").append(scope);
                }
                Button merge = secondaryButton(label.toString(), ink);
                merge.setTextSize(13.5f * UiPrefs.fontScale(this));
                merge.setSingleLine(false);
                merge.setMaxLines(3);
                merge.setEllipsize(TextUtils.TruncateAt.END);
                merge.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                merge.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                confirmMergeDuplicates(group);
                            }
                        });
                card.addView(merge, lpMatchTop(8));
            }
        }
        if (!collapsed && lastMergeSnapshot != null) {
            Button undo = smallButton(t("↩ تراجع عن آخر دمج مكررات"), teal);
            undo.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            undoLastMerge();
                        }
                    });
            card.addView(undo, lpMatchTop(8));
        }
        column.addView(card, lpMatchTop(10));
    }

    private void confirmMergeDuplicates(final List<Task> group) {
        final long now = System.currentTimeMillis();
        DuplicateLogic.MergeResult preview = DuplicateLogic.mergeGroup(group, now);
        if (preview == null) {
            toast(t("لم تعد هذه المجموعة مكررة."));
            rebuild();
            return;
        }
        Task keeper = preview.keeper;
        String message =
                tf(
                        "ستبقى نسخة واحدة من «%s» (الأقدم/الأكمل) وتُدمج فيها:\n"
                            + "• خطوات: %s • دقائق تركيز: %s\n"
                            + "• مرفقات: %s\n"
                            + "وتُحذف %s نسخة زائدة حذفاً ناعماً (قابلاً للاستعادة من المهملات)، مع"
                            + " زر تراجع فوري بعد الدمج.",
                        keeper.title,
                        keeper.subtasks.size(),
                        keeper.focusMinutes,
                        keeper.attachmentNames == null || keeper.attachmentNames.isEmpty()
                                ? t("لا شيء")
                                : keeper.attachmentNames,
                        preview.removed.size());
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("دمج/حذف النسخ الزائدة؟"))
                .setMessage(message)
                .setPositiveButton(
                        t("دمج النسخ الزائدة"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                performMergeDuplicates(group);
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void performMergeDuplicates(List<Task> group) {
        long now = System.currentTimeMillis();
        // إعادة قراءة طازجة: لا ندمج على لقطة قديمة إن تغيّرت البيانات
        java.util.Set<String> wanted = new java.util.HashSet<String>();
        for (Task task : group) wanted.add(task.uuid);
        List<Task> fresh = new ArrayList<Task>();
        for (Task task : allTasks()) {
            if (wanted.contains(task.uuid) && !task.deleted) fresh.add(task);
        }
        DuplicateLogic.MergeResult result = DuplicateLogic.mergeGroup(fresh, now);
        if (result == null) {
            toast(t("لم تعد هذه المجموعة مكررة."));
            rebuild();
            return;
        }
        lastMergeSnapshot = new ArrayList<Task>();
        for (Task task : fresh) lastMergeSnapshot.add(task.copy());
        lastMergeAttachments.clear();
        TaskDb db = new TaskDb(this);
        try {
            for (Task removed : result.removed) {
                lastMergeAttachments.put(
                        removed.uuid, db.moveAttachments(removed.uuid, result.keeper.uuid));
            }
        } finally {
            db.close();
        }
        List<Task> writes = new ArrayList<Task>();
        writes.add(result.keeper);
        writes.addAll(result.removed);
        persistAll(writes);
        toast(t("دُمجت المكررات وبقيت نسخة واحدة."));
        rebuild();
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("تم الدمج"))
                .setMessage(
                        tf(
                                "بقيت «%s» وحُذفت %s نسخة زائدة حذفاً ناعماً.",
                                result.keeper.title, result.removed.size()))
                .setPositiveButton(t("تم"), null)
                .setNegativeButton(
                        t("تراجع"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                undoLastMerge();
                            }
                        })
                .show();
    }

    private void undoLastMerge() {
        if (lastMergeSnapshot == null) return;
        List<Task> snapshot = lastMergeSnapshot;
        lastMergeSnapshot = null;
        TaskDb db = new TaskDb(this);
        try {
            for (java.util.Map.Entry<String, List<Long>> entry : lastMergeAttachments.entrySet()) {
                db.moveAttachmentsByIds(entry.getValue(), entry.getKey());
            }
        } finally {
            db.close();
        }
        lastMergeAttachments.clear();
        // اللقطة بطوابعها الأصلية؛ نرفع updated_at حتى ينتشر التراجع
        // بالمزامنة بدل أن يطغى عليه tombstone الدمج الأحدث.
        long now = System.currentTimeMillis();
        List<Task> writes = new ArrayList<Task>();
        for (Task task : snapshot) {
            Task restored = task.copy();
            restored.updatedAt = now;
            writes.add(restored);
        }
        persistAll(writes);
        toast(t("تُراجع عن الدمج وعادت النسخ كما كانت."));
        rebuild();
    }

    private void showMoveDialog(final Task task, final KanbanLogic.KanbanColumn from) {
        final long now = System.currentTimeMillis();
        if (kanbanByProject) {
            TaskDb db = new TaskDb(this);
            final List<String> projects;
            try {
                projects = db.projects();
            } finally {
                db.close();
            }
            final List<String> options = new ArrayList<String>();
            options.add(t("بدون مشروع"));
            for (String p : projects) {
                if (!options.contains(p)) options.add(p);
            }
            new AlertDialog.Builder(this, dialogTheme())
                    .setTitle(tf("نقل «%s» إلى مشروع", task.title))
                    .setItems(
                            options.toArray(new String[0]),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    String target = w == 0 ? "" : options.get(w);
                                    Task moved = KanbanLogic.moveToProject(task, target, now);
                                    persist(moved);
                                    toast("نُقلت المهمة.");
                                    rebuild();
                                }
                            })
                    .setNegativeButton(t("إلغاء"), null)
                    .show();
            return;
        }
        final KanbanLogic.Column[] columns = KanbanLogic.Column.values();
        String[] labels = new String[columns.length];
        for (int i = 0; i < columns.length; i++) {
            labels[i] = t(columns[i].labelAr());
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(tf("نقل «%s» إلى", task.title))
                .setItems(
                        labels,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Task moved = KanbanLogic.moveToColumn(task, columns[w], now);
                                persist(moved);
                                toast(tf("نُقلت إلى %s.", t(columns[w].labelAr())));
                                rebuild();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    // ---------- سلة المهملات ----------

    private void buildTrash(LinearLayout column) {
        long now = System.currentTimeMillis();
        List<Task> trash = TrashLogic.trash(allTasks());
        TrashLogic.TrashSummary summary =
                TrashLogic.summarize(allTasks(), now, TrashLogic.DEFAULT_RETENTION_DAYS);
        column.addView(
                infoNote(
                        "سلة المهملات",
                        "المحذوفة تبقى هنا للاستعادة.",
                        "المهام المحذوفة تبقى هنا للاستعادة. الحذف النهائي يدوي فقط، وقد تعود مهمة"
                            + " محذوفة نهائياً من جهاز آخر إن لم يصل حذفها بالمزامنة بعد."),
                lpMatch());
        LinearLayout section = sectionCard(red, false);
        boolean collapsed =
                sectionHeader(section, "sec:trash", "المهملات", trash.size(), red, true);
        column.addView(section, lpMatchTop(10));
        if (collapsed) return;
        if (trash.isEmpty()) {
            section.addView(text("السلة فارغة 🎉", 15, ink, true), lpMatchTop(6));
            return;
        }
        if (summary.expiredCount > 0) {
            String expiredNote;
            if (summary.expiredCount == 1) {
                expiredNote = tf("منها واحدة أقدم من %s يوماً.", TrashLogic.DEFAULT_RETENTION_DAYS);
            } else if (summary.expiredCount == 2) {
                expiredNote =
                        tf("منها اثنتان أقدم من %s يوماً.", TrashLogic.DEFAULT_RETENTION_DAYS);
            } else {
                expiredNote =
                        tf(
                                        "منها %d أقدم من %d يوماً",
                                        summary.expiredCount, TrashLogic.DEFAULT_RETENTION_DAYS)
                                + ".";
            }
            section.addView(note(expiredNote), lpMatchTop(6));
        }
        for (final Task task : trash) {
            LinearLayout card = card();
            card.addView(text(task.title, 15, ink, true), lpMatch());
            // «حُذفت اليوم/أمس/قبل N …» بفارق تقويمي، لا «قبل 0 يوم»
            card.addView(
                    note(RelativeTime.deletedLabel(TrashLogic.deletedAtOf(task), now, lang)),
                    lpMatchTop(4));
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setLayoutDirection(layoutDir());
            Button restore = smallButton("استعادة", teal);
            restore.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            persist(TrashLogic.restore(task, System.currentTimeMillis()));
                            toast(tf("استُعيدت «%s».", task.title));
                            rebuild();
                        }
                    });
            actions.addView(restore, lpWrap());
            Button purge = smallButton("حذف نهائي", red);
            LinearLayout.LayoutParams purgeLp = lpWrap();
            purgeLp.setMarginStart(dp(8));
            purge.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            confirmPurge(task);
                        }
                    });
            actions.addView(purge, purgeLp);
            card.addView(actions, lpMatchTop(8));
            section.addView(card, lpMatchTop(10));
        }
    }

    private void confirmPurge(final Task task) {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("حذف نهائي؟"))
                .setMessage(
                        tf(
                                "ستُحذف «%s» من هذا الجهاز نهائياً ولا يمكن التراجع. إن كانت مزامنة"
                                    + " ولم يصل حذفها لأجهزتك الأخرى فقد تعود منها.",
                                task.title))
                .setPositiveButton(
                        t("حذف نهائي"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                TaskDb db = new TaskDb(OrganizeActivity.this);
                                try {
                                    Task fresh = db.getByUuid(task.uuid);
                                    if (fresh != null) db.delete(fresh.id);
                                } finally {
                                    db.close();
                                }
                                TaskActions.afterLocalChange(OrganizeActivity.this);
                                toast("حُذفت نهائياً.");
                                rebuild();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    // ---------- القوالب ----------

    private void buildTemplates(LinearLayout column) {
        column.addView(
                infoNote(
                        "القوالب",
                        "مجموعة مهام دفعة واحدة.",
                        "قالب ينشئ مجموعة مهام دفعة واحدة بتاريخ يبدأ اليوم. احفظ مهام مشروعك"
                            + " الحالي قالباً لإعادة استخدامه."),
                lpMatch());
        Button saveCurrent = secondaryButton("حفظ مهام مشروع كقالب", teal);
        saveCurrent.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showSaveTemplateDialog();
                    }
                });
        column.addView(saveCurrent, lpMatchTop(8));

        List<TemplatesLogic.Template> all = new ArrayList<TemplatesLogic.Template>();
        all.addAll(TemplatesLogic.builtInTemplates());
        all.addAll(AgentStore.userTemplates(this));
        LinearLayout section = sectionCard(indigo, false);
        boolean collapsed =
                sectionHeader(section, "sec:templates", "القوالب", all.size(), indigo, true);
        column.addView(section, lpMatchTop(10));
        if (collapsed) return;
        for (final TemplatesLogic.Template template : all) {
            LinearLayout card = card();
            boolean templateProject =
                    template.project != null && !template.project.trim().isEmpty();
            card.addView(
                    titledIconRow(
                            templateProject
                                    ? CategoryIconLogic.KIND_PROJECT
                                    : CategoryIconLogic.KIND_CATEGORY,
                            templateProject ? template.project : template.category,
                            template.builtIn ? t(template.name) : tf("%s (قالبك)", template.name),
                            15),
                    lpMatch());
            if (template.description != null && !template.description.isEmpty()) {
                card.addView(
                        infoNote(
                                "قالب مهام",
                                "وصف القالب.",
                                template.builtIn ? t(template.description) : template.description),
                        lpMatchTop(4));
            }
            card.addView(note(tf("%s مهمة", template.tasks.size())), lpMatchTop(4));
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setLayoutDirection(layoutDir());
            Button apply = smallButton("إنشاء المهام", teal);
            apply.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            applyTemplate(template);
                        }
                    });
            actions.addView(apply, lpWrap());
            if (!template.builtIn) {
                Button delete = smallButton("حذف القالب", red);
                LinearLayout.LayoutParams dlp = lpWrap();
                dlp.setMarginStart(dp(8));
                delete.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                List<TemplatesLogic.Template> mine =
                                        AgentStore.userTemplates(OrganizeActivity.this);
                                List<TemplatesLogic.Template> kept =
                                        new ArrayList<TemplatesLogic.Template>();
                                for (TemplatesLogic.Template t : mine) {
                                    if (!t.id.equals(template.id)) kept.add(t);
                                }
                                AgentStore.saveUserTemplates(OrganizeActivity.this, kept);
                                toast("حُذف القالب.");
                                rebuild();
                            }
                        });
                actions.addView(delete, dlp);
            }
            card.addView(actions, lpMatchTop(8));
            section.addView(card, lpMatchTop(10));
        }
    }

    private void applyTemplate(TemplatesLogic.Template template) {
        long now = System.currentTimeMillis();
        String today = AgentActions.todayString(now);
        List<Task> created = TemplatesLogic.instantiate(template, today, now, null, lang);
        TaskDb db = new TaskDb(this);
        try {
            for (Task t : created) db.insert(t);
        } finally {
            db.close();
        }
        for (Task t : created) ReminderScheduler.schedule(this, t);
        TaskActions.afterLocalChange(this);
        if (SyncManager.isLinked(this)) SyncManager.syncNowAsync(this, null);
        toast(
                tf(
                        "أُنشئت %s مهمة من «%s».",
                        created.size(), template.builtIn ? t(template.name) : template.name));
        tab = TAB_KANBAN;
        rebuild();
    }

    private void showSaveTemplateDialog() {
        TaskDb db = new TaskDb(this);
        final List<String> projects;
        try {
            projects = db.projects();
        } finally {
            db.close();
        }
        if (projects.isEmpty()) {
            toast("لا مشاريع بعد. أنشئ مهاماً بمشروع أولاً.");
            return;
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("اختر المشروع"))
                .setItems(
                        projects.toArray(new String[0]),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                saveProjectAsTemplate(projects.get(w));
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void saveProjectAsTemplate(String project) {
        List<Task> tasks = new ArrayList<Task>();
        for (Task t : allTasks()) {
            if (!t.deleted && project.equals(t.project)) tasks.add(t);
        }
        if (tasks.isEmpty()) {
            toast("لا مهام في هذا المشروع.");
            return;
        }
        long now = System.currentTimeMillis();
        TemplatesLogic.Template template =
                TemplatesLogic.templateFromTasks(
                        project, tasks, AgentActions.todayString(now), now);
        List<TemplatesLogic.Template> mine = AgentStore.userTemplates(this);
        mine.add(template);
        AgentStore.saveUserTemplates(this, mine);
        toast(tf("حُفظ قالب «%s» بـ%s مهمة.", project, tasks.size()));
        rebuild();
    }

    // ---------- الفلاتر الذكية ----------

    private void buildFilters(LinearLayout column) {
        column.addView(
                infoNote(
                        "الفلاتر الذكية",
                        "مهام بشروط مركّبة دون ذكاء.",
                        "فلاتر محفوظة تعرض مهاماً بشروط مركّبة دون حاجة لذكاء. اضغط فلتراً لعرض"
                            + " نتيجته."),
                lpMatch());
        Button add = secondaryButton("فلتر جديد (بحث + أولوية)", teal);
        add.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showAddFilterDialog();
                    }
                });
        column.addView(add, lpMatchTop(8));

        long now = System.currentTimeMillis();
        List<Task> tasks = allTasks();
        List<SmartFilters.SmartFilter> all = new ArrayList<SmartFilters.SmartFilter>();
        all.addAll(SmartFilters.builtInFilters());
        all.addAll(AgentStore.userFilters(this));
        LinearLayout section = sectionCard(blue, false);
        boolean collapsed =
                sectionHeader(section, "sec:filters", "فلاتر ذكية", all.size(), blue, true);
        column.addView(section, lpMatchTop(10));
        if (collapsed) return;
        for (final SmartFilters.SmartFilter filter : all) {
            LinearLayout card = card();
            int count = SmartFilters.count(filter, tasks, now);
            boolean filterProject =
                    filter.project != null
                            && !filter.project.trim().isEmpty()
                            && !SmartFilters.NO_PROJECT.equals(filter.project);
            boolean filterCategory =
                    filter.category != null
                            && !filter.category.trim().isEmpty()
                            && !SmartFilters.NO_CATEGORY.equals(filter.category);
            card.addView(
                    titledIconRow(
                            filterProject
                                    ? CategoryIconLogic.KIND_PROJECT
                                    : CategoryIconLogic.KIND_CATEGORY,
                            filterProject
                                    ? filter.project
                                    : filterCategory ? filter.category : null,
                            filter.builtIn
                                    ? tf("%s (%s)", t(filter.name), count)
                                    : tf("%s (%s) — فلترك", filter.name, count),
                            15),
                    lpMatch());
            card.addView(
                    infoNote("فلتر ذكي", "معايير الفلتر.", filter.describe(lang)), lpMatchTop(4));
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setLayoutDirection(layoutDir());
            Button show = smallButton("عرض المهام", teal);
            show.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            showFilterResult(filter);
                        }
                    });
            actions.addView(show, lpWrap());
            if (!filter.builtIn) {
                Button delete = smallButton("حذف", red);
                LinearLayout.LayoutParams dlp = lpWrap();
                dlp.setMarginStart(dp(8));
                delete.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                List<SmartFilters.SmartFilter> mine =
                                        AgentStore.userFilters(OrganizeActivity.this);
                                List<SmartFilters.SmartFilter> kept =
                                        new ArrayList<SmartFilters.SmartFilter>();
                                for (SmartFilters.SmartFilter f : mine) {
                                    if (!f.id.equals(filter.id)) kept.add(f);
                                }
                                AgentStore.saveUserFilters(OrganizeActivity.this, kept);
                                toast("حُذف الفلتر.");
                                rebuild();
                            }
                        });
                actions.addView(delete, dlp);
            }
            card.addView(actions, lpMatchTop(8));
            section.addView(card, lpMatchTop(10));
        }
    }

    // ---------- مصفوفة آيزنهاور (0.6.26) ----------

    /** لون تمييز ربع: مهم وعاجل أحمر، ثم زمردي/كهرماني/باهت. */
    private int eisenhowerAccent(EisenhowerLogic.Quadrant quadrant) {
        switch (quadrant) {
            case DO_FIRST:
                return red;
            case SCHEDULE:
                return teal;
            case DELEGATE:
                return amber;
            default:
                return muted;
        }
    }

    /**
     * أربعة أرباع مشتقة لحظياً من الأولوية والاستحقاق (EisenhowerLogic): مهم = أولوية عالية فقط،
     * عاجل = استحقاق اليوم أو متأخر، والمفتوحة فقط. كل ربع بطاقة قسم قابلة للطيّ بعدّاد وإرشاد،
     * والفارغ يعرض «لا مهام» صراحة. الإكمال من البطاقة عبر TaskActions.setDone المركزي
     * (تكرار/تذكير/مزامنة كما في الشاشة الرئيسية)، والضغط على العنوان يفتح حوار النقل نفسه كما في
     * الكانبان.
     */
    private void buildEisenhower(LinearLayout column) {
        column.addView(
                infoNote(
                        "مصفوفة آيزنهاور",
                        "مهم = أولوية عالية، وعاجل = من مهام اليوم.",
                        "مهم = أولوية عالية، وعاجل = من مهام اليوم: متأخرة أو مستحقة اليوم أو"
                            + " تذكيرها اليوم. تظهر المهام المفتوحة فقط، واضغط ○ لإكمال مهمة أو"
                            + " عنوانها لنقلها."),
                lpMatch());
        long now = System.currentTimeMillis();
        List<Task> tasks = allTasks();
        likelyDuplicateUuids = DuplicateLogic.likelyDuplicateUuids(tasks);
        List<EisenhowerLogic.QuadrantCard> matrix = EisenhowerLogic.matrix(tasks, now);
        String today = dayString(0);
        for (EisenhowerLogic.QuadrantCard quadrantCard : matrix) {
            EisenhowerLogic.Quadrant quadrant = quadrantCard.quadrant;
            int accent = eisenhowerAccent(quadrant);
            LinearLayout card =
                    sectionCard(
                            accent,
                            quadrant == EisenhowerLogic.Quadrant.DO_FIRST
                                    && quadrantCard.count() > 0);
            boolean collapsed =
                    sectionHeader(
                            card,
                            "sec:eisenhower:" + quadrant.key(),
                            quadrant.labelAr(),
                            quadrantCard.count(),
                            accent,
                            true);
            if (!collapsed) {
                card.addView(
                        infoNote(quadrant.labelAr(), "إرشاد هذا الربع.", quadrant.hintAr()),
                        lpMatchTop(4));
                if (quadrantCard.isEmpty()) {
                    card.addView(note("لا مهام"), lpMatchTop(6));
                }
                boolean first = true;
                for (Task task : quadrantCard.tasks) {
                    if (!first) {
                        LinearLayout.LayoutParams dividerLp = lpMatch();
                        dividerLp.topMargin = dp(4);
                        dividerLp.bottomMargin = dp(2);
                        card.addView(divider(), dividerLp);
                    }
                    first = false;
                    card.addView(eisenhowerTaskRow(task, accent, today), lpMatchTop(2));
                }
            }
            column.addView(card, lpMatchTop(10));
        }
    }

    /**
     * صف مهمة في ربع: زر إكمال ○ بهدف لمس 48dp، عنوان حتى ثلاثة أسطر (لا قصّ عند خط كبير)، وسطر
     * بيانات بالاستحقاق والأولوية والمشروع — المتأخرة بالأحمر ومستحقة اليوم بالكهرماني حتى تُقرأ
     * العجلة من اللون والنص معاً.
     */
    private View eisenhowerTaskRow(final Task task, int accent, String today) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));

        Button complete = smallButton("○", accent);
        complete.setTextSize(20f * UiPrefs.fontScale(this));
        complete.setMinWidth(dp(48));
        complete.setMinimumWidth(dp(48));
        complete.setMinHeight(dp(48));
        complete.setMinimumHeight(dp(48));
        complete.setPadding(dp(4), dp(4), dp(4), dp(4));
        complete.setContentDescription(tf("إكمال «%s»", task.title));
        complete.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        completeFromMatrix(task);
                    }
                });
        row.addView(complete, lpWrap());

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(layoutDir());
        texts.setGravity(Gravity.CENTER_VERTICAL);
        texts.setMinimumHeight(dp(48));
        texts.setClickable(true);
        texts.setFocusable(true);
        texts.setContentDescription(task.title);
        TextView title = text(task.title, 14.5f, ink, false);
        title.setSingleLine(false);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title, lpMatch());

        boolean overdue = task.dueDate != null && task.dueDate.compareTo(today) < 0;
        boolean dueToday = today.equals(task.dueDate);
        String[] priorityLabels = {"منخفضة", "متوسطة", "عالية"};
        int priority = Math.max(0, Math.min(2, task.priority));
        StringBuilder meta = new StringBuilder();
        if (task.dueDate != null && !task.dueDate.isEmpty()) {
            meta.append("📅 ").append(task.dueDate);
            if (overdue) meta.append(" • ").append(t("متأخر"));
            else if (dueToday) meta.append(" • ").append(t("اليوم"));
        } else {
            meta.append(t("بلا تاريخ"));
        }
        meta.append(" • ● ").append(t(priorityLabels[priority]));
        if (task.project != null && !task.project.isEmpty()) {
            meta.append(" • ").append(t("مشروع")).append(": ").append(task.project);
        }
        if (task.uuid != null && likelyDuplicateUuids.contains(task.uuid)) {
            meta.append(" • ").append(t("⚠ مكررة محتملة"));
        }
        TextView metaView =
                text(meta.toString(), 12, overdue ? red : dueToday ? amber : muted, false);
        metaView.setSingleLine(false);
        metaView.setMaxLines(2);
        metaView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(metaView, lpMatchTop(2));

        texts.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showMoveDialog(task, null);
                    }
                });
        LinearLayout.LayoutParams textsLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.setMarginStart(dp(4));
        row.addView(texts, textsLp);
        return row;
    }

    /** إكمال من بطاقة ربع بالإجراء المركزي نفسه (تكرار/تذكير/مزامنة). */
    private void completeFromMatrix(Task task) {
        Task next = TaskActions.setDone(this, task, true);
        if (SyncManager.isLinked(this)) SyncManager.syncNowAsync(this, null);
        if (next != null) {
            toast(tf("أُكملت المهمة، وأُنشئت النسخة التالية (%s)", next.dueDate));
        } else {
            toast("أُكملت المهمة ✓");
        }
        rebuild();
    }

    private void showFilterResult(SmartFilters.SmartFilter filter) {
        List<Task> result = SmartFilters.apply(filter, allTasks(), System.currentTimeMillis());
        StringBuilder sb = new StringBuilder();
        if (result.isEmpty()) {
            sb.append(t("لا مهام مطابقة."));
        } else {
            for (Task t : result) {
                sb.append(t.done ? "✓ " : "○ ").append(t.title);
                if (t.dueDate != null) sb.append(" — ").append(t.dueDate);
                sb.append("\n");
            }
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(
                        tf("%s (%s)", filter.builtIn ? t(filter.name) : filter.name, result.size()))
                .setMessage(sb.toString().trim())
                .setPositiveButton(t("تم"), null)
                .show();
    }

    private void showAddFilterDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(layoutDir());
        form.setPadding(dp(20), dp(8), dp(20), dp(4));
        final EditText name = inputField("اسم الفلتر", false, false);
        final EditText query = inputField("كلمة بحث أو مشروع أو تصنيف (اختياري)", false, false);
        form.addView(name, lpMatch());
        form.addView(query, lpMatchTop(8));
        final String[] priorities = {t("أي أولوية"), t("متوسطة فأعلى"), t("عالية فقط")};
        final int[] chosen = {0};
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("فلتر ذكي جديد"))
                        .setView(form)
                        .setSingleChoiceItems(
                                priorities,
                                0,
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        chosen[0] = w;
                                    }
                                })
                        .setPositiveButton(
                                t("حفظ"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        String filterName = name.getText().toString().trim();
                                        if (filterName.isEmpty()) {
                                            toast("اكتب اسماً للفلتر.");
                                            return;
                                        }
                                        SmartFilters.SmartFilter filter =
                                                new SmartFilters.SmartFilter();
                                        filter.id = java.util.UUID.randomUUID().toString();
                                        filter.name = filterName;
                                        filter.query = query.getText().toString().trim();
                                        filter.minPriority =
                                                chosen[0] == 0 ? -1 : chosen[0] == 1 ? 1 : 2;
                                        filter.status = SmartFilters.StatusFilter.OPEN;
                                        filter.builtIn = false;
                                        List<SmartFilters.SmartFilter> mine =
                                                AgentStore.userFilters(OrganizeActivity.this);
                                        mine.add(filter);
                                        AgentStore.saveUserFilters(OrganizeActivity.this, mine);
                                        toast(tf("حُفظ الفلتر «%s».", filterName));
                                        rebuild();
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }
}
