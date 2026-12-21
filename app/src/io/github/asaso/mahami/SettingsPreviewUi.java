package io.github.asaso.mahami;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * مكوّنات معاينة حية ثابتة الإطار لصفحات الإعدادات الفرعية (0.6.26)، على نمط عارض تخصيص الساعة
 * الثابت 0.6.19: إطار ثابت الموضع والحجم أعلى الصفحة خارج منطقة التمرير، والخيارات تُمرَّر تحته،
 * وأي تغيير خيار يحدّث المحتوى داخل الإطار في مكانه دون إعادة بناء أو إعادة قياس أو قفز تمرير. حساب
 * الإطار النقي في SettingsPreviewLogic (نوع + أبعاد نافذة + مقياس خط فقط؛ لا محتوى ولا خيار ولا
 * لوحة مفاتيح).
 *
 * <p>الواجهة البرمجية لمسار الإعدادات (التركيب والتحديث):
 *
 * <p>// عند بناء الصفحة الفرعية مرة واحدة: SettingsPreviewUi.Preview preview =
 * SettingsPreviewUi.appearance(activity); // أو transition(activity) / sound(activity) / //
 * widget(activity) / create(activity, type) root.addView(preview.view()); // تحت الترويسة مباشرة،
 * // خارج ScrollView root.addView(scrollView, weightLp); // الخيارات تحتها
 *
 * <p>// عند تغيير أي خيار: احفظ الخيار أولاً بآليته // القائمة (UiPrefs/ReminderAlert/AppPrefs) ثم:
 * preview.refresh(); // تحديث في المكان فقط preview.play(); // انتقال/صوت فقط: تشغيل فوري //
 * اختياري عند الاختيار نفسه
 *
 * <p>// في onConfigurationChanged للمضيف (تدوير فقط): preview.applyFrameIfWindowChanged();
 *
 * <p>view() جاهز بمعاملات تخطيط LinearLayout عمودي: عرض وارتفاع الإطار الثابت بالضبط وتوسيط أفقي؛
 * للمضيف أن يضيف هامشاً علوياً/سفلياً ثابتاً فقط (ولا يركّبه داخل عمود ذي حشوة جانبية: عرض الإطار
 * يشمل هامشي الصفحة أصلاً)، وألا يضع بين الترويسة والإطار أي عنصر متغيّر الارتفاع، وألا يغيّر عرض
 * الإطار أو ارتفاعه بنفسه. لا حاجة لاستدعاء refresh عند التمرير أو فتح لوحة المفاتيح: الإطار لا
 * يتأثر بهما أصلاً. كل معاينة تقرأ المحفوظ الحالي عند بنائها وعند كل refresh، فالخيار غير المحفوظ
 * بعد لا يظهر فيها (احفظ ثم حدّث، كنمط الإعدادات القائم).
 *
 * <p>المحتوى داخل الإطار: أسطر محجوزة ثابتة العدد وتصغير نص تلقائي محدود ومرونة داخلية، فلا قصّ مع
 * خط كبير أو ترجمة طويلة، وفي إطار مضغوط (نافذة قصيرة/أفقي، SettingsPreviewLogic.isCompactFrame)
 * تُخفى أسطر ثانوية محددة عند البناء بدل قصّ أي عنصر. الاتجاه RTL/LTR من إعداد الواجهة القائم
 * (layoutDir) ويُعاد تطبيقه عند refresh إن تغيّر فرض الاتجاه دون إعادة إنشاء الصفحة. كل نص عبر I18n
 * بمفاتيح عربية.
 */
public final class SettingsPreviewUi {
    private SettingsPreviewUi() {}

    // ---------- إنشاء المعاينات ----------

    /** معاينة مظهر/خط/ثيم: بطاقة مهمة وشريط سفلي مصغّر. */
    public static Preview appearance(BaseActivity activity) {
        return new Preview(activity, SettingsPreviewLogic.TYPE_APPEARANCE);
    }

    /** معاينة انتقالات: لوحة تتحرك عند اللمس أو play(). */
    public static Preview transition(BaseActivity activity) {
        return new Preview(activity, SettingsPreviewLogic.TYPE_TRANSITION);
    }

    /** معاينة أصوات وتنبيهات: إشعار مصغّر وزر معاينة. */
    public static Preview sound(BaseActivity activity) {
        return new Preview(activity, SettingsPreviewLogic.TYPE_SOUND);
    }

    /** معاينة ودجت الشاشة الرئيسية مصغّراً. */
    public static Preview widget(BaseActivity activity) {
        return new Preview(activity, SettingsPreviewLogic.TYPE_WIDGET);
    }

    /** إنشاء بنوع SettingsPreviewLogic.TYPE_* (فاسد=مظهر). */
    public static Preview create(BaseActivity activity, int type) {
        return new Preview(activity, type);
    }

    /**
     * إطار {عرض، ارتفاع} بالـ dp لنوع في نافذة النشاط الحالية وخطه الفعّال، لمن يحتاج القياس قبل
     * البناء.
     */
    public static int[] frameDp(BaseActivity activity, int type) {
        return SettingsPreviewLogic.frameDp(
                type,
                activity.screenWidthDp(),
                activity.screenHeightDp(),
                activity.effectiveFontScale());
    }

    // ---------- مقبض معاينة مبنية مرة واحدة ----------

    /**
     * معاينة مبنية مرة واحدة قابلة للتركيب والتحديث في المكان. لا تُبنى من جديد عند تغيير خيار
     * أبداً: refresh() وحدها، وplay() للانتقال والصوت.
     */
    public static final class Preview {
        private final BaseActivity a;
        private final int type;
        private final View root;
        // صيغة المحتوى المدمجة تتبع حجم الإطار الحالي:
        // تتكيّف عند التدوير (applyFrameIfWindowChanged)
        // لا عند تغيير أي خيار
        private boolean compact;
        private boolean tiny;
        private int frameWidthDp;
        private int frameHeightDp;
        private int windowWidthDp;
        private int windowHeightDp;

        // عناصر قابلة للتحديث في المكان (بحسب النوع)
        private LinearLayout card;
        private TextView title;
        private TextView meta;
        private TextView detail;
        private TextView chip;
        private TextView dot;
        private LinearLayout nav;
        private TextView fabPreview;
        private final TextView[] tabs = new TextView[4];
        private LinearLayout panel;
        private TextView panelLine;
        private Button playButton;
        private LinearLayout[] widgetRows;
        private TextView[] widgetRowTitles;
        private TextView[] widgetRowDone;
        private TextView[] widgetButtons;
        private TextView countChip;
        private View divider;

        private Preview(BaseActivity activity, int rawType) {
            a = activity;
            type = SettingsPreviewLogic.clampType(rawType);
            windowWidthDp = a.screenWidthDp();
            windowHeightDp = a.screenHeightDp();
            int[] frame =
                    SettingsPreviewLogic.frameDp(
                            type, windowWidthDp, windowHeightDp, a.effectiveFontScale());
            frameWidthDp = frame[0];
            frameHeightDp = frame[1];
            compact = SettingsPreviewLogic.isCompactFrame(type, frameHeightDp);
            // نافذة أفقية قصيرة جداً: تُخفى عناصر ثانوية
            // أخرى عند البناء بدل قصّ أي عنصر عند الحافة
            tiny = frameHeightDp < 104;
            switch (type) {
                case SettingsPreviewLogic.TYPE_TRANSITION:
                    root = buildTransition();
                    break;
                case SettingsPreviewLogic.TYPE_SOUND:
                    root = buildSound();
                    break;
                case SettingsPreviewLogic.TYPE_WIDGET:
                    root = buildWidget();
                    break;
                default:
                    root = buildAppearance();
                    break;
            }
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(a.dp(frameWidthDp), a.dp(frameHeightDp));
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            root.setLayoutParams(lp);
            refresh();
        }

        /** جذر الإطار الثابت جاهزاً للتركيب تحت الترويسة. */
        public View view() {
            return root;
        }

        /** نوع المعاينة (SettingsPreviewLogic.TYPE_*). */
        public int type() {
            return type;
        }

        /** إطار {عرض، ارتفاع} الحالي بالـ dp (نسخة). */
        public int[] frameDp() {
            return new int[] {frameWidthDp, frameHeightDp};
        }

        /**
         * تحديث المحتوى من المحفوظ الحالي في المكان: ألوان ونصوص وحشوة داخلية فقط، بلا إعادة بناء
         * وبلا أي تغيير في حجم الإطار أو موضعه، فلا يقفز تمرير الخيارات تحتها. يُستدعى بعد حفظ
         * الخيار.
         */
        public void refresh() {
            applyDirection(root);
            switch (type) {
                case SettingsPreviewLogic.TYPE_TRANSITION:
                    refreshTransition();
                    break;
                case SettingsPreviewLogic.TYPE_SOUND:
                    refreshSound();
                    break;
                case SettingsPreviewLogic.TYPE_WIDGET:
                    refreshWidget();
                    break;
                default:
                    refreshAppearance();
                    break;
            }
        }

        /**
         * تشغيل فوري عند اختيار خيار (اختياري): انتقال بنفس مواصفة دخول الشاشات ومدته عبر
         * BaseActivity.playTransitionPreview، أو نغمة واهتزاز محفوظان عبر ReminderAlert.preview
         * (آلية 0.6.25 نفسها، بلا تكرار منطق؛ تُسمع حتى في الصامت كما في الإعدادات القائمة). للمظهر
         * والودجت لا حركة: لا شيء. احفظ الخيار قبلها.
         */
        public void play() {
            if (type == SettingsPreviewLogic.TYPE_TRANSITION) {
                a.playTransitionPreview(panel);
            } else if (type == SettingsPreviewLogic.TYPE_SOUND) {
                ReminderAlert.preview(a);
            }
        }

        /**
         * إعادة تطبيق الإطار عند تغيّر أبعاد النافذة فعلاً فقط (تدوير/حجم نافذة): تكيّف متناسب
         * موثّق مع الاتجاه الجديد، ويعيد true إن تغيّر الإطار. إن لم تتغير الأبعاد لا يُلمس شيء
         * أبداً، فتغيّر خيار أو خط تطبيق أو لوحة مفاتيح لا يحرّك الإطار. يُستدعى من
         * onConfigurationChanged للمضيف.
         */
        public boolean applyFrameIfWindowChanged() {
            int w = a.screenWidthDp();
            int h = a.screenHeightDp();
            if (w == windowWidthDp && h == windowHeightDp) {
                return false;
            }
            windowWidthDp = w;
            windowHeightDp = h;
            int[] frame = SettingsPreviewLogic.frameDp(type, w, h, a.effectiveFontScale());
            if (frame[0] == frameWidthDp && frame[1] == frameHeightDp) {
                return false;
            }
            frameWidthDp = frame[0];
            frameHeightDp = frame[1];
            compact = SettingsPreviewLogic.isCompactFrame(type, frameHeightDp);
            tiny = frameHeightDp < 104;
            ViewGroup.LayoutParams lp = root.getLayoutParams();
            if (lp != null) {
                lp.width = a.dp(frameWidthDp);
                lp.height = a.dp(frameHeightDp);
                root.setLayoutParams(lp);
            }
            root.requestLayout();
            refresh();
            return true;
        }

        // ---------- مظهر/خط/ثيم ----------

        private View buildAppearance() {
            LinearLayout frame = column();
            int pad = compact ? 8 : 12;
            frame.setPadding(a.dp(pad), a.dp(pad), a.dp(pad), a.dp(pad));
            frame.setContentDescription(a.t("معاينة المظهر والثيم"));

            card = column();
            LinearLayout titleRow = row();
            dot = label("○", 16, true, 1);
            dot.setGravity(Gravity.CENTER);
            titleRow.addView(
                    dot,
                    new LinearLayout.LayoutParams(a.dp(24), ViewGroup.LayoutParams.WRAP_CONTENT));
            title = label("مهمة تجريبية", 15, true, 1);
            titleRow.addView(title, weightLp());
            chip = label("عالية", 11.5f, true, 1);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(a.dp(8), a.dp(2), a.dp(8), a.dp(2));
            chip.setVisibility(tiny ? View.GONE : View.VISIBLE);
            LinearLayout.LayoutParams chipLp = wrapLp();
            chipLp.setMarginStart(a.dp(8));
            titleRow.addView(chip, chipLp);
            card.addView(titleRow, matchLp());

            meta = label("عالية • اليوم • دراسة", 12, false, 1);
            meta.setVisibility(tiny ? View.GONE : View.VISIBLE);
            card.addView(meta, matchTopLp(4));
            detail = label("", 11.5f, false, 1);
            detail.setVisibility(compact ? View.GONE : View.VISIBLE);
            card.addView(detail, matchTopLp(2));
            // البطاقة مرنة داخلياً: الشريط المصغّر بحجمه
            // المعكوس والباقي لها، فلا يتغير الإطار الخارجي
            // عند تبديل كثافة أو حجم شريط أو خط.
            frame.addView(
                    card,
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            nav = row();
            nav.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
            String[] names = {"مهامي", "التركيز", "المساعد", "الإحصائيات"};
            for (int i = 0; i < tabs.length; i++) {
                tabs[i] = label(names[i], 13.5f, i == 0, 1);
                tabs[i].setGravity(Gravity.CENTER);
                nav.addView(
                        tabs[i],
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            fabPreview = label("+", 18, true, 1);
            fabPreview.setGravity(Gravity.CENTER);
            frame.addView(fabPreview, matchTopLp(4));
            nav.setVisibility(frameHeightDp < 92 ? View.GONE : View.VISIBLE);
            frame.addView(nav, matchTopLp(compact ? 6 : 10));
            return frame;
        }

        private void refreshAppearance() {
            boolean dark = AppPrefs.isDark(a);
            BackgroundLogic.Palette p = palette(dark);
            int accent = accent(dark);
            DisplayLogic.Settings d = UiPrefs.display(a);
            float font = d.fontScale;

            root.setBackground(rounded(p.bg, p.border, DisplayLogic.RADIUS_CARD, d.cornerDp, 1));
            int pad = DisplayLogic.scaledPadding(compact ? 8 : 12, d.density, d.spacingPct);
            root.setPadding(a.dp(pad), a.dp(pad), a.dp(pad), a.dp(pad));

            card.setBackground(
                    rounded(p.surface, p.border, DisplayLogic.RADIUS_CARD, d.cornerDp, 1));
            int cardPadH = DisplayLogic.scaledPadding(12, d.density, d.spacingPct);
            int cardPadV = DisplayLogic.scaledPadding(compact ? 6 : 10, d.density, d.spacingPct);
            card.setPadding(a.dp(cardPadH), a.dp(cardPadV), a.dp(cardPadH), a.dp(cardPadV));

            chip.setVisibility(tiny ? View.GONE : View.VISIBLE);
            meta.setVisibility(tiny ? View.GONE : View.VISIBLE);
            detail.setVisibility(compact ? View.GONE : View.VISIBLE);
            nav.setVisibility(frameHeightDp < 92 ? View.GONE : View.VISIBLE);
            dot.setTextColor(accent);
            setSize(dot, 16, font);
            int titleColor = UiPrefs.textSectionColor(a, UiPrefs.TEXT_SECTION_TITLE);
            title.setTextColor(titleColor != 0 ? titleColor : p.ink);
            title.setTypeface(a.sectionFont(UiPrefs.TEXT_SECTION_TITLE, true));
            meta.setTypeface(a.sectionFont(UiPrefs.TEXT_SECTION_META, false));
            setSize(title, 15, font);
            meta.setTextColor(p.muted);
            setSize(meta, 12, font);
            detail.setTextColor(p.muted);
            setSize(detail, 11.5f, font);
            // اسم الثيم ولون التمييز الحاليان نصاً أيضاً،
            // فتُقرأ نتيجة الاختيار لا تُخمَّن من اللون وحده
            setText(
                    detail,
                    a.t(BackgroundLogic.THEME_NAMES_AR[UiPrefs.theme(a, dark)])
                            + " • "
                            + a.t(UiPrefs.accentNames()[UiPrefs.accent(a, dark)]));
            chip.setTextColor(a.textOn(accent));
            chip.setBackground(rounded(accent, accent, DisplayLogic.RADIUS_PILL, d.cornerDp, 1));
            setSize(chip, 11.5f, font);

            // معاينة حية للشريط والتنقل: الزر العائم بحجمه
            // وموضعه وظهوره كما يُضبط في الخيارات تحتها
            if (fabPreview != null) {
                fabPreview.setVisibility(d.fabVisible ? View.VISIBLE : View.GONE);
                fabPreview.setTextColor(a.textOn(accent));
                fabPreview.setBackground(rounded(accent, accent, 999, 999, 1));
                int fabDp = Math.max(24, Math.min(56, d.fabSizeDp));
                LinearLayout.LayoutParams fabLp =
                        new LinearLayout.LayoutParams(a.dp(fabDp), a.dp(fabDp));
                fabLp.gravity =
                        d.fabSide == DisplayLogic.FAB_START
                                ? Gravity.START
                                : Gravity.END;
                fabLp.topMargin = a.dp(4);
                fabPreview.setLayoutParams(fabLp);
                setSize(fabPreview, Math.max(14, fabDp / 2), font);
            }
            nav.setBackground(
                    rounded(p.surface, p.border, DisplayLogic.RADIUS_CONTROL, d.cornerDp, 1));
            int navH =
                    Math.min(
                            DisplayLogic.navTabHeightDp(d.navSize),
                            Math.max(tiny ? 30 : 36, frameHeightDp * 36 / 100));
            ViewGroup.LayoutParams navLp = nav.getLayoutParams();
            if (navLp != null && navLp.height != a.dp(navH)) {
                navLp.height = a.dp(navH);
                nav.setLayoutParams(navLp);
            }
            String[] labels =
                    d.navLabels
                            ? new String[] {"مهامي", "التركيز", "المساعد", "الإحصائيات"}
                            : new String[] {"🏠", "🎯", "🤖", "📊"};
            float navSp = DisplayLogic.navTextSp(d.navSize);
            for (int i = 0; i < tabs.length; i++) {
                TextView tab = tabs[i];
                setText(tab, d.navLabels ? a.t(labels[i]) : labels[i]);
                tab.setTextColor(i == 0 ? accent : p.muted);
                tab.setTypeface(a.appFont(i == 0));
                tab.setBackground(
                        i == 0
                                ? rounded(
                                        BackgroundLogic.tintOn(accent, p.surfaceAlt),
                                        BackgroundLogic.mix(accent, p.border, 45),
                                        DisplayLogic.RADIUS_CONTROL,
                                        d.cornerDp,
                                        1)
                                : null);
                setSize(tab, navSp, font);
            }
        }

        // ---------- انتقالات ----------

        private View buildTransition() {
            FrameLayout frame = new FrameLayout(a);
            frame.setLayoutDirection(a.layoutDir());
            frame.setClipChildren(true);
            frame.setClickable(true);
            frame.setFocusable(true);
            frame.setContentDescription(a.t("معاينة الانتقال"));

            panel = column();
            panel.setGravity(Gravity.CENTER);
            panel.setPadding(a.dp(14), a.dp(compact ? 6 : 10), a.dp(14), a.dp(compact ? 6 : 10));
            title = label("معاينة الانتقال", 15, true, 1);
            title.setGravity(Gravity.CENTER);
            panel.addView(title, matchLp());
            panelLine = label("", 12.5f, false, 1);
            panelLine.setGravity(Gravity.CENTER);
            panel.addView(panelLine, matchTopLp(4));
            detail = label("اضغط لإعادة المعاينة", 11.5f, false, 1);
            detail.setGravity(Gravity.CENTER);
            detail.setVisibility(compact ? View.GONE : View.VISIBLE);
            panel.addView(detail, matchTopLp(2));

            FrameLayout.LayoutParams panelLp =
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT);
            int margin = compact ? 6 : 10;
            panelLp.setMargins(a.dp(margin), a.dp(margin), a.dp(margin), a.dp(margin));
            frame.addView(panel, panelLp);
            frame.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            play();
                        }
                    });
            return frame;
        }

        private void refreshTransition() {
            boolean dark = AppPrefs.isDark(a);
            BackgroundLogic.Palette p = palette(dark);
            DisplayLogic.Settings d = UiPrefs.display(a);
            root.setBackground(
                    rounded(p.surfaceAlt, p.border, DisplayLogic.RADIUS_CARD, d.cornerDp, 1));
            panel.setBackground(
                    rounded(p.surface, p.border, DisplayLogic.RADIUS_CARD, d.cornerDp, 1));
            title.setTextColor(p.ink);
            setSize(title, 15, d.fontScale);
            panelLine.setTextColor(p.muted);
            setSize(panelLine, 12.5f, d.fontScale);
            setText(
                    panelLine,
                    a.t(TransitionLogic.STYLE_LABEL_KEYS[UiPrefs.transitionStyle(a)])
                            + " • "
                            + a.t(TransitionLogic.SPEED_LABEL_KEYS[UiPrefs.transitionSpeed(a)]));
            detail.setTextColor(p.muted);
            setSize(detail, 11.5f, d.fontScale);
            detail.setVisibility(compact ? View.GONE : View.VISIBLE);
            panel.setPadding(a.dp(14), a.dp(compact ? 6 : 10), a.dp(14), a.dp(compact ? 6 : 10));
            ViewGroup.LayoutParams panelLp = panel.getLayoutParams();
            if (panelLp instanceof FrameLayout.LayoutParams) {
                int margin = compact ? 6 : 10;
                ((FrameLayout.LayoutParams) panelLp)
                        .setMargins(
                                a.dp(margin), a.dp(margin),
                                a.dp(margin), a.dp(margin));
                panel.setLayoutParams(panelLp);
            }
        }

        // ---------- أصوات وتنبيهات ----------

        private View buildSound() {
            LinearLayout frame = column();
            int pad = compact ? 8 : 10;
            frame.setPadding(a.dp(pad), a.dp(pad), a.dp(pad), a.dp(pad));
            frame.setContentDescription(a.t("معاينة إشعار التذكير"));

            card = column();
            card.setPadding(a.dp(12), a.dp(compact ? 6 : 10), a.dp(12), a.dp(compact ? 6 : 10));
            LinearLayout header = row();
            dot = label("♪", 15, true, 1);
            dot.setGravity(Gravity.CENTER);
            header.addView(dot, new LinearLayout.LayoutParams(a.dp(28), a.dp(28)));
            LinearLayout headText = column();
            meta = label("مهامي", 11.5f, false, 1);
            meta.setVisibility(compact ? View.GONE : View.VISIBLE);
            headText.addView(meta, matchLp());
            title = label("مهمة تجريبية", 15, true, 1);
            headText.addView(title, matchLp());
            LinearLayout.LayoutParams headLp = weightLp();
            headLp.setMarginStart(a.dp(8));
            header.addView(headText, headLp);
            card.addView(header, matchLp());

            detail = label("حان وقت هذه المهمة", 12.5f, false, 1);
            detail.setVisibility(compact ? View.GONE : View.VISIBLE);
            card.addView(detail, matchTopLp(4));
            // سطر محجوز دائماً للنغمة والاهتزاز والمستوى:
            // تغيّر قيمه لا يغيّر أي ارتفاع
            chip = label("", 12, true, 1);
            chip.setVisibility(tiny ? View.GONE : View.VISIBLE);
            card.addView(chip, matchTopLp(2));

            // إجراءات الإشعار الفعلي سطراً واحداً محجوزاً
            tabs[0] = label("", 11.5f, true, 1);
            tabs[0].setVisibility(compact ? View.GONE : View.VISIBLE);
            card.addView(tabs[0], matchTopLp(4));
            frame.addView(
                    card,
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            playButton = a.secondaryButton("معاينة", a.teal);
            playButton.setMinHeight(a.dp(tiny ? 36 : compact ? 40 : 48));
            playButton.setMinimumHeight(a.dp(tiny ? 36 : compact ? 40 : 48));
            playButton.setContentDescription(a.t("معاينة نغمة التذكير"));
            playButton.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            play();
                        }
                    });
            LinearLayout.LayoutParams btnLp = matchTopLp(compact ? 6 : 8);
            btnLp.height = a.dp(tiny ? 36 : compact ? 40 : 48);
            frame.addView(playButton, btnLp);
            return frame;
        }

        private void refreshSound() {
            int pad = compact ? 8 : 10;
            root.setPadding(a.dp(pad), a.dp(pad), a.dp(pad), a.dp(pad));
            card.setPadding(a.dp(12), a.dp(compact ? 6 : 10), a.dp(12), a.dp(compact ? 6 : 10));
            meta.setVisibility(compact ? View.GONE : View.VISIBLE);
            detail.setVisibility(compact ? View.GONE : View.VISIBLE);
            chip.setVisibility(tiny ? View.GONE : View.VISIBLE);
            tabs[0].setVisibility(compact ? View.GONE : View.VISIBLE);
            int btnH = tiny ? 36 : compact ? 40 : 48;
            playButton.setMinHeight(a.dp(btnH));
            playButton.setMinimumHeight(a.dp(btnH));
            ViewGroup.LayoutParams btnLp = playButton.getLayoutParams();
            if (btnLp != null && btnLp.height != a.dp(btnH)) {
                btnLp.height = a.dp(btnH);
                playButton.setLayoutParams(btnLp);
            }
            boolean dark = AppPrefs.isDark(a);
            BackgroundLogic.Palette p = palette(dark);
            int accent = accent(dark);
            DisplayLogic.Settings d = UiPrefs.display(a);
            root.setBackground(
                    rounded(p.surfaceAlt, p.border, DisplayLogic.RADIUS_CARD, d.cornerDp, 1));
            card.setBackground(
                    rounded(p.surface, p.border, DisplayLogic.RADIUS_CARD, d.cornerDp, 1));
            dot.setTextColor(a.textOn(accent));
            dot.setBackground(rounded(accent, accent, DisplayLogic.RADIUS_CONTROL, d.cornerDp, 1));
            meta.setTextColor(p.muted);
            setText(meta, a.t("مهامي") + " • " + a.t("تذكيرات المهام"));
            setSize(meta, 11.5f, d.fontScale);
            title.setTextColor(p.ink);
            setSize(title, 15, d.fontScale);
            detail.setTextColor(p.muted);
            setSize(detail, 12.5f, d.fontScale);
            chip.setTextColor(accent);
            setSize(chip, 12, d.fontScale);
            setText(
                    chip,
                    a.t(ReminderSoundLogic.toneNameAr(ReminderAlert.tone(a)))
                            + " • "
                            + a.t(ReminderSoundLogic.vibrateNameAr(ReminderAlert.vibrate(a)))
                            + " • "
                            + I18n.unitValue(a, ReminderAlert.volume(a), "%"));
            tabs[0].setTextColor(accent);
            setSize(tabs[0], 11.5f, d.fontScale);
            setText(
                    tabs[0],
                    a.t("إكمال ✓") + "  •  " + a.t("غفوة 10 دقائق") + "  •  " + a.t("غفوة ساعة"));
            playButton.setTextColor(accent);
            playButton.setBackground(
                    rounded(p.surface, p.border, DisplayLogic.RADIUS_CONTROL, d.cornerDp, 1));
        }

        // ---------- ودجت ----------

        private View buildWidget() {
            LinearLayout frame = column();
            int pad = compact ? 8 : 12;
            frame.setPadding(a.dp(pad), a.dp(pad), a.dp(pad), a.dp(pad));
            frame.setContentDescription(a.t("معاينة الودجت"));

            LinearLayout header = row();
            header.setGravity(Gravity.CENTER_VERTICAL);
            title = label("مهامي", 16, true, 1);
            header.addView(title, weightLp());
            countChip = label("", 13, true, 2);
            countChip.setGravity(Gravity.CENTER);
            countChip.setPadding(a.dp(8), a.dp(2), a.dp(8), a.dp(2));
            header.addView(countChip, wrapLp());
            frame.addView(header, matchLp());

            divider = new View(a);
            LinearLayout.LayoutParams divLp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, a.dp(1)));
            divLp.topMargin = a.dp(compact ? 4 : 6);
            divider.setVisibility(tiny ? View.GONE : View.VISIBLE);
            frame.addView(divider, divLp);

            widgetRows = new LinearLayout[2];
            widgetRowTitles = new TextView[2];
            widgetRowDone = new TextView[2];
            String[] samples = {"مهمة تجريبية", "مهمة تجريبية أخرى"};
            for (int i = 0; i < 2; i++) {
                LinearLayout rowView = row();
                rowView.setGravity(Gravity.CENTER_VERTICAL);
                widgetRowDone[i] = label("✓", 15, true, 1);
                widgetRowDone[i].setGravity(Gravity.CENTER);
                rowView.addView(
                        widgetRowDone[i],
                        new LinearLayout.LayoutParams(
                                a.dp(compact ? 30 : 34), a.dp(compact ? 30 : 34)));
                widgetRowTitles[i] = label(samples[i], 14, false, 1);
                LinearLayout.LayoutParams tLp = weightLp();
                tLp.setMarginStart(a.dp(8));
                rowView.addView(widgetRowTitles[i], tLp);
                widgetRows[i] = rowView;
                frame.addView(rowView, matchTopLp(i == 0 ? 4 : 2));
            }
            // سطر بديل محجوز موضع الصفوف عند إخفاء العناوين
            // مع القفل، كما يعرض الودجت الفعلي العدد فقط
            detail = label("", 13, false, 2);
            detail.setVisibility(View.GONE);
            frame.addView(detail, matchTopLp(8));

            nav = row();
            widgetButtons = new TextView[3];
            String[] buttons = {"+ مهمة", "صوت", "تركيز"};
            for (int i = 0; i < buttons.length; i++) {
                widgetButtons[i] = label(buttons[i], 14, i == 0, 1);
                widgetButtons[i].setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams bLp =
                        new LinearLayout.LayoutParams(0, a.dp(compact ? 32 : 36), 1f);
                if (i > 0) bLp.setMarginStart(a.dp(8));
                nav.addView(widgetButtons[i], bLp);
            }
            nav.setVisibility(tiny ? View.GONE : View.VISIBLE);
            frame.addView(nav, matchTopLp(compact ? 4 : 6));
            return frame;
        }

        private void refreshWidget() {
            // ألوان الودجت الفعلي حرفياً (TasksWidgetProvider
            // وموارد widget_*): يتبع الليلي/النهاري وحده،
            // لا ثيم التطبيق ولا لون تمييزه
            boolean dark = AppPrefs.isDark(a);
            int ink = dark ? 0xFFF4F7FC : 0xFF101828;
            int muted = dark ? 0xFFAEBDD1 : 0xFF52607A;
            int accent = dark ? 0xFF2DD4BF : 0xFF0F766E;
            int border = dark ? 0xFF33465F : 0xFFC9D4E3;
            int surface = dark ? 0xFF141E2E : 0xFFFFFFFF;
            int chipSurface = dark ? 0xFF1D2A3F : 0xFFEAF0F6;
            int onAccent = dark ? BackgroundLogic.ON_ACCENT_DARK : Color.WHITE;
            DisplayLogic.Settings d = UiPrefs.display(a);

            int pad = compact ? 8 : 12;
            root.setPadding(a.dp(pad), a.dp(pad), a.dp(pad), a.dp(pad));
            divider.setVisibility(tiny ? View.GONE : View.VISIBLE);
            nav.setVisibility(tiny ? View.GONE : View.VISIBLE);
            root.setBackground(rounded(surface, border, 20, 16, 1));
            title.setTextColor(ink);
            setSize(title, 16, d.fontScale);
            countChip.setTextColor(accent);
            countChip.setBackground(rounded(chipSurface, border, 14, 16, 1));
            setText(countChip, I18n.tf(a, "متبقي اليوم: %s", 3));
            setSize(countChip, 13, d.fontScale);
            divider.setBackgroundColor(border);

            boolean hideTitles = AppPrefs.lockEnabled(a) && AppPrefs.hideTitlesWhenLocked(a);
            for (int i = 0; i < 2; i++) {
                widgetRows[i].setVisibility(
                        hideTitles || (compact && i == 1) ? View.GONE : View.VISIBLE);
                widgetRowTitles[i].setTextColor(i == 0 ? ink : muted);
                setSize(widgetRowTitles[i], 14, d.fontScale);
                widgetRowDone[i].setTextColor(onAccent);
                widgetRowDone[i].setBackground(rounded(accent, accent, 14, 16, 1));
                ViewGroup.LayoutParams doneLp = widgetRowDone[i].getLayoutParams();
                int doneSize = a.dp(compact ? 30 : 34);
                if (doneLp != null && doneLp.width != doneSize) {
                    doneLp.width = doneSize;
                    doneLp.height = doneSize;
                    widgetRowDone[i].setLayoutParams(doneLp);
                }
            }
            detail.setVisibility(hideTitles ? View.VISIBLE : View.GONE);
            detail.setTextColor(muted);
            setText(detail, a.t("العناوين مخفية مع قفل التطبيق"));
            setSize(detail, 13, d.fontScale);

            for (int i = 0; i < widgetButtons.length; i++) {
                TextView b = widgetButtons[i];
                b.setTextColor(i == 0 ? onAccent : ink);
                b.setBackground(
                        i == 0
                                ? rounded(accent, accent, 14, 16, 1)
                                : rounded(chipSurface, border, 14, 16, 1));
                setSize(b, 14, d.fontScale);
                ViewGroup.LayoutParams bLp = b.getLayoutParams();
                int bH = a.dp(compact ? 32 : 36);
                if (bLp != null && bLp.height != bH) {
                    bLp.height = bH;
                    b.setLayoutParams(bLp);
                }
            }
        }

        /** اتجاه الواجهة الحالي على الإطار وكل عناصره. */
        private void applyDirection(View view) {
            view.setLayoutDirection(a.layoutDir());
            if (view instanceof TextView) {
                ((TextView) view).setTextDirection(a.textDir());
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    applyDirection(group.getChildAt(i));
                }
            }
        }

        // ---------- مساعدات داخلية ----------

        private BackgroundLogic.Palette palette(boolean dark) {
            return BackgroundLogic.palette(UiPrefs.theme(a, dark), dark);
        }

        private int accent(boolean dark) {
            return UiPrefs.accentColor(UiPrefs.accent(a, dark), dark);
        }

        private LinearLayout column() {
            LinearLayout v = new LinearLayout(a);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setLayoutDirection(a.layoutDir());
            return v;
        }

        private LinearLayout row() {
            LinearLayout v = new LinearLayout(a);
            v.setOrientation(LinearLayout.HORIZONTAL);
            v.setLayoutDirection(a.layoutDir());
            return v;
        }

        private TextView label(String keyAr, float sp, boolean bold, int maxLines) {
            TextView tv = a.text(keyAr, sp, a.ink, bold);
            tv.setMaxLines(maxLines);
            tv.setMinLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            a.applyLabelAutoSize(tv, sp * UiPrefs.fontScale(a));
            return tv;
        }

        /** نص مترجم جاهز مع عزل وحداته كقاعدة الواجهة. */
        private void setText(TextView tv, String translated) {
            tv.setText(DisplayLogic.protectUnits(translated));
        }

        /**
         * حجم نص يعكس خط التطبيق الحالي مع تصغير تلقائي محدود، فتغيّر الخط يظهر داخل الإطار الثابت
         * نفسه دون قصّ ودون تحريك ما حوله.
         */
        private void setSize(TextView tv, float baseSp, float appFontScale) {
            float size = baseSp * appFontScale;
            a.applyLabelAutoSize(tv, size);
            tv.setTextSize(size);
        }

        private GradientDrawable rounded(
                int fill, int stroke, int radiusDp, int cornerDp, int strokeDp) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(fill);
            g.setCornerRadius(a.dp(DisplayLogic.scaledCorner(radiusDp, cornerDp)));
            g.setStroke(Math.max(1, a.dp(strokeDp)), stroke);
            return g;
        }

        private LinearLayout.LayoutParams matchLp() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        private LinearLayout.LayoutParams matchTopLp(int topDp) {
            LinearLayout.LayoutParams lp = matchLp();
            lp.topMargin = a.dp(topDp);
            return lp;
        }

        private LinearLayout.LayoutParams wrapLp() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        private LinearLayout.LayoutParams weightLp() {
            return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        }
    }
}
