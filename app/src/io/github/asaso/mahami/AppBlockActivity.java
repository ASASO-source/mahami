package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * إعدادات حظر التطبيقات أثناء التركيز واختيار التطبيقات المحظورة. الحظر شاشة تظهر فوق التطبيق
 * المختار أثناء مرحلة تركيز جارية فقط، عبر خدمة إمكانية وصول يفعّلها المستخدم بنفسه.
 *
 * <p>6.8-beta: قائمة التطبيقات شبكة مربعات (أيقونة فوق الاسم) بأعمدة تتكيف مع العرض والخط واتجاه
 * الواجهة، وتحديد تلقائي سريع تقديري (ألعاب/متصفحات/شبكات اجتماعية/الأكثر تشتيتاً) عبر
 * AppSelectLogic دون أي إذن جديد: فئة النظام المعلنة ونيتا المتصفح/اللونشر وقوائم حزم معروفة فقط،
 * لا إحصاءات استخدام. الحفظ كما كان: مجموعة حزم في AppPrefs.blockedPackages بصيغتها نفسها.
 */
public class AppBlockActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    private static final class AppEntry {
        final AppSelectLogic.AppInfo info;
        Drawable icon;
        boolean iconLoaded;

        AppEntry(AppSelectLogic.AppInfo info) {
            this.info = info;
        }
    }

    /** مراجع خلية شبكة لتحديث مظهرها عند التبديل دون إعادة بناء القائمة. */
    private static final class CellHolder {
        AppEntry entry;
        LinearLayout cell;
        TextView badge;
        TextView label;
    }

    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppSelectLogic.AppInfo> allInfos = new ArrayList<>();
    private final Map<String, AppEntry> entryByPkg = new HashMap<>();
    private final Set<String> homePackages = new HashSet<>();

    /** نتيجة البحث الحالية: نطاق أزرار التحديد الجماعي عند وجود بحث. */
    private List<AppSelectLogic.AppInfo> currentFiltered = new ArrayList<>();

    private LinearLayout appsContainer;
    private TextView serviceStatusView;
    private TextView counterView;
    private TextView scopeView;
    private EditText searchField;
    private String searchQuery = "";
    // قفل التعديل الصارم (6.13-beta): شريط حالة وعناصر تُعطَّل
    // أثناء مرحلة عمل صارمة، مع حارس حيّ عند كل محاولة تعديل.
    private TextView lockBannerView;
    private CheckBox blockToggleView;
    private CheckBox strictToggleView;
    private CheckBox lockToggleView;
    private final List<Button> editButtons = new ArrayList<>();
    private boolean suppressToggleEvents = false;
    private final Handler lockHandler = new Handler(Looper.getMainLooper());
    private final Runnable lockTicker =
            new Runnable() {
                @Override
                public void run() {
                    refreshLockState();
                    lockHandler.postDelayed(this, 1000);
                }
            };

    /**
     * ثبات التمرير (6.12-beta): إعادة بناء شبكة التطبيقات (بحث/تحديد جماعي/سريع/تدوير) تحفظ
     * المرساة، وتركيز حقل البحث خارج الشبكة فلا يُمسّ ولا تُغلق اللوحة.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadLaunchableApps();
        pruneSavedSelection();
        if (savedInstanceState != null) {
            String savedQuery = savedInstanceState.getString("appBlockQuery");
            if (savedQuery != null) searchQuery = savedQuery;
        }
        scrollKeeper.restoreState(savedInstanceState, "appBlockScroll");
        setContentView(buildUi());
        if (searchField != null && !searchQuery.isEmpty()) {
            // يعيد بناء القائمة عبر مراقب النص نفسه
            searchField.setText(searchQuery);
            searchField.setSelection(searchQuery.length());
        } else {
            rebuildAppList();
        }
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("appBlockQuery", searchQuery);
        scrollKeeper.saveState(outState, "appBlockScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateServiceStatus();
        refreshLockState();
        lockHandler.removeCallbacks(lockTicker);
        lockHandler.postDelayed(lockTicker, 1000);
    }

    @Override
    protected void onPause() {
        lockHandler.removeCallbacks(lockTicker);
        super.onPause();
    }

    /** true إن كان التعديل مقفلاً صارماً (مع عرض رسالة بالوقت المتبقي). */
    private boolean guardEdit() {
        if (!FocusStore.editLocked(this)) return false;
        showEditLockedMessage();
        return true;
    }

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

    /** يعكس تفعيل الصارم الضمني مع قفل مهامي على مفتاحه. */
    private void syncStrictToggleChecked() {
        if (strictToggleView == null) return;
        suppressToggleEvents = true;
        strictToggleView.setChecked(true);
        suppressToggleEvents = false;
    }

    /**
     * يعكس حالة قفل التعديل على الشريط والعناصر دون إعادة بناء الشاشة (ثبات تمرير): تُعطَّل مفاتيح
     * الحظر/الصارم وأزرار التحديد، وخلايا الشبكة يحرسها toggleApp حيّاً.
     */
    private void refreshLockState() {
        boolean locked = FocusStore.editLocked(this);
        if (lockBannerView != null) {
            lockBannerView.setVisibility(locked ? View.VISIBLE : View.GONE);
            if (locked) {
                lockBannerView.setText(
                        tf(
                                "الوضع الصارم: التعديل مقفل حتى تنتهي مرحلة التركيز الحالية. الوقت"
                                    + " المتبقي: %s",
                                StrictLockLogic.formatRemaining(
                                        FocusStore.editLockRemainingMillis(this))));
            }
        }
        if (blockToggleView != null) blockToggleView.setEnabled(!locked);
        if (strictToggleView != null) strictToggleView.setEnabled(!locked);
        if (lockToggleView != null) lockToggleView.setEnabled(!locked);
        for (Button button : editButtons) {
            button.setEnabled(!locked);
            button.setAlpha(locked ? 0.45f : 1f);
        }
    }

    /**
     * التدوير/تغيّر الحجم أو الخط دون إعادة إنشاء النشاط (configChanges في المانيفست): الحواف تُعاد
     * في BaseActivity، وهنا تُعاد الشبكة بأعمدة تناسب العرض والخط الجديدين.
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        rebuildAppList();
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        // حشوة الحواف (شريط حالة/تنقل/لوحة مفاتيح) تُضاف على
        // التمرير نفسه في applyInsets؛ بلا قصّ حشوة لا تُقطع أول
        // بطاقة تحت شريط الحالة ولا آخر خلية فوق شريط التنقل.
        scroll.setClipToPadding(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setGravity(Gravity.TOP);
        root.setPadding(
                dp(AppSelectLogic.PAGE_SIDE_DP),
                dp(AppSelectLogic.PAGE_TOP_DP),
                dp(AppSelectLogic.PAGE_SIDE_DP),
                dp(AppSelectLogic.PAGE_BOTTOM_DP));
        scroll.addView(
                root,
                new ScrollView.LayoutParams(
                        ScrollView.LayoutParams.MATCH_PARENT,
                        ScrollView.LayoutParams.WRAP_CONTENT));
        scrollKeeper.attach(scroll, root);

        // شاشة فرعية بلا شريط تنقل (0.6.17): رجوع واضح
        // بجانب العنوان في سطر واحد.
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(layoutDir());
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.addView(backButton(), lpWrap());
        TextView blockTitle = oneLine(text("حظر التطبيقات أثناء التركيز", 21, ink, true));
        LinearLayout.LayoutParams blockTitleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blockTitleLp.setMarginStart(dp(8));
        headerRow.addView(blockTitle, blockTitleLp);
        root.addView(headerRow, lpMatch());

        root.addView(
                infoNote(
                        "حظر التطبيقات",
                        "شاشة تركيز فوق المختار أثناء العمل فقط.",
                        "لا يستطيع أندرويد إيقاف التطبيقات الأخرى قسراً؛ يعرض «مهامي» شاشة «وقت"
                            + " التركيز» فوق التطبيق المختار أثناء مرحلة تركيز جارية فقط — لا في"
                            + " الاستراحة ولا عند إيقاف المؤقّت. يتم ذلك بخدمة إمكانية وصول تفعّلها"
                            + " بنفسك؛ تراقب اسم حزمة التطبيق في المقدمة فقط، ولا تقرأ الشاشة ولا"
                            + " تجمع أو ترسل بيانات."),
                lpMatchTop(10));

        lockBannerView = text("", 14, amber, true);
        lockBannerView.setMaxLines(2);
        lockBannerView.setEllipsize(TextUtils.TruncateAt.END);
        lockBannerView.setLineSpacing(0, 1.3f);
        lockBannerView.setVisibility(View.GONE);
        root.addView(lockBannerView, lpMatchTop(10));

        // ---------- حالة خدمة إمكانية الوصول ----------
        root.addView(compactSection("خدمة إمكانية الوصول"));
        LinearLayout serviceCard = card();
        serviceStatusView = text("", 15, ink, true);
        // نص التشخيص قد يطول (توقف خدمة/إرشاد إعادة تفعيل) فلا يُقص
        serviceStatusView.setMaxLines(2);
        // ارتفاع محجوز: تغيّر سطور الحالة عند العودة من
        // إعدادات النظام لا يدفع بقية الشاشة.
        serviceStatusView.setMinLines(2);
        serviceCard.addView(dynamicStatusRow("خدمة إمكانية الوصول", serviceStatusView), lpMatch());
        serviceCard.addView(
                infoNote(
                        "خدمة إمكانية الوصول",
                        "فعّل «مهامي» من إعدادات النظام.",
                        "لتفعيلها: افتح الإعدادات، اختر «مهامي» من قائمة الخدمات، ثم فعّل الخدمة."
                            + " يمكنك تعطيلها من هناك في أي وقت."),
                lpMatchTop(6));
        Button openSettings = primaryButton("فتح إعدادات إمكانية الوصول");
        openSettings.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        } catch (Exception e) {
                            toast("تعذّر فتح إعدادات إمكانية الوصول");
                        }
                    }
                });
        serviceCard.addView(openSettings, lpMatchTop(10));
        root.addView(serviceCard, lpMatchTop(8));

        // ---------- المفاتيح ----------
        root.addView(compactSection("الإعدادات"));
        LinearLayout settingsCard = card();

        CheckBox blockToggle = checkRow("تفعيل الحظر أثناء التركيز", AppPrefs.blockEnabled(this));
        blockToggleView = blockToggle;
        blockToggle.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        if (suppressToggleEvents) return;
                        if (!AppPrefs.setBlockEnabled(AppBlockActivity.this, isChecked)) {
                            suppressToggleEvents = true;
                            buttonView.setChecked(AppPrefs.blockEnabled(AppBlockActivity.this));
                            suppressToggleEvents = false;
                            showEditLockedMessage();
                        }
                    }
                });
        settingsCard.addView(blockToggle, lpMatch());

        settingsCard.addView(
                infoNote(
                        "تفعيل الحظر",
                        "عند الإيقاف لا تظهر شاشة الحظر.",
                        "عند الإيقاف لن تظهر شاشة الحظر حتى لو كانت الخدمة مفعّلة والتطبيقات"
                            + " مختارة."),
                lpMatch());

        CheckBox strictToggle = checkRow("الوضع الصارم", AppPrefs.strictMode(this));
        strictToggleView = strictToggle;
        strictToggle.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(
                            final CompoundButton buttonView, final boolean isChecked) {
                        if (suppressToggleEvents) return;
                        if (isChecked
                                && FocusStore.hasSession(AppBlockActivity.this)
                                && FocusStore.currentPhase(AppBlockActivity.this)
                                        == PomodoroLogic.PHASE_WORK
                                && FocusStore.isStarted(AppBlockActivity.this)) {
                            // التفعيل أثناء مرحلة عمل بدأت يقفل فوراً: تأكيد صريح
                            new AlertDialog.Builder(AppBlockActivity.this, dialogTheme())
                                    .setTitle(t("تفعيل الوضع الصارم الآن؟"))
                                    .setMessage(
                                            t(
                                                    "أثناء مرحلة التركيز لن تستطيع إيقاف المؤقّت أو"
                                                        + " إنهاء الجلسة مبكراً، ولن تستطيع تعديل"
                                                        + " قائمة التطبيقات المحظورة أو إعدادات"
                                                        + " الحظر والمؤقّت أو مدد المراحل حتى تنتهي"
                                                        + " مرحلة التركيز. مخرج الطوارئ الوحيد:"
                                                        + " تعطيل خدمة «مهامي» من إعدادات أندرويد ←"
                                                        + " إمكانية الوصول."))
                                    .setPositiveButton(
                                            t("تفعيل الوضع الصارم"),
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface d, int w) {
                                                    AppPrefs.setStrictMode(
                                                            AppBlockActivity.this, true);
                                                    refreshLockState();
                                                }
                                            })
                                    .setNegativeButton(
                                            t("إلغاء"),
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface d, int w) {
                                                    suppressToggleEvents = true;
                                                    buttonView.setChecked(false);
                                                    suppressToggleEvents = false;
                                                }
                                            })
                                    .setOnCancelListener(
                                            new DialogInterface.OnCancelListener() {
                                                @Override
                                                public void onCancel(DialogInterface d) {
                                                    suppressToggleEvents = true;
                                                    buttonView.setChecked(false);
                                                    suppressToggleEvents = false;
                                                }
                                            })
                                    .show();
                            return;
                        }
                        if (!AppPrefs.setStrictMode(AppBlockActivity.this, isChecked)) {
                            suppressToggleEvents = true;
                            buttonView.setChecked(AppPrefs.strictMode(AppBlockActivity.this));
                            suppressToggleEvents = false;
                            showEditLockedMessage();
                        } else if (!isChecked && lockToggleView != null) {
                            // القفل داخل الصارم: إطفاؤه أطفأ القفل معه
                            suppressToggleEvents = true;
                            lockToggleView.setChecked(false);
                            suppressToggleEvents = false;
                        }
                    }
                });
        LinearLayout.LayoutParams strictLp = lpMatch();
        strictLp.topMargin = dp(10);
        settingsCard.addView(strictToggle, strictLp);

        settingsCard.addView(
                infoNote(
                        "الوضع الصارم",
                        "لا إنهاء مبكر ولا تعديل أثناء التركيز.",
                        "في الوضع الصارم لا يوجد زر إنهاء مبكر على شاشة الحظر، وتُقفل قائمة"
                            + " المحظورة وإعدادات الحظر والمؤقّت من التعديل أثناء مرحلة التركيز."
                            + " ومخرج الطوارئ دائماً ممكن: تعطيل خدمة «مهامي» من إعدادات أندرويد ←"
                            + " إمكانية الوصول."),
                lpMatch());

        // قفل على مهامي: مستوى داخل الصارم مستقل عن حظر
        // التطبيقات المختارة أعلاه.
        CheckBox lockToggle =
                checkRow("قفل على مهامي (داخل الوضع الصارم)", AppPrefs.lockOnApp(this));
        lockToggleView = lockToggle;
        lockToggle.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(
                            final CompoundButton buttonView, final boolean isChecked) {
                        if (suppressToggleEvents) return;
                        if (isChecked
                                && FocusStore.hasSession(AppBlockActivity.this)
                                && FocusStore.currentPhase(AppBlockActivity.this)
                                        == PomodoroLogic.PHASE_WORK
                                && FocusStore.isStarted(AppBlockActivity.this)) {
                            // التفعيل أثناء مرحلة عمل بدأت يقفل فوراً
                            new AlertDialog.Builder(AppBlockActivity.this, dialogTheme())
                                    .setTitle(t("تفعيل القفل على مهامي الآن؟"))
                                    .setMessage(t(LockOnAppLogic.CONFIRM_MESSAGE_AR))
                                    .setPositiveButton(
                                            t("تفعيل القفل على مهامي"),
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface d, int w) {
                                                    AppPrefs.setLockOnApp(
                                                            AppBlockActivity.this, true);
                                                    syncStrictToggleChecked();
                                                    refreshLockState();
                                                }
                                            })
                                    .setNegativeButton(
                                            t("إلغاء"),
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface d, int w) {
                                                    suppressToggleEvents = true;
                                                    buttonView.setChecked(false);
                                                    suppressToggleEvents = false;
                                                }
                                            })
                                    .setOnCancelListener(
                                            new DialogInterface.OnCancelListener() {
                                                @Override
                                                public void onCancel(DialogInterface d) {
                                                    suppressToggleEvents = true;
                                                    buttonView.setChecked(false);
                                                    suppressToggleEvents = false;
                                                }
                                            })
                                    .show();
                            return;
                        }
                        if (!AppPrefs.setLockOnApp(AppBlockActivity.this, isChecked)) {
                            suppressToggleEvents = true;
                            buttonView.setChecked(AppPrefs.lockOnApp(AppBlockActivity.this));
                            suppressToggleEvents = false;
                            showEditLockedMessage();
                        } else if (isChecked) {
                            syncStrictToggleChecked();
                        }
                    }
                });
        LinearLayout.LayoutParams lockLp = lpMatch();
        lockLp.topMargin = dp(10);
        settingsCard.addView(lockToggle, lockLp);

        settingsCard.addView(
                infoNote(
                        "القفل على مهامي",
                        "مستوى مستقل عن حظر التطبيقات.",
                        "مستوى مستقل عن حظر التطبيقات المختارة: يعمل حتى لو كان الحظر متوقفاً أو لم"
                            + " تختر تطبيقات. أثناء مرحلة عمل صارمة تُثبَّت الشاشة على مهامي ويعيدك"
                            + " التطبيق فوراً إن حاولت فتح غيره."),
                lpMatch());
        root.addView(settingsCard, lpMatchTop(8));

        // ---------- تحديد تلقائي سريع ----------
        root.addView(compactSection("اختيار سريع"));
        LinearLayout quickCard = card();

        quickCard.addView(
                infoNote(
                        "اختيار سريع",
                        "يُضاف لتحديدك الحالي ولا يستبدله.",
                        "تُضاف التطبيقات المطابقة إلى تحديدك الحالي ولا تستبدله؛ "
                                + "يمكنك إلغاء أي منها من الشبكة أدناه."),
                lpMatch());

        // صفّان × زرّان، والعدّاد بجانب كل نوع من التطبيقات المثبتة فعلاً
        String[] kindLabels = {
            "🎮 الألعاب", "🌐 المتصفحات",
            "💬 شبكات اجتماعية", "🔥 الأكثر تشتيتاً (تقدير)"
        };
        for (int rowStart = 0; rowStart < kindLabels.length; rowStart += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(layoutDir());
            for (int i = rowStart; i < rowStart + 2; i++) {
                final int kind = i;
                int count = AppSelectLogic.countKind(allInfos, kind);
                Button button = secondaryButton(kindLabels[i], teal);
                button.setText(tf("%s (%s)", t(kindLabels[i]), count));
                button.setPadding(dp(6), dp(8), dp(6), dp(8));
                button.setEnabled(count > 0);
                if (count == 0) button.setAlpha(0.45f);
                button.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                quickSelectKind(kind);
                            }
                        });
                if (count > 0) editButtons.add(button);
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(dp(3), 0, dp(3), 0);
                row.addView(button, lp);
            }
            quickCard.addView(row, lpMatchTop(8));
        }

        quickCard.addView(
                infoNote(
                        "التصنيف التقديري",
                        "تقديري؛ راجع التحديد بعد إضافته.",
                        "التصنيف تقديري: يعتمد على فئة التطبيق التي يعلنها مطوّره "
                                + "للنظام — وقد تكون غير محددة أو غير دقيقة — وعلى نية "
                                + "المتصفح وقائمة حزم معروفة. لا يعتمد على مدة استخدامك "
                                + "الفعلية، لأن «مهامي» لا يطلب إذن إحصاءات الاستخدام؛ "
                                + "فـ«الأكثر تشتيتاً» يعني أنواعاً مشتتة عادة لا الأكثر "
                                + "استعمالاً عندك. راجع التحديد بعد إضافته."),
                lpMatchTop(8));

        quickCard.addView(
                statusNote(
                        "حظر واتساب",
                        "لن تصل لمساعدك عبر واتساب أثناء الجلسة.",
                        "تنبيه: حظر واتساب يعني أنك لن تستطيع الوصول إلى مساعدي عبر واتساب أثناء"
                            + " جلسة التركيز حتى تنتهي مرحلة العمل.",
                        amber),
                lpMatchTop(8));
        root.addView(quickCard, lpMatchTop(8));

        // ---------- شبكة التطبيقات ----------
        root.addView(compactSection("التطبيقات المحظورة"));
        counterView = text("", 14, teal, true);
        counterView.setMaxLines(2);
        counterView.setMinLines(2);
        counterView.setEllipsize(TextUtils.TruncateAt.END);
        root.addView(counterView, lpMatchTop(6));

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setLayoutDirection(layoutDir());
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchField = inputField("ابحث عن تطبيق…", false, false);
        searchField.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        searchQuery = s == null ? "" : s.toString().trim();
                        rebuildAppList();
                    }
                });
        searchRow.addView(
                searchField,
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button clearSearch = smallButton("مسح البحث", teal);
        clearSearch.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (searchField != null) searchField.setText("");
                    }
                });
        searchRow.addView(clearSearch, lpWrap());
        root.addView(searchRow, lpMatchTop(8));

        // نطاق الأزرار الجماعية موسوم صراحة ويتحدث مع البحث
        scopeView = text("", 12.5f, muted, false);
        scopeView.setMaxLines(2);
        scopeView.setMinLines(2);
        scopeView.setEllipsize(TextUtils.TruncateAt.END);
        root.addView(scopeView, lpMatchTop(8));

        LinearLayout bulkRow = new LinearLayout(this);
        bulkRow.setOrientation(LinearLayout.HORIZONTAL);
        bulkRow.setLayoutDirection(layoutDir());
        String[] bulkLabels = {"تحديد الكل", "إلغاء التحديد", "عكس التحديد"};
        int[] bulkOps = {
            AppSelectLogic.OP_SELECT_ALL, AppSelectLogic.OP_CLEAR, AppSelectLogic.OP_INVERT
        };
        for (int i = 0; i < bulkLabels.length; i++) {
            final int op = bulkOps[i];
            Button button = secondaryButton(bulkLabels[i], teal);
            button.setPadding(dp(6), dp(8), dp(6), dp(8));
            button.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            applyBulk(op);
                        }
                    });
            editButtons.add(button);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            bulkRow.addView(button, lp);
        }
        root.addView(bulkRow, lpMatchTop(6));

        appsContainer = new LinearLayout(this);
        appsContainer.setOrientation(LinearLayout.VERTICAL);
        appsContainer.setLayoutDirection(layoutDir());
        root.addView(appsContainer, lpMatchTop(8));

        // حواف النظام كاملة فوق حشوة الجذر الأساسية: علوياً تحت
        // شريط الحالة/القصّة، وسفلياً فوق شريط التنقل/اللوحة،
        // مع PAGE_BOTTOM_DP خلوصاً بعد آخر خلية.
        applyInsets(scroll);
        refreshLockState();
        return scroll;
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

    // ---------- حالة الخدمة ----------

    private void updateServiceStatus() {
        if (serviceStatusView == null) return;
        scrollKeeper.beginRebuild();
        // مفعّلة في الإعدادات ≠ عاملة الآن: قتل النظام/توفير الطاقة
        // يوقفها وهي ما تزال «مفعّلة»، والتشخيص يفرّق بينهما صراحة
        int health =
                BlockLogic.serviceHealth(
                        FocusAccessibilityService.isEnabledInSettings(this),
                        FocusAccessibilityService.isRunningNow(this),
                        AppPrefs.blockEnabled(this),
                        AppPrefs.blockedPackages(this).size());
        String status = t(BlockLogic.serviceHealthTextAr(health));
        long lastSeen = AppPrefs.blockServiceLastSeenAt(this);
        if (health == BlockLogic.SERVICE_ENABLED_NOT_RUNNING && lastSeen > 0) {
            status +=
                    tf(
                            "\nآخر ظهور معروف للخدمة: %s (%s).",
                            SyncLogic.formatAbsoluteAr(lastSeen),
                            SyncLogic.formatRelativeAr(System.currentTimeMillis(), lastSeen));
        }
        serviceStatusView.setText(status);
        serviceStatusView.setTextColor(health == BlockLogic.SERVICE_OK ? teal : amber);
        scrollKeeper.endRebuild(false);
    }

    // ---------- تحميل التطبيقات وتصنيفها ----------

    private void loadLaunchableApps() {
        allApps.clear();
        allInfos.clear();
        entryByPkg.clear();
        homePackages.clear();
        PackageManager pm = getPackageManager();

        // إشارات التصنيف/الاستثناء من نيات النظام ضمن رؤية الحزم
        // الحالية (MAIN/LAUNCHER في المانيفست) — بلا أي إذن جديد.
        Set<String> browserPackages = queryPackages(pm, Intent.CATEGORY_APP_BROWSER);
        homePackages.addAll(queryPackages(pm, Intent.CATEGORY_HOME));

        Intent launcher = new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);
        Set<String> seen = new HashSet<>();
        String ownPackage = getPackageName();
        for (ResolveInfo info : resolved) {
            if (info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (pkg == null || !seen.add(pkg)) continue;
            // تطبيقنا والنظام واللونشر (أياً كان مصنّعه) لا تُعرض ولا تُحظر
            if (BlockLogic.isNeverBlocked(pkg, ownPackage, homePackages)) {
                continue;
            }
            CharSequence labelChars = info.loadLabel(pm);
            String label =
                    labelChars == null || labelChars.length() == 0 ? pkg : labelChars.toString();
            int category =
                    info.activityInfo.applicationInfo == null
                            ? AppSelectLogic.CAT_UNDEFINED
                            : info.activityInfo.applicationInfo.category;
            AppSelectLogic.AppInfo appInfo =
                    new AppSelectLogic.AppInfo(
                            pkg, label, category, browserPackages.contains(pkg), false);
            AppEntry entry = new AppEntry(appInfo);
            allApps.add(entry);
            allInfos.add(appInfo);
            entryByPkg.put(pkg, entry);
        }
        Collections.sort(
                allApps,
                new Comparator<AppEntry>() {
                    @Override
                    public int compare(AppEntry a, AppEntry b) {
                        int byLabel =
                                String.CASE_INSENSITIVE_ORDER.compare(a.info.label, b.info.label);
                        return byLabel != 0 ? byLabel : a.info.pkg.compareTo(b.info.pkg);
                    }
                });
        // ترتيب allInfos يطابق ترتيب العرض نفسه للبحث/التصنيف
        allInfos.clear();
        for (AppEntry entry : allApps) allInfos.add(entry.info);
    }

    /** حزم تجيب عن ACTION_MAIN بفئة معينة (متصفح/لونشر). */
    private Set<String> queryPackages(PackageManager pm, String category) {
        Set<String> packages = new HashSet<>();
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(category);
            for (ResolveInfo info : pm.queryIntentActivities(intent, 0)) {
                if (info.activityInfo != null && info.activityInfo.packageName != null) {
                    packages.add(info.activityInfo.packageName);
                }
            }
        } catch (Exception ignored) {
            // استعلام فاشل = لا إشارة، وتكفي الفئة/القوائم المعروفة
        }
        return packages;
    }

    /**
     * تنقية تحديد محفوظ قديم من حزم لا تُحظر أبداً (منها لونشر تغيّر بعد الحفظ) حتى لا يعدّ العدّاد
     * ما لا يظهر في الشبكة. صيغة الحفظ نفسها لا تتغير.
     */
    private void pruneSavedSelection() {
        Set<String> blocked = AppPrefs.blockedPackages(this);
        LinkedHashSet<String> pruned =
                BlockLogic.pruneNeverBlocked(blocked, getPackageName(), homePackages);
        if (pruned.size() != blocked.size()) {
            AppPrefs.setBlockedPackages(this, pruned);
        }
    }

    // ---------- شبكة التطبيقات ----------

    private void rebuildAppList() {
        if (appsContainer == null) return;
        // التركيز المحجوب فقط إن كان داخل الشبكة المُزالة؛
        // حقل البحث وأزرار التحديد خارجها فلا يُمسّ تركيزها.
        scrollKeeper.beginRebuild(appsContainer);
        appsContainer.removeAllViews();
        Set<String> blocked = AppPrefs.blockedPackages(this);
        currentFiltered = AppSelectLogic.filter(allInfos, searchQuery);

        if (currentFiltered.isEmpty()) {
            TextView empty = oneLine(text("لا تطبيقات مطابقة لبحثك.", 14, muted, false));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(14), 0, dp(14));
            appsContainer.addView(empty, lpMatch());
            updateCounterAndScope();
            scrollKeeper.endRebuild(false);
            return;
        }

        int availableDp = screenWidthDp() - 2 * AppSelectLogic.PAGE_SIDE_DP;
        float fontScale = effectiveFontScale();
        int columns = AppSelectLogic.gridColumns(availableDp, fontScale);
        int cellHeight =
                AppSelectLogic.cellHeightDp(
                        AppSelectLogic.cellWidthDp(availableDp, columns), fontScale);
        int halfGap = AppSelectLogic.GRID_GAP_DP / 2;

        for (int start = 0; start < currentFiltered.size(); start += columns) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            // اتجاه الصف يتبع الواجهة: أول خلية عند جهة البداية
            // يميناً في RTL ويساراً في LTR، والهوامش متماثلة.
            row.setLayoutDirection(layoutDir());
            for (int i = 0; i < columns; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(cellHeight), 1f);
                lp.setMargins(dp(halfGap), 0, dp(halfGap), 0);
                int index = start + i;
                if (index < currentFiltered.size()) {
                    AppSelectLogic.AppInfo info = currentFiltered.get(index);
                    AppEntry entry = entryByPkg.get(info.pkg);
                    row.addView(buildAppCell(entry, blocked.contains(info.pkg)), lp);
                } else {
                    // فراغ بوزن خلية حتى لا تتمدد خلايا الصف الأخير
                    row.addView(new View(this), lp);
                }
            }
            LinearLayout.LayoutParams rowLp = lpMatch();
            if (start > 0) rowLp.topMargin = dp(AppSelectLogic.GRID_GAP_DP);
            appsContainer.addView(row, rowLp);
        }
        updateCounterAndScope();
        scrollKeeper.endRebuild(false);
    }

    /** خلية مربعة: أيقونة فوق الاسم مباشرة ومؤشر تحديد عند زاويتها. */
    private View buildAppCell(final AppEntry entry, boolean selected) {
        final CellHolder holder = new CellHolder();
        holder.entry = entry;

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setLayoutDirection(layoutDir());
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(6), dp(6), dp(6), dp(6));
        cell.setClickable(true);
        cell.setFocusable(true);
        holder.cell = cell;

        FrameLayout iconWrap = new FrameLayout(this);
        iconWrap.setLayoutDirection(layoutDir());
        iconWrap.setPadding(dp(4), dp(4), dp(4), dp(2));
        ImageView icon = new ImageView(this);
        if (!entry.iconLoaded) {
            entry.icon = loadIcon(entry.info.pkg);
            entry.iconLoaded = true;
        }
        if (entry.icon != null) icon.setImageDrawable(entry.icon);
        icon.setContentDescription(entry.info.label);
        FrameLayout.LayoutParams iconLp =
                new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER);
        iconWrap.addView(icon, iconLp);

        TextView badge = text("", 12, teal, true);
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        // علامة ✓ بحجم ثابت حتى لا تفيض شارتها عند خط نظام كبير
        badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        FrameLayout.LayoutParams badgeLp =
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP | Gravity.END);
        iconWrap.addView(badge, badgeLp);
        holder.badge = badge;
        cell.addView(iconWrap, lpWrap());

        TextView name = text(entry.info.label, 12, ink, selected);
        // اسم التطبيق كما هو من النظام، لا يمر بترجمة الواجهة
        name.setText(entry.info.label);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setLineSpacing(0, 1.12f);
        name.setPadding(dp(2), dp(3), dp(2), 0);
        holder.label = name;
        cell.addView(name, lpMatch());

        updateCellAppearance(holder, selected);
        cell.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        toggleApp(holder);
                    }
                });
        return cell;
    }

    /** مؤشر تحديد واضح بالشكل لا اللون وحده: ✓ مملوءة وحدّ تمييز سميك. */
    private void updateCellAppearance(CellHolder holder, boolean selected) {
        holder.cell.setBackground(cardBackground(selected));
        holder.cell.setSelected(selected);
        holder.badge.setText(selected ? "✓" : "");
        holder.badge.setTextColor(selected ? textOn(teal) : teal);
        holder.badge.setBackground(
                selected
                        ? roundedBorder(teal, teal, DisplayLogic.RADIUS_PILL)
                        : roundedBorder(surface, border, DisplayLogic.RADIUS_PILL));
        holder.label.setTextColor(selected ? ink : muted);
        holder.label.setTypeface(appFont(selected));
        holder.cell.setContentDescription(
                holder.entry.info.label + " — " + t(selected ? "محدد" : "غير محدد"));
    }

    private void toggleApp(CellHolder holder) {
        if (guardEdit()) return;
        Set<String> blocked = AppPrefs.blockedPackages(this);
        String pkg = holder.entry.info.pkg;
        boolean nowSelected;
        if (blocked.contains(pkg)) {
            blocked.remove(pkg);
            nowSelected = false;
        } else {
            blocked.add(pkg);
            nowSelected = true;
        }
        AppPrefs.setBlockedPackages(this, blocked);
        // تحديث الخلية نفسها فقط: لا إعادة بناء تفقد موضع التمرير
        updateCellAppearance(holder, nowSelected);
        updateCounterAndScope();
    }

    private Drawable loadIcon(String pkg) {
        try {
            return getPackageManager().getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** عدّاد المحددة كلياً + وسم نطاق الأزرار الجماعية الحالي. */
    private void updateCounterAndScope() {
        Set<String> blocked = AppPrefs.blockedPackages(this);
        if (counterView != null) {
            counterView.setText(
                    tf("المحظورة حالياً: %d من %d تطبيقاً", blocked.size(), allInfos.size()));
        }
        if (scopeView != null) {
            LinkedHashSet<String> scope = AppSelectLogic.packagesOf(currentFiltered);
            int inScope = AppSelectLogic.countSelectedInScope(blocked, scope);
            String template =
                    searchQuery.isEmpty()
                            ? "أزرار التحديد التالية تعمل على كل التطبيقات (%d)، المحدد منها %d."
                            : "أزرار التحديد التالية تعمل على نتائج البحث الحالية فقط (%d)، المحدد"
                                  + " منها %d.";
            scopeView.setText(tf(template, scope.size(), inScope));
        }
    }

    // ---------- تحديد سريع وجماعي ----------

    /** إضافة نوع كامل إلى التحديد الحالي (لا استبداله). */
    private void quickSelectKind(int kind) {
        if (guardEdit()) return;
        Set<String> blocked = AppPrefs.blockedPackages(this);
        LinkedHashSet<String> matching = AppSelectLogic.selectKind(allInfos, kind);
        int added = 0;
        for (String pkg : matching) {
            if (blocked.add(pkg)) added++;
        }
        AppPrefs.setBlockedPackages(this, blocked);
        rebuildAppList();
        toast(
                added > 0
                        ? tf("أُضيف %d تطبيقاً إلى الحظر", added)
                        : "التطبيقات المطابقة مختارة أصلاً");
    }

    /**
     * تحديد الكل/إلغاء/عكس على النطاق الموسوم: نتائج البحث الحالية إن وجد بحث، وإلا كل التطبيقات.
     * ما خارج النطاق لا يتغير.
     */
    private void applyBulk(int op) {
        if (guardEdit()) return;
        LinkedHashSet<String> scope = AppSelectLogic.packagesOf(currentFiltered);
        if (scope.isEmpty()) return;
        LinkedHashSet<String> updated =
                AppSelectLogic.applyBulk(AppPrefs.blockedPackages(this), scope, op);
        AppPrefs.setBlockedPackages(this, updated);
        rebuildAppList();
    }
}
