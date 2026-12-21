package io.github.asaso.mahami;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * الإعدادات الرئيسية (0.6.26، حُدّثت في 0.6.31): بطاقات أقسام داكنة متناسقة مع الثيم (OLED أسود
 * حقيقي عند اختياره) بأيقونة وعنوان واضح وملخص قيمة حالية صغير وسهم فتح ينعكس مع الاتجاه. لا
 * منزلقات ولا مفاتيح ولا خيارات تفصيلية هنا بنيوياً
 * (SettingsInventoryLogic.hubHasSlidersOrControls). ثمانية صفوف فقط: ستة أقسام بصفحات فرعية،
 * و«الذكاء الاصطناعي» يفتح مباشرة صفحة إعدادات إضافة المزوّد في المساعد بلا صفحة وسيطة، وبطاقة
 * الربط والتكاملات الخارجية منفصلة أسفلها. لا صف «الحظر والوضع الصارم» هنا: تحكمه الكامل داخل
 * المؤقت/التركيز، ورابطه العميق القديم يصل هناك لا لصفحة ميتة. تحديث الملخصات في المكان عند العودة
 * بمرساة تمرير محفوظة فلا قفز.
 */
public class SettingsActivity extends BaseActivity {

    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();
    private LinearLayout shellRoot;
    private ScrollView shellScroll;
    private LinearLayout shellColumn;
    private boolean resumedOnce = false;

    /** آخر حالة تذكير دقيق رأيناها (كما في الصفحة القديمة). */
    private int lastExactReminderState = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // رابط عميق لقسم بعينه يمر لوجهته مباشرة: صفحة
        // فرعية، أو إعدادات الذكاء في المساعد، أو التركيز
        // لمعرّف الحظر القديم (لا صفحة وسيطة/ميتة).
        String requested =
                getIntent() == null
                        ? null
                        : getIntent().getStringExtra(SettingsSectionActivity.EXTRA_SECTION);
        if (SettingsInventoryLogic.destinationForSection(requested) != null) {
            startActivity(SettingsSectionActivity.sectionIntent(this, requested));
            finish();
            return;
        }
        scrollKeeper.restoreState(savedInstanceState, "settingsHubScroll");
        setContentView(buildUi());
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        scrollKeeper.saveState(outState, "settingsHubScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        // إذن التذكير الدقيق قد يُمنح/يُسحب في إعدادات النظام
        // أثناء غيابنا: إعادة جدولة بالمسار الصحيح فوراً كما
        // كانت الصفحة القديمة تفعل، بلا طلب إذن هنا أبداً.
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
        // ملخصات القيم الحالية قد تتغيّر في صفحات الأقسام:
        // تحديث في المكان بموضع تمرير محفوظ.
        if (!resumedOnce) {
            resumedOnce = true;
        } else {
            rebuild();
        }
    }

    /**
     * إغلاق قائمة الصلاحيات: ملخص صفها (ناقص/مكتمل) يتحدث في مكانه بموضع تمرير محفوظ دون مغادرة
     * الإعدادات.
     */
    @Override
    protected void onPermissionsPromptClosed() {
        rebuild();
    }

    /** تحديث البطاقات في مكانها: الهيكل والتمرير يبقيان. */
    private void rebuild() {
        if (shellColumn == null) {
            setContentView(buildUi());
            return;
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

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);

        ScrollView scroll = new ScrollView(this);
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
        // بلا شريط تنقل سفلي: الإعدادات شاشة فرعية، والرجوع
        // من زر الترويسة (0.6.17).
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

    /** تسمية سطر واحد مع قصّ … بدل كسر النص. */
    private <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private void fillColumn(LinearLayout column) {
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(layoutDir());
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.addView(backButton(), lpWrap());
        TextView title = oneLine(text("الإعدادات", 21, ink, true));
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(8));
        headerRow.addView(title, titleLp);
        headerRow.addView(betaBadge(), lpWrap());
        column.addView(headerRow, lpMatch());

        // بطاقة الأقسام السبعة، ثم بطاقة التكاملات منفصلة
        LinearLayout sectionsCard = null;
        for (SettingsInventoryLogic.Section info : SettingsInventoryLogic.sections()) {
            if (info.separateCard) {
                if (sectionsCard != null) {
                    column.addView(sectionsCard, lpMatchTop(12));
                    sectionsCard = null;
                }
                LinearLayout separate = card();
                separate.setPadding(dp(6), dp(6), dp(6), dp(6));
                separate.addView(sectionRow(info), lpMatch());
                column.addView(separate, lpMatchTop(14));
            } else {
                if (sectionsCard == null) {
                    sectionsCard = card();
                    sectionsCard.setPadding(dp(6), dp(6), dp(6), dp(6));
                } else {
                    sectionsCard.addView(divider(), lpMatch());
                }
                sectionsCard.addView(sectionRow(info), lpMatch());
            }
        }
        if (sectionsCard != null) {
            column.addView(sectionsCard, lpMatchTop(12));
        }

        // قائمة الصلاحيات (0.6.34): إعادة فتح يدوية دائماً
        // من الإعدادات بملخص حي، في بطاقة مستقلة أسفل
        // الأقسام والتكاملات فلا تزاحم صفوف الجرد القائمة.
        LinearLayout permissionsCard = card();
        permissionsCard.setPadding(dp(6), dp(6), dp(6), dp(6));
        permissionsCard.addView(permissionsRow(), lpMatch());
        column.addView(permissionsCard, lpMatchTop(14));
    }

    /**
     * صف صلاحيات التطبيق: أيقونة وعنوان وملخص ناقص/مكتمل حي وسهم ينعكس مع الاتجاه، والصف كله هدف
     * لمس يفتح قائمة الصلاحيات نفسها (حالة وزر تفعيل لكل صلاحية).
     */
    private View permissionsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setMinimumHeight(dp(SettingsInventoryLogic.HUB_ROW_MIN_HEIGHT_DP));
        row.setClickable(true);
        row.setFocusable(true);
        String summary = PermissionsPromptUi.summaryForSettings(this);
        row.setContentDescription(t("صلاحيات التطبيق") + "، " + summary);

        TextView icon = new TextView(this);
        icon.setText("🛡");
        icon.setTextSize(20);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CONTROL));
        row.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(layoutDir());
        texts.addView(oneLine(text("صلاحيات التطبيق", 16, ink, true)), lpMatch());
        TextView summaryView = oneLine(rawSummary(summary));
        summaryView.setTextColor(muted);
        texts.addView(summaryView, lpMatchTop(3));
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
                        PermissionsPromptUi.showFromSettings(SettingsActivity.this);
                    }
                });
        return row;
    }

    /**
     * صف قسم: أيقونة في مربع ملوّن، عنوان واضح، ملخص قيمة حالية صغير تحته، وسهم فتح في جهة النهاية
     * ينعكس مع الاتجاه. الصف كله هدف لمس بارتفاع أدنى من الجرد، والنصوص تلتف/تُقصّ بـ… بلا كسر
     * كلمات.
     */
    private View sectionRow(final SettingsInventoryLogic.Section info) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setMinimumHeight(dp(SettingsInventoryLogic.HUB_ROW_MIN_HEIGHT_DP));
        row.setClickable(true);
        row.setFocusable(true);
        String summary = summaryFor(info.id);
        row.setContentDescription(t(info.titleKeyAr) + (summary.isEmpty() ? "" : "، " + summary));

        TextView icon = new TextView(this);
        icon.setText(info.icon);
        icon.setTextSize(20);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(roundedBorder(surfaceAlt, border, DisplayLogic.RADIUS_CONTROL));
        row.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(layoutDir());
        texts.addView(oneLine(text(info.titleKeyAr, 16, ink, true)), lpMatch());
        if (!summary.isEmpty()) {
            TextView summaryView = oneLine(rawSummary(summary));
            summaryView.setTextColor(muted);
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
                        // الذكاء مباشرة لصفحة إعدادات إضافة المزوّد
                        // (مزوّد/نموذج/مفتاح/مخصص/وكيل) في المساعد،
                        // بلا الصفحة الوسيطة القديمة.
                        if (SettingsInventoryLogic.AI.equals(info.id)) {
                            startActivity(
                                    AssistantActivity.aiSettingsIntent(SettingsActivity.this));
                        } else {
                            startActivity(
                                    SettingsSectionActivity.sectionIntent(
                                            SettingsActivity.this, info.id));
                        }
                    }
                });
        return row;
    }

    /** نص ملخص خام (قيم حالية مركبة مترجمة أجزاؤها أصلاً). */
    private TextView rawSummary(String summary) {
        TextView view = text("", 13, muted, false);
        view.setText(DisplayLogic.protectUnits(summary));
        return view;
    }

    /** ملخص القيمة الحالية الصغير بجانب كل قسم حيث ينفع. */
    private String summaryFor(String sectionId) {
        if (SettingsInventoryLogic.APPEARANCE.equals(sectionId)) {
            return I18n.nativeName(AppPrefs.language(this))
                    + " • "
                    + t(dark ? "الوضع الليلي" : "الوضع النهاري")
                    + " • "
                    + t(BackgroundLogic.THEME_NAMES_AR[UiPrefs.theme(this, dark)]);
        }
        if (SettingsInventoryLogic.NAV.equals(sectionId)) {
            DisplayLogic.Settings d = display();
            String[] sizes = {"صغيرة", "عادية", "كبيرة"};
            return t(d.navLabels ? "إظهار تسميات القائمة السفلية" : "إخفاء تسميات القائمة السفلية")
                    + " • "
                    + t(sizes[Math.max(0, Math.min(2, d.navSize))]);
        }
        if (SettingsInventoryLogic.DATETIME.equals(sectionId)) {
            if (UiPrefs.morningEnabled(this)) {
                return I18n.tf(
                        this,
                        "وقت الخطة الصباحية: %s",
                        String.format(
                                java.util.Locale.US,
                                "%02d:%02d",
                                UiPrefs.morningHour(this),
                                UiPrefs.morningMinute(this)));
            }
            if (UiPrefs.eveningEnabled(this)) {
                return I18n.tf(
                        this,
                        "وقت المراجعة المسائية: %s",
                        String.format(
                                java.util.Locale.US,
                                "%02d:%02d",
                                UiPrefs.eveningHour(this),
                                UiPrefs.eveningMinute(this)));
            }
            return t("تخصيص الساعة");
        }
        if (SettingsInventoryLogic.SOUNDS.equals(sectionId)) {
            String summary = t(ReminderSoundLogic.TONE_NAMES_AR[ReminderAlert.tone(this)]);
            if (ReminderTimingStore.quietEnabled(this)) {
                summary += " • " + t("ساعات هدوء");
            }
            return summary;
        }
        if (SettingsInventoryLogic.WIDGET.equals(sectionId)) {
            return t(
                    AppPrefs.hideTitlesWhenLocked(this)
                            ? "إخفاء عناوين المهام في الودجت والإشعارات"
                            : "عناوين المهام ظاهرة في الودجت");
        }
        if (SettingsInventoryLogic.AI.equals(sectionId)) {
            return AiLogic.providerLabel(AppPrefs.aiProvider(this), AppPrefs.language(this));
        }
        if (SettingsInventoryLogic.GENERAL.equals(sectionId)) {
            return t(
                    AppPrefs.lockEnabled(this)
                            ? "الحالة: القفل مفعّل برقم سري (PIN)"
                            : "الحالة: القفل غير مفعّل");
        }
        if (SettingsInventoryLogic.INTEGRATIONS.equals(sectionId)) {
            return SyncManager.isLinked(this)
                    ? I18n.tf(this, "المزامنة: مربوطة — %s", SyncManager.linkedFileName(this))
                    : t("المزامنة: غير مربوطة بعد");
        }
        return "";
    }
}
