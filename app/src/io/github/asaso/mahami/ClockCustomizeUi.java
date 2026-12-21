package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * لوحة «تخصيص الساعة يدوياً» (6.9-beta، وثبات حركة 6.10-beta): اختيار الشكل من 13، هندسة ملفه
 * كاملة، رقائق لون ظاهرة لكل طبقة (تقدّم المراحل/مسار/حدود/أرقام/نصوص/مؤشر/تباين/تدرّج) تُنقر
 * لاختيار اللون بصرياً عبر منتقٍ مربوط بـ setColorPicker، مع منزلقات R/G/B وحقل HEX خياراً دقيقاً
 * ثانوياً، تدرّج وتوهّج وطبقة تباين، إعادة ضبط، وقوالب باسم مع تصدير/ استيراد JSON عبر SAF ومشاركة.
 * كل تغيير يُحفظ فوراً محلياً (هندسة عبر ClockDisplayLogic وألوان عبر ClockStore) ويحدّث المعاينة
 * والساعة الرئيسية عبر onChanged، فلا زر حفظ ولا فقد.
 *
 * <p>ثبات الحركة (سبب شكوى 6.9): كانت اللوحة تُعاد بناؤها كاملة (populate: removeAllViews + بناء كل
 * الأقسام والمعاينة) عند تبديل الشكل وإعادة الضبط وتطبيق قالب، ويُعاد بناء محرّر اللون عند تبديل
 * الطبقة وتطبيق HEX؛ فتضيع مواضع تمرير صفوف الرقائق الأفقية (تعود لبدايتها) والتركيز، ويتغيّر
 * ارتفاع المعاينة/المحتوى فجأة فيقفز التمرير العمودي، كما أن onChanged في الشاشة المضيفة يغيّر حجم
 * ساعتها فوق اللوحة فيزحزح كل ما تحتها. الآن تُبنى العناصر مرة واحدة فقط، وكل تعديل يحدّث في
 * المكان: المعاينة والعنصر المتغيّر وحدهما (سجلات مزامنة للرقائق/المنزلقات/المربعات/رقائق الألوان)،
 * وحول أي تغيير قد يزحزح التخطيط يُثبَّت موضع العنصر المتفاعل على الشاشة بتعويض تمرير الحاوية بعد
 * التخطيط (preserveScroll). منذ 0.6.19 إطار المعاينة ثابت الحجم تماماً (أُلغي انتقال ارتفاعها
 * المتحرك عند تبديل الشكل) والشكل يتكيف رسمه داخله، ورقائق مرحلة المعاينة ثلاث متساوية ظاهرة كاملة
 * بلا تمرير أفقي ولا قصّ. مساحات رسائل الخطأ والتباين محجوزة بأسطر ثابتة العدد فلا تدفع المحتوى عند
 * ظهورها، وشارة قيمة المنزلق بعرض أدنى ثابت فلا يلتف العنوان أثناء السحب.
 *
 * <p>التركيب في صفحة مستقلة: create(...) يعيد Controller؛ previewSectionView() معاينة مع رقائق
 * مرحلتها تصلح للتثبيت أعلى الصفحة وتُحدَّث ذاتياً مع كل تعديل، وoptionsView() محتوى الخيارات وحده
 * ليوضع في حاوية ممرّرة تحتها، وonChanged يُستدعى بعد كل حفظ لأي تحديث إضافي عند المضيف.
 * panelView()/buildPanel() الاستخدام القديم المدمج داخل FocusActivity (معاينة داخل اللوحة نفسها)
 * دون كسر.
 *
 * <p>التصدير/الاستيراد بملف يحتاج onActivityResult في الشاشة المضيفة، لذا يمرّ عبر Host؛ المشاركة
 * النصية مباشرة هنا. الصفوف تتمرّر أفقياً بدل القص في RTL/LTR وخط كبير، وأهداف اللمس 48dp، وكل نص
 * عبر I18n.
 */
public final class ClockCustomizeUi {
    private ClockCustomizeUi() {}

    /** مضيف الشاشة لملفات SAF (تصدير/استيراد قوالب JSON). */
    public interface Host {
        /** كتابة JSON القوالب في ملف يختاره المستخدم (SAF). */
        void requestExportTemplates(String json, String suggestedName);

        /** اختيار ملف JSON قوالب لاستيراده (SAF). */
        void requestImportTemplates();
    }

    /** ردّ منتقي اللون البصري: اللون المختار ARGB كاملاً. */
    public interface ColorPickerListener {
        void onColorPicked(int color);
    }

    /**
     * منتقي لون بصري بديل اختياري. الافتراضي مربوط مباشرة بـ ColorPickerDialog.show(activity,
     * initialColor, title, Listener) ويُحفظ اللون عند onColorConfirmed فقط (onColorPreview لا تُحفظ
     * ولا تُعرض على المعاينة لأن TimerClockView يقرأ ألوانه من المخزن؛ التأكيد يحدّث الرقاقة
     * والمحرّر والمعاينة في مكانها). setColorPicker يستبدل الافتراضي بمنتقٍ آخر، وnull يعيد
     * الافتراضي.
     */
    public interface ColorPicker {
        void show(
                BaseActivity activity,
                int initialColor,
                String title,
                ColorPickerListener listener);
    }

    private static ColorPicker colorPicker;

    /** استبدال منتقي اللون الافتراضي (null يعيد ColorPickerDialog). */
    public static void setColorPicker(ColorPicker picker) {
        colorPicker = picker;
    }

    /** منتقي بصري متاح دائماً: ColorPickerDialog أو بديل مربوط. */
    public static boolean hasColorPicker() {
        return true;
    }

    /**
     * مقبض لوحة مبنية مرة واحدة قابلة للتركيب في أي حاوية. الاستخدام المستقل: ثبّت
     * previewSectionView() أعلى الصفحة وضع optionsView() في ScrollView تحتها؛ المعاينة تُحدَّث
     * ذاتياً مع كل تعديل ولا تحتاج المضيف لشيء سوى onChanged الاختياري وHost لملفات القوالب.
     */
    public static final class Controller {
        private final Panel panel;

        private Controller(Panel panel) {
            this.panel = panel;
        }

        /** محتوى الخيارات وحده (بلا معاينة) لحاوية خارجية ممرّرة. */
        public View optionsView() {
            return panel.root;
        }

        /**
         * قسم المعاينة: ساعة حية ورقائق مرحلة المعاينة، يصلح للتثبيت أعلى صفحة مستقلة. يُنشأ مرة
         * واحدة ويُحدَّث في مكانه مع كل تعديل (لون/هندسة/شكل/قالب/ضبط).
         */
        public View previewSectionView() {
            return panel.previewSectionView();
        }

        /**
         * اللوحة المدمجة القديمة: المعاينة داخل الخيارات في أعلاها. إن كانت المعاينة مركّبة خارجياً
         * أصلاً تبقى مكانها ويُعاد محتوى الخيارات وحده دون سرقتها.
         */
        public View panelView() {
            return panel.panelView();
        }

        /** تحديث المعاينة فوراً من الإعدادات المحفوظة. */
        public void refreshPreview() {
            panel.refreshPreview();
        }

        /**
         * إعادة قراءة الحالة من المخزن ومزامنة كل العناصر في مكانها دون إعادة بناء ودون قفز تمرير
         * (بعد استيراد قوالب أو تغيير خارجي). لا تستدعي onChanged.
         */
        public void reloadFromStore() {
            panel.reloadFromStore();
        }

        /**
         * أقسام الخيارات المبنية فعلاً بترتيب بنائها (سجلّ SECTION_IDS): كل قسم يُسجَّل لحظة بنائه
         * في شجرة العرض، فغياب قسم من السجل يعني غيابه من الواجهة.
         */
        public String[] builtSections() {
            return panel.builtSections.toArray(new String[panel.builtSections.size()]);
        }

        /** مرحلة المعاينة الحالية (ترقيم ClockColorLogic). */
        public int previewPhase() {
            return panel.previewPhase;
        }

        /** ضبط مرحلة المعاينة وتحديثها في مكانها. */
        public void setPreviewPhase(int phase) {
            panel.setPreviewPhase(phase);
        }
    }

    /**
     * إنشاء لوحة جديدة مبنية مرة واحدة. onChanged يُستدعى بعد كل حفظ حتى تحدّث الشاشة المضيفة
     * ساعتها الرئيسية وحجمها؛ host قد يكون null فتتعطل أزرار ملفات القوالب وتبقى المشاركة. لا
     * تُركّب المعاينة ولا الخيارات هنا: المضيف يأخذهما من Controller ويضعهما حيث يشاء.
     */
    public static Controller create(BaseActivity activity, Runnable onChanged, Host host) {
        return new Controller(new Panel(activity, onChanged, host));
    }

    /**
     * بناء محتوى اللوحة المدمج (بلا بطاقة ولا طيّ: المضيف يغلّفهما) كما في 6.9: معاينة حية أعلى
     * الخيارات داخل التمرير نفسه. للصفحة المستقلة استخدم create(...) مع previewSectionView()
     * المثبتة وoptionsView() الممرّرة.
     */
    public static View buildPanel(BaseActivity activity, Runnable onChanged, Host host) {
        return create(activity, onChanged, host).panelView();
    }

    /**
     * مثل buildPanel مع خيار استبعاد المعاينة الداخلية: includePreview=false يعيد محتوى الخيارات
     * وحده لصفحة تثبّت معاينتها الخاصة أعلى منطقة التمرير (بديل نظيف عن نزع المعاينة من شجرة العرض
     * بعد البناء). المعاينة الخارجية تُحدَّث من onChanged الذي يُستدعى بعد كل حفظ.
     */
    public static View buildPanel(
            BaseActivity activity, Runnable onChanged, Host host, boolean includePreview) {
        Controller controller = create(activity, onChanged, host);
        return includePreview ? controller.panelView() : controller.optionsView();
    }

    /**
     * سجلّ أقسام خيارات اللوحة بترتيب ظهورها (6.11-beta): بناء اللوحة مدفوع بهذا السجل نفسه
     * (buildOptionsOnce يمرّ عليه قسماً قسماً)، فحذف قسم من السجل يحذفه من الواجهة ويلتقطه اختبار
     * JVM، وإضافة معرّف بلا بانٍ ترمي استثناء عند البناء بدل اختفاء صامت. الأقسام: ملاحظة ترويسة،
     * اختيار الشكل، الهندسة والأرقام والحركة، الألوان البصرية لكل طبقة، إعادة الضبط، القوالب
     * واستيراد/تصدير JSON.
     */
    public static final String[] SECTION_IDS = {
        "note", "style", "geometry", "colors", "reset", "templates"
    };

    /**
     * هل سجلّ أقسام مكتمل: كل أقسام SECTION_IDS حاضرة مرة واحدة بالضبط وبنفس الترتيب؟ دالة نقية
     * لاختبارات JVM ولحارس الصفحة عند الحاجة.
     */
    public static boolean sectionsComplete(String[] built) {
        if (built == null || built.length != SECTION_IDS.length) {
            return false;
        }
        for (int i = 0; i < SECTION_IDS.length; i++) {
            if (!SECTION_IDS[i].equals(built[i])) return false;
        }
        return true;
    }

    // ---------- دوال نقية لاختبارات المنطق ----------

    /**
     * تعويض التمرير العمودي اللازم لبقاء عنصر في موضعه على الشاشة بعد تغيّر التخطيط حوله: فرق موضعه
     * قبل وبعد.
     */
    public static int scrollCompensation(int anchorBeforeY, int anchorAfterY) {
        return anchorAfterY - anchorBeforeY;
    }

    /**
     * هدف تمرير أفقي لإظهار رقاقة مختارة برمجياً دون لمس التمرير العمودي: ‎-1 إن كانت ظاهرة كاملة
     * أصلاً (فلا حركة)، وإلا موضع تمرير فيزيائي لا يقل عن صفر. الإحداثيات فيزيائية فتصلح RTL وLTR
     * معاً.
     */
    public static int chipScrollTarget(
            int chipLeft, int chipRight, int scrollX, int viewportWidth, int padPx) {
        if (viewportWidth <= 0) return -1;
        if (chipLeft >= scrollX + padPx && chipRight <= scrollX + viewportWidth - padPx) {
            return -1;
        }
        int target = chipLeft - padPx;
        if (chipRight - chipLeft > viewportWidth - 2 * padPx) {
            target = chipLeft - padPx;
        } else if (chipRight > scrollX + viewportWidth - padPx) {
            target = chipRight - viewportWidth + padPx;
        }
        return Math.max(0, target);
    }

    /**
     * إطار المعاينة الثابت {عرض، ارتفاع} بالـ dp (0.6.19): من أبعاد النافذة ومقياس الخط فقط، مستقل
     * تماماً عن الشكل والمرحلة والألوان والهندسة ولوحة المفاتيح.
     */
    public static int[] fixedPreviewFrameDp(
            int windowWidthDp, int windowHeightDp, float fontScale) {
        return ClockCustomizeLayoutLogic.fixedPreviewFrameDp(
                windowWidthDp, windowHeightDp, fontScale);
    }

    private interface IntChange {
        void onValue(int value);
    }

    private interface BoolChange {
        void onValue(boolean value);
    }

    private interface IntSupplier {
        int get();
    }

    private interface BoolSupplier {
        boolean get();
    }

    /** مجموعة رقائق اختيار واحد مسجلة للمزامنة في المكان. */
    private static final class ChipGroup {
        Button[] buttons;
        HorizontalScrollView scroller;
        IntSupplier current;
    }

    /** منزلق مسجل للمزامنة في المكان (موضع وشارة قيمة). */
    private static final class SliderCtl {
        BaseActivity activity;
        SeekBar bar;
        TextView badge;
        int min;
        int max;
        String unit;
        IntSupplier current;

        void sync() {
            int value = ClockDisplayLogic.clampInt(current.get(), min, max);
            // fromUser=false فلا يستدعي ردّ التغيير ولا يعيد الحفظ
            bar.setProgress(value - min);
            badge.setText(I18n.unitValue(activity, value, unit));
        }
    }

    /** مربع اختيار مسجل للمزامنة في المكان. */
    private static final class CheckCtl {
        CheckBox box;
        BoolSupplier current;

        void sync() {
            box.setChecked(current.get());
        }
    }

    private static final class Panel {
        final BaseActivity activity;
        final Runnable onChanged;
        final Host host;
        final LinearLayout root;

        ClockDisplayLogic.Settings settings;
        ClockDisplayLogic.StyleProfile profile;
        ClockColorLogic.Profile colors;
        // أقسام بُنيت فعلاً في شجرة العرض بترتيب SECTION_IDS
        final List<String> builtSections = new ArrayList<>();
        int previewPhase = ClockColorLogic.PHASE_FOCUS;
        int selectedLayer = ClockIntegrationLogic.LAYER_FOCUS;

        // المعاينة: قسم مستقل قابل للتثبيت أو الدمج أعلى اللوحة
        LinearLayout previewSection;
        TimerClockView preview;
        Button[] previewPhaseChips;

        // سجلات مزامنة في المكان: تُبنى مرة وتُحدَّث قيمها فقط
        final List<ChipGroup> chipGroups = new ArrayList<>();
        final List<SliderCtl> sliders = new ArrayList<>();
        final List<CheckCtl> checks = new ArrayList<>();

        // رقائق ألوان الطبقات ومحرّر اللون (يُبنيان مرة واحدة)
        LinearLayout[] layerChips;
        View[] layerSwatches;
        TextView[] layerNames;
        HorizontalScrollView layerScroller;
        View swatch;
        TextView swatchHex;
        SliderCtl[] rgbSliders;
        EditText hexField;
        TextView hexError;
        TextView contrastNote;
        LinearLayout templatesBox;
        EditText templateNameField;
        TextView templateError;

        // تثبيت موضع التمرير حول العنصر المتفاعل
        View lastAnchor;
        View pendingAnchor;
        int pendingAnchorY;
        boolean anchorPostPending;

        Panel(BaseActivity activity, Runnable onChanged, Host host) {
            this.activity = activity;
            this.onChanged = onChanged;
            this.host = host;
            root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutDirection(activity.layoutDir());
            reloadState();
            buildOptionsOnce();
            syncAllControls(false);
        }

        String t(String arabic) {
            return I18n.t(activity, arabic);
        }

        /** قراءة الحالة الحالية من المخزن (بلا لمس أي عنصر). */
        private void reloadState() {
            settings = ClockDisplayLogic.load(activity);
            profile = settings.profile;
            colors = ClockStore.loadColors(activity, settings.style);
        }

        /**
         * بناء الخيارات مرة واحدة في عمر اللوحة. لا تُستدعى مجدداً أبداً: تبديل الشكل/الضبط/القالب
         * يزامن القيم في العناصر نفسها عبر syncAllControls.
         */
        private void buildOptionsOnce() {
            // البناء مدفوع بسجلّ SECTION_IDS نفسه: كل قسم
            // يُبنى ويُسجَّل، ومعرّف بلا بانٍ خطأ صريح لا
            // اختفاء صامت لقسم كامل (درس 6.10-beta).
            for (String section : SECTION_IDS) {
                if ("note".equals(section)) {
                    buildNote();
                } else if ("style".equals(section)) {
                    buildStylePicker();
                } else if ("geometry".equals(section)) {
                    buildGeometry();
                } else if ("colors".equals(section)) {
                    buildColors();
                } else if ("reset".equals(section)) {
                    buildReset();
                } else if ("templates".equals(section)) {
                    buildTemplates();
                } else {
                    throw new IllegalStateException("قسم تخصيص بلا بانٍ: " + section);
                }
                builtSections.add(section);
            }
        }

        private void buildNote() {
            TextView note =
                    activity.text(
                            "خصّص شكل الساعة وهندسته وألوانه يدوياً؛ لكل شكل "
                                    + "إعداداته وألوانه المستقلة، وتُحفظ على هذا "
                                    + "الجهاز فقط ولا تُزامَن",
                            12.5f,
                            activity.muted,
                            false);
            note.setLineSpacing(0, 1.3f);
            root.addView(note, activity.lpMatch());
        }

        View panelView() {
            View section = previewSectionView();
            if (section.getParent() == null) {
                // بعد ملاحظة الترويسة مباشرة كما في 6.9
                root.addView(section, 1, activity.lpMatch());
            }
            return root;
        }

        void reloadFromStore() {
            preserveScroll(
                    lastAnchor != null ? lastAnchor : root,
                    new Runnable() {
                        @Override
                        public void run() {
                            reloadState();
                            syncAllControls(true);
                            rebuildTemplates();
                        }
                    });
        }

        /**
         * مزامنة كل العناصر مع الحالة الحالية في مكانها: رقائق ومنزلقات ومربعات ورقائق ألوان ومحرّر
         * لون وتباين ومعاينة، دون إزالة أو إنشاء أي عنصر فتبقى مواضع التمرير الأفقية والتركيز كما
         * هي.
         */
        private void syncAllControls(boolean scrollSelectedChips) {
            for (ChipGroup group : chipGroups) {
                int selected = group.current.get();
                styleChips(group.buttons, selected);
                if (scrollSelectedChips) {
                    scrollChipIntoView(group, selected);
                }
            }
            for (SliderCtl slider : sliders) slider.sync();
            for (CheckCtl check : checks) check.sync();
            syncLayerChips();
            syncColorEditor(true);
            refreshContrast();
            refreshPreview();
        }

        /** تمرير أفقي سلس لرقاقة مختارة إن خرجت عن العرض فقط. */
        private void scrollChipIntoView(final ChipGroup group, final int selected) {
            if (group.scroller == null || selected < 0 || selected >= group.buttons.length) {
                return;
            }
            group.scroller.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            Button chip = group.buttons[selected];
                            int target =
                                    chipScrollTarget(
                                            chip.getLeft(),
                                            chip.getRight(),
                                            group.scroller.getScrollX(),
                                            group.scroller.getWidth(),
                                            activity.dp(4));
                            if (target >= 0) {
                                group.scroller.smoothScrollTo(target, 0);
                            }
                        }
                    });
        }

        // ---------- تثبيت موضع التمرير ----------

        private ScrollView findScrollAncestor(View view) {
            ViewParent parent = view == null ? null : view.getParent();
            while (parent != null) {
                if (parent instanceof ScrollView) {
                    return (ScrollView) parent;
                }
                parent = parent.getParent();
            }
            return null;
        }

        /**
         * تنفيذ تغيير قد يزحزح التخطيط (حجم ساعة المضيف فوق اللوحة، ارتفاع معاينة، محتوى قوالب) مع
         * بقاء العنصر المتفاعل في موضعه على الشاشة: يُلتقط موضعه قبل التغيير ويُعوَّض فرق التمرير
         * بعد التخطيط. نداءات متتالية سريعة (سحب منزلق) تتشارك الالتقاط الأول وتعويضاً واحداً فلا
         * تتراكم القفزات.
         */
        private void preserveScroll(final View anchor, Runnable mutation) {
            final ScrollView scroll = findScrollAncestor(anchor != null ? anchor : root);
            if (scroll == null || anchor == null || !anchor.isAttachedToWindow()) {
                mutation.run();
                return;
            }
            if (!anchorPostPending) {
                int[] loc = new int[2];
                anchor.getLocationOnScreen(loc);
                pendingAnchor = anchor;
                pendingAnchorY = loc[1];
                anchorPostPending = true;
                scroll.post(
                        new Runnable() {
                            @Override
                            public void run() {
                                anchorPostPending = false;
                                View target = pendingAnchor;
                                pendingAnchor = null;
                                if (target == null || !target.isAttachedToWindow()) {
                                    return;
                                }
                                int[] after = new int[2];
                                target.getLocationOnScreen(after);
                                int delta = scrollCompensation(pendingAnchorY, after[1]);
                                if (delta != 0) scroll.scrollBy(0, delta);
                            }
                        });
            }
            mutation.run();
        }

        // ---------- معاينة حية ----------

        View previewSectionView() {
            if (previewSection != null) return previewSection;
            previewSection = new LinearLayout(activity);
            previewSection.setOrientation(LinearLayout.VERTICAL);
            previewSection.setLayoutDirection(activity.layoutDir());

            // إطار ثابت الحجم (0.6.19): لا يتبع هندسة الشكل
            // ولا يتغير عند أي تبديل؛ الرسم يتكيف داخله.
            preview = new TimerClockView(activity);
            preview.setContentDescription(t("معاينة شكل ساعة التركيز"));
            int[] frame =
                    fixedPreviewFrameDp(
                            activity.screenWidthDp(),
                            activity.screenHeightDp(),
                            activity.effectiveFontScale());
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(frame[1]));
            lp.topMargin = activity.dp(8);
            previewSection.addView(preview, lp);

            // مرحلة المعاينة: ثلاث رقائق متساوية العرض ظاهرة
            // كاملة (0.6.19) بلا تمرير أفقي ولا قصّ عند حافة.
            previewSection.addView(groupLabel("مرحلة المعاينة"), activity.lpMatchTop(8));
            String[] phases = {"تركيز", "استراحة قصيرة", "استراحة طويلة"};
            LinearLayout chips = new LinearLayout(activity);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            chips.setLayoutDirection(activity.layoutDir());
            chips.setGravity(Gravity.CENTER_VERTICAL);
            previewPhaseChips = new Button[phases.length];
            int chipHeightDp =
                    ClockCustomizeLayoutLogic.phaseChipHeightDp(activity.effectiveFontScale());
            for (int i = 0; i < phases.length; i++) {
                final int phase = i;
                Button chip = activity.secondaryButton(phases[i], activity.ink);
                chip.setContentDescription(t(phases[i]));
                chip.setGravity(Gravity.CENTER);
                chip.setMinLines(2);
                chip.setMaxLines(2);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                activity.applyLabelAutoSize(chip, 15 * UiPrefs.fontScale(activity));
                chip.setPadding(activity.dp(6), activity.dp(4), activity.dp(6), activity.dp(4));
                chip.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                activity.haptic(v);
                                setPreviewPhase(phase);
                            }
                        });
                LinearLayout.LayoutParams chipLp =
                        new LinearLayout.LayoutParams(0, activity.dp(chipHeightDp), 1f);
                if (i > 0) {
                    chipLp.setMarginStart(activity.dp(ClockCustomizeLayoutLogic.PHASE_CHIP_GAP_DP));
                }
                chips.addView(chip, chipLp);
                previewPhaseChips[i] = chip;
            }
            styleChips(previewPhaseChips, previewPhase);
            LinearLayout.LayoutParams chipsLp = activity.lpMatchTop(4);
            chipsLp.height = activity.dp(chipHeightDp);
            previewSection.addView(chips, chipsLp);
            refreshPreview();
            return previewSection;
        }

        void setPreviewPhase(int phase) {
            previewPhase = phase;
            styleChips(previewPhaseChips, previewPhase);
            refreshPreview();
        }

        void refreshPreview() {
            if (preview == null) return;
            // 0.6.19: إعادة رسم فقط داخل الإطار الثابت — لا
            // إعادة قياس ولا انتقال ارتفاع عند أي تبديل.
            preview.reloadClockPrefs();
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
        }

        /**
         * إشعار المضيف والمعاينة بعد حفظ، مثبّتاً حول العنصر المتفاعل فلا يزحزح ما تحت إصبع
         * المستخدم؛ إطار المعاينة نفسه ثابت لا يتغير حجمه أبداً (0.6.19).
         */
        private void notifyChanged() {
            preserveScroll(
                    lastAnchor,
                    new Runnable() {
                        @Override
                        public void run() {
                            refreshPreview();
                            refreshContrast();
                            if (onChanged != null) onChanged.run();
                        }
                    });
        }

        private void geometryChanged() {
            ClockDisplayLogic.Settings clean = ClockDisplayLogic.save(activity, settings);
            settings.style = clean.style;
            settings.countDirection = clean.countDirection;
            profile.copyFrom(clean.profile);
            settings.profile = profile;
            notifyChanged();
        }

        private void colorsChanged() {
            colors = ClockStore.saveColors(activity, settings.style, colors);
            syncLayerChips();
            notifyChanged();
        }

        /**
         * استبدال الحالة كلها (شكل/ضبط/قالب/استيراد) بمزامنة في المكان مثبّتة حول العنصر المتفاعل،
         * بدل إعادة بناء اللوحة التي كانت تصفّر تمرير الرقائق وتقفز.
         */
        private void replaceStateAnchored(final Runnable apply, final boolean notifyHost) {
            preserveScroll(
                    lastAnchor != null ? lastAnchor : root,
                    new Runnable() {
                        @Override
                        public void run() {
                            apply.run();
                            reloadState();
                            syncAllControls(true);
                            if (notifyHost && onChanged != null) {
                                onChanged.run();
                            }
                        }
                    });
        }

        // ---------- اختيار الشكل ----------

        private void buildStylePicker() {
            root.addView(groupLabel("نمط الساعة"), activity.lpMatchTop(14));
            String[] names = new String[ClockDisplayLogic.STYLE_COUNT];
            for (int i = 0; i < names.length; i++) {
                names[i] = ClockDisplayLogic.styleNameAr(i);
            }
            root.addView(
                    chipScroll(
                            names,
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return settings.style;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(final int value) {
                                    if (value == settings.style) return;
                                    replaceStateAnchored(
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    // حفظ الحالي قبل التبديل فلا يضيع ضبطه
                                                    ClockDisplayLogic.save(activity, settings);
                                                    ClockStore.saveColors(
                                                            activity, settings.style, colors);
                                                    ClockDisplayLogic.selectStyle(activity, value);
                                                }
                                            },
                                            true);
                                }
                            }),
                    activity.lpMatchTop(4));
        }

        // ---------- الهندسة ----------

        private void buildGeometry() {
            root.addView(groupLabel("حركة الساعة"), activity.lpMatchTop(14));
            root.addView(
                    chipScroll(
                            motionNames(),
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.motion;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.motion = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(4));
            root.addView(
                    slider(
                            "سرعة الحركة",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.motionSpeedPct;
                                }
                            },
                            ClockDisplayLogic.SPEED_MIN_PCT,
                            ClockDisplayLogic.SPEED_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.motionSpeedPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));

            root.addView(groupLabel("اتجاه العدّ"), activity.lpMatchTop(12));
            root.addView(
                    chipScroll(
                            new String[] {
                                ClockDisplayLogic.countDirectionNameAr(0),
                                ClockDisplayLogic.countDirectionNameAr(1)
                            },
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return settings.countDirection;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    settings.countDirection = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(4));

            root.addView(groupLabel("وضع الثواني"), activity.lpMatchTop(12));
            root.addView(
                    chipScroll(
                            secondsNames(),
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.secondsMode;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.secondsMode = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(4));

            root.addView(groupLabel("هندسة الشكل"), activity.lpMatchTop(14));
            root.addView(
                    slider(
                            "حجم الساعة",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.sizePct;
                                }
                            },
                            ClockDisplayLogic.SIZE_MIN_PCT,
                            ClockDisplayLogic.SIZE_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.sizePct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(4));
            root.addView(
                    slider(
                            "نسبة العرض إلى الارتفاع",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.aspectPct;
                                }
                            },
                            ClockDisplayLogic.ASPECT_MIN_PCT,
                            ClockDisplayLogic.ASPECT_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.aspectPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "سُمك الحلقة",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.thicknessPct;
                                }
                            },
                            ClockDisplayLogic.THICKNESS_MIN_PCT,
                            ClockDisplayLogic.THICKNESS_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.thicknessPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "مسافة الحلقة عن الأرقام",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.gapPct;
                                }
                            },
                            ClockDisplayLogic.GAP_MIN_PCT,
                            ClockDisplayLogic.GAP_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.gapPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "استدارة الحواف",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.cornerPct;
                                }
                            },
                            ClockDisplayLogic.CORNER_MIN_PCT,
                            ClockDisplayLogic.CORNER_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.cornerPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "حجم العنصر الثانوي",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.secondaryPct;
                                }
                            },
                            ClockDisplayLogic.SECONDARY_MIN_PCT,
                            ClockDisplayLogic.SECONDARY_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.secondaryPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "زاوية القوس",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.sweepDeg;
                                }
                            },
                            ClockDisplayLogic.SWEEP_MIN_DEG,
                            ClockDisplayLogic.SWEEP_MAX_DEG,
                            "°",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.sweepDeg = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "علامات التدريج",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.tickCount;
                                }
                            },
                            ClockDisplayLogic.TICKS_MIN,
                            ClockDisplayLogic.TICKS_MAX,
                            "",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.tickCount = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "عتمة قرص القراءة",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.discOpacityPct;
                                }
                            },
                            ClockDisplayLogic.DISC_MIN_PCT,
                            ClockDisplayLogic.DISC_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.discOpacityPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));

            root.addView(groupLabel("شكل الأطراف"), activity.lpMatchTop(12));
            root.addView(
                    chipScroll(
                            capNames(),
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.capStyle;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.capStyle = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(4));
            root.addView(groupLabel("موضع المؤشر"), activity.lpMatchTop(12));
            root.addView(
                    chipScroll(
                            markerNames(),
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.markerMode;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.markerMode = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(4));

            root.addView(groupLabel("الأرقام"), activity.lpMatchTop(14));
            root.addView(
                    slider(
                            "حجم خط الساعة",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.fontPct;
                                }
                            },
                            ClockDisplayLogic.FONT_MIN_PCT,
                            ClockDisplayLogic.FONT_MAX_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.fontPct = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(4));
            root.addView(
                    chipScroll(
                            weightNames(),
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.digitWeight;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.digitWeight = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    chipScroll(
                            digitStyleNames(),
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return profile.digitStyle;
                                }
                            },
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    profile.digitStyle = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(8));

            root.addView(
                    check(
                            "أرقام أحادية العرض ثابتة",
                            new BoolSupplier() {
                                @Override
                                public boolean get() {
                                    return profile.tabular;
                                }
                            },
                            new BoolChange() {
                                @Override
                                public void onValue(boolean v) {
                                    profile.tabular = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(6));
            root.addView(
                    check(
                            "إظهار نقاط الجولات",
                            new BoolSupplier() {
                                @Override
                                public boolean get() {
                                    return profile.showRounds;
                                }
                            },
                            new BoolChange() {
                                @Override
                                public void onValue(boolean v) {
                                    profile.showRounds = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(2));
            root.addView(
                    check(
                            "إظهار اسم المرحلة",
                            new BoolSupplier() {
                                @Override
                                public boolean get() {
                                    return profile.showPhase;
                                }
                            },
                            new BoolChange() {
                                @Override
                                public void onValue(boolean v) {
                                    profile.showPhase = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(2));
            root.addView(
                    check(
                            "إظهار النص الوصفي",
                            new BoolSupplier() {
                                @Override
                                public boolean get() {
                                    return profile.showDescription;
                                }
                            },
                            new BoolChange() {
                                @Override
                                public void onValue(boolean v) {
                                    profile.showDescription = v;
                                    geometryChanged();
                                }
                            }),
                    activity.lpMatchTop(2));
        }

        private String[] motionNames() {
            String[] names = new String[ClockDisplayLogic.MOTION_COUNT];
            for (int i = 0; i < names.length; i++) {
                names[i] = ClockDisplayLogic.motionNameAr(i);
            }
            return names;
        }

        private String[] secondsNames() {
            String[] names = new String[ClockDisplayLogic.SECONDS_MODE_COUNT];
            for (int i = 0; i < names.length; i++) {
                names[i] = ClockDisplayLogic.secondsModeNameAr(i);
            }
            return names;
        }

        private String[] capNames() {
            String[] names = new String[ClockDisplayLogic.CAP_COUNT];
            for (int i = 0; i < names.length; i++) {
                names[i] = ClockDisplayLogic.capStyleNameAr(i);
            }
            return names;
        }

        private String[] markerNames() {
            String[] names = new String[ClockDisplayLogic.MARKER_COUNT];
            for (int i = 0; i < names.length; i++) {
                names[i] = ClockDisplayLogic.markerModeNameAr(i);
            }
            return names;
        }

        private String[] weightNames() {
            String[] names = new String[ClockDisplayLogic.WEIGHT_COUNT];
            for (int i = 0; i < names.length; i++) {
                names[i] = ClockDisplayLogic.digitWeightNameAr(i);
            }
            return names;
        }

        private String[] digitStyleNames() {
            String[] names = new String[ClockDisplayLogic.DIGIT_STYLE_COUNT];
            for (int i = 0; i < names.length; i++) {
                names[i] = ClockDisplayLogic.digitStyleNameAr(i);
            }
            return names;
        }

        // ---------- الألوان: رقائق طبقات + محرّر دقيق ----------

        private void buildColors() {
            root.addView(groupLabel("ألوان هذا الشكل"), activity.lpMatchTop(16));
            TextView note =
                    activity.text(
                            "انقر رقاقة لون لاختياره بصرياً، أو عدّل الطبقة "
                                    + "المختارة بمنزلقات الأحمر والأخضر والأزرق "
                                    + "أو بقيمة HEX؛ التغيير فوري ويُحفظ لهذا "
                                    + "الشكل وحده",
                            12.5f,
                            activity.muted,
                            false);
            note.setLineSpacing(0, 1.3f);
            root.addView(note, activity.lpMatchTop(2));

            root.addView(buildLayerChips(), activity.lpMatchTop(8));
            root.addView(buildColorEditor(), activity.lpMatchTop(8));

            contrastNote = activity.text("", 12.5f, activity.muted, false);
            contrastNote.setLineSpacing(0, 1.3f);
            // أسطر محجوزة ثابتة العدد (0.6.19): تبدّل نص
            // التباين (جيد/تحذير طويل) لا يدفع ما تحته أبداً
            contrastNote.setMinLines(ClockCustomizeLayoutLogic.CONTRAST_NOTE_LINES);
            contrastNote.setMaxLines(ClockCustomizeLayoutLogic.CONTRAST_NOTE_LINES);
            contrastNote.setEllipsize(android.text.TextUtils.TruncateAt.END);
            root.addView(contrastNote, activity.lpMatchTop(8));

            root.addView(
                    check(
                            "تدرّج التقدّم (بداية إلى نهاية)",
                            new BoolSupplier() {
                                @Override
                                public boolean get() {
                                    return colors.gradientEnabled;
                                }
                            },
                            new BoolChange() {
                                @Override
                                public void onValue(boolean v) {
                                    colors.gradientEnabled = v;
                                    colorsChanged();
                                }
                            }),
                    activity.lpMatchTop(10));
            root.addView(
                    check(
                            "توهّج خفيف حول التقدّم والأرقام",
                            new BoolSupplier() {
                                @Override
                                public boolean get() {
                                    return colors.glowEnabled;
                                }
                            },
                            new BoolChange() {
                                @Override
                                public void onValue(boolean v) {
                                    colors.glowEnabled = v;
                                    colorsChanged();
                                }
                            }),
                    activity.lpMatchTop(2));
            root.addView(
                    slider(
                            "شدّة التوهّج",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return colors.glowIntensityPct;
                                }
                            },
                            0,
                            ClockColorLogic.MAX_GLOW_INTENSITY_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    colors.glowIntensityPct = v;
                                    colorsChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
            root.addView(
                    slider(
                            "عتمة طبقة التباين خلف الساعة",
                            new IntSupplier() {
                                @Override
                                public int get() {
                                    return colors.overlayAlphaPct;
                                }
                            },
                            0,
                            ClockColorLogic.MAX_OVERLAY_ALPHA_PCT,
                            "%",
                            new IntChange() {
                                @Override
                                public void onValue(int v) {
                                    colors.overlayAlphaPct = v;
                                    colorsChanged();
                                }
                            }),
                    activity.lpMatchTop(8));
        }

        /**
         * رقاقة لون ظاهرة لكل طبقة: عيّنة لونها الحالي واسمها، هدف لمس 48dp، والمختارة بحدّ تمييز
         * أسمك وخط عريض. النقر يختار الطبقة ويفتح المنتقي البصري إن رُبط، وإلا يبقى المحرّر الدقيق
         * تحتها هو طريق التعديل. العيّنات تُحدَّث في مكانها عند كل تغيير لون.
         */
        private View buildLayerChips() {
            int count = ClockIntegrationLogic.COLOR_LAYER_COUNT;
            layerChips = new LinearLayout[count];
            layerSwatches = new View[count];
            layerNames = new TextView[count];
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(activity.layoutDir());
            for (int i = 0; i < count; i++) {
                final int layer = i;
                LinearLayout chip = new LinearLayout(activity);
                chip.setOrientation(LinearLayout.HORIZONTAL);
                chip.setLayoutDirection(activity.layoutDir());
                chip.setGravity(Gravity.CENTER_VERTICAL);
                chip.setMinimumHeight(activity.dp(48));
                chip.setPadding(activity.dp(10), activity.dp(8), activity.dp(12), activity.dp(8));
                chip.setClickable(true);
                chip.setFocusable(true);
                View dot = new View(activity);
                chip.addView(dot, new LinearLayout.LayoutParams(activity.dp(24), activity.dp(24)));
                TextView name =
                        activity.text(
                                ClockIntegrationLogic.colorLayerNameAr(layer),
                                14,
                                activity.ink,
                                false);
                name.setMaxLines(1);
                LinearLayout.LayoutParams nameLp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                nameLp.setMarginStart(activity.dp(8));
                chip.addView(name, nameLp);
                chip.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                activity.haptic(v);
                                lastAnchor = v;
                                selectLayer(layer);
                                openColorPicker(layer, false);
                            }
                        });
                LinearLayout.LayoutParams lp = activity.lpWrap();
                lp.setMarginEnd(activity.dp(8));
                row.addView(chip, lp);
                layerChips[i] = chip;
                layerSwatches[i] = dot;
                layerNames[i] = name;
            }
            layerScroller = activity.horizontalScrollRow(row, 2);
            return layerScroller;
        }

        /** تحديث رقائق الطبقات في مكانها: لون واختيار ووصف. */
        private void syncLayerChips() {
            if (layerChips == null) return;
            for (int i = 0; i < layerChips.length; i++) {
                int color = ClockIntegrationLogic.layerColor(colors, i);
                boolean selected = i == selectedLayer;
                layerSwatches[i].setBackground(
                        activity.roundedBorder(
                                ClockColorLogic.withAlpha(color, 255), activity.border, 12));
                layerChips[i].setBackground(
                        selected
                                ? activity.roundedBorder(
                                        activity.surfaceAlt,
                                        activity.teal,
                                        DisplayLogic.RADIUS_CONTROL,
                                        2)
                                : activity.roundedBorder(
                                        activity.surface,
                                        activity.border,
                                        DisplayLogic.RADIUS_CONTROL));
                layerNames[i].setTypeface(activity.appFont(selected));
                layerNames[i].setTextColor(selected ? activity.teal : activity.ink);
                layerChips[i].setContentDescription(
                        I18n.tf(
                                activity,
                                "%s: %s",
                                t("اختر لوناً"),
                                t(ClockIntegrationLogic.colorLayerNameAr(i))
                                        + " "
                                        + ClockColorLogic.toHexRgb(color)));
            }
        }

        /** اختيار طبقة للتحرير الدقيق دون إعادة بناء المحرّر. */
        private void selectLayer(int layer) {
            selectedLayer = ClockIntegrationLogic.normalizeLayer(layer);
            syncLayerChips();
            syncColorEditor(true);
        }

        /**
         * فتح المنتقي البصري للطبقة إن رُبط عبر setColorPicker؛ نتيجته تُحفظ وتُزامن في مكانها
         * (رقاقة ومحرّر ومعاينة) مثبّتة حول رقاقة الطبقة. بلا منتقٍ: لا شيء، أو تركيز حقل HEX إن
         * طلب الزر ذلك صراحة.
         */
        private void openColorPicker(final int layer, boolean focusHexIfNoPicker) {
            if (layerChips != null && layer < layerChips.length) {
                lastAnchor = layerChips[layer];
            }
            final ColorPickerListener picked =
                    new ColorPickerListener() {
                        @Override
                        public void onColorPicked(int color) {
                            setCurrentLayerColor(color);
                            colorsChanged();
                            syncColorEditor(true);
                        }
                    };
            String title = t(ClockIntegrationLogic.colorLayerNameAr(layer));
            try {
                if (colorPicker != null) {
                    colorPicker.show(activity, currentLayerColor(), title, picked);
                } else {
                    ColorPickerDialog.show(
                            activity,
                            currentLayerColor(),
                            title,
                            new ColorPickerDialog.Listener() {
                                @Override
                                public void onColorConfirmed(int color) {
                                    picked.onColorPicked(color);
                                }
                            });
                }
            } catch (RuntimeException e) {
                // منتقٍ تعذّر عرضه: المحرّر الدقيق يبقى الطريق
                if (focusHexIfNoPicker && hexField != null) {
                    hexField.requestFocus();
                    hexField.setSelection(hexField.getText().length());
                }
            }
        }

        private int currentLayerColor() {
            return ClockIntegrationLogic.layerColor(colors, selectedLayer);
        }

        private void setCurrentLayerColor(int color) {
            // طبقة التباين RGB فقط؛ عتمتها منزلق مستقل
            if (selectedLayer == ClockIntegrationLogic.LAYER_OVERLAY) {
                color = ClockColorLogic.withAlpha(color, 255);
            }
            ClockIntegrationLogic.setLayerColor(colors, selectedLayer, color);
        }

        /**
         * محرّر اللون الدقيق الثانوي، يُبنى مرة واحدة: عيّنة كبيرة تنقر للمنتقي، زر «اختر لوناً»،
         * منزلقات R/G/B، وحقل HEX مع تطبيق. تبديل الطبقة يزامن قيمه فقط.
         */
        private View buildColorEditor() {
            LinearLayout editor = new LinearLayout(activity);
            editor.setOrientation(LinearLayout.VERTICAL);
            editor.setLayoutDirection(activity.layoutDir());

            LinearLayout swatchRow = new LinearLayout(activity);
            swatchRow.setOrientation(LinearLayout.HORIZONTAL);
            swatchRow.setLayoutDirection(activity.layoutDir());
            swatchRow.setGravity(Gravity.CENTER_VERTICAL);
            swatch = new View(activity);
            swatch.setClickable(true);
            swatch.setFocusable(true);
            swatch.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            openColorPicker(selectedLayer, true);
                        }
                    });
            swatchRow.addView(
                    swatch, new LinearLayout.LayoutParams(activity.dp(56), activity.dp(48)));
            swatchHex = activity.text("", 14, activity.ink, true);
            swatchHex.setTextDirection(View.TEXT_DIRECTION_LTR);
            swatchHex.setMaxLines(2);
            swatchHex.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams hexLp =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            hexLp.setMarginStart(activity.dp(10));
            swatchRow.addView(swatchHex, hexLp);
            editor.addView(swatchRow, activity.lpMatch());

            Button pick = activity.secondaryButton("اختر لوناً", activity.teal);
            pick.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            openColorPicker(selectedLayer, true);
                        }
                    });
            editor.addView(pick, activity.lpMatchTop(8));

            rgbSliders = new SliderCtl[3];
            String[] channelNames = {"الأحمر R", "الأخضر G", "الأزرق B"};
            for (int channel = 1; channel <= 3; channel++) {
                final int ch = channel;
                View row =
                        slider(
                                channelNames[ch - 1],
                                new IntSupplier() {
                                    @Override
                                    public int get() {
                                        return ClockColorLogic.channel(currentLayerColor(), ch);
                                    }
                                },
                                0,
                                255,
                                "",
                                new IntChange() {
                                    @Override
                                    public void onValue(int v) {
                                        setCurrentLayerColor(
                                                ClockColorLogic.withChannel(
                                                        currentLayerColor(), ch, v));
                                        colorsChanged();
                                        syncColorEditor(false);
                                    }
                                });
                rgbSliders[ch - 1] = sliders.get(sliders.size() - 1);
                editor.addView(row, activity.lpMatchTop(8));
            }

            LinearLayout hexRow = new LinearLayout(activity);
            hexRow.setOrientation(LinearLayout.HORIZONTAL);
            hexRow.setLayoutDirection(activity.layoutDir());
            hexRow.setGravity(Gravity.CENTER_VERTICAL);
            hexField = activity.inputField("قيمة HEX مثل #2DD4BF", false, false);
            hexField.setTextDirection(View.TEXT_DIRECTION_LTR);
            hexField.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            hexField.setInputType(
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            hexField.setContentDescription(t("قيمة لون HEX للطبقة المختارة"));
            hexRow.addView(
                    hexField,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button apply = activity.secondaryButton("تطبيق اللون", activity.teal);
            LinearLayout.LayoutParams applyLp = activity.lpWrap();
            applyLp.setMarginStart(activity.dp(8));
            apply.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            applyHex();
                        }
                    });
            hexRow.addView(apply, applyLp);
            editor.addView(hexRow, activity.lpMatchTop(8));

            hexError = activity.text("", 12.5f, activity.red, false);
            hexError.setLineSpacing(0, 1.3f);
            // أسطر محجوزة ثابتة العدد (0.6.19): ظهور الخطأ
            // أو طوله لا يدفع المحتوى تحته أبداً
            hexError.setMinLines(ClockCustomizeLayoutLogic.HEX_ERROR_LINES);
            hexError.setMaxLines(ClockCustomizeLayoutLogic.HEX_ERROR_LINES);
            hexError.setEllipsize(android.text.TextUtils.TruncateAt.END);
            hexError.setVisibility(View.INVISIBLE);
            editor.addView(hexError, activity.lpMatchTop(4));
            return editor;
        }

        /**
         * مزامنة محرّر اللون مع الطبقة المختارة في مكانه: عيّنة ونص ومنزلقات R/G/B وحقل HEX.
         * forceHex يكتب الحقل حتى وهو مركّز (تبديل طبقة/منتقٍ/تطبيق HEX)، وإلا يُترك ما يكتبه
         * المستخدم دون مساس.
         */
        private void syncColorEditor(boolean forceHex) {
            if (swatch == null) return;
            int color = currentLayerColor();
            swatch.setBackground(
                    activity.roundedBorder(
                            ClockColorLogic.withAlpha(color, 255),
                            activity.border,
                            DisplayLogic.RADIUS_CONTROL));
            swatch.setContentDescription(
                    I18n.tf(
                            activity,
                            "%s: %s",
                            t("اختر لوناً"),
                            t(ClockIntegrationLogic.colorLayerNameAr(selectedLayer))));
            swatchHex.setText(
                    ClockColorLogic.toHexRgb(color)
                            + "  RGB "
                            + ClockColorLogic.toRgbTriplet(color));
            if (rgbSliders != null) {
                for (SliderCtl slider : rgbSliders) {
                    if (slider != null) slider.sync();
                }
            }
            if (hexField != null && (forceHex || !hexField.hasFocus())) {
                String hex = ClockColorLogic.toHexRgb(color);
                if (!hex.equals(hexField.getText().toString())) {
                    hexField.setText(hex);
                    if (hexField.hasFocus()) {
                        hexField.setSelection(hex.length());
                    }
                }
            }
            if (hexError != null) {
                hexError.setVisibility(View.INVISIBLE);
            }
        }

        private void applyHex() {
            String text = hexField.getText().toString().trim();
            Integer parsed = ClockColorLogic.tryParseHex(text);
            if (parsed == null) {
                String message =
                        t("صيغة HEX غير صالحة: اكتب " + "#RRGGBB أو #AARRGGBB بأرقام سداسية عشرية");
                hexField.setError(message);
                hexError.setText(message);
                hexError.setVisibility(View.VISIBLE);
                return;
            }
            hexField.setError(null);
            setCurrentLayerColor(parsed.intValue());
            colorsChanged();
            // المنزلقات تتبع القيمة الجديدة في مكانها، بلا إعادة
            // بناء تفقد التركيز أو تزحزح التمرير
            syncColorEditor(true);
        }

        private void refreshContrast() {
            if (contrastNote == null || colors == null) return;
            double worst =
                    ClockIntegrationLogic.worstDigitsContrast(
                            colors, profile == null ? 72 : profile.discOpacityPct);
            if (worst < 3.0) {
                contrastNote.setText(
                        t(
                                "تنبيه: تباين الأرقام فوق "
                                        + "طبقة التباين ضعيف وقد تصعب قراءتها فوق "
                                        + "بعض الخلفيات؛ ارفع عتمة الطبقة أو غيّر "
                                        + "لون الأرقام"));
                contrastNote.setTextColor(activity.amber);
            } else {
                contrastNote.setText(t("تباين الأرقام جيد فوق " + "الخلفيات الفاتحة والداكنة"));
                contrastNote.setTextColor(activity.muted);
            }
        }

        // ---------- إعادة الضبط ----------

        private void buildReset() {
            root.addView(groupLabel("إعادة الضبط"), activity.lpMatchTop(16));
            Button resetBoth =
                    activity.secondaryButton("إعادة ضبط هذا الشكل وألوانه", activity.teal);
            resetBoth.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            confirm(
                                    t("إعادة ضبط هذا الشكل وألوانه"),
                                    t(
                                            "ستعود هندسة الشكل الحالي وألوانه "
                                                    + "لافتراضياته، ولن تتأثر بقية "
                                                    + "الأشكال. متابعة؟"),
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            replaceStateAnchored(
                                                    new Runnable() {
                                                        @Override
                                                        public void run() {
                                                            ClockDisplayLogic.resetProfile(
                                                                    activity, settings.style);
                                                            ClockStore.resetColors(
                                                                    activity, settings.style);
                                                        }
                                                    },
                                                    true);
                                            activity.toast("أُعيد ضبط الشكل وألوانه");
                                        }
                                    });
                        }
                    });
            root.addView(resetBoth, activity.lpMatchTop(6));

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(activity.layoutDir());
            Button resetGeometry = activity.secondaryButton("ضبط الهندسة فقط", activity.indigo);
            resetGeometry.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            replaceStateAnchored(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            ClockDisplayLogic.resetProfile(
                                                    activity, settings.style);
                                        }
                                    },
                                    true);
                            activity.toast("أُعيد ضبط هندسة الشكل");
                        }
                    });
            row.addView(resetGeometry, weighted());
            Button resetColors = activity.secondaryButton("ضبط الألوان فقط", activity.indigo);
            resetColors.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            replaceStateAnchored(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            ClockStore.resetColors(activity, settings.style);
                                        }
                                    },
                                    true);
                            activity.toast("أُعيد ضبط ألوان الشكل");
                        }
                    });
            LinearLayout.LayoutParams colorsLp = weighted();
            colorsLp.setMarginStart(activity.dp(8));
            row.addView(resetColors, colorsLp);
            root.addView(row, activity.lpMatchTop(8));
        }

        // ---------- القوالب ----------

        private void buildTemplates() {
            root.addView(groupLabel("قوالب الشكل"), activity.lpMatchTop(16));
            TextView note =
                    activity.text(
                            "احفظ شكل الساعة الحالي بهندسته وألوانه قالباً "
                                    + "باسم، وطبّقه أو احذفه متى شئت، أو "
                                    + "صدّره JSON وشاركه واستورد قوالب غيرك",
                            12.5f,
                            activity.muted,
                            false);
            note.setLineSpacing(0, 1.3f);
            root.addView(note, activity.lpMatchTop(2));

            LinearLayout saveRow = new LinearLayout(activity);
            saveRow.setOrientation(LinearLayout.HORIZONTAL);
            saveRow.setLayoutDirection(activity.layoutDir());
            saveRow.setGravity(Gravity.CENTER_VERTICAL);
            templateNameField = activity.inputField("اسم القالب", false, false);
            templateNameField.setContentDescription(t("اسم القالب"));
            saveRow.addView(
                    templateNameField,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button save = activity.secondaryButton("حفظ كقالب", activity.teal);
            LinearLayout.LayoutParams saveLp = activity.lpWrap();
            saveLp.setMarginStart(activity.dp(8));
            save.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            saveTemplate(false);
                        }
                    });
            saveRow.addView(save, saveLp);
            root.addView(saveRow, activity.lpMatchTop(8));

            templateError = activity.text("", 12.5f, activity.red, false);
            templateError.setLineSpacing(0, 1.3f);
            // أسطر محجوزة ثابتة العدد (0.6.19): ظهور الخطأ
            // أو طوله لا يدفع قائمة القوالب أبداً
            templateError.setMinLines(ClockCustomizeLayoutLogic.TEMPLATE_ERROR_LINES);
            templateError.setMaxLines(ClockCustomizeLayoutLogic.TEMPLATE_ERROR_LINES);
            templateError.setEllipsize(android.text.TextUtils.TruncateAt.END);
            templateError.setVisibility(View.INVISIBLE);
            root.addView(templateError, activity.lpMatchTop(4));

            templatesBox = new LinearLayout(activity);
            templatesBox.setOrientation(LinearLayout.VERTICAL);
            templatesBox.setLayoutDirection(activity.layoutDir());
            root.addView(templatesBox, activity.lpMatchTop(6));
            rebuildTemplates();

            Button exportFile =
                    activity.secondaryButton("تصدير القوالب إلى ملف JSON", activity.indigo);
            exportFile.setEnabled(host != null);
            exportFile.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            if (host == null) return;
                            try {
                                host.requestExportTemplates(
                                        ClockTemplateLogic.exportJson(
                                                ClockStore.loadTemplates(activity), activity.lang),
                                        "mahami-clock-templates.json");
                            } catch (ClockTemplateLogic.TemplateException e) {
                                showTemplateError(e.getMessage());
                            }
                        }
                    });
            root.addView(exportFile, activity.lpMatchTop(10));

            Button share = activity.secondaryButton("مشاركة القوالب JSON", activity.indigo);
            share.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            shareTemplates();
                        }
                    });
            root.addView(share, activity.lpMatchTop(8));

            Button importFile =
                    activity.secondaryButton("استيراد قوالب من ملف JSON", activity.indigo);
            importFile.setEnabled(host != null);
            importFile.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            if (host != null) host.requestImportTemplates();
                        }
                    });
            root.addView(importFile, activity.lpMatchTop(8));
        }

        private void showTemplateError(String message) {
            if (templateError != null) {
                templateError.setText(message == null ? "" : message);
                templateError.setVisibility(View.VISIBLE);
            }
            activity.toast(message == null ? "" : message);
        }

        private void saveTemplate(boolean replaceExisting) {
            String name = templateNameField.getText().toString().trim();
            if (!ClockTemplateLogic.isValidName(name)) {
                String message = t("اكتب اسم قالب من 1 إلى 40 " + "حرفاً بلا رموز تحكم أو < >");
                templateNameField.setError(message);
                showTemplateError(message);
                return;
            }
            templateNameField.setError(null);
            ClockTemplateLogic.Template template =
                    ClockIntegrationLogic.templateFromState(name, settings.style, profile, colors);
            List<ClockTemplateLogic.Template> existing = ClockStore.loadTemplates(activity);
            try {
                List<ClockTemplateLogic.Template> updated =
                        ClockTemplateLogic.add(existing, template, replaceExisting, activity.lang);
                ClockStore.saveTemplates(activity, updated);
            } catch (ClockTemplateLogic.TemplateException e) {
                if (!replaceExisting && ClockTemplateLogic.containsName(existing, name)) {
                    confirm(
                            t("يوجد قالب بهذا الاسم"),
                            t("استبدال القالب المحفوظ بالشكل " + "الحالي؟"),
                            new Runnable() {
                                @Override
                                public void run() {
                                    saveTemplate(true);
                                }
                            });
                } else {
                    showTemplateError(e.getMessage());
                }
                return;
            }
            if (templateError != null) {
                templateError.setVisibility(View.INVISIBLE);
            }
            templateNameField.setText("");
            rebuildTemplates();
            activity.toast("حُفظ القالب");
        }

        /**
         * إعادة بناء قائمة القوالب وحدها (عناصرها تتغيّر عدداً فعلاً) مثبّتة حول أعلى القائمة، دون
         * لمس بقية اللوحة أو تمرير رقائقها أو تركيز حقل الاسم.
         */
        private void rebuildTemplates() {
            if (templatesBox == null) return;
            preserveScroll(
                    templatesBox,
                    new Runnable() {
                        @Override
                        public void run() {
                            rebuildTemplatesNow();
                        }
                    });
        }

        private void rebuildTemplatesNow() {
            templatesBox.removeAllViews();
            List<ClockTemplateLogic.Template> templates = ClockStore.loadTemplates(activity);
            if (templates.isEmpty()) {
                TextView empty = activity.text("لا قوالب محفوظة بعد", 13, activity.muted, false);
                templatesBox.addView(empty, activity.lpMatchTop(4));
                return;
            }
            for (final ClockTemplateLogic.Template template : templates) {
                LinearLayout item = new LinearLayout(activity);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setLayoutDirection(activity.layoutDir());
                item.setPadding(activity.dp(10), activity.dp(8), activity.dp(10), activity.dp(8));
                item.setBackground(
                        activity.roundedBorder(
                                activity.surfaceAlt, activity.border, DisplayLogic.RADIUS_CONTROL));
                TextView name = activity.text(template.name, 14.5f, activity.ink, true);
                name.setMaxLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                item.addView(name, activity.lpMatch());
                int style = ClockIntegrationLogic.styleIndex(template.styleId);
                TextView styleName =
                        activity.text(
                                style >= 0
                                        ? ClockDisplayLogic.styleNameAr(style)
                                        : template.styleId,
                                12.5f,
                                activity.muted,
                                false);
                styleName.setMaxLines(2);
                item.addView(styleName, activity.lpMatchTop(2));

                LinearLayout actions = new LinearLayout(activity);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                actions.setLayoutDirection(activity.layoutDir());
                Button apply = activity.secondaryButton("تطبيق القالب", activity.teal);
                apply.setContentDescription(t("تطبيق القالب") + " " + template.name);
                apply.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                activity.haptic(v);
                                lastAnchor = v;
                                confirm(
                                        t("تطبيق القالب"),
                                        t(
                                                "سيُستبدل ضبط الشكل الحالي "
                                                        + "بهندسة القالب وألوانه. "
                                                        + "متابعة؟"),
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                applyTemplate(template);
                                            }
                                        });
                            }
                        });
                actions.addView(apply, weighted());
                Button delete = activity.secondaryButton("حذف القالب", activity.red);
                delete.setContentDescription(t("حذف القالب") + " " + template.name);
                delete.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                activity.haptic(v);
                                confirm(
                                        t("حذف القالب"),
                                        t("حذف هذا القالب نهائياً؟"),
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                ClockStore.saveTemplates(
                                                        activity,
                                                        ClockTemplateLogic.remove(
                                                                ClockStore.loadTemplates(activity),
                                                                template.name));
                                                rebuildTemplates();
                                                activity.toast("حُذف القالب");
                                            }
                                        });
                            }
                        });
                LinearLayout.LayoutParams deleteLp = weighted();
                deleteLp.setMarginStart(activity.dp(8));
                actions.addView(delete, deleteLp);
                item.addView(actions, activity.lpMatchTop(8));
                templatesBox.addView(item, activity.lpMatchTop(8));
            }
        }

        private void applyTemplate(final ClockTemplateLogic.Template template) {
            final ClockTemplateLogic.Applied applied;
            final int style;
            try {
                applied = ClockTemplateLogic.apply(template, activity.lang);
                style = ClockIntegrationLogic.styleIndex(applied.styleId);
            } catch (ClockTemplateLogic.TemplateException e) {
                showTemplateError(e.getMessage());
                return;
            }
            if (style < 0) {
                showTemplateError(
                        I18n.tf(activity, "%s: %s", t("نمط ساعة غير معروف"), applied.styleId));
                return;
            }
            replaceStateAnchored(
                    new Runnable() {
                        @Override
                        public void run() {
                            ClockDisplayLogic.StyleProfile geometry =
                                    ClockIntegrationLogic.profileFromGeometry(
                                            applied.geometry, style);
                            // الشكل أولاً ثم هندسته وألوانه بمفاتيحه الرسمية
                            ClockDisplayLogic.selectStyle(activity, style);
                            ClockDisplayLogic.saveProfile(activity, style, geometry);
                            ClockStore.saveColors(activity, style, applied.colors);
                        }
                    },
                    true);
            activity.toast("طُبّق القالب");
        }

        private void shareTemplates() {
            String json;
            try {
                json =
                        ClockTemplateLogic.exportJson(
                                ClockStore.loadTemplates(activity), activity.lang);
            } catch (ClockTemplateLogic.TemplateException e) {
                showTemplateError(e.getMessage());
                return;
            }
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_SUBJECT, t("قوالب ساعة مهامي"));
            intent.putExtra(Intent.EXTRA_TEXT, json);
            try {
                activity.startActivity(Intent.createChooser(intent, t("مشاركة القوالب JSON")));
            } catch (ActivityNotFoundException e) {
                activity.toast("لا يوجد تطبيق للمشاركة على هذا الجهاز");
            }
        }

        // ---------- عناصر مشتركة ----------

        private LinearLayout.LayoutParams weighted() {
            return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        }

        private TextView groupLabel(String labelAr) {
            TextView label = activity.text(labelAr, 14, activity.ink, true);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            return label;
        }

        /**
         * صف رقائق اختيار واحد داخل تمرير أفقي، مسجل للمزامنة في المكان: لا يُعاد بناؤه أبداً فيبقى
         * موضع تمريره الأفقي كما تركه المستخدم مهما تغيّرت الحالة.
         */
        private View chipScroll(String[] labelsAr, IntSupplier current, final IntChange change) {
            final ChipGroup group = new ChipGroup();
            group.current = current;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(activity.layoutDir());
            group.buttons = new Button[labelsAr.length];
            for (int i = 0; i < labelsAr.length; i++) {
                final int index = i;
                Button chip = activity.secondaryButton(labelsAr[i], activity.ink);
                chip.setContentDescription(t(labelsAr[i]));
                chip.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                activity.haptic(v);
                                lastAnchor = v;
                                styleChips(group.buttons, index);
                                change.onValue(index);
                            }
                        });
                LinearLayout.LayoutParams lp = activity.lpWrap();
                lp.setMarginEnd(activity.dp(8));
                row.addView(chip, lp);
                group.buttons[i] = chip;
            }
            styleChips(group.buttons, current.get());
            group.scroller = activity.horizontalScrollRow(row, 2);
            chipGroups.add(group);
            return group.scroller;
        }

        /**
         * تنسيق رقائق في مكانها: المحددة بسطح بديل وحدّ تمييز أسمك وخط عريض حتى تُقرأ حالتها من
         * الشكل لا اللون وحده. الخلفية والخط فقط، فلا يتغيّر التخطيط ولا يهتز الصف عند تبديل
         * الاختيار.
         */
        private void styleChips(Button[] buttons, int selected) {
            if (buttons == null) return;
            for (int i = 0; i < buttons.length; i++) {
                boolean isSelected = i == selected;
                buttons[i].setTypeface(activity.appFont(isSelected));
                buttons[i].setTextColor(isSelected ? activity.teal : activity.ink);
                buttons[i].setBackground(
                        isSelected
                                ? activity.roundedBorder(
                                        activity.surfaceAlt,
                                        activity.teal,
                                        DisplayLogic.RADIUS_CONTROL,
                                        2)
                                : activity.roundedBorder(
                                        activity.surface,
                                        activity.border,
                                        DisplayLogic.RADIUS_CONTROL));
            }
        }

        private View check(String labelAr, BoolSupplier current, final BoolChange change) {
            CheckBox box = activity.checkRow(labelAr, current.get());
            CheckCtl ctl = new CheckCtl();
            ctl.box = box;
            ctl.current = current;
            checks.add(ctl);
            box.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            activity.haptic(v);
                            lastAnchor = v;
                            change.onValue(((CheckBox) v).isChecked());
                        }
                    });
            return box;
        }

        /**
         * صف منزلق مسجل للمزامنة: عنوان وشارة قيمة بعرض أدنى ثابت فلا يلتف العنوان مع تغيّر الأرقام
         * أثناء السحب، ومنزلق بعرض كامل وهدف لمس 48dp تحتهما. السحب يثبّت موضعه مرساةً لتعويض أي
         * إزاحة تخطيط حوله.
         */
        private View slider(
                final String labelAr,
                IntSupplier current,
                final int min,
                final int max,
                final String unit,
                final IntChange change) {
            LinearLayout wrap = new LinearLayout(activity);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setLayoutDirection(activity.layoutDir());

            LinearLayout captionRow = new LinearLayout(activity);
            captionRow.setOrientation(LinearLayout.HORIZONTAL);
            captionRow.setLayoutDirection(activity.layoutDir());
            captionRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView caption = activity.text(labelAr, 14, activity.ink, false);
            caption.setMaxLines(2);
            caption.setEllipsize(TextUtils.TruncateAt.END);
            captionRow.addView(
                    caption,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            int value = ClockDisplayLogic.clampInt(current.get(), min, max);
            final TextView badge =
                    activity.badge(I18n.unitValue(activity, value, unit), activity.teal);
            badge.setMinWidth(activity.dp(64));
            LinearLayout.LayoutParams badgeLp = activity.lpWrap();
            badgeLp.setMarginStart(activity.dp(8));
            captionRow.addView(badge, badgeLp);
            wrap.addView(captionRow, activity.lpMatch());

            SeekBar bar = new SeekBar(activity);
            bar.setLayoutDirection(activity.layoutDir());
            activity.styleSeekBar(bar);
            bar.setMax(max - min);
            bar.setProgress(value - min);
            bar.setMinHeight(activity.dp(48));
            bar.setContentDescription(t(labelAr));
            bar.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(
                                SeekBar seekBar, int progress, boolean fromUser) {
                            int v = min + progress;
                            badge.setText(I18n.unitValue(activity, v, unit));
                            if (fromUser) {
                                lastAnchor = seekBar;
                                change.onValue(v);
                            }
                        }

                        @Override
                        public void onStartTrackingTouch(SeekBar b) {
                            lastAnchor = b;
                        }

                        @Override
                        public void onStopTrackingTouch(SeekBar b) {}
                    });
            wrap.addView(bar, activity.lpMatch());

            SliderCtl ctl = new SliderCtl();
            ctl.activity = activity;
            ctl.bar = bar;
            ctl.badge = badge;
            ctl.min = min;
            ctl.max = max;
            ctl.unit = unit;
            ctl.current = current;
            sliders.add(ctl);
            return wrap;
        }

        private void confirm(String title, String message, final Runnable action) {
            activity.showSafeDialog(
                    new AlertDialog.Builder(activity, activity.dialogTheme())
                            .setTitle(title)
                            .setMessage(message)
                            .setPositiveButton(
                                    t("تأكيد"),
                                    new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int which) {
                                            action.run();
                                        }
                                    })
                            .setNegativeButton(t("إلغاء"), null));
        }
    }
}
