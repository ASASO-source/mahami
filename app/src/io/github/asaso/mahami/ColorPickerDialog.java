package io.github.asaso.mahami;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * حوار اختيار لون بصري سهل (6.10-beta): مربع تشبّع/سطوع وشريط درجات لونية باللمس (ColorPickerView)،
 * شبكة درجات جاهزة واسعة، معاينة اللون الحالي مقابل الجديد، وإدخال دقيق HEX/RGB ثانوي قابل للطي مع
 * تحقق ورسالة خطأ. الهدف أن يرى المستخدم اللون ويختاره بعينه لا بالتخمين عبر منزلقات قنوات.
 *
 * <p>الاستخدام من أي شاشة (المنسق يربطه برقائق طبقات الساعة): ColorPickerDialog.show(activity,
 * currentColor, "لون التركيز", new ColorPickerDialog.Listener() { public void onColorConfirmed(int
 * color) { ... احفظ ... } public void onColorPreview(int color) { ... معاينة حية ... } });
 *
 * <p>دلالات المستمع: onColorPreview معاينة مؤقتة أثناء الاختيار (لا تُحفظ)، وعند الإلغاء تُستدعى
 * مرة أخيرة باللون الابتدائي لاسترجاع المعاينة ثم onColorCancelled. التأكيد وحده نهائي. قناة الألفا
 * لا تتغير إلا بإدخال #AARRGGBB صراحة؛ المنتقي والدرجات الجاهزة و#RRGGBB وRGB كلها تحفظ ألفا اللون
 * الحالي.
 */
public final class ColorPickerDialog {
    private ColorPickerDialog() {}

    /** مستمع نتيجة الحوار؛ المعاينة والإلغاء اختياريان. */
    public interface Listener {
        /** ضغط المستخدم «تأكيد»: هذا اللون نهائي ويُحفظ. */
        void onColorConfirmed(int color);

        /**
         * معاينة حية مؤقتة عند كل تغيّر أثناء الاختيار، ومرة أخيرة باللون الابتدائي عند الإلغاء
         * لاسترجاعها. لا تحفظ هنا؛ الحفظ في onColorConfirmed فقط.
         */
        default void onColorPreview(int color) {}

        /** أُلغي الحوار (زر إلغاء/رجوع/لمس الخارج/إغلاق برمجي). */
        default void onColorCancelled() {}
    }

    /**
     * عرض الحوار من شاشة التطبيق (الثيم والخط والاتجاه منها). title مفتاح عربي يمر عبر I18n أو نص
     * مترجم جاهز، وnull أو فارغ يعني «اختر لوناً». listener قد يكون null. يعيد الحوار المعروض لمن
     * أراد إغلاقه برمجياً (يُعامل إلغاءً).
     */
    public static AlertDialog show(
            BaseActivity activity, int initialColor, String title, Listener listener) {
        return new Session(activity, activity, initialColor, title, listener).show();
    }

    /**
     * مثل show(BaseActivity...) لأي Activity؛ إن كانت من شاشات التطبيق استُخدم ثيمها، وإلا لوحة
     * افتراضية فاتحة.
     */
    public static AlertDialog show(
            Activity activity, int initialColor, String title, Listener listener) {
        BaseActivity base = activity instanceof BaseActivity ? (BaseActivity) activity : null;
        return new Session(activity, base, initialColor, title, listener).show();
    }

    private static final class Session {
        final Activity activity;
        final BaseActivity base;
        final int initialColor;
        final String title;
        final Listener listener;

        // لوحة الثيم (من BaseActivity أو افتراضية فاتحة)
        final int surface, surfaceAlt, ink, muted, border;
        final int teal, red;
        final float fontScale;
        final int layoutDir;
        final int cornerDp;

        int currentColor;
        int lastPreviewColor;
        boolean previewFired;
        boolean confirmed;
        boolean cancelNotified;

        ColorPickerView picker;
        TextView newSwatch;
        TextView newHexLabel;
        final List<TextView> swatchViews = new ArrayList<>();
        int[] swatchColors = new int[0];
        int selectedSwatch = -1;
        LinearLayout preciseBox;
        Button preciseToggle;
        EditText hexField;
        final EditText[] rgbFields = new EditText[3];
        TextView errorLabel;

        Session(
                Activity activity,
                BaseActivity base,
                int initialColor,
                String title,
                Listener listener) {
            this.activity = activity;
            this.base = base;
            this.initialColor = initialColor;
            this.currentColor = initialColor;
            this.lastPreviewColor = initialColor;
            this.title = title;
            this.listener = listener;
            if (base != null) {
                surface = base.surface;
                surfaceAlt = base.surfaceAlt;
                ink = base.ink;
                muted = base.muted;
                border = base.border;
                teal = base.teal;
                red = base.red;
                fontScale = UiPrefs.fontScale(base);
                layoutDir = base.layoutDir();
                cornerDp = base.display().cornerDp;
            } else {
                surface = 0xFFFFFFFF;
                surfaceAlt = 0xFFF3F4F6;
                ink = 0xFF111827;
                muted = 0xFF6B7280;
                border = 0xFFD1D5DB;
                teal = 0xFF0F766E;
                red = 0xFFDC2626;
                fontScale = 1f;
                layoutDir = View.LAYOUT_DIRECTION_LOCALE;
                cornerDp = 16;
            }
        }

        AlertDialog show() {
            AlertDialog.Builder builder =
                    base != null
                            ? new AlertDialog.Builder(base, base.dialogTheme())
                            : new AlertDialog.Builder(activity);
            builder.setTitle(
                            title == null || title.trim().isEmpty()
                                    ? t("اختر لوناً")
                                    : t(title.trim()))
                    .setView(buildContent())
                    .setPositiveButton(
                            t("تأكيد"),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int which) {
                                    confirmed = true;
                                    if (listener != null) {
                                        listener.onColorConfirmed(currentColor);
                                    }
                                }
                            })
                    .setNegativeButton(
                            t("إلغاء"),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int which) {
                                    notifyCancelled();
                                }
                            })
                    .setOnCancelListener(
                            new DialogInterface.OnCancelListener() {
                                @Override
                                public void onCancel(DialogInterface d) {
                                    notifyCancelled();
                                }
                            });
            AlertDialog dialog;
            if (base != null) {
                dialog = base.showSafeDialog(builder);
            } else {
                dialog = builder.create();
                dialog.show();
                Window window = dialog.getWindow();
                if (window != null) {
                    int width =
                            Math.min(
                                    dp(560),
                                    (int)
                                            (activity.getResources().getDisplayMetrics().widthPixels
                                                    * 0.94f));
                    window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
                    window.setSoftInputMode(
                            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
                    window.setBackgroundDrawable(
                            roundedBorder(surface, border, DisplayLogic.RADIUS_CARD, 1));
                }
            }
            // إغلاق برمجي بلا تأكيد = إلغاء يسترجع المعاينة
            dialog.setOnDismissListener(
                    new DialogInterface.OnDismissListener() {
                        @Override
                        public void onDismiss(DialogInterface d) {
                            notifyCancelled();
                        }
                    });
            return dialog;
        }

        private void notifyCancelled() {
            if (confirmed || cancelNotified) return;
            cancelNotified = true;
            if (listener == null) return;
            if (previewFired && lastPreviewColor != initialColor) {
                lastPreviewColor = initialColor;
                listener.onColorPreview(initialColor);
            }
            listener.onColorCancelled();
        }

        // ---------- بناء المحتوى ----------

        private View buildContent() {
            LinearLayout column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setLayoutDirection(layoutDir);
            column.setPadding(dp(18), dp(10), dp(18), dp(8));

            TextView hint =
                    text(
                            "المس مربع الألوان واسحب لاختيار "
                                    + "الدرجة، وحرّك شريط الدرجات اللونية، أو اختر "
                                    + "من الدرجات الجاهزة؛ واضغط اللون الحالي "
                                    + "للعودة إليه",
                            12.5f,
                            muted,
                            false);
            hint.setLineSpacing(0, 1.3f);
            column.addView(hint, lpMatch());

            column.addView(buildPreviewRow(), lpMatchTop(12));

            picker = new ColorPickerView(activity);
            picker.setFrameColor(border);
            picker.setAccentColor(teal);
            picker.setColor(initialColor);
            picker.setContentDescription(
                    t("مربع اختيار اللون باللمس") + " " + hexLabel(initialColor));
            picker.setOnColorChangedListener(
                    new ColorPickerView.OnColorChangedListener() {
                        @Override
                        public void onColorChanged(int color) {
                            setCurrentColor(color, true);
                        }
                    });
            column.addView(picker, lpMatchTop(14));

            TextView swatchesLabel = text("درجات جاهزة", 14, ink, true);
            column.addView(swatchesLabel, lpMatchTop(16));
            column.addView(buildSwatchGrid(), lpMatchTop(8));

            preciseToggle = secondaryButton("إدخال دقيق HEX وRGB", teal);
            updatePreciseToggleLabel(false);
            preciseToggle.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            boolean expand = preciseBox.getVisibility() != View.VISIBLE;
                            preciseBox.setVisibility(expand ? View.VISIBLE : View.GONE);
                            updatePreciseToggleLabel(expand);
                            if (expand) syncPreciseFields(true);
                        }
                    });
            column.addView(preciseToggle, lpMatchTop(16));
            preciseBox = buildPreciseBox();
            preciseBox.setVisibility(View.GONE);
            column.addView(preciseBox, lpMatchTop(8));

            ScrollView scroll = new ScrollView(activity);
            scroll.setLayoutDirection(layoutDir);
            scroll.setClipToPadding(false);
            scroll.addView(column);
            return scroll;
        }

        /** الحالي مقابل الجديد؛ ضغط الحالي يسترجع اللون الابتدائي. */
        private View buildPreviewRow() {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(layoutDir);

            LinearLayout currentColumn = previewColumn("اللون الحالي", false);
            TextView currentSwatch = (TextView) currentColumn.getChildAt(1);
            currentSwatch.setBackground(
                    roundedBorder(composite(initialColor), border, DisplayLogic.RADIUS_CONTROL, 1));
            currentSwatch.setClickable(true);
            currentSwatch.setFocusable(true);
            currentSwatch.setContentDescription(
                    t("العودة إلى اللون الحالي") + " " + hexLabel(initialColor));
            currentSwatch.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            setCurrentColor(initialColor, false);
                        }
                    });
            ((TextView) currentColumn.getChildAt(2)).setText(hexLabel(initialColor));
            row.addView(currentColumn, weighted());

            LinearLayout newColumn = previewColumn("اللون الجديد", true);
            newSwatch = (TextView) newColumn.getChildAt(1);
            newHexLabel = (TextView) newColumn.getChildAt(2);
            LinearLayout.LayoutParams newLp = weighted();
            newLp.setMarginStart(dp(12));
            row.addView(newColumn, newLp);
            refreshNewPreview();
            return row;
        }

        private LinearLayout previewColumn(String labelAr, boolean bold) {
            LinearLayout column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setLayoutDirection(layoutDir);
            TextView label = text(labelAr, 13, bold ? ink : muted, bold);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(2);
            column.addView(label, lpMatch());
            TextView swatch = new TextView(activity);
            column.addView(
                    swatch,
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
            TextView hex = textRaw("", 13, ink, true);
            hex.setGravity(Gravity.CENTER);
            hex.setTextDirection(View.TEXT_DIRECTION_LTR);
            hex.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            hex.setMaxLines(1);
            LinearLayout.LayoutParams hexLp = lpMatch();
            hexLp.topMargin = dp(4);
            column.addView(hex, hexLp);
            return column;
        }

        private void refreshNewPreview() {
            if (newSwatch == null) return;
            newSwatch.setBackground(
                    roundedBorder(composite(currentColor), teal, DisplayLogic.RADIUS_CONTROL, 2));
            newSwatch.setContentDescription(t("اللون الجديد") + " " + hexLabel(currentColor));
            newHexLabel.setText(hexLabel(currentColor));
        }

        /** شبكة درجات جاهزة بأهداف لمس 46dp+ تلتف حسب عرض الحوار. */
        private View buildSwatchGrid() {
            swatchColors = ClockColorLogic.presetSwatches();
            int dialogWidthDp =
                    Math.min(
                            560,
                            Math.round(
                                    activity.getResources().getDisplayMetrics().widthPixels
                                            * 0.94f
                                            / activity.getResources().getDisplayMetrics().density));
            int columns = Math.max(5, Math.min(10, (dialogWidthDp - 36) / 50));
            LinearLayout grid = new LinearLayout(activity);
            grid.setOrientation(LinearLayout.VERTICAL);
            grid.setLayoutDirection(layoutDir);
            LinearLayout row = null;
            for (int i = 0; i < swatchColors.length; i++) {
                if (i % columns == 0) {
                    row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setLayoutDirection(layoutDir);
                    grid.addView(row, lpMatch());
                }
                final int swatchColor = swatchColors[i];
                TextView swatch = new TextView(activity);
                swatch.setGravity(Gravity.CENTER);
                swatch.setTextSize(18 * fontScale);
                swatch.setTypeface(typeface(true));
                swatch.setIncludeFontPadding(false);
                swatch.setClickable(true);
                swatch.setFocusable(true);
                swatch.setContentDescription(ClockColorLogic.toHexRgb(swatchColor));
                swatch.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                haptic(v);
                                setCurrentColor(
                                        ClockColorLogic.withAlpha(
                                                swatchColor, ClockColorLogic.alpha(currentColor)),
                                        false);
                            }
                        });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(swatch, lp);
                swatchViews.add(swatch);
            }
            // خلايا فارغة تكمل آخر صف حتى لا تتمدد درجاته
            int remainder = swatchColors.length % columns;
            if (remainder != 0 && row != null) {
                for (int i = remainder; i < columns; i++) {
                    View filler = new View(activity);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
                    lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                    row.addView(filler, lp);
                }
            }
            for (int i = 0; i < swatchViews.size(); i++) {
                styleSwatch(i, false);
            }
            refreshSwatchSelection();
            return grid;
        }

        /** تمييز الدرجة المطابقة للون الحالي بحدّ وعلامة لا بلون فقط. */
        private void refreshSwatchSelection() {
            int match = -1;
            for (int i = 0; i < swatchColors.length; i++) {
                if ((swatchColors[i] & 0xFFFFFF) == (currentColor & 0xFFFFFF)) {
                    match = i;
                    break;
                }
            }
            if (match == selectedSwatch && match >= 0) return;
            if (selectedSwatch >= 0) {
                styleSwatch(selectedSwatch, false);
            }
            selectedSwatch = match;
            if (selectedSwatch >= 0) {
                styleSwatch(selectedSwatch, true);
            }
            if (match < 0) {
                // لا مطابقة: تأكد أن كل الخلايا بلا تمييز قديم
                for (int i = 0; i < swatchViews.size(); i++) {
                    styleSwatch(i, false);
                }
            }
        }

        private void styleSwatch(int index, boolean selected) {
            TextView swatch = swatchViews.get(index);
            int color = swatchColors[index];
            swatch.setBackground(
                    roundedBorder(
                            color,
                            selected ? teal : border,
                            DisplayLogic.RADIUS_CONTROL,
                            selected ? 3 : 1));
            swatch.setText(selected ? "✓" : "");
            swatch.setTextColor(ClockColorLogic.readableTextOn(color));
        }

        // ---------- إدخال دقيق ثانوي ----------

        private LinearLayout buildPreciseBox() {
            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(layoutDir);

            LinearLayout hexRow = new LinearLayout(activity);
            hexRow.setOrientation(LinearLayout.HORIZONTAL);
            hexRow.setLayoutDirection(layoutDir);
            hexRow.setGravity(Gravity.CENTER_VERTICAL);
            hexField = inputField("قيمة HEX مثل #2DD4BF");
            hexField.setTextDirection(View.TEXT_DIRECTION_LTR);
            hexField.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            hexField.setInputType(
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            hexField.setContentDescription(t("قيمة لون HEX للطبقة المختارة"));
            hexRow.addView(hexField, weighted());
            Button applyHex = secondaryButton("تطبيق اللون", teal);
            LinearLayout.LayoutParams applyLp = lpWrap();
            applyLp.setMarginStart(dp(8));
            applyHex.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            applyHexField();
                        }
                    });
            hexRow.addView(applyHex, applyLp);
            box.addView(hexRow, lpMatch());

            TextView rgbCaption = text("قيم RGB من 0 إلى 255", 13, muted, false);
            box.addView(rgbCaption, lpMatchTop(12));
            String[] channelNames = {"الأحمر R", "الأخضر G", "الأزرق B"};
            LinearLayout rgbRow = new LinearLayout(activity);
            rgbRow.setOrientation(LinearLayout.HORIZONTAL);
            rgbRow.setLayoutDirection(layoutDir);
            for (int i = 0; i < 3; i++) {
                LinearLayout channelColumn = new LinearLayout(activity);
                channelColumn.setOrientation(LinearLayout.VERTICAL);
                channelColumn.setLayoutDirection(layoutDir);
                TextView label = text(channelNames[i], 12.5f, ink, false);
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(2);
                channelColumn.addView(label, lpMatch());
                EditText field = inputField(channelNames[i]);
                field.setHint(i == 0 ? "R" : i == 1 ? "G" : "B");
                field.setGravity(Gravity.CENTER);
                field.setTextDirection(View.TEXT_DIRECTION_LTR);
                field.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                field.setInputType(InputType.TYPE_CLASS_NUMBER);
                field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(3)});
                field.setContentDescription(t(channelNames[i]));
                rgbFields[i] = field;
                LinearLayout.LayoutParams fieldLp = lpMatch();
                fieldLp.topMargin = dp(4);
                channelColumn.addView(field, fieldLp);
                LinearLayout.LayoutParams columnLp = weighted();
                if (i > 0) columnLp.setMarginStart(dp(8));
                rgbRow.addView(channelColumn, columnLp);
            }
            box.addView(rgbRow, lpMatchTop(6));

            Button applyRgb = secondaryButton("تطبيق RGB", teal);
            applyRgb.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            applyRgbFields();
                        }
                    });
            box.addView(applyRgb, lpMatchTop(10));

            errorLabel = textRaw("", 12.5f, red, false);
            errorLabel.setLineSpacing(0, 1.3f);
            errorLabel.setVisibility(View.GONE);
            box.addView(errorLabel, lpMatchTop(8));
            return box;
        }

        private void updatePreciseToggleLabel(boolean expanded) {
            preciseToggle.setText((expanded ? "▾ " : "▸ ") + t("إدخال دقيق HEX وRGB"));
        }

        private void applyHexField() {
            String raw = hexField.getText().toString().trim();
            String candidate = raw.startsWith("#") ? raw : "#" + raw;
            Integer parsed = ClockColorLogic.tryParseHex(candidate);
            if (parsed == null) {
                String message =
                        t("صيغة HEX غير صالحة: اكتب " + "#RRGGBB أو #AARRGGBB بأرقام سداسية عشرية");
                hexField.setError(message);
                showError(message);
                return;
            }
            hexField.setError(null);
            int color = parsed.intValue();
            if (candidate.length() == 7) {
                // #RRGGBB لا يمس الألفا؛ #AARRGGBB وحده يغيّرها
                color = ClockColorLogic.withAlpha(color, ClockColorLogic.alpha(currentColor));
            }
            setCurrentColor(color, false);
            syncPreciseFields(true);
        }

        private void applyRgbFields() {
            int[] channels = new int[3];
            for (int i = 0; i < 3; i++) {
                String raw = rgbFields[i].getText().toString().trim();
                Integer value = parseChannel(raw);
                if (value == null) {
                    String message =
                            t(
                                    "قيم RGB غير صالحة: اكتب "
                                            + "أعداداً صحيحة من 0 إلى 255 في "
                                            + "الحقول الثلاثة");
                    rgbFields[i].setError(message);
                    showError(message);
                    return;
                }
                rgbFields[i].setError(null);
                channels[i] = value.intValue();
            }
            setCurrentColor(
                    ClockColorLogic.argb(
                            ClockColorLogic.alpha(currentColor),
                            channels[0],
                            channels[1],
                            channels[2]),
                    false);
            syncPreciseFields(true);
        }

        private Integer parseChannel(String raw) {
            if (raw.isEmpty() || raw.length() > 3) return null;
            for (int i = 0; i < raw.length(); i++) {
                char c = raw.charAt(i);
                if (c < '0' || c > '9') return null;
            }
            int value = Integer.parseInt(raw);
            return value <= 255 ? Integer.valueOf(value) : null;
        }

        private void showError(String message) {
            errorLabel.setText(message);
            errorLabel.setVisibility(View.VISIBLE);
        }

        private void hideError() {
            if (errorLabel != null) {
                errorLabel.setVisibility(View.GONE);
            }
        }

        /** مزامنة حقول الدقة مع اللون دون مقاطعة كتابة جارية. */
        private void syncPreciseFields(boolean force) {
            if (hexField != null && (force || !hexField.hasFocus())) {
                hexField.setText(hexLabel(currentColor));
            }
            for (int i = 0; i < 3; i++) {
                if (rgbFields[i] != null && (force || !rgbFields[i].hasFocus())) {
                    rgbFields[i].setText(
                            String.valueOf(ClockColorLogic.channel(currentColor, i + 1)));
                }
            }
        }

        // ---------- قمع تغيّر اللون ----------

        private void setCurrentColor(int color, boolean fromPicker) {
            currentColor = color;
            if (!fromPicker && picker != null) {
                picker.setColor(color);
            }
            if (picker != null) {
                picker.setContentDescription(t("مربع اختيار اللون باللمس") + " " + hexLabel(color));
            }
            refreshNewPreview();
            refreshSwatchSelection();
            syncPreciseFields(false);
            hideError();
            if (color != lastPreviewColor) {
                lastPreviewColor = color;
                previewFired = true;
                if (listener != null) {
                    listener.onColorPreview(color);
                }
            }
        }

        /** تركيب شبه الشفاف فوق سطح بديل لمعاينة صادقة تقريباً. */
        private int composite(int color) {
            return ClockColorLogic.compositeOver(color, surfaceAlt);
        }

        private String hexLabel(int color) {
            return ClockColorLogic.formatHex(color, ClockColorLogic.alpha(color) != 255);
        }

        // ---------- أدوات واجهة محلية (ثيم المضيف أو افتراضي) ----------

        private String t(String arabic) {
            return I18n.t(activity, arabic);
        }

        private int dp(float value) {
            return Math.round(value * activity.getResources().getDisplayMetrics().density);
        }

        private void haptic(View view) {
            if (base != null) base.haptic(view);
        }

        private Typeface typeface(boolean bold) {
            if (base != null) return base.appFont(bold);
            return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        }

        private TextView text(String labelAr, float sizeSp, int color, boolean bold) {
            return textRaw(t(labelAr), sizeSp, color, bold);
        }

        private TextView textRaw(String value, float sizeSp, int color, boolean bold) {
            TextView tv = new TextView(activity);
            tv.setText(value);
            tv.setTextSize(sizeSp * fontScale);
            tv.setTextColor(color);
            tv.setTypeface(typeface(bold));
            tv.setIncludeFontPadding(false);
            tv.setLineSpacing(0, 1.22f);
            tv.setLayoutDirection(layoutDir);
            return tv;
        }

        private Button secondaryButton(String labelAr, int color) {
            Button button = new Button(activity);
            button.setText(t(labelAr));
            button.setTextSize(15 * fontScale);
            button.setTextColor(color);
            button.setTypeface(typeface(false));
            button.setIncludeFontPadding(false);
            button.setAllCaps(false);
            button.setSingleLine(false);
            button.setMaxLines(2);
            button.setLineSpacing(0, 1.15f);
            button.setMinHeight(dp(48));
            button.setPadding(dp(12), dp(8), dp(12), dp(8));
            button.setLayoutDirection(layoutDir);
            button.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL, 1));
            return button;
        }

        private EditText inputField(String hintAr) {
            EditText field = new EditText(activity);
            field.setHint(t(hintAr));
            field.setTypeface(typeface(false));
            field.setTextSize(15 * fontScale);
            field.setTextColor(ink);
            field.setHintTextColor(muted);
            field.setLayoutDirection(layoutDir);
            field.setPadding(dp(14), dp(10), dp(14), dp(10));
            field.setIncludeFontPadding(false);
            field.setMinHeight(dp(48));
            field.setSingleLine(true);
            field.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL, 1));
            return field;
        }

        private GradientDrawable roundedBorder(int fill, int stroke, int radiusDp, int strokeDp) {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setColor(fill);
            drawable.setCornerRadius(dp(DisplayLogic.scaledCorner(radiusDp, cornerDp)));
            drawable.setStroke(Math.max(1, dp(strokeDp)), stroke);
            return drawable;
        }

        private LinearLayout.LayoutParams lpMatch() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        private LinearLayout.LayoutParams lpMatchTop(int topDp) {
            LinearLayout.LayoutParams lp = lpMatch();
            lp.topMargin = dp(topDp);
            return lp;
        }

        private LinearLayout.LayoutParams lpWrap() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        private LinearLayout.LayoutParams weighted() {
            return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        }
    }
}
