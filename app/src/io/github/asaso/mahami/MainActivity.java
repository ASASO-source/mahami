package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

/**
 * الشاشة الرئيسية بتنظيم مدمج: ترويسة خفيفة (قائمة جانبية + عنوان + بحث خفيف، 0.6.27)، قائمة جانبية
 * Drawer بوجهات اليوم/الوارد/المشاريع/التقويم/الفلاتر/المهملات/المزامنة/ الإعدادات/الثيم بعدّادات،
 * صف رقائق واحد مضغوط، بطاقات بسطر بيانات واحد، إضافة سريعة عربية (نص/صوت) وبحث قابل للطي، بطاقات
 * غنية (تصنيف/وسوم/تذكير/تكرار/خطوات)، سحب للإكمال/الحذف مع تراجع، تحديد متعدد، فلترة بالتصنيف وفرز
 * (منه اليدوي)، وحالة مزامنة المهام داخل الدرج. اتجاه السحب: يميناً (→) للإكمال، يساراً (←) للحذف،
 * مع لون وتسمية أثناء السحب.
 */
public class MainActivity extends BaseActivity {

    /** ترجمة قالب %s بلغة الواجهة. */
    private String tf(String arabicTemplate, Object... args) {
        return I18n.tf(this, arabicTemplate, args);
    }

    private static final String[] FILTER_LABELS = {"الكل", "اليوم", "القادمة", "المكتملة"};
    private static final String[] PRIORITY_LABELS = {"منخفضة", "متوسطة", "عالية"};
    private static final String[] SORT_LABELS = {"ذكي", "بالأولوية", "بالتاريخ", "الأحدث", "يدوي"};
    private static final String[] CATEGORY_VALUES = {"", "شغل", "دراسة", "شخصي", "صحة", "أخرى"};
    private static final String[] RECURRENCE_VALUES = {
        RecurrenceLogic.NONE,
        RecurrenceLogic.DAILY,
        RecurrenceLogic.WEEKLY,
        RecurrenceLogic.MONTHLY,
        RecurrenceLogic.EVERY_N
    };
    private static final String[] RECURRENCE_LABELS = {
        "بدون تكرار", "يومي", "أسبوعي", "شهري", "كل N أيام"
    };
    private static final int REQUEST_ATTACHMENT = 7002;
    private String pendingAttachmentTaskUuid;

    /**
     * مرفقات البطاقات المعروضة حالياً (0.6.34): تُحمَّل باستعلام واحد في refreshList لبلاطات
     * المصغرات، فلا استعلام لكل بطاقة ولا قفز تخطيط عند وصولها.
     */
    private Map<String, List<TaskDb.Attachment>> cardAttachments = new java.util.HashMap<>();

    /** حاوية مرفقات محرر المهمة المفتوح وإعادة رسمها. */
    private LinearLayout editorAttachmentsBox;

    private Runnable editorAttachmentsRender;
    private String editorAttachmentsTaskUuid;

    /** تراجع حذف مرفق واحد معلّق (صف داخل المحرر + شريط). */
    private Runnable pendingAttachmentUndo;

    private String pendingAttachmentUndoLabel;

    private TaskDb db;
    private int currentFilter = TaskDb.FILTER_ALL;
    private String searchText = "";
    private String selectedCategory = "";
    private int sortMode = TaskDb.SORT_SMART;
    private boolean firstResume = true;
    private boolean finishedDialogShowing = false;
    private static boolean onboardingLaunched = false;

    private LinearLayout listContainer;
    private LinearLayout chipsRow;
    private HorizontalScrollView chipsScrollView;

    /** عدّادات وحالة مزامنة: صارت داخل القائمة الجانبية (0.6.27). */
    private String countersText = "";

    private String syncText = "";
    private TextView emptyView;
    private EditText quickAddField;
    private DrawerUi drawerUi;
    private TopSearchUi topSearchUi;
    private Map<String, CategoryIconLogic.Style> iconStyles = new java.util.LinkedHashMap<>();

    /**
     * عرض «صندوق الوارد» المشتق من الدرج (0.6.27): مفتوحة بلا مشروع وبلا موعد
     * (DrawerLogic.isInboxTask)، فوق فلتر «الكل» وبحث/تصنيف فارغين عند الدخول إليه.
     */
    private boolean inboxMode;

    private TextView sortChip;
    // القائمة الجانبية (0.6.27): طبقة فوق الشاشة كلها في
    // decor النافذة (تغطي الشريط السفلي المثبّت كما الدرج
    // المعتاد)، لوحتها من جهة البداية RTL/LTR، وعدّاداتها
    // وحالة مزامنتها تُحدَّث مع كل refresh وعند الفتح.
    private View mainRoot;
    private Button fabButton;
    private View bottomNavView;
    private boolean chipsScrolledToStart;
    private LinearLayout multiBar;
    private TextView multiCountView;

    /**
     * بطاقة التذكيرات الفائتة (0.6.25): خارج منطقة تمرير القائمة عمداً، فظهورها/اختفاؤها يغيّر
     * ارتفاع منفذ القائمة فقط ولا يحرّك موضع تمريرها ولا يقفز بها. التوقيع يمنع إعادة بنائها عند كل
     * refresh بلا تغيير.
     */
    private LinearLayout missedCardContainer;

    private String missedSignature = "";
    private LinearLayout undoBar;
    private TextView undoTextView;
    private Runnable undoAction;

    /** رابط وارد (ودجت/إشعار) مؤجل حتى ينجح فتح قفل التطبيق. */
    private Intent pendingLockedIntent;

    private List<Task> currentTasks = new ArrayList<>();
    private boolean selectionMode = false;
    private final Set<String> selectedUuids = new LinkedHashSet<>();

    /**
     * ثبات تمرير القائمة عبر إعادة الإنشاء (لغة/مظهر، 0.6.14): مرساة أعلى القائمة وصفوف الرقائق
     * الأفقية، تُستعاد قبل أول رسم فلا عودة للأعلى ولا اهتزاز عند تغيير اللغة.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    /** مسودة الإضافة السريعة المحفوظة عبر إعادة الإنشاء. */
    private String quickAddDraft = "";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pendingSync =
            new Runnable() {
                @Override
                public void run() {
                    syncQuietly();
                }
            };
    private final Runnable phaseChecker =
            new Runnable() {
                @Override
                public void run() {
                    checkFocusPhase();
                    handler.postDelayed(this, 5000);
                }
            };
    private final Runnable hideUndoRunnable =
            new Runnable() {
                @Override
                public void run() {
                    hideUndo();
                }
            };

    private void checkFocusPhase() {
        FocusStore.AdvanceResult result = FocusStore.advanceIfDue(this);
        if (result.transitions > 0) {
            if (AppPrefs.focusVibrate(this)) FocusAlarmReceiver.vibrate(this);
            if (AppPrefs.focusSound(this)) FocusAlarmReceiver.playSound(this);
            refresh();
        }
        maybeShowFinishedDialog();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new TaskDb(this);
        iconStyles = AgentStore.iconStyles(this);
        sortMode = AppPrefs.sortMode(this);
        if (savedInstanceState != null) {
            currentFilter = savedInstanceState.getInt("filter", TaskDb.FILTER_ALL);
            searchText = savedInstanceState.getString("search", "");
            selectedCategory = savedInstanceState.getString("category", "");
            inboxMode = savedInstanceState.getBoolean("inboxMode", false);
            selectionMode = savedInstanceState.getBoolean("selectionMode", false);
            selectedUuids.clear();
            selectedUuids.addAll(
                    ScrollStabilityLogic.decodeKeys(savedInstanceState.getString("selectedUuids")));
            if (selectedUuids.isEmpty()) selectionMode = false;
            quickAddDraft = savedInstanceState.getString("quickAddDraft", "");
            if (quickAddDraft == null) quickAddDraft = "";
        }
        scrollKeeper.restoreState(savedInstanceState, "mainScroll");
        drawerUi =
                new DrawerUi(
                        this,
                        DrawerLogic.SECTION_TASKS,
                        new DrawerUi.Host() {
                            @Override
                            public String selectedItem() {
                                if (inboxMode) return DrawerLogic.ITEM_INBOX;
                                return currentFilter == TaskDb.FILTER_TODAY
                                        ? DrawerLogic.ITEM_TODAY
                                        : null;
                            }

                            @Override
                            public boolean onDrawerItem(String item) {
                                if (DrawerLogic.ITEM_TODAY.equals(item)) {
                                    showDrawerListFilter(TaskDb.FILTER_TODAY, false);
                                    return true;
                                }
                                if (DrawerLogic.ITEM_INBOX.equals(item)) {
                                    showDrawerListFilter(TaskDb.FILTER_ALL, true);
                                    return true;
                                }
                                return false;
                            }

                            @Override
                            public void onSyncFinished(
                                    boolean success, String message, int changedCount) {
                                if (success && changedCount > 0) refresh();
                            }
                        });
        // بحث مهامي فقط داخل صف ترويستها (0.6.29)
        topSearchUi =
                new TopSearchUi(
                        this,
                        new TopSearchUi.Host() {
                            @Override
                            public void onQueryChanged(String query) {
                                searchText = query == null ? "" : query;
                                if (listContainer != null) refreshList();
                            }
                        },
                        searchText);
        setContentView(buildUi());
        drawerUi.attach(mainRoot);
        refresh();
        scrollKeeper.restoreAfterLayout();
        handleIntent(getIntent());
        maybeLaunchOnboarding();
        // روتينات وكيل الذكاء (6.0): جدولة خلفية + تشغيل الفائت عند الفتح.
        AgentRoutineJobService.schedule(this);
        AgentRoutineJobService.runDueRoutines(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // لغة قديمة في المكدس ورابط وارد (ودجت/إشعار/سحب):
        // لا حوار بلغة قديمة في النسخة المغادِرة؛ إعادة
        // التهيئة أولاً والنسخة الجديدة تعالج الرابط نفسه
        // من getIntent في onCreate باللغة الجديدة.
        if (recreateForLanguageIfStale()) return;
        handleIntent(intent);
    }

    /** أول تشغيل: معالج الإعداد مرة واحدة (يبنيه عامل آخر؛ غيابه لا يُسقط الشاشة). */
    private void maybeLaunchOnboarding() {
        if (onboardingLaunched || AppPrefs.onboardingDone(this)) return;
        onboardingLaunched = true;
        try {
            Intent intent = new Intent();
            intent.setClassName(this, "io.github.asaso.mahami.OnboardingActivity");
            startActivity(intent);
        } catch (ActivityNotFoundException ignored) {
            // المعالج غير موجود في هذا البناء بعد
        }
    }

    /** extras واردة: quick_add / open_task_uuid / preset_due_date. */
    private void handleIntent(Intent intent) {
        if (intent == null) return;
        // قفل مطلوب: لا حوار مهمة ولا لوحة مفاتيح قبل الفتح؛ يُحفظ
        // الرابط ويُعالج في onResume بعد نجاح الفتح (BaseActivity
        // يطلق شاشة القفل في onResume قبل أي معالجة هنا).
        if (isLockRequiredNow()) {
            pendingLockedIntent = new Intent(intent);
            return;
        }
        String drawerItem =
                DrawerLogic.mainLaunchItem(intent.getStringExtra(DrawerLogic.EXTRA_DRAWER_ITEM));
        intent.removeExtra(DrawerLogic.EXTRA_DRAWER_ITEM);
        // لا توجيه بحث من صفحات أخرى (0.6.29): البحث
        // لمهامي وحدها داخل ترويستها.
        if (drawerItem != null) {
            showDrawerListFilter(
                    DrawerLogic.ITEM_TODAY.equals(drawerItem)
                            ? TaskDb.FILTER_TODAY
                            : TaskDb.FILTER_ALL,
                    DrawerLogic.ITEM_INBOX.equals(drawerItem));
        }
        boolean quickAdd =
                intent.getBooleanExtra("quick_add", false)
                        || "true".equals(intent.getStringExtra("quick_add"));
        boolean voiceAdd =
                intent.getBooleanExtra("voice_add", false)
                        || "true".equals(intent.getStringExtra("voice_add"));
        String openUuid = intent.getStringExtra("open_task_uuid");
        String presetDue = intent.getStringExtra("preset_due_date");
        intent.removeExtra("quick_add");
        intent.removeExtra("voice_add");
        intent.removeExtra("open_task_uuid");
        intent.removeExtra("preset_due_date");
        if (voiceAdd) {
            quickAddField.postDelayed(
                    new Runnable() {
                        @Override
                        public void run() {
                            startVoiceInput();
                        }
                    },
                    350);
        } else if (quickAdd && quickAddField != null) {
            quickAddField.postDelayed(
                    new Runnable() {
                        @Override
                        public void run() {
                            quickAddField.requestFocus();
                            InputMethodManager imm =
                                    (InputMethodManager)
                                            getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) {
                                imm.showSoftInput(quickAddField, InputMethodManager.SHOW_IMPLICIT);
                            }
                        }
                    },
                    250);
        }
        if (openUuid != null) {
            Task task = db.getByUuid(openUuid);
            if (task != null && !task.deleted) {
                // فتح المهمة استجابة توقف التكرار/التأجيل (0.6.25).
                // هنا بعد فحص القفل، فلا يوقفها مجرد ضغط إشعار مقفل.
                ReminderScheduler.acknowledge(this, openUuid);
                showTaskDialog(task);
            } else toast(t("المهمة غير موجودة"));
        }
        if (presetDue != null) {
            showTaskDialog(null, null, presetDue);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("filter", currentFilter);
        outState.putString("search", searchText);
        outState.putString("category", selectedCategory);
        outState.putBoolean("inboxMode", inboxMode);
        outState.putBoolean("selectionMode", selectionMode);
        outState.putString(
                "selectedUuids", ScrollStabilityLogic.encodeKeys(new ArrayList<>(selectedUuids)));
        outState.putString(
                "quickAddDraft",
                quickAddField == null ? quickAddDraft : quickAddField.getText().toString());
        scrollKeeper.saveState(outState, "mainScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        // نسخة مغادِرة لإعادة تهيئة اللغة: لا تحديث ولا
        // حوار انتهاء مرحلة بلغة قديمة؛ الجديدة تتولى.
        if (isLanguageRecreatePending()) return;
        // قفل مطلوب: درج مفتوح لا يبقى بعناوين/عدّادات خلف
        // شاشة القفل ولا يظهر مفتوحاً بعد الفتح (0.6.27).
        if (isLockRequiredNow() && drawerUi != null) drawerUi.close(false);
        if (drawerUi != null) drawerUi.onResume();
        refresh();
        if (pendingLockedIntent != null && !isLockRequiredNow()) {
            Intent pending = pendingLockedIntent;
            pendingLockedIntent = null;
            handleIntent(pending);
        }
        checkFocusPhase();
        handler.postDelayed(phaseChecker, 5000);
        if (SyncManager.isLinked(this)) {
            // 5.0: مزامنة عند العودة للمقدمة إن لزم، مع حالة مرئية.
            SyncManager.syncOnForeground(
                    this,
                    new SyncManager.Callback() {
                        @Override
                        public void onResult(boolean success, String message, int changedCount) {
                            updateSyncStatus();
                            if (success && changedCount > 0) refresh();
                        }
                    });
        }
        firstResume = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(phaseChecker);
        handler.removeCallbacks(pendingSync);
        if (!firstResume && SyncManager.isLinked(this)) {
            SyncManager.flushPendingSync(this);
        }
    }

    /** مزامنة هادئة: تحدّث الواجهة فقط إن تغيّر شيء. */
    private void syncQuietly() {
        if (!SyncManager.isLinked(this)) return;
        SyncManager.syncNowAsync(
                this,
                new SyncManager.Callback() {
                    @Override
                    public void onResult(boolean success, String message, int changedCount) {
                        updateSyncStatus();
                        if (success && changedCount > 0) {
                            refresh();
                            Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    /** بعد أي تغيير محلي: مزامنة مؤجلة قليلاً لتجميع التغييرات المتتالية. */
    private void scheduleSync() {
        updateSyncStatus();
        if (!SyncManager.isLinked(this)) return;
        handler.removeCallbacks(pendingSync);
        handler.postDelayed(pendingSync, 800);
    }

    private void maybeShowFinishedDialog() {
        if (finishedDialogShowing || !FocusStore.isFinishedPending(this)) return;
        int kind = FocusStore.pendingKind(this);
        if (kind != FocusStore.PENDING_FREE_FINISHED
                && kind != FocusStore.PENDING_WORK_FINISHED
                && kind != FocusStore.PENDING_CYCLE_COMPLETED) return;
        finishedDialogShowing = true;
        FocusStore.clearFinishedPending(this);
        final String uuid = FocusStore.taskUuid(this);
        int minutes = Math.max(1, FocusStore.lastCreditedMinutes(this));
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(
                        t(
                                kind == FocusStore.PENDING_CYCLE_COMPLETED
                                        ? "دورة بومودورو مكتملة"
                                        : "انتهت مرحلة التركيز"))
                .setMessage(
                        tf(
                                "أنجزت %s دقيقة تركيز على «%s» وسُجّلت على المهمة.\n"
                                        + "هل أكملت المهمة؟",
                                minutes, FocusStore.taskTitleDisplay(this)))
                .setPositiveButton(
                        t("نعم، إكمال المهمة"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                finishedDialogShowing = false;
                                Task next = null;
                                if (uuid != null) {
                                    Task task = db.getByUuid(uuid);
                                    if (task != null)
                                        next = TaskActions.setDone(MainActivity.this, task, true);
                                    scheduleSync();
                                }
                                refresh();
                                toast(
                                        next != null
                                                ? tf(
                                                        "أُكملت المهمة، وأُنشئت النسخة التالية"
                                                            + " (%s)",
                                                        next.dueDate)
                                                : "أُكملت المهمة — أحسنت");
                            }
                        })
                .setNegativeButton(
                        t("ليس بعد"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                finishedDialogShowing = false;
                                refresh();
                            }
                        })
                .setOnCancelListener(
                        new DialogInterface.OnCancelListener() {
                            @Override
                            public void onCancel(DialogInterface d) {
                                finishedDialogShowing = false;
                            }
                        })
                .show();
    }

    // ---------- بناء الواجهة ----------

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        mainRoot = root;
        root.setBackgroundColor(bg);
        root.setLayoutDirection(layoutDir());

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        if (TabletLogic.twoPane(screenWidthDp())) {
            // لوح/شاشة عريضة: عمود مهام + عمود جانبي ملخص
            LinearLayout panes = new LinearLayout(this);
            panes.setOrientation(LinearLayout.HORIZONTAL);
            panes.setLayoutDirection(layoutDir());
            panes.addView(
                    column,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2f));
            panes.addView(
                    buildTabletSidePane(),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            root.addView(
                    panes,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            root.addView(
                    column,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }

        column.addView(buildHeader());
        // لا صف بحث أسفل الترويسة (0.6.29): الحقل داخل
        // صف الترويسة نفسه بجانب أيقونة البحث.
        column.addView(buildQuickAdd());

        // صف رقائق واحد قابل للتمرير: فلترة + فرز + تصنيفات
        chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setLayoutDirection(layoutDir());
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        // هوامش طرفية داخل الصف نفسه + clipToPadding=false في
        // المساعد الموحّد: أول/آخر رقاقة كاملة دائماً، والبداية
        // من جهة البداية في RTL/LTR لا من منتصف الصف.
        chipsRow.setPadding(dp(12), 0, dp(12), 0);
        chipsScrollView = horizontalScrollRow(chipsRow, 0);
        column.addView(chipsScrollView);

        // شريط التحديد المتعدد
        multiBar = buildMultiBar();
        multiBar.setVisibility(View.GONE);
        column.addView(multiBar);

        // بطاقة التذكيرات الفائتة فوق القائمة وخارج تمريرها
        missedCardContainer = new LinearLayout(this);
        missedCardContainer.setOrientation(LinearLayout.VERTICAL);
        missedCardContainer.setLayoutDirection(layoutDir());
        missedCardContainer.setVisibility(View.GONE);
        LinearLayout.LayoutParams missedLp = lpMatch();
        missedLp.setMargins(dp(12), dp(6), dp(12), dp(2));
        column.addView(missedCardContainer, missedLp);

        // قائمة المهام (حشوة سفلية تكفي الزر العائم فلا يحجب آخر بطاقة)
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        scroll.setClipToPadding(false);
        LinearLayout listWrap = new LinearLayout(this);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.setLayoutDirection(layoutDir());
        DisplayLogic.Settings disp = display();
        // خلوص سفلي فوق الزر العائم فقط (0.6.17): منطقة
        // التمرير تنتهي فوق شريط التنقل المثبّت أصلاً فلا
        // يُحسب ارتفاعه مرة ثانية فراغاً أسفل آخر بطاقة.
        listWrap.setPadding(
                dp(12),
                dp(2),
                dp(12),
                dp(DisplayLogic.listBottomClearanceDp(disp.fabVisible, disp.fabSizeDp)));

        emptyView = text("", 14, muted, false);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(24), dp(32), dp(24), dp(24));
        listWrap.addView(emptyView);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setLayoutDirection(layoutDir());
        listWrap.addView(listContainer);

        scroll.addView(listWrap);
        // حارس التمرير: القائمة بمرساتها والصفوف الأفقية
        // (أيقونات الترويسة/الرقائق) من جذر الشاشة كله.
        scrollKeeper.attach(scroll, listWrap, root);
        column.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        bottomNavView = buildBottomNav("tasks");
        column.addView(bottomNavView, lpMatch());

        // زر إضافة عائم دائري صغير (يفتح الحوار الكامل)
        fabButton = new Button(this);
        fabButton.setText("+");
        fabButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26);
        fabButton.setTextColor(textOn(headerFrom));
        fabButton.setTypeface(appFont(true));
        fabButton.setAllCaps(false);
        fabButton.setIncludeFontPadding(false);
        fabButton.setPadding(0, 0, 0, dp(2));
        fabButton.setMinWidth(0);
        fabButton.setMinimumWidth(0);
        fabButton.setMinHeight(0);
        fabButton.setMinimumHeight(0);
        GradientDrawable fabBg = headerGradient();
        fabBg.setCornerRadius(dp(999));
        fabButton.setBackground(fabBg);
        fabButton.setElevation(dp(6));
        fabButton.setContentDescription(t("إضافة مهمة"));
        fabButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showTaskDialog(null);
                    }
                });
        int fabSize = display().fabSizeDp;
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(dp(fabSize), dp(fabSize));
        fabLp.gravity =
                Gravity.BOTTOM
                        | (display().fabSide == DisplayLogic.FAB_START
                                ? Gravity.START
                                : Gravity.END);
        // المحتوى ينتهي فوق شريط التنقل المثبّت (0.6.17)
        // فالهامش تنفّس فوق الشريط فقط، لا ارتفاعه من جديد.
        fabLp.setMargins(dp(16), dp(16), dp(16), dp(16));
        fabButton.setVisibility(display().fabVisible ? View.VISIBLE : View.GONE);
        root.addView(fabButton, fabLp);

        // شريط التراجع السفلي
        undoBar = buildUndoBar();
        undoBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams undoLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        undoLp.gravity = Gravity.BOTTOM;
        // فوق شريط التنقل المثبّت بتنفّس فقط (0.6.17).
        undoLp.setMargins(dp(12), 0, dp(12), dp(12));
        root.addView(undoBar, undoLp);

        applyInsets(root);
        buildChips();
        updateSyncStatus();
        return root;
    }

    /**
     * مع لوحة المفاتيح: إخفاء القائمة السفلية والزر العائم حتى يبقى حقل الإضافة السريعة والبحث
     * ظاهرين ولا يطفو تنقّل فوق اللوحة؛ تعود فور إغلاقها. الحواف نفسها ترفع المحتوى.
     */
    /** لا تنقّل بالسحب أثناء التحديد المتعدد. */
    @Override
    protected boolean isSwipeNavBlocked() {
        // لا سحب أقسام أثناء التحديد المتعدد ولا والدرج
        // مفتوح/يُسحب (0.6.27): حركته للدرج وحده.
        return selectionMode || (drawerUi != null && drawerUi.isSwipeNavBlocked());
    }

    @Override
    protected void onImeVisibilityChanged(boolean visible) {
        int navVisibility = visible ? View.GONE : View.VISIBLE;
        if (bottomNavView != null) bottomNavView.setVisibility(navVisibility);
        if (fabButton != null) {
            fabButton.setVisibility(!visible && display().fabVisible ? View.VISIBLE : View.GONE);
        }
        if (visible && undoBar != null) undoBar.setVisibility(View.GONE);
    }

    // لمس الدرج الموحّد (0.6.28): DrawerUi يسبق سحب
    // الأقسام عند حافة البداية وحدها ويرسل إلغاءً نظيفاً
    // عند الالتقاط؛ ما عداه يمر لصاحبه حرفياً.
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (drawerUi == null) {
            return super.dispatchTouchEvent(event);
        }
        return drawerUi.dispatchTouchEvent(
                event,
                new DrawerUi.TouchFallback() {
                    @Override
                    public boolean dispatch(MotionEvent ev) {
                        return dispatchToBase(ev);
                    }
                });
    }

    private boolean dispatchToBase(MotionEvent event) {
        return super.dispatchTouchEvent(event);
    }

    /** زر الرجوع: الدرج ثم البحث العلوي ثم مغادرة الشاشة. */
    @Override
    public void onBackPressed() {
        String action =
                TopSearchLogic.backAction(
                        drawerUi != null && drawerUi.isVisibleOrDragging(),
                        topSearchUi != null && topSearchUi.isExpanded());
        if ("drawer".equals(action) && drawerUi.handleBackPressed()) return;
        if ("search".equals(action) && topSearchUi.handleBackPressed()) return;
        super.onBackPressed();
    }

    /**
     * تدوير/تغيّر حجم دون إعادة إنشاء: عرض اللوحة يعاد حسابه لعرض الشاشة الجديد وكسر الفتح يبقى كما
     * هو، فلا لوحة بعرض وضع سابق ولا قفزة فتح/إغلاق.
     */
    private boolean lastTwoPane;

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (drawerUi != null) {
            drawerUi.onConfigurationChanged(newConfig);
        }
        boolean nowTwoPane = TabletLogic.twoPane(screenWidthDp());
        if (nowTwoPane != lastTwoPane) {
            lastTwoPane = nowTwoPane;
            setContentView(buildUi());
            refresh();
        }
    }

    /** عمود جانبي للألواح: ملخص اليوم واختصارات. */
    private View buildTabletSidePane() {
        lastTwoPane = true;
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setLayoutDirection(layoutDir());
        side.setPadding(dp(16), dp(16), dp(16), dp(16));
        side.addView(text(t("مهامي"), 22, ink, true));
        side.addView(text(t("اليوم"), 16, muted, false), lpMatchTop(12));
        Button focus = secondaryButton(t("التركيز"), teal);
        focus.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(MainActivity.this, FocusActivity.class));
                    }
                });
        side.addView(focus, lpMatchTop(16));
        Button assistant = secondaryButton(t("الذكاء الاصطناعي"), indigo);
        assistant.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(MainActivity.this, AssistantActivity.class));
                    }
                });
        side.addView(assistant, lpMatchTop(8));
        scroll.addView(side);
        return scroll;
    }

    @Override
    protected void onDestroy() {
        if (drawerUi != null) drawerUi.detach();
        super.onDestroy();
    }

    /**
     * ترويسة خفيفة: قائمة | عنوان أو حقل بحث بوزن 1 (مسح متراكب) | ميكروفون | إغلاق | 🔍 (0.6.29).
     * العنوان يختفي عند فتح البحث ويعود عند إغلاقه بكل المسارات، وارتفاع الصف ثابت فلا قفز.
     */
    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        boolean compactHeader = display().headerCompact;
        CardStyleUi.applyHeaderPadding(this, header, compactHeader);
        header.setMinimumHeight(
                dp(
                        TopSearchUi.ROW_HEIGHT_DP
                                + CardStyleLogic.headerPadTopDp(compactHeader)
                                + CardStyleLogic.headerPadBottomDp(compactHeader)));
        header.setBackground(headerGradient());

        // زر القائمة الجانبية عند جهة البداية (يميناً RTL
        // ويساراً LTR بحسب اتجاه الصف نفسه): طريق مضمون
        // للدرج بجانب سحب الحافة.
        header.addView(drawerUi.menuButton(Color.WHITE));

        TextView title =
                text("مهامي", CardStyleLogic.headerTitleSp(compactHeader), Color.WHITE, true);
        // العنوان وحده في الصف مع زرين: لا يُسحق ولا يُقصّ
        // مهما كبر الخط؛ سطرا عدّادات/مزامنة وشارة تجريبي
        // والأزرار الخمسة انتقلت للقائمة الجانبية
        // (DrawerLogic.HEADER_MOVED_TO) دون فقدان وظيفة.
        title.setSingleLine(true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(2));
        header.addView(title, titleLp);
        topSearchUi.bindTitle(title);

        // حقل البحث ملاصقاً لأيقونة 🔍 داخل الصف نفسه:
        // مطوياً GONE والعنوان ظاهر، مفتوحاً العكس.
        View searchView = topSearchUi.view();
        if (searchView.getParent() instanceof ViewGroup) {
            ((ViewGroup) searchView.getParent()).removeView(searchView);
        }
        header.addView(searchView, topSearchUi.layoutParams());
        header.addView(topSearchUi.searchButton(Color.WHITE));
        return header;
    }

    private void updateSyncStatus() {
        StringBuilder sb = new StringBuilder();
        if (SyncManager.isLinked(this)) {
            sb.append(t("المزامنة مربوطة"));
            long last = AppPrefs.lastSyncAt(this);
            sb.append(" • ")
                    .append(
                            last > 0
                                    ? t("مزامنة")
                                            + " "
                                            + MainTaskFormat.relativeTime(
                                                    last, System.currentTimeMillis(), lang)
                                    : t("بلا مزامنة بعد"));
            if (AppPrefs.syncPending(this)) {
                sb.append(" • ").append(t("بانتظار الرفع"));
            }
            String error = AppPrefs.lastSyncError(this);
            if (error != null && !error.trim().isEmpty()) {
                String shortError = error.trim();
                if (shortError.length() > 40) shortError = shortError.substring(0, 40) + "…";
                sb.append(" • ").append(tf("خطأ: %s", shortError));
            }
        } else {
            sb.append(t("مزامنة المهام غير مربوطة — اضغط 🔗"));
        }
        syncText = sb.toString();
        if (drawerUi != null && drawerUi.isVisibleOrDragging()) {
            drawerUi.refresh();
        }
    }

    /**
     * عرض اليوم/الوارد من الدرج في القائمة نفسها: بحث وتصنيف فارغان صراحة حتى يطابق المعروض عدّاد
     * الدرج، وموضع تمرير القائمة يبقى كما في رقائق الفلترة.
     */
    private void showDrawerListFilter(int filter, boolean inbox) {
        inboxMode = inbox;
        currentFilter = filter;
        selectedCategory = "";
        if (topSearchUi != null) topSearchUi.close();
        searchText = "";
        buildChips();
        refreshList();
    }

    private View buildQuickAdd() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), 0);

        quickAddField = new EditText(this);
        if (!quickAddDraft.isEmpty()) {
            quickAddField.setText(quickAddDraft);
            quickAddField.setSelection(quickAddDraft.length());
        }
        quickAddField.setHint(t("إضافة سريعة… اجتماع بكرة 5"));
        quickAddField.setSingleLine(true);
        quickAddField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        quickAddField.setTextSize(15);
        quickAddField.setTypeface(appFont(false));
        quickAddField.setTextColor(ink);
        quickAddField.setHintTextColor(muted);
        quickAddField.setLayoutDirection(layoutDir());
        quickAddField.setTextDirection(textDir());
        quickAddField.setIncludeFontPadding(false);
        quickAddField.setMinHeight(dp(48));
        quickAddField.setPadding(dp(14), dp(10), dp(14), dp(10));
        quickAddField.setBackground(roundedBorder(surface, teal, DisplayLogic.RADIUS_CONTROL, 2));
        quickAddField.setOnEditorActionListener(
                new TextView.OnEditorActionListener() {
                    @Override
                    public boolean onEditorAction(
                            TextView v, int actionId, android.view.KeyEvent event) {
                        if (actionId == EditorInfo.IME_ACTION_DONE) {
                            submitQuickAdd();
                            return true;
                        }
                        return false;
                    }
                });
        row.addView(
                quickAddField,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button micButton = speechMicButton(quickAddField, SpeechInputLogic.TARGET_TASK);
        LinearLayout.LayoutParams micLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        micLp.setMarginStart(dp(8));
        row.addView(micButton, micLp);

        Button addButton = new Button(this);
        addButton.setText("+");
        addButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        addButton.setTextColor(textOn(teal));
        addButton.setTypeface(appFont(true));
        addButton.setAllCaps(false);
        addButton.setIncludeFontPadding(false);
        addButton.setPadding(0, 0, 0, dp(2));
        addButton.setMinWidth(0);
        addButton.setMinimumWidth(0);
        addButton.setMinHeight(0);
        addButton.setMinimumHeight(0);
        addButton.setBackground(rounded(teal, DisplayLogic.RADIUS_CONTROL));
        addButton.setContentDescription(t("إضافة"));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        addLp.setMarginStart(dp(8));
        addButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        submitQuickAdd();
                    }
                });
        row.addView(addButton, addLp);
        return row;
    }

    /** إضافة صوتية (زر/ودجت): إدراج للمراجعة لا إضافة تلقائية. */
    private void startVoiceInput() {
        startSpeechInput(quickAddField, SpeechInputLogic.TARGET_TASK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ATTACHMENT) {
            if (resultCode == RESULT_OK
                    && data != null
                    && data.getData() != null
                    && pendingAttachmentTaskUuid != null) {
                attachFile(pendingAttachmentTaskUuid, data.getData());
            }
            pendingAttachmentTaskUuid = null;
            return;
        }
        // نتيجة الكلام (إضافة/بحث) تُدرج في حقلها للمراجعة.
        handleSpeechResult(requestCode, resultCode, data);
    }

    private void submitQuickAdd() {
        String raw = quickAddField.getText().toString().trim();
        if (raw.isEmpty()) {
            quickAddField.setError(t("اكتب مهمة أولاً"));
            quickAddField.requestFocus();
            return;
        }
        final QuickAddParser.Result result =
                QuickAddParser.parse(raw, System.currentTimeMillis(), lang);
        if (result.uncertain) {
            showQuickPreview(result);
        } else {
            saveParsedTask(result);
        }
    }

    /** معاينة عند الغموض: ملخص المستخرج مع حفظ مباشر أو فتح الحوار الكامل مملوءاً. */
    private void showQuickPreview(final QuickAddParser.Result result) {
        StringBuilder sb = new StringBuilder();
        sb.append("«").append(result.task.title).append("»");
        for (String line : result.understood) {
            sb.append("\n• ").append(line);
        }
        if (result.uncertainty != null) {
            sb.append("\n\n⚠ ").append(result.uncertainty);
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("معاينة الإضافة السريعة"))
                .setMessage(sb.toString())
                .setPositiveButton(
                        t("حفظ كما هو"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                saveParsedTask(result);
                            }
                        })
                .setNeutralButton(
                        t("تعديل"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                showTaskDialog(null, result.task, null);
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void saveParsedTask(QuickAddParser.Result result) {
        Task task = result.task;
        db.insert(task);
        ReminderScheduler.schedule(this, task);
        TaskActions.afterLocalChange(this);
        scheduleSync();
        quickAddField.setText("");
        StringBuilder sb = new StringBuilder();
        sb.append(tf("أُضيفت: %s", task.title));
        if (!result.understood.isEmpty()) {
            sb.append("\n");
            for (int i = 0; i < result.understood.size(); i++) {
                if (i > 0) sb.append(" • ");
                sb.append(result.understood.get(i));
            }
        }
        Toast.makeText(this, sb.toString(), Toast.LENGTH_LONG).show();
        refresh();
    }

    // ---------- رقائق وفرز ----------

    private void addChip(View chip) {
        // ارتفاع حر (الرقاقة نفسها minHeight 48): الارتفاع
        // الثابت 48 كان يقصّ أعلى/أسفل الحروف عند خط كبير.
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        chipsRow.addView(chip, lp);
    }

    private CategoryIconView categoryIconView(int kind, String name, int sizeDp) {
        CategoryIconView icon = new CategoryIconView(this);
        icon.setStyle(CategoryIconLogic.resolve(kind, name, iconStyles), surface);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return icon;
    }

    /**
     * رقاقة تصنيف (أيقونة + اسم) بتناسق تلقائي (0.6.32): حشوات نسبية الاتجاه تتجاوز انكماش الإطار
     * بخلوص يتناسب مع الخط الفعّال واللغة، فلا يدخل اسم/أيقونة في الإطار بأي لغة أو خط نظام أو طول
     * اسم؛ الاسم الطويل يُصغَّر خطه بحدّ ثم يُقصّ بنقاط، واسمه الكامل في وصف الوصول والتلميح والضغط
     * المطول.
     */
    private View categoryChip(final String category, boolean selected) {
        float scale = effectiveFontScale();
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setLayoutDirection(layoutDir());
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(dp(CategoryIconLogic.chipMinHeightDp(true, scale, lang)));
        int padV = dp(CategoryIconLogic.chipPadVDp(scale, lang));
        chip.setPaddingRelative(
                dp(CategoryIconLogic.chipPadStartDp(true)), padV,
                dp(CategoryIconLogic.chipPadEndDp()), padV);
        GradientDrawable bgd = selected ? rounded(teal, 999) : roundedBorder(surface, border, 999);
        chip.setBackground(
                new android.graphics.drawable.InsetDrawable(
                        bgd,
                        0,
                        dp(CategoryIconLogic.CHIP_FRAME_INSET_V_DP),
                        0,
                        dp(CategoryIconLogic.CHIP_FRAME_INSET_V_DP)));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setContentDescription(t(category));
        chip.setTooltipText(t(category));
        chip.setOnLongClickListener(
                new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        haptic(v);
                        Toast.makeText(MainActivity.this, t(category), Toast.LENGTH_LONG).show();
                        return true;
                    }
                });
        CategoryIconView icon =
                categoryIconView(
                        CategoryIconLogic.KIND_CATEGORY,
                        category,
                        CategoryIconLogic.rowIconDp(24, scale));
        icon.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
        chip.addView(icon);
        TextView label =
                text(
                        category,
                        CategoryIconLogic.CHIP_TEXT_SP,
                        selected ? textOn(teal) : ink,
                        selected);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        applyTextDefaults(label, DisplayLogic.TEXT_LABEL);
        applyLabelAutoSize(label, CategoryIconLogic.CHIP_TEXT_SP * UiPrefs.fontScale(this));
        label.setMaxWidth(dp(CategoryIconLogic.chipLabelMaxWidthDp(screenWidthDp(), true, scale)));
        LinearLayout.LayoutParams labelLp = lpWrap();
        labelLp.setMarginStart(dp(CategoryIconLogic.iconLabelGapDp(scale)));
        chip.addView(label, labelLp);
        return chip;
    }

    /**
     * شارة أيقونة+اسم مضغوطة في سطر واحد، أو null بلا اسم. تناسق تلقائي (0.6.32): أيقونة وارتفاع صف
     * وفجوة تكبر بحدّ مع الخط الفعّال، واسم بعرض موزون داخل البطاقة يُصغَّر خطه بحدّ ثم يُقصّ
     * بنقاط، واسمه الكامل في وصف وصول الصف وتلميحه — فلا يخرج نص/شكل عن البطاقة بأي لغة/خط/طول اسم،
     * ولا يسرق الصف ضغط البطاقة المطول.
     */
    private View taskBadgeRow(Task task, boolean grid) {
        String name = CategoryIconLogic.badgeName(task);
        if (name.isEmpty()) return null;
        int kind = CategoryIconLogic.badgeKind(task);
        CategoryIconLogic.Resolved resolved = CategoryIconLogic.resolve(kind, name, iconStyles);
        float scale = effectiveFontScale();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(CategoryIconLogic.badgeMinHeightDp(grid, scale, lang)));
        CategoryIconView icon = new CategoryIconView(this);
        icon.setStyle(resolved, surface);
        icon.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
        int iconDp = CategoryIconLogic.rowIconDp(grid ? 22 : 24, scale);
        row.addView(icon, new LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)));
        String displayName = kind == CategoryIconLogic.KIND_CATEGORY ? t(name) : name;
        TextView label =
                text(
                        displayName,
                        CategoryIconLogic.BADGE_TEXT_SP,
                        CategoryIconLogic.readableInkArgb(resolved.colorArgb, surface),
                        true);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        applyTextDefaults(label, DisplayLogic.TEXT_LABEL);
        applyLabelAutoSize(label, CategoryIconLogic.BADGE_TEXT_SP * UiPrefs.fontScale(this));
        LinearLayout.LayoutParams labelLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.setMarginStart(dp(CategoryIconLogic.iconLabelGapDp(scale)));
        row.addView(label, labelLp);
        String fullName =
                (kind == CategoryIconLogic.KIND_PROJECT ? t("مشروع") : t("تصنيف"))
                        + ": "
                        + displayName;
        row.setContentDescription(fullName);
        row.setTooltipText(fullName);
        LinearLayout.LayoutParams rowLp = lpMatch();
        rowLp.topMargin = dp(4);
        row.setLayoutParams(rowLp);
        return row;
    }

    /** ملخص خطوات/مرفقات فقط؛ الاسم في شارة الأيقونة. */
    private View taskSummaryRow(Task task, boolean grid, boolean detailed) {
        TextView summary = CardStyleUi.summaryLine(this, task, false, false, grid);
        View badge = taskBadgeRow(task, grid);
        if (summary == null && badge == null) return null;
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        if (badge != null) column.addView(badge);
        if (summary != null) column.addView(summary);
        if (detailed) {
            ProgressBar track = CardStyleUi.stepsTrack(this, task);
            if (track != null) column.addView(track);
        }
        return column;
    }

    /** مضيف مرفقات مهمة: حذف بتراجع، و«+N» يفتح المحرر. */
    private AttachmentUi.Host attachmentHost(final Task task) {
        return new AttachmentUi.Host() {
            @Override
            public void onDeleteConfirmed(TaskDb.Attachment att) {
                deleteAttachmentWithUndo(att);
            }

            @Override
            public void onOverflow() {
                if (task != null) showTaskDialog(task);
            }
        };
    }

    /**
     * شريط بلاطات مرفقات بطاقة (0.6.34): مصغرات صور وأيقونات أنواع بمقاس ثابت، نقرها يفتح العارض/
     * عارض النظام دون فتح المحرر، وفي التحديد المتعدد لا تستقبل النقر فيبقى للبطاقة. null بلا
     * مرفقات محلية (أسماء مزامنة فقط تبقى في سطر الملخص).
     */
    private View cardAttachmentStrip(Task task, int tileDp, int maxTiles) {
        if (task == null || task.uuid == null) return null;
        List<TaskDb.Attachment> atts = cardAttachments.get(task.uuid);
        if (atts == null || atts.isEmpty()) return null;
        return AttachmentUi.cardStrip(
                this, atts, tileDp, maxTiles, !selectionMode, attachmentHost(task));
    }

    /**
     * حذف مرفق مؤكد مع تراجع (0.6.34): يُحذف الصف فوراً ويُنقل الملف لاسم مهملات مؤقت، فالتراجع
     * يعيد الصف والملف كما كانا، وانقضاء المهلة يحذف الملف نهائياً. يظهر التراجع في شريط القائمة
     * وصفاً داخل محرر المهمة إن كان مفتوحاً (الشريط خلف الحوار).
     */
    private void deleteAttachmentWithUndo(final TaskDb.Attachment att) {
        final File file = AttachmentUi.fileOf(att);
        final File trash =
                file == null ? null : new File(file.getParentFile(), ".trash_" + file.getName());
        final boolean moved =
                file != null && file.isFile() && trash != null && file.renameTo(trash);
        AttachmentThumbs.evict(file);
        db.deleteAttachment(att.id, att.taskUuid);
        TaskActions.afterLocalChange(this);
        scheduleSync();
        refresh();
        if (editorAttachmentsRender != null
                && att.taskUuid != null
                && att.taskUuid.equals(editorAttachmentsTaskUuid)) {
            editorAttachmentsRender.run();
        }
        final boolean[] settled = {false};
        final Runnable undo =
                new Runnable() {
                    @Override
                    public void run() {
                        if (settled[0]) return;
                        settled[0] = true;
                        pendingAttachmentUndo = null;
                        pendingAttachmentUndoLabel = null;
                        if (moved && trash != null && file != null) {
                            //noinspection ResultOfMethodCallIgnored
                            trash.renameTo(file);
                        }
                        db.restoreAttachment(att);
                        TaskActions.afterLocalChange(MainActivity.this);
                        scheduleSync();
                        refresh();
                        if (editorAttachmentsRender != null
                                && att.taskUuid != null
                                && att.taskUuid.equals(editorAttachmentsTaskUuid)) {
                            editorAttachmentsRender.run();
                        }
                        toast("استُعيد المرفق");
                    }
                };
        pendingAttachmentUndo = undo;
        pendingAttachmentUndoLabel = tf("حُذف المرفق «%s»", att.name);
        if (editorAttachmentsRender != null
                && att.taskUuid != null
                && att.taskUuid.equals(editorAttachmentsTaskUuid)) {
            editorAttachmentsRender.run();
        }
        showUndo(pendingAttachmentUndoLabel, undo, 8000);
        handler.postDelayed(
                new Runnable() {
                    @Override
                    public void run() {
                        if (settled[0]) return;
                        settled[0] = true;
                        if (pendingAttachmentUndo == undo) {
                            pendingAttachmentUndo = null;
                            pendingAttachmentUndoLabel = null;
                            if (editorAttachmentsRender != null) {
                                editorAttachmentsRender.run();
                            }
                        }
                        if (moved && trash != null) {
                            //noinspection ResultOfMethodCallIgnored
                            trash.delete();
                        }
                    }
                },
                8500);
    }

    /**
     * صف رقائق واحد مضغوط (0.6.27): «الكل/اليوم/القادمة/ المكتملة» ثم «فرز: ذكي» مباشرة، وبعدهما
     * العرض والتصنيفات في الصف القابل للتمرير نفسه بلا صف ثانٍ. في عرض الوارد لا رقاقة فلتر محددة
     * (عرض مشتق من الدرج)، وضغط أي رقاقة يخرج منه لفلترها.
     */
    private void buildChips() {
        if (chipsRow == null) return;
        // حفظ موضع التمرير كبعد عن البداية (يعمل RTL وLTR)،
        // وأول بناء يبدأ من أول رقاقة لا من منتصف الصف.
        final int scrollX = chipsScrollView != null ? chipsScrollView.getScrollX() : 0;
        final boolean firstBuild = !chipsScrolledToStart;
        chipsScrolledToStart = true;
        chipsRow.removeAllViews();
        for (int i = 0; i < FILTER_LABELS.length; i++) {
            final int filter = i;
            TextView chip =
                    MainSections.chip(this, FILTER_LABELS[i], i == currentFilter && !inboxMode);
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            inboxMode = false;
                            currentFilter = filter;
                            buildChips();
                            refreshList();
                        }
                    });
            addChip(chip);
        }

        chipsRow.addView(MainSections.chipDivider(this));
        sortChip = MainSections.chip(this, "", false);
        sortChip.setTextColor(teal);
        sortChip.setTypeface(appFont(true));
        sortChip.setContentDescription(t("فرز"));
        sortChip.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showSortDialog();
                    }
                });
        addChip(sortChip);
        updateSortButton();

        // طريقة عرض مهامي (6.6-beta): محفوظة محلياً، من داخل الشاشة
        TextView viewChip = MainSections.chip(this, "", false);
        viewChip.setTextColor(teal);
        viewChip.setTypeface(appFont(true));
        viewChip.setText(
                tf(
                        "%s: %s ▾",
                        t("العرض"),
                        t(BackgroundLogic.TASKS_VIEW_NAMES_AR[UiPrefs.tasksView(this)])));
        viewChip.setContentDescription(t("طريقة عرض المهام"));
        viewChip.setTooltipText(viewChip.getText());
        viewChip.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showViewModeDialog(
                                "طريقة عرض المهام",
                                BackgroundLogic.TASKS_VIEW_NAMES_AR,
                                UiPrefs.tasksView(MainActivity.this),
                                new ViewModeChoice() {
                                    @Override
                                    public void onChosen(int index) {
                                        UiPrefs.setTasksView(MainActivity.this, index);
                                        buildChips();
                                        refreshList();
                                    }
                                });
                    }
                });
        addChip(viewChip);

        chipsRow.addView(MainSections.chipDivider(this));
        List<String> categories = db.categories();
        if (!selectedCategory.isEmpty() && !categories.contains(selectedCategory)) {
            selectedCategory = "";
        }
        TextView all = MainSections.chip(this, "كل التصنيفات", selectedCategory.isEmpty());
        all.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        selectedCategory = "";
                        buildChips();
                        refreshList();
                    }
                });
        addChip(all);
        for (final String category : categories) {
            View chip = categoryChip(category, category.equals(selectedCategory));
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            selectedCategory = category.equals(selectedCategory) ? "" : category;
                            buildChips();
                            refreshList();
                        }
                    });
            addChip(chip);
        }
        if (chipsScrollView != null) {
            if (firstBuild) {
                scrollToRowStart(chipsScrollView);
            } else if (scrollX > 0) {
                // استعادة قبل الرسم فلا انزلاق رقائق (6.12)
                final HorizontalScrollView target = chipsScrollView;
                target.getViewTreeObserver()
                        .addOnPreDrawListener(
                                new android.view.ViewTreeObserver.OnPreDrawListener() {
                                    @Override
                                    public boolean onPreDraw() {
                                        target.getViewTreeObserver().removeOnPreDrawListener(this);
                                        target.scrollTo(scrollX, 0);
                                        return true;
                                    }
                                });
            }
        }
    }

    /** التصنيفات جزء من صف الرقائق الواحد؛ إعادة بنائه تكفي. */
    private void buildCategoryChips() {
        buildChips();
    }

    private void updateSortButton() {
        if (sortChip == null) return;
        int mode = Math.max(0, Math.min(SORT_LABELS.length - 1, sortMode));
        sortChip.setText(tf("%s: %s ▾", t("فرز"), t(SORT_LABELS[mode])));
        sortChip.setTooltipText(sortChip.getText());
    }

    private void showSortDialog() {
        String[] labels = new String[SORT_LABELS.length];
        for (int i = 0; i < SORT_LABELS.length; i++) labels[i] = t(SORT_LABELS[i]);
        final AlertDialog dialog =
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("فرز"))
                        .setSingleChoiceItems(
                                labels,
                                sortMode,
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int which) {
                                        sortMode = which;
                                        AppPrefs.setSortMode(MainActivity.this, which);
                                        updateSortButton();
                                        d.dismiss();
                                        refreshList();
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null)
                        .create();
        dialog.show();
    }

    // ---------- عرض البيانات ----------

    private String todayString() {
        return MainTaskFormat.todayString(System.currentTimeMillis());
    }

    private String tomorrowString() {
        return MainTaskFormat.tomorrowString(System.currentTimeMillis());
    }

    private void refresh() {
        if (listContainer == null) return;
        iconStyles = AgentStore.iconStyles(this);
        int[] counts = db.counts(todayString());
        countersText = MainTaskFormat.countersText(counts, lang);
        updateSyncStatus();
        buildCategoryChips();
        refreshMissedCard();
        refreshList();
        updateMultiBar();
    }

    /**
     * بطاقة فوات التذكير: تكشف الفائت (عتبة 15 دقيقة، MissedReminderLogic) وتعرض كل فائت بموعدها
     * الأصلي مع إعادة جدولة (بعد ساعة/غداً صباحاً) أو تجاهل لا يعود بعده. مخفية تماماً ما دام قفل
     * التطبيق مطلوباً فلا عناوين قبل الفتح. إعادة البناء فقط عند تغيّر المحتوى (توقيع) فلا وميض ولا
     * فقدان تركيز مع كل refresh، وهي خارج تمرير القائمة فلا قفز بموضعه عند ظهورها/زوالها.
     */
    private void refreshMissedCard() {
        if (missedCardContainer == null) return;
        if (isLockRequiredNow()) {
            missedCardContainer.setVisibility(View.GONE);
            missedSignature = "locked";
            return;
        }
        List<Task> pending;
        try {
            pending = MissedReminders.detectPending(this);
        } catch (Exception ignored) {
            pending = new ArrayList<>();
        }
        StringBuilder sig = new StringBuilder(lang);
        for (Task t : pending) {
            sig.append('|')
                    .append(t.uuid)
                    .append('@')
                    .append(t.reminderAt)
                    .append(':')
                    .append(String.valueOf(t.title).hashCode());
        }
        if (sig.toString().equals(missedSignature)) return;
        missedSignature = sig.toString();
        missedCardContainer.removeAllViews();
        if (pending.isEmpty()) {
            missedCardContainer.setVisibility(View.GONE);
            return;
        }
        missedCardContainer.setVisibility(View.VISIBLE);
        LinearLayout card = card();
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(tf("تذكيرات فائتة (%s)", pending.size()), 15.5f, amber, true);
        header.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button dismissAll = missedActionButton("تجاهل الكل");
        dismissAll.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        MissedReminders.dismissAll(MainActivity.this);
                        missedSignature = "";
                        refresh();
                        toast("تم تجاهل التذكيرات الفائتة");
                    }
                });
        header.addView(dismissAll, lpWrap());
        card.addView(header, lpMatch());
        TextView subtitle =
                text(
                        "فات موعد هذه التذكيرات ولم تصل في وقتها. أعد جدولتها أو تجاهلها.",
                        13,
                        muted,
                        false);
        card.addView(subtitle, lpMatchTop(2));

        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setLayoutDirection(layoutDir());
        for (Task task : pending) rows.addView(buildMissedRow(task));
        if (pending.size() > 3) {
            // سقف ارتفاع بتمرير داخلي: البطاقة لا تبتلع الشاشة
            // مهما كثر الفائت، والقائمة تحتها تبقى قابلة للعمل.
            ScrollView inner = new ScrollView(this);
            inner.setLayoutDirection(layoutDir());
            inner.addView(rows);
            card.addView(
                    inner,
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(264)));
        } else {
            card.addView(rows, lpMatch());
        }
        missedCardContainer.addView(card, lpMatch());
    }

    /** صف فائت واحد: العنوان والموعد الأصلي وخيارات القرار. */
    private View buildMissedRow(final Task task) {
        final String uuid = task.uuid;
        final long originalAt = task.reminderAt;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setLayoutDirection(layoutDir());
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        TextView title = text(task.title, 14.5f, ink, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(title, lpMatch());
        TextView when =
                text(
                        tf("كان موعده %s", MissedReminders.formatOriginal(this, originalAt)),
                        12.5f,
                        amber,
                        true);
        row.addView(when, lpMatchTop(2));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(layoutDir());
        Button afterHour = missedActionButton("بعد ساعة");
        afterHour.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        boolean ok =
                                MissedReminders.reschedule(
                                        MainActivity.this,
                                        uuid,
                                        originalAt,
                                        MissedReminderLogic.rescheduleAfterOneHour(
                                                System.currentTimeMillis()));
                        missedSignature = "";
                        scheduleSync();
                        refresh();
                        if (ok) toast("أُعيدت جدولة التذكير");
                    }
                });
        Button tomorrow = missedActionButton("غداً صباحاً");
        tomorrow.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        boolean ok =
                                MissedReminders.reschedule(
                                        MainActivity.this,
                                        uuid,
                                        originalAt,
                                        MissedReminderLogic.tomorrowMorning(
                                                System.currentTimeMillis(), TimeZone.getDefault()));
                        missedSignature = "";
                        scheduleSync();
                        refresh();
                        if (ok) toast("أُعيدت جدولة التذكير");
                    }
                });
        Button dismiss = missedActionButton("تجاهل");
        dismiss.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        MissedReminders.dismiss(MainActivity.this, uuid, originalAt);
                        missedSignature = "";
                        refresh();
                        toast("تم تجاهل التذكير الفائت");
                    }
                });
        actions.addView(
                afterHour,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams midLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        midLp.setMarginStart(dp(6));
        actions.addView(tomorrow, midLp);
        LinearLayout.LayoutParams endLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        endLp.setMarginStart(dp(6));
        actions.addView(dismiss, endLp);
        row.addView(actions, lpMatchTop(6));
        LinearLayout.LayoutParams rowLp = lpMatch();
        rowLp.topMargin = dp(8);
        row.setLayoutParams(rowLp);
        return row;
    }

    /** زر قرار مضغوط للبطاقة: هدف لمس 48dp ونص يلتف لا يُقصّ. */
    private Button missedActionButton(String label) {
        Button b = secondaryButton(label, teal);
        b.setTextSize(13.5f * UiPrefs.fontScale(this));
        b.setPadding(dp(6), dp(6), dp(6), dp(6));
        return b;
    }

    private void refreshList() {
        if (listContainer == null) return;
        List<Task> tasks =
                db.query(
                        currentFilter,
                        searchText,
                        todayString(),
                        tomorrowString(),
                        selectedCategory.isEmpty() ? null : selectedCategory,
                        sortMode);
        if (inboxMode) {
            // صندوق الوارد (0.6.27): نفس شرط عدّاد الدرج
            // حرفياً (DrawerLogic.isInboxTask) فوق نتيجة
            // الاستعلام القائم، فالمعروض يطابق العدّاد.
            List<Task> inbox = new ArrayList<>();
            for (Task task : tasks) {
                if (DrawerLogic.isInboxTask(task.done, task.deleted, task.project, task.dueDate)) {
                    inbox.add(task);
                }
            }
            tasks = inbox;
        }
        currentTasks = tasks;
        // بلاطات مرفقات البطاقات (0.6.34): استعلام مجمع
        // واحد للمهام ذات المرفقات فقط، قبل بناء البطاقات.
        List<String> withAttachments = new ArrayList<>();
        for (Task task : tasks) {
            if (task.attachmentNames != null
                    && !task.attachmentNames.trim().isEmpty()
                    && task.uuid != null) {
                withAttachments.add(task.uuid);
            }
        }
        cardAttachments =
                withAttachments.isEmpty()
                        ? new java.util.HashMap<String, List<TaskDb.Attachment>>()
                        : db.attachmentsForTasks(withAttachments);
        listContainer.removeAllViews();

        if (tasks.isEmpty()) {
            emptyView.setVisibility(View.VISIBLE);
            emptyView.setText(
                    inboxMode && searchText.trim().isEmpty() && selectedCategory.isEmpty()
                            ? t("صندوق الوارد فارغ.\nكل مهامك منظمة بمشروع أو موعد.")
                            : MainTaskFormat.emptyListText(
                                    searchText,
                                    selectedCategory,
                                    currentFilter == TaskDb.FILTER_TODAY,
                                    currentFilter == TaskDb.FILTER_DONE,
                                    currentFilter == TaskDb.FILTER_UPCOMING,
                                    lang));
        } else {
            emptyView.setVisibility(View.GONE);
            int viewMode = UiPrefs.tasksView(this);
            if (viewMode == BackgroundLogic.TASKS_GRID) {
                buildGrid(tasks);
            } else if (viewMode == BackgroundLogic.TASKS_GROUP_PROJECT
                    || viewMode == BackgroundLogic.TASKS_GROUP_PRIORITY) {
                buildGrouped(tasks, viewMode == BackgroundLogic.TASKS_GROUP_PROJECT);
            } else {
                boolean compact = viewMode == BackgroundLogic.TASKS_COMPACT;
                boolean first = true;
                for (Task task : tasks) {
                    listContainer.addView(
                            wrapSwipe(buildTaskCard(task, !compact, compact), task),
                            CardStyleUi.cardGapLp(this, first));
                    first = false;
                }
            }
        }
    }

    /** شبكة مضغوطة: عمودان إن اتسعا للخط، وإلا عمود واحد. */
    private void buildGrid(List<Task> tasks) {
        int columns = BackgroundLogic.gridColumns(screenWidthDp(), effectiveFontScale());
        for (int i = 0; i < tasks.size(); i += columns) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(layoutDir());
            row.setGravity(Gravity.TOP);
            for (int col = 0; col < columns; col++) {
                int index = i + col;
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col > 0) lp.setMarginStart(dp(8));
                if (index < tasks.size()) {
                    row.addView(buildGridCard(tasks.get(index)), lp);
                } else {
                    // خلية فارغة تحفظ عرض العمود الأخير متناسقاً
                    row.addView(new View(this), lp);
                }
            }
            LinearLayout.LayoutParams rowLp = lpMatch();
            if (i > 0) rowLp.topMargin = dp(8);
            listContainer.addView(row, rowLp);
        }
    }

    /** بطاقة شبكة عمودية مدمجة (بلا سحب؛ الضغط يفتح التعديل). */
    private View buildGridCard(final Task task) {
        boolean selected = selectionMode && selectedUuids.contains(task.uuid);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(layoutDir());
        CardStyleUi.applyGridCardPadding(this, card);
        card.setBackground(CardStyleUi.cardBackground(this, selected));
        applyCardElevation(card);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(layoutDir());
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        CheckBox check = new CheckBox(this);
        check.setChecked(task.done);
        check.setEnabled(!selectionMode);
        check.setButtonTintList(ColorStateList.valueOf(teal));
        check.setMinHeight(dp(48));
        check.setMinWidth(dp(40));
        check.setPadding(dp(2), dp(2), dp(2), dp(2));
        check.setContentDescription(t(task.done ? "إلغاء إكمال المهمة" : "تعليم المهمة كمكتملة"));
        check.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean isChecked) {
                        if (selectionMode) return;
                        haptic(b);
                        TaskActions.setDone(MainActivity.this, task, isChecked);
                        scheduleSync();
                        toast(isChecked ? "أحسنت، أُكملت المهمة" : "أُعيدت المهمة إلى القائمة");
                        refresh();
                    }
                });
        topRow.addView(check);
        if (selectionMode) {
            TextView indicator = text(selected ? "☑" : "☐", 16, selected ? teal : muted, true);
            indicator.setPadding(dp(2), dp(2), dp(4), dp(2));
            topRow.addView(indicator, lpWrap());
        }
        if (task.priority != 1) {
            TextView priority =
                    text(
                            "● " + t(PRIORITY_LABELS[task.priority]),
                            11.5f,
                            MainSections.priorityColor(this, task.priority),
                            true);
            priority.setSingleLine(true);
            topRow.addView(priority, lpWrap());
        }
        card.addView(topRow, lpMatch());

        TextView titleView = text(task.title, 14.5f, task.done ? muted : ink, true);
        titleView.setMaxLines(3);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        if (task.done) {
            titleView.setPaintFlags(titleView.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        }
        card.addView(titleView, lpMatchTop(2));
        TextView meta = MainSections.metaLine(this, task, PRIORITY_LABELS);
        if (meta != null) card.addView(meta, lpMatch());
        View summary = taskSummaryRow(task, true, false);
        if (summary != null) card.addView(summary, lpMatch());
        View strip = cardAttachmentStrip(task, 40, 3);
        if (strip != null) card.addView(strip);
        card.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (selectionMode) {
                            toggleSelection(task);
                        } else {
                            showTaskDialog(task);
                        }
                    }
                });
        card.setOnLongClickListener(
                new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        haptic(v);
                        if (!selectionMode) {
                            selectionMode = true;
                            selectedUuids.clear();
                            selectedUuids.add(task.uuid);
                            refreshList();
                            updateMultiBar();
                        } else {
                            toggleSelection(task);
                        }
                        return true;
                    }
                });
        return card;
    }

    /** مجمّع حسب المشروع أو الأولوية مع ترويسة وعدّاد لكل مجموعة. */
    private void buildGrouped(List<Task> tasks, boolean byProject) {
        java.util.Map<String, List<Task>> groups = BackgroundLogic.groupTasks(tasks, byProject);
        boolean first = true;
        for (java.util.Map.Entry<String, List<Task>> entry : groups.entrySet()) {
            String label;
            if (byProject) {
                label = entry.getKey().isEmpty() ? t("بدون مشروع") : entry.getKey();
            } else {
                label = t(PRIORITY_LABELS[Integer.parseInt(entry.getKey())]) + " " + t("الأولوية");
            }
            LinearLayout headerRow = new LinearLayout(this);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setLayoutDirection(layoutDir());
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            if (byProject && !entry.getKey().isEmpty()) {
                CategoryIconView groupIcon =
                        categoryIconView(
                                CategoryIconLogic.KIND_PROJECT,
                                entry.getKey(),
                                CategoryIconLogic.rowIconDp(26, effectiveFontScale()));
                groupIcon.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
                headerRow.addView(groupIcon);
            }
            TextView header = text(label, 14, teal, true);
            header.setMaxLines(2);
            header.setEllipsize(TextUtils.TruncateAt.END);
            header.setContentDescription(label);
            header.setTooltipText(label);
            LinearLayout.LayoutParams headerTextLp =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (byProject && !entry.getKey().isEmpty()) {
                headerTextLp.setMarginStart(dp(6));
            }
            headerRow.addView(header, headerTextLp);
            TextView countBadge = CardStyleUi.countBadge(this, entry.getValue().size(), teal);
            LinearLayout.LayoutParams badgeLp = lpWrap();
            badgeLp.setMarginStart(dp(8));
            headerRow.addView(countBadge, badgeLp);
            LinearLayout.LayoutParams headerLp = lpMatch();
            headerLp.topMargin = dp(first ? 4 : 14);
            headerLp.bottomMargin = dp(6);
            listContainer.addView(headerRow, headerLp);
            first = false;
            boolean firstInGroup = true;
            for (Task task : entry.getValue()) {
                listContainer.addView(
                        wrapSwipe(buildTaskCard(task, true, false), task),
                        CardStyleUi.cardGapLp(this, firstInGroup));
                firstInGroup = false;
            }
        }
    }

    private View buildTaskCard(final Task task, boolean detailed, boolean compact) {
        boolean selected = selectionMode && selectedUuids.contains(task.uuid);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(layoutDir());
        CardStyleUi.applyCardPadding(this, card, compact);
        card.setBackground(CardStyleUi.cardBackground(this, selected));
        applyCardElevation(card);

        if (selectionMode) {
            TextView indicator = text(selected ? "☑" : "☐", 18, selected ? teal : muted, true);
            indicator.setPadding(dp(2), dp(2), dp(4), dp(2));
            LinearLayout.LayoutParams indicatorLp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            indicatorLp.gravity = Gravity.CENTER_VERTICAL;
            card.addView(indicator, indicatorLp);
        }

        CheckBox check = new CheckBox(this);
        check.setChecked(task.done);
        check.setEnabled(!selectionMode);
        check.setButtonTintList(ColorStateList.valueOf(teal));
        check.setMinHeight(dp(48));
        check.setMinWidth(dp(40));
        check.setPadding(dp(2), dp(2), dp(2), dp(2));
        check.setContentDescription(t(task.done ? "إلغاء إكمال المهمة" : "تعليم المهمة كمكتملة"));
        check.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        if (selectionMode) return;
                        haptic(buttonView);
                        Task next = TaskActions.setDone(MainActivity.this, task, isChecked);
                        scheduleSync();
                        toast(
                                isChecked
                                        ? (next != null
                                                ? tf(
                                                        "أحسنت، أُكملت المهمة وأُنشئت النسخة"
                                                            + " التالية (%s)",
                                                        next.dueDate)
                                                : "أحسنت، أُكملت المهمة")
                                        : "أُعيدت المهمة إلى القائمة");
                        refresh();
                    }
                });
        card.addView(check);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(layoutDir());
        LinearLayout.LayoutParams contentLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        contentLp.setMarginStart(dp(2));

        TextView titleView = text(task.title, compact ? 14.5f : 16, task.done ? muted : ink, true);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        if (task.done) {
            titleView.setPaintFlags(titleView.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        }
        // 0.6.35: عنوان/ملاحظات طويلة في البطاقة تبقى مختصرة
        // بسطرين كحد أقصى، والنص الكامل خلف أيقونة ⓘ بجانبها.
        if (!compact && InfoNoteLogic.isLongNote(task.title)) {
            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setLayoutDirection(layoutDir());
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.addView(infoButtonRaw(task.title, task.title));
            titleRow.addView(
                    titleView,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            content.addView(titleRow, lpMatch());
        } else {
            content.addView(titleView);
        }

        if (!compact && task.notes != null && !task.notes.trim().isEmpty()) {
            TextView notesView = text(task.notes.trim(), 13, muted, false);
            // التفصيلية تعرض سطرين من الملاحظات، والمدمجة تخفيها
            notesView.setSingleLine(!detailed);
            if (detailed) notesView.setMaxLines(2);
            notesView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams notesLp = lpMatch();
            notesLp.topMargin = dp(2);
            if (InfoNoteLogic.isLongNote(task.notes)) {
                LinearLayout notesRow = new LinearLayout(this);
                notesRow.setOrientation(LinearLayout.HORIZONTAL);
                notesRow.setLayoutDirection(layoutDir());
                notesRow.setGravity(Gravity.CENTER_VERTICAL);
                notesRow.addView(infoButtonRaw(task.title, task.notes.trim()));
                notesRow.addView(
                        notesView,
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                content.addView(notesRow, notesLp);
            } else {
                content.addView(notesView, notesLp);
            }
        }

        if (!compact) {
            TextView meta = MainSections.metaLine(this, task, PRIORITY_LABELS);
            if (meta != null) content.addView(meta);
        }

        View summary = taskSummaryRow(task, false, detailed);
        if (summary != null) content.addView(summary, lpMatch());
        View strip = cardAttachmentStrip(task, compact ? 36 : 48, compact ? 3 : 4);
        if (strip != null) content.addView(strip);
        card.addView(content, contentLp);

        if (!selectionMode) {
            Button more = new Button(this);
            more.setText("⋮");
            more.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
            more.setTextColor(muted);
            more.setAllCaps(false);
            more.setIncludeFontPadding(false);
            more.setPadding(0, 0, 0, 0);
            more.setMinWidth(0);
            more.setMinimumWidth(0);
            more.setMinHeight(0);
            more.setMinimumHeight(0);
            more.setBackgroundColor(Color.TRANSPARENT);
            more.setContentDescription(t("إجراءات المهمة"));
            more.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            showCardActions(task);
                        }
                    });
            card.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }

        card.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (selectionMode) {
                            toggleSelection(task);
                        } else {
                            showTaskDialog(task);
                        }
                    }
                });
        card.setOnLongClickListener(
                new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        haptic(v);
                        if (!selectionMode) {
                            selectionMode = true;
                            selectedUuids.clear();
                            selectedUuids.add(task.uuid);
                            refreshList();
                            updateMultiBar();
                        } else {
                            toggleSelection(task);
                        }
                        return true;
                    }
                });
        return card;
    }

    /** إجراءات البطاقة في قائمة واحدة بدل عمود أزرار يضخّم ارتفاعها. */
    private void showCardActions(final Task task) {
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        if (!task.done) {
            labels.add(t("بدء التركيز"));
            actions.add(
                    new Runnable() {
                        @Override
                        public void run() {
                            Intent intent = new Intent(MainActivity.this, FocusActivity.class);
                            intent.putExtra(FocusActivity.EXTRA_TASK_UUID, task.uuid);
                            intent.putExtra(FocusActivity.EXTRA_TASK_TITLE, task.title);
                            startActivity(intent);
                        }
                    });
        }
        labels.add(t("تعديل"));
        actions.add(
                new Runnable() {
                    @Override
                    public void run() {
                        showTaskDialog(task);
                    }
                });
        if (!task.done && task.reminderAt > 0) {
            // 0.6.25 غفوة مرنة داخل التطبيق: 10 دقائق/ساعة/غداً
            // صباحاً (الإشعار يقدّم أول اثنين مباشرة لحدّ أزراره).
            labels.add(t("غفوة التذكير"));
            actions.add(
                    new Runnable() {
                        @Override
                        public void run() {
                            ReminderSnoozeUi.show(
                                    MainActivity.this,
                                    dialogTheme(),
                                    task,
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            refresh();
                                        }
                                    });
                        }
                    });
        }
        if (sortMode == TaskDb.SORT_MANUAL) {
            labels.add(t("نقل لأعلى"));
            actions.add(
                    new Runnable() {
                        @Override
                        public void run() {
                            moveManual(task, -1);
                        }
                    });
            labels.add(t("نقل لأسفل"));
            actions.add(
                    new Runnable() {
                        @Override
                        public void run() {
                            moveManual(task, 1);
                        }
                    });
        }
        labels.add(t("تكرار المهمة"));
        actions.add(
                new Runnable() {
                    @Override
                    public void run() {
                        Task copy =
                                DuplicateLogic.duplicate(task, System.currentTimeMillis(), lang);
                        db.insert(copy);
                        ReminderScheduler.schedule(MainActivity.this, copy);
                        TaskActions.afterLocalChange(MainActivity.this);
                        if (SyncManager.isLinked(MainActivity.this)) {
                            SyncManager.syncNowAsync(MainActivity.this, null);
                        }
                        toast("كُرّرت المهمة.");
                        refresh();
                    }
                });
        labels.add(t("دمج المكررات"));
        actions.add(
                new Runnable() {
                    @Override
                    public void run() {
                        mergeDuplicatesOf(task);
                    }
                });
        labels.add(t("حذف"));
        actions.add(
                new Runnable() {
                    @Override
                    public void run() {
                        confirmDelete(task);
                    }
                });
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(task.title)
                .setItems(
                        labels.toArray(new String[0]),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                actions.get(which).run();
                            }
                        })
                .show();
    }

    /** دمج يدوي: مهام بنفس العنوان المطبّع تُدمج في هذه بموافقة. */
    private void mergeDuplicatesOf(final Task task) {
        List<Task> all = db.getAllForSync();
        final List<Task> duplicates = DuplicateLogic.duplicatesOf(task, all);
        if (duplicates.isEmpty()) {
            toast(tf("لا مكررات بنفس عنوان «%s».", task.title));
            return;
        }
        String message =
                tf(
                        "ستُدمج %s مهمة مكررة في «%s» (خطوات ووسوم "
                                + "وأقرب استحقاق وأعلى أولوية)، وتُحذف المكررات حذفاً ناعماً "
                                + "قابلاً للاستعادة من سلة المهملات في «تنظيم».",
                        duplicates.size(), task.title);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("دمج المكررات؟"))
                .setMessage(message)
                .setPositiveButton(
                        t("دمج"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                AgentActions.Action action = new AgentActions.Action();
                                action.type = AgentActions.ActionType.MERGE_DUPLICATES;
                                action.keepTaskId = task.uuid;
                                for (Task dup : duplicates) {
                                    action.duplicateTaskIds.add(dup.uuid);
                                }
                                List<AgentActions.Action> actions = new ArrayList<>();
                                actions.add(action);
                                AgentActions.ApplyResult result =
                                        AgentExecutor.execute(MainActivity.this, "manual", actions);
                                if (result != null && result.ok) {
                                    toast("دُمجت المكررات.");
                                } else {
                                    toast("تعذّر الدمج.");
                                }
                                refresh();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    // ---------- السحب: يميناً إكمال، يساراً حذف ----------

    private View wrapSwipe(final View card, final Task task) {
        // سحب البطاقة للإكمال/الحذف يملك الحركة: لا سحب تنقّل
        // بين الأقسام بدءاً من فوقها (BaseActivity يفحص الوسم).
        card.setTag(SwipeNavLogic.NO_NAV_TAG);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutDirection(layoutDir());

        // خلفية ملوّنة بتسميتين تظهر أثناء السحب
        final FrameLayout bgView = new FrameLayout(this);
        bgView.setBackground(rounded(Color.TRANSPARENT, DisplayLogic.RADIUS_CARD));
        final TextView completeLabel =
                text(task.done ? "↩ إلغاء الإكمال" : "✓ إكمال", 14, textOn(teal), true);
        completeLabel.setPadding(dp(16), 0, dp(16), 0);
        FrameLayout.LayoutParams completeLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        completeLp.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
        bgView.addView(completeLabel, completeLp);
        final TextView deleteLabel = text("حذف ✕", 14, textOn(red), true);
        deleteLabel.setPadding(dp(16), 0, dp(16), 0);
        FrameLayout.LayoutParams deleteLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        deleteLp.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
        bgView.addView(deleteLabel, deleteLp);
        wrap.addView(
                bgView,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.addView(
                card,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        final int threshold = dp(96);
        card.setOnTouchListener(
                new View.OnTouchListener() {
                    private float downX;
                    private float downY;
                    private float dx;
                    private boolean swiping;

                    @Override
                    public boolean onTouch(View v, MotionEvent event) {
                        if (selectionMode) return false;
                        switch (event.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                downX = event.getRawX();
                                downY = event.getRawY();
                                dx = 0;
                                swiping = false;
                                return false; // نترك النقر/الضغط المطوّل يعملان
                            case MotionEvent.ACTION_MOVE:
                                float moveX = event.getRawX() - downX;
                                float moveY = event.getRawY() - downY;
                                if (!swiping) {
                                    if (Math.abs(moveX) > slop
                                            && Math.abs(moveX) > Math.abs(moveY) * 1.5f) {
                                        swiping = true;
                                        if (v.getParent() != null) {
                                            v.getParent().requestDisallowInterceptTouchEvent(true);
                                        }
                                        v.setPressed(false);
                                        v.cancelLongPress();
                                    } else {
                                        return false;
                                    }
                                }
                                dx = moveX;
                                v.setTranslationX(dx);
                                float progress = Math.min(1f, Math.abs(dx) / threshold);
                                int alpha = (int) (70 + 185 * progress);
                                if (dx > 0) {
                                    bgView.setBackground(
                                            rounded(
                                                    BackgroundLogic.withAlpha(teal, alpha),
                                                    DisplayLogic.RADIUS_CARD));
                                    completeLabel.setAlpha(progress);
                                    deleteLabel.setAlpha(0f);
                                } else {
                                    bgView.setBackground(
                                            rounded(
                                                    BackgroundLogic.withAlpha(red, alpha),
                                                    DisplayLogic.RADIUS_CARD));
                                    deleteLabel.setAlpha(progress);
                                    completeLabel.setAlpha(0f);
                                }
                                return true;
                            case MotionEvent.ACTION_UP:
                            case MotionEvent.ACTION_CANCEL:
                                if (!swiping) return false;
                                swiping = false;
                                if (event.getActionMasked() == MotionEvent.ACTION_UP
                                        && Math.abs(dx) >= threshold) {
                                    final boolean complete = dx > 0;
                                    v.animate()
                                            .translationX(complete ? v.getWidth() : -v.getWidth())
                                            .setDuration(160)
                                            .withEndAction(
                                                    new Runnable() {
                                                        @Override
                                                        public void run() {
                                                            v.setTranslationX(0);
                                                            if (complete) completeWithUndo(task);
                                                            else deleteWithUndo(task);
                                                        }
                                                    })
                                            .start();
                                } else {
                                    v.animate().translationX(0).setDuration(160).start();
                                    bgView.setBackground(
                                            rounded(Color.TRANSPARENT, DisplayLogic.RADIUS_CARD));
                                }
                                return true; // ابتلع النقرة بعد السحب
                            default:
                                return false;
                        }
                    }
                });

        LinearLayout.LayoutParams wrapLp = lpMatch();
        wrapLp.bottomMargin = dp(8);
        wrap.setLayoutParams(wrapLp);
        return wrap;
    }

    // ---------- إكمال/حذف مع تراجع ----------

    private void completeWithUndo(final Task task) {
        final Task snapshot = task.copy();
        final boolean newDone = !task.done;
        final Task next = TaskActions.setDone(this, task, newDone);
        scheduleSync();
        haptic(listContainer);
        String message =
                newDone
                        ? tf("أُكملت «%s»", task.title)
                                + (next != null
                                        ? " • " + tf("النسخة التالية %s", next.dueDate)
                                        : "")
                        : tf("أُعيدت «%s»", task.title);
        showUndo(
                message,
                new Runnable() {
                    @Override
                    public void run() {
                        // تراجع إكمال متكررة يحذف النسخة التالية المنشأة أيضاً
                        if (next != null) TaskActions.delete(MainActivity.this, next);
                        TaskActions.restore(MainActivity.this, snapshot);
                        scheduleSync();
                        refresh();
                    }
                });
        refresh();
    }

    private void deleteWithUndo(final Task task) {
        final Task snapshot = task.copy();
        TaskActions.delete(this, task);
        scheduleSync();
        haptic(listContainer);
        showUndo(
                tf("حُذفت «%s»", task.title),
                new Runnable() {
                    @Override
                    public void run() {
                        TaskActions.restore(MainActivity.this, snapshot);
                        scheduleSync();
                        refresh();
                    }
                });
        refresh();
    }

    private LinearLayout buildUndoBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(layoutDir());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(14), dp(4), dp(4), dp(4));
        bar.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CARD));
        bar.setElevation(dp(8));
        undoTextView = text("", 14, ink, false);
        undoTextView.setMaxLines(2);
        undoTextView.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(
                undoTextView,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button undoButton = smallButton(t("تراجع"), teal);
        undoButton.setTextSize(15);
        undoButton.setTypeface(appFont(true));
        undoButton.setPadding(dp(12), dp(6), dp(12), dp(6));
        undoButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        Runnable action = undoAction;
                        hideUndo();
                        if (action != null) action.run();
                    }
                });
        bar.addView(undoButton);
        return bar;
    }

    private void showUndo(String message, Runnable action) {
        showUndo(message, action, 5000);
    }

    private void showUndo(String message, Runnable action, long millis) {
        undoAction = action;
        undoTextView.setText(message);
        undoBar.setVisibility(View.VISIBLE);
        if (fabButton != null) fabButton.setVisibility(View.GONE);
        handler.removeCallbacks(hideUndoRunnable);
        handler.postDelayed(hideUndoRunnable, millis);
    }

    private void hideUndo() {
        undoAction = null;
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        if (fabButton != null) fabButton.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideUndoRunnable);
    }

    // ---------- التحديد المتعدد ----------

    private LinearLayout buildMultiBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(layoutDir());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(14), dp(4), dp(4), dp(4));
        bar.setBackgroundColor(BackgroundLogic.tintOn(teal, surface));
        multiCountView = text("", 14, ink, true);
        multiCountView.setSingleLine(true);
        multiCountView.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(
                multiCountView,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button complete = smallButton(t("إكمال"), teal);
        complete.setTextSize(14);
        complete.setTypeface(appFont(true));
        complete.setPadding(dp(10), dp(6), dp(10), dp(6));
        complete.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        bulkComplete();
                    }
                });
        bar.addView(complete);

        Button delete = smallButton(t("حذف"), red);
        delete.setTextSize(14);
        delete.setTypeface(appFont(true));
        delete.setPadding(dp(10), dp(6), dp(10), dp(6));
        delete.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        bulkDelete();
                    }
                });
        bar.addView(delete);

        Button cancel = smallButton(t("إلغاء"), muted);
        cancel.setTextSize(14);
        cancel.setPadding(dp(10), dp(6), dp(10), dp(6));
        cancel.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        exitSelection();
                    }
                });
        bar.addView(cancel);
        return bar;
    }

    private void toggleSelection(Task task) {
        if (selectedUuids.contains(task.uuid)) selectedUuids.remove(task.uuid);
        else selectedUuids.add(task.uuid);
        if (selectedUuids.isEmpty()) {
            exitSelection();
            return;
        }
        refreshList();
        updateMultiBar();
    }

    private void exitSelection() {
        selectionMode = false;
        selectedUuids.clear();
        refreshList();
        updateMultiBar();
    }

    private void updateMultiBar() {
        if (multiBar == null) return;
        multiBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        if (selectionMode) {
            multiCountView.setText(tf("المحدد: %s", selectedUuids.size()));
        }
    }

    private List<Task> selectedTasks() {
        List<Task> out = new ArrayList<>();
        for (String uuid : selectedUuids) {
            Task task = db.getByUuid(uuid);
            if (task != null && !task.deleted) out.add(task);
        }
        return out;
    }

    private void bulkComplete() {
        final List<Task> tasks = selectedTasks();
        if (tasks.isEmpty()) return;
        final List<Task> snapshots = new ArrayList<>();
        final List<Task> nexts = new ArrayList<>();
        for (Task task : tasks) {
            snapshots.add(task.copy());
            Task next = TaskActions.setDone(this, task, true);
            if (next != null) nexts.add(next);
        }
        scheduleSync();
        exitSelection();
        showUndo(
                tf("أُكملت %s مهمة", tasks.size()),
                new Runnable() {
                    @Override
                    public void run() {
                        for (Task next : nexts) {
                            TaskActions.delete(MainActivity.this, next);
                        }
                        for (Task snapshot : snapshots) {
                            TaskActions.restore(MainActivity.this, snapshot);
                        }
                        scheduleSync();
                        refresh();
                    }
                });
        refresh();
    }

    private void bulkDelete() {
        final List<Task> tasks = selectedTasks();
        if (tasks.isEmpty()) return;
        final List<Task> snapshots = new ArrayList<>();
        for (Task task : tasks) {
            snapshots.add(task.copy());
            TaskActions.delete(this, task);
        }
        scheduleSync();
        exitSelection();
        showUndo(
                tf("حُذفت %s مهمة", tasks.size()),
                new Runnable() {
                    @Override
                    public void run() {
                        for (Task snapshot : snapshots) {
                            TaskActions.restore(MainActivity.this, snapshot);
                        }
                        scheduleSync();
                        refresh();
                    }
                });
        refresh();
    }

    /** ترتيب يدوي: تبادل sortOrder مع الجار بعد تطبيع قيم القائمة المعروضة. */
    private void moveManual(Task task, int direction) {
        int index = -1;
        for (int i = 0; i < currentTasks.size(); i++) {
            if (currentTasks.get(i).uuid != null && currentTasks.get(i).uuid.equals(task.uuid)) {
                index = i;
                break;
            }
        }
        int neighbor = index + direction;
        if (index < 0 || neighbor < 0 || neighbor >= currentTasks.size()) return;
        for (int i = 0; i < currentTasks.size(); i++) {
            long order = (i + 1) * 10L;
            if (currentTasks.get(i).sortOrder != order) {
                currentTasks.get(i).sortOrder = order;
                db.setSortOrder(currentTasks.get(i).uuid, order);
            }
        }
        Task a = currentTasks.get(index);
        Task b = currentTasks.get(neighbor);
        long tmp = a.sortOrder;
        a.sortOrder = b.sortOrder;
        b.sortOrder = tmp;
        db.setSortOrder(a.uuid, a.sortOrder);
        db.setSortOrder(b.uuid, b.sortOrder);
        TaskActions.afterLocalChange(this);
        scheduleSync();
        refreshList();
    }

    // ---------- حوار المهمة الموسّع ----------

    private static class IconChoiceState {
        final CategoryIconPicker.Selection selection = new CategoryIconPicker.Selection();
        boolean dirty;
        CategoryIconView preview;
        TextView label;
    }

    private IconChoiceState initialIconChoice(int kind, String name) {
        IconChoiceState state = new IconChoiceState();
        CategoryIconLogic.Style style = CategoryIconLogic.lookup(iconStyles, kind, name);
        if (style != null) {
            state.selection.iconKey = style.icon == null ? "" : style.icon;
            state.selection.colorKey = style.color == null ? "" : style.color;
        }
        return state;
    }

    private void refreshIconChoiceRow(final int kind, String name, IconChoiceState state) {
        if (state.preview == null) return;
        String icon =
                state.selection.iconKey.isEmpty()
                        ? CategoryIconLogic.inferIconKey(kind, name)
                        : state.selection.iconKey;
        String color =
                state.selection.colorKey.isEmpty()
                        ? CategoryIconLogic.defaultColorKey(icon)
                        : state.selection.colorKey;
        state.preview.setIconKey(icon);
        state.preview.setColorArgb(CategoryIconLogic.colorArgb(color));
        state.preview.setSurfaceArgb(surface);
        state.preview.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
        if (state.label != null) {
            state.label.setText(
                    t("أيقونة ولون")
                            + " — "
                            + t(CategoryIconLogic.labelKeyAr(icon))
                            + (state.selection.iconKey.isEmpty() ? " (" + t("تلقائي") + ")" : ""));
        }
    }

    private View iconChoiceRow(
            final int kind,
            final java.util.concurrent.Callable<String> nameGetter,
            final IconChoiceState state) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        // تناسق تلقائي: حشوة/معاينة/شيفرون تكبر بحدّ مع
        // الخط فلا يدخل نص/شكل في إطار الصف (0.6.32)
        float scale = effectiveFontScale();
        int padV =
                dp(CategoryIconLogic.textClearanceVDp(CategoryIconLogic.CHIP_TEXT_SP, scale, lang));
        row.setPaddingRelative(dp(10), padV, dp(10), padV);
        row.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        row.setClickable(true);
        row.setFocusable(true);
        state.preview = new CategoryIconView(this);
        int previewDp = CategoryIconLogic.rowIconDp(36, scale);
        row.addView(state.preview, new LinearLayout.LayoutParams(dp(previewDp), dp(previewDp)));
        state.label = text("", 13.5f, ink, false);
        state.label.setSingleLine(false);
        state.label.setMaxLines(2);
        state.label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.setMarginStart(dp(CategoryIconLogic.iconLabelGapDp(scale)));
        row.addView(state.label, labelLp);
        TextView chevron = text(rtl() ? "‹" : "›", 20, muted, false);
        chevron.setGravity(Gravity.CENTER);
        chevron.setSingleLine(true);
        row.addView(
                chevron,
                new LinearLayout.LayoutParams(
                        dp(CategoryIconLogic.rowIconDp(32, scale)),
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setContentDescription(t("اختيار أيقونة ولون"));
        row.setTooltipText(t("اختيار أيقونة ولون"));
        row.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        String name;
                        try {
                            name = nameGetter.call();
                        } catch (Exception e) {
                            name = "";
                        }
                        showIconPickerDialog(kind, name == null ? "" : name, state);
                    }
                });
        String initialName;
        try {
            initialName = nameGetter.call();
        } catch (Exception e) {
            initialName = "";
        }
        refreshIconChoiceRow(kind, initialName == null ? "" : initialName, state);
        LinearLayout.LayoutParams lp = lpMatch();
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(2);
        row.setLayoutParams(lp);
        return row;
    }

    private void showIconPickerDialog(
            final int kind, final String name, final IconChoiceState state) {
        final CategoryIconPicker.Selection draft = new CategoryIconPicker.Selection();
        draft.iconKey = state.selection.iconKey;
        draft.colorKey = state.selection.colorKey;
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView note =
                text(
                        name.trim().isEmpty()
                                ? "اختر أيقونة ولوناً؛ سيُحفظان عند حفظ المهمة بعد كتابة الاسم."
                                : "اختر أيقونة ولوناً لهذا الاسم؛ التلقائي يستنتج من الاسم.",
                        12.5f,
                        muted,
                        false);
        note.setSingleLine(false);
        note.setMaxLines(3);
        column.addView(note, lpMatch());
        View picker =
                CategoryIconPicker.build(
                        this,
                        kind,
                        name,
                        draft,
                        surface,
                        ink,
                        new CategoryIconPicker.Labeler() {
                            @Override
                            public String label(String arabicKey) {
                                return t(arabicKey);
                            }
                        },
                        null);
        LinearLayout.LayoutParams pickerLp = lpMatch();
        pickerLp.topMargin = dp(10);
        column.addView(picker, pickerLp);
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        scroll.addView(
                column,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(
                        t(
                                kind == CategoryIconLogic.KIND_PROJECT
                                        ? "أيقونة المشروع"
                                        : "أيقونة التصنيف"))
                .setView(scroll)
                .setPositiveButton(
                        t("تم"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                if (!draft.iconKey.equals(state.selection.iconKey)
                                        || !draft.colorKey.equals(state.selection.colorKey)) {
                                    state.selection.iconKey = draft.iconKey;
                                    state.selection.colorKey = draft.colorKey;
                                    state.dirty = true;
                                }
                                refreshIconChoiceRow(kind, name, state);
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private boolean saveIconChoiceIfDirty(int kind, String name, IconChoiceState state) {
        if (state == null || !state.dirty || name == null || name.trim().isEmpty()) return false;
        CategoryIconLogic.Style style =
                new CategoryIconLogic.Style(state.selection.iconKey, state.selection.colorKey, 0);
        iconStyles =
                CategoryIconLogic.withStyle(
                        iconStyles, kind, name.trim(), style, System.currentTimeMillis());
        AgentStore.saveIconStyles(this, iconStyles);
        state.dirty = false;
        return true;
    }

    private void showTaskDialog(Task existing) {
        showTaskDialog(existing, null, null);
    }

    /**
     * حوار إضافة/تعديل كامل. existing للتعديل، prefill لتعبئة مهمة جديدة (من الإضافة السريعة)،
     * presetDue لتاريخ مسبق (من التقويم).
     */
    private void showTaskDialog(final Task existing, final Task prefill, String presetDue) {
        final boolean isNew = existing == null;
        final Task base = existing != null ? existing : prefill;
        final String[] selectedDue =
                new String[] {presetDue != null ? presetDue : (base != null ? base.dueDate : null)};
        final long[] reminderAt = new long[] {base != null ? base.reminderAt : 0};
        final List<Task.Subtask> workingSubtasks = new ArrayList<>();
        if (base != null && base.subtasks != null) {
            for (Task.Subtask s : base.subtasks) workingSubtasks.add(s.copy());
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(layoutDir());
        form.setPadding(dp(16), dp(2), dp(16), dp(8));

        form.addView(MainSections.formLabel(this, "عنوان المهمة *"));
        final EditText titleField = MainSections.formField(this, "مثال: مراجعة البريد", false);
        if (base != null && base.title != null) titleField.setText(base.title);
        form.addView(titleField);

        form.addView(MainSections.formLabel(this, "ملاحظات (اختياري)"));
        final EditText notesField = MainSections.formField(this, "تفاصيل إضافية…", true);
        if (base != null && base.notes != null) notesField.setText(base.notes);
        form.addView(notesField);

        // الأولوية والتصنيف في صف واحد
        LinearLayout priorityCategoryRow = MainSections.formRow(this);
        LinearLayout priorityColumn = MainSections.formColumn(this, false);
        priorityColumn.addView(MainSections.formLabel(this, "الأولوية"));
        final Spinner prioritySpinner =
                MainSections.formSpinner(this, PRIORITY_LABELS, base != null ? base.priority : 1);
        priorityColumn.addView(prioritySpinner);
        priorityCategoryRow.addView(priorityColumn);

        LinearLayout categoryColumn = MainSections.formColumn(this, true);
        categoryColumn.addView(MainSections.formLabel(this, "تصنيف"));
        String[] categoryLabels = {"بدون تصنيف", "شغل", "دراسة", "شخصي", "صحة", "أخرى"};
        int categoryIndex = 0;
        String customCategory = "";
        if (base != null && base.category != null && !base.category.isEmpty()) {
            categoryIndex = 5;
            customCategory = base.category;
            for (int i = 1; i < 5; i++) {
                if (CATEGORY_VALUES[i].equals(base.category)) {
                    categoryIndex = i;
                    customCategory = "";
                }
            }
        }
        final Spinner categorySpinner =
                MainSections.formSpinner(this, categoryLabels, categoryIndex);
        categoryColumn.addView(categorySpinner);
        priorityCategoryRow.addView(categoryColumn);
        form.addView(priorityCategoryRow);

        final EditText customCategoryField = MainSections.formField(this, "تصنيف مخصص", false);
        customCategoryField.setText(customCategory);
        customCategoryField.setVisibility(categoryIndex == 5 ? View.VISIBLE : View.GONE);
        form.addView(customCategoryField);
        final IconChoiceState categoryIconState =
                initialIconChoice(
                        CategoryIconLogic.KIND_CATEGORY, base != null ? base.category : "");
        final java.util.concurrent.Callable<String> categoryNameGetter =
                new java.util.concurrent.Callable<String>() {
                    @Override
                    public String call() {
                        int pos = categorySpinner.getSelectedItemPosition();
                        return pos == 5
                                ? customCategoryField.getText().toString().trim()
                                : CATEGORY_VALUES[pos];
                    }
                };
        categorySpinner.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                        customCategoryField.setVisibility(pos == 5 ? View.VISIBLE : View.GONE);
                        try {
                            refreshIconChoiceRow(
                                    CategoryIconLogic.KIND_CATEGORY,
                                    categoryNameGetter.call(),
                                    categoryIconState);
                        } catch (Exception ignored) {
                        }
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {}
                });
        customCategoryField.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void onTextChanged(CharSequence s, int a, int b, int c) {
                        refreshIconChoiceRow(
                                CategoryIconLogic.KIND_CATEGORY,
                                s == null ? "" : s.toString().trim(),
                                categoryIconState);
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
        form.addView(
                iconChoiceRow(
                        CategoryIconLogic.KIND_CATEGORY, categoryNameGetter, categoryIconState));

        // تاريخ الاستحقاق: تسمية وقيمة واختيار/مسح في سطر واحد
        LinearLayout dueRow = MainSections.formRow(this);
        LinearLayout.LayoutParams dueRowLp = lpMatch();
        dueRowLp.topMargin = dp(10);
        dueRow.setLayoutParams(dueRowLp);
        TextView dueLabelView = text("الاستحقاق", 13, muted, true);
        dueLabelView.setSingleLine(true);
        dueRow.addView(dueLabelView);
        final TextView dueView = text("", 14, ink, false);
        dueView.setSingleLine(true);
        dueView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dueViewLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dueViewLp.setMarginStart(dp(8));
        dueRow.addView(dueView, dueViewLp);
        Button pickDate = smallButton("اختيار", teal);
        pickDate.setTypeface(appFont(true));
        pickDate.setPadding(dp(8), dp(6), dp(8), dp(6));
        dueRow.addView(pickDate);
        Button clearDate = smallButton("✕", muted);
        clearDate.setMinWidth(dp(48));
        clearDate.setPadding(dp(8), dp(6), dp(8), dp(6));
        clearDate.setContentDescription(t("مسح التاريخ"));
        dueRow.addView(clearDate);
        form.addView(dueRow);
        final Runnable updateDueLabel =
                new Runnable() {
                    @Override
                    public void run() {
                        if (selectedDue[0] == null) {
                            dueView.setText(t("بدون تاريخ"));
                            dueView.setTextColor(muted);
                            dueView.setContentDescription(dueView.getText());
                        } else {
                            Task probe = new Task();
                            probe.dueDate = selectedDue[0];
                            String shortLabel = selectedDue[0];
                            try {
                                Date parsed =
                                        new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                                .parse(selectedDue[0]);
                                shortLabel =
                                        new SimpleDateFormat("d MMM yyyy", I18n.localeFor(lang))
                                                .format(parsed);
                            } catch (ParseException ignored) {
                            }
                            dueView.setText(shortLabel);
                            dueView.setTextColor(ink);
                            dueView.setContentDescription(
                                    MainTaskFormat.dueLabel(
                                            probe, todayString(), tomorrowString(), lang));
                        }
                    }
                };
        updateDueLabel.run();
        pickDate.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Calendar cal = Calendar.getInstance();
                        if (selectedDue[0] != null) {
                            Calendar parsed = RecurrenceLogic.parseDate(selectedDue[0]);
                            if (parsed != null) cal = parsed;
                        }
                        new DatePickerDialog(
                                        MainActivity.this,
                                        dialogTheme(),
                                        new DatePickerDialog.OnDateSetListener() {
                                            @Override
                                            public void onDateSet(
                                                    DatePicker view, int year, int month, int day) {
                                                selectedDue[0] =
                                                        String.format(
                                                                Locale.US,
                                                                "%04d-%02d-%02d",
                                                                year,
                                                                month + 1,
                                                                day);
                                                updateDueLabel.run();
                                            }
                                        },
                                        cal.get(Calendar.YEAR),
                                        cal.get(Calendar.MONTH),
                                        cal.get(Calendar.DAY_OF_MONTH))
                                .show();
                    }
                });
        clearDate.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        selectedDue[0] = null;
                        updateDueLabel.run();
                    }
                });

        // التذكير: سطر واحد كالاستحقاق
        LinearLayout reminderRow = MainSections.formRow(this);
        LinearLayout.LayoutParams reminderRowLp = lpMatch();
        reminderRowLp.topMargin = dp(2);
        reminderRow.setLayoutParams(reminderRowLp);
        TextView reminderLabelView = text("تذكير", 13, muted, true);
        reminderLabelView.setSingleLine(true);
        reminderRow.addView(reminderLabelView);
        final TextView reminderView = text("", 14, ink, false);
        reminderView.setSingleLine(true);
        reminderView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams reminderViewLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        reminderViewLp.setMarginStart(dp(8));
        reminderRow.addView(reminderView, reminderViewLp);
        Button pickReminder = smallButton("اختيار", teal);
        pickReminder.setTypeface(appFont(true));
        pickReminder.setPadding(dp(8), dp(6), dp(8), dp(6));
        reminderRow.addView(pickReminder);
        Button clearReminder = smallButton("✕", muted);
        clearReminder.setMinWidth(dp(48));
        clearReminder.setPadding(dp(8), dp(6), dp(8), dp(6));
        clearReminder.setContentDescription(t("إلغاء التذكير"));
        reminderRow.addView(clearReminder);
        form.addView(reminderRow);
        final Runnable updateReminderLabel =
                new Runnable() {
                    @Override
                    public void run() {
                        if (reminderAt[0] <= 0) {
                            reminderView.setText(t("لا تذكير"));
                            reminderView.setTextColor(muted);
                            reminderView.setContentDescription(reminderView.getText());
                        } else {
                            Calendar cal = Calendar.getInstance();
                            cal.setTimeInMillis(reminderAt[0]);
                            reminderView.setText(
                                    "🔔 "
                                            + new SimpleDateFormat(
                                                            I18n.isRtlLanguage(lang)
                                                                    ? "d MMM، HH:mm"
                                                                    : "d MMM, HH:mm",
                                                            I18n.localeFor(lang))
                                                    .format(cal.getTime()));
                            reminderView.setTextColor(ink);
                            reminderView.setContentDescription(
                                    new SimpleDateFormat(
                                                    I18n.isRtlLanguage(lang)
                                                            ? "EEEE، d MMMM yyyy، HH:mm"
                                                            : "EEEE, d MMMM yyyy, HH:mm",
                                                    I18n.localeFor(lang))
                                            .format(cal.getTime()));
                        }
                    }
                };
        updateReminderLabel.run();
        pickReminder.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        final Calendar cal = Calendar.getInstance();
                        if (reminderAt[0] > 0) cal.setTimeInMillis(reminderAt[0]);
                        else if (selectedDue[0] != null) {
                            Calendar due = RecurrenceLogic.parseDate(selectedDue[0]);
                            if (due != null) {
                                cal.setTimeInMillis(due.getTimeInMillis());
                                cal.set(Calendar.HOUR_OF_DAY, 9);
                                cal.set(Calendar.MINUTE, 0);
                            }
                        }
                        new DatePickerDialog(
                                        MainActivity.this,
                                        dialogTheme(),
                                        new DatePickerDialog.OnDateSetListener() {
                                            @Override
                                            public void onDateSet(
                                                    DatePicker view, int year, int month, int day) {
                                                cal.set(Calendar.YEAR, year);
                                                cal.set(Calendar.MONTH, month);
                                                cal.set(Calendar.DAY_OF_MONTH, day);
                                                new TimePickerDialog(
                                                                MainActivity.this,
                                                                dialogTheme(),
                                                                new TimePickerDialog
                                                                        .OnTimeSetListener() {
                                                                    @Override
                                                                    public void onTimeSet(
                                                                            TimePicker view,
                                                                            int hour,
                                                                            int minute) {
                                                                        cal.set(
                                                                                Calendar
                                                                                        .HOUR_OF_DAY,
                                                                                hour);
                                                                        cal.set(
                                                                                Calendar.MINUTE,
                                                                                minute);
                                                                        cal.set(Calendar.SECOND, 0);
                                                                        cal.set(
                                                                                Calendar
                                                                                        .MILLISECOND,
                                                                                0);
                                                                        reminderAt[0] =
                                                                                cal
                                                                                        .getTimeInMillis();
                                                                        updateReminderLabel.run();
                                                                    }
                                                                },
                                                                cal.get(Calendar.HOUR_OF_DAY),
                                                                cal.get(Calendar.MINUTE),
                                                                false)
                                                        .show();
                                            }
                                        },
                                        cal.get(Calendar.YEAR),
                                        cal.get(Calendar.MONTH),
                                        cal.get(Calendar.DAY_OF_MONTH))
                                .show();
                    }
                });
        clearReminder.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        reminderAt[0] = 0;
                        updateReminderLabel.run();
                    }
                });

        // تنبيه مبكر إضافي قبل الموعد (0.6.25): إضافة لا بديل،
        // يبقى تذكير الموعد نفسه. ظاهر دائماً فلا يقفز التخطيط
        // عند اختيار التذكير أو مسحه.
        form.addView(MainSections.formLabel(this, "تنبيه مبكر إضافي قبل الموعد"));
        String[] advanceLabels = new String[ReminderTimingLogic.TASK_ADVANCE_VALUES.length];
        for (int i = 0; i < advanceLabels.length; i++) {
            advanceLabels[i] =
                    ReminderTimingLogic.advanceLabelAr(ReminderTimingLogic.TASK_ADVANCE_VALUES[i]);
        }
        int advanceIndex =
                ReminderTimingLogic.indexOf(
                        ReminderTimingLogic.TASK_ADVANCE_VALUES,
                        base != null ? base.reminderAdvanceMinutes : -1,
                        0);
        final Spinner advanceSpinner = MainSections.formSpinner(this, advanceLabels, advanceIndex);
        form.addView(advanceSpinner);

        // التكرار وفاصله في صف واحد
        LinearLayout recurrenceRow = MainSections.formRow(this);
        LinearLayout recurrenceColumn = MainSections.formColumn(this, false);
        recurrenceColumn.addView(MainSections.formLabel(this, "تكرار"));
        int recurrenceIndex = 0;
        if (base != null) {
            for (int i = 0; i < RECURRENCE_VALUES.length; i++) {
                if (RECURRENCE_VALUES[i].equals(base.recurrence)) recurrenceIndex = i;
            }
        }
        final Spinner recurrenceSpinner =
                MainSections.formSpinner(this, RECURRENCE_LABELS, recurrenceIndex);
        recurrenceColumn.addView(recurrenceSpinner);
        recurrenceRow.addView(recurrenceColumn);

        final LinearLayout intervalColumn = MainSections.formColumn(this, true);
        intervalColumn.addView(MainSections.formLabel(this, "كل كم يوم؟"));
        final EditText intervalField = MainSections.formField(this, "2", false);
        intervalField.setInputType(InputType.TYPE_CLASS_NUMBER);
        intervalField.setText(
                String.valueOf(base != null ? Math.max(1, base.recurrenceInterval) : 2));
        intervalColumn.addView(intervalField);
        intervalColumn.setVisibility(recurrenceIndex == 4 ? View.VISIBLE : View.GONE);
        recurrenceRow.addView(intervalColumn);
        form.addView(recurrenceRow);
        recurrenceSpinner.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                        intervalColumn.setVisibility(pos == 4 ? View.VISIBLE : View.GONE);
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {}
                });

        // الوسوم
        form.addView(MainSections.formLabel(this, "وسوم"));
        final EditText tagsField = MainSections.formField(this, "مثال: #عمل #عاجل", false);
        if (base != null && base.tags != null) tagsField.setText(base.tags);
        form.addView(tagsField);

        // المشروع (5.0)
        form.addView(MainSections.formLabel(this, "مشروع"));
        final EditText projectField = MainSections.formField(this, "مثال: إطلاق الموقع", false);
        if (base != null && base.project != null) projectField.setText(base.project);
        form.addView(projectField);
        final IconChoiceState projectIconState =
                initialIconChoice(CategoryIconLogic.KIND_PROJECT, base != null ? base.project : "");
        final java.util.concurrent.Callable<String> projectNameGetter =
                new java.util.concurrent.Callable<String>() {
                    @Override
                    public String call() {
                        return projectField.getText().toString().trim();
                    }
                };
        projectField.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void onTextChanged(CharSequence s, int a, int b, int c) {
                        refreshIconChoiceRow(
                                CategoryIconLogic.KIND_PROJECT,
                                s == null ? "" : s.toString().trim(),
                                projectIconState);
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
        form.addView(
                iconChoiceRow(CategoryIconLogic.KIND_PROJECT, projectNameGetter, projectIconState));

        // المرفقات: ملفات محلية، أسماؤها الوصفية فقط تدخل
        // المزامنة. عارض فعلي (0.6.34): بلاطة مصغرة/أيقونة
        // نوع، نقر الصف يفتح العارض أو عارض النظام، حذف
        // بتأكيد وتراجع، وقائمة تُعاد رسمها داخل المحرر
        // نفسه عند الإضافة/الحذف/التراجع دون إغلاقه.
        form.addView(MainSections.formLabel(this, "مرفقات"));
        if (existing != null && existing.uuid != null) {
            final LinearLayout attachmentsBox = new LinearLayout(this);
            attachmentsBox.setOrientation(LinearLayout.VERTICAL);
            attachmentsBox.setLayoutDirection(layoutDir());
            form.addView(attachmentsBox, lpMatch());
            editorAttachmentsBox = attachmentsBox;
            editorAttachmentsTaskUuid = existing.uuid;
            editorAttachmentsRender =
                    new Runnable() {
                        @Override
                        public void run() {
                            attachmentsBox.removeAllViews();
                            if (pendingAttachmentUndo != null) {
                                LinearLayout undoRow = new LinearLayout(MainActivity.this);
                                undoRow.setOrientation(LinearLayout.HORIZONTAL);
                                undoRow.setLayoutDirection(layoutDir());
                                undoRow.setGravity(Gravity.CENTER_VERTICAL);
                                undoRow.setBackground(
                                        roundedBorder(
                                                BackgroundLogic.tintOn(teal, surface),
                                                border,
                                                DisplayLogic.RADIUS_CONTROL));
                                undoRow.setPadding(dp(12), dp(4), dp(4), dp(4));
                                TextView undoLabel =
                                        text(
                                                pendingAttachmentUndoLabel == null
                                                        ? t("حُذف المرفق")
                                                        : pendingAttachmentUndoLabel,
                                                13,
                                                ink,
                                                false);
                                undoLabel.setMaxLines(2);
                                undoLabel.setEllipsize(TextUtils.TruncateAt.END);
                                undoRow.addView(
                                        undoLabel,
                                        new LinearLayout.LayoutParams(
                                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                                Button undoButton = smallButton("تراجع", teal);
                                undoButton.setTypeface(appFont(true));
                                undoButton.setOnClickListener(
                                        new View.OnClickListener() {
                                            @Override
                                            public void onClick(View v) {
                                                haptic(v);
                                                Runnable action = pendingAttachmentUndo;
                                                if (action != null) {
                                                    action.run();
                                                }
                                            }
                                        });
                                undoRow.addView(undoButton);
                                LinearLayout.LayoutParams undoLp = lpMatch();
                                undoLp.bottomMargin = dp(6);
                                attachmentsBox.addView(undoRow, undoLp);
                            }
                            java.util.List<TaskDb.Attachment> atts =
                                    db.attachmentsFor(existing.uuid);
                            if (atts.isEmpty()) {
                                attachmentsBox.addView(text("لا مرفقات بعد", 12, muted, false));
                            } else {
                                for (TaskDb.Attachment att : atts) {
                                    attachmentsBox.addView(
                                            AttachmentUi.editorRow(
                                                    MainActivity.this,
                                                    att,
                                                    attachmentHost(existing)),
                                            lpMatch());
                                }
                            }
                        }
                    };
            editorAttachmentsRender.run();
            Button addCal = secondaryButton("+ أضف للتقويم", teal);
            addCal.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            String err =
                                    DeviceCalendar.openInsertEvent(MainActivity.this, existing);
                            if (err != null) toast(err);
                        }
                    });
            form.addView(addCal);
            Button addAtt = secondaryButton("+ إضافة مرفق (ملف أو صورة)", teal);
            addAtt.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            pendingAttachmentTaskUuid = existing.uuid;
                            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            pick.addCategory(Intent.CATEGORY_OPENABLE);
                            pick.setType("*/*");
                            try {
                                startActivityForResult(pick, REQUEST_ATTACHMENT);
                            } catch (ActivityNotFoundException e) {
                                toast("لا منتقي ملفات متاحاً على هذا الجهاز");
                            }
                        }
                    });
            form.addView(addAtt);
        } else {
            form.addView(text("احفظ المهمة أولاً ثم أعد فتحها لإرفاق ملفات.", 12, muted, false));
        }

        // الخطوات الفرعية
        form.addView(MainSections.formLabel(this, "خطوات فرعية"));
        final LinearLayout subtaskList = new LinearLayout(this);
        subtaskList.setOrientation(LinearLayout.VERTICAL);
        subtaskList.setLayoutDirection(layoutDir());
        form.addView(subtaskList);
        final Runnable[] renderSubtasks = new Runnable[1];
        renderSubtasks[0] =
                new Runnable() {
                    @Override
                    public void run() {
                        subtaskList.removeAllViews();
                        if (workingSubtasks.isEmpty()) {
                            TextView none = text("لا خطوات بعد", 12, muted, false);
                            none.setPadding(dp(4), dp(4), dp(4), dp(4));
                            subtaskList.addView(none);
                        }
                        for (final Task.Subtask subtask : workingSubtasks) {
                            LinearLayout row = new LinearLayout(MainActivity.this);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setLayoutDirection(layoutDir());
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setMinimumHeight(dp(48));
                            CheckBox box = new CheckBox(MainActivity.this);
                            box.setChecked(subtask.done);
                            box.setButtonTintList(ColorStateList.valueOf(teal));
                            box.setMinHeight(dp(48));
                            box.setMinWidth(dp(40));
                            box.setPadding(dp(2), dp(2), dp(2), dp(2));
                            box.setOnCheckedChangeListener(
                                    new CompoundButton.OnCheckedChangeListener() {
                                        @Override
                                        public void onCheckedChanged(CompoundButton b, boolean c) {
                                            subtask.done = c;
                                            renderSubtasks[0].run();
                                        }
                                    });
                            row.addView(box);
                            TextView label =
                                    text(subtask.title, 14, subtask.done ? muted : ink, false);
                            label.setSingleLine(true);
                            label.setEllipsize(TextUtils.TruncateAt.END);
                            if (subtask.done) {
                                label.setPaintFlags(
                                        label.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                            }
                            row.addView(
                                    label,
                                    new LinearLayout.LayoutParams(
                                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                            Button remove = smallButton("✕", red);
                            remove.setMinWidth(dp(48));
                            remove.setPadding(dp(8), dp(6), dp(8), dp(6));
                            remove.setContentDescription(t("حذف الخطوة"));
                            remove.setOnClickListener(
                                    new View.OnClickListener() {
                                        @Override
                                        public void onClick(View v) {
                                            workingSubtasks.remove(subtask);
                                            renderSubtasks[0].run();
                                        }
                                    });
                            row.addView(remove);
                            subtaskList.addView(row);
                        }
                    }
                };
        renderSubtasks[0].run();

        LinearLayout addSubtaskRow = MainSections.formRow(this);
        final EditText subtaskField = MainSections.formField(this, "خطوة جديدة…", false);
        LinearLayout.LayoutParams subtaskFieldLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        subtaskFieldLp.topMargin = dp(4);
        subtaskFieldLp.bottomMargin = dp(2);
        subtaskField.setLayoutParams(subtaskFieldLp);
        addSubtaskRow.addView(subtaskField);
        Button addSubtask = smallButton(t("إضافة"), teal);
        addSubtask.setTypeface(appFont(true));
        addSubtask.setPadding(dp(12), dp(6), dp(12), dp(6));
        addSubtask.setContentDescription(t("إضافة خطوة"));
        addSubtask.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String title = subtaskField.getText().toString().trim();
                        if (title.isEmpty()) return;
                        workingSubtasks.add(
                                new Task.Subtask(UUID.randomUUID().toString(), title, false));
                        subtaskField.setText("");
                        renderSubtasks[0].run();
                    }
                });
        addSubtaskRow.addView(addSubtask);
        form.addView(addSubtaskRow);

        ScrollView formScroll = new ScrollView(this);
        formScroll.setLayoutDirection(layoutDir());
        formScroll.setClipToPadding(false);
        form.setPadding(dp(16), dp(2), dp(16), dp(24));
        formScroll.addView(form);

        // حوار تعديل مهمة شبه كامل الشاشة ببنية صريحة: عنوان
        // ثابت، نموذج يتمرّر، وصف إلغاء/حفظ ثابت أسفل — والجذر
        // كله بطبقة الحواف الموحّدة، فلا يقع العنوان تحت شريط
        // الحالة ولا الأزرار تحت أزرار نظام سامسونج أو لوحة
        // المفاتيح أبداً (كان بثيم نشاط غير عائم بلا حواف).
        LinearLayout dialogRoot = new LinearLayout(this);
        dialogRoot.setOrientation(LinearLayout.VERTICAL);
        dialogRoot.setLayoutDirection(layoutDir());
        dialogRoot.setBackgroundColor(bg);

        TextView dialogTitle = text(isNew ? "مهمة جديدة" : "تعديل مهمة", 18, ink, true);
        dialogTitle.setSingleLine(false);
        dialogTitle.setMaxLines(2);
        dialogTitle.setEllipsize(TextUtils.TruncateAt.END);
        dialogTitle.setPadding(dp(16), dp(14), dp(16), dp(6));
        dialogRoot.addView(dialogTitle, lpMatch());
        dialogRoot.addView(
                formScroll,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setLayoutDirection(layoutDir());
        buttonRow.setGravity(Gravity.CENTER_VERTICAL);
        buttonRow.setPadding(dp(12), dp(8), dp(12), dp(12));
        buttonRow.setBackgroundColor(surface);
        final Button negative = secondaryButton(t("إلغاء"), muted);
        negative.setTextSize(15);
        final Button positive = primaryButton(t(isNew ? "إضافة" : "حفظ"));
        positive.setTextSize(15);
        buttonRow.addView(
                negative,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams positiveLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        positiveLp.setMarginStart(dp(8));
        buttonRow.addView(positive, positiveLp);
        dialogRoot.addView(buttonRow, lpMatch());

        final AlertDialog dialog =
                showFullScreenDialog(
                        new AlertDialog.Builder(this, dialogTheme()).setView(dialogRoot),
                        dialogRoot);
        // إغلاق المحرر يحرر حاوية مرفقاته حتى لا تعيد
        // عمليات لاحقة رسم واجهة ميتة (0.6.34).
        final LinearLayout attachmentsBoxRef = editorAttachmentsBox;
        dialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface d) {
                        if (editorAttachmentsBox == attachmentsBoxRef) {
                            editorAttachmentsBox = null;
                            editorAttachmentsRender = null;
                            editorAttachmentsTaskUuid = null;
                        }
                    }
                });
        negative.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        dialog.dismiss();
                    }
                });
        positive.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String title = titleField.getText().toString().trim();
                        if (title.isEmpty()) {
                            titleField.setError(t("اكتب عنواناً للمهمة"));
                            titleField.requestFocus();
                            return;
                        }
                        Task task =
                                existing != null
                                        ? existing
                                        : (prefill != null ? prefill : new Task());
                        task.title = title;
                        task.notes = notesField.getText().toString().trim();
                        task.priority = prioritySpinner.getSelectedItemPosition();
                        task.dueDate = selectedDue[0];
                        task.reminderAt = reminderAt[0];
                        task.reminderAdvanceMinutes =
                                ReminderTimingLogic.TASK_ADVANCE_VALUES[
                                        advanceSpinner.getSelectedItemPosition()];
                        task.recurrence =
                                RECURRENCE_VALUES[recurrenceSpinner.getSelectedItemPosition()];
                        int interval = 1;
                        try {
                            interval = Integer.parseInt(intervalField.getText().toString().trim());
                        } catch (NumberFormatException ignored) {
                        }
                        task.recurrenceInterval = Math.max(1, Math.min(365, interval));
                        int catPos = categorySpinner.getSelectedItemPosition();
                        task.category =
                                catPos == 5
                                        ? customCategoryField.getText().toString().trim()
                                        : CATEGORY_VALUES[catPos];
                        task.tags = tagsField.getText().toString().trim();
                        task.project = projectField.getText().toString().trim();
                        task.subtasks = new ArrayList<>();
                        for (Task.Subtask s : workingSubtasks) task.subtasks.add(s.copy());
                        saveIconChoiceIfDirty(
                                CategoryIconLogic.KIND_CATEGORY, task.category, categoryIconState);
                        saveIconChoiceIfDirty(
                                CategoryIconLogic.KIND_PROJECT, task.project, projectIconState);
                        if (isNew) {
                            task.done = false;
                            task.deleted = false;
                            db.insert(task);
                            toast("أُضيفت المهمة");
                        } else {
                            db.update(task);
                            toast("حُفظت التعديلات");
                        }
                        ReminderScheduler.schedule(MainActivity.this, task);
                        TaskActions.afterLocalChange(MainActivity.this);
                        scheduleSync();
                        haptic(v);
                        dialog.dismiss();
                        if (prefill != null) quickAddField.setText("");
                        refresh();
                    }
                });
    }

    /**
     * نسخ مرفق مختار إلى ملفات التطبيق الخاصة وربطه بالمهمة (0.6.34): النسخ وحساب بصمة المحتوى
     * SHA-256 في خيط خلفي فلا تتجمد الواجهة، وإن طابقت البصمة مرفقاً قائماً بالمهمة نفسها (ولو باسم
     * آخر) يُرفض التكرار برسالة واضحة ولا يُحفظ نسخة ثانية.
     */
    private void attachFile(final String taskUuid, final android.net.Uri uri) {
        String resolvedName = t("مرفق");
        String resolvedMime = "";
        try {
            android.database.Cursor c =
                    getContentResolver()
                            .query(
                                    uri,
                                    new String[] {android.provider.OpenableColumns.DISPLAY_NAME},
                                    null,
                                    null,
                                    null);
            if (c != null) {
                if (c.moveToFirst() && c.getString(0) != null) {
                    resolvedName = c.getString(0);
                }
                c.close();
            }
            String type = getContentResolver().getType(uri);
            resolvedMime = type == null ? "" : type;
        } catch (Exception ignored) {
            // الاسم/النوع الافتراضيان يكفيان لمحاولة النسخ
        }
        final String name = resolvedName;
        final String mime = resolvedMime;
        toast("جارٍ إرفاق الملف…");
        AttachmentThumbs.runBackground(
                new Runnable() {
                    @Override
                    public void run() {
                        File dest = null;
                        try {
                            File dir = new File(getFilesDir(), AttachmentProvider.DIR_NAME);
                            //noinspection ResultOfMethodCallIgnored
                            dir.mkdirs();
                            String safe = name.replaceAll("[^\\p{L}\\p{N}._-]", "_");
                            dest = new File(dir, System.currentTimeMillis() + "_" + safe);
                            java.io.InputStream in = getContentResolver().openInputStream(uri);
                            if (in == null) {
                                throw new java.io.IOException("open");
                            }
                            java.security.MessageDigest digest =
                                    java.security.MessageDigest.getInstance("SHA-256");
                            java.io.FileOutputStream out = new java.io.FileOutputStream(dest);
                            byte[] buf = new byte[16384];
                            int n;
                            long total = 0;
                            boolean tooBig = false;
                            while ((n = in.read(buf)) != -1) {
                                total += n;
                                if (total > 25L * 1024 * 1024) {
                                    tooBig = true;
                                    break;
                                }
                                digest.update(buf, 0, n);
                                out.write(buf, 0, n);
                            }
                            out.close();
                            in.close();
                            if (tooBig) {
                                //noinspection ResultOfMethodCallIgnored
                                dest.delete();
                                postAttachResult(taskUuid, "الملف أكبر من 25 ميغابايت", false);
                                return;
                            }
                            String fingerprint = AttachmentLogic.toHex(digest.digest());
                            // فحص التكرار والإدخال ذرّيان حتى لا يمر
                            // إرفاقان متزامنان لنفس المحتوى معاً
                            synchronized (AttachmentThumbs.class) {
                                List<TaskDb.Attachment> existing = db.attachmentsFor(taskUuid);
                                List<String> fingerprints = new ArrayList<>();
                                for (TaskDb.Attachment att : existing) {
                                    fingerprints.add(
                                            AttachmentThumbs.fingerprint(AttachmentUi.fileOf(att)));
                                }
                                int duplicate =
                                        AttachmentLogic.duplicateIndex(fingerprints, fingerprint);
                                if (duplicate >= 0) {
                                    //noinspection ResultOfMethodCallIgnored
                                    dest.delete();
                                    postAttachResult(
                                            taskUuid,
                                            tf(
                                                    "هذا الملف مرفق بالمهمة مسبقاً " + "باسم «%s»",
                                                    existing.get(duplicate).name),
                                            false);
                                    return;
                                }
                                db.addAttachment(
                                        taskUuid,
                                        name,
                                        mime,
                                        dest.getAbsolutePath(),
                                        uri.toString());
                            }
                            postAttachResult(taskUuid, "أُضيف المرفق", true);
                        } catch (Exception e) {
                            if (dest != null) {
                                //noinspection ResultOfMethodCallIgnored
                                dest.delete();
                            }
                            postAttachResult(taskUuid, "تعذّر إرفاق الملف", false);
                        }
                    }
                });
    }

    /** نتيجة إرفاق خلفي على الخيط الرئيسي مع إعادة رسم المحرر. */
    private void postAttachResult(
            final String taskUuid, final String message, final boolean added) {
        AttachmentThumbs.postMain(
                new Runnable() {
                    @Override
                    public void run() {
                        if (added) {
                            TaskActions.afterLocalChange(MainActivity.this);
                            scheduleSync();
                            refresh();
                            if (editorAttachmentsRender != null
                                    && taskUuid != null
                                    && taskUuid.equals(editorAttachmentsTaskUuid)) {
                                editorAttachmentsRender.run();
                            }
                        }
                        toast(message);
                    }
                });
    }

    private void confirmDelete(final Task task) {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("حذف المهمة"))
                .setMessage(
                        tf("هل تريد حذف «%s»؟", task.title)
                                + (SyncManager.isLinked(this)
                                        ? "\n" + t("سيُحذف أيضاً من نسخة المزامنة.")
                                        : ""))
                .setPositiveButton(
                        t("حذف"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                deleteWithUndo(task);
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }
}
