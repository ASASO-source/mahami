package io.github.asaso.mahami;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * منتقي أيقونة/لون تصنيف أو مشروع (0.6.28، مسار 3) — مكوّن جديد مستقل يبنيه المضيف داخل حواره
 * القائم عند الوصل، فلا يفرض حواراً ولا نصوصاً: التسميات تأتي عبر Labeler (I18n عند المضيف)
 * والألوان من ثيمه، والاختيار يعود بمفاتيح نصية ("" = تلقائي) جاهزة لـ CategoryIconLogic.withStyle.
 *
 * <p>التخطيط: معاينة ثابتة أعلى (لا تقفز عند الاختيار)، خلية «تلقائي» ثم شبكة أيقونات ٦ في الصف
 * بهدف لمس 44dp، ثم صف ألوان لوحة + «لون الأيقونة» التلقائي. كل أيقونة/لون داخل مربع مستقل بحواف
 * ناعمة وفراغ واضح بين المربعات (0.6.31)، والاختيار النشط إطار قوي فقط: لا تعتيم ولا تكبير لبقية
 * الخيارات ولا تغيير أحجام/مواضع، فلا يضطرب التمرير. المضيف يلفّه بـ ScrollView إن ضاق الحوار،
 * ويحفظ عند تأكيده هو (المنتقي لا يكتب أي تخزين).
 */
public final class CategoryIconPicker {

    private CategoryIconPicker() {}

    /** ترجمة تسمية عربية مصدرية (I18n.t عند المضيف). */
    public interface Labeler {
        String label(String arabicKey);
    }

    public interface Listener {
        /** iconKey/colorKey فارغان = تلقائي (استنتاج/افتراضي). */
        void onPicked(String iconKey, String colorKey);
    }

    /** حالة اختيار قابلة للقراءة عند تأكيد الحوار المضيف. */
    public static class Selection {
        public String iconKey = "";
        public String colorKey = "";
    }

    /**
     * بناء المنتقي. inferredIconKey ما سيُعرض عند «تلقائي» (من inferIconKey لاسم الحقل الحالي) حتى
     * ترى المعاينة الحقيقة لا أيقونة عامة مضللة.
     */
    public static View build(
            final Context context,
            final int kind,
            final String name,
            final Selection selection,
            final int surfaceArgb,
            final int inkArgb,
            final Labeler labeler,
            final Listener listener) {
        final String inferred = CategoryIconLogic.inferIconKey(kind, name);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);

        // معاينة ثابتة الموضع والحجم أعلى المنتقي
        LinearLayout previewRow = new LinearLayout(context);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        final CategoryIconView preview = new CategoryIconView(context);
        preview.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
        previewRow.addView(
                preview, new LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)));
        final TextView previewLabel = new TextView(context);
        previewLabel.setTextColor(inkArgb);
        previewLabel.setTextSize(14);
        // اسم طويل لا يدفع المعاينة خارج الحوار: عرض موزون
        // داخل الصف، سطران كحد أقصى ثم نقاط، والاسم الكامل
        // في وصف الوصول (يُحدَّث مع كل اختيار في refresh)
        previewLabel.setMaxLines(2);
        previewLabel.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.setMarginStart(dp(context, 10));
        previewRow.addView(previewLabel, labelLp);
        LinearLayout.LayoutParams previewLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        previewLp.bottomMargin = dp(context, 6);
        root.addView(previewRow, previewLp);

        final List<CategoryIconView> iconCells = new ArrayList<>();
        final List<String> iconCellKeys = new ArrayList<>();
        final List<View> colorCells = new ArrayList<>();
        final List<String> colorCellKeys = new ArrayList<>();
        final List<GradientDrawable> colorDrawables = new ArrayList<>();

        final Runnable refresh =
                new Runnable() {
                    @Override
                    public void run() {
                        String icon = selection.iconKey.isEmpty() ? inferred : selection.iconKey;
                        String color =
                                selection.colorKey.isEmpty()
                                        ? CategoryIconLogic.defaultColorKey(icon)
                                        : selection.colorKey;
                        preview.setIconKey(icon);
                        preview.setColorArgb(CategoryIconLogic.colorArgb(color));
                        preview.setSurfaceArgb(surfaceArgb);
                        String nameText =
                                name == null || name.trim().isEmpty()
                                        ? labeler.label(
                                                kind == CategoryIconLogic.KIND_PROJECT
                                                        ? "مشروع"
                                                        : "تصنيف")
                                        : name.trim();
                        String previewText =
                                nameText
                                        + " — "
                                        + labeler.label(CategoryIconLogic.labelKeyAr(icon))
                                        + (selection.iconKey.isEmpty()
                                                ? " (" + labeler.label("تلقائي") + ")"
                                                : "");
                        previewLabel.setText(previewText);
                        previewLabel.setContentDescription(previewText);
                        for (int i = 0; i < iconCells.size(); i++) {
                            String cellKey = iconCellKeys.get(i);
                            iconCells.get(i).setSelectedRing(cellKey.equals(selection.iconKey));
                            String cellColor =
                                    selection.colorKey.isEmpty()
                                            ? CategoryIconLogic.defaultColorKey(
                                                    cellKey.isEmpty() ? inferred : cellKey)
                                            : selection.colorKey;
                            iconCells.get(i).setColorArgb(CategoryIconLogic.colorArgb(cellColor));
                        }
                        for (int i = 0; i < colorCells.size(); i++) {
                            boolean chosen = colorCellKeys.get(i).equals(selection.colorKey);
                            // إطار نشط قوي بلون حبر المضيف، وبقية
                            // الألوان بكامل وضوحها: لا تعتيم ولا تكبير
                            // يزيح المواضع. غير النشط حدّ شعري فقط حتى
                            // لا يذوب لون فاتح في سطح فاتح.
                            String cellKey = colorCellKeys.get(i);
                            int idleBorder =
                                    cellKey.isEmpty()
                                            ? inkArgb
                                            : CategoryIconLogic.readableInkArgb(
                                                    CategoryIconLogic.colorArgb(cellKey),
                                                    surfaceArgb);
                            float frame =
                                    CategoryIconLogic.selectedFrameWidthPx(
                                            dp(context, 36),
                                            context.getResources().getDisplayMetrics().density);
                            colorDrawables
                                    .get(i)
                                    .setStroke(
                                            chosen
                                                    ? Math.round(frame)
                                                    : Math.max(1, dp(context, 1)),
                                            chosen ? inkArgb : idleBorder);
                        }
                    }
                };

        // شبكة الأيقونات: خلية تلقائي ثم كل المفاتيح بترتيبها
        List<String> allIcons = new ArrayList<>();
        allIcons.add("");
        for (String key : CategoryIconLogic.ICON_KEYS) {
            allIcons.add(key);
        }
        LinearLayout row = null;
        for (int i = 0; i < allIcons.size(); i++) {
            if (i % 6 == 0) {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                root.addView(row);
            }
            final String key = allIcons.get(i);
            final CategoryIconView cell = new CategoryIconView(context);
            cell.setShape(CategoryIconView.SHAPE_ROUNDED_SQUARE);
            cell.setTileInsetFraction(CategoryIconLogic.TILE_INSET_FRACTION);
            cell.setIconKey(key.isEmpty() ? inferred : key);
            String cellColor =
                    selection.colorKey.isEmpty()
                            ? CategoryIconLogic.defaultColorKey(key.isEmpty() ? inferred : key)
                            : selection.colorKey;
            cell.setColorArgb(CategoryIconLogic.colorArgb(cellColor));
            cell.setSurfaceArgb(surfaceArgb);
            cell.setContentDescription(
                    key.isEmpty()
                            ? labeler.label("تلقائي")
                            : labeler.label(CategoryIconLogic.labelKeyAr(key)));
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            selection.iconKey = key;
                            refresh.run();
                            if (listener != null) {
                                listener.onPicked(selection.iconKey, selection.colorKey);
                            }
                        }
                    });
            iconCells.add(cell);
            iconCellKeys.add(key);
            row.addView(cell, new LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)));
        }

        // صف الألوان: تلقائي (لون الأيقونة) ثم اللوحة الخفيفة
        LinearLayout colorRow = null;
        List<String> allColors = new ArrayList<>();
        allColors.add("");
        for (String key : CategoryIconLogic.COLOR_KEYS) {
            allColors.add(key);
        }
        for (int i = 0; i < allColors.size(); i++) {
            if (i % 7 == 0) {
                colorRow = new LinearLayout(context);
                colorRow.setOrientation(LinearLayout.HORIZONTAL);
                colorRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams colorRowLp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                colorRowLp.topMargin = dp(context, i == 0 ? 10 : 2);
                root.addView(colorRow, colorRowLp);
            }
            final String key = allColors.get(i);
            TextView dot = new TextView(context);
            dot.setGravity(Gravity.CENTER);
            dot.setText(key.isEmpty() ? "A" : "");
            dot.setTextColor(inkArgb);
            // «A» علامة تلقائي داخل مربع ثابت الحجم: بالـ dp
            // لا sp حتى لا تدخل إطار مربعها عند خط نظام كبير
            // (وصف الوصول يحمل المعنى كاملاً)
            dot.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            dot.setIncludeFontPadding(false);
            // مربع مستقل بحواف ناعمة منكمش داخل خلية اللمس،
            // فينشأ فراغ واضح بين المربعات دون تصغير اللمس
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(context, 36) * CategoryIconLogic.TILE_CORNER_FRACTION);
            bg.setColor(key.isEmpty() ? surfaceArgb : CategoryIconLogic.colorArgb(key));
            int swatchInset = Math.round(dp(context, 36) * CategoryIconLogic.TILE_INSET_FRACTION);
            dot.setBackground(new InsetDrawable(bg, swatchInset));
            colorDrawables.add(bg);
            dot.setContentDescription(
                    key.isEmpty() ? labeler.label("لون تلقائي") : labeler.label(colorLabelAr(key)));
            dot.setClickable(true);
            dot.setFocusable(true);
            dot.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            selection.colorKey = key;
                            refresh.run();
                            if (listener != null) {
                                listener.onPicked(selection.iconKey, selection.colorKey);
                            }
                        }
                    });
            colorCells.add(dot);
            colorCellKeys.add(key);
            colorRow.addView(dot, new LinearLayout.LayoutParams(dp(context, 36), dp(context, 36)));
        }

        refresh.run();
        return root;
    }

    private static String colorLabelAr(String key) {
        for (int i = 0; i < CategoryIconLogic.COLOR_KEYS.length; i++) {
            if (CategoryIconLogic.COLOR_KEYS[i].equals(key)) {
                return CategoryIconLogic.COLOR_LABELS_AR[i];
            }
        }
        return key;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
