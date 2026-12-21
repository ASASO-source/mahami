package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** عادات ومشاريع وخطة صباحية ومراجعة مسائية (5.0). */
public class ProductivityActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    private TaskDb db;

    /**
     * ثبات التمرير (6.12-beta): هيكل ثابت وعمود يُملأ في مكانه بمرساة محفوظة، فلا عودة للأعلى عند
     * إنجاز عادة أو أرشفتها أو إضافتها أو العودة للشاشة.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    private LinearLayout shellColumn;
    private boolean resumedOnce = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new TaskDb(this);
        scrollKeeper.restoreState(savedInstanceState, "productivityScroll");
        setContentView(buildUi());
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        scrollKeeper.saveState(outState, "productivityScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!resumedOnce) {
            resumedOnce = true;
        } else {
            rebuild();
        }
    }

    private void rebuild() {
        if (shellColumn == null) {
            setContentView(buildUi());
            return;
        }
        scrollKeeper.beginRebuild(shellColumn);
        shellColumn.removeAllViews();
        fillColumn(shellColumn);
        scrollKeeper.endRebuild(false);
    }

    private <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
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
        root.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // بلا شريط تنقل (0.6.17): شاشة فرعية برجوع واضح.
        shellColumn = column;
        scrollKeeper.attach(scroll, column);
        fillColumn(column);
        applyInsets(root);
        return root;
    }

    private void fillColumn(LinearLayout column) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = backButton();
        header.addView(back, lpWrap());
        TextView title = oneLine(text("عادات ومشاريع", 21, ink, true));
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginStart(dp(8));
        header.addView(title, titleLp);
        column.addView(header, lpMatch());

        // خطة صباحية ومراجعة مسائية محلياً
        column.addView(sectionTitle("خطة اليوم"), lpMatchTop(10));
        LinearLayout planCard = card();
        TextView morning = text(DailyReview.morningText(this), 14, ink, false);
        morning.setLineSpacing(0, 1.35f);
        planCard.addView(morning, lpMatch());
        TextView evening = text(DailyReview.eveningText(this), 14, muted, false);
        evening.setLineSpacing(0, 1.35f);
        planCard.addView(evening, lpMatchTop(10));
        column.addView(planCard, lpMatchTop(8));

        // العادات
        column.addView(sectionTitle("العادات اليومية"), lpMatchTop(10));
        String today = DailyReview.today();
        List<TaskDb.Habit> habits = db.habits();
        if (habits.isEmpty()) {
            column.addView(
                    infoNote(
                            "العادات",
                            "لا عادات بعد.",
                            "لا عادات بعد. أضف عادة يومية صغيرة وابدأ سلسلتك."),
                    lpMatchTop(6));
        }
        for (final TaskDb.Habit habit : habits) {
            java.util.Set<String> days = db.habitDoneDays(habit.uuid);
            ProductivityLogic.HabitStats stats =
                    ProductivityLogic.habitStats(days, System.currentTimeMillis());
            LinearLayout c = card();
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(layoutDir());
            row.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox box = new CheckBox(this);
            box.setChecked(stats.doneToday);
            box.setContentDescription(habit.title);
            box.setOnCheckedChangeListener(
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton b, boolean checked) {
                            db.setHabitDone(habit.uuid, DailyReview.today(), checked);
                            haptic(b);
                            rebuild();
                        }
                    });
            row.addView(box);
            TextView name = oneLine(text(habit.title, 15, ink, true));
            row.addView(
                    name,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button archive = smallButton("أرشفة", red);
            archive.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            new AlertDialog.Builder(ProductivityActivity.this, dialogTheme())
                                    .setTitle(t("أرشفة العادة؟"))
                                    .setMessage(habit.title)
                                    .setPositiveButton(
                                            t("حذف"),
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface d, int w) {
                                                    db.archiveHabit(habit.uuid);
                                                    rebuild();
                                                }
                                            })
                                    .setNegativeButton(t("إلغاء"), null)
                                    .show();
                        }
                    });
            row.addView(archive);
            c.addView(row, lpMatch());
            c.addView(
                    oneLine(
                            text(
                                    tf(
                                            "🔥 سلسلة حالية: %s يوم • الأطول: %s"
                                                    + " • التزام 7 أيام: %s٪ • 30 يوماً: %s٪",
                                            stats.currentStreak,
                                            stats.longestStreak,
                                            Math.round(stats.adherence7 * 100),
                                            Math.round(stats.adherence30 * 100)),
                                    12.5f,
                                    stats.doneToday ? teal : muted,
                                    false)),
                    lpMatchTop(4));
            column.addView(c, lpMatchTop(8));
        }
        Button addHabit = primaryButton("+ عادة جديدة");
        addHabit.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showAddHabit();
                    }
                });
        column.addView(addHabit, lpMatchTop(10));

        // المشاريع
        column.addView(sectionTitle("المشاريع"), lpMatchTop(10));
        List<ProductivityLogic.ProjectStats> projects =
                ProductivityLogic.projectStats(db.getVisibleTasks(), System.currentTimeMillis());
        boolean anyProject = false;
        for (ProductivityLogic.ProjectStats p : projects) {
            if (ProductivityLogic.NO_PROJECT.equals(p.project)) continue;
            anyProject = true;
            LinearLayout c = card();
            c.addView(oneLine(text(p.project, 15, ink, true)));
            c.addView(
                    oneLine(
                            text(
                                    tf(
                                                    "%s/%s مكتملة (%s٪) • مفتوحة: %s",
                                                    p.done, p.total, p.completionPercent(), p.open)
                                            + (p.overdue > 0 ? tf(" • متأخرة: %s", p.overdue) : "")
                                            + (p.nextDueDate != null
                                                    ? tf(" • الأقرب: %s", p.nextDueDate)
                                                    : ""),
                                    12.5f,
                                    p.overdue > 0 ? red : muted,
                                    false)),
                    lpMatchTop(2));
            ProgressBar bar =
                    new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(p.completionPercent());
            styleProgressBar(bar, p.overdue > 0 ? amber : teal);
            c.addView(bar, lpMatchTop(6));
            column.addView(c, lpMatchTop(8));
        }
        if (!anyProject) {
            column.addView(
                    infoNote(
                            "المشاريع",
                            "لا مشاريع بعد.",
                            "لا مشاريع بعد. اكتب اسم مشروع في حوار أي مهمة وستتجمع هنا."),
                    lpMatchTop(6));
        }
    }

    private void showAddHabit() {
        final EditText field = inputField("مثال: قراءة 10 دقائق", false, false);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        wrap.setPadding(dp(16), dp(4), dp(16), dp(0));
        wrap.addView(field, lpMatch());
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("عادة جديدة"))
                        .setView(wrap)
                        .setPositiveButton(
                                t("حفظ"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        String title = field.getText().toString().trim();
                                        if (title.isEmpty()) {
                                            toast("اكتب اسم العادة");
                                            return;
                                        }
                                        db.addHabit(title);
                                        rebuild();
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }
}
