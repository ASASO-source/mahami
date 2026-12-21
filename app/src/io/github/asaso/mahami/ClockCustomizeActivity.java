package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * صفحة «تخصيص الساعة يدوياً» المستقلة (6.10-beta، وإصلاح ظهور الخيارات 6.11-beta): كانت لوحة قابلة
 * للطي داخل شاشة التركيز، فصارت صفحة لوحدها بطلب المستخدم: معاينة ساعة حية مثبّتة أعلى الصفحة خارج
 * منطقة التمرير لا تتحرك مهما مرّرت الخيارات تحتها، وتُحدَّث فوراً عند أي تعديل دون إعادة إنشاء
 * الصفحة.
 *
 * <p>إصلاح 6.11: على جهاز المستخدم في 6.10 ظهرت المعاينة ورقائق المرحلة فقط وتحتَها فراغ بلا أي
 * خيار، وانقصّ عنوان «مرحلة المعاينة» عند الحافة. السبب البنيوي في الكود: سقف المعاينة كان نسبة من
 * ارتفاع الشاشة وحدها بلا ميزانية مجمّعة للترويسة وصفّ المرحلة وحواف النظام ولا حدّ أدنى مضمون
 * لمنطقة التمرير، والعنوان والرقائق صفٌّ واحد أعرض من الشاشة داخل تمرير أفقي. الآن ميزانية تخطيط
 * نقية (ClockCustomizeLayoutLogic) تحجز حداً أدنى للخيارات والمعاينة تنكمش أولاً، وحارس قياس فعلي
 * بعد التخطيط يصغّر المعاينة إن انسحقت الخيارات لأي سبب، والعنوان خارج التمرير الأفقي ثابتاً لا
 * يُقصّ، والخيارات تبدأ مباشرة تحت المعاينة المثبّتة بلا طبقات وسيطة.
 *
 * <p>الخيارات نفسها (اختيار الشكل من 13، هندسة ملفه، ألوان RGB لكل طبقة، إعادة الضبط، القوالب
 * وتصديرها/استيرادها JSON) تأتي من ClockCustomizeUi.create(...).optionsView() كما هي بلا فقد أي
 * خيار، داخل ScrollView تحت المعاينة، وأقسامها مسجّلة في ClockCustomizeUi.SECTION_IDS وبناؤها مدفوع
 * بالسجل نفسه فلا يختفي قسم صامتاً. المعاينة المثبّتة في هذه الصفحة هي الوحيدة (معاينة اللوحة
 * الداخلية لا تُركَّب هنا)، ومرحلة معاينتها (تركيز/استراحة) رقائق مثبّتة معها.
 *
 * <p>كل تعديل يُحفظ فوراً عبر ClockDisplayLogic/ClockStore داخل اللوحة نفسها، فلا زر حفظ، والعودة
 * لشاشة التركيز تعكس التعديلات لأنها تعيد بناء ساعتها في onResume. تصدير/استيراد القوالب عبر SAF من
 * هذه الصفحة (Host) كما كان من التركيز.
 *
 * <p>0.6.19 — عارض ثابت تماماً بطلب المستخدم (لقطته: عدّاد خطي أفقي ورقائق مرحلة مقصوصة يساراً):
 * إطار المعاينة ثابت الموضع والحجم أعلى الصفحة، يُحسب مرة واحدة من أبعاد النافذة ومقياس الخط فقط
 * (ClockCustomizeLayoutLogic.fixedPreviewFrameDp) ولا يتغير عند تبديل الشكل أو المرحلة أو الألوان
 * أو الهندسة أو ظهور لوحة المفاتيح؛ الشكل يتكيف رسمه داخل الإطار نفسه وكل الأشكال الـ13 كاملة بلا
 * قصّ. أُلغي تصغير المعاينة مع لوحة المفاتيح وحارس القياس الذي كان يصغّرها بعد التخطيط. رقائق
 * المرحلة ثلاث متساوية العرض ظاهرة كاملة تحت عنوانها (لا تمرير أفقي ولا قصّ) واسم الشكل بأسطر
 * محجوزة ثابتة، فلا يزحزح شيءٌ المعاينةَ أو الخيارات. عند التدوير وحده يتكيف الإطار تناسبياً مع
 * الاتجاه الجديد؛ داخل الاتجاه الواحد لا قفز ولا اهتزاز.
 */
public class ClockCustomizeActivity extends BaseActivity implements ClockCustomizeUi.Host {

    private static final int REQUEST_CLOCK_EXPORT = 46;
    private static final int REQUEST_CLOCK_IMPORT = 47;

    private TimerClockView preview;
    private TextView styleSummary;
    private ScrollView scrollView;
    private View panelView;
    private LinearLayout aiSectionContainer;
    private ClockCustomizeUi.Controller panelController;
    private int previewPhase = ClockColorLogic.PHASE_FOCUS;
    private final Button[] phaseChips = new Button[3];
    // إطار المعاينة الثابت 0.6.19: يُحسب مرة من أبعاد
    // النافذة عند البناء، ولا يُعاد حسابه إلا عند تغيّر
    // أبعاد النافذة فعلاً (تدوير/حجم نافذة) — أبداً عند
    // تبديل شكل/مرحلة/لون/هندسة أو لوحة مفاتيح.
    private int frameWindowWidthDp = -1;
    private int frameWindowHeightDp = -1;
    private int panelRelayoutAttempts;
    private boolean initialScrollDone;

    // تصدير/استيراد قوالب الساعة عبر SAF (نفس سلوك شاشة التركيز)
    private String pendingClockExportJson;
    private List<ClockTemplateLogic.Template> pendingClockImport;

    private final Runnable onPanelChanged =
            new Runnable() {
                @Override
                public void run() {
                    // قالب الذكاء المطبّق قابل للتعديل من الخصائص
                    // أسفله (0.6.49): تعديلك يُحفظ داخل القالب
                    // نفسه ويبقى مطبّقاً، لا يُلغى.
                    syncManualEditsIntoGenerated();
                    refreshPreview();
                }
            };

    /** مزامنة قالب الذكاء المطبّق إلى اليدوي لتعكسه الخصائص. */
    private void syncGeneratedIntoManual() {
        ClockTemplateLogic.Template generated = ClockStore.appliedGeneratedTemplate(this);
        if (generated == null) return;
        // مزامنة مرة واحدة لكل قالب حتى لا تُكتب فوق
        // تعديلاتك اليدوية اللاحقة عند كل فتح.
        android.content.SharedPreferences prefs = AppPrefs.get(this);
        if (generated.name != null
                && generated.name.equals(prefs.getString("ai_clock_synced", null))) {
            return;
        }
        prefs.edit().putString("ai_clock_synced", generated.name).apply();
        int style = ClockIntegrationLogic.styleIndex(generated.styleId);
        if (style < 0) return;
        ClockDisplayLogic.Settings settings = ClockDisplayLogic.load(this);
        settings.style = style;
        settings.profile = ClockIntegrationLogic.profileFromGeometry(generated.geometry, style);
        ClockDisplayLogic.save(this, settings);
        ClockStore.saveColors(this, style, generated.colors.copy());
    }

    /** حفظ تعديل الخصائص داخل قالب الذكاء المطبّق. */
    private void syncManualEditsIntoGenerated() {
        ClockTemplateLogic.Template generated = ClockStore.appliedGeneratedTemplate(this);
        if (generated == null) return;
        ClockDisplayLogic.Settings settings = ClockDisplayLogic.load(this);
        java.util.LinkedHashMap<String, Object> geometry =
                ClockIntegrationLogic.geometryToMap(settings.activeProfile(), settings.style);
        // تغيير النمط من الخصائص يغيّر الشكل فعلياً:
        // يزيل تصميم/مشهد الذكاء ويطبّق نمطك المختار.
        int generatedStyle = ClockIntegrationLogic.styleIndex(generated.styleId);
        if (settings.style == generatedStyle) {
            for (String key : new String[] {"design_code", "anim_code", "scene_code"}) {
                Object value = generated.geometry.get(key);
                if (value != null) geometry.put(key, value);
            }
        }
        ClockTemplateLogic.Template updated =
                new ClockTemplateLogic.Template(
                        generated.name,
                        ClockIntegrationLogic.canonicalId(settings.style),
                        geometry,
                        ClockStore.loadColors(this, settings.style));
        java.util.List<ClockTemplateLogic.Template> list = ClockStore.loadGeneratedTemplates(this);
        ClockStore.saveGeneratedTemplates(this, ClockTemplateLogic.add(list, updated, true));
    }

    /** تحديث قسم الذكاء في مكانه دون اهتزاز أو رجوع لأعلى. */
    private void rebuildWithAiSection() {
        syncGeneratedIntoManual();
        if (aiSectionContainer != null) {
            aiSectionContainer.removeAllViews();
            aiSectionContainer.addView(
                    AiClockUi.buildSection(
                            this,
                            new Runnable() {
                                @Override
                                public void run() {
                                    rebuildWithAiSection();
                                }
                            }),
                    lpMatch());
            refreshPreview();
            return;
        }
        setContentView(buildUi());
        refreshPreview();
    }

    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // مرحلة المعاينة المختارة تنجو من إعادة الإنشاء (لغة/مظهر).
        if (savedInstanceState != null) {
            previewPhase = savedInstanceState.getInt("previewPhase", previewPhase);
        }
        setContentView(buildUi());
        refreshPreview();
    }

    @Override
    protected void onSaveInstanceState(android.os.Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("previewPhase", previewPhase);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // عودة من منتقي ملفات/قفل: المعاينة تتبع المحفوظ الحالي
        // دون إعادة بناء اللوحة فلا يضيع موضع التمرير ولا حالة
        // الحقول والمنزلقات.
        refreshPreview();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // تدوير/تغيّر حجم نافذة بلا إعادة إنشاء: التكيّف
        // المتناسب الوحيد المسموح للإطار الثابت، وبأبعاد
        // الاتجاه الجديد فقط. تغيّرات الإعدادات الأخرى
        // (خط/لغة بلا تغيّر أبعاد) لا تمسّ الإطار.
        panelRelayoutAttempts = 0;
        applyFixedFrameIfWindowChanged();
    }

    @Override
    protected void onImeVisibilityChanged(boolean visible) {
        // 0.6.19: لوحة المفاتيح لا تحرّك المعاينة ولا تصغّرها
        // أبداً؛ حشوة الحواف السفلية تضغط منطقة الخيارات
        // القابلة للتمرير وحدها، والحقل المركّز يُمرَّر إليه
        // داخلها. الإطار ثابت موضعاً وحجماً كما طلب المستخدم.
    }

    // ---------- الواجهة ----------

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);

        // الترويسة المثبّتة: رجوع واضح + عنوان + اسم الشكل الحالي
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setLayoutDirection(layoutDir());
        header.setPadding(dp(16), dp(10), dp(16), 0);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(layoutDir());
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        Button back = backButton();
        headerRow.addView(back, lpWrap());
        TextView title = text("تخصيص الساعة يدوياً", 21, ink, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(8));
        headerRow.addView(title, titleLp);
        headerRow.addView(betaBadge(), lpWrap());
        header.addView(headerRow, lpMatch());

        styleSummary = text("", 12.5f, muted, false);
        // أسطر محجوزة ثابتة العدد (0.6.19): اسم شكل قصير أو
        // طويل ملتفّ لسطرين لا يغيّر ارتفاع الترويسة فلا
        // يزحزح المعاينة الثابتة تحته عند تبديل الشكل.
        styleSummary.setMinLines(ClockCustomizeLayoutLogic.STYLE_NAME_LINES);
        styleSummary.setMaxLines(ClockCustomizeLayoutLogic.STYLE_NAME_LINES);
        styleSummary.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(styleSummary, lpMatchTop(2));
        root.addView(header, lpMatch());

        // المعاينة الحية الثابتة (0.6.19): خارج ScrollView
        // تماماً فلا تتحرك مع تمرير الخيارات، وداخل إطار
        // ثابت الحجم محسوب من النافذة وحدها لا من هندسة
        // الشكل؛ كل شكل يُرسم ويتكيف داخل الإطار نفسه كاملاً
        // بلا قصّ، وتبديل الشكل/المرحلة/الألوان/الهندسة
        // يعيد الرسم فقط ولا يعيد القياس أبداً.
        FrameLayout previewWrap = new FrameLayout(this);
        previewWrap.setLayoutDirection(layoutDir());
        previewWrap.setPadding(dp(16), dp(6), dp(16), 0);
        preview = new TimerClockView(this);
        preview.setContentDescription(t("معاينة شكل ساعة التركيز"));
        int[] size = fixedFrameDp();
        FrameLayout.LayoutParams previewLp = new FrameLayout.LayoutParams(dp(size[0]), dp(size[1]));
        previewLp.gravity = Gravity.CENTER;
        previewWrap.addView(preview, previewLp);
        root.addView(previewWrap, lpMatch());

        root.addView(buildPhaseRow(), lpMatchTop(2));
        // فاصل بارتفاع صريح: lpMatchTop وحده كان يستبدل ارتفاع
        // divider() المحدد بـ WRAP_CONTENT فينهار لصفر.
        LinearLayout.LayoutParams dividerLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dividerLp.topMargin = dp(8);
        root.addView(divider(), dividerLp);

        // الخيارات وحدها تمرّ تحت المعاينة المثبّتة، وتبدأ
        // مباشرة تحت الفاصل. منطقة التمرير هي العنصر المرجّح
        // الوحيد فتمتص كل ما يتبقى من النافذة، وميزانية
        // الإطار الثابت (ClockCustomizeLayoutLogic) محجوزة
        // كاملة قبل أول تخطيط فلا تنسحق لصفر كما حدث في
        // 6.10، وبلا أي تصغير لاحق للمعاينة (0.6.19).
        scrollView = new ScrollView(this);
        scrollView.setLayoutDirection(layoutDir());
        scrollView.setClipToPadding(false);
        scrollView.setFillViewport(true);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setGravity(Gravity.TOP);
        column.setPadding(dp(16), dp(12), dp(16), dp(40));
        syncGeneratedIntoManual();
        aiSectionContainer = new LinearLayout(this);
        aiSectionContainer.setOrientation(LinearLayout.VERTICAL);
        aiSectionContainer.setLayoutDirection(layoutDir());
        aiSectionContainer.addView(
                AiClockUi.buildSection(
                        this,
                        new Runnable() {
                            @Override
                            public void run() {
                                rebuildWithAiSection();
                            }
                        }),
                lpMatch());
        column.addView(aiSectionContainer, lpMatch());
        panelView = buildOptionsPanel();
        // مظهر البطاقة على جذر اللوحة نفسه بدل طبقة بطاقة
        // وسيطة: حلقة قياس أقل بين منطقة التمرير والخيارات.
        panelView.setBackground(cardBackground(false));
        panelView.setPadding(dp(12), dp(12), dp(12), dp(14));
        applyCardElevation(panelView);
        column.addView(panelView, lpMatchTop(12));
        scrollView.addView(
                column,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(
                scrollView,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        applyInsets(root);
        installOptionsGuard(root);
        return root;
    }

    /**
     * حارس ظهور الخيارات (6.11، منقّح 0.6.19): إن قيسَت لوحة الخيارات بارتفاع صفر أُعيد طلب تخطيطها
     * مرات محدودة. لا يمسّ المعاينة أبداً: إطارها ثابت وحجمه محجوز بالميزانية قبل أول تخطيط، فلا
     * تصغير بعد التخطيط ولا قفز ولا اهتزاز، وموضع تمرير الخيارات لا يُمسّ بعد أول فتح.
     */
    private void installOptionsGuard(final LinearLayout root) {
        root.addOnLayoutChangeListener(
                new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(
                            View v,
                            int left,
                            int top,
                            int right,
                            int bottom,
                            int oldLeft,
                            int oldTop,
                            int oldRight,
                            int oldBottom) {
                        ensureOptionsVisible();
                    }
                });
        scrollView.post(
                new Runnable() {
                    @Override
                    public void run() {
                        // أول فتح: الخيارات من أعلاها دائماً، لا موضع
                        // تمرير موروث/مركّز عليه يخفي بدايتها.
                        if (!initialScrollDone && scrollView != null) {
                            initialScrollDone = true;
                            scrollView.scrollTo(0, 0);
                        }
                        ensureOptionsVisible();
                    }
                });
    }

    private void ensureOptionsVisible() {
        if (scrollView == null || panelView == null) {
            return;
        }
        if (scrollView.getHeight() <= 0) return; // لم يُقَس بعد
        if (panelView.getHeight() <= 0 && panelRelayoutAttempts < 3) {
            panelRelayoutAttempts++;
            panelView.requestLayout();
            scrollView.requestLayout();
        }
        // عمداً بلا أي تعديل لحجم المعاينة هنا (0.6.19).
    }

    /**
     * رقائق مرحلة المعاينة ثابتة مع الساعة لا داخل التمرير (0.6.19): العنوان سطر كامل فوق الرقائق،
     * والرقائق الثلاث متساوية العرض بأوزان متساوية تملأ عرض الصف كله فتظهر كاملة دائماً بلا تمرير
     * أفقي ولا قصّ عند الحافة (لقطة المستخدم: «استراحة طويلة» مقصوصة يساراً في التمرير الأفقي
     * القديم)، في اللغات الست وRTL/LTR وخط كبير: نص الرقاقة يلتفّ لسطرين داخل ارتفاع محجوز ثابت
     * ويُصغَّر تلقائياً بحدّ بدل القصّ، وتبديل المرحلة المختارة (عريض/عادي/ألوان) لا يغيّر أي بُعد.
     */
    private View buildPhaseRow() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setLayoutDirection(layoutDir());
        block.setPadding(dp(16), 0, dp(16), 0);
        TextView label = text("مرحلة المعاينة", 13, muted, true);
        label.setMinLines(1);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        applyLabelAutoSize(label, 13 * UiPrefs.fontScale(this));
        LinearLayout.LayoutParams labelLp = lpMatch();
        labelLp.height =
                dp(
                        Math.max(
                                22,
                                ClockCustomizeLayoutLogic.phaseBlockHeightDp(effectiveFontScale())
                                        - ClockCustomizeLayoutLogic.phaseChipHeightDp(
                                                effectiveFontScale())
                                        - 6));
        block.addView(label, labelLp);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setLayoutDirection(layoutDir());
        chips.setGravity(Gravity.CENTER_VERTICAL);
        String[] phases = {"تركيز", "استراحة قصيرة", "استراحة طويلة"};
        int chipHeightDp = ClockCustomizeLayoutLogic.phaseChipHeightDp(effectiveFontScale());
        for (int i = 0; i < phases.length; i++) {
            final int phase = i;
            Button chip = secondaryButton(phases[i], ink);
            chip.setContentDescription(t(phases[i]));
            chip.setGravity(Gravity.CENTER);
            chip.setMinLines(2);
            chip.setMaxLines(2);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            applyLabelAutoSize(chip, 15 * UiPrefs.fontScale(this));
            chip.setPadding(dp(6), dp(4), dp(6), dp(4));
            chip.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            previewPhase = phase;
                            stylePhaseChips();
                            refreshPreview();
                        }
                    });
            // وزن متساوٍ وارتفاع محجوز ثابت: الرقائق الثلاث
            // بنفس العرض والارتفاع دائماً مهما طالت الترجمة.
            LinearLayout.LayoutParams chipLp =
                    new LinearLayout.LayoutParams(0, dp(chipHeightDp), 1f);
            if (i > 0) {
                chipLp.setMarginStart(dp(ClockCustomizeLayoutLogic.PHASE_CHIP_GAP_DP));
            }
            chips.addView(chip, chipLp);
            phaseChips[i] = chip;
        }
        stylePhaseChips();
        LinearLayout.LayoutParams chipsLp = lpMatchTop(6);
        chipsLp.height = dp(chipHeightDp);
        block.addView(chips, chipsLp);
        return block;
    }

    private void stylePhaseChips() {
        for (int i = 0; i < phaseChips.length; i++) {
            Button chip = phaseChips[i];
            if (chip == null) continue;
            boolean selected = i == previewPhase;
            chip.setTypeface(appFont(selected));
            chip.setTextColor(selected ? teal : ink);
            chip.setBackground(
                    selected
                            ? roundedBorder(surfaceAlt, teal, DisplayLogic.RADIUS_CONTROL, 2)
                            : roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        }
    }

    // ---------- المعاينة المثبّتة ----------

    /**
     * إطار المعاينة الثابت dp (0.6.19): من أبعاد النافذة ومقياس الخط فقط عبر
     * ClockCustomizeLayoutLogic.fixedPreviewFrameDp — لا شكل ولا مرحلة ولا ألوان ولا هندسة ولا لوحة
     * مفاتيح. يُخزَّن مع أبعاد النافذة التي حُسب لها فلا يتغير داخل الاتجاه الواحد مهما تبدّل في
     * الصفحة.
     */
    private int[] fixedFrameDp() {
        frameWindowWidthDp = screenWidthDp();
        frameWindowHeightDp = screenHeightDp();
        return ClockCustomizeLayoutLogic.fixedPreviewFrameDp(
                frameWindowWidthDp, frameWindowHeightDp, effectiveFontScale());
    }

    /**
     * إعادة تطبيق الإطار عند تغيّر أبعاد النافذة فعلاً فقط (تدوير/تغيير حجم نافذة): تكيّف متناسب
     * موثّق مع الاتجاه الجديد. إن لم تتغير الأبعاد لا يُلمس شيء، فلا قفز داخل الاتجاه الواحد.
     */
    private void applyFixedFrameIfWindowChanged() {
        if (preview == null) return;
        if (screenWidthDp() == frameWindowWidthDp && screenHeightDp() == frameWindowHeightDp) {
            return;
        }
        int[] size = fixedFrameDp();
        ViewGroup.LayoutParams lp = preview.getLayoutParams();
        if (lp == null) return;
        if (lp.width == dp(size[0]) && lp.height == dp(size[1])) {
            return;
        }
        lp.width = dp(size[0]);
        lp.height = dp(size[1]);
        preview.setLayoutParams(lp);
        preview.requestLayout();
    }

    /**
     * تحديث المعاينة الثابتة واسم الشكل من المحفوظ الحالي فقط، بلا لمس اللوحة ولا موضع تمريرها ولا
     * حجم الإطار. عيّنة الوقت نفسها التي كانت اللوحة تعرضها (18:24 من 25:00، جولة 1 من 4).
     */
    private void refreshPreview() {
        if (preview == null) return;
        preview.reloadClockPrefs();
        // 0.6.19: إعادة رسم فقط داخل الإطار الثابت — لا
        // إعادة قياس عند أي تبديل شكل/مرحلة/لون/هندسة.
        preview.setColorPhase(previewPhase);
        String label =
                previewPhase == ClockColorLogic.PHASE_SHORT_BREAK
                        ? "استراحة قصيرة"
                        : previewPhase == ClockColorLogic.PHASE_LONG_BREAK
                                ? "استراحة طويلة"
                                : "تركيز";
        preview.setTimerState(
                t(label),
                18L * 60L * 1000L + 24L * 1000L,
                25L * 60L * 1000L,
                6L * 60L * 1000L + 36L * 1000L,
                false,
                1,
                4);
        if (styleSummary != null) {
            ClockDisplayLogic.Settings settings = ClockDisplayLogic.load(this);
            styleSummary.setText(t(ClockDisplayLogic.styleNameAr(settings.style)));
        }
    }

    // ---------- لوحة الخيارات ----------

    private View buildOptionsPanel() {
        panelController = ClockCustomizeUi.create(this, onPanelChanged, this);
        return panelController.optionsView();
    }

    /**
     * بعد استيراد قوالب: مزامنة اللوحة في مكانها عبر reloadFromStore دون إعادة بناء، فتبقى مواضع
     * تمرير الرقائق الأفقية والصفحة والمعاينة المثبّتة ثابتة.
     */
    private void rebuildOptionsPanel() {
        if (panelController != null) {
            panelController.reloadFromStore();
        }
        refreshPreview();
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CLOCK_EXPORT && requestCode != REQUEST_CLOCK_IMPORT) {
            return;
        }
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
            imported = ClockTemplateLogic.importJson(text);
        } catch (ClockTemplateLogic.TemplateException e) {
            showClockImportError(e.getMessage());
            return;
        }
        try {
            List<ClockTemplateLogic.Template> merged =
                    ClockTemplateLogic.merge(ClockStore.loadTemplates(this), imported, false);
            finishClockImport(merged, imported.size());
        } catch (ClockTemplateLogic.TemplateException e) {
            // غالباً اسم مكرر أو سقف قوالب: اعرض الخطأ واعرض
            // الاستبدال الواعي بدل الرفض الصامت
            pendingClockImport = imported;
            showSafeDialog(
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
                                    }));
        }
    }

    private void retryClockImportReplacing() {
        List<ClockTemplateLogic.Template> imported = pendingClockImport;
        pendingClockImport = null;
        if (imported == null) return;
        try {
            List<ClockTemplateLogic.Template> merged =
                    ClockTemplateLogic.merge(ClockStore.loadTemplates(this), imported, true);
            finishClockImport(merged, imported.size());
        } catch (ClockTemplateLogic.TemplateException e) {
            showClockImportError(e.getMessage());
        }
    }

    private void finishClockImport(List<ClockTemplateLogic.Template> merged, int count) {
        ClockStore.saveTemplates(this, merged);
        toast(t("استُوردت قوالب الساعة") + " (" + count + ")");
        // القائمة داخل اللوحة فقط تُبنى من جديد؛ الصفحة ثابتة
        rebuildOptionsPanel();
    }

    private void showClockImportError(String message) {
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("استيراد قوالب الساعة"))
                        .setMessage(message)
                        .setPositiveButton(t("حسناً"), null));
    }
}
