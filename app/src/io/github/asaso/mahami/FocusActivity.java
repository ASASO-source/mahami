package io.github.asaso.mahami;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * شاشة التركيز (6.8-beta): بومودورو كامل أو مؤقّت حر بعرض ساعة TimerClockView (مسار ب)، وأقسام
 * قابلة للطي بدل تكديس بطاقات: الخلفية (اختيار/صورة محلية/تعتيم من الشاشة نفسها)، خلاط الأصوات
 * والأصوات المحلية، نغمات المراحل، وشكل الساعة. حالة الطيّ وموضع التمرير يبقيان عند إعادة البناء،
 * والحواف الآمنة عبر applyInsets الموحّد فلا قصّ أعلى الشاشة ولا تحت التنقل.
 */
public class FocusActivity extends BaseActivity implements ClockCustomizeUi.Host {

    public static final String EXTRA_TASK_UUID = "task_uuid";
    public static final String EXTRA_TASK_TITLE = "task_title";
    private static final int[] PRESETS = {15, 25, 45, 60};
    private static final int REQUEST_NOTIFICATIONS = 42;
    private static final int REQUEST_BG_IMAGE = 44;
    private static final int REQUEST_LOCAL_SOUND = 45;
    private static final int REQUEST_CLOCK_EXPORT = 46;
    private static final int REQUEST_CLOCK_IMPORT = 47;
    private static final int REQUEST_TICK_SOUND = 48;

    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView stateView;
    private TextView phaseView;
    private TextView roundsView;
    private Button toggleButton;
    // ملخص حالة صوت الخلفية في ترويسة قسم «أصوات التركيز»:
    // السطر الوحيد لحالة الصوت (0.6.34، لا تكرار داخل الخلاط)
    private TextView soundSummaryView;
    private TimerClockView clockView;
    private ScrollView scrollView;
    private ProceduralBackground bgPreview;
    private final List<View> bgTileViews = new ArrayList<>();
    private final List<Integer> bgTileKinds = new ArrayList<>();
    private boolean dialogShowing = false;
    // تصدير/استيراد قوالب الساعة عبر SAF: نص بانتظار ملف،
    // وقوالب مستوردة بانتظار حسم تكرار الأسماء
    private String pendingClockExportJson;
    private List<ClockTemplateLogic.Template> pendingClockImport;
    private int lastPhase = -1;
    private int pillPhase = -999;
    private boolean lastRunning = false;
    private boolean resumedOnce = false;

    private DrawerUi drawerUi;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (drawerUi == null) return super.dispatchTouchEvent(event);
        return drawerUi.dispatchTouchEvent(
                event,
                new DrawerUi.TouchFallback() {
                    @Override
                    public boolean dispatch(android.view.MotionEvent ev) {
                        return dispatchToBase(ev);
                    }
                });
    }

    private boolean dispatchToBase(android.view.MotionEvent event) {
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected boolean isSwipeNavBlocked() {
        return drawerUi != null && drawerUi.isSwipeNavBlocked();
    }

    @Override
    public void onBackPressed() {
        // لا بحث في التركيز (0.6.29): الدرج ثم الرجوع
        if (drawerUi != null && drawerUi.handleBackPressed()) return;
        super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (drawerUi != null) drawerUi.onConfigurationChanged(newConfig);
    }

    private final Runnable ticker =
            new Runnable() {
                @Override
                public void run() {
                    tick();
                    handler.postDelayed(this, 250);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        drawerUi =
                new DrawerUi(
                        this,
                        DrawerLogic.SECTION_FOCUS,
                        new DrawerUi.Host() {
                            @Override
                            public boolean isDrawerBlocked() {
                                return FocusStore.lockOnAppActive(FocusActivity.this);
                            }

                            @Override
                            public boolean canActivateItem(String item) {
                                // صارم: إعدادات/ثيم/لغة ممنوعة صراحة
                                return !FocusStore.strictLocked(FocusActivity.this)
                                        || !(DrawerLogic.ITEM_SETTINGS.equals(item)
                                                || DrawerLogic.ITEM_THEME.equals(item)
                                                || DrawerLogic.ITEM_LANGUAGE.equals(item));
                            }

                            @Override
                            public void onDrawerBlocked(String item) {
                                toast("الوضع الصارم يمنع إنهاء مرحلة العمل");
                            }
                        });
        String uuid = getIntent().getStringExtra(EXTRA_TASK_UUID);
        String title = getIntent().getStringExtra(EXTRA_TASK_TITLE);

        if (uuid != null
                && FocusStore.hasSession(this)
                && !uuid.equals(FocusStore.taskUuid(this))
                && (FocusStore.isStarted(this) || FocusStore.isFinishedPending(this))) {
            View builtRoot = buildUi();
            setContentView(builtRoot);
            drawerUi.attach(builtRoot);
            // تثبيت مرحلة البناء الأول حتى لا يعيد tick في
            // أول onResume بناء الجذر قبل رسمه (0.6.22).
            lastPhase = FocusStore.currentPhase(this);
            lastRunning = FocusStore.isRunning(this);
            if (FocusStore.strictLocked(this)) {
                showEditLockedMessage();
            } else {
                confirmSwitch(uuid, title == null ? "" : title);
            }
            return;
        }
        if (uuid != null
                && (!FocusStore.hasSession(this) || !uuid.equals(FocusStore.taskUuid(this)))) {
            FocusStore.newPomodoroSession(this, uuid, title == null ? "" : title);
        } else if (!FocusStore.hasSession(this)) {
            FocusStore.newPomodoroSession(this, null, "");
        }
        View builtRoot = buildUi();
        setContentView(builtRoot);
        drawerUi.attach(builtRoot);
        // كان lastPhase=-1 يجعل tick يعيد بناء الشاشة فوراً
        // قبل أول رسم، فيضيع انتقال الدخول على الجذر الأول
        // المهجور ويظهر الجذر الثاني بلا حركة (0.6.22).
        // المرحلة المبنية هي الحالية، فلا إعادة بناء إلا
        // لتغيّر حقيقي لاحق أو انتقال مرحلة مستحق.
        lastPhase = FocusStore.currentPhase(this);
        lastRunning = FocusStore.isRunning(this);
        tick();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // لغة قديمة في المكدس: إعادة تهيئة أولاً، والنسخة
        // الجديدة تعالج رابط المهمة من getIntent بلغتها.
        if (recreateForLanguageIfStale()) return;
        String uuid = intent.getStringExtra(EXTRA_TASK_UUID);
        String title = intent.getStringExtra(EXTRA_TASK_TITLE);
        if (uuid != null
                && FocusStore.hasSession(this)
                && !uuid.equals(FocusStore.taskUuid(this))
                && (FocusStore.isStarted(this) || FocusStore.isFinishedPending(this))) {
            if (FocusStore.strictLocked(this)) {
                showEditLockedMessage();
            } else {
                confirmSwitch(uuid, title == null ? "" : title);
            }
        } else if (uuid != null && !uuid.equals(FocusStore.taskUuid(this))) {
            FocusStore.newPomodoroSession(this, uuid, title == null ? "" : title);
            rebuild();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // نسخة مغادِرة لإعادة تهيئة اللغة: لا إعادة بناء ولا
        // حوار انتهاء بلغة قديمة؛ الجديدة تتولى والجلسة في
        // FocusStore كما هي.
        if (isLanguageRecreatePending()) return;
        if (drawerUi != null) drawerUi.onResume();
        // نغمة/اهتزاز الانتقال مركزياً داخل advanceIfDue (6.6)
        FocusStore.advanceIfDue(this);
        // صوت الثواني يلحق جلسة جارية عند عودة الشاشة
        TickSoundService.sync(this);
        // أول ظهور بعد onCreate لا يحتاج إعادة بناء (6.12 ثبات تمرير)
        if (resumedOnce) rebuild();
        else {
            resumedOnce = true;
            tick();
        }
        handler.post(ticker);
        maybeShowFinishedDialog();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
    }

    @Override
    protected void onDestroy() {
        if (drawerUi != null) drawerUi.detach();
        super.onDestroy();
    }

    /** إعادة بناء الشاشة بعد تغيير اختيار صوت (SoundUi). */
    void rebuildFromSoundUi() {
        rebuild();
    }

    /**
     * تحديث سطر حالة صوت الخلفية في ترويسة القسم في موضعه (يستدعيه SoundUi عند تشغيل/إيقاف الصوت):
     * بلا إعادة بناء فلا قفز تمرير، وبلا سطر ثانٍ مكرر داخل الخلاط.
     */
    void refreshSoundSummary() {
        if (soundSummaryView != null) {
            soundSummaryView.setText(t(soundStatusSummaryAr()));
        }
    }

    /**
     * إعادة بناء مع حفظ موضع التمرير: تغيير وصفة/خلفية/نغمة لا يقفز بالمستخدم لأعلى الشاشة، وحالة
     * طيّ الأقسام محفوظة في AppPrefs فتبقى كما تركها.
     */
    private void rebuild() {
        final int scrollY = scrollView == null ? 0 : scrollView.getScrollY();
        View builtRoot = buildUi();
        setContentView(builtRoot);
        drawerUi.attach(builtRoot);
        lastPhase = FocusStore.currentPhase(this);
        lastRunning = FocusStore.isRunning(this);
        tick();
        if (scrollY > 0 && scrollView != null) {
            final ScrollView target = scrollView;
            // استعادة قبل أول رسم فلا وميض عودة للأعلى (6.12)
            target.getViewTreeObserver()
                    .addOnPreDrawListener(
                            new android.view.ViewTreeObserver.OnPreDrawListener() {
                                @Override
                                public boolean onPreDraw() {
                                    target.getViewTreeObserver().removeOnPreDrawListener(this);
                                    View child =
                                            target.getChildCount() > 0
                                                    ? target.getChildAt(0)
                                                    : null;
                                    int max =
                                            child == null
                                                    ? 0
                                                    : Math.max(
                                                            0,
                                                            child.getHeight() - target.getHeight());
                                    target.scrollTo(0, Math.min(scrollY, max));
                                    return true;
                                }
                            });
        }
    }

    private void confirmSwitch(final String uuid, final String title) {
        dialogShowing = true;
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("جلسة تركيز قائمة"))
                .setMessage(
                        tf(
                                "لديك جلسة على «%s». إنهاؤها الآن (وتسجيل دقائقها الكاملة) وبدء"
                                    + " جلسة لـ«%s»؟",
                                FocusStore.taskTitleDisplay(this), title))
                .setPositiveButton(
                        t("إنهاء وبدء جديدة"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                dialogShowing = false;
                                int credited = FocusStore.endSessionEarly(FocusActivity.this);
                                if (credited < 0) {
                                    toast("الوضع الصارم يمنع إنهاء مرحلة العمل");
                                    rebuild();
                                    return;
                                }
                                AmbientEngine.onSessionEnded(FocusActivity.this);
                                FocusStore.newPomodoroSession(FocusActivity.this, uuid, title);
                                rebuild();
                            }
                        })
                .setNegativeButton(
                        t("متابعة الجلسة الحالية"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                dialogShowing = false;
                                rebuild();
                                maybeShowFinishedDialog();
                            }
                        })
                .setCancelable(false)
                .show();
    }

    // ---------- الواجهة ----------

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        CardStyleUi.applyHeaderPadding(this, header, false);
        header.addView(drawerUi.menuButton(ink));
        TextView focusTitle = text("التركيز", CardStyleLogic.headerTitleSp(false), ink, true);
        focusTitle.setMaxLines(2);
        focusTitle.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams focusTitleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        focusTitleLp.setMarginStart(dp(2));
        header.addView(focusTitle, focusTitleLp);
        root.addView(header, lpMatch());
        scrollView = new ScrollView(this);
        scrollView.setLayoutDirection(layoutDir());
        // لا قصّ لحشوة التمرير: أول سطر وآخر فقرة يظهران كاملين
        scrollView.setClipToPadding(false);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setGravity(Gravity.TOP);
        column.setPadding(dp(16), dp(10), dp(16), dp(40));
        scrollView.addView(column);
        root.addView(
                scrollView,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildBottomNav("focus"), lpMatch());

        // المهمة الحالية
        LinearLayout taskRow = new LinearLayout(this);
        taskRow.setOrientation(LinearLayout.HORIZONTAL);
        taskRow.setLayoutDirection(layoutDir());
        taskRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams taskRowLp = lpMatch();
        taskRowLp.topMargin = dp(4);
        TextView taskTitle = oneLine(text(FocusStore.taskTitleDisplay(this), 16, teal, true));
        taskRow.addView(
                taskTitle,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!FocusStore.isStarted(this)) {
            Button changeTask = smallButton("تغيير المهمة", indigo);
            changeTask.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            chooseTask();
                        }
                    });
            taskRow.addView(changeTask);
        }
        column.addView(taskRow, taskRowLp);

        String uuid = FocusStore.taskUuid(this);
        int total = 0;
        if (uuid != null) {
            TaskDb db = new TaskDb(this);
            try {
                Task t = db.getByUuid(uuid);
                if (t != null) total = t.focusMinutes;
            } finally {
                db.close();
            }
        }
        TextView totalView =
                text(
                        uuid == null
                                ? "تركيز عام دون مهمة محددة — دقائقه تدخل إحصائياتك"
                                : total > 0
                                        ? tf(
                                                "مجموع تركيزك على هذه المهمة: %s",
                                                formatMinutes(total))
                                        : "لم تُسجَّل دقائق تركيز على هذه المهمة بعد",
                        12.5f,
                        muted,
                        false);
        totalView.setMaxLines(2);
        totalView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams totalLp = lpWrap();
        totalLp.topMargin = dp(4);
        column.addView(totalView, totalLp);

        // وضع المؤقّت
        if (!FocusStore.isStarted(this) && !FocusStore.isFinishedPending(this)) {
            LinearLayout modeRow = new LinearLayout(this);
            modeRow.setOrientation(LinearLayout.HORIZONTAL);
            modeRow.setLayoutDirection(layoutDir());
            LinearLayout.LayoutParams modeLp = lpMatch();
            modeLp.topMargin = dp(10);
            modeRow.addView(modeChip("بومودورو", PomodoroLogic.MODE_POMODORO));
            modeRow.addView(modeChip("مؤقّت حر", PomodoroLogic.MODE_FREE));
            column.addView(modeRow, modeLp);
        }

        // المرحلة والجولات
        phaseView = oneLine(text("", 15, ink, true));
        phaseView.setGravity(Gravity.CENTER);
        phaseView.setPadding(dp(16), dp(6), dp(16), dp(6));
        LinearLayout.LayoutParams phaseLp = lpWrap();
        phaseLp.gravity = Gravity.CENTER_HORIZONTAL;
        phaseLp.topMargin = dp(12);
        column.addView(phaseView, phaseLp);
        pillPhase = -999;

        roundsView = oneLine(text("", 17, teal, true));
        roundsView.setGravity(Gravity.CENTER);
        column.addView(roundsView, lpMatch());

        // عرض الساعة الجديد (مسار ب): يحل محل RingView الداخلي،
        // ويتلقى حالة المؤقّت عند كل tick (250ms) ويحرّك نفسه
        // ذاتياً أثناء التشغيل إن صُمم لذلك.
        FrameLayout clockWrap = new FrameLayout(this);
        clockWrap.setLayoutDirection(layoutDir());
        clockView = new TimerClockView(this);
        clockView.reloadClockPrefs();
        // حجم واسع من هندسة الشكل نفسه (desiredSizeDp) ملائم
        // لعرض الشاشة و46% من ارتفاعها حتى يبقى المؤقّت
        // والتحكم ظاهرين، وبلا تجاوز حواف أبداً (fitSizeDp)
        int[] clockSize = clockSizeDp();
        FrameLayout.LayoutParams clockLp =
                new FrameLayout.LayoutParams(dp(clockSize[0]), dp(clockSize[1]));
        clockLp.gravity = Gravity.CENTER;
        clockWrap.addView(clockView, clockLp);
        LinearLayout.LayoutParams clockWrapLp = lpMatch();
        clockWrapLp.topMargin = dp(10);
        column.addView(clockWrap, clockWrapLp);

        // قالب ساعة مولّد مطبَّق: رجوع فوري للأساسية أو حذف
        final String generatedClock = ClockStore.generatedAppliedName(this);
        if (generatedClock != null) {
            LinearLayout clockRow = new LinearLayout(this);
            clockRow.setOrientation(LinearLayout.HORIZONTAL);
            clockRow.setGravity(Gravity.CENTER);
            TextView clockLabel = text(tf("قالب مولّد: %s", t(generatedClock)), 12.5f, muted, false);
            clockRow.addView(clockLabel, lpWrap());
            Button revertClock = smallButton("الرجوع للأساسية", teal);
            revertClock.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            ClockStore.setGeneratedAppliedName(FocusActivity.this, null);
                            rebuild();
                        }
                    });
            clockRow.addView(revertClock, lpWrap());
            Button deleteClock = smallButton("حذف القالب", red);
            deleteClock.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            ClockStore.saveGeneratedTemplates(
                                    FocusActivity.this,
                                    ClockTemplateLogic.remove(
                                            ClockStore.loadGeneratedTemplates(FocusActivity.this),
                                            generatedClock));
                            ClockStore.setGeneratedAppliedName(FocusActivity.this, null);
                            rebuild();
                        }
                    });
            clockRow.addView(deleteClock, lpWrap());
            column.addView(clockRow, lpMatchTop(6));
        }

        stateView = oneLine(text("", 14, muted, false));
        stateView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stateLp = lpMatch();
        stateLp.topMargin = dp(8);
        column.addView(stateView, stateLp);

        // إعدادات الوضع الحالي
        if (FocusStore.mode(this) == PomodoroLogic.MODE_POMODORO) {
            PomodoroLogic.Settings s = AppPrefs.pomodoroSettings(this);
            TextView summary =
                    text(
                            tf(
                                    "تركيز %s دقيقة • استراحة قصيرة %s • طويلة %s بعد %s جولات",
                                    s.workMinutes,
                                    s.shortBreakMinutes,
                                    s.longBreakMinutes,
                                    s.roundsBeforeLong),
                            12.5f,
                            muted,
                            false);
            summary.setMaxLines(2);
            summary.setEllipsize(TextUtils.TruncateAt.END);
            summary.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams summaryLp = lpMatch();
            summaryLp.topMargin = dp(10);
            column.addView(summary, summaryLp);
        } else if (!FocusStore.isStarted(this)) {
            column.addView(freeDurationControls(), lpMatchTop(10));
        }

        // زر التحكم الرئيسي
        toggleButton = primaryButton("بدء التركيز");
        toggleButton.setMinHeight(dp(56));
        toggleButton.setTextSize(16.5f * UiPrefs.fontScale(this));
        toggleButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onToggle();
                    }
                });
        column.addView(toggleButton, lpMatchTop(12));

        // أزرار ثانوية
        LinearLayout secondaryRow = new LinearLayout(this);
        secondaryRow.setOrientation(LinearLayout.HORIZONTAL);
        secondaryRow.setLayoutDirection(layoutDir());
        boolean strict = FocusStore.strictLocked(this);
        if (PomodoroLogic.isBreak(FocusStore.currentPhase(this))
                && FocusStore.mode(this) == PomodoroLogic.MODE_POMODORO) {
            Button skip = secondaryButton("تخطي الاستراحة", amber);
            skip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (FocusStore.skipBreak(FocusActivity.this)) {
                                toast("تخطيت الاستراحة — جولة تركيز جديدة بانتظارك");
                                rebuild();
                            }
                        }
                    });
            secondaryRow.addView(skip, weightedLp());
        }
        if (!strict) {
            Button reset = secondaryButton("إعادة تعيين", amber);
            reset.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            onReset();
                        }
                    });
            secondaryRow.addView(reset, weightedLp());

            Button end = secondaryButton("إنهاء الجلسة", red);
            end.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            onEndEarly();
                        }
                    });
            LinearLayout.LayoutParams endLp = weightedLp();
            endLp.setMarginStart(dp(8));
            secondaryRow.addView(end, endLp);
        }
        for (int i = 0; i < secondaryRow.getChildCount(); i++) {
            oneLine((TextView) secondaryRow.getChildAt(i));
        }
        if (secondaryRow.getChildCount() > 0) {
            column.addView(secondaryRow, lpMatchTop(8));
        }
        if (strict) {
            column.addView(
                    infoNote(
                            "الوضع الصارم",
                            "مفعّل حتى تنتهي مرحلة التركيز.",
                            FocusStore.lockOnAppActive(this)
                                    ? "القفل على مهامي مفعّل: لن تغادر التطبيق حتى تنتهي مرحلة"
                                          + " التركيز، ولا إيقاف أو إنهاء أو تعديل. المكالمات"
                                          + " الواردة وزر الطاقة مستثنيان. مخرج الطوارئ الوحيد:"
                                          + " تعطيل خدمة «مهامي» من إعدادات أندرويد ← إمكانية"
                                          + " الوصول."
                                    : "الوضع الصارم مفعّل: لا إيقاف مؤقت ولا إنهاء ولا تعديل للحظر"
                                          + " أو المؤقّت أو مدد المراحل حتى تنتهي مرحلة التركيز."
                                          + " مخرج الطوارئ: تعطيل خدمة الحظر من إعدادات أندرويد ←"
                                          + " إمكانية الوصول."),
                    lpMatchTop(10));
        }

        // الإعدادات والحظر في صف واحد
        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setLayoutDirection(layoutDir());
        Button settingsButton = oneLine(secondaryButton("إعدادات التركيز", indigo));
        settingsButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showSettingsDialog();
                    }
                });
        toolsRow.addView(settingsButton, weightedLp());

        int blockedCount = AppPrefs.blockedPackages(this).size();
        Button blockButton =
                oneLine(
                        secondaryButton(
                                blockedCount > 0
                                        ? tf("حظر التطبيقات (%s)", blockedCount)
                                        : "حظر التطبيقات",
                                indigo));
        blockButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(FocusActivity.this, AppBlockActivity.class));
                    }
                });
        LinearLayout.LayoutParams blockLp = weightedLp();
        blockLp.setMarginStart(dp(8));
        toolsRow.addView(blockButton, blockLp);
        column.addView(toolsRow, lpMatchTop(12));

        // أقسام قابلة للطي بدل تكديس بطاقات طويلة (6.8-beta):
        // عنوان كل قسم يلخّص حالته الحالية وهو مطوي.
        int bgKind = AppPrefs.focusBackgroundKind(this);
        column.addView(
                collapsibleSection(
                        "background",
                        "الخلفية",
                        t(BackgroundLogic.BG_NAMES_AR[bgKind]),
                        false,
                        buildBackgroundSection()),
                lpMatchTop(12));

        column.addView(
                collapsibleSection(
                        "sound",
                        "أصوات التركيز",
                        t(soundStatusSummaryAr()),
                        true,
                        SoundUi.buildMixer(this)),
                lpMatchTop(10));

        column.addView(
                collapsibleSection(
                        "tones",
                        "نغمات المراحل",
                        SoundUi.toneTokenLabel(
                                this, AmbientEngine.toneToken(this, SoundLogic.EVENT_FOCUS_START)),
                        false,
                        SoundUi.buildTones(this)),
                lpMatchTop(10));

        // تخصيص الساعة يدوياً (شكل/هندسة/ألوان/قوالب): صفحة
        // مستقلة بمعاينة مثبتة (6.10-beta) بدل لوحة قابلة للطي
        // هنا؛ الضغط يفتحها، والعودة تعكس التعديلات لأن
        // onResume يعيد بناء الشاشة وساعتها من المحفوظ.
        // ملخص البطاقة اسم الشكل الحالي كما كان في القسم المطوي.
        ClockDisplayLogic.Settings clockSettings = ClockDisplayLogic.load(this);
        column.addView(
                clockCustomizeEntry(t(ClockDisplayLogic.styleNameAr(clockSettings.style))),
                lpMatchTop(10));

        // تشخيص قفل مهامي: مستقل عن الحظر، يظهر ولو الحظر
        // متوقفاً أو بلا تطبيقات مختارة.
        if (AppPrefs.lockOnApp(this)) {
            boolean serviceEnabled = FocusAccessibilityService.isEnabledInSettings(this);
            boolean serviceRunning = FocusAccessibilityService.isRunningNow(this);
            LinearLayout lockDiagCard = card();
            lockDiagCard.addView(
                    statusNote(
                            "القفل على مهامي",
                            "حالة خدمة إمكانية الوصول.",
                            !serviceEnabled
                                    ? "القفل على مهامي يحتاج خدمة إمكانية الوصول: فعّل خدمة «مهامي»"
                                          + " ليعيدك التطبيق فوراً إن حاولت فتح غيره أثناء مرحلة"
                                          + " عمل صارمة."
                                    : !serviceRunning
                                            ? "خدمة إمكانية الوصول مفعّلة في الإعدادات لكنها لا"
                                                  + " تعمل الآن، فالقفل على مهامي ناقص: أعد تفعيلها"
                                                  + " من إعدادات أندرويد ← إمكانية الوصول."
                                            : "القفل على مهامي جاهز: خدمة إمكانية الوصول عاملة،"
                                                  + " وسيُثبَّت التطبيق ويعيدك إليه أثناء مرحلة عمل"
                                                  + " صارمة.",
                            serviceEnabled && serviceRunning ? teal : amber),
                    lpMatch());
            if (!serviceEnabled || !serviceRunning) {
                Button openAccess = secondaryButton("فتح إعدادات إمكانية الوصول", teal);
                openAccess.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                try {
                                    startActivity(
                                            new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                                } catch (Exception e) {
                                    toast("تعذّر فتح إعدادات إمكانية الوصول");
                                }
                            }
                        });
                lockDiagCard.addView(openAccess, lpMatchTop(8));
            }
            column.addView(lockDiagCard, lpMatchTop(10));
        }

        // تشخيص خدمة الحظر
        if (AppPrefs.blockEnabled(this) || blockedCount > 0) {
            int health =
                    BlockLogic.serviceHealth(
                            FocusAccessibilityService.isEnabledInSettings(this),
                            FocusAccessibilityService.isRunningNow(this),
                            AppPrefs.blockEnabled(this),
                            blockedCount);
            LinearLayout diagCard = card();
            diagCard.addView(
                    statusNote(
                            "حظر التطبيقات",
                            "حالة خدمة الحظر.",
                            BlockLogic.serviceHealthTextAr(health),
                            health == BlockLogic.SERVICE_OK ? teal : amber),
                    lpMatch());
            if (health == BlockLogic.SERVICE_NOT_ENABLED
                    || health == BlockLogic.SERVICE_ENABLED_NOT_RUNNING) {
                Button openAccess = secondaryButton("فتح إعدادات إمكانية الوصول", teal);
                openAccess.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                try {
                                    startActivity(
                                            new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                                } catch (Exception e) {
                                    toast("تعذّر فتح إعدادات إمكانية الوصول");
                                }
                            }
                        });
                diagCard.addView(openAccess, lpMatchTop(8));
            }
            column.addView(diagCard, lpMatchTop(10));
        }

        column.addView(
                infoNote(
                        "مؤقّت التركيز",
                        "يستمر العدّ حتى لو غادرت الشاشة.",
                        "يستمر العدّ حتى لو غادرت الشاشة أو أغلقت التطبيق، وتنتقل المراحل وفق"
                            + " إعدادات البدء التلقائي مع إشعار عند كل انتقال. دقائق مراحل العمل"
                            + " فقط تُسجَّل على المهمة وفي إحصائياتك وتُزامَن مع مهامك."),
                lpMatchTop(12));

        applyInsets(root);
        return root;
    }

    private String soundStatusSummaryAr() {
        switch (FocusSoundService.state()) {
            case FocusSoundService.STATE_PLAYING:
                return "صوت الخلفية يعمل الآن";
            case FocusSoundService.STATE_PAUSED_AUTO:
                return "صوت الخلفية متوقف مؤقتاً أثناء الاستراحة";
            case FocusSoundService.STATE_PAUSED_FOCUS:
                return "صوت الخلفية متوقف مؤقتاً — تطبيق آخر يستخدم الصوت";
            default:
                return "صوت الخلفية متوقف";
        }
    }

    /**
     * قسم قابل للطي ببطاقة واحدة: ترويسة لمس 52dp بعنوان وملخص حالة وسهم، ومحتوى يظهر/يختفي. الحالة
     * محفوظة في AppPrefs فتبقى عند إعادة بناء الشاشة والعودة إليها.
     */
    private View collapsibleSection(
            final String key,
            String titleAr,
            String summary,
            boolean defaultExpanded,
            final View content) {
        LinearLayout section = card();
        section.setLayoutDirection(layoutDir());

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(52));
        header.setClickable(true);
        header.setFocusable(true);
        header.setContentDescription(t(titleAr));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(layoutDir());
        TextView title = text(titleAr, 15.5f, ink, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title, lpMatch());
        if (summary != null && !summary.isEmpty()) {
            TextView summaryView = text(summary, 12.5f, muted, false);
            summaryView.setMaxLines(2);
            summaryView.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(summaryView, lpMatch());
            if ("sound".equals(key)) soundSummaryView = summaryView;
        }
        header.addView(
                texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView chevron = text("", 16, teal, true);
        chevron.setGravity(Gravity.CENTER);
        chevron.setMinWidth(dp(40));
        LinearLayout.LayoutParams chevronLp = lpWrap();
        chevronLp.setMarginStart(dp(8));
        header.addView(chevron, chevronLp);
        section.addView(header, lpMatch());

        final boolean[] expanded = {AppPrefs.focusSectionExpanded(this, key, defaultExpanded)};
        content.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
        chevron.setText(expanded[0] ? "▾" : (rtl() ? "◂" : "▸"));
        LinearLayout.LayoutParams contentLp = lpMatch();
        contentLp.topMargin = dp(8);
        section.addView(content, contentLp);

        header.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        expanded[0] = !expanded[0];
                        AppPrefs.setFocusSectionExpanded(FocusActivity.this, key, expanded[0]);
                        content.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
                        chevron.setText(expanded[0] ? "▾" : (rtl() ? "◂" : "▸"));
                    }
                });
        return section;
    }

    /**
     * مدخل صفحة تخصيص الساعة المستقلة (6.10-beta): بطاقة بمظهر ترويسة الأقسام القابلة للطي نفسها
     * (عنوان وملخص الشكل الحالي وسهم اتجاه) لكن الضغط يفتح ClockCustomizeActivity بدل الطيّ،
     * فالمعاينة هناك مثبتة أعلى الصفحة والخيارات تمر تحتها.
     */
    private View clockCustomizeEntry(String summary) {
        LinearLayout section = card();
        section.setLayoutDirection(layoutDir());

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(52));
        header.setClickable(true);
        header.setFocusable(true);
        header.setContentDescription(t("تخصيص الساعة يدوياً"));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(layoutDir());
        TextView title = text("تخصيص الساعة يدوياً", 15.5f, ink, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title, lpMatch());
        if (summary != null && !summary.isEmpty()) {
            TextView summaryView = text(summary, 12.5f, muted, false);
            summaryView.setMaxLines(2);
            summaryView.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(summaryView, lpMatch());
        }
        header.addView(
                texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = text(rtl() ? "◂" : "▸", 16, teal, true);
        chevron.setGravity(Gravity.CENTER);
        chevron.setMinWidth(dp(40));
        LinearLayout.LayoutParams chevronLp = lpWrap();
        chevronLp.setMarginStart(dp(8));
        header.addView(chevron, chevronLp);
        section.addView(header, lpMatch());

        header.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startActivity(new Intent(FocusActivity.this, ClockCustomizeActivity.class));
                    }
                });
        return section;
    }

    // ---------- قسم الخلفية من شاشة التركيز (6.8-beta) ----------

    private View buildBackgroundSection() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());

        wrap.addView(
                infoNote(
                        "خلفية التركيز",
                        "مشاهد مدمجة أو صورة من جهازك.",
                        "اختر خلفية التركيز من هنا مباشرة: مشاهد حقيقية مدمجة، أو بدون خلفية، أو"
                            + " صورة من جهازك تُنسخ لملفات التطبيق الخاصة (حتى 8MB) بلا أي إذن"
                            + " تخزين. المعاينة فورية على الشاشة كلها."),
                lpMatch());

        // معاينة حية بالتعتيمين ونص فوقها
        FrameLayout preview = new FrameLayout(this);
        preview.setLayoutDirection(layoutDir());
        bgPreview = new ProceduralBackground(this);
        int kind = AppPrefs.focusBackgroundKind(this);
        bgPreview.configure(
                kind,
                kind == BackgroundLogic.BG_NONE
                        ? BackgroundLogic.STRENGTH_NONE
                        : BackgroundLogic.STRENGTH_FULL,
                AppPrefs.focusScrimPct(this),
                kind == BackgroundLogic.BG_NONE ? surfaceAlt : bg,
                dark);
        preview.addView(
                bgPreview,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
        TextView previewText = text("مهامي — معاينة الخلفية والتعتيم", 16, ink, true);
        previewText.setGravity(Gravity.CENTER);
        previewText.setPadding(dp(12), dp(12), dp(12), dp(12));
        preview.addView(
                previewText,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preview.setBackground(
                roundedBorder(
                        android.graphics.Color.TRANSPARENT, border, DisplayLogic.RADIUS_CARD));
        wrap.addView(preview, lpMatchTop(10));

        // مصغّرات: بدون + مدمجة + مخصصة إن وُجدت
        bgTileViews.clear();
        bgTileKinds.clear();
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        tiles.setLayoutDirection(layoutDir());
        tiles.setPaddingRelative(dp(2), dp(2), dp(12), dp(2));
        for (int i = 0; i < BackgroundLogic.BG_COUNT; i++) {
            if (i == BackgroundLogic.BG_CUSTOM && !AppPrefs.hasFocusCustomBackground(this)) {
                continue;
            }
            tiles.addView(backgroundTile(i, kind == i));
        }
        wrap.addView(horizontalScrollRow(tiles, 0), lpMatchTop(8));

        boolean hasCustom = AppPrefs.hasFocusCustomBackground(this);
        Button pick =
                secondaryButton(
                        hasCustom ? "استبدال الصورة المخصصة" : "اختيار صورة من الجهاز", teal);
        pick.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        pickBackgroundImage();
                    }
                });
        wrap.addView(pick, lpMatchTop(8));
        if (hasCustom) {
            Button delete = secondaryButton("حذف الصورة المخصصة", red);
            delete.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            AppPrefs.deleteFocusCustomBackground(FocusActivity.this);
                            toast("حُذفت الصورة المخصصة");
                            rebuild();
                        }
                    });
            wrap.addView(delete, lpMatchTop(8));
        }

        wrap.addView(backgroundSlider(true), lpMatchTop(10));
        wrap.addView(backgroundSlider(false), lpMatchTop(6));

        wrap.addView(
                infoNote(
                        "تعتيم الخلفية",
                        "تعتيم أعلى = خط أوضح وخلفية أخفت.",
                        "تعتيم أعلى = خط أوضح وخلفية أخفت. التعتيم الناعم يضيف طبقة وضبابية خفيفة"
                            + " فوق المشهد. اختيار خلفية هنا يُظهرها كاملة على التركيز؛ بقية"
                            + " الشاشات من الإعدادات."),
                lpMatchTop(4));
        return wrap;
    }

    private View backgroundTile(final int kind, boolean selected) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setLayoutDirection(layoutDir());
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(6), dp(6), dp(6), dp(6));
        tile.setBackground(roundedBorder(surface, selected ? teal : border, 12, selected ? 2 : 1));
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setContentDescription(t(BackgroundLogic.BG_NAMES_AR[kind]));
        ProceduralBackground thumb = new ProceduralBackground(this);
        thumb.setApplySoftDim(false);
        thumb.configure(
                kind,
                kind == BackgroundLogic.BG_NONE
                        ? BackgroundLogic.STRENGTH_NONE
                        : BackgroundLogic.STRENGTH_FULL,
                0,
                kind == BackgroundLogic.BG_NONE ? surfaceAlt : bg,
                dark);
        tile.addView(thumb, new LinearLayout.LayoutParams(dp(84), dp(54)));
        TextView label =
                text(
                        (selected ? "✓ " : "") + t(BackgroundLogic.BG_NAMES_AR[kind]),
                        11.5f,
                        selected ? teal : ink,
                        selected);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(label, lpMatchTop(4));
        tile.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        applyBackgroundChoice(kind);
                    }
                });
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(dp(100), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(dp(4));
        tile.setLayoutParams(lp);
        bgTileViews.add(tile);
        bgTileKinds.add(kind);
        return tile;
    }

    /**
     * تطبيق اختيار خلفية فوراً بلا إعادة بناء: الحفظ عبر AppPrefs (يفوّض لمواضع 6.7 في UiPrefs)
     * وتحديث المعاينة وخلفية الشاشة الكاملة المحقونة والمصغّرات في أماكنها.
     */
    private void applyBackgroundChoice(int kind) {
        AppPrefs.setFocusBackgroundKind(this, kind);
        if (kind != BackgroundLogic.BG_NONE) {
            AppPrefs.setFocusBackgroundOnScreen(this, BackgroundLogic.SCREEN_FOCUS, true);
        }
        int strength =
                kind == BackgroundLogic.BG_NONE
                        ? BackgroundLogic.STRENGTH_NONE
                        : BackgroundLogic.STRENGTH_FULL;
        if (bgPreview != null) {
            bgPreview.configure(
                    kind,
                    strength,
                    AppPrefs.focusScrimPct(this),
                    kind == BackgroundLogic.BG_NONE ? surfaceAlt : bg,
                    dark);
        }
        ProceduralBackground wrapper = wrapperBackground();
        if (wrapper != null) {
            wrapper.configure(kind, strength, AppPrefs.focusScrimPct(this), bg, dark);
        }
        for (int i = 0; i < bgTileViews.size(); i++) {
            boolean selected = bgTileKinds.get(i) == kind;
            View tile = bgTileViews.get(i);
            tile.setBackground(
                    roundedBorder(surface, selected ? teal : border, 12, selected ? 2 : 1));
            if (tile instanceof LinearLayout && ((LinearLayout) tile).getChildCount() > 1) {
                TextView label = (TextView) ((LinearLayout) tile).getChildAt(1);
                label.setText(
                        (selected ? "✓ " : "")
                                + t(BackgroundLogic.BG_NAMES_AR[bgTileKinds.get(i)]));
                label.setTextColor(selected ? teal : ink);
            }
        }
    }

    /** خلفية الشاشة الكاملة المحقونة مركزياً في BaseActivity. */
    private ProceduralBackground wrapperBackground() {
        View content = findViewById(android.R.id.content);
        if (content instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) content;
            if (group.getChildCount() > 0 && group.getChildAt(0) instanceof ViewGroup) {
                ViewGroup wrapper = (ViewGroup) group.getChildAt(0);
                if (wrapper.getChildCount() > 0
                        && wrapper.getChildAt(0) instanceof ProceduralBackground) {
                    return (ProceduralBackground) wrapper.getChildAt(0);
                }
            }
        }
        return null;
    }

    /**
     * منزلق تعتيم: الأساسي scrim ‏0-90 أو الناعم الإضافي 0-60. السحب يحدّث المعاينة وخلفية الشاشة
     * فوراً، ورفع الإصبع يحفظ.
     */
    private View backgroundSlider(final boolean scrim) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        final int min = scrim ? BackgroundLogic.SCRIM_MIN_PCT : BackgroundLogic.SOFT_DIM_MIN_PCT;
        final int max = scrim ? BackgroundLogic.SCRIM_MAX_PCT : BackgroundLogic.SOFT_DIM_MAX_PCT;
        final int value = scrim ? AppPrefs.focusScrimPct(this) : AppPrefs.focusSoftDimPct(this);
        final String labelAr = scrim ? "تعتيم الخلفية" : "تعتيم ناعم إضافي";
        final String templateAr = scrim ? "تعتيم الخلفية: %s٪" : "تعتيم ناعم إضافي: %s٪";
        final TextView caption = oneLine(text(tf(templateAr, value), 14, ink, false));
        wrap.addView(caption, lpMatch());
        SeekBar bar = new SeekBar(this);
        bar.setLayoutDirection(layoutDir());
        styleSeekBar(bar);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setMinHeight(dp(48));
        bar.setContentDescription(t(labelAr));
        final int[] current = {value};
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                        current[0] = min + progress;
                        caption.setText(tf(templateAr, current[0]));
                        if (!fromUser) return;
                        ProceduralBackground wrapper = wrapperBackground();
                        if (scrim) {
                            if (bgPreview != null) {
                                bgPreview.setScrimPct(current[0]);
                            }
                            if (wrapper != null) {
                                wrapper.setScrimPct(current[0]);
                            }
                        } else {
                            if (bgPreview != null) {
                                bgPreview.setSoftDimPct(current[0]);
                            }
                            if (wrapper != null) {
                                wrapper.setSoftDimPct(current[0]);
                            }
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar b) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar b) {
                        if (scrim) {
                            AppPrefs.setFocusScrimPct(FocusActivity.this, current[0]);
                        } else {
                            AppPrefs.setFocusSoftDimPct(FocusActivity.this, current[0]);
                        }
                    }
                });
        wrap.addView(bar, lpMatch());
        return wrap;
    }

    /**
     * حجم الساعة dp: مرغوب الشكل بهندسته وخطه، ملائماً لعرض الشاشة داخل حشوة العمود و46% من
     * الارتفاع حتى لا يدفع التحكم خارج الشاشة، وبلا تجاوز حواف في أي اتجاه.
     */
    private int[] clockSizeDp() {
        ClockDisplayLogic.Settings settings = ClockDisplayLogic.load(this);
        ClockDisplayLogic.StyleProfile profile = settings.profile;
        float fontFactor = effectiveFontScale() * profile.fontPct / 100f;
        int[] desired = ClockDisplayLogic.desiredSizeDp(settings.style, profile, fontFactor);
        int availW = Math.max(160, screenWidthDp() - 32);
        int availH = Math.max(180, Math.round(screenHeightDp() * 0.46f));
        return ClockIntegrationLogic.fitSizeDp(desired[0], desired[1], availW, availH);
    }

    /** إعادة تحجيم الساعة الرئيسية بعد تخصيص شكلها/حجمها. */
    private void resizeClock() {
        if (clockView == null) return;
        int[] size = clockSizeDp();
        ViewGroup.LayoutParams lp = clockView.getLayoutParams();
        if (lp == null) return;
        lp.width = dp(size[0]);
        lp.height = dp(size[1]);
        clockView.setLayoutParams(lp);
        clockView.requestLayout();
    }

    // ---------- قوالب الساعة: تصدير/استيراد SAF ----------

    @Override
    public void requestExportTemplates(String json, String suggestedName) {
        pendingClockExportJson = json;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, suggestedName);
        try {
            startActivityForResult(intent, REQUEST_CLOCK_EXPORT);
        } catch (ActivityNotFoundException e) {
            pendingClockExportJson = null;
            toast("لا يوجد تطبيق لاختيار الملفات على هذا الجهاز");
        }
    }

    @Override
    public void requestImportTemplates() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"application/json", "text/plain"});
        try {
            startActivityForResult(intent, REQUEST_CLOCK_IMPORT);
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد تطبيق لاختيار الملفات على هذا الجهاز");
        }
    }

    private void writeClockExport(Uri uri) {
        String json = pendingClockExportJson;
        pendingClockExportJson = null;
        if (json == null) return;
        try {
            OutputStream out = getContentResolver().openOutputStream(uri, "wt");
            if (out == null) throw new java.io.IOException("no stream");
            try {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
            toast("صُدّرت قوالب الساعة إلى الملف");
        } catch (Exception e) {
            toast("تعذّر كتابة ملف القوالب — لم يتغيّر شيء");
        }
    }

    private void readClockImport(final Uri uri) {
        toast("جارٍ استيراد القوالب…");
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                String text = null;
                                String error = null;
                                try {
                                    InputStream in = getContentResolver().openInputStream(uri);
                                    if (in == null) {
                                        throw new java.io.IOException("no stream");
                                    }
                                    try {
                                        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                                        byte[] chunk = new byte[8192];
                                        int read;
                                        // سقف قراءة فوق سقف الاستيراد بقليل حتى
                                        // يرفضه importJson برسالة واضحة لا بصمت
                                        int cap = ClockTemplateLogic.MAX_IMPORT_CHARS * 4 + 8192;
                                        while ((read = in.read(chunk)) > 0) {
                                            buffer.write(chunk, 0, read);
                                            if (buffer.size() > cap) break;
                                        }
                                        text =
                                                new String(
                                                        buffer.toByteArray(),
                                                        StandardCharsets.UTF_8);
                                    } finally {
                                        in.close();
                                    }
                                } catch (Exception e) {
                                    error = "تعذّرت قراءة ملف القوالب";
                                }
                                final String importedText = text;
                                final String readError = error;
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                if (readError != null) {
                                                    showClockImportError(readError);
                                                } else {
                                                    applyClockImport(importedText);
                                                }
                                            }
                                        });
                            }
                        })
                .start();
    }

    private void applyClockImport(String text) {
        List<ClockTemplateLogic.Template> imported;
        try {
            imported = ClockTemplateLogic.importJson(text, lang);
        } catch (ClockTemplateLogic.TemplateException e) {
            showClockImportError(e.getMessage());
            return;
        }
        try {
            List<ClockTemplateLogic.Template> merged =
                    ClockTemplateLogic.merge(ClockStore.loadTemplates(this), imported, false, lang);
            finishClockImport(merged, imported.size());
        } catch (ClockTemplateLogic.TemplateException e) {
            // غالباً اسم مكرر أو سقف قوالب: اعرض الخطأ واعرض
            // الاستبدال الواعي بدل الرفض الصامت
            pendingClockImport = imported;
            new AlertDialog.Builder(this, dialogTheme())
                    .setTitle(t("استيراد قوالب الساعة"))
                    .setMessage(e.getMessage())
                    .setPositiveButton(
                            t("استبدال المكرر"),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int which) {
                                    retryClockImportReplacing();
                                }
                            })
                    .setNegativeButton(
                            t("إلغاء"),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int which) {
                                    pendingClockImport = null;
                                }
                            })
                    .show();
        }
    }

    private void retryClockImportReplacing() {
        List<ClockTemplateLogic.Template> imported = pendingClockImport;
        pendingClockImport = null;
        if (imported == null) return;
        try {
            List<ClockTemplateLogic.Template> merged =
                    ClockTemplateLogic.merge(ClockStore.loadTemplates(this), imported, true, lang);
            finishClockImport(merged, imported.size());
        } catch (ClockTemplateLogic.TemplateException e) {
            showClockImportError(e.getMessage());
        }
    }

    private void finishClockImport(List<ClockTemplateLogic.Template> merged, int count) {
        ClockStore.saveTemplates(this, merged);
        AppPrefs.setFocusSectionExpanded(this, "clock", true);
        toast(tf("استُوردت قوالب الساعة (%s)", count));
        rebuild();
    }

    private void showClockImportError(String message) {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("استيراد قوالب الساعة"))
                .setMessage(message)
                .setPositiveButton(t("حسناً"), null)
                .show();
    }

    private void pickBackgroundImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQUEST_BG_IMAGE);
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد تطبيق لاختيار الصور على هذا الجهاز");
        }
    }

    /** اختيار صوت محلي من الجهاز عبر SAF (يستدعيه SoundUi). */
    void pickLocalSound() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        try {
            startActivityForResult(intent, REQUEST_LOCAL_SOUND);
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد تطبيق لاختيار الملفات على هذا الجهاز");
        }
    }

    /** اختيار صوت ثوانٍ مخصص قصير عبر SAF (يستدعيه SoundUi). */
    void pickTickSound() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        try {
            startActivityForResult(intent, REQUEST_TICK_SOUND);
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد تطبيق لاختيار الملفات على هذا الجهاز");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CLOCK_EXPORT || requestCode == REQUEST_CLOCK_IMPORT) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                pendingClockExportJson = null;
                toast("أُلغي الاختيار — لم يتغيّر شيء");
                return;
            }
            if (requestCode == REQUEST_CLOCK_EXPORT) {
                writeClockExport(data.getData());
            } else {
                readClockImport(data.getData());
            }
            return;
        }
        if (requestCode == REQUEST_TICK_SOUND) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                toast("أُلغي الاختيار — لم يتغيّر شيء");
                return;
            }
            final Uri tickUri = data.getData();
            toast("جارٍ نسخ الصوت…");
            new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    final int result =
                                            CustomSoundStore.importCustom(
                                                    FocusActivity.this,
                                                    CustomSoundLogic.SLOT_TICK,
                                                    tickUri);
                                    runOnUiThread(
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    toast(
                                                            CustomSoundUi.importResultMessageAr(
                                                                    CustomSoundLogic.SLOT_TICK,
                                                                    result));
                                                    if (result == CustomSoundLogic.IMPORT_OK) {
                                                        TickSoundService.previewTick(
                                                                FocusActivity.this);
                                                    }
                                                    rebuild();
                                                }
                                            });
                                }
                            })
                    .start();
            return;
        }
        if (requestCode != REQUEST_BG_IMAGE && requestCode != REQUEST_LOCAL_SOUND) {
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            toast("أُلغي الاختيار — لم يتغيّر شيء");
            return;
        }
        final Uri uri = data.getData();
        if (requestCode == REQUEST_BG_IMAGE) {
            toast("جارٍ نسخ الصورة…");
            new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    final int result =
                                            ProceduralBackground.copyCustomImage(
                                                    FocusActivity.this, uri);
                                    runOnUiThread(
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    if (result == ProceduralBackground.COPY_OK) {
                                                        AppPrefs.setFocusBackgroundKind(
                                                                FocusActivity.this,
                                                                BackgroundLogic.BG_CUSTOM);
                                                        AppPrefs.setFocusBackgroundOnScreen(
                                                                FocusActivity.this,
                                                                BackgroundLogic.SCREEN_FOCUS,
                                                                true);
                                                        AppPrefs.setFocusSectionExpanded(
                                                                FocusActivity.this,
                                                                "background",
                                                                true);
                                                        toast("حُفظت الصورة المخصصة وطُبّقت");
                                                    } else if (result
                                                            == ProceduralBackground
                                                                    .COPY_TOO_LARGE) {
                                                        toast(
                                                                "الصورة أكبر من 8MB — اختر صورة"
                                                                    + " أصغر");
                                                    } else if (result
                                                            == ProceduralBackground
                                                                    .COPY_NOT_IMAGE) {
                                                        toast("الملف المختار ليس صورة صالحة");
                                                    } else {
                                                        toast("تعذّر نسخ الصورة — لم يتغيّر شيء");
                                                    }
                                                    rebuild();
                                                }
                                            });
                                }
                            })
                    .start();
            return;
        }
        // صوت محلي: نسخ بسقف صارم وتحقق صيغة في خيط خلفي
        toast("جارٍ نسخ الصوت…");
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                final SoundLogic.LocalSoundMeta[] outMeta =
                                        new SoundLogic.LocalSoundMeta[1];
                                final int result =
                                        AmbientEngine.importLocalSound(
                                                FocusActivity.this, uri, outMeta);
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                if (result == AmbientEngine.IMPORT_OK) {
                                                    AppPrefs.setFocusSectionExpanded(
                                                            FocusActivity.this, "sound", true);
                                                    toast("أُضيف الصوت المحلي إلى الخلاط");
                                                } else if (result
                                                        == AmbientEngine.IMPORT_TOO_LARGE) {
                                                    toast(
                                                            "الصوت أكبر من السقف (16MB للملف و64MB"
                                                                + " للمجموع) — اختر ملفاً أصغر");
                                                } else if (result
                                                        == AmbientEngine.IMPORT_UNSUPPORTED) {
                                                    toast(
                                                            "صيغة الصوت غير مدعومة على هذا الجهاز —"
                                                                + " جرّب MP3 أو M4A أو OGG أو WAV");
                                                } else if (result == AmbientEngine.IMPORT_FULL) {
                                                    toast(
                                                            "بلغت سقف الأصوات المحلية (12) — احذف"
                                                                + " صوتاً أولاً");
                                                } else {
                                                    toast("تعذّر نسخ الصوت — لم يتغيّر شيء");
                                                }
                                                rebuild();
                                            }
                                        });
                            }
                        })
                .start();
    }

    /** تسمية سطر واحد مع قصّ … بدل كسر النص وتضخيم الارتفاع. */
    private <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private LinearLayout.LayoutParams weightedLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private TextView modeChip(String label, final int mode) {
        boolean selected = FocusStore.mode(this) == mode;
        TextView chip = oneLine(text(label, 14, selected ? textOn(teal) : ink, selected));
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(dp(48));
        // رقاقة موزونة العرض: تصغير تلقائي محدود حتى تتسع
        // كلمة طويلة كاملة بدل قصّها/انقسامها في نصف الشاشة.
        applyTextDefaults(chip, DisplayLogic.TEXT_LABEL);
        applyLabelAutoSize(chip, 14f * UiPrefs.fontScale(this));
        int padV = dp(DisplayLogic.labelPadVDp(6, 14f, effectiveFontScale(), lang));
        chip.setPadding(dp(6), padV, dp(6), padV);
        chip.setBackground(
                selected
                        ? roundedBorder(
                                teal,
                                BackgroundLogic.mix(teal, border, 35),
                                DisplayLogic.RADIUS_PILL)
                        : roundedBorder(surface, border, DisplayLogic.RADIUS_PILL));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (FocusStore.editLocked(FocusActivity.this)) {
                            showEditLockedMessage();
                            return;
                        }
                        if (FocusStore.mode(FocusActivity.this) == mode) return;
                        String uuid = FocusStore.taskUuid(FocusActivity.this);
                        String title = FocusStore.taskTitle(FocusActivity.this);
                        if (mode == PomodoroLogic.MODE_POMODORO) {
                            FocusStore.newPomodoroSession(FocusActivity.this, uuid, title);
                        } else {
                            FocusStore.newFreeSession(FocusActivity.this, uuid, title, 25 * 60);
                        }
                        rebuild();
                    }
                });
        LinearLayout.LayoutParams lp = weightedLp();
        lp.setMarginEnd(dp(6));
        chip.setLayoutParams(lp);
        return chip;
    }

    private View freeDurationControls() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        wrap.addView(oneLine(text("مدة الجلسة", 12.5f, muted, true)));

        LinearLayout presetsRow = new LinearLayout(this);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        presetsRow.setLayoutDirection(layoutDir());
        int plannedMinutes = FocusStore.plannedSeconds(this) / 60;
        for (final int minutes : PRESETS) {
            boolean selected = minutes == plannedMinutes;
            TextView chip =
                    oneLine(
                            text(
                                    tf("%s دقيقة", minutes),
                                    14,
                                    selected ? textOn(teal) : ink,
                                    selected));
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(48));
            chip.setPadding(dp(6), dp(6), dp(6), dp(6));
            chip.setBackground(
                    selected
                            ? roundedBorder(
                                    teal,
                                    BackgroundLogic.mix(teal, border, 35),
                                    DisplayLogic.RADIUS_PILL)
                            : roundedBorder(surface, border, DisplayLogic.RADIUS_PILL));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (!FocusStore.setPlanned(FocusActivity.this, minutes * 60)
                                    && FocusStore.editLocked(FocusActivity.this)) {
                                showEditLockedMessage();
                                return;
                            }
                            rebuild();
                        }
                    });
            LinearLayout.LayoutParams lp = weightedLp();
            lp.setMarginEnd(dp(6));
            presetsRow.addView(chip, lp);
        }
        wrap.addView(presetsRow, lpMatchTop(8));

        LinearLayout customRow = new LinearLayout(this);
        customRow.setOrientation(LinearLayout.HORIZONTAL);
        customRow.setLayoutDirection(layoutDir());
        final EditText customField = inputField("مدة مخصصة بالدقائق (1–480)", false, false);
        customField.setInputType(InputType.TYPE_CLASS_NUMBER);
        customRow.addView(customField, weightedLp());
        Button customButton = secondaryButton("تعيين", teal);
        LinearLayout.LayoutParams customBtnLp = lpWrap();
        customBtnLp.setMarginStart(dp(8));
        customButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        int minutes;
                        try {
                            minutes = Integer.parseInt(customField.getText().toString().trim());
                        } catch (NumberFormatException e) {
                            customField.setError(t("اكتب عدد دقائق صحيحاً"));
                            return;
                        }
                        if (minutes < 1 || minutes > 480) {
                            customField.setError(t("المدة بين 1 و480 دقيقة"));
                            return;
                        }
                        if (!FocusStore.setPlanned(FocusActivity.this, minutes * 60)
                                && FocusStore.editLocked(FocusActivity.this)) {
                            showEditLockedMessage();
                            return;
                        }
                        rebuild();
                    }
                });
        customRow.addView(customButton, customBtnLp);
        wrap.addView(customRow, lpMatchTop(8));
        return wrap;
    }

    private void chooseTask() {
        if (FocusStore.editLocked(this)) {
            showEditLockedMessage();
            return;
        }
        TaskDb db = new TaskDb(this);
        final List<Task> open = new ArrayList<>();
        try {
            for (Task t : db.getVisibleTasks()) {
                if (!t.done) open.add(t);
            }
        } finally {
            db.close();
        }
        String[] labels = new String[open.size() + 1];
        labels[0] = t("تركيز عام (دون مهمة)");
        for (int i = 0; i < open.size(); i++) labels[i + 1] = open.get(i).title;
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("اختر مهمة التركيز"))
                .setItems(
                        labels,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                String uuid = which == 0 ? null : open.get(which - 1).uuid;
                                String title = which == 0 ? "" : open.get(which - 1).title;
                                if (FocusStore.mode(FocusActivity.this)
                                        == PomodoroLogic.MODE_POMODORO) {
                                    FocusStore.newPomodoroSession(FocusActivity.this, uuid, title);
                                } else {
                                    FocusStore.newFreeSession(
                                            FocusActivity.this,
                                            uuid,
                                            title,
                                            FocusStore.plannedSeconds(FocusActivity.this));
                                }
                                rebuild();
                            }
                        })
                .show();
    }

    // ---------- إعدادات بومودورو ----------

    /** رسالة قفل التعديل الصارم مع الوقت المتبقي (6.13-beta). */
    private void showEditLockedMessage() {
        String remaining =
                StrictLockLogic.formatRemaining(FocusStore.editLockRemainingMillis(this));
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("التعديل مقفل — الوضع الصارم"))
                .setMessage(
                        tf(
                                "الوضع الصارم: التعديل مقفل حتى تنتهي مرحلة التركيز الحالية. الوقت"
                                    + " المتبقي: %s",
                                remaining))
                .setPositiveButton(t("حسناً"), null)
                .show();
    }

    private void showSettingsDialog() {
        if (FocusStore.editLocked(this)) {
            showEditLockedMessage();
            return;
        }
        final PomodoroLogic.Settings s = AppPrefs.pomodoroSettings(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(layoutDir());
        form.setPadding(dp(16), dp(4), dp(16), dp(0));

        final EditText workField = numberField(form, "مدة التركيز (دقائق)", s.workMinutes);
        final EditText shortField =
                numberField(form, "الاستراحة القصيرة (دقائق)", s.shortBreakMinutes);
        final EditText longField =
                numberField(form, "الاستراحة الطويلة (دقائق)", s.longBreakMinutes);
        final EditText roundsField =
                numberField(form, "الجولات قبل الاستراحة الطويلة", s.roundsBeforeLong);

        final CheckBox autoBreak = checkRow("بدء الاستراحة تلقائياً", s.autoStartBreak);
        final CheckBox autoWork = checkRow("بدء التركيز التالي تلقائياً", s.autoStartWork);
        final LinearLayout strictRow =
                checkRowWithInfo(
                        "الوضع الصارم",
                        "الوضع الصارم (لا إيقاف/إنهاء أثناء العمل)",
                        AppPrefs.strictMode(this));
        final CheckBox strict = (CheckBox) strictRow.getTag();
        final LinearLayout blockRow =
                checkRowWithInfo(
                        "حظر التطبيقات",
                        "حظر التطبيقات المختارة أثناء العمل",
                        AppPrefs.blockEnabled(this));
        final CheckBox block = (CheckBox) blockRow.getTag();
        final LinearLayout lockRow =
                checkRowWithInfo(
                        "قفل على مهامي",
                        "قفل على مهامي (داخل الوضع الصارم)",
                        AppPrefs.lockOnApp(this));
        final CheckBox lockOnApp = (CheckBox) lockRow.getTag();
        final LinearLayout dndRow =
                checkRowWithInfo(
                        "عدم الإزعاج",
                        "عدم الإزعاج أثناء مرحلة العمل",
                        AppPrefs.dndDuringFocus(this));
        final CheckBox dnd = (CheckBox) dndRow.getTag();
        // تفعيل الصارم أثناء مرحلة عمل بدأت يقفل التعديل فوراً عند
        // الحفظ، فيحتاج تأكيداً صريحاً كبدء جلسة صارمة (6.13-beta)
        final boolean[] strictConfirmShown = {false};
        strict.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(
                            android.widget.CompoundButton button, boolean checked) {
                        if (!checked) {
                            // القفل داخل الصارم: إطفاؤه يطفئ القفل معه
                            if (lockOnApp.isChecked()) lockOnApp.setChecked(false);
                            return;
                        }
                        if (strictConfirmShown[0]
                                || lockOnApp.isChecked()
                                || AppPrefs.strictMode(FocusActivity.this)
                                || !FocusStore.hasSession(FocusActivity.this)
                                || FocusStore.currentPhase(FocusActivity.this)
                                        != PomodoroLogic.PHASE_WORK
                                || !FocusStore.isStarted(FocusActivity.this)) {
                            return;
                        }
                        strictConfirmShown[0] = true;
                        new AlertDialog.Builder(FocusActivity.this, dialogTheme())
                                .setTitle(t("تفعيل الوضع الصارم الآن؟"))
                                .setMessage(
                                        t(
                                                "أثناء مرحلة التركيز لن تستطيع إيقاف المؤقّت أو"
                                                    + " إنهاء الجلسة مبكراً، ولن تستطيع تعديل قائمة"
                                                    + " التطبيقات المحظورة أو إعدادات الحظر"
                                                    + " والمؤقّت أو مدد المراحل حتى تنتهي مرحلة"
                                                    + " التركيز. مخرج الطوارئ الوحيد: تعطيل خدمة"
                                                    + " «مهامي» من إعدادات أندرويد ← إمكانية"
                                                    + " الوصول."))
                                .setPositiveButton(t("تفعيل الوضع الصارم"), null)
                                .setNegativeButton(
                                        t("إلغاء"),
                                        new DialogInterface.OnClickListener() {
                                            @Override
                                            public void onClick(DialogInterface d, int w) {
                                                strict.setChecked(false);
                                            }
                                        })
                                .setOnCancelListener(
                                        new DialogInterface.OnCancelListener() {
                                            @Override
                                            public void onCancel(DialogInterface d) {
                                                strict.setChecked(false);
                                            }
                                        })
                                .show();
                    }
                });
        form.addView(autoBreak);
        form.addView(autoWork);
        form.addView(
                infoNote(
                        "أصوات التركيز",
                        "نغمات المراحل والاهتزاز وصوت الخلفية.",
                        "نغمات المراحل والاهتزاز وصوت الخلفية تُضبط من قسم «أصوات التركيز» في شاشة"
                            + " التركيز"),
                lpMatchTop(8));
        form.addView(strictRow);
        form.addView(blockRow);
        // قفل مهامي مستقل عن الحظر وداخل الصارم: تفعيله أثناء
        // مرحلة عمل بدأت يقفل فوراً عند الحفظ فيحتاج التأكيد
        // الكامل نفسه كبدء جلسة مقفلة.
        final boolean[] lockConfirmShown = {false};
        lockOnApp.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(
                            android.widget.CompoundButton button, boolean checked) {
                        if (!checked) return;
                        strict.setChecked(true);
                        if (lockConfirmShown[0]
                                || AppPrefs.lockOnApp(FocusActivity.this)
                                || !FocusStore.hasSession(FocusActivity.this)
                                || FocusStore.currentPhase(FocusActivity.this)
                                        != PomodoroLogic.PHASE_WORK
                                || !FocusStore.isStarted(FocusActivity.this)) {
                            return;
                        }
                        lockConfirmShown[0] = true;
                        new AlertDialog.Builder(FocusActivity.this, dialogTheme())
                                .setTitle(t("تفعيل القفل على مهامي الآن؟"))
                                .setMessage(t(LockOnAppLogic.CONFIRM_MESSAGE_AR))
                                .setPositiveButton(t("تفعيل القفل على مهامي"), null)
                                .setNegativeButton(
                                        t("إلغاء"),
                                        new DialogInterface.OnClickListener() {
                                            @Override
                                            public void onClick(DialogInterface d, int w) {
                                                lockOnApp.setChecked(false);
                                                strict.setChecked(
                                                        AppPrefs.strictMode(FocusActivity.this));
                                            }
                                        })
                                .setOnCancelListener(
                                        new DialogInterface.OnCancelListener() {
                                            @Override
                                            public void onCancel(DialogInterface d) {
                                                lockOnApp.setChecked(false);
                                                strict.setChecked(
                                                        AppPrefs.strictMode(FocusActivity.this));
                                            }
                                        })
                                .show();
                    }
                });
        form.addView(lockRow);
        form.addView(
                infoNote(
                        "القفل على مهامي",
                        "مستوى مستقل عن حظر التطبيقات.",
                        "مستوى مستقل عن حظر التطبيقات المختارة: يعمل حتى لو كان الحظر متوقفاً أو لم"
                            + " تختر تطبيقات. أثناء مرحلة عمل صارمة تُثبَّت الشاشة على مهامي ويعيدك"
                            + " التطبيق فوراً إن حاولت فتح غيره."),
                lpMatchTop(4));
        form.addView(dndRow);

        if (!FocusStore.hasDndAccess(this)) {
            form.addView(
                    infoNote(
                            "عدم الإزعاج",
                            "يحتاج إذناً من إعدادات أندرويد.",
                            "عدم الإزعاج يحتاج إذناً من إعدادات أندرويد (الوصول إلى عدم الإزعاج)."
                                + " سيُعاد لوضعه السابق بعد الجلسة."),
                    lpMatchTop(6));
            Button grant = smallButton("فتح إعدادات عدم الإزعاج", indigo);
            grant.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            try {
                                startActivity(
                                        new Intent(
                                                Settings
                                                        .ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                            } catch (Exception e) {
                                toast("تعذّر فتح الإعدادات على هذا الجهاز");
                            }
                        }
                    });
            form.addView(grant);
        }

        ScrollView formScroll = new ScrollView(this);
        formScroll.setClipToPadding(false);
        form.setPadding(dp(16), dp(4), dp(16), dp(20));
        formScroll.addView(form);
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("إعدادات بومودورو والتركيز"))
                        .setView(formScroll)
                        .setPositiveButton(
                                t("حفظ"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        PomodoroLogic.Settings updated =
                                                new PomodoroLogic.Settings();
                                        updated.workMinutes = parseOr(workField, s.workMinutes);
                                        updated.shortBreakMinutes =
                                                parseOr(shortField, s.shortBreakMinutes);
                                        updated.longBreakMinutes =
                                                parseOr(longField, s.longBreakMinutes);
                                        updated.roundsBeforeLong =
                                                parseOr(roundsField, s.roundsBeforeLong);
                                        updated.autoStartBreak = autoBreak.isChecked();
                                        updated.autoStartWork = autoWork.isChecked();
                                        boolean applied =
                                                AppPrefs.setPomodoroSettings(
                                                        FocusActivity.this, updated);
                                        applied =
                                                AppPrefs.setStrictMode(
                                                                FocusActivity.this,
                                                                strict.isChecked()
                                                                        || lockOnApp.isChecked())
                                                        && applied;
                                        applied =
                                                AppPrefs.setLockOnApp(
                                                                FocusActivity.this,
                                                                lockOnApp.isChecked())
                                                        && applied;
                                        applied =
                                                AppPrefs.setBlockEnabled(
                                                                FocusActivity.this,
                                                                block.isChecked())
                                                        && applied;
                                        applied =
                                                AppPrefs.setDndDuringFocus(
                                                                FocusActivity.this, dnd.isChecked())
                                                        && applied;
                                        if (!applied && FocusStore.editLocked(FocusActivity.this)) {
                                            // بدأت مرحلة عمل صارمة أثناء فتح الحوار
                                            showEditLockedMessage();
                                            rebuild();
                                            return;
                                        }
                                        FocusStore.applyDnd(FocusActivity.this);
                                        if (!FocusStore.isStarted(FocusActivity.this)
                                                && FocusStore.mode(FocusActivity.this)
                                                        == PomodoroLogic.MODE_POMODORO) {
                                            FocusStore.newPomodoroSession(
                                                    FocusActivity.this,
                                                    FocusStore.taskUuid(FocusActivity.this),
                                                    FocusStore.taskTitle(FocusActivity.this));
                                        }
                                        toast("حُفظت الإعدادات");
                                        rebuild();
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    private EditText numberField(LinearLayout form, String label, int value) {
        TextView labelView = oneLine(text(label, 12.5f, muted, true));
        LinearLayout.LayoutParams labelLp = lpMatch();
        labelLp.topMargin = dp(8);
        form.addView(labelView, labelLp);
        EditText field = inputField("", false, false);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setText(String.valueOf(value));
        form.addView(field, lpMatchTop(4));
        return field;
    }

    private int parseOr(EditText field, int fallback) {
        try {
            return Integer.parseInt(field.getText().toString().trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ---------- التحكم ----------

    private void onToggle() {
        if (!FocusStore.hasSession(this)) return;
        if (FocusStore.isRunning(this)) {
            if (FocusStore.pause(this)) {
                toast("أُوقف المؤقّت مؤقتاً");
            } else {
                toast("الوضع الصارم: لا إيقاف أثناء مرحلة التركيز");
            }
            rebuild();
        } else if (AppPrefs.strictMode(this)
                && (FocusStore.currentPhase(this) == PomodoroLogic.PHASE_WORK
                        // بدء استراحة مع قفل مهامي: مرحلة العمل
                        // التالية قد تبدأ تلقائياً مقفلة، فالتأكيد
                        // قبل الجلسة كلها لا عندها فقط
                        || AppPrefs.lockOnApp(this))) {
            // تأكيد واضح قبل بدء/استئناف مرحلة عمل صارمة: يشرح
            // قفل التعديل ومخرج الطوارئ الوحيد (6.13-beta)،
            // ومع قفل مهامي عدم الخروج وحدّ مدير الجهاز بصدق.
            boolean lock = AppPrefs.lockOnApp(this);
            new AlertDialog.Builder(this, dialogTheme())
                    .setTitle(t(lock ? "بدء جلسة مقفلة على مهامي؟" : "بدء جلسة صارمة؟"))
                    .setMessage(
                            t(
                                    lock
                                            ? LockOnAppLogic.CONFIRM_MESSAGE_AR
                                            : "أثناء مرحلة التركيز لن تستطيع إيقاف المؤقّت أو إنهاء"
                                                  + " الجلسة مبكراً، ولن تستطيع تعديل قائمة"
                                                  + " التطبيقات المحظورة أو إعدادات الحظر والمؤقّت"
                                                  + " أو مدد المراحل حتى تنتهي مرحلة التركيز. مخرج"
                                                  + " الطوارئ الوحيد: تعطيل خدمة «مهامي» من إعدادات"
                                                  + " أندرويد ← إمكانية الوصول."))
                    .setPositiveButton(
                            t(lock ? "بدء الجلسة المقفلة" : "بدء الجلسة الصارمة"),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    doStart();
                                }
                            })
                    .setNegativeButton(t("إلغاء"), null)
                    .show();
        } else {
            doStart();
        }
    }

    private void doStart() {
        if (FocusStore.mode(this) == PomodoroLogic.MODE_FREE
                && FocusStore.remainingMillis(this) <= 0
                && FocusStore.isStarted(this)) {
            FocusStore.newFreeSession(
                    this,
                    FocusStore.taskUuid(this),
                    FocusStore.taskTitle(this),
                    FocusStore.plannedSeconds(this));
        }
        requestNotificationPermissionIfNeeded();
        FocusStore.ensureChannel(this);
        boolean wasStarted = FocusStore.isStarted(this);
        boolean finishedPending = FocusStore.isFinishedPending(this);
        int phase = FocusStore.currentPhase(this);
        FocusStore.start(this);
        LockOnApp.applyPinning(this);
        AmbientEngine.onManualStart(this, phase, wasStarted, finishedPending);
        toast(
                FocusStore.currentPhase(this) == PomodoroLogic.PHASE_WORK
                        ? "بدأ التركيز — بالتوفيق"
                        : "بدأت الاستراحة — ارتاح قليلاً");
        rebuild();
    }

    private void onReset() {
        if (FocusStore.resetCurrentPhase(this)) {
            toast("أُعيد تعيين المرحلة الحالية");
        } else {
            toast("الوضع الصارم يمنع إعادة التعيين أثناء العمل");
        }
        rebuild();
    }

    private void onEndEarly() {
        if (!FocusStore.isStarted(this)) {
            toast("لم تبدأ الجلسة بعد");
            return;
        }
        final int elapsedMinutes =
                FocusStore.currentPhase(this) == PomodoroLogic.PHASE_WORK
                        ? (int) (FocusStore.elapsedSeconds(this) / 60)
                        : 0;
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("إنهاء الجلسة الآن؟"))
                .setMessage(
                        elapsedMinutes > 0
                                ? tf("ستُسجَّل %s دقيقة تركيز من المرحلة الحالية.", elapsedMinutes)
                                : t("لن تُسجَّل دقائق إضافية من المرحلة الحالية."))
                .setPositiveButton(
                        t("إنهاء"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                int credited = FocusStore.endSessionEarly(FocusActivity.this);
                                if (credited < 0) {
                                    toast("الوضع الصارم يمنع إنهاء مرحلة العمل");
                                    rebuild();
                                    return;
                                }
                                toast(
                                        credited > 0
                                                ? tf("سُجّلت %s دقيقة تركيز. أحسنت", credited)
                                                : "انتهت الجلسة");
                                AmbientEngine.onSessionEnded(FocusActivity.this);
                                FocusStore.newPomodoroSession(FocusActivity.this, null, "");
                                rebuild();
                            }
                        })
                .setNegativeButton(t("متابعة"), null)
                .show();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        }
    }

    // ---------- العرض ----------

    private void tick() {
        if (clockView == null || toggleButton == null) return;
        FocusStore.AdvanceResult result = FocusStore.advanceIfDue(this);
        // انتهاء مرحلة العمل يفك التثبيت فوراً ولو بقينا هنا؛
        // وبدء مرحلة مقفلة تالية يعيد تثبيتها.
        LockOnApp.applyPinning(this);
        if (result.transitions > 0) {
            rebuild();
            maybeShowFinishedDialog();
            return;
        }
        if (FocusStore.currentPhase(this) != lastPhase
                || FocusStore.isRunning(this) != lastRunning) {
            rebuild();
            return;
        }
        long remainingMs = Math.max(0L, FocusStore.remainingMillis(this));
        long totalMs = Math.max(1000L, FocusStore.plannedSeconds(this) * 1000L);
        long elapsedMs = Math.max(0L, Math.min(totalMs, totalMs - remainingMs));

        int phase = FocusStore.currentPhase(this);
        boolean pomodoro = FocusStore.mode(this) == PomodoroLogic.MODE_POMODORO;
        String phaseLabelAr = pomodoro ? PomodoroLogic.phaseLabel(phase) : "مؤقّت حر";
        phaseView.setText(t(phaseLabelAr));
        int phaseColor = PomodoroLogic.isBreak(phase) ? amber : teal;

        // عقد عرض الساعة (مسار ب) حرفياً: تحديث عند كل tick
        // ‏(250ms)؛ العرض يحرّك نفسه ذاتياً أثناء التشغيل، فلا
        // حاجة لمؤقّت أسرع يستنزف البطارية. round في العقد
        // جولات مكتملة (كما وثّقه مسار ب)، وصفر/صفر للمؤقّت الحر.
        PomodoroLogic.Settings clockSettings = AppPrefs.pomodoroSettings(this);
        int totalRounds = pomodoro ? Math.max(1, clockSettings.roundsBeforeLong) : 0;
        int round = pomodoro ? Math.max(0, FocusStore.completedRounds(this)) : 0;
        // ألوان الساعة من بروفيل شكلها؛ الشاشة تمرّر المرحلة فقط
        clockView.setColorPhase(phase);
        clockView.setTimerState(
                t(phaseLabelAr),
                remainingMs,
                totalMs,
                elapsedMs,
                FocusStore.isRunning(this),
                round,
                totalRounds);
        phaseView.setTextColor(phaseColor);
        if (pillPhase != phase) {
            pillPhase = phase;
            phaseView.setBackground(
                    roundedBorder(
                            BackgroundLogic.tintOn(phaseColor, surface),
                            BackgroundLogic.mix(phaseColor, border, 45),
                            DisplayLogic.RADIUS_PILL));
        }

        if (pomodoro) {
            PomodoroLogic.Settings s = AppPrefs.pomodoroSettings(this);
            int done = FocusStore.completedRounds(this);
            android.text.SpannableStringBuilder dots = new android.text.SpannableStringBuilder();
            for (int i = 0; i < s.roundsBeforeLong; i++) {
                if (i > 0) dots.append("  ");
                int start = dots.length();
                dots.append("●");
                dots.setSpan(
                        new android.text.style.ForegroundColorSpan(
                                i < done
                                        ? (UiPrefs.dotInnerColor(this) != 0
                                                ? UiPrefs.dotInnerColor(this)
                                                : teal)
                                        : (UiPrefs.dotOuterColor(this) != 0
                                                ? UiPrefs.dotOuterColor(this)
                                                : ink)),
                        start,
                        dots.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            roundsView.setTextSize(20);
            roundsView.setShadowLayer(
                    dp(6),
                    0,
                    0,
                    UiPrefs.dotOuterColor(this) != 0 ? UiPrefs.dotOuterColor(this) : 0xFF14100C);
            roundsView.setText(dots);
            roundsView.setVisibility(View.VISIBLE);
        } else {
            roundsView.setVisibility(View.GONE);
        }

        boolean running = FocusStore.isRunning(this);
        boolean started = FocusStore.isStarted(this);
        boolean strict = FocusStore.strictLocked(this);
        if (running) {
            toggleButton.setText(t(strict ? "جارٍ التركيز — الوضع الصارم" : "إيقاف مؤقت"));
            toggleButton.setEnabled(!strict);
            stateView.setText(
                    t(
                            phase == PomodoroLogic.PHASE_WORK
                                    ? "جارٍ التركيز… مهمة واحدة فقط"
                                    : "استراحة — ابتعد عن الشاشة وحرّك جسمك"));
        } else if (started && remainingMs > 0) {
            toggleButton.setText(t("استئناف"));
            toggleButton.setEnabled(true);
            stateView.setText(t("المؤقّت متوقف مؤقتاً"));
        } else if (FocusStore.isFinishedPending(this)) {
            toggleButton.setText(
                    phase == PomodoroLogic.PHASE_WORK
                            ? t("بدء جولة التركيز")
                            : tf("بدء %s", t(PomodoroLogic.phaseLabel(phase))));
            toggleButton.setEnabled(true);
            stateView.setText(t("انتهت المرحلة السابقة — المرحلة التالية بانتظارك"));
        } else {
            toggleButton.setText(
                    phase == PomodoroLogic.PHASE_WORK
                            ? t("بدء التركيز")
                            : tf("بدء %s", t(PomodoroLogic.phaseLabel(phase))));
            toggleButton.setEnabled(true);
            stateView.setText(
                    t(pomodoro ? "بومودورو: ركّز، ثم استرح، وكرر" : "اختر مدة واضغط بدء التركيز"));
        }
    }

    private void maybeShowFinishedDialog() {
        if (dialogShowing || !FocusStore.isFinishedPending(this)) return;
        int kind = FocusStore.pendingKind(this);
        if (kind != FocusStore.PENDING_FREE_FINISHED
                && kind != FocusStore.PENDING_WORK_FINISHED
                && kind != FocusStore.PENDING_CYCLE_COMPLETED) {
            return;
        }
        dialogShowing = true;
        FocusStore.clearFinishedPending(this);
        final String uuid = FocusStore.taskUuid(this);
        int minutes = FocusStore.lastCreditedMinutes(this);
        String message;
        if (kind == FocusStore.PENDING_CYCLE_COMPLETED) {
            message =
                    tf(
                            "أكملت دورة بومودورو كاملة على «%s». أحسنت!\n" + "هل أكملت المهمة؟",
                            FocusStore.taskTitleDisplay(this));
        } else {
            message =
                    tf(
                            "أنجزت %s دقيقة تركيز على «%s» وسُجّلت عليها.\n" + "هل أكملت المهمة؟",
                            Math.max(1, minutes), FocusStore.taskTitleDisplay(this));
        }
        AlertDialog.Builder builder =
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(
                                t(
                                        kind == FocusStore.PENDING_CYCLE_COMPLETED
                                                ? "دورة مكتملة"
                                                : "انتهت مرحلة التركيز"))
                        .setMessage(message)
                        .setNegativeButton(
                                t("ليس بعد"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        dialogShowing = false;
                                        rebuild();
                                    }
                                })
                        .setOnCancelListener(
                                new DialogInterface.OnCancelListener() {
                                    @Override
                                    public void onCancel(DialogInterface d) {
                                        dialogShowing = false;
                                    }
                                });
        if (uuid != null) {
            builder.setPositiveButton(
                    t("نعم، إكمال المهمة"),
                    new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            dialogShowing = false;
                            TaskDb db = new TaskDb(FocusActivity.this);
                            try {
                                db.setDoneByUuid(uuid, true);
                            } finally {
                                db.close();
                            }
                            if (SyncManager.isLinked(FocusActivity.this)) {
                                SyncManager.syncNowAsync(FocusActivity.this, null);
                            }
                            toast("أُكملت المهمة — أحسنت");
                            rebuild();
                        }
                    });
        } else {
            builder.setPositiveButton(
                    t("حسناً"),
                    new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            dialogShowing = false;
                            rebuild();
                        }
                    });
        }
        builder.show();
    }
}
