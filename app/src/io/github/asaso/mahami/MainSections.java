package io.github.asaso.mahami;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

/**
 * عناصر الشاشة الرئيسية القابلة لإعادة الاستخدام: رقائق الفلترة، عناصر نموذج المهمة، وسطر بيانات
 * البطاقة (نُقلت حرفياً من MainActivity في 6.2-beta؛ نفس النصوص والألوان والمقاسات). النشاط يمرّر
 * نفسه لعناصر القاعدة (BaseActivity) والألوان.
 */
final class MainSections {
    private MainSections() {}

    /**
     * رقاقة: هدف لمس 48dp أدنى (لا ارتفاع ثابت يقصّ عند خط كبير)، نص 13sp سطر واحد داخل صف تمرير
     * أفقي. تناسق 0.6.32: حشوة عمودية تتجاوز انكماش الإطار بخلوص يتناسب مع الخط واللغة
     * (CategoryIconLogic) فلا تدخل الحروف الإطار بأي خط نظام/تطبيق، وعرض/ارتفاع تلقائيان مع تصغير
     * خط محدود ثم نقاط واسم كامل في الوصف/التلميح.
     */
    static TextView chip(MainActivity a, String label, boolean selected) {
        TextView chip =
                a.text(
                        label,
                        CategoryIconLogic.CHIP_TEXT_SP,
                        selected ? a.textOn(a.teal) : a.ink,
                        selected);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setGravity(Gravity.CENTER);
        a.applyTextDefaults(chip, DisplayLogic.TEXT_LABEL);
        float scale = a.effectiveFontScale();
        // عرض أدنى يستوعب أطول كلمة كاملة حتى لا تنقسم، وسقف
        // 85% من الشاشة حتى لا تبتلع رقاقة طويلة الصف كله
        // (عندها تصغير تلقائي محدود ثم … مع اسم كامل وصفاً).
        int labelMax = CategoryIconLogic.chipLabelMaxWidthDp(a.screenWidthDp(), false, scale);
        int maxW =
                labelMax
                        + CategoryIconLogic.chipPadStartDp(false)
                        + CategoryIconLogic.chipPadEndDp();
        chip.setMinWidth(a.dp(Math.min(maxW, DisplayLogic.chipMinWidthDp(a.t(label), scale))));
        chip.setMaxWidth(a.dp(maxW));
        chip.setMinHeight(a.dp(CategoryIconLogic.chipMinHeightDp(false, scale, a.lang)));
        a.applyLabelAutoSize(chip, CategoryIconLogic.CHIP_TEXT_SP * UiPrefs.fontScale(a));
        int padV = a.dp(CategoryIconLogic.chipPadVDp(scale, a.lang));
        chip.setPaddingRelative(
                a.dp(CategoryIconLogic.chipPadStartDp(false)), padV,
                a.dp(CategoryIconLogic.chipPadEndDp()), padV);
        GradientDrawable bgd =
                selected ? a.rounded(a.teal, 999) : a.roundedBorder(a.surface, a.border, 999);
        chip.setBackground(
                new InsetDrawable(
                        bgd,
                        0,
                        a.dp(CategoryIconLogic.CHIP_FRAME_INSET_V_DP),
                        0,
                        a.dp(CategoryIconLogic.CHIP_FRAME_INSET_V_DP)));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setContentDescription(a.t(label));
        chip.setTooltipText(a.t(label));
        return chip;
    }

    static View chipDivider(MainActivity a) {
        View divider = new View(a);
        divider.setBackgroundColor(BackgroundLogic.mix(a.border, a.bg, 35));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(Math.max(1, a.dp(1)), a.dp(20));
        lp.setMarginStart(a.dp(2));
        lp.setMarginEnd(a.dp(8));
        divider.setLayoutParams(lp);
        return divider;
    }

    static EditText formField(MainActivity a, String hint, boolean multiline) {
        EditText field = new EditText(a);
        field.setHint(a.t(hint));
        field.setTextSize(15);
        field.setTypeface(a.appFont(false));
        field.setTextColor(a.ink);
        field.setHintTextColor(a.muted);
        field.setLayoutDirection(a.layoutDir());
        field.setTextDirection(a.textDir());
        field.setIncludeFontPadding(false);
        field.setMinHeight(a.dp(48));
        field.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
        field.setBackground(a.roundedBorder(a.surface, a.border, DisplayLogic.RADIUS_CONTROL));
        if (multiline) {
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            field.setMinLines(2);
            field.setGravity(Gravity.TOP | Gravity.START);
        } else {
            field.setSingleLine(true);
        }
        LinearLayout.LayoutParams lp = a.lpMatch();
        lp.topMargin = a.dp(4);
        lp.bottomMargin = a.dp(2);
        field.setLayoutParams(lp);
        return field;
    }

    static TextView formLabel(MainActivity a, String label) {
        TextView tv = a.text(label, 13, a.muted, true);
        tv.setSingleLine(false);
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = a.lpMatch();
        lp.topMargin = a.dp(10);
        tv.setLayoutParams(lp);
        return tv;
    }

    static Spinner formSpinner(MainActivity a, String[] labels, int selection) {
        Spinner spinner = new Spinner(a);
        spinner.setLayoutDirection(a.layoutDir());
        String[] translated = new String[labels.length];
        for (int i = 0; i < labels.length; i++) translated[i] = a.t(labels[i]);
        ArrayAdapter<String> adapter =
                new ArrayAdapter<String>(a, android.R.layout.simple_spinner_item, translated) {
                    @Override
                    public View getView(int position, View convertView, ViewGroup parent) {
                        TextView tv = (TextView) super.getView(position, convertView, parent);
                        styleSpinnerText(a, tv);
                        return tv;
                    }

                    @Override
                    public View getDropDownView(int position, View convertView, ViewGroup parent) {
                        TextView tv =
                                (TextView) super.getDropDownView(position, convertView, parent);
                        styleSpinnerText(a, tv);
                        return tv;
                    }
                };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(0, Math.min(labels.length - 1, selection)));
        spinner.setMinimumHeight(a.dp(48));
        LinearLayout.LayoutParams lp = a.lpMatch();
        lp.topMargin = a.dp(4);
        lp.bottomMargin = a.dp(2);
        spinner.setLayoutParams(lp);
        return spinner;
    }

    static void styleSpinnerText(MainActivity a, TextView tv) {
        tv.setTextSize(15);
        tv.setTypeface(a.appFont(false));
        tv.setTextColor(a.ink);
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(false);
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setLayoutDirection(a.layoutDir());
        tv.setTextDirection(a.textDir());
        tv.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        tv.setMinHeight(a.dp(48));
        tv.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
    }

    /** عمود تسمية+عنصر داخل صف من عمودين في حوار المهمة. */
    static LinearLayout formColumn(MainActivity a, boolean marginStart) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(a.layoutDir());
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (marginStart) lp.setMarginStart(a.dp(8));
        column.setLayoutParams(lp);
        return column;
    }

    static LinearLayout formRow(MainActivity a) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(a.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    static int priorityColor(BaseActivity a, int priority) {
        if (priority == 2) return a.red;
        if (priority == 1) return a.amber;
        return a.blue;
    }

    /**
     * لون تصنيف من لوحة الثيم الحالي وصبغته الخفيفة فوق سطح البطاقة (6.7-beta؛ كانت الصبغات ثابتة
     * فتنافر الزمردي/ الصحراوي/التباين العالي). الصبغة 10٪ فيبقى اللون فوقها بتباين >= 4.5 في كل
     * الثيمات.
     */
    static int[] categoryColors(BaseActivity a, String category) {
        int fg;
        if ("شغل".equals(category)) {
            fg = a.indigo;
        } else if ("دراسة".equals(category)) {
            fg = a.blue;
        } else if ("شخصي".equals(category)) {
            fg = a.teal;
        } else if ("صحة".equals(category)) {
            fg = a.dark ? 0xFF4ADE80 : 0xFF166534;
        } else {
            int[] palette = {a.teal, a.indigo, a.amber, a.blue, a.red};
            fg = palette[Math.abs(category.hashCode()) % palette.length];
        }
        return new int[] {fg, BackgroundLogic.tintOn(fg, a.surface)};
    }

    /** سطر بيانات واحد بمقاطع ملوّنة، أو null إن لا بيانات تستحق العرض. */
    static TextView metaLine(MainActivity a, Task task, String[] priorityLabels) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        // الأولوية المتوسطة هي الافتراضية فلا تُعرض توفيراً للمساحة
        if (task.priority != 1) {
            appendMeta(
                    sb,
                    "● " + a.t(priorityLabels[task.priority]),
                    priorityColor(a, task.priority),
                    true);
        }
        long nowMs = System.currentTimeMillis();
        String today = MainTaskFormat.todayString(nowMs);
        String tomorrow = MainTaskFormat.tomorrowString(nowMs);
        // سبب الظهور في «اليوم» من تقييم TodayLogic
        // الموسوم على المهمة عند الاستعلام، بلا مقطع
        // إضافي: الاستحقاق نفسه يقول «مستحقة اليوم» أو
        // «متأخرة • تاريخ»، والتذكير يقول «تذكير اليوم
        // HH:mm» ولو كان الاستحقاق لاحقاً. الاحتياط
        // بالحساب المباشر لبطاقة لم تمر بالاستعلام.
        boolean dueToday =
                !task.done
                        && !task.deleted
                        && ((task.todayReasons & TodayLogic.REASON_DUE_TODAY) != 0
                                || today.equals(task.dueDate));
        String due = MainTaskFormat.cardDueLabel(task, today, tomorrow, a.lang);
        if (dueToday) {
            appendMeta(sb, "📅 " + a.t("مستحقة اليوم"), a.amber, true);
        } else if (due != null) {
            boolean overdue = !task.done && task.dueDate.compareTo(today) < 0;
            appendMeta(sb, "📅 " + due, overdue ? a.red : a.muted, overdue);
        }
        String reminder = MainTaskFormat.todayReminderLabel(task, a.lang);
        if (reminder == null) {
            reminder = MainTaskFormat.reminderLabel(task, today, tomorrow, a.lang);
        }
        if (reminder != null) appendMeta(sb, reminder, a.amber, true);
        if (task.isRecurring()) {
            appendMeta(
                    sb,
                    "↻ " + RecurrenceLogic.label(task.recurrence, task.recurrenceInterval, a.lang),
                    a.indigo,
                    true);
        }
        if (task.tags != null && !task.tags.trim().isEmpty()) {
            appendMeta(sb, task.tags.trim(), a.muted, false);
        }
        if (task.focusMinutes > 0) {
            appendMeta(sb, I18n.tf(a, "🎯 %s د", task.focusMinutes), a.teal, true);
        }
        if (sb.length() == 0) return null;
        TextView tv = a.text("", 12, a.muted, false);
        tv.setText(sb);
        // سطران بدل قصّ آخر المقاطع عند خط كبير/بطاقة ضيقة.
        tv.setSingleLine(false);
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = a.lpMatch();
        lp.topMargin = a.dp(4);
        tv.setLayoutParams(lp);
        return tv;
    }

    static void appendMeta(SpannableStringBuilder sb, String segment, int color, boolean bold) {
        if (sb.length() > 0) sb.append("  •  ");
        int start = sb.length();
        // عزل وحدات/نسب داخل مقطع البيانات قبل تلوينه
        sb.append(DisplayLogic.protectUnits(segment));
        sb.setSpan(
                new ForegroundColorSpan(color),
                start,
                sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (bold) {
            sb.setSpan(
                    new StyleSpan(Typeface.BOLD),
                    start,
                    sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
