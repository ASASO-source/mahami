package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** إحصائيات التركيز: اليوم والأسبوع والجولات والهدف اليومي. */
public class StatsActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    /**
     * ثبات التمرير (6.12-beta): هيكل ثابت وعمود يُملأ في مكانه بمرساة محفوظة، فلا عودة للأعلى عند
     * تغيير العرض أو الهدف أو العودة للشاشة.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    private LinearLayout shellColumn;
    private boolean resumedOnce = false;
    private View statsRoot;

    private DrawerUi drawerUi;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (drawerUi == null) return super.dispatchTouchEvent(event);
        return drawerUi.dispatchTouchEvent(
                event,
                new DrawerUi.TouchFallback() {
                    @Override
                    public boolean dispatch(android.view.MotionEvent ev) {
                        return dispatchToBase(ev);
                    }
                });
    }

    private boolean dispatchToBase(android.view.MotionEvent event) {
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected boolean isSwipeNavBlocked() {
        return drawerUi != null && drawerUi.isSwipeNavBlocked();
    }

    @Override
    public void onBackPressed() {
        // لا بحث في الإحصائيات (0.6.29): الدرج ثم الرجوع
        if (drawerUi != null && drawerUi.handleBackPressed()) return;
        super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (drawerUi != null) drawerUi.onConfigurationChanged(newConfig);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scrollKeeper.restoreState(savedInstanceState, "statsScroll");
        drawerUi = new DrawerUi(this, DrawerLogic.SECTION_STATS, new DrawerUi.Host() {});
        setContentView(buildUi());
        drawerUi.attach(statsRoot);
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        scrollKeeper.saveState(outState, "statsScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (drawerUi != null) drawerUi.onResume();
        FocusStore.advanceIfDue(this);
        if (!resumedOnce) {
            resumedOnce = true;
        } else {
            rebuild();
        }
    }

    @Override
    protected void onDestroy() {
        if (drawerUi != null) drawerUi.detach();
        super.onDestroy();
    }

    private void rebuild() {
        if (shellColumn == null) {
            setContentView(buildUi());
            if (drawerUi != null) drawerUi.attach(statsRoot);
            return;
        }
        scrollKeeper.beginRebuild(shellColumn);
        shellColumn.removeAllViews();
        fillColumn(shellColumn);
        scrollKeeper.endRebuild(false);
    }

    private String dayString(Calendar cal) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(layoutDir());
        root.setBackgroundColor(bg);
        statsRoot = root;
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        CardStyleUi.applyHeaderPadding(this, header, false);
        header.addView(drawerUi.menuButton(ink));
        TextView statsTitle = text("الإحصائيات", CardStyleLogic.headerTitleSp(false), ink, true);
        statsTitle.setMaxLines(2);
        LinearLayout.LayoutParams statsTitleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        statsTitleLp.setMarginStart(dp(2));
        header.addView(statsTitle, statsTitleLp);
        root.addView(header, lpMatch());
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setGravity(Gravity.TOP);
        column.setPadding(dp(16), dp(12), dp(16), dp(36));
        scroll.addView(column);
        root.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildBottomNav("stats"), lpMatch());
        shellColumn = column;
        scrollKeeper.attach(scroll, column);
        fillColumn(column);
        applyInsets(root);
        return root;
    }

    private void fillColumn(LinearLayout column) {
        // طريقة عرض الإحصائيات (6.6-beta، محفوظة محلياً)
        final int statsView = UiPrefs.statsView(this);
        Button viewButton =
                secondaryButton(
                        tf(
                                "%s: %s ▾",
                                t("العرض"), t(BackgroundLogic.STATS_VIEW_NAMES_AR[statsView])),
                        teal);
        viewButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        showViewModeDialog(
                                "طريقة عرض الإحصائيات",
                                BackgroundLogic.STATS_VIEW_NAMES_AR,
                                statsView,
                                new ViewModeChoice() {
                                    @Override
                                    public void onChosen(int index) {
                                        UiPrefs.setStatsView(StatsActivity.this, index);
                                        rebuild();
                                    }
                                });
                    }
                });
        column.addView(viewButton, lpMatchTop(8));

        Calendar todayCal = Calendar.getInstance();
        String today = dayString(todayCal);
        Calendar weekStart = Calendar.getInstance();
        weekStart.add(Calendar.DAY_OF_YEAR, -6);
        Calendar startOfToday = Calendar.getInstance();
        startOfToday.set(Calendar.HOUR_OF_DAY, 0);
        startOfToday.set(Calendar.MINUTE, 0);
        startOfToday.set(Calendar.SECOND, 0);
        startOfToday.set(Calendar.MILLISECOND, 0);

        TaskDb db = new TaskDb(this);
        int todayMinutes;
        int weekMinutes;
        int roundsToday;
        int completedToday;
        int completedTotal;
        List<String[]> recent;
        int[] last7 = new int[7];
        String[] last7Labels = new String[7];
        int[] last30 = new int[30];
        String[] last30Labels = new String[30];
        try {
            todayMinutes = db.focusMinutesOn(today);
            weekMinutes = db.focusMinutesBetween(dayString(weekStart), today);
            roundsToday = db.focusRoundsOn(today);
            completedToday = db.completedSince(startOfToday.getTimeInMillis());
            completedTotal = db.counts(today)[1];
            recent = db.recentFocusSessions(10);
            SimpleDateFormat dayLabel = new SimpleDateFormat("EEEE", I18n.localeFor(lang));
            for (int i = 0; i < 7; i++) {
                Calendar cal = Calendar.getInstance();
                cal.add(Calendar.DAY_OF_YEAR, -(6 - i));
                last7[i] = db.focusMinutesOn(dayString(cal));
                last7Labels[i] = i == 6 ? t("اليوم") : dayLabel.format(cal.getTime());
            }
            SimpleDateFormat shortDay = new SimpleDateFormat("d/M", Locale.US);
            for (int i = 0; i < 30; i++) {
                Calendar cal = Calendar.getInstance();
                cal.add(Calendar.DAY_OF_YEAR, -(29 - i));
                last30[i] = db.focusMinutesOn(dayString(cal));
                last30Labels[i] = shortDay.format(cal.getTime());
            }
        } finally {
            db.close();
        }

        // بطاقات الأرقام
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setLayoutDirection(layoutDir());
        row1.addView(statCard("تركيز اليوم", formatMinutes(todayMinutes)), weighted());
        row1.addView(
                statCard("تركيز آخر 7 أيام", formatMinutes(weekMinutes)), weightedWithMargin());
        column.addView(row1, lpMatchTop(10));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutDirection(layoutDir());
        row2.addView(statCard("جولات بومودورو اليوم", String.valueOf(roundsToday)), weighted());
        row2.addView(
                statCard(
                        "مهام مكتملة اليوم", tf("%s (المجموع %s)", completedToday, completedTotal)),
                weightedWithMargin());
        column.addView(row2, lpMatchTop(8));

        // الهدف اليومي
        int goal = AppPrefs.dailyGoalMinutes(this);
        LinearLayout goalCard = card();
        LinearLayout goalRow = new LinearLayout(this);
        goalRow.setOrientation(LinearLayout.HORIZONTAL);
        goalRow.setLayoutDirection(layoutDir());
        goalRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView goalTitle = oneLine(text("هدف التركيز اليومي", 15, ink, true));
        goalRow.addView(
                goalTitle,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button editGoal = smallButton("تعديل الهدف", indigo);
        editGoal.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showGoalDialog();
                    }
                });
        goalRow.addView(editGoal);
        goalCard.addView(goalRow);

        int percent = goal > 0 ? Math.min(100, todayMinutes * 100 / goal) : 0;
        TextView goalText =
                text(
                        tf(
                                        "%s من %s (%s٪)",
                                        formatMinutes(todayMinutes), formatMinutes(goal), percent)
                                + (todayMinutes >= goal ? t(" — حققت هدفك اليوم، أحسنت") : ""),
                        14,
                        todayMinutes >= goal ? teal : muted,
                        todayMinutes >= goal);
        goalText.setMaxLines(2);
        goalText.setEllipsize(TextUtils.TruncateAt.END);
        goalCard.addView(goalText, lpMatchTop(6));
        ProgressBar progress =
                new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(goal);
        progress.setProgress(Math.min(todayMinutes, goal));
        styleProgressBar(progress, todayMinutes >= goal ? teal : indigo);
        goalCard.addView(progress, lpMatchTop(8));
        column.addView(goalCard, lpMatchTop(10));

        boolean showChart = statsView != BackgroundLogic.STATS_SUMMARY;
        boolean showDetailed = statsView == BackgroundLogic.STATS_DETAILED;
        if (showChart) {
            column.addView(compactSection("رسم التركيز الأسبوعي"));
            LinearLayout weekChartCard = card();
            weekChartCard.addView(
                    new BarChartView(
                            this,
                            last7,
                            last7Labels,
                            teal,
                            muted,
                            surfaceAlt,
                            rtl(),
                            t("دقائق التركيز آخر 7 أيام")),
                    lpMatch());
            column.addView(weekChartCard, lpMatchTop(8));
            column.addView(compactSection("رسم التركيز الشهري"));
            LinearLayout monthChartCard = card();
            monthChartCard.addView(
                    new BarChartView(
                            this,
                            last30,
                            last30Labels,
                            indigo,
                            muted,
                            surfaceAlt,
                            rtl(),
                            t("دقائق التركيز آخر 30 يوماً")),
                    lpMatch());
            column.addView(monthChartCard, lpMatchTop(8));
        }
        if (showDetailed) {
            column.addView(compactSection("الالتزام بالهدف"));
            column.addView(commitmentCard(last7, last30, goal), lpMatchTop(8));
        }
        if (!showDetailed) {
            return;
        }

        // آخر 7 أيام
        column.addView(compactSection("آخر 7 أيام"));
        int max = 1;
        for (int v : last7) max = Math.max(max, v);
        for (int i = 0; i < 7; i++) {
            LinearLayout dayRow = new LinearLayout(this);
            dayRow.setOrientation(LinearLayout.HORIZONTAL);
            dayRow.setLayoutDirection(layoutDir());
            dayRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = text(last7Labels[i], 12.5f, muted, false);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            dayRow.addView(
                    label,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
            ProgressBar bar =
                    new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(max);
            bar.setProgress(last7[i]);
            styleProgressBar(bar, i == 6 ? teal : indigo);
            LinearLayout.LayoutParams barLp =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
            barLp.setMarginStart(dp(8));
            dayRow.addView(bar, barLp);
            TextView value = oneLine(text(tf("%s د", last7[i]), 12.5f, ink, true));
            LinearLayout.LayoutParams valueLp = lpWrap();
            valueLp.setMarginStart(dp(8));
            dayRow.addView(value, valueLp);
            column.addView(dayRow, lpMatchTop(6));
        }

        // إحصائيات أعمق (5.0)
        column.addView(compactSection("إحصائيات أعمق"));
        {
            TaskDb db2 = new TaskDb(this);
            try {
                java.util.List<Task> visible = db2.getVisibleTasks();
                int doneWeek = 0, open = 0, doneAll = 0;
                long weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000;
                java.util.Map<String, Integer> byCategory = new java.util.TreeMap<>();
                java.util.Map<String, Integer> byProject = new java.util.TreeMap<>();
                for (Task t : visible) {
                    if (t.done) {
                        doneAll++;
                        if (t.completedAt >= weekAgo) doneWeek++;
                    } else open++;
                    String cat =
                            t.category == null || t.category.isEmpty() ? "بلا تصنيف" : t.category;
                    byCategory.put(cat, byCategory.containsKey(cat) ? byCategory.get(cat) + 1 : 1);
                    if (t.project != null && !t.project.isEmpty()) {
                        byProject.put(
                                t.project,
                                byProject.containsKey(t.project)
                                        ? byProject.get(t.project) + 1
                                        : 1);
                    }
                }
                int[] hourMinutes = new int[24];
                for (long[] sess : db2.focusSessionsRaw()) {
                    Calendar c = Calendar.getInstance();
                    c.setTimeInMillis(sess[0]);
                    hourMinutes[c.get(Calendar.HOUR_OF_DAY)] += (int) sess[1];
                }
                int bestHour = -1, bestVal = 0;
                for (int h = 0; h < 24; h++) {
                    if (hourMinutes[h] > bestVal) {
                        bestVal = hourMinutes[h];
                        bestHour = h;
                    }
                }
                LinearLayout deep = card();
                int total = open + doneAll;
                int rate = total > 0 ? doneAll * 100 / total : 0;
                TextView deepSummary =
                        text(
                                tf(
                                                "أُكمل هذا الأسبوع: %s مهمة\n"
                                                        + "معدل الإكمال الكلي: %s٪ (%s من %s)",
                                                doneWeek, rate, doneAll, total)
                                        + (bestHour >= 0
                                                ? tf(
                                                        "\nأفضل وقت تركيزك: حول الساعة %s:00 "
                                                                + "(%s دقيقة إجمالاً)",
                                                        bestHour, bestVal)
                                                : t("\nأفضل وقت تركيز: لا جلسات كافية بعد")),
                                14,
                                ink,
                                false);
                deepSummary.setLineSpacing(0, 1.3f);
                deep.addView(deepSummary, lpMatch());
                StringBuilder cats = new StringBuilder(t("توزيع التصنيفات:"));
                for (java.util.Map.Entry<String, Integer> e : byCategory.entrySet()) {
                    cats.append("\n• ").append(tf("%s: %s", t(e.getKey()), e.getValue()));
                }
                if (!byProject.isEmpty()) {
                    cats.append("\n").append(t("المشاريع:"));
                    for (java.util.Map.Entry<String, Integer> e : byProject.entrySet()) {
                        cats.append("\n• ").append(tf("%s: %s", e.getKey(), e.getValue()));
                    }
                }
                TextView catsView = text(cats.toString(), 13, muted, false);
                catsView.setLineSpacing(0, 1.3f);
                deep.addView(catsView, lpMatchTop(8));
                Button prod = secondaryButton("عادات ومشاريع وخطة اليوم", indigo);
                prod.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                android.content.Intent intent = new android.content.Intent();
                                intent.setClassName(
                                        StatsActivity.this, "io.github.asaso.mahami.ProductivityActivity");
                                startActivity(intent);
                            }
                        });
                deep.addView(prod, lpMatchTop(10));
                column.addView(deep, lpMatchTop(8));
            } finally {
                db2.close();
            }
        }

        // أحدث الجلسات
        column.addView(compactSection("أحدث جلسات التركيز"));
        if (recent.isEmpty()) {
            column.addView(
                    infoNote(
                            "جلسات التركيز",
                            "لا جلسات مسجلة بعد.",
                            "لا جلسات مسجلة بعد. ابدأ أول جولة بومودورو من قسم «التركيز» وستظهر"
                                + " هنا."),
                    lpMatchTop(8));
        } else {
            for (String[] session : recent) {
                LinearLayout sessionCard = card();
                String title =
                        session[0] == null || session[0].isEmpty() ? "تركيز عام" : session[0];
                sessionCard.addView(oneLine(text(title, 15, ink, true)));
                TextView sessionLine =
                        oneLine(
                                text(
                                        formatMinutes(Integer.parseInt(session[1]))
                                                + " • "
                                                + session[2],
                                        12.5f,
                                        muted,
                                        false));
                // آخر سطر في البطاقة/الشاشة: حشوة خط كاملة ضد القصّ
                sessionLine.setIncludeFontPadding(true);
                sessionCard.addView(sessionLine, lpMatchTop(2));
                column.addView(sessionCard, lpMatchTop(8));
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

    private LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout.LayoutParams weightedWithMargin() {
        LinearLayout.LayoutParams lp = weighted();
        lp.setMarginStart(dp(8));
        return lp;
    }

    private View statCard(String label, String value) {
        LinearLayout c = card();
        TextView labelView = text(label, 12.5f, muted, true);
        labelView.setMaxLines(2);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(labelView, lpMatch());
        TextView valueView = text(value, 18, ink, true);
        valueView.setMaxLines(2);
        valueView.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(valueView, lpMatchTop(4));
        return c;
    }

    /** بطاقة التزام: بلوغ الهدف، متوسط، أفضل يوم، سلسلة أيام. */
    private View commitmentCard(int[] last7, int[] last30, int goal) {
        LinearLayout card = card();
        int total30 = 0;
        for (int m : last30) total30 += m;
        int best = BackgroundLogic.bestDayIndex(last30);
        StringBuilder sb = new StringBuilder();
        sb.append(tf("%s: %s", t("دقائق التركيز آخر 30 يوماً"), formatMinutes(total30)));
        sb.append("\n")
                .append(
                        tf(
                                "%s: %s",
                                t("متوسط التركيز اليومي"),
                                formatMinutes(BackgroundLogic.averageMinutes(last30))));
        sb.append("\n")
                .append(
                        tf(
                                "%s: %s",
                                t("الالتزام بالهدف آخر 7 أيام"),
                                tf("%s٪", BackgroundLogic.adherencePct(last7, goal))));
        sb.append("\n")
                .append(
                        tf(
                                "%s: %s",
                                t("الالتزام بالهدف آخر 30 يوماً"),
                                tf("%s٪", BackgroundLogic.adherencePct(last30, goal))));
        sb.append("\n")
                .append(
                        tf(
                                "%s: %s",
                                t("سلسلة أيام بلوغ الهدف"),
                                BackgroundLogic.goalStreak(last30, goal)));
        if (best >= 0) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_YEAR, -(29 - best));
            sb.append("\n")
                    .append(
                            tf(
                                    "%s: %s",
                                    t("أفضل يوم تركيز"),
                                    dayString(cal) + " (" + formatMinutes(last30[best]) + ")"));
        }
        TextView body = text(sb.toString(), 14, ink, false);
        body.setLineSpacing(0, 1.35f);
        card.addView(body, lpMatch());
        return card;
    }

    /**
     * رسم أعمدة مرسوم برمجياً (Canvas فقط): أعمدة مدوّرة، قيمة فوق الأعمدة القليلة، وتسميات تحتها
     * بمعدل يناسب العدد. الترتيب الزمني يبدأ من جهة البداية (يميناً في RTL).
     */
    private static final class BarChartView extends View {
        private final int[] values;
        private final String[] labels;
        private final int barColor;
        private final int labelColor;
        private final int trackColor;
        private final boolean rtl;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        BarChartView(
                Context context,
                int[] values,
                String[] labels,
                int barColor,
                int labelColor,
                int trackColor,
                boolean rtl,
                String description) {
            super(context);
            this.values = values;
            this.labels = labels;
            this.barColor = barColor;
            this.labelColor = labelColor;
            this.trackColor = trackColor;
            this.rtl = rtl;
            setContentDescription(description);
            setMinimumHeight(Math.round(150 * context.getResources().getDisplayMetrics().density));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = Math.round(150 * getResources().getDisplayMetrics().density);
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || values.length == 0) return;
            float density = getResources().getDisplayMetrics().density;
            float labelH = 20 * density;
            float valueH = values.length <= 7 ? 18 * density : 0;
            float chartH = h - labelH - valueH - 8 * density;
            int max = 1;
            for (int v : values) max = Math.max(max, v);
            float slot = w / (float) values.length;
            float barW = Math.max(3 * density, slot * 0.58f);
            int labelStep = values.length <= 7 ? 1 : Math.max(1, values.length / 6);
            // خطوط شبكة أفقية خفيفة عند الربع والنصف وثلاثة الأرباع
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, density * 0.75f));
            paint.setColor(BackgroundLogic.withAlpha(labelColor, 45));
            for (int q = 1; q <= 3; q++) {
                float gy = valueH + chartH * q / 4f;
                canvas.drawLine(0, gy, w, gy, paint);
            }
            paint.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < values.length; i++) {
                int visual = rtl ? values.length - 1 - i : i;
                float cx = slot * visual + slot / 2f;
                float barH = chartH * BackgroundLogic.barFraction(values[i], max);
                if (values[i] > 0 && barH < 4 * density) {
                    barH = 4 * density;
                }
                float top = valueH + (chartH - barH);
                // مسار خلفي كامل الارتفاع يقرأ نسبة العمود،
                // وعمود اليوم (الأخير زمنياً) بكامل اللون وبقية
                // الأعمدة مخففة قليلاً لتمييزه دون تغيير البيانات.
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(trackColor);
                canvas.drawRoundRect(
                        new RectF(cx - barW / 2f, valueH, cx + barW / 2f, valueH + chartH),
                        barW / 2f,
                        barW / 2f,
                        paint);
                if (barH > 0) {
                    paint.setColor(
                            i == values.length - 1
                                    ? barColor
                                    : BackgroundLogic.withAlpha(barColor, 190));
                    canvas.drawRoundRect(
                            new RectF(cx - barW / 2f, top, cx + barW / 2f, valueH + chartH),
                            barW / 2f,
                            barW / 2f,
                            paint);
                }
                if (values.length <= 7) {
                    paint.setColor(labelColor);
                    paint.setTextSize(11 * density);
                    paint.setFakeBoldText(i == values.length - 1);
                    canvas.drawText(String.valueOf(values[i]), cx, top - 4 * density, paint);
                    paint.setFakeBoldText(false);
                }
                if (i % labelStep == 0 || i == values.length - 1) {
                    paint.setColor(labelColor);
                    paint.setTextSize(10.5f * density);
                    String label = labels[i] == null ? "" : labels[i];
                    if (label.length() > 9) {
                        label = label.substring(0, 9);
                    }
                    // لا تُقصّ تسمية الطرفين عند حافة الرسم
                    float half = paint.measureText(label) / 2f;
                    float labelX = Math.max(half, Math.min(w - half, cx));
                    canvas.drawText(label, labelX, h - 5 * density, paint);
                }
            }
            // خط قاعدة
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, density));
            paint.setColor(BackgroundLogic.withAlpha(labelColor, 110));
            canvas.drawLine(0, valueH + chartH, w, valueH + chartH, paint);
        }
    }

    private void showGoalDialog() {
        final EditText field = inputField("الهدف بالدقائق (5–1440)", false, false);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setText(String.valueOf(AppPrefs.dailyGoalMinutes(this)));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(layoutDir());
        wrap.setPadding(dp(16), dp(4), dp(16), dp(0));
        wrap.addView(field, lpMatch());
        showSafeDialog(
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle(t("هدف التركيز اليومي"))
                        .setView(wrap)
                        .setPositiveButton(
                                t("حفظ"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        try {
                                            int minutes =
                                                    Integer.parseInt(
                                                            field.getText().toString().trim());
                                            AppPrefs.setDailyGoalMinutes(
                                                    StatsActivity.this, minutes);
                                            toast("حُفظ الهدف اليومي");
                                            rebuild();
                                        } catch (NumberFormatException e) {
                                            toast("اكتب عدد دقائق صحيحاً");
                                        }
                                    }
                                })
                        .setNegativeButton(t("إلغاء"), null));
    }
}
