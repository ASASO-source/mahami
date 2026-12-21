package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * صفحة قسم إعدادات مستقلة (0.6.26، حُدّثت في 0.6.31): نشاط فرعي واحد بمعامل قسم من
 * SettingsInventoryLogic للأقسام الستة ذات الصفحات الفرعية بنفس منطقها وحفظها. «الذكاء الاصطناعي»
 * بلا صفحة وسيطة هنا: رابطه يفتح إعدادات المزوّد مباشرة في المساعد، و«الحظر والوضع الصارم» بلا
 * صف/صفحة هنا: رابطه العميق القديم يفتح المؤقت/التركيز حيث تحكمه الكامل. صفوف التكاملات تفتح صفحات
 * مستقلة في SyncActivity بعقد integration_page. أقسام المظهر/التنقل/الأصوات/الودجت لها معاينة حية
 * ثابتة الموضع والحجم أعلى الصفحة خارج التمرير، والخيارات تُمرَّر تحتها؛ تحديث المحتوى في مكانه
 * بمرساة تمرير محفوظة فلا قفز. RTL/ليلي عبر BaseActivity كالمعتاد. داخل المظهر: قائمة سبع صفحات
 * داخلية بحسب النوع (SettingsInventoryLogic.GROUP_*) كلٌّ بملخص قيمتها الحالية ومعاينة مثبتة حيث
 * تحتاج (الانتقالات بمعاينتها المتحركة داخل بطاقتها)، وكل عنصر قائم في صفحته بنفس تحكمه وحفظه،
 * وصفحة التناسق والاستعادة بزرّي التناسق التلقائي وإعادة الشكل الأصلي وتراجعهما.
 */
public class SettingsSectionActivity extends BaseActivity {

    /** معامل القسم: معرّف من SettingsInventoryLogic. */
    public static final String EXTRA_SECTION = "settings_section";

    /** معامل صفحة المظهر الداخلية: معرّف GROUP_* من الجرد. */
    public static final String EXTRA_APPEARANCE_GROUP = "settings_appearance_group";

    /** قسم هذه الصفحة (افتراضياً المظهر عند غياب/فساد المعامل). */
    private String section = SettingsInventoryLogic.APPEARANCE;

    /**
     * صفحة المظهر الداخلية لهذه الصفحة (GROUP_*)، أو null لقائمة مجموعات المظهر نفسها ولأقسام غير
     * المظهر. كل مجموعة نشاط مستقل بمعاملها: الرجوع يعود للقائمة بملخصات محدثة وموضع تمريرها
     * المحفوظ.
     */
    private String appearanceGroup;

    /**
     * نية فتح وجهة قسم بعينه (روابط عميقة/اختصارات/مساعدة): الذكاء إلى إعدادات المزوّد مباشرة في
     * المساعد، والحظر القديم إلى المؤقت/التركيز، وبقية الأقسام لصفحاتها الفرعية، والمجهول للمظهر
     * الآمن. لا صفحة ميتة أبداً.
     */
    public static Intent sectionIntent(android.content.Context context, String sectionId) {
        if (SettingsInventoryLogic.AI.equals(sectionId)) {
            return AssistantActivity.aiSettingsIntent(context);
        }
        if (SettingsInventoryLogic.BLOCKING.equals(sectionId)) {
            return new Intent(context, FocusActivity.class);
        }
        Intent intent = new Intent(context, SettingsSectionActivity.class);
        intent.putExtra(
                EXTRA_SECTION,
                SettingsInventoryLogic.hasSectionPage(sectionId)
                        ? sectionId
                        : SettingsInventoryLogic.APPEARANCE);
        return intent;
    }

    /**
     * نية فتح صفحة مظهر داخلية بعينها (روابط عميقة/مساعدة): مجموعة صالحة لصفحتها المستقلة، ومجهولة
     * لقائمة مجموعات المظهر الآمنة. لا صفحة ميتة أبداً.
     */
    public static Intent appearanceGroupIntent(android.content.Context context, String groupId) {
        Intent intent = sectionIntent(context, SettingsInventoryLogic.APPEARANCE);
        if (SettingsInventoryLogic.isAppearanceGroup(groupId)) {
            intent.putExtra(EXTRA_APPEARANCE_GROUP, groupId);
        }
        return intent;
    }

    /**
     * نية فتح صفحة تكامل مستقلة في SyncActivity بعقد integration_page
     * (drive/google/microsoft/bridge/ languages)؛ قيمة فاسدة ترجع لصفحة Drive الآمنة.
     */
    public static Intent integrationIntent(android.content.Context context, String page) {
        Intent intent = new Intent(context, SyncActivity.class);
        intent.putExtra(
                SettingsInventoryLogic.INTEGRATION_PAGE_EXTRA,
                SettingsInventoryLogic.isIntegrationPage(page)
                        ? page
                        : SettingsInventoryLogic.PAGE_DRIVE);
        return intent;
    }

    private static final int REQUEST_BACKUP_EXPORT = 201;
    private static final int REQUEST_BACKUP_IMPORT = 202;
    private static final int REQUEST_CUSTOM_BG = 203;
    private static final int REQUEST_TICK_SOUND = 204;
    private static final int REQUEST_NOTIFICATION_SOUND = 205;

    private static final String[] SORT_LABELS = {
        "ذكي (الافتراضي)", "بالأولوية", "بالتاريخ", "الأحدث", "يدوي"
    };

    /**
     * ثبات التمرير (6.12-beta): الهيكل (جذر/ScrollView/عمود) يُبنى مرة واحدة ولا يُستبدل أبداً؛ كل
     * تحديث يعيد ملء العمود في مكانه مع استعادة المرساة والصفوف الأفقية، فلا يعود العرض للأعلى عند
     * أي لمس. كان السبب الجذري setContentView(buildUi()) عند كل زر/مفتاح/منزلق: ScrollView جديد عند
     * الصفر + تركيز يقفز لأول عنصر.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    private LinearLayout shellRoot;

    /** حاوية المعاينة المثبتة: تُستبدل محتوياتها في مكانها. */
    private FrameLayout previewFrame;

    private SettingsPreviewUi.Preview pinnedPreviewHandle;
    private ScrollView shellScroll;
    private LinearLayout shellColumn;
    private boolean resumedOnce = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String requested = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_SECTION);
        // وصول مباشر بمعرّف ذكاء/حظر (نية قديمة محفوظة):
        // تحويل لوجهته الحية بدل صفحة وسيطة/ميتة.
        if (SettingsInventoryLogic.AI.equals(requested)
                || SettingsInventoryLogic.BLOCKING.equals(requested)) {
            startActivity(sectionIntent(this, requested));
            finish();
            return;
        }
        if (SettingsInventoryLogic.hasSectionPage(requested)) {
            section = requested;
        }
        if (SettingsInventoryLogic.APPEARANCE.equals(section)) {
            String group =
                    getIntent() == null ? null : getIntent().getStringExtra(EXTRA_APPEARANCE_GROUP);
            if (SettingsInventoryLogic.isAppearanceGroup(group)) {
                appearanceGroup = group;
            }
        }
        scrollKeeper.restoreState(savedInstanceState, scrollStateKey());
        setContentView(buildUi());
        // عودة من إعادة إنشاء (ثيم/لغة/خلفية): نفس الموضع تماماً
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        scrollKeeper.saveState(outState, scrollStateKey());
    }

    /** مفتاح تمرير مستقل لكل قسم وصفحة مظهر داخلية. */
    private String scrollStateKey() {
        return "settingsScroll:" + section + (appearanceGroup == null ? "" : ":" + appearanceGroup);
    }

    /** آخر حالة تذكير دقيق رأيناها، لكشف منح/سحب الإذن أثناء غيابنا. */
    private int lastExactReminderState = -1;

    @Override
    protected void onResume() {
        super.onResume();
        // إذن التذكير الدقيق قد يُمنح/يُسحب في إعدادات النظام أثناء
        // غيابنا (والسحب يحذف المنبّهات الدقيقة المسلّحة): إن تغيّرت
        // الحالة أعدنا الجدولة بالمسار الصحيح فوراً، وفي أول ظهور
        // نزامن المسار مرة إن كان الخيار مفعّلاً (منحٌ حدث والتطبيق
        // مغلق مثلاً). لا طلب إذن هنا أبداً — مجرد إعادة جدولة.
        int exactState = ReminderScheduler.exactState(this);
        if (lastExactReminderState == -1) {
            if (ReminderScheduler.isExactEnabled(this)) {
                ReminderScheduler.rescheduleAll(this);
            }
        } else if (exactState != lastExactReminderState) {
            ReminderScheduler.rescheduleAll(this);
            if (exactState == ReminderLogic.STATE_EXACT_ACTIVE
                    && lastExactReminderState == ReminderLogic.STATE_ENABLED_NO_PERMISSION) {
                toast("مُنح إذن التذكير الدقيق — ترنّ التذكيرات الآن في ساعتها المضبوطة");
            } else if (exactState == ReminderLogic.STATE_ENABLED_NO_PERMISSION
                    && lastExactReminderState == ReminderLogic.STATE_EXACT_ACTIVE) {
                toast(
                        "سُحب إذن التذكير الدقيق — عادت التذكيرات غير دقيقة وقد تتأخر مع توفير"
                            + " الطاقة");
            }
        }
        lastExactReminderState = exactState;
        // حالة الربط/القفل قد تتغيّر في شاشات أخرى — تحديث في
        // المكان بموضع تمرير محفوظ. أول ظهور بعد onCreate لا
        // يحتاج تحديثاً (المحتوى طازج) فلا وميض ولا حركة.
        if (!resumedOnce) {
            resumedOnce = true;
        } else {
            rebuild();
        }
    }

    /**
     * تحديث المحتوى في مكانه: الهيكل والـ ScrollView نفسهما يبقيان، يُعاد ملء العمود فقط وتُستعاد
     * المرساة والصفوف الأفقية قبل الرسم، والحواف تُعاد لتعكس الهوامش الإضافية الجديدة. لا شريط تنقل
     * هنا (0.6.17): معاينة القائمة السفلية داخل بطاقة المظهر تعكس حجمها/تسمياتها.
     */
    private void rebuild() {
        if (shellColumn == null) {
            setContentView(buildUi());
            return;
        }
        // المعاينة المثبتة تُحدَّث في إطارها الثابت نفسه:
        // نفس الموضع والحجم، محتوى يعكس القيم الجديدة فقط.
        if (pinnedPreviewHandle != null) {
            // تحديث في المكان: نفس الإطار والموضع والحجم
            pinnedPreviewHandle.refresh();
        }
        scrollKeeper.beginRebuild(shellColumn);
        shellRoot.setLayoutDirection(layoutDir());
        shellScroll.setLayoutDirection(layoutDir());
        shellColumn.setLayoutDirection(layoutDir());
        shellColumn.removeAllViews();
        fillColumn(shellColumn);
        refreshInsets();
        scrollKeeper.endRebuild(false);
    }

    /**
     * هيكل صفحة القسم: ترويسة ثابتة (رجوع + عنوان القسم)، ثم معاينة حية ثابتة الموضع والحجم لأقسام
     * المعاينة (مظهر/تنقل/أصوات/ودجت) خارج التمرير، ثم خيارات تُمرَّر تحتها. الإطار بارتفاع ثابت من
     * الجرد فلا يدفع الخيارات ولا يهتز عند أي تحديث في المكان. نقطة ربط مكوّنات المعاينة:
     * pinnedPreview() وحدها تُستبدل إن وصل مكوّن معاينة أغنى من مسار آخر، بنفس الإطار.
     */
    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);

        // الترويسة والمعاينة خارج عمود التمرير: ثابتتان
        // الموضع والحجم مهما مرّر المستخدم الخيارات تحتهما.
        LinearLayout fixedTop = new LinearLayout(this);
        fixedTop.setOrientation(LinearLayout.VERTICAL);
        fixedTop.setLayoutDirection(layoutDir());
        fixedTop.setPadding(dp(16), dp(12), dp(16), dp(4));
        fixedTop.addView(headerRow(), lpMatch());
        if (SettingsInventoryLogic.hasPinnedPreview(section)
                && (!SettingsInventoryLogic.APPEARANCE.equals(section)
                        || SettingsInventoryLogic.appearanceGroupHasPinnedPreview(
                                appearanceGroup))) {
            previewFrame = new FrameLayout(this);
            previewFrame.setLayoutDirection(layoutDir());
            View preview = pinnedPreview();
            if (preview != null) {
                previewFrame.addView(
                        preview,
                        new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
            }
            LinearLayout.LayoutParams previewLp = lpMatchTop(10);
            previewLp.height =
                    pinnedPreviewHandle != null
                            ? dp(pinnedPreviewHandle.frameDp()[1])
                            : dp(SettingsInventoryLogic.PREVIEW_FRAME_HEIGHT_DP);
            fixedTop.addView(previewFrame, previewLp);
        }
        root.addView(fixedTop, lpMatch());

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setGravity(Gravity.TOP);
        column.setPadding(dp(16), dp(8), dp(16), dp(36));
        scroll.addView(
                column,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // بلا شريط تنقل (0.6.17): التمرير يأخذ بقية الشاشة
        // فوق حواف النظام، والرجوع من زر الترويسة.
        root.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        shellRoot = root;
        shellScroll = scroll;
        shellColumn = column;
        scrollKeeper.attach(scroll, column);
        fillColumn(column);
        applyInsets(root);
        return root;
    }

    /** ترويسة الصفحة: رجوع + عنوان القسم + شارة الإصدار. */
    private LinearLayout headerRow() {
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(layoutDir());
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.addView(backButton(), lpWrap());
        SettingsInventoryLogic.Section info = SettingsInventoryLogic.section(section);
        SettingsInventoryLogic.AppearanceGroup groupInfo =
                SettingsInventoryLogic.appearanceGroup(appearanceGroup);
        TextView title =
                oneLine(
                        text(
                                groupInfo != null
                                        ? groupInfo.titleKeyAr
                                        : info == null ? "الإعدادات" : info.titleKeyAr,
                                21,
                                ink,
                                true));
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(8));
        headerRow.addView(title, titleLp);
        headerRow.addView(betaBadge(), lpWrap());
        return headerRow;
    }

    /**
     * معاينة القسم المثبتة أو null. المظهر والتنقل يعرضان معاينة العرض القائمة (بطاقة مهمة + قائمة
     * سفلية مصغّرة)، والأصوات ملخص النغمة/الصوت/الاهتزاز مع زر معاينة، والودجت نموذج ودجت بحالة
     * إخفاء العناوين. كلها داخل إطار ثابت الحجم أعلى الصفحة.
     */
    private View pinnedPreview() {
        if (!SettingsInventoryLogic.hasPinnedPreview(section)) {
            return null;
        }
        if (pinnedPreviewHandle == null) {
            int type =
                    SettingsInventoryLogic.SOUNDS.equals(section)
                            ? SettingsPreviewLogic.TYPE_SOUND
                            : SettingsInventoryLogic.WIDGET.equals(section)
                                    ? SettingsPreviewLogic.TYPE_WIDGET
                                    : SettingsPreviewLogic.TYPE_APPEARANCE;
            pinnedPreviewHandle = SettingsPreviewUi.create(this, type);
        }
        return pinnedPreviewHandle.view();
    }

    /** ملخص نغمة التذكير الحالي داخل المعاينة المثبتة. */
    private TextView soundPreviewCaption;

    /** تحديث ملخص معاينة الأصوات في مكانه بلا إعادة بناء. */
    private void refreshSoundPreview() {
        if (pinnedPreviewHandle != null) {
            pinnedPreviewHandle.refresh();
        }
        if (soundPreviewCaption == null) return;
        soundPreviewCaption.setText(
                DisplayLogic.protectUnits(
                        I18n.tf(
                                this,
                                "%s: %s • %s٪",
                                t("نغمة التذكير"),
                                t(ReminderSoundLogic.TONE_NAMES_AR[ReminderAlert.tone(this)]),
                                ReminderAlert.volume(this))));
    }

    /** معاينة أصوات ثابتة: النغمة الحالية وزر سماعها. */
    private View soundPreview() {
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setLayoutDirection(layoutDir());
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CARD));
        preview.setPadding(dp(16), dp(12), dp(16), dp(12));
        preview.addView(oneLine(text("معاينة الصوت والتنبيه", 15, ink, true)), lpMatch());
        soundPreviewCaption = oneLine(rawText("", 14, muted, false));
        preview.addView(soundPreviewCaption, lpMatchTop(6));
        refreshSoundPreview();
        Button play = primaryButton("سماع معاينة النغمة");
        play.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        ReminderAlert.preview(SettingsSectionActivity.this);
                        ReminderAlert.previewVibration(
                                SettingsSectionActivity.this,
                                ReminderAlert.vibrate(SettingsSectionActivity.this));
                    }
                });
        preview.addView(play, lpMatchTop(10));
        return preview;
    }

    /** معاينة ودجت ثابتة: نموذج مصغّر بحالة إخفاء العناوين. */
    private View widgetPreview() {
        boolean hide = AppPrefs.hideTitlesWhenLocked(this);
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setLayoutDirection(layoutDir());
        preview.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CARD));
        preview.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(layoutDir());
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = oneLine(text("مهامي", 16, ink, true));
        head.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(oneLine(text("معاينة الودجت", 12.5f, muted, false)), lpWrap());
        preview.addView(head, lpMatch());
        String[] rows =
                hide
                        ? new String[] {"مهمة", "مهمة"}
                        : new String[] {"○ مهمة تجريبية — معاينة المظهر", "عالية • اليوم • دراسة"};
        for (String row : rows) {
            preview.addView(oneLine(text(row, 14, ink, false)), lpMatchTop(8));
        }
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(layoutDir());
        String[] labels = {"+ مهمة", "صوت", "تركيز"};
        for (String label : labels) {
            TextView chip = oneLine(text(label, 13, teal, true));
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(SettingsInventoryLogic.MIN_TOUCH_DP));
            chip.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
            LinearLayout.LayoutParams chipLp =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            chipLp.setMarginStart(dp(4));
            chipLp.setMarginEnd(dp(4));
            actions.addView(chip, chipLp);
        }
        preview.addView(actions, lpMatchTop(10));
        return preview;
    }

    /**
     * ملء عمود خيارات القسم (يُستدعى عند البناء وكل تحديث في المكان). كل قسم يجمع بنّائيه القائمين
     * بنفس منطقهم؛ لا إعداد يُحذف — انظر SettingsInventoryLogic.
     */
    private void fillColumn(LinearLayout column) {
        if (SettingsInventoryLogic.NAV.equals(section)) {
            buildNavDisplay(column);
        } else if (SettingsInventoryLogic.DATETIME.equals(section)) {
            buildDateTime(column);
        } else if (SettingsInventoryLogic.SOUNDS.equals(section)) {
            buildReminders(column);
            buildTickSounds(column);
            buildFocusSoundsLink(column);
        } else if (SettingsInventoryLogic.WIDGET.equals(section)) {
            buildWidget(column);
        } else if (SettingsInventoryLogic.GENERAL.equals(section)) {
            buildGeneral(column);
            buildLock(column);
            buildBackup(column);
            buildDisplayFix(column);
            buildProductivityCrash(column);
            buildHelp(column);
        } else if (SettingsInventoryLogic.INTEGRATIONS.equals(section)) {
            buildIntegrations(column);
        } else if (appearanceGroup == null) {
            // قائمة مجموعات المظهر بحسب النوع بملخصاتها
            buildAppearanceHub(column);
        } else {
            // صفحة مظهر داخلية واحدة: كل بنّاء يعرض عناصر
            // مجموعته فقط بنفس تحكمها وحفظها القائمين،
            // فلا عنصر يُحذف ولا يُنسخ (جرد GROUP_*).
            buildAppearance(column);
            buildDisplayAppearance(column);
            buildTransitions(column);
            buildVisuals(column);
            if (inGroup(SettingsInventoryLogic.GROUP_BAR)) {
                buildBarNavLink(column);
            }
            if (inGroup(SettingsInventoryLogic.GROUP_CARDS)
                    || inGroup(SettingsInventoryLogic.GROUP_HARMONY)) {
                buildHarmonyRestore(column);
            }
            if (inGroup(SettingsInventoryLogic.GROUP_FONTS)) {
                buildFontsPage(column);
            }
        }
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

    // ---------- المظهر واللغة ----------

    /** هل هذه الصفحة الداخلية هي المجموعة المطلوبة؟ */
    private boolean inGroup(String groupId) {
        return groupId != null && groupId.equals(appearanceGroup);
    }

    /**
     * ليلي/نهاري في «ثيم وألوان»، واللغة ولغة الكلام وحزم اللغات في «خط ونص ولغة»، بنفس تحكمها
     * وحفظها القائمين.
     */
    private void buildAppearance(LinearLayout column) {
        boolean themeGroup = inGroup(SettingsInventoryLogic.GROUP_THEME);
        boolean fontGroup = inGroup(SettingsInventoryLogic.GROUP_FONT);
        if (!themeGroup && !fontGroup) return;
        column.addView(compactSection(themeGroup ? "ثيم وألوان" : "اللغة"));
        LinearLayout card = card();

        if (themeGroup) {
            card.addView(oneLine(text("المظهر", 15, ink, true)), lpMatch());
            LinearLayout themeRow = new LinearLayout(this);
            themeRow.setOrientation(LinearLayout.HORIZONTAL);
            themeRow.setLayoutDirection(layoutDir());
            Button darkBtn = choiceButton("الوضع الليلي", dark);
            darkBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (!AppPrefs.isDark(SettingsSectionActivity.this)) {
                                AppPrefs.setDark(SettingsSectionActivity.this, true);
                                recreate();
                            }
                        }
                    });
            Button lightBtn = choiceButton("الوضع النهاري", !dark);
            lightBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (AppPrefs.isDark(SettingsSectionActivity.this)) {
                                AppPrefs.setDark(SettingsSectionActivity.this, false);
                                recreate();
                            }
                        }
                    });
            themeRow.addView(darkBtn, weightLp());
            themeRow.addView(lightBtn, weightLp());
            card.addView(themeRow, lpMatchTop(8));
        }

        if (fontGroup) {
            card.addView(oneLine(text("اللغة", 15, ink, true)), lpMatch());
            // عرض أوضح: اللغة الحالية باسمها ورمزها واتجاهها،
            // والاختيار من قائمة بحث (حسب الهاتف + الست + المضافة).
            TextView currentLang =
                    rawText(
                            I18n.tf(
                                    this,
                                    "اللغة الحالية: %s",
                                    languageDisplayLine(AppPrefs.languageMode(this))),
                            14,
                            ink,
                            false);
            currentLang.setLineSpacing(0, 1.3f);
            card.addView(currentLang, lpMatchTop(6));
            // زر الاختيار نفسه يعرض الحالية الصحيحة (0.6.24):
            // الاسم بلغتها ورمزها واتجاهها، لا عنواناً عاماً فقط،
            // فيتحقق المستخدم من حالته قبل فتح القائمة وبعدها.
            Button chooseLang = primaryButton("اختيار اللغة");
            String chooseLabel =
                    t("اختيار اللغة") + ": " + languageDisplayLine(AppPrefs.languageMode(this));
            chooseLang.setText(DisplayLogic.protectUnits(chooseLabel));
            chooseLang.setContentDescription(chooseLabel);
            chooseLang.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showLanguagePickerDialog();
                        }
                    });
            card.addView(chooseLang, lpMatchTop(8));
            card.addView(
                    infoNote(
                            "لغة الواجهة",
                            "ست لغات، وتتغيّر فوراً مع اتجاهها.",
                            "كل نصوص التطبيق مترجمة إلى اللغات الست. «حسب لغة الهاتف» يتبع لغة"
                                + " نظامك إن كانت مدعومة، واختيارك اليدوي يبقى محفوظاً. تتغيّر"
                                + " اللغة فوراً مع اتجاهها."),
                    lpMatchTop(8));
            // حزم اللغات صفحتها المستقلة في SyncActivity
            // (0.6.31)؛ رابط مباشر هنا بجانب اللغة كالمعتاد.
            card.addView(
                    integrationLinkButton("حزم اللغات", SettingsInventoryLogic.PAGE_LANGUAGES),
                    lpMatchTop(8));

            // لغة الكلام مستقلة عن لغة الواجهة (0.6.16): تلقائي
            // يتبع الواجهة افتراضياً، أو يدوي محفوظ محلياً بوسم
            // منطقة. التبديل يعيد ملء العمود في مكانه (rebuild)
            // فيبقى موضع التمرير ثابتاً كما في بقية الإعدادات.
            card.addView(oneLine(text("لغة الكلام", 15, ink, true)), lpMatchTop(14));
            String speechChoice = UiPrefs.speechLanguage(this);
            Button speechAutoBtn =
                    choiceButton(
                            "تلقائي (حسب لغة الواجهة)",
                            UiPrefs.SPEECH_LANG_AUTO.equals(speechChoice));
            speechAutoBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            setSpeechLanguage(UiPrefs.SPEECH_LANG_AUTO);
                        }
                    });
            card.addView(speechAutoBtn, lpMatchTop(8));
            for (int rowStart = 0; rowStart < I18n.LANGUAGES.length; rowStart += 3) {
                LinearLayout speechRow = new LinearLayout(this);
                speechRow.setOrientation(LinearLayout.HORIZONTAL);
                speechRow.setLayoutDirection(layoutDir());
                for (int i = rowStart; i < Math.min(rowStart + 3, I18n.LANGUAGES.length); i++) {
                    final String tag = UiPrefs.SPEECH_LANG_TAGS[i];
                    Button speechBtn = choiceButton(I18n.NATIVE_NAMES[i], tag.equals(speechChoice));
                    speechBtn.setContentDescription(I18n.NATIVE_NAMES[i] + " (" + tag + ")");
                    speechBtn.setOnClickListener(
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    setSpeechLanguage(tag);
                                }
                            });
                    speechRow.addView(speechBtn, weightLp());
                }
                card.addView(speechRow, lpMatchTop(8));
            }
            card.addView(
                    infoNote(
                            "لغة الكلام",
                            "مستقلة عن لغة الواجهة.",
                            "لغة الكلام مستقلة عن لغة الواجهة: «تلقائي» يتبع لغة الواجهة، واختيارك"
                                + " اليدوي يبقى محفوظاً على هذا الجهاز. إن لم تدعم خدمة تعرف جهازك"
                                + " اللغة المطلوبة يحاول التطبيق بدائل تلقائية بصمت قبل إظهار أي"
                                + " خطأ. يفضّل التطبيق التعرف دون اتصال، لكنه تفضيل لا ضمان: عند"
                                + " غياب حزمة لغة على الجهاز قد تعالج خدمة الجهاز الصوت عبر"
                                + " شبكتها."),
                    lpMatchTop(8));
        }

        column.addView(card, lpMatchTop(8));
    }

    /** حفظ لغة كلام يدوية/تلقائية دون لمس لغة الواجهة. */
    private void setSpeechLanguage(String choice) {
        if (choice.equals(UiPrefs.speechLanguage(this))) return;
        UiPrefs.setSpeechLanguage(this, choice);
        rebuild();
    }

    // ---------- اللغة: نص خام وسطر تعريف ----------

    /** نص خام بلا ترجمة (أسماء لغات وقيم حزم وتقارير مركبة). */
    private TextView rawText(String raw, float size, int color, boolean bold) {
        TextView view = text("", size, color, bold);
        view.setText(DisplayLogic.protectUnits(raw == null ? "" : raw));
        return view;
    }

    /** سطر تعريف لغة من المكوّن المشترك (0.6.29). */
    private String languageDisplayLine(String mode) {
        return LanguagePickerUi.displayLine(this, mode);
    }

    /**
     * قائمة اختيار لغة: المكوّن المشترك نفسه الذي يفتحه عنصر اللغة في القائمة الجانبية (0.6.29)،
     * بنفس البحث والحزم وحسب الهاتف والتأكيد.
     */
    private void showLanguagePickerDialog() {
        LanguagePickerUi.show(this);
    }

    private Button choiceButton(String label, boolean selected) {
        Button b = selected ? primaryButton(label) : secondaryButton(label, ink);
        b.setText((selected ? "✓ " : "") + b.getText());
        return oneLine(b);
    }

    private LinearLayout.LayoutParams weightLp() {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(dp(4));
        return lp;
    }

    // ---------- 6.1-beta: المظهر والشاشة ----------

    private interface DisplayChange {
        void apply(DisplayLogic.Settings d);
    }

    private void changeDisplay(DisplayChange change, boolean recreateScreen) {
        DisplayLogic.Settings d = display();
        change.apply(d);
        UiPrefs.saveDisplay(this, d);
        if (recreateScreen) recreate();
        else rebuild();
    }

    /** منتقي لون HSV كامل: مربع درجة وشريط ألوان ودرجات جاهزة. */
    private void showTextColorPicker(final int section) {
        int current = UiPrefs.textSectionColor(this, section);
        if (current == 0) current = ink;
        final float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(current, hsv);
        final int[] chosen = {current};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(layoutDir());
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        final TextView preview = oneLine(text("مهمة تجريبية — معاينة اللون", 16, ink, true));
        preview.setTextColor(current);
        preview.setGravity(android.view.Gravity.CENTER);
        box.addView(preview, lpMatch());
        final TextView hex = oneLine(rawText(String.format("#%06X", current & 0xFFFFFF), 13, muted, false));
        hex.setGravity(android.view.Gravity.CENTER);
        box.addView(hex, lpMatchTop(4));
        final ColorSquareView square = new ColorSquareView(this, hsv);
        square.setOnColor(
                new ColorSquareView.Listener() {
                    @Override
                    public void onColor(int color) {
                        chosen[0] = color;
                        preview.setTextColor(color);
                        hex.setText(String.format("#%06X", color & 0xFFFFFF));
                    }
                });
        box.addView(square, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        final HueBarView hue = new HueBarView(this, hsv[0]);
        hue.setOnHue(
                new HueBarView.Listener() {
                    @Override
                    public void onHue(float value) {
                        hsv[0] = value;
                        square.setHue(value);
                    }
                });
        LinearLayout.LayoutParams hueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        hueLp.topMargin = dp(12);
        box.addView(hue, hueLp);
        box.addView(oneLine(text("درجات جاهزة", 13, muted, false)), lpMatchTop(12));
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setLayoutDirection(layoutDir());
        final int[] presetColors = {
            0xFFFFFFFF, 0xFFFFC107, 0xFF2DD4BF, 0xFFF472B6,
            0xFF4ADE80, 0xFF60A5FA, 0xFFA78BFA, 0xFF000000
        };
        for (final int preset : presetColors) {
            View swatch = new View(this);
            swatch.setBackground(roundedBorder(preset, border, 8));
            swatch.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            chosen[0] = preset;
                            preview.setTextColor(preset);
                            hex.setText(String.format("#%06X", preset & 0xFFFFFF));
                            android.graphics.Color.colorToHSV(preset, hsv);
                            square.setHsv(hsv);
                            hue.setHue(hsv[0]);
                        }
                    });
            LinearLayout.LayoutParams swLp =
                    new LinearLayout.LayoutParams(0, dp(36), 1f);
            swLp.setMarginStart(dp(3));
            swLp.setMarginEnd(dp(3));
            presets.addView(swatch, swLp);
        }
        box.addView(presets, lpMatchTop(6));
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("لون خطوط التطبيق"))
                .setView(box)
                .setPositiveButton(
                        t("تطبيق"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                UiPrefs.setTextSectionColor(
                                        SettingsSectionActivity.this, section, chosen[0]);
                                recreate();
                            }
                        })
                .setNeutralButton(
                        t("حسب الثيم"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                UiPrefs.setTextSectionColor(
                                        SettingsSectionActivity.this, section, 0);
                                recreate();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    /** تطبيق حزمة الثيم البصرية كاملة. */
    private void applyThemeBundle(int theme) {
        ThemeBundleLogic.apply(this, theme, dark);
        toast("طُبّق الثيم بكل عناصره البصرية");
    }

    /** صفحة الخطوط: لكل قسم لون ونوع وخط خارجي. */
    private void buildFontsPage(LinearLayout column) {
        // عارض حي: يعكس اللغة والخطوط والألوان وحدّ النص فوراً
        LinearLayout previewCard = card();
        TextView previewTitle = oneLine(text("مهامي — مهمة تجريبية", 20, ink, true));
        previewTitle.setGravity(android.view.Gravity.CENTER);
        int outline = UiPrefs.textOutlineColor(this);
        if (outline != 0) previewTitle.setShadowLayer(dp(3), 0, 0, outline);
        previewCard.addView(previewTitle, lpMatch());
        TextView previewBody =
                oneLine(text("نص تجريبي 25:00 — تركيز ونصف مكتمل", 15, muted, false));
        previewBody.setGravity(android.view.Gravity.CENTER);
        if (outline != 0) previewBody.setShadowLayer(dp(2), 0, 0, outline);
        previewCard.addView(previewBody, lpMatchTop(6));
        column.addView(previewCard, lpMatchTop(8));
        column.addView(compactSection("الخطوط"));
        LinearLayout card = card();
        String[] sectionNames = {"لون العناوين", "لون النصوص والردود", "لون النصوص الفرعية"};
        String[] familyNames = {
                "كوفي عربي", "خط النظام", "مزخرف", "ثابت العرض",
                "مضغوط", "خفيف", "يدوي", "مستدير"
            };
        for (int si = 0; si < 3; si++) {
            final int section = si;
            card.addView(oneLine(text(sectionNames[si], 15, ink, true)), lpMatchTop(si == 0 ? 0 : 14));
            Button colorBtn = oneLine(secondaryButton(t("اختيار اللون"), teal));
            colorBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showTextColorPicker(section);
                        }
                    });
            card.addView(colorBtn, lpMatchTop(6));
            int familyIndex = 0;
            for (int i = 0; i < UiPrefs.FONT_FAMILIES.length; i++) {
                if (UiPrefs.FONT_FAMILIES[i].equals(UiPrefs.fontFamily(this, section))) {
                    familyIndex = i;
                }
            }
            card.addView(
                    choiceRow(
                            "نوع الخط",
                            familyNames,
                            familyIndex,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    UiPrefs.setFontFamily(
                                            SettingsSectionActivity.this,
                                            section,
                                            UiPrefs.FONT_FAMILIES[pendingSliderValue]);
                                    UiPrefs.setFontFile(SettingsSectionActivity.this, section, "");
                                }
                            }),
                    lpMatchTop(6));
            Button importBtn = oneLine(secondaryButton(t("إضافة خط خارجي"), teal));
            importBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            pendingFontSection = section;
                            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            intent.addCategory(Intent.CATEGORY_OPENABLE);
                            intent.setType("*/*");
                            startActivityForResult(intent, 7310);
                        }
                    });
            card.addView(importBtn, lpMatchTop(6));
            String file = UiPrefs.fontFile(this, section);
            if (file != null && !file.isEmpty()) {
                card.addView(
                        oneLine(text("خط خارجي مفعّل", 12.5f, muted, false)), lpMatchTop(4));
            }
        }
        column.addView(card, lpMatchTop(8));

        // خيارات جاهزة للخطوط قابلة للتعديل بعدها
        column.addView(compactSection("خيارات خطوط جاهزة"));
        LinearLayout presets = card();
        String[] presetNames = {"كلاسيكي", "عصري", "مرح", "رسمي"};
        String[][] presetFamilies = {
            {"serif", "serif", "sans"},
            {"sans", "sans", "light"},
            {"cursive", "rounded", "sans"},
            {"kufi", "kufi", "sans"}
        };
        for (int i = 0; i < presetNames.length; i++) {
            final int preset = i;
            Button presetBtn = oneLine(secondaryButton(t(presetNames[i]), teal));
            presetBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            for (int section = 0; section < 3; section++) {
                                UiPrefs.setFontFamily(
                                        SettingsSectionActivity.this,
                                        section,
                                        presetFamilies[preset][section]);
                                UiPrefs.setFontFile(SettingsSectionActivity.this, section, "");
                            }
                            recreate();
                        }
                    });
            presets.addView(presetBtn, lpMatchTop(i == 0 ? 0 : 6));
        }
        column.addView(presets, lpMatchTop(8));

        // لون حدّ النص المحيط للساعة والنصوص
        column.addView(compactSection("حدّ النص"));
        LinearLayout outlineCard = card();
        outlineCard.addView(
                oneLine(
                        text(
                                "لون الحدّ المحيط بأرقام الساعة ونصوصها؛ تلقائي يتباين مع لون النص.",
                                13,
                                muted,
                                false)),
                lpMatch());
        String[] outlineLabels = {
            "اختيار لون حدّ النص",
            "اختيار لون حدّ الأرقام",
            "اختيار لون حدّ الأشكال",
            "اختيار لون حدّ النقاط الخارجي",
            "اختيار لون حدّ النقاط الداخلي"
        };
        for (int oi = 0; oi < 5; oi++) {
            final int outlineSection = 3 + oi;
            Button outlineBtn = oneLine(secondaryButton(t(outlineLabels[oi]), teal));
            outlineBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showTextColorPicker(outlineSection);
                        }
                    });
            outlineCard.addView(outlineBtn, lpMatchTop(8));
        }
        column.addView(outlineCard, lpMatchTop(8));
    }

    private int pendingFontSection;

    private View sliderRow(
            String label, int min, int max, int value, String suffix, final DisplayChange change) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        // العنوان قالب مترجم (تسمية+قيمة+وحدة) لا دمج خام:
        // الدمج كان يبقي التسمية عربية في كل اللغات.
        final TextView caption =
                oneLine(text(I18n.labelledUnitValue(this, label, value, suffix), 14, ink, false));
        wrap.addView(caption, lpMatch());
        SeekBar bar = new SeekBar(this);
        bar.setLayoutDirection(layoutDir());
        styleSeekBar(bar);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
        bar.setContentDescription(t(label));
        final int[] current = {value};
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                        current[0] = min + progress;
                        caption.setText(
                                I18n.labelledUnitValue(
                                        SettingsSectionActivity.this, label, current[0], suffix));
                        if (fromUser) {
                            // تطبيق فوري أثناء السحب: يُحفظ
                            // وتتحدث المعاينة دون انتظار زر
                            DisplayLogic.Settings d = display();
                            pendingSliderValue = current[0];
                            change.apply(d);
                            UiPrefs.saveDisplay(SettingsSectionActivity.this, d);
                            if (pinnedPreviewHandle != null) pinnedPreviewHandle.refresh();
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar b) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar b) {
                        changeDisplay(
                                new DisplayChange() {
                                    @Override
                                    public void apply(DisplayLogic.Settings d) {
                                        // القيمة تُمرَّر عبر حقل مؤقت في الإعدادات نفسها
                                        pendingSliderValue = current[0];
                                        change.apply(d);
                                    }
                                },
                                false);
                    }
                });
        wrap.addView(bar, lpMatch());
        return wrap;
    }

    private int pendingSliderValue;

    private View choiceRow(
            String label, String[] options, int selected, final DisplayChange change) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        wrap.addView(oneLine(text(label, 14, ink, false)), lpMatch());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            Button b = choiceButton(options[i], i == selected);
            b.setTextSize(13 * UiPrefs.fontScale(this));
            b.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            changeDisplay(
                                    new DisplayChange() {
                                        @Override
                                        public void apply(DisplayLogic.Settings d) {
                                            pendingSliderValue = index;
                                            change.apply(d);
                                        }
                                    },
                                    false);
                        }
                    });
            b.setMinWidth(dp(DisplayLogic.chipMinWidthDp(options[i], effectiveFontScale())));
            LinearLayout.LayoutParams blp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMarginStart(dp(4));
            blp.setMarginEnd(dp(4));
            row.addView(b, blp);
        }
        row.setPaddingRelative(dp(2), dp(2), dp(12), dp(2));
        LinearLayout.LayoutParams rowLp = lpMatchTop(4);
        wrap.addView(horizontalScrollRow(row, 0), rowLp);
        return wrap;
    }

    private CheckBox displayCheck(String label, boolean checked, final DisplayChange change) {
        CheckBox box = checkRow(label, checked);
        box.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, final boolean isChecked) {
                        changeDisplay(
                                new DisplayChange() {
                                    @Override
                                    public void apply(DisplayLogic.Settings d) {
                                        pendingSliderValue = isChecked ? 1 : 0;
                                        change.apply(d);
                                    }
                                },
                                false);
                    }
                });
        return box;
    }

    /** معاينة حية صغيرة: بطاقة مهمة + قائمة سفلية مصغّرة بالإعدادات الحالية. */
    private View displayPreview() {
        DisplayLogic.Settings d = display();
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setLayoutDirection(layoutDir());
        preview.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CARD));
        int pad = DisplayLogic.scaledPadding(12, d.density, d.spacingPct);
        preview.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));

        LinearLayout taskCard = card();
        taskCard.addView(oneLine(text("○ مهمة تجريبية — معاينة المظهر", 15, ink, true)), lpMatch());
        taskCard.addView(oneLine(text("عالية • اليوم • دراسة", 12, muted, false)), lpMatchTop(4));
        preview.addView(taskCard, lpMatch());

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setLayoutDirection(layoutDir());
        nav.setBackgroundColor(surface);
        nav.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] labels =
                d.navLabels
                        ? new String[] {"مهامي", "التركيز", "المساعد", "الإحصائيات"}
                        : new String[] {"🏠", "🎯", "🤖", "📊"};
        for (int i = 0; i < labels.length; i++) {
            TextView tab =
                    text(
                            labels[i],
                            DisplayLogic.navTextSp(d.navSize),
                            i == 0 ? teal : muted,
                            i == 0);
            tab.setGravity(Gravity.CENTER);
            tab.setSingleLine(true);
            tab.setMinHeight(dp(DisplayLogic.navTabHeightDp(d.navSize)));
            if (i == 0) {
                tab.setBackground(
                        roundedBorder(
                                surfaceAlt,
                                BackgroundLogic.mix(teal, border, 45),
                                DisplayLogic.RADIUS_CONTROL));
            }
            nav.addView(
                    tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout.LayoutParams navLp = lpMatchTop(10);
        preview.addView(nav, navLp);
        // سطر محجوز دائماً: ظهوره/اختفاؤه عند تحريك منزلق
        // الهامش كان يغيّر ارتفاع المعاينة ويدفع ما تحتها.
        TextView extraLine =
                oneLine(
                        text(
                                d.extraBottomDp > 0 || d.extraTopDp > 0
                                        ? I18n.tf(
                                                this,
                                                "هامش إضافي: أعلى %sdp • أسفل %sdp",
                                                d.extraTopDp,
                                                d.extraBottomDp)
                                        : " ",
                                11.5f,
                                muted,
                                false));
        extraLine.setMinLines(1);
        preview.addView(extraLine, lpMatchTop(6));
        return preview;
    }

    /**
     * عناصر العرض موزعة على صفحاتها الداخلية: خط واتجاه في «خط ونص ولغة»، كثافة وزوايا وتباعد
     * وكانبان في «بطاقات وعرض المهام»، زر عائم وترويسة وحالة مزامنة في «الشريط والتنقل»، ولون تمييز
     * في «ثيم وألوان». المعاينة الحية مثبتة أعلى كل صفحة (pinnedPreview) لا داخل البطاقة، وإصلاح
     * العرض/الوضع الآمن في «عام».
     */
    private void buildDisplayAppearance(LinearLayout column) {
        boolean fontGroup = inGroup(SettingsInventoryLogic.GROUP_FONT);
        boolean cardsGroup = inGroup(SettingsInventoryLogic.GROUP_CARDS);
        boolean barGroup = inGroup(SettingsInventoryLogic.GROUP_BAR);
        boolean themeGroup = inGroup(SettingsInventoryLogic.GROUP_THEME);
        if (!fontGroup && !cardsGroup && !barGroup && !themeGroup
                && !inGroup(SettingsInventoryLogic.GROUP_FONTS)) {
            return;
        }
        // عنوان المجموعة مرة واحدة: في الثيم/الخط سبقته
        // بطاقة المظهر واللغة، وهنا أول بطاقة للبطاقات/الشريط.
        if (cardsGroup || barGroup) {
            column.addView(
                    compactSection(
                            SettingsInventoryLogic.appearanceGroup(appearanceGroup).titleKeyAr));
        }
        LinearLayout card = card();
        final DisplayLogic.Settings d = display();

        card.addView(
                infoNote(
                        "المظهر",
                        "كل تغيير يُطبَّق فوراً ويُحفظ على جهازك.",
                        "كل تغيير يُطبَّق فوراً ويُحفظ على جهازك فقط، والمعاينة الثابتة أعلى الصفحة"
                            + " تعكس اختيارك أثناء التمرير."),
                lpMatch());

        if (fontGroup || inGroup(SettingsInventoryLogic.GROUP_FONTS)) {
            card.addView(
                    sliderRow(
                            "حجم خط التطبيق",
                            80,
                            130,
                            Math.round(d.fontScale * 100),
                            "%",
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.fontScale = pendingSliderValue / 100f;
                                }
                            }),
                    lpMatchTop(12));
        }
        if (cardsGroup) {
            card.addView(
                    choiceRow(
                            "كثافة الواجهة",
                            new String[] {"مدمجة", "متوسطة", "مريحة"},
                            d.density,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.density = pendingSliderValue;
                                }
                            }),
                    lpMatchTop(12));
            card.addView(
                    sliderRow(
                            "استدارة الزوايا",
                            0,
                            28,
                            d.cornerDp,
                            "dp",
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.cornerDp = pendingSliderValue;
                                }
                            }),
                    lpMatchTop(8));
            card.addView(
                    sliderRow(
                            "تباعد العناصر",
                            70,
                            140,
                            d.spacingPct,
                            "%",
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.spacingPct = pendingSliderValue;
                                }
                            }),
                    lpMatchTop(8));
        }

        if (barGroup) {
            card.addView(oneLine(text("الزر العائم والترويسة", 15, ink, true)), lpMatch());
            card.addView(
                    displayCheck(
                            "إظهار زر الإضافة العائم",
                            d.fabVisible,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.fabVisible = pendingSliderValue == 1;
                                }
                            }),
                    lpMatchTop(4));
            card.addView(
                    sliderRow(
                            "حجم الزر العائم",
                            40,
                            72,
                            d.fabSizeDp,
                            "dp",
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.fabSizeDp = pendingSliderValue;
                                }
                            }),
                    lpMatchTop(6));
            card.addView(
                    choiceRow(
                            "موضع الزر العائم",
                            new String[] {"جهة البداية", "جهة النهاية"},
                            d.fabSide,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.fabSide = pendingSliderValue;
                                }
                            }),
                    lpMatchTop(6));
            card.addView(
                    displayCheck(
                            "ترويسة مضغوطة",
                            d.headerCompact,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.headerCompact = pendingSliderValue == 1;
                                }
                            }),
                    lpMatchTop(6));
            card.addView(
                    displayCheck(
                            "إظهار حالة المزامنة في القائمة الجانبية",
                            d.statusLine,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.statusLine = pendingSliderValue == 1;
                                }
                            }),
                    lpMatchTop(2));
        }
        if (cardsGroup) {
            card.addView(
                    choiceRow(
                            "عرض أعمدة الكانبان",
                            new String[] {"أفقي", "عمودي قابل للطي"},
                            d.kanbanMode,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.kanbanMode = pendingSliderValue;
                                }
                            }),
                    lpMatchTop(12));
        }

        if (themeGroup || fontGroup) {
            card.addView(
                    oneLine(text(themeGroup ? "لون التمييز" : "اتجاه الواجهة", 15, ink, true)),
                    lpMatchTop(14));
        }
        if (themeGroup) {
            Button accentBtn =
                    oneLine(
                            secondaryButton(
                                    I18n.tf(
                                            this,
                                            "%s: %s",
                                            t("لون التمييز"),
                                            t(UiPrefs.accentNames()[UiPrefs.accent(this, dark)])),
                                    teal));
            accentBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            String[] names = UiPrefs.accentNames();
                            String[] labels = new String[names.length];
                            for (int i = 0; i < names.length; i++) {
                                labels[i] =
                                        (i == UiPrefs.accent(SettingsSectionActivity.this, dark)
                                                        ? "✓ "
                                                        : "")
                                                + t(names[i]);
                            }
                            new AlertDialog.Builder(SettingsSectionActivity.this, dialogTheme())
                                    .setTitle(t("لون التمييز"))
                                    .setItems(
                                            labels,
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(
                                                        DialogInterface dialog, int which) {
                                                    UiPrefs.setAccent(
                                                            SettingsSectionActivity.this,
                                                            dark,
                                                            which);
                                                    recreate();
                                                }
                                            })
                                    .setNegativeButton(t("إلغاء"), null)
                                    .show();
                        }
                    });
            card.addView(accentBtn, lpMatchTop(6));
            card.addView(oneLine(text("لون خطوط التطبيق", 15, ink, true)), lpMatchTop(8));
            String[] sectionNames = {"لون العناوين", "لون النصوص والردود", "لون النصوص الفرعية"};
            for (int si = 0; si < sectionNames.length; si++) {
                final int section = si;
                Button sectionBtn =
                        oneLine(secondaryButton(t(sectionNames[si]), teal));
                sectionBtn.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showTextColorPicker(section);
                            }
                        });
                card.addView(sectionBtn, lpMatchTop(6));
            }
        }
        if (fontGroup) {
            card.addView(
                    choiceRow(
                            "اتجاه الواجهة",
                            new String[] {"حسب اللغة", "عربي RTL", "English LTR"},
                            d.direction,
                            new DisplayChange() {
                                @Override
                                public void apply(DisplayLogic.Settings s) {
                                    s.direction = pendingSliderValue;
                                }
                            }),
                    lpMatchTop(8));
        }

        column.addView(card, lpMatchTop(8));
    }

    /**
     * شريط التنقل: تسميات القائمة السفلية وحجمها وهامشا حواف النظام، بنفس حفظ DisplayLogic.
     * المعاينة المثبتة أعلى الصفحة تعرض القائمة المصغّرة بحجمها وتسمياتها، وانتقالات الشاشات في قسم
     * المظهر (رابط أسفل البطاقة).
     */
    private void buildNavDisplay(LinearLayout column) {
        column.addView(compactSection("القائمة السفلية وأزرار النظام"));
        LinearLayout card = card();
        final DisplayLogic.Settings d = display();

        card.addView(
                infoNote(
                        "شريط التنقل",
                        "ثابت في الأقسام الأربعة الرئيسية فقط.",
                        "شريط التنقل السفلي ثابت في الأقسام الأربعة الرئيسية فقط ويختفي في"
                            + " الإعدادات والشاشات الفرعية. عدّل تسمياته وحجمه وهوامش حواف النظام"
                            + " هنا، والمعاينة الثابتة أعلى الصفحة تعكس اختيارك."),
                lpMatch());

        card.addView(
                displayCheck(
                        "إظهار تسميات القائمة السفلية",
                        d.navLabels,
                        new DisplayChange() {
                            @Override
                            public void apply(DisplayLogic.Settings s) {
                                s.navLabels = pendingSliderValue == 1;
                            }
                        }),
                lpMatchTop(4));
        card.addView(
                choiceRow(
                        "حجم القائمة السفلية",
                        new String[] {"صغيرة", "عادية", "كبيرة"},
                        d.navSize,
                        new DisplayChange() {
                            @Override
                            public void apply(DisplayLogic.Settings s) {
                                s.navSize = pendingSliderValue;
                            }
                        }),
                lpMatchTop(6));
        card.addView(
                sliderRow(
                        "هامش سفلي إضافي فوق أزرار النظام",
                        0,
                        64,
                        d.extraBottomDp,
                        "dp",
                        new DisplayChange() {
                            @Override
                            public void apply(DisplayLogic.Settings s) {
                                s.extraBottomDp = pendingSliderValue;
                            }
                        }),
                lpMatchTop(8));
        card.addView(
                sliderRow(
                        "هامش علوي إضافي لشريط الحالة/النوتش",
                        0,
                        48,
                        d.extraTopDp,
                        "dp",
                        new DisplayChange() {
                            @Override
                            public void apply(DisplayLogic.Settings s) {
                                s.extraTopDp = pendingSliderValue;
                            }
                        }),
                lpMatchTop(8));

        card.addView(
                appearanceGroupLinkButton(
                        "انتقالات الشاشات", SettingsInventoryLogic.GROUP_TRANSITIONS),
                lpMatchTop(10));

        column.addView(card, lpMatchTop(8));
    }

    /** إصلاح العرض والوضع الآمن في قسم «عام» بنفس منطقها. */
    private void buildDisplayFix(LinearLayout column) {
        column.addView(compactSection("إصلاح العرض والوضع الآمن"));
        LinearLayout card = card();

        card.addView(
                infoNote(
                        "إصلاح العرض",
                        "إن وجدت تداخلاً أو قصّاً في العرض.",
                        "عدّل العرض بنفسك إن وجدت تداخلاً أو قصّاً: كل تغيير يُطبَّق فوراً ويُحفظ"
                            + " على جهازك فقط. زر «إصلاح العرض» يطبق إعدادات محافظة بضغطة واحدة."),
                lpMatch());
        Button fix = primaryButton("إصلاح العرض بضغطة واحدة");
        fix.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        // يعيد ضبط الحواف والخط والكثافة فوراً؛ يمسّ
                        // تفضيلات المظهر فقط ولا يقترب من أي بيانات.
                        UiPrefs.fixDisplay(SettingsSectionActivity.this);
                        refreshInsets();
                        toast("طُبّقت إعدادات إصلاح العرض");
                        recreate();
                    }
                });
        card.addView(fix, lpMatchTop(10));
        Button safe = secondaryButton("الوضع الآمن: إعادة المظهر للافتراضي", amber);
        safe.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        UiPrefs.resetDisplay(SettingsSectionActivity.this);
                        refreshInsets();
                        toast("عاد المظهر للإعدادات الافتراضية");
                        recreate();
                    }
                });
        card.addView(safe, lpMatchTop(8));

        column.addView(card, lpMatchTop(8));
    }

    // ---------- انتقالات الشاشات (0.6.20) ----------
    // نمط وسرعة محفوظان محلياً يطبَّقان على التنقل بين
    // الأقسام الأربعة نقراً وسحباً، وفتح الشاشات الفرعية
    // والرجوع منها، والحوارات. الاختيار يحدّث الأزرار في
    // مكانها بلا إعادة بناء فلا يقفز التمرير، ويشغّل
    // معاينة فورية بنفس مواصفة الدخول ومدته الحقيقية.

    private void buildTransitions(LinearLayout column) {
        if (!inGroup(SettingsInventoryLogic.GROUP_TRANSITIONS)) {
            return;
        }
        column.addView(compactSection("انتقالات الشاشات"));
        LinearLayout card = card();

        card.addView(
                infoNote(
                        "انتقالات الشاشات",
                        "اختر نمط الانتقال وسرعته.",
                        "اختر كيف تنتقل الشاشات عند التنقل بين مهامي والتركيز والمساعد والإحصائيات،"
                            + " وفتح الشاشات الفرعية والرجوع منها، وفتح الحوارات. يُحفظ اختيارك على"
                            + " جهازك فقط، وشريط التنقل السفلي يبقى ثابتاً في الأقسام الأربعة"
                            + " وحدها. إن أوقفت حركة النظام من إعدادات جهازك تبقى الانتقالات فورية"
                            + " مهما اخترت هنا."),
                lpMatch());

        // معاينة ثابتة الارتفاع: الحركة داخل إطارها فقط فلا
        // تدفع ما تحتها ولا تغيّر موضع التمرير أبداً. لمسها
        // يعيد تشغيل المعاينة بالنمط والسرعة الحاليين.
        FrameLayout previewFrame = new FrameLayout(this);
        previewFrame.setLayoutDirection(layoutDir());
        previewFrame.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CARD));
        previewFrame.setClipChildren(true);
        final LinearLayout previewPanel = new LinearLayout(this);
        previewPanel.setOrientation(LinearLayout.VERTICAL);
        previewPanel.setLayoutDirection(layoutDir());
        previewPanel.setGravity(Gravity.CENTER);
        previewPanel.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CARD));
        previewPanel.setPadding(dp(14), dp(10), dp(14), dp(10));
        previewPanel.addView(oneLine(text("معاينة الانتقال", 15, ink, true)), lpMatch());
        final TextView previewStyle =
                oneLine(
                        text(
                                TransitionLogic.STYLE_LABEL_KEYS[UiPrefs.transitionStyle(this)],
                                12.5f,
                                muted,
                                false));
        previewPanel.addView(previewStyle, lpMatchTop(4));
        FrameLayout.LayoutParams panelLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        panelLp.setMargins(dp(10), dp(10), dp(10), dp(10));
        previewFrame.addView(previewPanel, panelLp);
        previewFrame.setClickable(true);
        previewFrame.setFocusable(true);
        previewFrame.setContentDescription(t("معاينة الانتقال"));
        previewFrame.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        playTransitionPreview(previewPanel);
                    }
                });
        LinearLayout.LayoutParams frameLp = lpMatchTop(10);
        frameLp.height = dp(104);
        card.addView(previewFrame, frameLp);

        final Button[] styleButtons = new Button[TransitionLogic.STYLE_COUNT];
        final Button[] speedButtons = new Button[TransitionLogic.SPEED_COUNT];
        final Runnable refreshChoices =
                new Runnable() {
                    @Override
                    public void run() {
                        restyleTransitionButtons(
                                styleButtons,
                                TransitionLogic.STYLE_LABEL_KEYS,
                                UiPrefs.transitionStyle(SettingsSectionActivity.this));
                        restyleTransitionButtons(
                                speedButtons,
                                TransitionLogic.SPEED_LABEL_KEYS,
                                UiPrefs.transitionSpeed(SettingsSectionActivity.this));
                        previewStyle.setText(
                                t(
                                        TransitionLogic.STYLE_LABEL_KEYS[
                                                UiPrefs.transitionStyle(
                                                        SettingsSectionActivity.this)]));
                    }
                };

        card.addView(oneLine(text("نمط الانتقال", 15, ink, true)), lpMatchTop(14));
        // زرّان في الصف: تسميات مثل «انزلاق مع تلاشٍ»/
        // «Glissement et fondu» كاملة بلا قصّ في أي لغة.
        for (int rowStart = 0; rowStart < TransitionLogic.STYLE_COUNT; rowStart += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(layoutDir());
            for (int i = rowStart; i < Math.min(rowStart + 2, TransitionLogic.STYLE_COUNT); i++) {
                final int style = i;
                Button b =
                        choiceButton(
                                TransitionLogic.STYLE_LABEL_KEYS[i],
                                i == UiPrefs.transitionStyle(this));
                b.setTextSize(13.5f * UiPrefs.fontScale(this));
                b.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                UiPrefs.setTransitionStyle(SettingsSectionActivity.this, style);
                                refreshChoices.run();
                                playTransitionPreview(previewPanel);
                            }
                        });
                styleButtons[i] = b;
                row.addView(b, weightLp());
            }
            card.addView(row, lpMatchTop(8));
        }

        card.addView(oneLine(text("سرعة الانتقال", 15, ink, true)), lpMatchTop(14));
        LinearLayout speedRow = new LinearLayout(this);
        speedRow.setOrientation(LinearLayout.HORIZONTAL);
        speedRow.setLayoutDirection(layoutDir());
        for (int i = 0; i < TransitionLogic.SPEED_COUNT; i++) {
            final int speed = i;
            Button b =
                    choiceButton(
                            TransitionLogic.SPEED_LABEL_KEYS[i],
                            i == UiPrefs.transitionSpeed(this));
            b.setTextSize(13.5f * UiPrefs.fontScale(this));
            b.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            UiPrefs.setTransitionSpeed(SettingsSectionActivity.this, speed);
                            refreshChoices.run();
                            playTransitionPreview(previewPanel);
                        }
                    });
            speedButtons[i] = b;
            speedRow.addView(b, weightLp());
        }
        card.addView(speedRow, lpMatchTop(8));

        if (reducedMotion()) {
            card.addView(
                    infoNote(
                            "حركة النظام",
                            "الانتقالات فورية حالياً.",
                            "حركة النظام موقوفة على جهازك الآن، فالانتقالات فورية حالياً واختيارك"
                                + " محفوظ لما تعيد تشغيلها."),
                    lpMatchTop(10));
        }

        column.addView(card, lpMatchTop(8));
    }

    /**
     * إعادة تلوين أزرار اختيار الانتقال في مكانها بنفس مظهر choiceButton تماماً، دون إعادة بناء
     * العمود فلا يقفز التمرير ولا يتغير ارتفاع أي صف عند الاختيار.
     */
    private void restyleTransitionButtons(Button[] buttons, String[] labelKeys, int selected) {
        for (int i = 0; i < buttons.length; i++) {
            Button b = buttons[i];
            if (b == null) continue;
            boolean isSelected = i == selected;
            b.setText((isSelected ? "✓ " : "") + t(labelKeys[i]));
            if (isSelected) {
                android.graphics.drawable.GradientDrawable bgd = headerGradient();
                bgd.setCornerRadius(
                        dp(
                                DisplayLogic.scaledCorner(
                                        DisplayLogic.RADIUS_CONTROL, display().cornerDp)));
                b.setBackground(bgd);
                b.setTextColor(textOn(headerFrom));
                b.setTypeface(appFont(true));
            } else {
                b.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
                b.setTextColor(ink);
                b.setTypeface(appFont(false));
            }
        }
    }

    // ---------- 6.6-beta: خلفيات وثيمات وطرق عرض ----------

    /**
     * الثيم في «ثيم وألوان»، والخلفية وتعتيمها وشاشاتها وصورتها المخصصة في «خلفية وتعتيم»، وطرق
     * العرض في «بطاقات وعرض المهام»، وحجم خط المحادثة في «خط ونص ولغة»، بنفس تحكمها وحفظها
     * القائمين.
     */
    private void buildVisuals(LinearLayout column) {
        boolean themeGroup = inGroup(SettingsInventoryLogic.GROUP_THEME);
        boolean backgroundGroup = inGroup(SettingsInventoryLogic.GROUP_BACKGROUND);
        boolean cardsGroup = inGroup(SettingsInventoryLogic.GROUP_CARDS);
        boolean fontGroup = inGroup(SettingsInventoryLogic.GROUP_FONT);
        if (!themeGroup && !backgroundGroup && !cardsGroup && !fontGroup) {
            return;
        }
        if (backgroundGroup) {
            column.addView(
                    compactSection(
                            SettingsInventoryLogic.appearanceGroup(appearanceGroup).titleKeyAr));
        }
        LinearLayout card = card();

        if (backgroundGroup) {
            card.addView(
                    infoNote(
                            "الخلفيات والثيمات",
                            "تُحفظ على جهازك فقط.",
                            "خلفيات طبيعية مرسومة برمجياً داخل التطبيق (بلا ملفات صور وبلا حركة"
                                + " تستهلك البطارية)، وثيمات وطرق عرض تُحفظ على جهازك فقط. الثيم"
                                + " ولون التمييز يُحفظان لكل وضع ليلي/نهاري على حدة."),
                    lpMatch());
        }

        if (themeGroup) {
            // الثيم الحالي لهذا الوضع
            card.addView(oneLine(text("الثيم", 15, ink, true)), lpMatch());
            LinearLayout themeRow = new LinearLayout(this);
            themeRow.setOrientation(LinearLayout.HORIZONTAL);
            themeRow.setLayoutDirection(layoutDir());
            themeRow.setPaddingRelative(dp(2), dp(2), dp(12), dp(2));
            int currentTheme = UiPrefs.theme(this, dark);
            for (int i = 0; i < BackgroundLogic.THEME_COUNT; i++) {
                final int theme = i;
                Button b = choiceButton(BackgroundLogic.THEME_NAMES_AR[i], i == currentTheme);
                // زر الثيم يعرض ألوان الثيم نفسه (سطحه وحبره وحدّه)
                // كعيّنة حية قبل الاختيار؛ المختار بحدّ تمييز أسمك.
                BackgroundLogic.Palette swatch =
                        BackgroundLogic.palette(i, i == BackgroundLogic.THEME_OLED || dark);
                b.setTextColor(swatch.ink);
                b.setBackground(
                        roundedBorder(
                                swatch.surface,
                                i == currentTheme ? swatch.teal : swatch.border,
                                DisplayLogic.RADIUS_CONTROL,
                                i == currentTheme ? 2 : 1));
                b.setTextSize(13 * UiPrefs.fontScale(this));
                b.setMinWidth(
                        dp(
                                DisplayLogic.chipMinWidthDp(
                                        BackgroundLogic.THEME_NAMES_AR[i], effectiveFontScale())));
                b.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                // OLED أسود حقيقي: اختياره يفعّل الوضع الليلي
                                if (theme == BackgroundLogic.THEME_OLED
                                        && !AppPrefs.isDark(SettingsSectionActivity.this)) {
                                    AppPrefs.setDark(SettingsSectionActivity.this, true);
                                    UiPrefs.setTheme(SettingsSectionActivity.this, true, theme);
                                } else {
                                    UiPrefs.setTheme(SettingsSectionActivity.this, dark, theme);
                                }
                                applyThemeBundle(theme);
                                recreate();
                            }
                        });
                LinearLayout.LayoutParams blp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.setMarginStart(dp(4));
                blp.setMarginEnd(dp(4));
                themeRow.addView(b, blp);
            }
            card.addView(horizontalScrollRow(themeRow, 0), lpMatchTop(6));
        }

        if (backgroundGroup) {
            // معاينة الخلفية الحالية مع التعتيم ونص عربي فوقها
            card.addView(oneLine(text("الخلفية", 15, ink, true)), lpMatchTop(14));
            FrameLayout preview = new FrameLayout(this);
            preview.setLayoutDirection(layoutDir());
            ProceduralBackground previewBg = new ProceduralBackground(this);
            int kind = UiPrefs.backgroundKind(this);
            previewBg.configure(
                    kind,
                    kind == BackgroundLogic.BG_NONE
                            ? BackgroundLogic.STRENGTH_NONE
                            : BackgroundLogic.STRENGTH_FULL,
                    UiPrefs.scrimPct(this),
                    kind == BackgroundLogic.BG_NONE ? surfaceAlt : bg,
                    dark);
            preview.addView(
                    previewBg,
                    new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
            TextView previewText = text("مهامي — معاينة الخلفية والتعتيم", 16, ink, true);
            previewText.setGravity(Gravity.CENTER);
            previewText.setPadding(dp(12), dp(12), dp(12), dp(12));
            FrameLayout.LayoutParams previewTextLp =
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT);
            preview.addView(previewText, previewTextLp);
            preview.setBackground(
                    roundedBorder(
                            android.graphics.Color.TRANSPARENT, border, DisplayLogic.RADIUS_CARD));
            card.addView(preview, lpMatchTop(8));

            // مصغّرات المشاهد المدمجة + الصورة المخصصة إن وُجدت
            LinearLayout tiles = new LinearLayout(this);
            tiles.setOrientation(LinearLayout.HORIZONTAL);
            tiles.setLayoutDirection(layoutDir());
            tiles.setPaddingRelative(dp(2), dp(2), dp(12), dp(2));
            for (int i = 0; i < BackgroundLogic.BG_COUNT; i++) {
                if (i == BackgroundLogic.BG_CUSTOM && !UiPrefs.hasCustomBackground(this)) continue;
                tiles.addView(backgroundTile(i, kind == i));
            }
            card.addView(horizontalScrollRow(tiles, 0), lpMatchTop(8));

            // منزلق التعتيم + التعتيم الناعم الإضافي (6.8-beta،
            // يُضبط أيضاً من قسم الخلفية في شاشة التركيز نفسها)
            card.addView(scrimSlider(), lpMatchTop(10));
            card.addView(softDimSlider(), lpMatchTop(6));

            // الشاشات التي تظهر عليها الخلفية
            card.addView(oneLine(text("إظهار الخلفية على", 15, ink, true)), lpMatchTop(12));
            String[] screenNames = {
                "التركيز (كاملة)",
                "مهامي (خفيفة)",
                "تنظيم (خفيفة)",
                "الإحصائيات (خفيفة)",
                "المساعد (خفيفة)"
            };
            for (int screen = 0; screen < screenNames.length; screen++) {
                final int screenId = screen;
                CheckBox box =
                        checkRow(screenNames[screen], UiPrefs.backgroundOnScreen(this, screenId));
                box.setOnCheckedChangeListener(
                        new CompoundButton.OnCheckedChangeListener() {
                            @Override
                            public void onCheckedChanged(CompoundButton b, boolean checked) {
                                UiPrefs.setBackgroundOnScreen(
                                        SettingsSectionActivity.this, screenId, checked);
                            }
                        });
                card.addView(box, lpMatch());
            }

            // صورة مخصصة من الجهاز عبر SAF
            card.addView(oneLine(text("صورة مخصصة", 15, ink, true)), lpMatchTop(12));
            card.addView(
                    infoNote(
                            "صورة مخصصة",
                            "تُنسخ لملفات التطبيق الخاصة.",
                            "تُنسخ الصورة إلى ملفات التطبيق الخاصة (حتى 8MB) وتُعرض بنفس التعتيم،"
                                + " بلا أي صلاحية تخزين عامة ولا تخرج من جهازك."),
                    lpMatchTop(4));
            boolean hasCustom = UiPrefs.hasCustomBackground(this);
            Button pick =
                    secondaryButton(
                            hasCustom ? "استبدال الصورة المخصصة" : "اختيار صورة من الجهاز", teal);
            pick.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            intent.addCategory(Intent.CATEGORY_OPENABLE);
                            intent.setType("image/*");
                            try {
                                startActivityForResult(intent, REQUEST_CUSTOM_BG);
                            } catch (ActivityNotFoundException e) {
                                toast("لا يوجد تطبيق لاختيار الصور على هذا الجهاز");
                            }
                        }
                    });
            card.addView(pick, lpMatchTop(8));
            if (hasCustom) {
                Button delete = secondaryButton("حذف الصورة المخصصة", red);
                delete.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                UiPrefs.deleteCustomBackground(SettingsSectionActivity.this);
                                toast("حُذفت الصورة المخصصة");
                                recreate();
                            }
                        });
                card.addView(delete, lpMatchTop(8));
            }
        }

        if (cardsGroup || fontGroup) {
            // طرق عرض الشاشات (تُختار أيضاً من داخل كل شاشة)
            card.addView(
                    oneLine(text(cardsGroup ? "طرق العرض" : "حجم خط المحادثة", 15, ink, true)),
                    lpMatch());
        }
        if (cardsGroup) {
            card.addView(
                    viewModeButton(
                            "طريقة عرض المهام",
                            BackgroundLogic.TASKS_VIEW_NAMES_AR,
                            UiPrefs.tasksView(this),
                            new ViewModeChoice() {
                                @Override
                                public void onChosen(int index) {
                                    UiPrefs.setTasksView(SettingsSectionActivity.this, index);
                                }
                            }),
                    lpMatchTop(6));
            card.addView(
                    viewModeButton(
                            "طريقة عرض تنظيم",
                            BackgroundLogic.ORG_VIEW_NAMES_AR,
                            UiPrefs.organizeView(this),
                            new ViewModeChoice() {
                                @Override
                                public void onChosen(int index) {
                                    UiPrefs.setOrganizeView(SettingsSectionActivity.this, index);
                                }
                            }),
                    lpMatchTop(8));
            card.addView(
                    viewModeButton(
                            "كثافة بطاقات تنظيم",
                            new String[] {"مدمجة", "متوسطة", "مريحة"},
                            UiPrefs.organizeDensity(this),
                            new ViewModeChoice() {
                                @Override
                                public void onChosen(int index) {
                                    UiPrefs.setOrganizeDensity(SettingsSectionActivity.this, index);
                                }
                            }),
                    lpMatchTop(8));
            card.addView(
                    viewModeButton(
                            "طريقة عرض الإحصائيات",
                            BackgroundLogic.STATS_VIEW_NAMES_AR,
                            UiPrefs.statsView(this),
                            new ViewModeChoice() {
                                @Override
                                public void onChosen(int index) {
                                    UiPrefs.setStatsView(SettingsSectionActivity.this, index);
                                }
                            }),
                    lpMatchTop(8));
            card.addView(
                    viewModeButton(
                            "طريقة عرض المحادثة",
                            BackgroundLogic.CHAT_VIEW_NAMES_AR,
                            UiPrefs.chatView(this),
                            new ViewModeChoice() {
                                @Override
                                public void onChosen(int index) {
                                    UiPrefs.setChatView(SettingsSectionActivity.this, index);
                                }
                            }),
                    lpMatchTop(8));
        }
        if (fontGroup) {
            final int[] fontPcts = {85, 100, 115, 130};
            int fontIndex = 1;
            for (int i = 0; i < fontPcts.length; i++) {
                if (fontPcts[i] == UiPrefs.chatFontPct(this)) fontIndex = i;
            }
            card.addView(
                    viewModeButton(
                            "حجم خط المحادثة",
                            new String[] {
                                "خط محادثة صغير",
                                "خط محادثة افتراضي",
                                "خط محادثة كبير",
                                "خط محادثة أكبر"
                            },
                            fontIndex,
                            new ViewModeChoice() {
                                @Override
                                public void onChosen(int index) {
                                    UiPrefs.setChatFontPct(
                                            SettingsSectionActivity.this, fontPcts[index]);
                                }
                            }),
                    lpMatchTop(8));
        }

        column.addView(card, lpMatchTop(8));
    }

    /** مصغّرة مشهد خلفية قابلة للضغط مع تسميتها. */
    private View backgroundTile(final int kind, boolean selected) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setLayoutDirection(layoutDir());
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(6), dp(6), dp(6), dp(6));
        tile.setBackground(
                roundedBorder(surface, selected ? teal : border, 12, selected ? 3 : 1));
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
                        UiPrefs.setBackgroundKind(SettingsSectionActivity.this, kind);
                        recreate();
                    }
                });
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(dp(100), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(dp(4));
        tile.setLayoutParams(lp);
        return tile;
    }

    /** منزلق شفافية التعتيم فوق الخلفية (تباين الخط). */
    private View scrimSlider() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        final int value = UiPrefs.scrimPct(this);
        final TextView caption =
                oneLine(text(I18n.tf(this, "تعتيم الخلفية: %s٪", value), 14, ink, false));
        wrap.addView(caption, lpMatch());
        SeekBar bar = new SeekBar(this);
        bar.setLayoutDirection(layoutDir());
        styleSeekBar(bar);
        bar.setMax(BackgroundLogic.SCRIM_MAX_PCT - BackgroundLogic.SCRIM_MIN_PCT);
        bar.setProgress(value - BackgroundLogic.SCRIM_MIN_PCT);
        bar.setContentDescription(t("تعتيم الخلفية"));
        final int[] current = {value};
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                        current[0] = BackgroundLogic.SCRIM_MIN_PCT + progress;
                        caption.setText(
                                I18n.tf(
                                        SettingsSectionActivity.this,
                                        "تعتيم الخلفية: %s٪",
                                        current[0]));
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar b) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar b) {
                        UiPrefs.setScrimPct(SettingsSectionActivity.this, current[0]);
                        recreate();
                    }
                });
        wrap.addView(bar, lpMatch());
        wrap.addView(
                infoNote(
                        "التعتيم",
                        "تعتيم أعلى = خط أوضح وخلفية أخفت.",
                        "تعتيم أعلى = خط أوضح وخلفية أخفت. الطبقة الخفيفة على مهامي/تنظيم/إحصائيات"
                            + " تُعتَّم أكثر تلقائياً من خلفية التركيز الكاملة."),
                lpMatch());
        return wrap;
    }

    /** منزلق التعتيم الناعم الإضافي فوق الخلفية (6.8-beta). */
    private View softDimSlider() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        final int value = AppPrefs.focusSoftDimPct(this);
        final TextView caption =
                oneLine(
                        text(
                                I18n.tf(this, "تعتيم ناعم إضافي: %s٪", String.valueOf(value)),
                                14,
                                ink,
                                false));
        wrap.addView(caption, lpMatch());
        SeekBar bar = new SeekBar(this);
        bar.setLayoutDirection(layoutDir());
        styleSeekBar(bar);
        bar.setMax(BackgroundLogic.SOFT_DIM_MAX_PCT - BackgroundLogic.SOFT_DIM_MIN_PCT);
        bar.setProgress(value - BackgroundLogic.SOFT_DIM_MIN_PCT);
        bar.setMinHeight(dp(48));
        bar.setContentDescription(t("تعتيم ناعم إضافي"));
        final int[] current = {value};
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                        current[0] = BackgroundLogic.SOFT_DIM_MIN_PCT + progress;
                        caption.setText(
                                I18n.tf(
                                        SettingsSectionActivity.this,
                                        "تعتيم ناعم إضافي: %s٪",
                                        String.valueOf(current[0])));
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar b) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar b) {
                        AppPrefs.setFocusSoftDimPct(SettingsSectionActivity.this, current[0]);
                        recreate();
                    }
                });
        wrap.addView(bar, lpMatch());
        wrap.addView(
                infoNote(
                        "التعتيم الناعم",
                        "طبقة وضبابية خفيفة لقراءة أوضح.",
                        "طبقة وضبابية خفيفة فوق المشهد لقراءة أوضح؛ صفر يعني بلا تعتيم ناعم."),
                lpMatch());
        return wrap;
    }

    private Button viewModeButton(
            final String titleAr,
            final String[] labelsAr,
            final int current,
            final ViewModeChoice choice) {
        final Button b =
                secondaryButton(
                        I18n.tf(
                                this,
                                "%s: %s ▾",
                                t(titleAr),
                                t(labelsAr[Math.max(0, Math.min(labelsAr.length - 1, current))])),
                        teal);
        // الاختيار الحالي حيّ حتى يصحّ ✓ في الحوار عند إعادة
        // فتحه دون إعادة بناء الشاشة؛ التسمية تُحدَّث في مكانها.
        final int[] selected = {current};
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showViewModeDialog(
                                titleAr,
                                labelsAr,
                                selected[0],
                                new ViewModeChoice() {
                                    @Override
                                    public void onChosen(int index) {
                                        selected[0] = index;
                                        b.setText(
                                                I18n.tf(
                                                        SettingsSectionActivity.this,
                                                        "%s: %s ▾",
                                                        t(titleAr),
                                                        t(
                                                                labelsAr[
                                                                        Math.max(
                                                                                0,
                                                                                Math.min(
                                                                                        labelsAr.length
                                                                                                - 1,
                                                                                        index))])));
                                        choice.onChosen(index);
                                    }
                                });
                    }
                });
        return b;
    }

    // ---------- قائمة مجموعات المظهر وصفحة التناسق ----------

    /**
     * قائمة المظهر والواجهة: سبعة صفوف تنقّل بحسب النوع بملخص قيمة حالية وسهم ينعكس مع الاتجاه، بلا
     * منزلقات ولا مفاتيح هنا — التحكمات كلها في صفحاتها الداخلية. المعاينة المثبتة أعلى القائمة
     * تعكس المظهر الحالي.
     */
    private void buildAppearanceHub(LinearLayout column) {
        column.addView(
                infoNote(
                        "المظهر والواجهة",
                        "كل نوع تعديل في صفحته المستقلة.",
                        "اختر نوع التعديل: كل نوع صفحته المستقلة بملخص قيمته الحالية، والمعاينة"
                            + " الثابتة أعلى الصفحة تعكس اختيارك أثناء التمرير."),
                lpMatchTop(4));
        LinearLayout card = card();
        card.setPadding(dp(6), dp(6), dp(6), dp(6));
        SettingsInventoryLogic.AppearanceGroup[] groups = SettingsInventoryLogic.appearanceGroups();
        for (int i = 0; i < groups.length; i++) {
            if (i > 0) card.addView(divider(), lpMatch());
            card.addView(appearanceGroupRow(groups[i]), lpMatch());
        }
        column.addView(card, lpMatchTop(10));
    }

    /** صف مجموعة مظهر: أيقونة وعنوان وملخص حالي وسهم فتح. */
    private View appearanceGroupRow(final SettingsInventoryLogic.AppearanceGroup group) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setMinimumHeight(dp(SettingsInventoryLogic.HUB_ROW_MIN_HEIGHT_DP));
        row.setClickable(true);
        row.setFocusable(true);
        String summary = appearanceGroupSummary(group.id);
        row.setContentDescription(t(group.titleKeyAr) + (summary.isEmpty() ? "" : "، " + summary));

        TextView icon = new TextView(this);
        icon.setText(group.icon);
        icon.setTextSize(20);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CONTROL));
        row.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(layoutDir());
        texts.addView(oneLine(text(group.titleKeyAr, 16, ink, true)), lpMatch());
        if (!summary.isEmpty()) {
            TextView summaryView = oneLine(rawText(summary, 13, muted, false));
            texts.addView(summaryView, lpMatchTop(3));
        }
        LinearLayout.LayoutParams textsLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.setMarginStart(dp(12));
        textsLp.setMarginEnd(dp(8));
        row.addView(texts, textsLp);

        TextView chevron = new TextView(this);
        chevron.setText(SettingsInventoryLogic.chevron(rtl()));
        chevron.setTextSize(22);
        chevron.setTextColor(muted);
        chevron.setGravity(Gravity.CENTER);
        chevron.setMinimumWidth(dp(SettingsInventoryLogic.MIN_TOUCH_DP));
        chevron.setMinimumHeight(dp(SettingsInventoryLogic.MIN_TOUCH_DP));
        row.addView(chevron, lpWrap());

        row.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startActivity(
                                appearanceGroupIntent(SettingsSectionActivity.this, group.id));
                    }
                });
        return row;
    }

    /** ملخص القيمة الحالية بجانب كل مجموعة مظهر. */
    private String appearanceGroupSummary(String groupId) {
        DisplayLogic.Settings d = display();
        if (SettingsInventoryLogic.GROUP_THEME.equals(groupId)) {
            return t(dark ? "الوضع الليلي" : "الوضع النهاري")
                    + " • "
                    + t(BackgroundLogic.THEME_NAMES_AR[UiPrefs.theme(this, dark)])
                    + " • "
                    + t(UiPrefs.accentNames()[UiPrefs.accent(this, dark)]);
        }
        if (SettingsInventoryLogic.GROUP_FONT.equals(groupId)) {
            String[] directions = {"حسب اللغة", "عربي RTL", "English LTR"};
            return I18n.nativeName(AppPrefs.language(this))
                    + " • "
                    + Math.round(d.fontScale * 100)
                    + "%"
                    + " • "
                    + t(directions[Math.max(0, Math.min(2, d.direction))]);
        }
        if (SettingsInventoryLogic.GROUP_BACKGROUND.equals(groupId)) {
            return t(BackgroundLogic.BG_NAMES_AR[UiPrefs.backgroundKind(this)])
                    + " • "
                    + I18n.tf(this, "تعتيم الخلفية: %s٪", UiPrefs.scrimPct(this));
        }
        if (SettingsInventoryLogic.GROUP_TRANSITIONS.equals(groupId)) {
            return t(TransitionLogic.STYLE_LABEL_KEYS[UiPrefs.transitionStyle(this)])
                    + " • "
                    + t(TransitionLogic.SPEED_LABEL_KEYS[UiPrefs.transitionSpeed(this)]);
        }
        if (SettingsInventoryLogic.GROUP_CARDS.equals(groupId)) {
            String[] densities = {"مدمجة", "متوسطة", "مريحة"};
            return t(densities[Math.max(0, Math.min(2, d.density))])
                    + " • "
                    + t(BackgroundLogic.TASKS_VIEW_NAMES_AR[UiPrefs.tasksView(this)]);
        }
        if (SettingsInventoryLogic.GROUP_BAR.equals(groupId)) {
            String[] sizes = {"صغيرة", "عادية", "كبيرة"};
            return t(d.fabVisible ? "إظهار زر الإضافة العائم" : "زر الإضافة العائم مخفي")
                    + " • "
                    + t(
                            d.navLabels
                                    ? "إظهار تسميات القائمة السفلية"
                                    : "إخفاء تسميات القائمة السفلية")
                    + " • "
                    + t(sizes[Math.max(0, Math.min(2, d.navSize))]);
        }
        if (SettingsInventoryLogic.GROUP_HARMONY.equals(groupId)) {
            String summary = t("تناسق تلقائي") + " • " + t("إعادة الشكل الأصلي");
            if (SettingsAppearanceLogic.hasUndo(this)) {
                summary += " • " + t("تراجع متاح");
            }
            return summary;
        }
        return "";
    }

    /**
     * رابط قسم شريط التنقل من صفحة الشريط والتنقل: تسميات القائمة السفلية وحجمها وهوامش الحواف تبقى
     * في قسمها القائم بمعاينته، لا تُنسخ هنا.
     */
    private void buildBarNavLink(LinearLayout column) {
        LinearLayout card = card();
        card.addView(
                infoNote(
                        "شريط التنقل",
                        "في قسم شريط التنقل.",
                        "تسميات القائمة السفلية وحجمها وهوامش حواف النظام في قسم شريط التنقل."),
                lpMatch());
        card.addView(sectionLinkButton("شريط التنقل", SettingsInventoryLogic.NAV), lpMatchTop(10));
        column.addView(card, lpMatchTop(10));
    }

    /**
     * تناسق واستعادة: تناسق تلقائي بضغطة، وإعادة الشكل الأصلي بتأكيد صريح، وتراجع واحد محفوظ لما
     * قبل أيٍّ منهما (يظهر مفعّلاً متى وُجدت لقطة صالحة). لا مساس بمهام أو مفاتيح أو لغة أو أيقونات
     * مختارة أبداً (SettingsAppearanceLogic).
     */
    private void buildHarmonyRestore(LinearLayout column) {
        column.addView(compactSection("تناسق واستعادة"));
        LinearLayout card = card();
        card.addView(
                infoNote(
                        "تناسق واستعادة",
                        "تناسق تلقائي أو إعادة الشكل الأصلي، مع تراجع.",
                        "التناسق التلقائي يضبط الخط والكثافة والزوايا والتباعد والهوامش لقيم"
                            + " متناسقة آمنة بضغطة واحدة، دون تغيير الثيم أو الخلفية أو الانتقالات."
                            + " إعادة الشكل الأصلي تعيد المظهر الافتراضي كاملاً دون مساس بمهامك أو"
                            + " مفاتيحك أو لغتك أو أيقوناتك المختارة. بعد أيٍّ منهما يمكنك التراجع"
                            + " من هذه الصفحة."),
                lpMatch());

        Button harmony = oneLine(primaryButton("تناسق تلقائي"));
        harmony.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        SettingsAppearanceLogic.applyHarmony(SettingsSectionActivity.this);
                        refreshInsets();
                        toast("طُبّق التناسق التلقائي — يمكنك التراجع من هذه الصفحة");
                        // تحديث في المكان: معاينة مثبتة وزر تراجع
                        // مفعّل وموضع تمرير ثابت بلا قفز.
                        rebuild();
                    }
                });
        card.addView(harmony, lpMatchTop(12));

        Button restore = oneLine(secondaryButton("إعادة الشكل الأصلي", amber));
        restore.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showRestoreOriginalDialog();
                    }
                });
        card.addView(restore, lpMatchTop(10));

        boolean hasUndo = SettingsAppearanceLogic.hasUndo(this);
        Button undo = oneLine(secondaryButton("تراجع عن آخر تغيير مظهر", teal));
        undo.setEnabled(hasUndo);
        undo.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        if (SettingsAppearanceLogic.undo(SettingsSectionActivity.this)) {
                            toast("تراجعت عن آخر تغيير مظهر");
                            // قد يعود وضع ليلي/ثيم/خلفية سابق:
                            // إعادة إنشاء كاملة كتغيير الثيم نفسه،
                            // وموضع التمرير محفوظ بمفتاح الصفحة.
                            recreate();
                        }
                    }
                });
        card.addView(undo, lpMatchTop(10));
        if (!hasUndo) {
            TextView undoNote = text("لا يوجد تغيير مظهر للتراجع عنه بعد.", 12.5f, muted, false);
            undoNote.setLineSpacing(0, 1.3f);
            card.addView(undoNote, lpMatchTop(8));
        }

        column.addView(card, lpMatchTop(8));
    }

    /** تأكيد إعادة الشكل الأصلي قبل أي تغيير. */
    private void showRestoreOriginalDialog() {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("إعادة الشكل الأصلي"))
                .setMessage(
                        t(
                                "سيعود المظهر كاملاً للافتراضي الأصلي: الوضع الليلي والثيم والألوان"
                                    + " والخط والخلفية والتعتيم والانتقالات والبطاقات وطرق العرض"
                                    + " والشريط والتنقل. لن تتغيّر مهامك ولا مفاتيحك ولا لغتك ولا"
                                    + " أيقونات تصنيفاتك المختارة، ولن تُحذف صورتك المخصصة بل تُخفى"
                                    + " فقط. يمكنك التراجع بعدها من هذه الصفحة."))
                .setPositiveButton(
                        t("إعادة الشكل الأصلي"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                SettingsAppearanceLogic.applyOriginal(SettingsSectionActivity.this);
                                toast("عاد الشكل الأصلي — يمكنك التراجع من هذه الصفحة");
                                recreate();
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    // ---------- عام ----------

    private void buildGeneral(LinearLayout column) {
        column.addView(compactSection("عام"));
        LinearLayout card = card();

        CheckBox hapticsBox = checkRow("الاهتزاز اللمسي عند اللمس", AppPrefs.haptics(this));
        hapticsBox.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        AppPrefs.setHaptics(SettingsSectionActivity.this, checked);
                        if (checked) haptic(b);
                    }
                });
        card.addView(hapticsBox, lpMatch());

        int sort = AppPrefs.sortMode(this);
        if (sort < 0 || sort >= SORT_LABELS.length) sort = TaskDb.SORT_SMART;
        final Button sortBtn =
                oneLine(
                        secondaryButton(
                                I18n.tf(this, "الفرز الافتراضي للمهام: %s", t(SORT_LABELS[sort])),
                                teal));
        sortBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showSortDialog(sortBtn);
                    }
                });
        card.addView(sortBtn, lpMatchTop(8));

        column.addView(card, lpMatchTop(8));
    }

    // ---------- 6.2-beta: التذكير الدقيق الاختياري ----------

    private void buildReminders(LinearLayout column) {
        column.addView(compactSection("التذكيرات"));
        LinearLayout card = card();

        final boolean enabled = ReminderScheduler.isExactEnabled(this);
        final int state = ReminderScheduler.exactState(this);
        CheckBox exactBox = checkRow("تذكير دقيق بالساعة", enabled);
        exactBox.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        haptic(b);
                        // الحفظ يعيد جدولة كل التذكيرات بالمسار الجديد.
                        ReminderScheduler.setExactEnabled(SettingsSectionActivity.this, checked);
                        lastExactReminderState =
                                ReminderScheduler.exactState(SettingsSectionActivity.this);
                        if (!checked) {
                            toast("أُوقف التذكير الدقيق — التذكيرات غير دقيقة كالمعتاد");
                            rebuild();
                        } else if (ReminderScheduler.needsExactPermission(
                                SettingsSectionActivity.this)) {
                            // مفعّل بلا إذن: نشرح ونعرض فتح إعدادات
                            // النظام بفعل المستخدم، ولا طلب صامت.
                            showExactPermissionDialog();
                        } else {
                            toast("فُعّل التذكير الدقيق — ترنّ التذكيرات في ساعتها المضبوطة");
                            rebuild();
                        }
                    }
                });
        card.addView(exactBox, lpMatch());

        card.addView(
                infoNote(
                        "التذكير الدقيق",
                        "يرنّ في وقته المضبوط تماماً.",
                        ReminderLogic.EXPLANATION),
                lpMatchTop(4));

        // الحالة الفعلية لا الاختيار فقط: مفعّل بلا إذن = غير دقيق.
        int statusColor =
                state == ReminderLogic.STATE_EXACT_ACTIVE
                        ? teal
                        : state == ReminderLogic.STATE_ENABLED_NO_PERMISSION ? amber : ink;
        card.addView(
                statusNote(
                        "التذكير الدقيق",
                        state == ReminderLogic.STATE_EXACT_ACTIVE
                                ? "التذكير الدقيق مفعّل ✓"
                                : state == ReminderLogic.STATE_ENABLED_NO_PERMISSION
                                        ? "التذكير الدقيق بلا إذن"
                                        : "التذكير الدقيق متوقف",
                        ReminderScheduler.exactStatusText(this),
                        statusColor),
                lpMatchTop(8));

        if (ReminderScheduler.needsExactPermission(this)) {
            Button grant = oneLine(secondaryButton("منح الإذن من إعدادات النظام", amber));
            grant.setContentDescription(t("منح إذن التذكير الدقيق من إعدادات النظام"));
            grant.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            openExactAlarmSettings();
                        }
                    });
            card.addView(grant, lpMatchTop(8));
        }

        // ---- 0.6.25: تنبيه مبكر + تكرار + ساعات هدوء ----
        // كل تغيير يُحفظ ويعيد الجدولة فوراً ويُحدَّث في مكانه
        // (تسمية الزر فقط) فلا يقفز موضع التمرير أبداً.
        card.addView(
                infoNote(
                        "التنبيه المبكر",
                        "تنبيه إضافي قبل الموعد، لا بديل عنه.",
                        "التنبيه المبكر إضافة لا بديل: يرنّ تنبيه إضافي قبل "
                                + "الموعد بالمدة المختارة، ويبقى تذكير الموعد "
                                + "نفسه في وقته. هذا الافتراضي العام، ويمكن "
                                + "تغييره لكل مهمة من محرّرها."),
                lpMatchTop(12));
        String[] advanceLabels = new String[ReminderTimingLogic.ADVANCE_VALUES.length];
        for (int i = 0; i < advanceLabels.length; i++) {
            advanceLabels[i] =
                    ReminderTimingLogic.advanceLabelAr(ReminderTimingLogic.ADVANCE_VALUES[i]);
        }
        card.addView(
                reminderChoiceButton(
                        "التنبيه المبكر الافتراضي",
                        advanceLabels,
                        ReminderTimingLogic.indexOf(
                                ReminderTimingLogic.ADVANCE_VALUES,
                                ReminderTimingStore.defaultAdvanceMinutes(this),
                                0),
                        new ViewModeChoice() {
                            @Override
                            public void onChosen(int index) {
                                ReminderTimingStore.setDefaultAdvanceMinutes(
                                        SettingsSectionActivity.this,
                                        ReminderTimingLogic.ADVANCE_VALUES[index]);
                                ReminderScheduler.rescheduleAll(SettingsSectionActivity.this);
                            }
                        }),
                lpMatchTop(8));

        card.addView(
                infoNote(
                        "تكرار التذكير",
                        "يتكرر إن لم تستجب، حتى حد أقصى.",
                        "إن لم تستجب لتذكير الموعد يتكرر التنبيه بالفاصل "
                                + "المختار حتى الحد الأقصى ثم يتوقف نهائياً. "
                                + "يتوقف فوراً عند إكمال المهمة أو غفوتها أو "
                                + "فتحها، ولا يتوقف بمجرد مسح الإشعار."),
                lpMatchTop(12));
        String[] repeatLabels = new String[ReminderTimingLogic.REPEAT_INTERVAL_VALUES.length];
        for (int i = 0; i < repeatLabels.length; i++) {
            repeatLabels[i] =
                    ReminderTimingLogic.repeatIntervalLabelAr(
                            ReminderTimingLogic.REPEAT_INTERVAL_VALUES[i]);
        }
        card.addView(
                reminderChoiceButton(
                        "تكرار التذكير إن لم تستجب",
                        repeatLabels,
                        ReminderTimingLogic.indexOf(
                                ReminderTimingLogic.REPEAT_INTERVAL_VALUES,
                                ReminderTimingStore.repeatIntervalMinutes(this),
                                0),
                        new ViewModeChoice() {
                            @Override
                            public void onChosen(int index) {
                                ReminderTimingStore.setRepeatIntervalMinutes(
                                        SettingsSectionActivity.this,
                                        ReminderTimingLogic.REPEAT_INTERVAL_VALUES[index]);
                                ReminderScheduler.rescheduleAll(SettingsSectionActivity.this);
                            }
                        }),
                lpMatchTop(8));
        String[] repeatMaxLabels = {
            "مرة إضافية واحدة", "3 مرات إضافية",
            "5 مرات إضافية", "10 مرات إضافية"
        };
        card.addView(
                reminderChoiceButton(
                        "أقصى مرات التكرار",
                        repeatMaxLabels,
                        ReminderTimingLogic.indexOf(
                                ReminderTimingLogic.REPEAT_MAX_VALUES,
                                ReminderTimingStore.repeatMaxCount(this),
                                1),
                        new ViewModeChoice() {
                            @Override
                            public void onChosen(int index) {
                                ReminderTimingStore.setRepeatMaxCount(
                                        SettingsSectionActivity.this,
                                        ReminderTimingLogic.REPEAT_MAX_VALUES[index]);
                                ReminderScheduler.rescheduleAll(SettingsSectionActivity.this);
                            }
                        }),
                lpMatchTop(8));

        CheckBox quietBox = checkRow("ساعات هدوء", ReminderTimingStore.quietEnabled(this));
        quietBox.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        haptic(b);
                        ReminderTimingStore.setQuietEnabled(SettingsSectionActivity.this, checked);
                        ReminderScheduler.rescheduleAll(SettingsSectionActivity.this);
                    }
                });
        card.addView(quietBox, lpMatchTop(12));
        card.addView(
                infoNote(
                        "ساعات الهدوء",
                        "لا إزعاج إلا للمهام العالية الأولوية.",
                        "أثناء ساعات الهدوء لا تُزعج التذكيرات إلا للمهام "
                                + "العالية الأولوية، فهي تنبّه طبيعياً دائماً. "
                                + "لبقية المهام اختر التأجيل لنهاية الهدوء أو "
                                + "إشعاراً صامتاً فوراً بلا صوت ولا اهتزاز. "
                                + "التذكير المتكرر يتوقف مؤقتاً أثناء الهدوء "
                                + "ويستأنف بعدها دون أن تُحسب مراته. يمكن أن "
                                + "تعبر الساعات منتصف الليل، وتساوي البداية "
                                + "والنهاية يعني لا هدوء."),
                lpMatchTop(4));
        card.addView(quietTimeButton(true), lpMatchTop(8));
        card.addView(quietTimeButton(false), lpMatchTop(8));
        String[] quietModeLabels = {"تأجيل لنهاية الهدوء", "إشعار صامت فوراً"};
        card.addView(
                reminderChoiceButton(
                        "أثناء الهدوء (غير العالية)",
                        quietModeLabels,
                        ReminderTimingStore.quietMode(this),
                        new ViewModeChoice() {
                            @Override
                            public void onChosen(int index) {
                                ReminderTimingStore.setQuietMode(
                                        SettingsSectionActivity.this, index);
                                ReminderScheduler.rescheduleAll(SettingsSectionActivity.this);
                            }
                        }),
                lpMatchTop(8));

        // ---- 0.6.25: نغمة التذكير ومستوى صوتها واهتزازها ----
        // تحديث في المكان كله (أزرار اختيار ومنزلق) بلا إعادة
        // بناء الشاشة، فلا يقفز موضع التمرير عند أي لمس.
        card.addView(
                infoNote(
                        "نغمة التذكير",
                        "نغمة خفيفة لكل تذكيرات المهام.",
                        "اختر نغمة خفيفة لكل تذكيرات المهام من نغمات "
                                + "التطبيق الحقيقية أو صوت إشعارات النظام أو "
                                + "صامتاً، مع معاينة عند الاختيار. التطبيق "
                                + "يشغّل النغمة بنفسه بمستوى الصوت المختار "
                                + "ويحترم الوضع الصامت ووضع الاهتزاز و«عدم "
                                + "الإزعاج»؛ المعاينة تُسمع حتى في الصامت "
                                + "لتسمع اختيارك. أندرويد يدير قناة "
                                + "الإشعارات بعد إنشائها: أهميتها وإخفاؤها "
                                + "من شاشة القفل وتجاوزها «عدم الإزعاج» "
                                + "تُعدَّل من إعدادات النظام ← إشعارات "
                                + "«مهامي» ← تذكيرات المهام، ولا يغيّرها "
                                + "التطبيق بعد إنشائها."),
                lpMatchTop(12));
        card.addView(
                reminderChoiceButton(
                        "نغمة التذكير",
                        ReminderSoundLogic.TONE_NAMES_AR,
                        ReminderAlert.tone(this),
                        new ViewModeChoice() {
                            @Override
                            public void onChosen(int index) {
                                if (index == ReminderSoundLogic.TONE_CUSTOM
                                        && !CustomSoundStore.hasCustom(
                                                SettingsSectionActivity.this,
                                                CustomSoundLogic.SLOT_NOTIFICATION)) {
                                    pickCustomSound(CustomSoundLogic.SLOT_NOTIFICATION);
                                    rebuild();
                                    return;
                                }
                                ReminderAlert.setTone(SettingsSectionActivity.this, index);
                                refreshSoundPreview();
                                ReminderAlert.preview(SettingsSectionActivity.this);
                                rebuild();
                            }
                        }),
                lpMatchTop(8));

        final TextView volumeCaption =
                oneLine(
                        text(
                                I18n.labelledUnitValue(
                                        this,
                                        "مستوى صوت نغمة التذكير",
                                        ReminderAlert.volume(this),
                                        "%"),
                                14,
                                ink,
                                false));
        card.addView(volumeCaption, lpMatchTop(8));
        SeekBar volumeBar = new SeekBar(this);
        volumeBar.setLayoutDirection(layoutDir());
        styleSeekBar(volumeBar);
        volumeBar.setMax(100);
        volumeBar.setProgress(ReminderAlert.volume(this));
        volumeBar.setContentDescription(t("مستوى صوت نغمة التذكير"));
        volumeBar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                        if (!fromUser) return;
                        ReminderAlert.setVolume(SettingsSectionActivity.this, progress);
                        volumeCaption.setText(
                                I18n.labelledUnitValue(
                                        SettingsSectionActivity.this,
                                        "مستوى صوت نغمة التذكير",
                                        progress,
                                        "%"));
                        refreshSoundPreview();
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar b) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar b) {
                        ReminderAlert.preview(SettingsSectionActivity.this);
                    }
                });
        card.addView(volumeBar, lpMatch());

        card.addView(
                reminderChoiceButton(
                        "اهتزاز التذكير",
                        ReminderSoundLogic.VIBRATE_NAMES_AR,
                        ReminderAlert.vibrate(this),
                        new ViewModeChoice() {
                            @Override
                            public void onChosen(int index) {
                                ReminderAlert.setVibrate(SettingsSectionActivity.this, index);
                                ReminderAlert.previewVibration(SettingsSectionActivity.this, index);
                            }
                        }),
                lpMatchTop(8));

        // ---- 0.6.33: صوت إشعار مخصص من الجهاز ----
        card.addView(CustomSoundUi.buildNotificationSection(this, customSoundHost()), lpMatch());

        card.addView(
                infoNote(
                        "غفوة التذكير",
                        "تؤجل التنبيه فقط، لا الموعد الأصلي.",
                        "الغفوة من إشعار التذكير: 10 دقائق أو ساعة، ومن "
                                + "قائمة المهمة داخل التطبيق أيضاً غداً "
                                + "صباحاً (8:00). الغفوة تؤجل التنبيه فقط "
                                + "ولا تغيّر موعد التذكير الأصلي ولا تكرار "
                                + "المهمة، وهي على هذا الجهاز فقط."),
                lpMatchTop(8));

        column.addView(card, lpMatchTop(8));
    }

    /**
     * زر اختيار توقيت تذكير (0.6.25): حوار اختيار واحد مترجم، والتسمية تُحدَّث في مكانها دون إعادة
     * بناء الشاشة فلا يقفز التمرير. العنوان والتسميات مفاتيح عربية لـ I18n.
     */
    /** مضيف واجهة الأصوات المخصصة في هذه الشاشة. */
    private CustomSoundUi.Host customSoundHost() {
        return new CustomSoundUi.Host() {
            @Override
            public void pickCustomSound(int slot) {
                SettingsSectionActivity.this.pickCustomSound(slot);
            }

            @Override
            public void refreshCustomSoundUi() {
                refreshSoundPreview();
                rebuild();
            }
        };
    }

    /** بطاقة صوت حركة الثواني في قسم الأصوات والتنبيهات. */
    private void buildTickSounds(LinearLayout column) {
        column.addView(compactSection("صوت حركة الثواني"));
        LinearLayout card = card();
        card.addView(CustomSoundUi.buildTickSection(this, customSoundHost()), lpMatch());
        column.addView(card, lpMatchTop(8));
    }

    /** اختيار صوت مخصص قصير من الجهاز عبر SAF. */
    private void pickCustomSound(int slot) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        try {
            startActivityForResult(
                    intent,
                    slot == CustomSoundLogic.SLOT_NOTIFICATION
                            ? REQUEST_NOTIFICATION_SOUND
                            : REQUEST_TICK_SOUND);
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد تطبيق لاختيار الملفات على هذا الجهاز");
        }
    }

    private Button reminderChoiceButton(
            final String titleAr,
            final String[] labelsAr,
            int current,
            final ViewModeChoice choice) {
        final int[] selected = {Math.max(0, Math.min(labelsAr.length - 1, current))};
        final Button b =
                oneLine(
                        secondaryButton(
                                I18n.tf(this, "%s: %s", t(titleAr), t(labelsAr[selected[0]])),
                                teal));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showViewModeDialog(
                                titleAr,
                                labelsAr,
                                selected[0],
                                new ViewModeChoice() {
                                    @Override
                                    public void onChosen(int index) {
                                        selected[0] = index;
                                        b.setText(
                                                I18n.tf(
                                                        SettingsSectionActivity.this,
                                                        "%s: %s",
                                                        t(titleAr),
                                                        t(labelsAr[index])));
                                        choice.onChosen(index);
                                    }
                                });
                    }
                });
        return b;
    }

    /** زر بداية/نهاية ساعات الهدوء بمنتقي وقت، تحديث في المكان. */
    private Button quietTimeButton(final boolean start) {
        int minute =
                start
                        ? ReminderTimingStore.quietStartMinute(this)
                        : ReminderTimingStore.quietEndMinute(this);
        final String titleAr = start ? "بداية الهدوء" : "نهاية الهدوء";
        final Button b =
                oneLine(
                        secondaryButton(
                                I18n.tf(this, "%s: %s", t(titleAr), formatMinuteOfDay(minute)),
                                teal));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        int current =
                                start
                                        ? ReminderTimingStore.quietStartMinute(
                                                SettingsSectionActivity.this)
                                        : ReminderTimingStore.quietEndMinute(
                                                SettingsSectionActivity.this);
                        new android.app.TimePickerDialog(
                                        SettingsSectionActivity.this,
                                        dialogTheme(),
                                        new android.app.TimePickerDialog.OnTimeSetListener() {
                                            @Override
                                            public void onTimeSet(
                                                    android.widget.TimePicker view, int h, int m) {
                                                if (start) {
                                                    ReminderTimingStore.setQuietStartMinute(
                                                            SettingsSectionActivity.this,
                                                            h * 60 + m);
                                                } else {
                                                    ReminderTimingStore.setQuietEndMinute(
                                                            SettingsSectionActivity.this,
                                                            h * 60 + m);
                                                }
                                                ReminderScheduler.rescheduleAll(
                                                        SettingsSectionActivity.this);
                                                b.setText(
                                                        I18n.tf(
                                                                SettingsSectionActivity.this,
                                                                "%s: %s",
                                                                t(titleAr),
                                                                formatMinuteOfDay(h * 60 + m)));
                                            }
                                        },
                                        current / 60,
                                        current % 60,
                                        true)
                                .show();
                    }
                });
        return b;
    }

    private static String formatMinuteOfDay(int minute) {
        return String.format(java.util.Locale.US, "%02d:%02d", minute / 60, minute % 60);
    }

    /** شرح الإذن قبل فتح إعدادات النظام؛ «ليس الآن» يبقي غير الدقيق. */
    private void showExactPermissionDialog() {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("إذن التذكير الدقيق"))
                .setMessage(t(ReminderLogic.PERMISSION_EXPLANATION))
                .setPositiveButton(
                        t("فتح إعدادات النظام"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                openExactAlarmSettings();
                            }
                        })
                .setNegativeButton(
                        t("ليس الآن"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                toast(
                                        "بقي التذكير غير دقيق — يمكنك منح الإذن لاحقاً من قسم"
                                            + " التذكيرات");
                                rebuild();
                            }
                        })
                .setOnCancelListener(
                        new DialogInterface.OnCancelListener() {
                            @Override
                            public void onCancel(DialogInterface d) {
                                rebuild();
                            }
                        })
                .show();
    }

    /**
     * فتح صفحة إذن المنبّهات الدقيقة لحزمتنا (بضغطة المستخدم فقط). بعض واجهات الشركات قد لا تعرض
     * الصفحة مباشرة: نرجع لصفحة التطبيق في الإعدادات، وإن تعذّر كل شيء أخبرنا المستخدم بصدق أن
     * التذكير ما زال غير دقيق بدل ادعاء نجاح.
     */
    private void openExactAlarmSettings() {
        try {
            startActivity(ReminderScheduler.exactAlarmSettingsIntent(this));
            return;
        } catch (ActivityNotFoundException | SecurityException e) {
            // جرّب صفحة التطبيق العامة أدناه
        }
        try {
            Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            details.setData(Uri.parse("package:" + getPackageName()));
            startActivity(details);
            toast("ابحث في صفحة التطبيق عن «المنبّهات والتذكيرات» واسمح بها للتذكير الدقيق");
        } catch (ActivityNotFoundException | SecurityException e) {
            toast("تعذّر فتح إعدادات النظام على هذا الجهاز — التذكير يعمل غير دقيق حالياً");
            rebuild();
        }
    }

    // ---------- 5.0: سمة/خط/خطة يومية/سجل أعطال ----------

    /**
     * الوقت والتاريخ: خطة صباحية ومراجعة مسائية بوقتيهما (نُقلت من «التخصيص والخطة اليومية»)،
     * وروابط تخصيص الساعة القائمة بمعاينتها الثابتة، ومؤقّت التركيز، وساعات الهدوء في قسم الأصوات
     * والتنبيهات.
     */
    private void buildDateTime(LinearLayout column) {
        column.addView(compactSection("التخصيص والخطة اليومية"));
        LinearLayout card = card();

        LinearLayout morningRow =
                checkRowWithInfo(
                        "إشعار خطة صباحية",
                        "إشعار خطة صباحية (محلياً من مهامك)",
                        UiPrefs.morningEnabled(this));
        CheckBox morningBox = (CheckBox) morningRow.getTag();
        morningBox.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        UiPrefs.setMorningEnabled(SettingsSectionActivity.this, checked);
                        DailyReview.reschedule(SettingsSectionActivity.this);
                    }
                });
        card.addView(morningRow, lpMatchTop(8));
        final Button morningTime =
                oneLine(
                        secondaryButton(
                                I18n.tf(
                                        this,
                                        "وقت الخطة الصباحية: %s",
                                        String.format(
                                                java.util.Locale.US,
                                                "%02d:%02d",
                                                UiPrefs.morningHour(this),
                                                UiPrefs.morningMinute(this))),
                                teal));
        morningTime.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new android.app.TimePickerDialog(
                                        SettingsSectionActivity.this,
                                        dialogTheme(),
                                        new android.app.TimePickerDialog.OnTimeSetListener() {
                                            @Override
                                            public void onTimeSet(
                                                    android.widget.TimePicker view, int h, int m) {
                                                UiPrefs.setMorningTime(
                                                        SettingsSectionActivity.this, h, m);
                                                DailyReview.reschedule(
                                                        SettingsSectionActivity.this);
                                                morningTime.setText(
                                                        I18n.tf(
                                                                SettingsSectionActivity.this,
                                                                "وقت الخطة الصباحية: %s",
                                                                String.format(
                                                                        java.util.Locale.US,
                                                                        "%02d:%02d",
                                                                        h,
                                                                        m)));
                                            }
                                        },
                                        UiPrefs.morningHour(SettingsSectionActivity.this),
                                        UiPrefs.morningMinute(SettingsSectionActivity.this),
                                        true)
                                .show();
                    }
                });
        card.addView(morningTime, lpMatchTop(6));

        LinearLayout eveningRow =
                checkRowWithInfo(
                        "إشعار مراجعة مسائية",
                        "إشعار مراجعة مسائية (محلياً من مهامك)",
                        UiPrefs.eveningEnabled(this));
        CheckBox eveningBox = (CheckBox) eveningRow.getTag();
        eveningBox.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        UiPrefs.setEveningEnabled(SettingsSectionActivity.this, checked);
                        DailyReview.reschedule(SettingsSectionActivity.this);
                    }
                });
        card.addView(eveningRow, lpMatchTop(8));
        final Button eveningTime =
                oneLine(
                        secondaryButton(
                                I18n.tf(
                                        this,
                                        "وقت المراجعة المسائية: %s",
                                        String.format(
                                                java.util.Locale.US,
                                                "%02d:%02d",
                                                UiPrefs.eveningHour(this),
                                                UiPrefs.eveningMinute(this))),
                                teal));
        eveningTime.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new android.app.TimePickerDialog(
                                        SettingsSectionActivity.this,
                                        dialogTheme(),
                                        new android.app.TimePickerDialog.OnTimeSetListener() {
                                            @Override
                                            public void onTimeSet(
                                                    android.widget.TimePicker view, int h, int m) {
                                                UiPrefs.setEveningTime(
                                                        SettingsSectionActivity.this, h, m);
                                                DailyReview.reschedule(
                                                        SettingsSectionActivity.this);
                                                eveningTime.setText(
                                                        I18n.tf(
                                                                SettingsSectionActivity.this,
                                                                "وقت المراجعة المسائية: %s",
                                                                String.format(
                                                                        java.util.Locale.US,
                                                                        "%02d:%02d",
                                                                        h,
                                                                        m)));
                                            }
                                        },
                                        UiPrefs.eveningHour(SettingsSectionActivity.this),
                                        UiPrefs.eveningMinute(SettingsSectionActivity.this),
                                        true)
                                .show();
                    }
                });
        card.addView(eveningTime, lpMatchTop(6));

        column.addView(card, lpMatchTop(8));

        column.addView(compactSection("الساعة والمؤقّت"));
        LinearLayout links = card();
        links.addView(activityLinkButton("تخصيص الساعة", ClockCustomizeActivity.class), lpMatch());
        links.addView(
                activityLinkButton("مؤقّت التركيز والبومودورو", FocusActivity.class),
                lpMatchTop(8));
        links.addView(
                sectionLinkButton("ساعات هدوء", SettingsInventoryLogic.SOUNDS), lpMatchTop(8));
        column.addView(links, lpMatchTop(8));
    }

    /** عادات ومشاريع وسجل الأعطال في قسم «عام». */
    private void buildProductivityCrash(LinearLayout column) {
        column.addView(compactSection("التخصيص والخطة اليومية"));
        LinearLayout card = card();

        Button productivity = oneLine(secondaryButton("عادات ومشاريع وخطة اليوم", indigo));
        productivity.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent intent = new Intent();
                        intent.setClassName(
                                SettingsSectionActivity.this,
                                "io.github.asaso.mahami.ProductivityActivity");
                        startActivity(intent);
                    }
                });
        card.addView(productivity, lpMatchTop(10));

        LinearLayout crashRow =
                checkRowWithInfo(
                        "سجل أعطال محلي",
                        "سجل أعطال محلي (اختياري، لا يُرسل لأحد)",
                        UiPrefs.crashLogEnabled(this));
        CheckBox crashBox = (CheckBox) crashRow.getTag();
        crashBox.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        UiPrefs.setCrashLogEnabled(SettingsSectionActivity.this, checked);
                        if (checked) CrashLog.install(SettingsSectionActivity.this);
                    }
                });
        card.addView(crashRow, lpMatchTop(10));
        card.addView(
                infoNote(
                        "سجل الأعطال",
                        "محلي على جهازك، لا يُرسل لأحد.",
                        "يُحفظ السجل على جهازك فقط ولا يُرسل تلقائياً لأي جهة أبداً؛ مشاركته يدوية"
                            + " منك فقط. تُحجب أنماط تشبه مفاتيح API والرموز، لكن راجعه بنفسك قبل"
                            + " مشاركته."),
                lpMatch());
        String crashText = CrashLog.read(this);
        if (!crashText.isEmpty()) {
            Button shareCrash = oneLine(secondaryButton("مشاركة سجل الأعطال", amber));
            shareCrash.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Intent send = new Intent(Intent.ACTION_SEND);
                            send.setType("text/plain");
                            send.putExtra(
                                    Intent.EXTRA_TEXT, CrashLog.read(SettingsSectionActivity.this));
                            startActivity(Intent.createChooser(send, "مشاركة سجل الأعطال"));
                        }
                    });
            card.addView(shareCrash, lpMatchTop(6));
            Button clearCrash = oneLine(secondaryButton("مسح سجل الأعطال", red));
            clearCrash.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            CrashLog.clear(SettingsSectionActivity.this);
                            rebuild();
                        }
                    });
            card.addView(clearCrash, lpMatchTop(6));
        }

        column.addView(card, lpMatchTop(8));
    }

    private void showSortDialog(final Button sortBtn) {
        final int current = AppPrefs.sortMode(this);
        String[] items = new String[SORT_LABELS.length];
        for (int i = 0; i < SORT_LABELS.length; i++) {
            items[i] = (i == current ? "✓ " : "") + t(SORT_LABELS[i]);
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("الفرز الافتراضي"))
                .setItems(
                        items,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                AppPrefs.setSortMode(SettingsSectionActivity.this, which);
                                sortBtn.setText(
                                        I18n.tf(
                                                SettingsSectionActivity.this,
                                                "الفرز الافتراضي للمهام: %s",
                                                t(SORT_LABELS[which])));
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    // ---------- قفل التطبيق ----------

    private void buildLock(LinearLayout column) {
        column.addView(compactSection("قفل التطبيق"));
        LinearLayout card = card();
        final boolean enabled = AppPrefs.lockEnabled(this);

        TextView status =
                oneLine(
                        text(
                                enabled
                                        ? "الحالة: القفل مفعّل برقم سري (PIN)"
                                        : "الحالة: القفل غير مفعّل",
                                15,
                                enabled ? teal : ink,
                                true));
        card.addView(status, lpMatch());
        card.addView(
                infoNote(
                        "قفل التطبيق",
                        "برقم سري يُحفظ تجزئة مملّحة فقط.",
                        "يُطلب الرقم عند فتح التطبيق وبعد مهلة الخلفية. يُحفظ على الجهاز تجزئة"
                            + " مملّحة فقط — لا الرقم نفسه، ولا يدخل المزامنة أو النسخة الاحتياطية"
                            + " أبداً. إن نسيته فلا استرجاع: الحل حذف بيانات التطبيق (مهام Drive"
                            + " تبقى)."),
                lpMatchTop(6));

        if (!enabled) {
            Button enable = primaryButton("تفعيل القفل برقم سري");
            enable.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            promptNewPin(false);
                        }
                    });
            card.addView(enable, lpMatchTop(10));
        } else {
            Button change = secondaryButton("تغيير الرقم السري", teal);
            change.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            promptCurrentPin(
                                    "تغيير الرقم السري",
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            promptNewPin(true);
                                        }
                                    });
                        }
                    });
            card.addView(change, lpMatchTop(10));

            Button disable = secondaryButton("تعطيل القفل", red);
            disable.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            promptCurrentPin(
                                    "تعطيل القفل",
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            AppPrefs.clearLock(SettingsSectionActivity.this);
                                            toast("عُطّل قفل التطبيق");
                                            rebuild();
                                        }
                                    });
                        }
                    });
            card.addView(disable, lpMatchTop(8));

            int timeout = AppPrefs.lockTimeoutSeconds(this);
            String timeoutLabel =
                    timeout == 0 ? "فوراً" : timeout <= 60 ? "بعد دقيقة" : "بعد 5 دقائق";
            final Button timeoutBtn =
                    oneLine(
                            secondaryButton(
                                    I18n.tf(this, "مهلة القفل عند الخروج: %s", t(timeoutLabel)),
                                    teal));
            timeoutBtn.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showTimeoutDialog(timeoutBtn);
                        }
                    });
            card.addView(timeoutBtn, lpMatchTop(8));

            boolean biometricAvailable = LockActivity.biometricAvailable(this);
            CheckBox biometricBox =
                    checkRow(
                            "البصمة / الوجه لفتح القفل",
                            AppPrefs.lockBiometric(this) && biometricAvailable);
            biometricBox.setOnCheckedChangeListener(
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton b, boolean checked) {
                            if (checked
                                    && !LockActivity.biometricAvailable(
                                            SettingsSectionActivity.this)) {
                                b.setChecked(false);
                                toast(
                                        "البصمة/الوجه غير متاحة على هذا الجهاز (تحتاج أندرويد 9+"
                                            + " وبصمة مسجّلة) — يبقى الرقم السري");
                                return;
                            }
                            AppPrefs.setLockBiometric(SettingsSectionActivity.this, checked);
                        }
                    });
            card.addView(biometricBox, lpMatchTop(6));
            if (!biometricAvailable) {
                card.addView(
                        text(
                                "البصمة/الوجه غير متاحة حالياً على هذا الجهاز؛ الفتح بالرقم السري"
                                    + " فقط.",
                                12.5f,
                                muted,
                                false),
                        lpMatch());
            }

            // إخفاء العناوين انتقل لقسم الودجت (0.6.26)؛
            // رابط هنا حتى لا يضيع مكانه المعتاد بجانب القفل.
            card.addView(
                    sectionLinkButton(
                            "إخفاء عناوين المهام في الودجت والإشعارات",
                            SettingsInventoryLogic.WIDGET),
                    lpMatchTop(8));
        }
        column.addView(card, lpMatchTop(8));
    }

    private void showTimeoutDialog(final Button timeoutBtn) {
        final int[] values = {0, 60, 300};
        final String[] labels = {"فوراً عند الخروج", "بعد دقيقة", "بعد 5 دقائق"};
        int current = AppPrefs.lockTimeoutSeconds(this);
        String[] items = new String[labels.length];
        for (int i = 0; i < labels.length; i++) {
            items[i] = (values[i] == current ? "✓ " : "") + t(labels[i]);
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(t("مهلة القفل"))
                .setItems(
                        items,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                AppPrefs.setLockTimeoutSeconds(
                                        SettingsSectionActivity.this, values[which]);
                                timeoutBtn.setText(
                                        I18n.tf(
                                                SettingsSectionActivity.this,
                                                "مهلة القفل عند الخروج: %s",
                                                t(
                                                        values[which] == 0
                                                                ? "فوراً"
                                                                : values[which] <= 60
                                                                        ? "بعد دقيقة"
                                                                        : "بعد 5 دقائق")));
                            }
                        })
                .setNegativeButton(t("إلغاء"), null)
                .show();
    }

    /** حقل PIN رقمي مخفي داخل حوار. */
    private EditText pinField(String hint) {
        EditText field = inputField(hint, false, true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        field.setGravity(Gravity.CENTER);
        field.setTextSize(18);
        return field;
    }

    private LinearLayout dialogWrap(EditText field) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(16), dp(4), dp(16), dp(0));
        wrap.addView(field, lpMatch());
        return wrap;
    }

    private void promptCurrentPin(final String title, final Runnable onVerified) {
        final EditText field = pinField("الرقم السري الحالي");
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t(title))
                        .setMessage(t("أدخل الرقم السري الحالي للتأكيد"))
                        .setView(dialogWrap(field))
                        .setPositiveButton(
                                t("تأكيد"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        final String pin = field.getText().toString().trim();
                                        final String salt =
                                                AppPrefs.lockSalt(SettingsSectionActivity.this);
                                        final String hash =
                                                AppPrefs.lockHash(SettingsSectionActivity.this);
                                        new Thread(
                                                        new Runnable() {
                                                            @Override
                                                            public void run() {
                                                                final boolean ok =
                                                                        PinLogic.verify(
                                                                                pin, salt, hash);
                                                                runOnUiThread(
                                                                        new Runnable() {
                                                                            @Override
                                                                            public void run() {
                                                                                if (ok)
                                                                                    onVerified
                                                                                            .run();
                                                                                else
                                                                                    toast(
                                                                                            "الرقم"
                                                                                                + " الحالي"
                                                                                                + " غير صحيح"
                                                                                                + " — لم"
                                                                                                + " يتغيّر"
                                                                                                + " شيء");
                                                                            }
                                                                        });
                                                            }
                                                        })
                                                .start();
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    /** إدخال رقم جديد ثم تأكيده مرة ثانية قبل الحفظ. */
    private void promptNewPin(final boolean isChange) {
        final EditText field = pinField("رقم سري جديد (4-8 أرقام)");
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t(isChange ? "الرقم السري الجديد" : "تفعيل قفل التطبيق"))
                        .setMessage(
                                t(
                                        "اختر رقماً من 4 إلى 8 أرقام. تذكّره جيداً: لا استرجاع له"
                                            + " إن نسيته."))
                        .setView(dialogWrap(field))
                        .setPositiveButton(
                                t("التالي"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        String pin = field.getText().toString().trim();
                                        if (!PinLogic.isValidPin(pin)) {
                                            toast("الرقم يجب أن يكون من 4 إلى 8 أرقام");
                                            return;
                                        }
                                        promptConfirmPin(pin, isChange);
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    private void promptConfirmPin(final String firstPin, final boolean isChange) {
        final EditText field = pinField("أعد إدخال الرقم للتأكيد");
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("تأكيد الرقم السري"))
                        .setMessage(t("أدخل الرقم نفسه مرة ثانية"))
                        .setView(dialogWrap(field))
                        .setPositiveButton(
                                t("حفظ"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        String second = field.getText().toString().trim();
                                        if (!firstPin.equals(second)) {
                                            toast(
                                                    "الرقمان غير متطابقين — لم يُحفظ شيء، حاول"
                                                        + " مجدداً");
                                            return;
                                        }
                                        new Thread(
                                                        new Runnable() {
                                                            @Override
                                                            public void run() {
                                                                final PinLogic.PinRecord record =
                                                                        PinLogic.create(firstPin);
                                                                runOnUiThread(
                                                                        new Runnable() {
                                                                            @Override
                                                                            public void run() {
                                                                                AppPrefs.setLock(
                                                                                        SettingsSectionActivity
                                                                                                .this,
                                                                                        record.saltB64,
                                                                                        record.hashB64);
                                                                                // لا نقفل على
                                                                                // المستخدم فور
                                                                                // التفعيل.
                                                                                BaseActivity
                                                                                        .markUnlocked();
                                                                                toast(
                                                                                        isChange
                                                                                                ? "حُدّث"
                                                                                                      + " الرقم"
                                                                                                      + " السري"
                                                                                                : "فُعّل"
                                                                                                      + " قفل التطبيق");
                                                                                rebuild();
                                                                            }
                                                                        });
                                                            }
                                                        })
                                                .start();
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }

    // ---------- مزامنة ونسخ احتياطي ----------

    /**
     * الربط والتكاملات الخارجية (0.6.31): خمسة صفوف فقط، كل صف يفتح صفحته المستقلة في SyncActivity
     * بعقد integration_page (drive/google/microsoft/bridge/ languages) مع ملخص حالة حي تحته. كل
     * خيار قائم (ملف Drive ومزامنة وفرض وفك وهوية وسجل ونسخ تلقائي وبدائل، Google/Microsoft
     * ودوريتهما، الجسر، حزم اللغات) تحت صفحته كما في جرد الإعدادات — لا تلميحات قسم ولا تمرير طويل
     * هنا.
     */
    private void buildIntegrations(LinearLayout column) {
        column.addView(compactSection("الربط والتكاملات الخارجية"));
        LinearLayout card = card();
        card.setPadding(dp(6), dp(6), dp(6), dp(6));

        boolean linked = SyncManager.isLinked(this);
        card.addView(
                integrationRow(
                        "Google Drive",
                        linked
                                ? I18n.tf(
                                        this,
                                        "المزامنة: مربوطة — %s",
                                        SyncManager.linkedFileName(this))
                                : t("المزامنة: غير مربوطة بعد"),
                        SettingsInventoryLogic.PAGE_DRIVE),
                lpMatch());
        card.addView(divider(), lpMatch());
        card.addView(
                integrationRow(
                        "Google Tasks",
                        firstLine(
                                ExternalSyncManager.statusTextAr(
                                        this, ExternalSyncLogic.PROVIDER_GOOGLE)),
                        SettingsInventoryLogic.PAGE_GOOGLE),
                lpMatch());
        card.addView(divider(), lpMatch());
        card.addView(
                integrationRow(
                        "Microsoft To Do",
                        firstLine(
                                ExternalSyncManager.statusTextAr(
                                        this, ExternalSyncLogic.PROVIDER_MICROSOFT)),
                        SettingsInventoryLogic.PAGE_MICROSOFT),
                lpMatch());
        card.addView(divider(), lpMatch());
        card.addView(
                integrationRow(
                        "جسر تطبيقات المهام (JSON/CSV/Markdown)",
                        "JSON • CSV • Markdown",
                        SettingsInventoryLogic.PAGE_BRIDGE),
                lpMatch());
        card.addView(divider(), lpMatch());
        card.addView(
                integrationRow(
                        "حزم اللغات",
                        languageDisplayLine(AppPrefs.languageMode(this)),
                        SettingsInventoryLogic.PAGE_LANGUAGES),
                lpMatch());

        column.addView(card, lpMatchTop(8));
    }

    /** أول سطر من نص حالة متعدد الأسطر لملخص صف واحد. */
    private String firstLine(String status) {
        if (status == null) return "";
        int split = status.indexOf('\n');
        return split < 0 ? status : status.substring(0, split);
    }

    /**
     * صف تكامل: عنوان واضح وملخص حالة صغير تحته وسهم فتح ينعكس مع الاتجاه، بارتفاع لمس كافٍ ونص
     * يُقصّ بـ… بلا كسر كلمات. الضغط يفتح صفحة SyncActivity المستقلة بعقد integration_page.
     */
    private View integrationRow(String titleKeyAr, String summary, final String page) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setMinimumHeight(dp(SettingsInventoryLogic.HUB_ROW_MIN_HEIGHT_DP));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(
                t(titleKeyAr) + (summary == null || summary.isEmpty() ? "" : "، " + summary));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(layoutDir());
        texts.addView(oneLine(text(titleKeyAr, 16, ink, true)), lpMatch());
        if (summary != null && !summary.isEmpty()) {
            TextView summaryView = oneLine(rawText(summary, 13, muted, false));
            texts.addView(summaryView, lpMatchTop(3));
        }
        row.addView(
                texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(this);
        chevron.setText(SettingsInventoryLogic.chevron(rtl()));
        chevron.setTextSize(22);
        chevron.setTextColor(muted);
        chevron.setGravity(Gravity.CENTER);
        chevron.setMinimumWidth(dp(SettingsInventoryLogic.MIN_TOUCH_DP));
        chevron.setMinimumHeight(dp(SettingsInventoryLogic.MIN_TOUCH_DP));
        LinearLayout.LayoutParams chevronLp = lpWrap();
        chevronLp.setMarginStart(dp(8));
        row.addView(chevron, chevronLp);

        row.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startActivity(integrationIntent(SettingsSectionActivity.this, page));
                    }
                });
        return row;
    }

    /** نسخة احتياطية يدوية في قسم «عام» بنفس منطقها. */
    private void buildBackup(LinearLayout column) {
        column.addView(compactSection("نسخة احتياطية"));
        LinearLayout card = card();

        card.addView(oneLine(text("نسخة احتياطية", 15, ink, true)), lpMatchTop(12));
        card.addView(
                infoNote(
                        "نسخة احتياطية",
                        "ملف JSON تختار مكانه بنفسك.",
                        "ملف JSON تختار مكانه بنفسك: مهامك كاملة وإعدادات غير حساسة"
                            + " (مظهر/لغة/فرز/بومودورو/حظر). أبداً لا يحوي مفاتيح API ولا رقم القفل"
                            + " ولا رابط المزامنة. عند الاستيراد تختار الدمج أو الاستبدال."),
                lpMatchTop(4));

        Button exportBtn = secondaryButton("تصدير نسخة احتياطية", indigo);
        exportBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        BackupManager.launchExport(
                                SettingsSectionActivity.this, REQUEST_BACKUP_EXPORT);
                    }
                });
        card.addView(exportBtn, lpMatchTop(8));

        Button importBtn = secondaryButton("استيراد نسخة احتياطية", indigo);
        importBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        BackupManager.launchImport(
                                SettingsSectionActivity.this, REQUEST_BACKUP_IMPORT);
                    }
                });
        card.addView(importBtn, lpMatchTop(8));

        Button healthBtn = secondaryButton("فحص سلامة البيانات", teal);
        healthBtn.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String report;
                        try {
                            report = BackupManager.healthCheck(SettingsSectionActivity.this);
                        } catch (Exception e) {
                            report = "✗ تعذّر الفحص: " + e.getMessage();
                        }
                        showInfoDialog("فحص سلامة البيانات", report);
                    }
                });
        card.addView(healthBtn, lpMatchTop(8));

        column.addView(card, lpMatchTop(8));
    }

    // ---------- مساعدة ----------

    private void buildHelp(LinearLayout column) {
        column.addView(compactSection("مساعدة وحول"));
        LinearLayout card = card();

        Button wizard = secondaryButton("معالج الإعداد", teal);
        wizard.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent intent =
                                new Intent(SettingsSectionActivity.this, OnboardingActivity.class);
                        intent.putExtra("reopen", true);
                        startActivity(intent);
                    }
                });
        card.addView(wizard, lpMatch());

        Button help = secondaryButton("مساعدة وحول", teal);
        help.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsSectionActivity.this, HelpActivity.class));
                    }
                });
        card.addView(help, lpMatchTop(8));

        column.addView(card, lpMatchTop(8));
    }

    // ---------- روابط أقسام/صفحات قائمة ----------

    /** زر فتح قسم إعدادات آخر بسهم ينعكس مع الاتجاه. */
    private Button sectionLinkButton(String titleAr, final String sectionId) {
        Button b =
                oneLine(
                        secondaryButton(
                                t(titleAr) + "  " + SettingsInventoryLogic.chevron(rtl()), teal));
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setContentDescription(t(titleAr));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startActivity(sectionIntent(SettingsSectionActivity.this, sectionId));
                    }
                });
        return b;
    }

    /** زر فتح صفحة مظهر داخلية بعينها بسهم ينعكس مع الاتجاه. */
    private Button appearanceGroupLinkButton(String titleAr, final String groupId) {
        Button b =
                oneLine(
                        secondaryButton(
                                t(titleAr) + "  " + SettingsInventoryLogic.chevron(rtl()), teal));
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setContentDescription(t(titleAr));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startActivity(appearanceGroupIntent(SettingsSectionActivity.this, groupId));
                    }
                });
        return b;
    }

    /** زر فتح صفحة تكامل مستقلة في SyncActivity بسهم. */
    private Button integrationLinkButton(String titleAr, final String page) {
        Button b =
                oneLine(
                        secondaryButton(
                                t(titleAr) + "  " + SettingsInventoryLogic.chevron(rtl()), teal));
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setContentDescription(t(titleAr));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startActivity(integrationIntent(SettingsSectionActivity.this, page));
                    }
                });
        return b;
    }

    /** زر فتح صفحة قائمة (ساعة/تركيز/مساعد/حظر...) بسهم. */
    private Button activityLinkButton(String titleAr, final Class<?> target) {
        Button b =
                oneLine(
                        secondaryButton(
                                t(titleAr) + "  " + SettingsInventoryLogic.chevron(rtl()), teal));
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setContentDescription(t(titleAr));
        b.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        startActivity(new Intent(SettingsSectionActivity.this, target));
                    }
                });
        return b;
    }

    // ---------- الودجت ----------

    /**
     * الودجت: معاينة مثبتة أعلى الصفحة، إخفاء عناوين المهام (نُقل من بطاقة قفل التطبيق بنفس الحفظ)،
     * تحديث فوري، وإرشاد الإضافة من الشاشة الرئيسية.
     */
    private void buildWidget(LinearLayout column) {
        column.addView(compactSection("الودجت"));
        LinearLayout card = card();

        CheckBox hideBox =
                checkRow(
                        "إخفاء عناوين المهام في الودجت والإشعارات",
                        AppPrefs.hideTitlesWhenLocked(this));
        hideBox.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        AppPrefs.setHideTitlesWhenLocked(SettingsSectionActivity.this, checked);
                        TaskActions.refreshSystem(SettingsSectionActivity.this);
                        // المعاينة المثبتة تعكس الحالة فوراً
                        rebuild();
                    }
                });
        card.addView(hideBox, lpMatch());
        card.addView(
                infoNote(
                        "إخفاء العناوين",
                        "يعرض الودجت والإشعارات «مهمة» دون العنوان.",
                        "عند التفعيل يعرض الودجت والإشعارات «مهمة» دون العنوان، حتى لا تظهر مهامك"
                            + " على شاشة القفل."),
                lpMatch());
        if (!AppPrefs.lockEnabled(this)) {
            card.addView(
                    infoNote(
                            "إخفاء العناوين",
                            "القفل غير مفعّل حالياً.",
                            "قفل التطبيق غير مفعّل حالياً؛ يبقى اختيار الإخفاء محفوظاً ويعمل متى"
                                + " فعّلت القفل من قسم «عام»."),
                    lpMatchTop(6));
        }

        Button refresh = oneLine(secondaryButton("تحديث الودجت الآن", teal));
        refresh.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        TasksWidgetProvider.refreshAll(SettingsSectionActivity.this);
                        toast("حُدّث الودجت");
                    }
                });
        card.addView(refresh, lpMatchTop(10));

        card.addView(
                infoNote(
                        "إضافة الودجت",
                        "من الشاشة الرئيسية لهاتفك.",
                        "إضافة الودجت إلى الشاشة الرئيسية: اضغط مطوّلاً على مكان فارغ في شاشة هاتفك"
                            + " الرئيسية، اختر «الودجت»، ثم «مهامي». يعرض أول خمس مهام مفتوحة مع زر"
                            + " إكمال وأزرار إضافة وصوت وتركيز، ويتبع لغة التطبيق ومظهره."),
                lpMatchTop(10));

        column.addView(card, lpMatchTop(8));
    }

    /** أصوات خلفية التركيز في شاشة التركيز القائمة. */
    private void buildFocusSoundsLink(LinearLayout column) {
        column.addView(compactSection("أصوات خلفية التركيز"));
        LinearLayout card = card();
        card.addView(activityLinkButton("أصوات خلفية التركيز", FocusActivity.class), lpMatch());
        column.addView(card, lpMatchTop(8));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 7310) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            try {
                java.io.File dir = new java.io.File(getFilesDir(), "fonts");
                dir.mkdirs();
                String name = "section_" + pendingFontSection + ".ttf";
                java.io.File out = new java.io.File(dir, name);
                try (java.io.InputStream in = getContentResolver().openInputStream(data.getData());
                        java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    long total = 0;
                    while ((read = in.read(buffer)) > 0) {
                        total += read;
                        if (total > 20L * 1024 * 1024) throw new java.io.IOException("big");
                        fos.write(buffer, 0, read);
                    }
                }
                // التحقق أنه خط صالح قبل التفعيل
                android.graphics.Typeface.createFromFile(out);
                UiPrefs.setFontFile(this, pendingFontSection, name);
                toast("طُبّق الخط الخارجي");
                recreate();
            } catch (Exception e) {
                toast("ملف خط غير صالح");
            }
            return;
        }
        if (requestCode == REQUEST_TICK_SOUND || requestCode == REQUEST_NOTIFICATION_SOUND) {
            final int slot =
                    requestCode == REQUEST_NOTIFICATION_SOUND
                            ? CustomSoundLogic.SLOT_NOTIFICATION
                            : CustomSoundLogic.SLOT_TICK;
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                toast("أُلغي الاختيار — لم يتغيّر شيء");
                rebuild();
                return;
            }
            final Uri uri = data.getData();
            toast("جارٍ نسخ الصوت…");
            new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    final int result =
                                            CustomSoundStore.importCustom(
                                                    SettingsSectionActivity.this, slot, uri);
                                    runOnUiThread(
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    toast(
                                                            CustomSoundUi.importResultMessageAr(
                                                                    slot, result));
                                                    if (result == CustomSoundLogic.IMPORT_OK) {
                                                        if (slot
                                                                == CustomSoundLogic
                                                                        .SLOT_NOTIFICATION) {
                                                            ReminderAlert.previewCustom(
                                                                    SettingsSectionActivity.this);
                                                        } else {
                                                            TickSoundService.previewTick(
                                                                    SettingsSectionActivity.this);
                                                        }
                                                    }
                                                    refreshSoundPreview();
                                                    rebuild();
                                                }
                                            });
                                }
                            })
                    .start();
            return;
        }
        if (requestCode == REQUEST_CUSTOM_BG) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                toast("أُلغي الاختيار — لم يتغيّر شيء");
                return;
            }
            final Uri uri = data.getData();
            toast("جارٍ نسخ الصورة…");
            new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    final int result =
                                            ProceduralBackground.copyCustomImage(
                                                    SettingsSectionActivity.this, uri);
                                    runOnUiThread(
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    if (result == ProceduralBackground.COPY_OK) {
                                                        UiPrefs.setBackgroundKind(
                                                                SettingsSectionActivity.this,
                                                                BackgroundLogic.BG_CUSTOM);
                                                        toast("حُفظت الصورة المخصصة وطُبّقت");
                                                        recreate();
                                                        return;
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
        if (requestCode != REQUEST_BACKUP_EXPORT && requestCode != REQUEST_BACKUP_IMPORT) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            toast("أُلغي الاختيار — لم يتغيّر شيء");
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
                            toast(message);
                        }
                    });
        } else {
            BackupManager.readAndPreviewAsync(
                    this,
                    uri,
                    new Runnable() {
                        @Override
                        public void run() {
                            // نسخة مستوردة قد تغيّر اللغة/الاتجاه: إعادة
                            // تهيئة كاملة بدل إعادة ملء باتجاه قديم.
                            if (!recreateForLanguageIfStale()) rebuild();
                        }
                    });
        }
    }
}
