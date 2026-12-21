package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * قوالب ساعة الذكاء (0.6.68): خمسة أشكال فقط والجديد يمسح الأقدم، وحفظ ما يعجب المستخدم في قائمته
 * الخاصة. القائمتان في صفحتين منبثقتين كمنتقي الأصوات، مع عارض ساعة أعلى المنبثقة يعرض المحدد.
 */
final class AiClockUi {

    private AiClockUi() {}

    /** زر بإطار واضح يبقى ظاهراً مع أي ثيم أو ألوان. */
    private static Button framed(BaseActivity a, String label, int color) {
        Button b = a.smallButton(label, color);
        b.setBackground(a.roundedBorder(a.surface, color, 12, 1));
        b.setPadding(a.dp(6), a.dp(2), a.dp(6), a.dp(2));
        return b;
    }

    /** لون مختار شفاف خفيف. */
    private static int selectedFill(BaseActivity a) {
        return android.graphics.Color.argb(
                46,
                android.graphics.Color.red(a.teal),
                android.graphics.Color.green(a.teal),
                android.graphics.Color.blue(a.teal));
    }

    static View buildSection(final BaseActivity a, final Runnable onChanged) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(a.layoutDir());
        card.setBackground(a.cardBackground(false));
        card.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(14));
        a.applyCardElevation(card);
        card.addView(a.text("🤖 قوالب الذكاء الاصطناعي", 16, a.ink, true), a.lpMatch());
        card.addView(
                a.text(
                        "ستة أشكال فقط والجديد يمسح الأقدم. احفظ ما يعجبك في قائمتك الخاصة فلا"
                                + " يضيع.",
                        12.5f,
                        a.muted,
                        false),
                a.lpMatchTop(4));
        Button aiButton =
                a.secondaryButton(
                        a.t("قوالب الذكاء") + " (" + ClockStore.loadGeneratedTemplates(a).size() + "/6)",
                        a.teal);
        aiButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showPopup(a, true, onChanged);
                    }
                });
        card.addView(aiButton, a.lpMatchTop(10));
        Button mineButton =
                a.secondaryButton(
                        a.t("قوالبي المحفوظة") + " (" + ClockStore.loadTemplates(a).size() + ")",
                        a.indigo);
        mineButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showPopup(a, false, onChanged);
                    }
                });
        card.addView(mineButton, a.lpMatchTop(8));
        return card;
    }

    /** صفحة منبثقة كمنتقي الأصوات: عارض نهائي وشبكة ثلاثية بمعاينة لكل شكل. */
    private static void showPopup(
            final BaseActivity a, final boolean generated, final Runnable onChanged) {
        final List<ClockTemplateLogic.Template> list =
                generated ? ClockStore.loadGeneratedTemplates(a) : ClockStore.loadTemplates(a);
        final String previousApplied = ClockStore.generatedAppliedName(a);
        final ClockTemplateLogic.Template[] selected = {null};
        for (ClockTemplateLogic.Template t : list) {
            if (t.name != null && t.name.equals(previousApplied)) selected[0] = t;
        }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(a.layoutDir());
        box.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(2));
        final TimerClockView preview = new TimerClockView(a);
        preview.setPreviewTemplate(selected[0]);
        box.addView(
                preview,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.dp(175)));
        final TextView selectedName =
                a.text(selected[0] == null ? "" : selected[0].name, 14, a.teal, true);
        selectedName.setGravity(Gravity.CENTER);
        box.addView(selectedName, a.lpMatchTop(2));
        if (list.isEmpty()) {
            box.addView(
                    a.text(
                            generated
                                    ? "لا قوالب ذكاء بعد — اطلب من المساعد تغيير شكل المؤقت."
                                    : "لا قوالب محفوظة بعد — احفظ شكلاً من قوالب الذكاء.",
                            13,
                            a.muted,
                            false),
                    a.lpMatchTop(10));
        }
        ScrollView scroll = new ScrollView(a);
        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutDirection(a.layoutDir());
        final List<LinearLayout> cells = new ArrayList<>();
        for (int i = 0; i < list.size(); i += 3) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(a.layoutDir());
            for (int j = i; j < Math.min(i + 3, list.size()); j++) {
                final ClockTemplateLogic.Template template = list.get(j);
                final LinearLayout cell = new LinearLayout(a);
                cells.add(cell);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setLayoutDirection(a.layoutDir());
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(a.dp(6), a.dp(8), a.dp(6), a.dp(8));
                boolean isSelected = template == selected[0];
                cell.setBackground(
                        a.roundedBorder(
                                isSelected ? selectedFill(a) : a.surfaceAlt,
                                isSelected ? a.teal : a.border,
                                16,
                                isSelected ? 2 : 1));
                TimerClockView mini = new TimerClockView(a);
                mini.setPreviewTemplate(template);
                cell.addView(
                        mini,
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(72)));
                TextView name = a.text(template.name, 11, a.ink, true);
                name.setGravity(Gravity.CENTER);
                name.setMaxLines(1);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cell.addView(name, a.lpMatchTop(4));
                Button choose = framed(a, isSelected ? "✓ مختار" : "اختيار", a.teal);
                choose.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                selected[0] = template;
                                selectedName.setText(a.t(template.name));
                                preview.setPreviewTemplate(template);
                                for (LinearLayout c : cells) {
                                    c.setBackground(
                                            a.roundedBorder(a.surfaceAlt, a.border, 16, 1));
                                }
                                cell.setBackground(
                                        a.roundedBorder(selectedFill(a), a.teal, 16, 2));
                            }
                        });
                cell.addView(choose, a.lpMatchTop(4));
                View.OnClickListener pick =
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                choose.performClick();
                            }
                        };
                cell.setOnClickListener(pick);
                mini.setOnClickListener(pick);
                name.setOnClickListener(pick);
                LinearLayout actions = new LinearLayout(a);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                actions.setLayoutDirection(a.layoutDir());
                if (generated) {
                    Button save = framed(a, "حفظ", a.indigo);
                    save.setOnClickListener(
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    saveAsMine(a, template, onChanged);
                                }
                            });
                    actions.addView(
                            save,
                            new LinearLayout.LayoutParams(
                                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
                Button delete = framed(a, "حذف", a.red);
                delete.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                List<ClockTemplateLogic.Template> current =
                                        new ArrayList<>(
                                                generated
                                                        ? ClockStore.loadGeneratedTemplates(a)
                                                        : ClockStore.loadTemplates(a));
                                for (int k = current.size() - 1; k >= 0; k--) {
                                    if (template.name != null
                                            && template.name.equals(current.get(k).name)) {
                                        current.remove(k);
                                    }
                                }
                                if (generated) {
                                    ClockStore.saveGeneratedTemplates(a, current);
                                } else {
                                    ClockStore.saveTemplates(a, current);
                                }
                                if (template.name != null
                                        && template.name.equals(
                                                ClockStore.generatedAppliedName(a))) {
                                    ClockStore.setGeneratedAppliedName(a, null);
                                }
                                cell.setVisibility(View.GONE);
                                a.toast(a.t("حُذف القالب."));
                                onChanged.run();
                            }
                        });
                actions.addView(
                        delete,
                        new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                cell.addView(actions, a.lpMatchTop(4));
                LinearLayout.LayoutParams cellLp =
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cellLp.setMarginStart(a.dp(3));
                cellLp.setMarginEnd(a.dp(3));
                cellLp.topMargin = a.dp(6);
                row.addView(cell, cellLp);
            }
            grid.addView(row, a.lpMatch());
        }
        scroll.addView(grid);
        box.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.dp(330)));
        Button revert = framed(a, "رجوع لليدوي", a.teal);
        revert.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        selected[0] = null;
                        selectedName.setText("");
                        preview.setPreviewTemplate(null);
                    }
                });
        box.addView(revert, a.lpMatchTop(6));
        new AlertDialog.Builder(a, a.dialogTheme())
                .setTitle(a.t(generated ? "قوالب الذكاء الاصطناعي" : "قوالبي المحفوظة"))
                .setView(box)
                .setPositiveButton(
                        a.t("تأكيد الاختيار"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (selected[0] == null) {
                                    ClockStore.setGeneratedAppliedName(a, null);
                                } else if (generated) {
                                    ClockStore.setGeneratedAppliedName(a, selected[0].name);
                                } else {
                                    List<ClockTemplateLogic.Template> gen =
                                            new ArrayList<>(ClockStore.loadGeneratedTemplates(a));
                                    ClockStore.saveGeneratedTemplates(
                                            a,
                                            ClockTemplateLogic.add(gen, selected[0], true));
                                    ClockStore.setGeneratedAppliedName(a, selected[0].name);
                                }
                                onChanged.run();
                            }
                        })
                .setNegativeButton(a.t("إلغاء"), null)
                .show();
    }

    private static void saveAsMine(
            final BaseActivity a,
            final ClockTemplateLogic.Template template,
            final Runnable onChanged) {
        final EditText input = new EditText(a);
        input.setText(template.name);
        input.setSelectAllOnFocus(true);
        input.setHint(a.t("اسم القالب"));
        input.setLayoutDirection(a.layoutDir());
        new AlertDialog.Builder(a, a.dialogTheme())
                .setTitle(a.t("حفظ قالب الذكاء باسمي"))
                .setView(input)
                .setPositiveButton(
                        a.t("حفظ"),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                String name = input.getText().toString().trim();
                                if (name.isEmpty()) {
                                    a.toast(a.t("اكتب اسماً للقالب."));
                                    return;
                                }
                                ClockTemplateLogic.Template mine =
                                        new ClockTemplateLogic.Template(
                                                name,
                                                template.styleId,
                                                template.geometry,
                                                template.colors);
                                String error = ClockTemplateLogic.validate(mine);
                                if (error != null) {
                                    a.toast(error);
                                    return;
                                }
                                List<ClockTemplateLogic.Template> mineList =
                                        new ArrayList<>(ClockStore.loadTemplates(a));
                                for (int i = mineList.size() - 1; i >= 0; i--) {
                                    if (name.equals(mineList.get(i).name)) {
                                        mineList.remove(i);
                                    }
                                }
                                mineList.add(mine);
                                ClockStore.saveTemplates(a, mineList);
                                a.toast(I18n.tf(a, "حُفظ «%s» في قوالبك الخاصة.", name));
                                onChanged.run();
                            }
                        })
                .setNegativeButton(a.t("إلغاء"), null)
                .show();
    }
}
