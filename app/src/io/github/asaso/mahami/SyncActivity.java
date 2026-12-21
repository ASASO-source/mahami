package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * صفحات إعداد التكاملات (0.6.31): كل تكامل صفحة مستقلة بخياراته وحده — Google Drive (ملف المزامنة
 * وحالته وهويته وسجله والنسخ اليدوي/التلقائي والبدائل اليدوية)، Google Tasks وحده، Microsoft To Do
 * وحده، الجسر العام JSON/CSV/Markdown وحده، وحزم اللغات وحدها (تصدير/استيراد/تطبيق/حذف). تفتح صفوف
 * الإعدادات الصفحة بـ extra باسم "integration_page" وقيمة drive/google/ microsoft/bridge/languages؛
 * والفتح دون extra (درج/روابط قديمة) يعرض قائمة التكاملات بملخص حالة كل منها ومنها تصل لكل صفحة.
 * روابط settings_hint القديمة تفتح صفحة تكاملها وتتمرر لقسمها داخلها.
 *
 * <p>شرح صادق للمستخدم: «آخر رفع» يعني كتابة التطبيق في الملف والتحقق منها بقراءة راجعة؛ رفع تطبيق
 * Drive نفسه للملف إلى الخادم قد يتأخر.
 */
public class SyncActivity extends BaseActivity {

    private static final int REQUEST_CREATE = 101;
    private static final int REQUEST_OPEN = 102;
    private static final int REQUEST_BACKUP_EXPORT = 103;
    private static final int REQUEST_BACKUP_IMPORT = 104;
    private static final int REQUEST_AUTO_BACKUP_DEST = 105;
    private static final int REQUEST_PACK_EXPORT = 108;
    private static final int REQUEST_PACK_IMPORT = 109;

    // عقد صفوف التكاملات في الإعدادات (0.6.31)
    static final String EXTRA_INTEGRATION_PAGE = "integration_page";
    static final String PAGE_HUB = "hub";
    static final String PAGE_DRIVE = "drive";
    static final String PAGE_GOOGLE = "google";
    static final String PAGE_MICROSOFT = "microsoft";
    static final String PAGE_BRIDGE = "bridge";
    static final String PAGE_LANGUAGES = "languages";
    private static final String[] PAGE_ORDER = {
        PAGE_HUB, PAGE_DRIVE, PAGE_GOOGLE, PAGE_MICROSOFT, PAGE_BRIDGE, PAGE_LANGUAGES
    };

    private String currentPage = PAGE_HUB;
    private boolean cameFromHub = false;
    private final int[] pageScrollY = new int[PAGE_ORDER.length];
    private final TextView[] hubSummaries = new TextView[5];
    private String pendingPackJson;
    private String pendingPackFileName;

    private ScrollView syncScroll;
    private TextView statusView;
    private TextView detailView;
    private TextView pendingView;
    private TextView errorView;
    private LinearLayout errorRow;
    private Button retryButton;
    private Button fixButton;
    private Button syncButton;
    private CheckBox forceCheck;
    private TextView logView;
    private TextView identityView;
    private Button copyReportButton;
    private Button testFileButton;
    private TextView autoBackupView;
    private LinearLayout linkedButtons;
    private boolean busy = false;
    private int pendingAutoBackupInterval = SyncLogic.AUTO_BACKUP_DAILY;
    // 6.12-beta: مزامنة خارجية (Google/Microsoft) وجسر تطبيقات المهام
    private ExternalSyncUi externalSyncUi;
    private TaskBridgeUi taskBridgeUi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingPackJson = savedInstanceState.getString("pending_pack_json");
            pendingPackFileName = savedInstanceState.getString("pending_pack_name");
        }
        // صفحة التكامل المطلوبة: extra العقد أولاً، ثم رابط
        // settings_hint القديم يفتح صفحة تكامله، وإلا قائمة
        // التكاملات (درج/روابط قديمة دون extra).
        String requested =
                getIntent() == null ? null : getIntent().getStringExtra(EXTRA_INTEGRATION_PAGE);
        final String hint =
                getIntent() == null ? null : getIntent().getStringExtra("settings_hint");
        currentPage = pageForRequest(requested, hint);
        cameFromHub = false;
        setContentView(buildPage(currentPage));
        refreshStatus();
        if (hint != null && syncScroll != null && !PAGE_HUB.equals(currentPage)) {
            syncScroll.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            scrollToHint(hint);
                        }
                    });
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("pending_pack_json", pendingPackJson);
        outState.putString("pending_pack_name", pendingPackFileName);
    }

    /** صفحة الطلب: قيمة extra صالحة، وإلا صفحة تلميح قديم، وإلا القائمة. */
    static String pageForRequest(String requested, String hint) {
        if (PAGE_DRIVE.equals(requested)
                || PAGE_GOOGLE.equals(requested)
                || PAGE_MICROSOFT.equals(requested)
                || PAGE_BRIDGE.equals(requested)
                || PAGE_LANGUAGES.equals(requested)) {
            return requested;
        }
        if (hint != null) {
            if ("google_tasks".equals(hint) || "external_periodic".equals(hint)) {
                return PAGE_GOOGLE;
            }
            if ("microsoft_todo".equals(hint)) return PAGE_MICROSOFT;
            if ("bridge_export".equals(hint) || "bridge_import".equals(hint)) {
                return PAGE_BRIDGE;
            }
            if ("drive_choose_file".equals(hint)
                    || "drive_create_file".equals(hint)
                    || "sync_now".equals(hint)
                    || "sync_force".equals(hint)
                    || "sync_unlink".equals(hint)
                    || "sync_identity".equals(hint)
                    || "sync_log".equals(hint)
                    || "auto_backup".equals(hint)
                    || "manual_alternatives".equals(hint)) {
                return PAGE_DRIVE;
            }
        }
        return PAGE_HUB;
    }

    private static int pageIndex(String page) {
        for (int i = 0; i < PAGE_ORDER.length; i++) {
            if (PAGE_ORDER[i].equals(page)) return i;
        }
        return 0;
    }

    /** انتقال داخلي بين القائمة وصفحة تكامل مع حفظ موضع تمرير كل صفحة. */
    private void showPage(String page, boolean fromHub) {
        if (syncScroll != null) {
            pageScrollY[pageIndex(currentPage)] = syncScroll.getScrollY();
        }
        currentPage = page;
        cameFromHub = fromHub;
        setContentView(buildPage(page));
        refreshStatus();
    }

    /** رجوع الصفحة: لقائمة التكاملات إن جئت منها، وإلا إغلاق الشاشة. */
    private void navigateBack() {
        if (cameFromHub && !PAGE_HUB.equals(currentPage)) {
            showPage(PAGE_HUB, false);
        } else {
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        navigateBack();
    }

    private void scrollToHint(String hint) {
        if (syncScroll == null) return;
        View anchor = syncScroll.findViewWithTag("hint:" + hint);
        if (anchor == null) return;
        int y = 0;
        View v = anchor;
        while (v != null && v != syncScroll) {
            y += v.getTop();
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        syncScroll.scrollTo(0, Math.max(0, y - dp(12)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        // مزامنة Drive عند العودة للمقدمة في قائمتها/صفحتها فقط؛
        // صفحات التكاملات الأخرى لا تطلق مزامنة Drive من خلفها
        if (!PAGE_HUB.equals(currentPage) && !PAGE_DRIVE.equals(currentPage)) {
            return;
        }
        SyncManager.syncOnForeground(
                this,
                new SyncManager.Callback() {
                    @Override
                    public void onResult(boolean success, String message, int changed) {
                        if (!isFinishing() && !isDestroyed()) refreshStatus();
                    }
                });
    }

    /**
     * هيكل كل صفحة: تمرير واحد باتجاه اللغة وحواف نظام، ورجوع وعنوان واضح في سطر واحد، ثم محتوى
     * الصفحة وحدها. لا تُبنى أزرار تكامل آخر في أي صفحة.
     */
    private View buildPage(String page) {
        // تصفير مراجع الصفحة السابقة حتى لا تحدّث الحالةُ
        // عناصرَ لم تعد معروضة بعد الانتقال
        statusView = null;
        detailView = null;
        pendingView = null;
        errorView = null;
        retryButton = null;
        fixButton = null;
        syncButton = null;
        forceCheck = null;
        logView = null;
        identityView = null;
        copyReportButton = null;
        testFileButton = null;
        autoBackupView = null;
        linkedButtons = null;
        externalSyncUi = null;
        taskBridgeUi = null;
        for (int i = 0; i < hubSummaries.length; i++) {
            hubSummaries[i] = null;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);

        ScrollView scroll = new ScrollView(this);
        syncScroll = scroll;
        scroll.setLayoutDirection(layoutDir());
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setGravity(Gravity.TOP);
        column.setPadding(dp(16), dp(12), dp(16), dp(36));
        scroll.addView(
                column,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(layoutDir());
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        Button back = backButton();
        back.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        navigateBack();
                    }
                });
        headerRow.addView(back, lpWrap());
        TextView title = oneLine(text(pageTitle(page), 21, ink, true));
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(8));
        headerRow.addView(title, titleLp);
        column.addView(headerRow, lpMatch());

        if (PAGE_DRIVE.equals(page)) {
            buildDrivePage(column);
        } else if (PAGE_GOOGLE.equals(page)) {
            buildGooglePage(column);
        } else if (PAGE_MICROSOFT.equals(page)) {
            buildMicrosoftPage(column);
        } else if (PAGE_BRIDGE.equals(page)) {
            buildBridgePage(column);
        } else if (PAGE_LANGUAGES.equals(page)) {
            buildLanguagesPage(column);
        } else {
            buildHubPage(column);
        }

        applyInsets(root);
        final int restoreY = pageScrollY[pageIndex(page)];
        if (restoreY > 0) {
            scroll.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            scroll.scrollTo(0, restoreY);
                        }
                    });
        }
        return root;
    }

    private String pageTitle(String page) {
        if (PAGE_DRIVE.equals(page)) return "Google Drive";
        if (PAGE_GOOGLE.equals(page)) return "Google Tasks";
        if (PAGE_MICROSOFT.equals(page)) return "Microsoft To Do";
        if (PAGE_BRIDGE.equals(page)) {
            return "جسر تطبيقات المهام (JSON/CSV/Markdown)";
        }
        if (PAGE_LANGUAGES.equals(page)) return "حزم اللغات";
        return "الربط والتكاملات الخارجية";
    }

    /** نص خام بلا ترجمة (ملخصات مركبة وأسماء لغات وحزم). */
    private TextView rawText(String raw, float size, int color, boolean bold) {
        TextView view = text("", size, color, bold);
        view.setText(DisplayLogic.protectUnits(raw == null ? "" : raw));
        return view;
    }

    // ---------- قائمة التكاملات (فتح دون extra) ----------

    private void buildHubPage(LinearLayout column) {
        column.addView(
                infoNote(
                        "التكاملات",
                        "كل تكامل في صفحة إعداد مستقلة.",
                        "كل تكامل له صفحة إعداد مستقلة بخياراته وحالته وحده؛ اختر تكاملاً لفتح"
                            + " صفحته دون بقية الأزرار."),
                lpMatchTop(8));
        hubRow(column, 0, "Google Drive", PAGE_DRIVE);
        hubRow(column, 1, "Google Tasks", PAGE_GOOGLE);
        hubRow(column, 2, "Microsoft To Do", PAGE_MICROSOFT);
        hubRow(column, 3, "جسر تطبيقات المهام (JSON/CSV/Markdown)", PAGE_BRIDGE);
        hubRow(column, 4, "حزم اللغات", PAGE_LANGUAGES);
        refreshHubSummaries();
    }

    private void hubRow(LinearLayout column, int index, String title, final String page) {
        LinearLayout card = card();
        Button open = secondaryButton(title, teal);
        open.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        open.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showPage(page, true);
                    }
                });
        card.addView(open, lpMatch());
        TextView summary = rawText("", 13, muted, false);
        summary.setLineSpacing(0, 1.3f);
        hubSummaries[index] = summary;
        card.addView(summary, lpMatchTop(6));
        column.addView(card, lpMatchTop(10));
    }

    private String driveSummary() {
        return SyncManager.isLinked(this)
                ? I18n.tf(this, "المزامنة: مربوطة — %s", SyncManager.linkedFileName(this))
                : t("المزامنة: غير مربوطة بعد");
    }

    private String externalSummary(int provider) {
        String status = ExternalSyncManager.statusTextAr(this, provider);
        int newline = status.indexOf('\n');
        return newline >= 0 ? status.substring(0, newline) : status;
    }

    private String bridgeSummary() {
        return t("التراجع عن آخر استيراد جسر")
                + ": "
                + (TaskBridgeManager.hasUndo(this)
                        ? ExternalSyncManager.formatWhen(TaskBridgeManager.undoAt(this))
                        : t("لم يحدث بعد"));
    }

    private String languagesSummary() {
        return I18n.tf(
                this,
                "اللغة الحالية: %s",
                LanguagePickerUi.displayLine(this, AppPrefs.languageMode(this)));
    }

    private void refreshHubSummaries() {
        if (hubSummaries[0] == null) return;
        String[] summaries = {
            driveSummary(),
            externalSummary(ExternalSyncLogic.PROVIDER_GOOGLE),
            externalSummary(ExternalSyncLogic.PROVIDER_MICROSOFT),
            bridgeSummary(),
            languagesSummary()
        };
        for (int i = 0; i < summaries.length; i++) {
            if (hubSummaries[i] != null) {
                hubSummaries[i].setText(DisplayLogic.protectUnits(summaries[i]));
            }
        }
    }

    // ---------- صفحات التكاملات المنفصلة ----------

    private void buildGooglePage(LinearLayout column) {
        int start = column.getChildCount();
        externalSyncUi =
                ExternalSyncUi.buildProvider(this, column, ExternalSyncLogic.PROVIDER_GOOGLE);
        if (column.getChildCount() > start) {
            column.getChildAt(start).setTag("hint:google_tasks");
            View marker = new View(this);
            marker.setTag("hint:external_periodic");
            column.addView(marker, start, new LinearLayout.LayoutParams(1, 1));
        }
    }

    private void buildMicrosoftPage(LinearLayout column) {
        int start = column.getChildCount();
        externalSyncUi =
                ExternalSyncUi.buildProvider(this, column, ExternalSyncLogic.PROVIDER_MICROSOFT);
        if (column.getChildCount() > start) {
            column.getChildAt(start).setTag("hint:microsoft_todo");
        }
    }

    private void buildBridgePage(LinearLayout column) {
        int start = column.getChildCount();
        taskBridgeUi = TaskBridgeUi.build(this, column);
        if (column.getChildCount() > start) {
            column.getChildAt(start).setTag("hint:bridge_export");
            View marker = new View(this);
            marker.setTag("hint:bridge_import");
            column.addView(marker, start, new LinearLayout.LayoutParams(1, 1));
        }
    }

    /** صفحة Google Drive وحدها: كل خيارات ملف المزامنة والنسخ والبدائل. */
    private void buildDrivePage(LinearLayout column) {
        column.addView(
                infoNote(
                        "مزامنة Google Drive",
                        "ملف واحد في Drive الخاص بك.",
                        I18n.tf(
                                this,
                                "اربط مزامنة مهامك مرة واحدة بملف %s في Google Drive الخاص بك. إن"
                                    + " كان الملف موجوداً أصلاً اختره من «اختيار ملف موجود» ولا"
                                    + " تنشئ ملفاً ثانياً بنفس الاسم، حتى لا يقرأ أي طرف خارجي"
                                    + " ملفاً ويكتب التطبيق في آخر. بعد الربط تُزامَن مهامك"
                                    + " تلقائياً بعد ثوانٍ من كل تعديل وعند فتح التطبيق ودورياً كل"
                                    + " ~6 ساعات. المحادثة مع مساعدك الشخصي تستمر عبر واتساب؛ لا"
                                    + " محادثة عبر هذا الملف.",
                                SyncManager.SYNC_FILE_NAME)),
                lpMatchTop(8));

        // ---------- بطاقة حالة غنية ----------
        LinearLayout statusCard = card();
        statusView = oneLine(text("", 15, ink, true));
        statusCard.addView(statusView, lpMatch());
        detailView = text("", 12.5f, muted, false);
        detailView.setLineSpacing(0, 1.3f);
        statusCard.addView(dynamicStatusRow("حالة المزامنة", detailView), lpMatchTop(6));
        pendingView = text("", 13.5f, amber, true);
        statusCard.addView(pendingView, lpMatchTop(8));
        errorView = text("", 13.5f, red, false);
        errorView.setLineSpacing(0, 1.3f);
        errorRow = dynamicStatusRow("خطأ المزامنة", errorView);
        statusCard.addView(errorRow, lpMatchTop(8));
        retryButton = secondaryButton("إعادة محاولة المزامنة", amber);
        retryButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        syncNow();
                    }
                });
        statusCard.addView(retryButton, lpMatchTop(8));
        fixButton = secondaryButton("", amber);
        fixButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        runFixAction();
                    }
                });
        statusCard.addView(fixButton, lpMatchTop(8));
        statusCard.addView(
                infoNote(
                        "آخر رفع",
                        "ماذا يعني «آخر رفع» فعلاً؟",
                        "«آخر رفع» يعني أن التطبيق كتب في الملف وتحقّق بقراءة راجعة؛ رفع تطبيق"
                            + " Drive نفسه للملف إلى الخادم قد يتأخر بعده، فإن تأخر وصول تحديثات"
                            + " مهامك سحابياً افتح Drive وانتظر رفعه."),
                lpMatchTop(8));
        statusCard.setTag("hint:sync_now");
        column.addView(statusCard, lpMatchTop(10));

        // ---------- 6.2: هوية ملف المزامنة ----------
        column.addView(compactSection("هوية ملف المزامنة"));
        LinearLayout identityCard = card();
        identityView = text("", 13, ink, false);
        identityView.setLineSpacing(0, 1.35f);
        identityCard.addView(dynamicStatusRow("هوية ملف المزامنة", identityView), lpMatch());
        identityCard.addView(
                infoNote(
                        "هوية ملف المزامنة",
                        "قارن الاسم والبصمة والأعداد.",
                        "قارن الاسم والبصمة والأعداد بما يراه أي طرف يقرأ الملف؛ اختلافها يعني"
                            + " غالباً ملفين بنفس الاسم في Drive. التقرير بلا روابط ملفات ولا"
                            + " مفاتيح ولا عناوين مهام."),
                lpMatchTop(6));
        copyReportButton = secondaryButton("نسخ تقرير مزامنة", teal);
        copyReportButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        copySyncReport();
                    }
                });
        identityCard.addView(copyReportButton, lpMatchTop(8));
        testFileButton = secondaryButton("اختبار ملف المزامنة", indigo);
        testFileButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        testSyncFile();
                    }
                });
        identityCard.addView(testFileButton, lpMatchTop(8));
        identityCard.setTag("hint:sync_identity");
        column.addView(identityCard, lpMatchTop(8));

        // ---------- أزرار الربط: الموجود أولاً وأبرز ----------
        Button openButton = primaryButton("اختيار ملف موجود (الموصى به)");
        openButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openSyncFile();
                    }
                });
        openButton.setTag("hint:drive_choose_file");
        column.addView(openButton, lpMatchTop(10));

        column.addView(
                infoNote(
                        "إنشاء ملف جديد",
                        "تحذير قبل إنشاء ملف ثانٍ.",
                        "تحذير: إنشاء ملف جديد قد يصنع ملفاً ثانياً بنفس الاسم في Drive ويفصل أي"
                            + " طرف خارجي عن الملف القديم الذي يقرأه. لا تنشئ جديداً إلا إن لم يوجد"
                            + " ملف مزامنة أصلاً."),
                lpMatchTop(8));

        Button createButton = secondaryButton("إنشاء ملف جديد في Drive", amber);
        createButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmCreateSyncFile();
                    }
                });
        createButton.setTag("hint:drive_create_file");
        column.addView(createButton, lpMatchTop(8));

        linkedButtons = new LinearLayout(this);
        linkedButtons.setOrientation(LinearLayout.VERTICAL);
        linkedButtons.setLayoutDirection(layoutDir());

        syncButton = secondaryButton("مزامنة الآن", teal);
        syncButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        syncNow();
                    }
                });
        linkedButtons.addView(syncButton, lpMatchTop(8));

        forceCheck =
                checkRow(
                        "كتابة قسرية عند «مزامنة الآن» حتى لو لم يتغيّر شيء (تُحدّث طابع الملف"
                            + " كإثبات حياة)",
                        AppPrefs.syncForceWriteManual(this));
        forceCheck.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        AppPrefs.setSyncForceWriteManual(SyncActivity.this, checked);
                        refreshStatus();
                    }
                });
        forceCheck.setTag("hint:sync_force");
        linkedButtons.addView(forceCheck, lpMatchTop(4));

        Button unlinkButton = secondaryButton("فك الربط", red);
        unlinkButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmUnlink();
                    }
                });
        linkedButtons.addView(unlinkButton, lpMatchTop(8));
        linkedButtons.setTag("hint:sync_unlink");
        column.addView(linkedButtons, lpMatch());

        // ---------- نسخ احتياطي ----------
        column.addView(compactSection("نسخة احتياطية"));
        LinearLayout backupCard = card();
        backupCard.addView(
                infoNote(
                        "نسخة احتياطية",
                        "ملف JSON تختار مكانه بنفسك.",
                        "ملف JSON تختار مكانه بنفسك (mahami-backup-YYYYMMDD.json): مهامك كاملة وسجل"
                            + " المحادثة المحفوظ على الجهاز وإعدادات غير حساسة. لا يحوي مفاتيح API"
                            + " ولا رقم القفل ولا رابط المزامنة. عند الاستيراد ترى معاينة وتختار"
                            + " الدمج أو الاستبدال."),
                lpMatch());

        Button exportBtn = secondaryButton("تصدير نسخة احتياطية", indigo);
        exportBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        BackupManager.launchExport(SyncActivity.this, REQUEST_BACKUP_EXPORT);
                    }
                });
        backupCard.addView(exportBtn, lpMatchTop(10));

        Button importBtn = secondaryButton("استيراد نسخة احتياطية", indigo);
        importBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        BackupManager.launchImport(SyncActivity.this, REQUEST_BACKUP_IMPORT);
                    }
                });
        backupCard.addView(importBtn, lpMatchTop(8));
        column.addView(backupCard, lpMatchTop(8));

        // ---------- نسخ احتياطي تلقائي مجدول (5.0) ----------
        column.addView(compactSection("نسخ احتياطي تلقائي"));
        LinearLayout autoCard = card();
        autoBackupView = text("", 13, ink, false);
        autoBackupView.setLineSpacing(0, 1.3f);
        autoCard.addView(autoBackupView, lpMatch());
        autoCard.addView(
                infoNote(
                        "نسخ احتياطي تلقائي",
                        "ملف واحد يُكتب فوقه كل مرة.",
                        "ملف واحد تختار مكانه ويُكتب فوقه في كل مرة (لا ملفات متراكمة)، بنفس ضمانات"
                            + " النسخة اليدوية: بلا مفاتيح API ولا رقم قفل ولا رابط مزامنة. يعمل"
                            + " عند فتح التطبيق ومع المزامنة الدورية."),
                lpMatchTop(6));

        LinearLayout intervalRow = new LinearLayout(this);
        intervalRow.setOrientation(LinearLayout.HORIZONTAL);
        intervalRow.setLayoutDirection(layoutDir());
        intervalRow.addView(intervalButton("معطّل", SyncLogic.AUTO_BACKUP_OFF), lpWeight());
        intervalRow.addView(intervalButton("يومياً", SyncLogic.AUTO_BACKUP_DAILY), lpWeight());
        intervalRow.addView(intervalButton("أسبوعياً", SyncLogic.AUTO_BACKUP_WEEKLY), lpWeight());
        autoCard.addView(intervalRow, lpMatchTop(8));

        Button destBtn = secondaryButton("اختيار ملف النسخ التلقائي", indigo);
        destBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        chooseAutoBackupDestination();
                    }
                });
        autoCard.addView(destBtn, lpMatchTop(8));

        Button runAutoBtn = secondaryButton("نسخ تلقائي الآن (إثبات الوجهة)", indigo);
        runAutoBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        runAutoBackupNow();
                    }
                });
        autoCard.addView(runAutoBtn, lpMatchTop(8));

        Button disableAutoBtn = secondaryButton("إيقاف النسخ التلقائي وحذف وجهته", red);
        disableAutoBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        SyncManager.disableAutoBackup(SyncActivity.this);
                        Toast.makeText(
                                        SyncActivity.this,
                                        t("أُوقف النسخ التلقائي (الملف نفسه لم يُحذف)"),
                                        Toast.LENGTH_SHORT)
                                .show();
                        refreshStatus();
                    }
                });
        autoCard.addView(disableAutoBtn, lpMatchTop(8));
        autoCard.setTag("hint:auto_backup");
        column.addView(autoCard, lpMatchTop(8));

        // ---------- سجل المزامنة (5.0) ----------
        column.addView(compactSection("سجل المزامنة"));
        LinearLayout logCard = card();
        logView = text("", 12, muted, false);
        logView.setLineSpacing(0, 1.35f);
        logCard.addView(logView, lpMatch());
        Button shareLogBtn = secondaryButton("مشاركة السجل (تشخيص آمن)", teal);
        shareLogBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        shareSyncLog();
                    }
                });
        logCard.addView(shareLogBtn, lpMatchTop(10));
        logCard.setTag("hint:sync_log");
        column.addView(logCard, lpMatchTop(8));

        // ---------- بدائل يدوية (3.0) ----------
        View manualAnchor = compactSection("بدائل يدوية");
        manualAnchor.setTag("hint:manual_alternatives");
        column.addView(manualAnchor);
        column.addView(
                infoNote(
                        "بدائل يدوية",
                        "بلا ربط Drive.",
                        "إن لم ترغب بربط Drive: أرسل مهامك إلى مساعدك عبر واتساب، وعندما يردّ"
                            + " ببيانات مهام محدّثة الصقها في «استيراد بيانات مهام»."),
                lpMatchTop(4));

        Button shareButton = secondaryButton("إرسال المهام إلى مساعدك (واتساب)", indigo);
        shareButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        shareTasks();
                    }
                });
        column.addView(shareButton, lpMatchTop(10));

        Button copyButton = secondaryButton("نسخ بيانات المزامنة", indigo);
        copyButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        copySyncData();
                    }
                });
        column.addView(copyButton, lpMatchTop(8));

        Button importButton = secondaryButton("استيراد بيانات مهام (لصق JSON)", indigo);
        importButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showImportDialog();
                    }
                });
        column.addView(importButton, lpMatchTop(8));

        column.addView(
                infoNote(
                        "مزامنة Drive",
                        "ملاحظات مهمة عن التوقيت.",
                        I18n.tf(
                                this,
                                "ملاحظات: التطبيق يكتب في الملف تلقائياً ويتحقق، لكن رفع Drive نفسه"
                                    + " للخادم قد يتأخر فليست المزامنة لحظية دائماً — افتح Drive أو"
                                    + " انتظر ثم اضغط «مزامنة الآن». لا كلمة مرور داخل التطبيق؛"
                                    + " الوصول للملف بإذنك فقط. بعد الربط قل لمساعدك عبر واتساب:"
                                    + " «مهامي في ملف %s على Drive»، ثم جرّب «اختبار ملف المزامنة»"
                                    + " أعلاه للتأكد أنكما على الملف نفسه.",
                                SyncManager.SYNC_FILE_NAME)),
                lpMatchTop(12));
    }

    /**
     * صفحة حزم اللغات وحدها: تصدير أي لغة JSON وتعديلها خارج التطبيق واستيرادها كلغة مضافة وتطبيقها
     * وحذفها، بنفس منطق الحزم المحروس (فحص/معاينة/إكمال/اتجاه). لا أزرار تكاملات أخرى هنا.
     */
    private void buildLanguagesPage(LinearLayout column) {
        TextView summary = rawText(languagesSummary(), 14, ink, true);
        summary.setLineSpacing(0, 1.3f);
        column.addView(summary, lpMatchTop(8));
        LinearLayout card = card();

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        Button exportBtn = oneLine(secondaryButton("تصدير لغة كملف JSON", teal));
        exportBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showExportPackDialog();
                    }
                });
        row.addView(exportBtn, lpWeight());
        Button importBtn = oneLine(secondaryButton("استيراد حزمة لغة", teal));
        importBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        launchImportPack();
                    }
                });
        row.addView(importBtn, lpWeight());
        card.addView(row, lpMatchTop(8));

        List<LanguagePackLogic.Pack> packs = CustomLanguageStore.list(this);
        if (packs.isEmpty()) {
            TextView empty =
                    text(
                            "لا لغات مضافة بعد. صدّر لغة وعدّل قيمها أو ترجمها ثم استوردها كلغة"
                                + " جديدة.",
                            12.5f,
                            muted,
                            false);
            empty.setLineSpacing(0, 1.3f);
            card.addView(empty, lpMatchTop(8));
        }
        String currentMode = AppPrefs.languageMode(this);
        for (final LanguagePackLogic.Pack pack : packs) {
            final String mode = LanguagePackLogic.modeFor(pack.id, pack.rtl);
            boolean active = mode.equals(currentMode);
            TextView title =
                    rawText(
                            (active ? "✓ " : "") + LanguagePickerUi.displayLine(this, mode),
                            14,
                            ink,
                            active);
            title.setLineSpacing(0, 1.3f);
            card.addView(title, lpMatchTop(10));
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setLayoutDirection(layoutDir());
            if (!active) {
                Button apply = oneLine(smallButton("تطبيق", teal));
                apply.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                LanguagePickerUi.applyChoice(SyncActivity.this, mode);
                            }
                        });
                actions.addView(apply, lpWeight());
            }
            Button save = oneLine(smallButton("حفظ كملف", ink));
            save.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            savePackToFile(packJson(pack), packFileName(pack));
                        }
                    });
            actions.addView(save, lpWeight());
            Button share = oneLine(smallButton("مشاركة", ink));
            share.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            sharePack(packJson(pack), packFileName(pack));
                        }
                    });
            actions.addView(share, lpWeight());
            Button delete = oneLine(smallButton("حذف", red));
            delete.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            confirmDeletePack(pack);
                        }
                    });
            actions.addView(delete, lpWeight());
            card.addView(actions, lpMatchTop(4));
        }
        card.addView(
                infoNote(
                        "حزم اللغات",
                        "محلية على هذا الجهاز فقط.",
                        "حزم اللغات المضافة محلية على هذا الجهاز فقط: لا تدخل مزامنة المهام ولا"
                            + " النسخة الاحتياطية، وتصديرها أو مشاركتها بيدك صراحة."),
                lpMatchTop(8));
        card.addView(
                infoNote(
                        "تعديل حزمة لغة",
                        "عدّل القيم فقط، لا المفاتيح.",
                        "عدّل القيم فقط ولا تغيّر المفاتيح العربية. النصوص الناقصة تُكمل عند"
                            + " الاستيراد من العربية أو الإنجليزية."),
                lpMatchTop(6));
        column.addView(card, lpMatchTop(8));
    }

    private String packJson(LanguagePackLogic.Pack pack) {
        return LanguagePackLogic.exportJson(
                pack.name, pack.code, pack.rtl, pack.fallback, pack.strings);
    }

    private String packFileName(LanguagePackLogic.Pack pack) {
        return LanguagePackLogic.exportFileName(
                pack.code == null || pack.code.isEmpty() ? pack.name : pack.code);
    }

    private void showExportPackDialog() {
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setLayoutDirection(layoutDir());
        rows.setPadding(dp(16), dp(8), dp(16), dp(8));
        for (int i = 0; i < I18n.LANGUAGES.length; i++) {
            final String code = I18n.LANGUAGES[i];
            rows.addView(
                    exportRow(
                            I18n.NATIVE_NAMES[i]
                                    + " • "
                                    + code
                                    + " • "
                                    + LanguagePickerUi.directionLabel(
                                            this, I18n.isRtlLanguage(code)),
                            new Runnable() {
                                @Override
                                public void run() {
                                    savePackToFile(
                                            LanguagePackLogic.exportBuiltInJson(code),
                                            LanguagePackLogic.exportFileName(code));
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    sharePack(
                                            LanguagePackLogic.exportBuiltInJson(code),
                                            LanguagePackLogic.exportFileName(code));
                                }
                            }),
                    lpMatchTop(6));
        }
        for (final LanguagePackLogic.Pack pack : CustomLanguageStore.list(this)) {
            rows.addView(
                    exportRow(
                            LanguagePickerUi.displayLine(
                                    this, LanguagePackLogic.modeFor(pack.id, pack.rtl)),
                            new Runnable() {
                                @Override
                                public void run() {
                                    savePackToFile(packJson(pack), packFileName(pack));
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    sharePack(packJson(pack), packFileName(pack));
                                }
                            }),
                    lpMatchTop(6));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        scroll.addView(
                rows,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("تصدير لغة كملف JSON"))
                        .setView(scroll)
                        .setNegativeButton(t("إلغاء"), null));
    }

    private LinearLayout exportRow(String label, final Runnable onSave, final Runnable onShare) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = rawText(label, 14, ink, false);
        row.addView(
                name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button save = oneLine(smallButton("حفظ كملف", teal));
        save.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onSave.run();
                    }
                });
        row.addView(save, lpWrap());
        Button share = oneLine(smallButton("مشاركة", ink));
        share.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onShare.run();
                    }
                });
        row.addView(share, lpWrap());
        return row;
    }

    private void savePackToFile(String json, String fileName) {
        pendingPackJson = json;
        pendingPackFileName = fileName;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        try {
            startActivityForResult(intent, REQUEST_PACK_EXPORT);
        } catch (Exception e) {
            toast("لا يوجد تطبيق ملفات متاح");
        }
    }

    private void sharePack(String json, String fileName) {
        try {
            File dir = new File(getCacheDir(), LanguagePackProvider.SHARE_DIR);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new java.io.IOException("share dir");
            }
            File file = new File(dir, fileName);
            FileOutputStream out = new FileOutputStream(file);
            try {
                out.write(json.getBytes(StandardCharsets.UTF_8));
                out.flush();
            } finally {
                out.close();
            }
            Uri uri =
                    new Uri.Builder()
                            .scheme("content")
                            .authority(LanguagePackProvider.AUTHORITY)
                            .appendPath(fileName)
                            .build();
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("application/json");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_SUBJECT, t("مشاركة حزمة اللغة"));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, t("مشاركة حزمة اللغة")));
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد تطبيق للمشاركة على هذا الجهاز");
        } catch (Exception e) {
            toast("تعذّر حفظ ملف حزمة اللغة");
        }
    }

    private void launchImportPack() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(
                Intent.EXTRA_MIME_TYPES,
                new String[] {"application/json", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(intent, REQUEST_PACK_IMPORT);
        } catch (Exception e) {
            toast("لا يوجد تطبيق ملفات متاح");
        }
    }

    private void readPackAsync(final Uri uri) {
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                LanguagePackLogic.Parsed parsed = null;
                                String error = null;
                                try {
                                    InputStream in = getContentResolver().openInputStream(uri);
                                    if (in == null) {
                                        throw new java.io.IOException("open");
                                    }
                                    byte[] bytes;
                                    try {
                                        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                                        byte[] chunk = new byte[8192];
                                        int read;
                                        while ((read = in.read(chunk)) > 0) {
                                            buffer.write(chunk, 0, read);
                                            if (buffer.size() > LanguagePackLogic.MAX_FILE_BYTES) {
                                                break;
                                            }
                                        }
                                        bytes = buffer.toByteArray();
                                    } finally {
                                        in.close();
                                    }
                                    if (bytes.length > LanguagePackLogic.MAX_FILE_BYTES) {
                                        // رسالة الحجم نفسها من منطق الفحص
                                        LanguagePackLogic.parse("", bytes.length);
                                    }
                                    String text =
                                            StandardCharsets.UTF_8
                                                    .newDecoder()
                                                    .onMalformedInput(CodingErrorAction.REPORT)
                                                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                                                    .decode(ByteBuffer.wrap(bytes))
                                                    .toString();
                                    parsed = LanguagePackLogic.parse(text, bytes.length);
                                } catch (LanguagePackLogic.PackException e) {
                                    error = packErrorMessage(e);
                                } catch (Exception e) {
                                    error = t("تعذّرت قراءة ملف حزمة اللغة");
                                }
                                final LanguagePackLogic.Parsed finalParsed = parsed;
                                final String finalError = error;
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                if (isFinishing() || isDestroyed()) return;
                                                if (finalParsed == null) {
                                                    Toast.makeText(
                                                                    SyncActivity.this,
                                                                    DisplayLogic.protectUnits(
                                                                            finalError == null
                                                                                    ? t(
                                                                                            "تعذّرت"
                                                                                                + " قراءة"
                                                                                                + " ملف حزمة"
                                                                                                + " اللغة")
                                                                                    : finalError),
                                                                    Toast.LENGTH_LONG)
                                                            .show();
                                                } else {
                                                    showImportPackPreview(finalParsed);
                                                }
                                            }
                                        });
                            }
                        })
                .start();
    }

    private String packErrorMessage(LanguagePackLogic.PackException e) {
        if (e.detail == null) return t(e.messageKeyAr);
        int split = e.detail.indexOf('\u0001');
        if (split >= 0) {
            return I18n.tf(
                    this,
                    e.messageKeyAr,
                    e.detail.substring(0, split),
                    e.detail.substring(split + 1));
        }
        return I18n.tf(this, e.messageKeyAr, e.detail);
    }

    private void showImportPackPreview(final LanguagePackLogic.Parsed parsed) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setPadding(dp(16), dp(8), dp(16), dp(8));

        root.addView(oneLine(text("اسم اللغة", 14, ink, true)), lpMatch());
        final EditText nameField = inputField("اسم اللغة", false, false);
        nameField.setText(parsed.suggestedName == null ? "" : parsed.suggestedName);
        root.addView(nameField, lpMatchTop(6));
        root.addView(oneLine(text("رمز اللغة (اختياري، مثال de)", 14, ink, true)), lpMatchTop(10));
        final EditText codeField = inputField("رمز اللغة (اختياري، مثال de)", false, false);
        codeField.setText(parsed.suggestedCode == null ? "" : parsed.suggestedCode);
        root.addView(codeField, lpMatchTop(6));

        root.addView(oneLine(text("اتجاه اللغة", 14, ink, true)), lpMatchTop(10));
        final boolean[] rtl = {parsed.suggestedRtl};
        final LinearLayout dirRow = new LinearLayout(this);
        dirRow.setOrientation(LinearLayout.HORIZONTAL);
        dirRow.setLayoutDirection(layoutDir());
        root.addView(dirRow, lpMatchTop(6));

        root.addView(oneLine(text("إكمال النصوص الناقصة من", 14, ink, true)), lpMatchTop(10));
        final String[] fallback = {parsed.suggestedFallback};
        final LinearLayout fallbackRow = new LinearLayout(this);
        fallbackRow.setOrientation(LinearLayout.HORIZONTAL);
        fallbackRow.setLayoutDirection(layoutDir());
        root.addView(fallbackRow, lpMatchTop(6));

        final TextView report = rawText("", 13.5f, ink, false);
        report.setLineSpacing(0, 1.35f);
        root.addView(report, lpMatchTop(12));
        final CheckBox applyNow = checkRow("تطبيقها فوراً كلغة الواجهة", true);
        root.addView(applyNow, lpMatchTop(8));

        final Runnable refresh =
                new Runnable() {
                    @Override
                    public void run() {
                        dirRow.removeAllViews();
                        Button rtlBtn = choiceButton("من اليمين لليسار (RTL)", rtl[0]);
                        rtlBtn.setOnClickListener(
                                new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        rtl[0] = true;
                                        run();
                                    }
                                });
                        dirRow.addView(rtlBtn, lpWeight());
                        Button ltrBtn = choiceButton("من اليسار لليمين (LTR)", !rtl[0]);
                        ltrBtn.setOnClickListener(
                                new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        rtl[0] = false;
                                        run();
                                    }
                                });
                        dirRow.addView(ltrBtn, lpWeight());

                        fallbackRow.removeAllViews();
                        Button arBtn = choiceButton("العربية", "ar".equals(fallback[0]));
                        arBtn.setOnClickListener(
                                new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        fallback[0] = "ar";
                                        run();
                                    }
                                });
                        fallbackRow.addView(arBtn, lpWeight());
                        Button enBtn = choiceButton("الإنجليزية", "en".equals(fallback[0]));
                        enBtn.setOnClickListener(
                                new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        fallback[0] = "en";
                                        run();
                                    }
                                });
                        fallbackRow.addView(enBtn, lpWeight());

                        StringBuilder sb = new StringBuilder();
                        sb.append(
                                I18n.tf(
                                        SyncActivity.this,
                                        "نصوص مترجمة: %s من %s",
                                        parsed.provided.size(),
                                        parsed.totalKeys));
                        sb.append('\n')
                                .append(
                                        I18n.tf(
                                                SyncActivity.this,
                                                "نصوص ناقصة أُكملت: %s",
                                                parsed.missingCount));
                        if (!parsed.missingSample.isEmpty()) {
                            StringBuilder sample = new StringBuilder();
                            for (String key : parsed.missingSample) {
                                if (sample.length() > 0) sample.append("، ");
                                sample.append(key);
                            }
                            sb.append('\n')
                                    .append(
                                            I18n.tf(
                                                    SyncActivity.this,
                                                    "مفاتيح ناقصة (أمثلة): %s",
                                                    sample.toString()));
                        }
                        String name =
                                nameField.getText() == null
                                        ? ""
                                        : nameField.getText().toString().trim();
                        for (LanguagePackLogic.Pack existing :
                                CustomLanguageStore.list(SyncActivity.this)) {
                            if (existing.name != null && existing.name.equalsIgnoreCase(name)) {
                                sb.append('\n')
                                        .append(t("ستحل هذه الحزمة محل لغة مضافة بنفس الاسم"));
                                break;
                            }
                        }
                        sb.append('\n').append(t("أمثلة من الحزمة:"));
                        String[] examples = {"مهامي", "الإعدادات", "التركيز", "إضافة مهمة"};
                        for (String key : examples) {
                            String value = parsed.provided.get(key);
                            if (value == null) {
                                value =
                                        "ar".equals(fallback[0])
                                                ? key
                                                : I18n.translation("en", key);
                            }
                            sb.append('\n').append(key).append(" ← ").append(value);
                        }
                        report.setText(DisplayLogic.protectUnits(sb.toString()));
                    }
                };
        nameField.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        refresh.run();
                    }
                });
        refresh.run();

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        scroll.addView(
                root,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final AlertDialog dialog =
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("معاينة حزمة اللغة"))
                        .setView(scroll)
                        .setPositiveButton(t("اعتماد الحزمة"), null)
                        .setNegativeButton(t("إلغاء"), null)
                        .create();
        dialog.setOnShowListener(
                new DialogInterface.OnShowListener() {
                    @Override
                    public void onShow(DialogInterface d) {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                .setOnClickListener(
                                        new View.OnClickListener() {
                                            @Override
                                            public void onClick(View v) {
                                                approveImportPack(
                                                        dialog,
                                                        parsed,
                                                        nameField.getText() == null
                                                                ? ""
                                                                : nameField.getText().toString(),
                                                        codeField.getText() == null
                                                                ? ""
                                                                : codeField.getText().toString(),
                                                        rtl[0],
                                                        fallback[0],
                                                        applyNow.isChecked());
                                            }
                                        });
                    }
                });
        showPreparedDialog(dialog);
    }

    private void approveImportPack(
            final AlertDialog dialog,
            LanguagePackLogic.Parsed parsed,
            String name,
            String code,
            boolean rtl,
            String fallback,
            final boolean applyNow) {
        final LanguagePackLogic.Pack pack;
        try {
            pack = parsed.build(name, code, rtl, fallback);
        } catch (LanguagePackLogic.PackException e) {
            Toast.makeText(this, DisplayLogic.protectUnits(packErrorMessage(e)), Toast.LENGTH_LONG)
                    .show();
            return;
        }
        final String newId = LanguagePackLogic.idForName(pack.name);
        final boolean wasActive =
                newId.equals(LanguagePackLogic.modeId(AppPrefs.languageMode(this)));
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                boolean saved;
                                try {
                                    CustomLanguageStore.save(SyncActivity.this, pack);
                                    saved = true;
                                } catch (Exception e) {
                                    saved = false;
                                }
                                final boolean finalSaved = saved;
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                if (!finalSaved) {
                                                    toast("تعذّر حفظ ملف حزمة اللغة");
                                                    return;
                                                }
                                                dialog.dismiss();
                                                if (applyNow || wasActive) {
                                                    AppPrefs.setLanguage(
                                                            SyncActivity.this,
                                                            LanguagePackLogic.modeFor(
                                                                    pack.id, pack.rtl));
                                                    toast("حُفظت حزمة اللغة وطُبّقت");
                                                    applyLanguageChange();
                                                } else {
                                                    toast("حُفظت حزمة اللغة");
                                                    showPage(PAGE_LANGUAGES, cameFromHub);
                                                }
                                            }
                                        });
                            }
                        })
                .start();
    }

    private void confirmDeletePack(final LanguagePackLogic.Pack pack) {
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("حذف لغة مضافة؟"))
                        .setMessage(
                                DisplayLogic.protectUnits(
                                        I18n.tf(
                                                this,
                                                "ستُحذف «%s» من هذا الجهاز، وإن كانت لغة الواجهة"
                                                    + " الحالية ستعود الواجهة إلى العربية.",
                                                pack.name)))
                        .setPositiveButton(
                                t("حذف"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int which) {
                                        boolean wasActive =
                                                pack.id.equals(
                                                        LanguagePackLogic.modeId(
                                                                AppPrefs.languageMode(
                                                                        SyncActivity.this)));
                                        CustomLanguageStore.delete(SyncActivity.this, pack.id);
                                        if (wasActive) {
                                            // رجوع آمن صريح للعربية مع
                                            // إعادة تهيئة كل الشاشات
                                            AppPrefs.setLanguage(SyncActivity.this, "ar");
                                            toast("حُذفت حزمة اللغة");
                                            applyLanguageChange();
                                        } else {
                                            toast("حُذفت حزمة اللغة");
                                            showPage(PAGE_LANGUAGES, cameFromHub);
                                        }
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    private Button choiceButton(String label, boolean selected) {
        Button b = selected ? primaryButton(label) : secondaryButton(label, ink);
        b.setText((selected ? "✓ " : "") + b.getText());
        return oneLine(b);
    }

    /** نتيجة اختيار ملف حزمة لغة: حفظ التصدير أو قراءة الاستيراد. */
    private void handlePackResult(int requestCode, int resultCode, Intent data) {
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            toast("أُلغي الاختيار — لم يتغيّر شيء");
            return;
        }
        final Uri packUri = data.getData();
        if (requestCode == REQUEST_PACK_IMPORT) {
            readPackAsync(packUri);
            return;
        }
        final String json = pendingPackJson;
        pendingPackJson = null;
        pendingPackFileName = null;
        if (json == null) {
            toast("تعذّر حفظ ملف حزمة اللغة");
            return;
        }
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                boolean saved;
                                try {
                                    OutputStream out =
                                            getContentResolver().openOutputStream(packUri, "wt");
                                    if (out == null) {
                                        throw new java.io.IOException("open");
                                    }
                                    try {
                                        out.write(json.getBytes(StandardCharsets.UTF_8));
                                        out.flush();
                                    } finally {
                                        out.close();
                                    }
                                    saved = true;
                                } catch (Exception e) {
                                    saved = false;
                                }
                                final boolean finalSaved = saved;
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                toast(
                                                        finalSaved
                                                                ? "حُفظ ملف حزمة اللغة"
                                                                : "تعذّر حفظ ملف حزمة اللغة");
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

    /** عنوان قسم بهامش علوي أدمج من الافتراضي. */
    private TextView compactSection(String title) {
        TextView view = oneLine(sectionTitle(title));
        ((LinearLayout.LayoutParams) view.getLayoutParams()).topMargin = dp(10);
        return view;
    }

    private LinearLayout.LayoutParams lpWeight() {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(dp(4));
        return lp;
    }

    private Button intervalButton(String label, final int intervalDays) {
        Button b = secondaryButton(label, indigo);
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        chooseAutoBackupInterval(intervalDays);
                    }
                });
        return b;
    }

    // ---------- الحالة ----------

    private void refreshStatus() {
        refreshHubSummaries();
        if (externalSyncUi != null) externalSyncUi.refresh();
        if (taskBridgeUi != null) taskBridgeUi.refresh();
        if (statusView == null) return;
        boolean linked = SyncManager.isLinked(this);
        if (busy) {
            statusView.setText(t("جارٍ المزامنة…"));
            statusView.setTextColor(ink);
        } else if (linked) {
            statusView.setText(t("الحالة: المزامنة مربوطة ✓"));
            statusView.setTextColor(teal);
        } else {
            statusView.setText(t("الحالة: غير مربوط بعد"));
            statusView.setTextColor(ink);
        }

        StringBuilder detail = new StringBuilder();
        if (linked) {
            detail.append(I18n.tf(this, "الملف: %s\n", SyncManager.linkedFileName(this)));
        }
        detail.append(SyncManager.detailedStatusText(this));
        String status = AppPrefs.lastSyncStatus(this);
        if (status != null
                && !status.isEmpty()
                && !status.equals(AppPrefs.lastSyncError(this))
                && !"غير مربوط".equals(status)) {
            detail.append("\n").append(I18n.t(this, status));
        }
        detailView.setText(detail.toString());

        int pending = linked ? SyncManager.pendingCount(this) : 0;
        pendingView.setVisibility(pending > 0 ? View.VISIBLE : View.GONE);
        if (pending > 0) {
            pendingView.setText(
                    I18n.tf(
                            this,
                            "● %s — ستُرفع تلقائياً، أو اضغط «مزامنة الآن»",
                            SyncLogic.formatPending(pending, AppPrefs.language(this))));
        }

        String error = AppPrefs.lastSyncError(this);
        boolean hasError = linked && error != null && !error.isEmpty();
        if (errorRow != null) errorRow.setVisibility(hasError ? View.VISIBLE : View.GONE);
        retryButton.setVisibility(hasError && !busy ? View.VISIBLE : View.GONE);
        fixButton.setVisibility(View.GONE);
        if (hasError) {
            int kind = AppPrefs.syncLastErrorKind(this);
            SyncLogic.ErrorInfo info =
                    kind != SyncLogic.ERROR_NONE
                            ? SyncLogic.errorInfo(kind, AppPrefs.language(this))
                            : SyncLogic.classifyMessage(error, AppPrefs.language(this));
            errorView.setText(
                    I18n.tf(
                            this,
                            "آخر خطأ (%s، فشل متتالٍ %s): %s",
                            SyncLogic.errorKindLabel(info.kind, AppPrefs.language(this)),
                            String.valueOf(AppPrefs.syncConsecutiveFailures(this)),
                            I18n.t(this, error)));
            if (!busy && info.action == SyncLogic.ACTION_CONFIRM_MERGE) {
                fixButton.setText(t("مراجعة الملف وتأكيد الدمج"));
                fixButton.setVisibility(View.VISIBLE);
            } else if (!busy && info.action == SyncLogic.ACTION_REBIND) {
                fixButton.setText(t("إعادة ربط الملف"));
                fixButton.setVisibility(View.VISIBLE);
            } else if (!busy && info.action == SyncLogic.ACTION_OPEN_DRIVE) {
                fixButton.setText(t("فتح تطبيق Drive"));
                fixButton.setVisibility(View.VISIBLE);
            }
        }

        linkedButtons.setVisibility(linked ? View.VISIBLE : View.GONE);
        if (syncButton != null) {
            syncButton.setText(
                    AppPrefs.syncForceWriteManual(this)
                            ? t("مزامنة الآن (كتابة قسرية + تحقق)")
                            : t("مزامنة الآن"));
        }
        if (forceCheck != null && forceCheck.isChecked() != AppPrefs.syncForceWriteManual(this)) {
            forceCheck.setChecked(AppPrefs.syncForceWriteManual(this));
        }
        if (identityView != null) {
            identityView.setText(SyncManager.identityReportText(this));
        }
        if (copyReportButton != null) {
            copyReportButton.setVisibility(linked ? View.VISIBLE : View.GONE);
        }
        if (testFileButton != null) {
            testFileButton.setVisibility(linked ? View.VISIBLE : View.GONE);
            testFileButton.setEnabled(!busy);
        }
        if (logView != null) logView.setText(SyncManager.syncLogText(this));
        refreshAutoBackupStatus();
    }

    private void refreshAutoBackupStatus() {
        if (autoBackupView == null) return;
        int interval = AppPrefs.autoBackupIntervalDays(this);
        String name = AppPrefs.autoBackupName(this);
        boolean hasDest = AppPrefs.autoBackupUri(this) != null;
        StringBuilder sb = new StringBuilder();
        long last = AppPrefs.autoBackupLastAt(this);
        String dest =
                hasDest
                        ? (name == null || name.isEmpty()
                                ? SyncManager.AUTO_BACKUP_FILE_NAME
                                : name)
                        : t("غير مختارة بعد");
        String lastText =
                last > 0
                        ? SyncLogic.formatAbsolute(last, AppPrefs.language(this))
                                + " ("
                                + SyncLogic.formatRelative(
                                        System.currentTimeMillis(), last, AppPrefs.language(this))
                                + ")"
                        : t("لم يحدث بعد");
        sb.append(
                I18n.tf(
                        this,
                        "الفاصل: %s\nالوجهة: %s\nآخر نسخ تلقائي ناجح: %s",
                        SyncLogic.backupIntervalLabel(interval, AppPrefs.language(this)),
                        dest,
                        lastText));
        String status = AppPrefs.autoBackupLastStatus(this);
        if (status != null && !status.isEmpty()) {
            sb.append("\n").append(I18n.t(this, status));
        }
        autoBackupView.setText(sb.toString());
    }

    /** زر الإصلاح المناسب لنوع آخر خطأ: إعادة ربط أو فتح Drive. */
    private void runFixAction() {
        int kind = AppPrefs.syncLastErrorKind(this);
        SyncLogic.ErrorInfo info =
                kind != SyncLogic.ERROR_NONE
                        ? SyncLogic.errorInfo(kind, AppPrefs.language(this))
                        : SyncLogic.classifyMessage(
                                AppPrefs.lastSyncError(this), AppPrefs.language(this));
        if (info.action == SyncLogic.ACTION_CONFIRM_MERGE) {
            syncNow(); // يعرض حوار التباعد: دمج مؤكد أو إلغاء
        } else if (info.action == SyncLogic.ACTION_REBIND) {
            openSyncFile();
        } else if (info.action == SyncLogic.ACTION_OPEN_DRIVE) {
            openDriveApp();
        } else {
            syncNow();
        }
    }

    private void openDriveApp() {
        try {
            Intent launch =
                    getPackageManager().getLaunchIntentForPackage("com.google.android.apps.docs");
            if (launch != null) {
                startActivity(launch);
                return;
            }
            throw new Exception("Drive غير ظاهر");
        } catch (Exception e) {
            try {
                startActivity(
                        new Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com")));
            } catch (Exception ignored) {
                Toast.makeText(
                                this,
                                t("افتح تطبيق Google Drive يدوياً وانتظر رفع الملف"),
                                Toast.LENGTH_LONG)
                        .show();
            }
        }
    }

    private void shareSyncLog() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, t("سجل مزامنة مهامي"));
        send.putExtra(Intent.EXTRA_TEXT, SyncManager.shareLogText(this));
        try {
            startActivity(Intent.createChooser(send, t("مشاركة سجل المزامنة")));
        } catch (Exception e) {
            Toast.makeText(this, t("لا يوجد تطبيق مشاركة متاح"), Toast.LENGTH_LONG).show();
        }
    }

    // ---------- نسخ احتياطي تلقائي ----------

    private void chooseAutoBackupInterval(int intervalDays) {
        if (intervalDays != SyncLogic.AUTO_BACKUP_OFF && AppPrefs.autoBackupUri(this) == null) {
            // فاصل بلا وجهة لا معنى له: اختر الملف أولاً بهذا الفاصل
            pendingAutoBackupInterval = intervalDays;
            Toast.makeText(this, t("اختر ملف النسخ التلقائي أولاً"), Toast.LENGTH_SHORT).show();
            chooseAutoBackupDestination();
            return;
        }
        SyncManager.setAutoBackupInterval(this, intervalDays);
        Toast.makeText(
                        this,
                        I18n.tf(
                                this,
                                "النسخ التلقائي: %s",
                                SyncLogic.backupIntervalLabel(
                                        intervalDays, AppPrefs.language(this))),
                        Toast.LENGTH_SHORT)
                .show();
        refreshStatus();
        // إن كان مستحقاً سينفّذه الفحص؛ حدّث العرض بعده بقليل
        statusView.postDelayed(
                new Runnable() {
                    @Override
                    public void run() {
                        refreshStatus();
                    }
                },
                2000);
    }

    private void chooseAutoBackupDestination() {
        int interval = AppPrefs.autoBackupIntervalDays(this);
        pendingAutoBackupInterval =
                interval != SyncLogic.AUTO_BACKUP_OFF ? interval : SyncLogic.AUTO_BACKUP_DAILY;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, SyncManager.AUTO_BACKUP_FILE_NAME);
        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_AUTO_BACKUP_DEST);
        } catch (Exception e) {
            Toast.makeText(this, t("لا يوجد تطبيق ملفات متاح لاختيار الوجهة"), Toast.LENGTH_LONG)
                    .show();
        }
    }

    private void runAutoBackupNow() {
        if (AppPrefs.autoBackupUri(this) == null) {
            Toast.makeText(this, t("اختر ملف النسخ التلقائي أولاً"), Toast.LENGTH_SHORT).show();
            chooseAutoBackupDestination();
            return;
        }
        SyncManager.runAutoBackupAsync(
                this,
                new SyncManager.Callback() {
                    @Override
                    public void onResult(boolean success, String message, int changed) {
                        Toast.makeText(
                                        SyncActivity.this,
                                        message,
                                        success ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG)
                                .show();
                        refreshStatus();
                    }
                });
    }

    // ---------- ربط الملف عبر SAF ----------

    /**
     * إنشاء جديد مع ربط قائم يحتاج تأكيداً صريحاً (6.2): الملف الجديد يفصل أي طرف خارجي عن القديم
     * الذي يقرأه. بلا ربط قائم يكفي التحذير الظاهر بجانب الزر وتقديم «اختيار ملف موجود».
     */
    private void confirmCreateSyncFile() {
        if (!SyncManager.isLinked(this)) {
            createSyncFile();
            return;
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("إنشاء ملف جديد؟"))
                .setMessage(
                        I18n.tf(
                                this,
                                "أنت مربوط أصلاً بملف %s. إنشاء ملف جديد سيفصل أي طرف خارجي عن هذا"
                                    + " الملف القديم الذي يقرأه، وقد ينتهي بك الأمر بملفين بنفس"
                                    + " الاسم في Drive: التطبيق يكتب في أحدهما والطرف الآخر يقرأ"
                                    + " غيره.\n\n"
                                    + "الأفضل غالباً: «اختيار ملف موجود». متابعة الإنشاء رغم ذلك؟",
                                SyncManager.linkedFileName(this)))
                .setPositiveButton(
                        t("إنشاء جديد رغم التحذير"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                createSyncFile();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    private void createSyncFile() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, SyncManager.SYNC_FILE_NAME);
        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_CREATE);
        } catch (Exception e) {
            Toast.makeText(
                            this,
                            t("لا يوجد تطبيق ملفات/Drive متاح لاختيار المكان"),
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    private void openSyncFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // بعض مزوّدي Drive يعرضون JSON كنوع عام، فنقبل الكل ونتحقق من المحتوى.
        intent.setType("*/*");
        intent.putExtra(
                Intent.EXTRA_MIME_TYPES,
                new String[] {"application/json", "text/plain", "application/octet-stream"});
        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_OPEN);
        } catch (Exception e) {
            Toast.makeText(
                            this,
                            t("لا يوجد تطبيق ملفات/Drive متاح لاختيار الملف"),
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PACK_EXPORT || requestCode == REQUEST_PACK_IMPORT) {
            handlePackResult(requestCode, resultCode, data);
            return;
        }
        if (taskBridgeUi != null
                && taskBridgeUi.handleActivityResult(requestCode, resultCode, data)) {
            return;
        }
        if (requestCode == REQUEST_BACKUP_EXPORT || requestCode == REQUEST_BACKUP_IMPORT) {
            handleBackupResult(requestCode, resultCode, data);
            return;
        }
        if (requestCode == REQUEST_AUTO_BACKUP_DEST) {
            handleAutoBackupDestination(resultCode, data);
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == REQUEST_CREATE || requestCode == REQUEST_OPEN) {
                Toast.makeText(this, t("أُلغي اختيار الملف — لم يتغيّر شيء"), Toast.LENGTH_SHORT)
                        .show();
            }
            refreshStatus();
            return;
        }
        Uri uri = data.getData();
        int takeFlags =
                data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (takeFlags == 0) {
            takeFlags =
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri, takeFlags);
        } catch (SecurityException e) {
            Toast.makeText(
                            this,
                            t("تعذّر تثبيت إذن الوصول إلى الملف. جرّب اختيار ملف من Google Drive"),
                            Toast.LENGTH_LONG)
                    .show();
            refreshStatus();
            return;
        }
        // إن كان هناك ربط سابق لملف آخر، حرّر إذنه.
        String previous = AppPrefs.syncUri(this);
        if (previous != null && !previous.equals(uri.toString())) {
            SyncManager.unlink(this);
        }
        AppPrefs.setSyncUri(this, uri.toString());
        // جدولة الدوري فور الربط؛ المزامنة الفورية أدناه حسب نوع الاختيار
        SyncManager.onLinked(this, false);
        refreshStatus();
        if (requestCode == REQUEST_CREATE) {
            // ملف جديد فارغ: اكتب مهامك فيه مباشرة.
            runBusy(
                    new Runnable() {
                        @Override
                        public void run() {
                            SyncManager.writeOnlyAsync(SyncActivity.this, resultCallback());
                        }
                    });
        } else {
            syncNow();
        }
    }

    private void handleAutoBackupDestination(int resultCode, Intent data) {
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            Toast.makeText(this, t("أُلغي اختيار وجهة النسخ — لم يتغيّر شيء"), Toast.LENGTH_SHORT)
                    .show();
            refreshStatus();
            return;
        }
        Uri uri = data.getData();
        if (uri.toString().equals(AppPrefs.syncUri(this))) {
            Toast.makeText(
                            this,
                            t(
                                    "هذا ملف المزامنة نفسه — اختر ملفاً آخر للنسخ التلقائي حتى لا"
                                        + " يُكتب فوقه بصيغة النسخة"),
                            Toast.LENGTH_LONG)
                    .show();
            refreshStatus();
            return;
        }
        int takeFlags =
                data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (takeFlags == 0) {
            takeFlags =
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri, takeFlags);
        } catch (SecurityException e) {
            Toast.makeText(
                            this,
                            t("تعذّر تثبيت إذن الوصول إلى ملف النسخ. جرّب مكاناً آخر"),
                            Toast.LENGTH_LONG)
                    .show();
            refreshStatus();
            return;
        }
        // وجهة سابقة مختلفة: حرّر إذنها حتى لا تتراكم الأذونات
        String previous = AppPrefs.autoBackupUri(this);
        if (previous != null && !previous.equals(uri.toString())) {
            try {
                getContentResolver()
                        .releasePersistableUriPermission(Uri.parse(previous), takeFlags);
            } catch (Exception ignored) {
                // الإذن غير موجود أصلاً
            }
        }
        String name = SyncManager.fileNameForUri(this, uri.toString());
        SyncManager.setAutoBackupDestination(
                this,
                uri.toString(),
                name != null ? name : SyncManager.AUTO_BACKUP_FILE_NAME,
                pendingAutoBackupInterval);
        refreshStatus();
        runAutoBackupNow(); // إثبات فوري أن الوجهة قابلة للكتابة والتحقق
    }

    private void handleBackupResult(int requestCode, int resultCode, Intent data) {
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            Toast.makeText(this, t("أُلغي الاختيار — لم يتغيّر شيء"), Toast.LENGTH_SHORT).show();
            refreshStatus();
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQUEST_BACKUP_EXPORT) {
            BackupManager.exportToUriAsync(
                    this,
                    uri,
                    new BackupManager.Callback() {
                        @Override
                        public void onResult(boolean success, String message) {
                            Toast.makeText(SyncActivity.this, message, Toast.LENGTH_LONG).show();
                            refreshStatus();
                        }
                    });
        } else {
            BackupManager.readAndPreviewAsync(
                    this,
                    uri,
                    new Runnable() {
                        @Override
                        public void run() {
                            refreshStatus();
                        }
                    });
        }
    }

    /** «مزامنة الآن» اليدوية: فحص تباعد تفاعلي ثم قسرية حسب الخيار. */
    private void syncNow() {
        startInteractiveSync(false);
    }

    /** «اختبار ملف المزامنة»: فحص تباعد ثم كتابة/قراءة متحقق منهما. */
    private void testSyncFile() {
        if (!SyncManager.isLinked(this)) {
            Toast.makeText(this, t("اربط ملف المزامنة أولاً"), Toast.LENGTH_SHORT).show();
            return;
        }
        startInteractiveSync(true);
    }

    /**
     * مسار تفاعلي (ربط/اختيار ملف/مزامنة يدوية/اختبار ملف): إن بدا الملف آخر/قديماً اعرض خيار
     * دمج/إلغاء بدل الدمج الصامت؛ الخلفية وحدها توقف وتسجّل حالة (SyncManager). الإلغاء لا يمسّ
     * شيئاً.
     */
    private void startInteractiveSync(final boolean testFile) {
        if (busy) return;
        busy = true;
        refreshStatus();
        SyncManager.checkDivergenceAsync(
                this,
                new SyncManager.DivergenceCallback() {
                    @Override
                    public void onResult(boolean divergent, String reasonAr) {
                        if (isFinishing() || isDestroyed()) {
                            busy = false;
                            return;
                        }
                        if (!divergent) {
                            runInteractiveSync(testFile, false);
                            return;
                        }
                        busy = false;
                        refreshStatus();
                        showDivergenceDialog(testFile, reasonAr);
                    }
                });
    }

    private void showDivergenceDialog(final boolean testFile, String reasonAr) {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("يبدو أن هذا ملف آخر/قديم"))
                .setMessage(
                        I18n.tf(
                                this,
                                "%s\n\n"
                                    + "%s\n\n"
                                    + "الدمج اتحادي (الأحدث يفوز) ولن يحذف مهامك المحلية، لكن"
                                    + " الكتابة بعدها ستكون في هذا الملف. إن كان طرف خارجي يقرأ"
                                    + " ملفاً آخر بنفس الاسم فلن يرى تحديثاتك. الأفضل إلغاء واختيار"
                                    + " الملف الصحيح من «اختيار ملف موجود» إن شككت.",
                                I18n.t(this, reasonAr),
                                SyncManager.identityReportText(this)))
                .setPositiveButton(
                        t("دمج وكتابة في هذا الملف"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                busy = true;
                                refreshStatus();
                                runInteractiveSync(testFile, true);
                            }
                        })
                .setNegativeButton(
                        t("إلغاء"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Toast.makeText(
                                                SyncActivity.this,
                                                t("أُلغي — لم يُدمج ولم يُكتب شيء"),
                                                Toast.LENGTH_SHORT)
                                        .show();
                                refreshStatus();
                            }
                        })
                .show();
    }

    private void runInteractiveSync(boolean testFile, boolean bypassDivergence) {
        if (testFile) {
            SyncManager.testSyncFileAsync(this, testFileCallback(), bypassDivergence);
        } else {
            SyncManager.syncManualAsync(this, resultCallback(), bypassDivergence);
        }
    }

    private SyncManager.Callback testFileCallback() {
        return new SyncManager.Callback() {
            @Override
            public void onResult(boolean success, String message, int changedCount) {
                busy = false;
                refreshStatus();
                if (!success) {
                    Toast.makeText(SyncActivity.this, message, Toast.LENGTH_LONG).show();
                    return;
                }
                long pingAt = AppPrefs.syncAssistantPingAt(SyncActivity.this);
                new AlertDialog.Builder(SyncActivity.this, dialogTheme())
                        .setTitle(t("كُتب اختبار ملف المزامنة ✓"))
                        .setMessage(
                                I18n.tf(
                                        SyncActivity.this,
                                        "كُتبت علامة الوقت في الملف وتُحقق منها بقراءة راجعة."
                                            + " للمقارنة مع طرف يقرأ الملف اسأله:\n\n"
                                            + "«هل ترى حقل assistant_ping_at بقيمة %s؟ وكم مهمة"
                                            + " مفتوحة وكلية ترى؟»\n\n"
                                            + "%s\n\n"
                                            + "إن لم يرَ القيمة نفسها أو اختلفت الأعداد كثيراً، فهو"
                                            + " يقرأ ملفاً آخر بنفس الاسم في Drive.",
                                        String.valueOf(pingAt),
                                        SyncManager.identityReportText(SyncActivity.this)))
                        .setPositiveButton(
                                t("نسخ تقرير مزامنة"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        copySyncReport();
                                    }
                                })
                        .setNegativeButton(t("حسناً"), null)
                        .show();
            }
        };
    }

    /** نسخ «تقرير مزامنة» قصير آمن: اسم وبصمة وأعداد وأوقات وحالة فقط. */
    private void copySyncReport() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, t("تعذّر الوصول إلى الحافظة"), Toast.LENGTH_LONG).show();
            return;
        }
        clipboard.setPrimaryClip(
                ClipData.newPlainText("mahami-sync-report", SyncManager.identityReportText(this)));
        Toast.makeText(this, t("نُسخ تقرير المزامنة للمقارنة"), Toast.LENGTH_SHORT).show();
    }

    private void runBusy(Runnable action) {
        busy = true;
        refreshStatus();
        action.run();
    }

    private SyncManager.Callback resultCallback() {
        return new SyncManager.Callback() {
            @Override
            public void onResult(boolean success, String message, int changedCount) {
                busy = false;
                Toast.makeText(
                                SyncActivity.this,
                                message,
                                success ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG)
                        .show();
                refreshStatus();
            }
        };
    }

    private void confirmUnlink() {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("فك الربط"))
                .setMessage(
                        t(
                                "سيتوقف التطبيق عن مزامنة ملف Drive، وتبقى مهامك المحلية والملف"
                                    + " نفسه كما هما. متابعة؟"))
                .setPositiveButton(
                        t("فك الربط"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                SyncManager.unlink(SyncActivity.this);
                                Toast.makeText(
                                                SyncActivity.this,
                                                t("فُكّ الربط"),
                                                Toast.LENGTH_SHORT)
                                        .show();
                                refreshStatus();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    // ---------- بدائل يدوية ----------

    private void shareTasks() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, t("مهامي"));
        send.putExtra(Intent.EXTRA_TEXT, SyncManager.shareText(this));
        try {
            startActivity(Intent.createChooser(send, t("إرسال المهام إلى مساعدك")));
        } catch (Exception e) {
            Toast.makeText(this, t("لا يوجد تطبيق مشاركة متاح"), Toast.LENGTH_LONG).show();
        }
    }

    private void copySyncData() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, t("تعذّر الوصول إلى الحافظة"), Toast.LENGTH_LONG).show();
            return;
        }
        clipboard.setPrimaryClip(
                ClipData.newPlainText("mahami-tasks", SyncManager.exportJson(this)));
        Toast.makeText(this, t("نُسخت بيانات مزامنة المهام"), Toast.LENGTH_SHORT).show();
    }

    private void showImportDialog() {
        final EditText field = new EditText(this);
        field.setHint(t("الصق هنا بيانات JSON لمهامك…"));
        field.setTypeface(appFont(false));
        field.setIncludeFontPadding(false);
        field.setTextSize(13);
        field.setTextColor(ink);
        field.setHintTextColor(muted);
        field.setLayoutDirection(layoutDir());
        field.setTextDirection(textDir());
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setMinLines(5);
        field.setPadding(dp(14), dp(10), dp(14), dp(10));
        field.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(16), dp(4), dp(16), dp(0));
        wrap.addView(field);

        // لصق سريع من الحافظة إن وُجد نص
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null
                && clipboard.hasPrimaryClip()
                && clipboard.getPrimaryClip() != null
                && clipboard.getPrimaryClip().getItemCount() > 0) {
            CharSequence clip = clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (clip != null && clip.toString().contains("{")) {
                field.setText(clip.toString());
            }
        }

        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("استيراد بيانات مهام"))
                        .setMessage(
                                t(
                                        "سيُدمج المحتوى مع مهامك (الأحدث يفوز لكل مهمة) دون حذف أي"
                                            + " مهمة محلية."))
                        .setView(wrap)
                        .setPositiveButton(
                                t("استيراد ودمج"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        final String text = field.getText().toString();
                                        if (text.trim().isEmpty()) {
                                            Toast.makeText(
                                                            SyncActivity.this,
                                                            t("الصق بيانات JSON أولاً"),
                                                            Toast.LENGTH_SHORT)
                                                    .show();
                                            return;
                                        }
                                        runBusy(
                                                new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        SyncManager.importJsonAsync(
                                                                SyncActivity.this,
                                                                text,
                                                                resultCallback());
                                                    }
                                                });
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }
}
