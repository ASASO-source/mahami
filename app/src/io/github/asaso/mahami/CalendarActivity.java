package io.github.asaso.mahami;

import android.content.Intent;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * تقويم شهري عربي (الأسبوع يبدأ السبت): نقطة/عدد المهام المفتوحة لكل يوم، المتأخرات بلون مختلف،
 * وضغط يوم يعرض مهامه أسفل الشبكة مع إضافة لذلك اليوم. ضغط مهمة يفتحها في MainActivity عبر extra
 * باسم open_task_uuid.
 */
public class CalendarActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    private static final String[] MONTHS_AR = {
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    };
    // بداية الأسبوع السبت
    private static final String[] WEEKDAYS_AR = {
        "السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة"
    };
    private static final String[] WEEKDAYS_EN = {"Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri"};

    private TaskDb db;
    private Calendar shownMonth; // أول يوم في الشهر المعروض
    private String selectedDay; // yyyy-MM-dd

    /**
     * ثبات التمرير (6.12-beta): render يعيد ملء الشبكة والمهام والمواعيد في مكانها؛ الحارس يحفظ
     * المرساة فلا يقفز العرض عند اختيار يوم أو تبديل شهر أو العودة، والتركيز لا يهرب لأول زر بعد
     * إزالة خلية اليوم.
     */
    private final ScrollStabilityLogic.Keeper scrollKeeper = new ScrollStabilityLogic.Keeper();

    private TextView monthTitle;
    private LinearLayout gridContainer;
    private TextView dayTitle;
    private LinearLayout dayTasksContainer;
    private LinearLayout deviceEventsContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new TaskDb(this);
        shownMonth = Calendar.getInstance();
        shownMonth.set(Calendar.DAY_OF_MONTH, 1);
        zeroTime(shownMonth);
        selectedDay = todayString();
        if (savedInstanceState != null) {
            long monthMillis = savedInstanceState.getLong("calendarMonth", 0L);
            if (monthMillis > 0L) {
                shownMonth.setTimeInMillis(monthMillis);
                shownMonth.set(Calendar.DAY_OF_MONTH, 1);
                zeroTime(shownMonth);
            }
            String savedDay = savedInstanceState.getString("calendarDay");
            if (savedDay != null && !savedDay.isEmpty()) {
                selectedDay = savedDay;
            }
        }
        scrollKeeper.restoreState(savedInstanceState, "calendarScroll");
        setContentView(buildUi());
        render();
        scrollKeeper.restoreAfterLayout();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (shownMonth != null) {
            outState.putLong("calendarMonth", shownMonth.getTimeInMillis());
        }
        outState.putString("calendarDay", selectedDay);
        scrollKeeper.saveState(outState, "calendarScroll");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private static void zeroTime(Calendar cal) {
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
    }

    private String todayString() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(Calendar.getInstance().getTime());
    }

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);
        root.setLayoutDirection(layoutDir());

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        root.addView(
                column,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ترويسة مدمجة بلا تدرّج ضخم — كسائر الشاشات
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setLayoutDirection(layoutDir());
        header.setGravity(Gravity.TOP);
        header.setPadding(dp(16), dp(12), dp(16), dp(4));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(layoutDir());
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        // شاشة فرعية بلا شريط تنقل (0.6.17): رجوع واضح.
        titleRow.addView(backButton(), lpWrap());
        TextView title = oneLine(text("التقويم", 21, ink, true));
        titleRow.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button todayButton = headerChip("اليوم");
        todayButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        shownMonth = Calendar.getInstance();
                        shownMonth.set(Calendar.DAY_OF_MONTH, 1);
                        zeroTime(shownMonth);
                        selectedDay = todayString();
                        render();
                    }
                });
        titleRow.addView(todayButton);
        header.addView(titleRow);
        column.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(layoutDir());
        body.setGravity(Gravity.TOP);
        body.setPadding(dp(16), dp(8), dp(16), dp(36));

        // تنقّل الأشهر: في RTL «السابق» يميناً و«التالي» يساراً بصرياً عبر ترتيب الصف
        LinearLayout monthRow = new LinearLayout(this);
        monthRow.setOrientation(LinearLayout.HORIZONTAL);
        monthRow.setLayoutDirection(layoutDir());
        monthRow.setGravity(Gravity.CENTER_VERTICAL);
        Button prev = navButton(rtl() ? "›" : "‹");
        prev.setContentDescription(t("الشهر السابق"));
        prev.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        shownMonth.add(Calendar.MONTH, -1);
                        render();
                    }
                });
        monthTitle = oneLine(text("", 17, ink, true));
        monthTitle.setGravity(Gravity.CENTER);
        Button next = navButton(rtl() ? "‹" : "›");
        next.setContentDescription(t("الشهر التالي"));
        next.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        shownMonth.add(Calendar.MONTH, 1);
                        render();
                    }
                });
        monthRow.addView(prev);
        monthRow.addView(
                monthTitle,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        monthRow.addView(next);
        body.addView(monthRow);

        // أسماء أيام الأسبوع (السبت أولاً)
        LinearLayout weekdayRow = new LinearLayout(this);
        weekdayRow.setOrientation(LinearLayout.HORIZONTAL);
        weekdayRow.setLayoutDirection(layoutDir());
        LinearLayout.LayoutParams weekdayLp = lpMatch();
        weekdayLp.topMargin = dp(10);
        String[] weekdays = WEEKDAYS_AR;
        for (String day : weekdays) {
            TextView tv = oneLine(text(day, 12, muted, true));
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(2), dp(2), dp(2), dp(2));
            weekdayRow.addView(
                    tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        body.addView(weekdayRow, weekdayLp);

        gridContainer = new LinearLayout(this);
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        gridContainer.setLayoutDirection(layoutDir());
        // ارتفاع محجوز لستة صفوف دائماً: شهر بخمسة صفوف لا
        // يسحب مهام اليوم لأعلى، وشهر بستة لا يدفعها لأسفل.
        gridContainer.setMinimumHeight(dp(6 * 54));
        body.addView(gridContainer);

        // مهام اليوم المحدد
        dayTitle = oneLine(text("", 16, ink, true));
        LinearLayout.LayoutParams dayTitleLp = lpWrap();
        dayTitleLp.topMargin = dp(12);
        body.addView(dayTitle, dayTitleLp);

        dayTasksContainer = new LinearLayout(this);
        dayTasksContainer.setOrientation(LinearLayout.VERTICAL);
        dayTasksContainer.setLayoutDirection(layoutDir());
        // مساحة محجوزة لصف مهمة واحد على الأقل حتى لا يقفز
        // ما تحتها بين يوم فارغ ويوم فيه مهام.
        dayTasksContainer.setMinimumHeight(dp(64));
        LinearLayout.LayoutParams tasksLp = lpMatch();
        tasksLp.topMargin = dp(8);
        body.addView(dayTasksContainer, tasksLp);

        Button addForDay = primaryButton("+ إضافة مهمة لهذا اليوم");
        LinearLayout.LayoutParams addLp = lpMatch();
        addLp.topMargin = dp(10);
        addForDay.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        Intent intent = new Intent(CalendarActivity.this, MainActivity.class);
                        intent.putExtra("preset_due_date", selectedDay);
                        intent.addFlags(
                                Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        startActivity(intent);
                    }
                });
        body.addView(addForDay, addLp);

        // مواعيد تقويم الجهاز اليوم (5.0، صلاحية اختيارية)
        TextView devTitle = oneLine(text("مواعيد تقويم جهازك اليوم", 16, ink, true));
        LinearLayout.LayoutParams devLp = lpWrap();
        devLp.topMargin = dp(16);
        body.addView(devTitle, devLp);
        deviceEventsContainer = new LinearLayout(this);
        deviceEventsContainer.setOrientation(LinearLayout.VERTICAL);
        deviceEventsContainer.setLayoutDirection(layoutDir());
        deviceEventsContainer.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams devContLp = lpMatch();
        devContLp.topMargin = dp(8);
        body.addView(deviceEventsContainer, devContLp);

        scroll.addView(body);
        scrollKeeper.attach(scroll, body);
        // بلا شريط تنقل (0.6.17): التمرير حتى حواف النظام.
        column.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        applyInsets(root);
        return root;
    }

    /** تسمية سطر واحد مع قصّ … بدل كسر النص وتضخيم الارتفاع. */
    private <T extends TextView> T oneLine(T view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private Button headerChip(String label) {
        Button b = new Button(this);
        b.setText(DisplayLogic.protectUnits(label));
        b.setTextSize(13);
        b.setTextColor(teal);
        b.setTypeface(appFont(true));
        applyTextDefaults(b, DisplayLogic.TEXT_LABEL);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setAllCaps(false);
        applyLabelAutoSize(b, 13f);
        int padV = dp(DisplayLogic.labelPadVDp(6, 13f, effectiveFontScale(), lang));
        b.setPadding(dp(12), padV, dp(12), padV);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setBackground(roundedBorder(surface, border, 999));
        return b;
    }

    private Button navButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(20);
        b.setTextColor(teal);
        b.setIncludeFontPadding(false);
        b.setSingleLine(true);
        b.setAllCaps(false);
        b.setMinWidth(dp(48));
        b.setMinimumWidth(dp(48));
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(8), dp(2), dp(8), dp(2));
        b.setBackground(roundedBorder(surface, border, 14));
        return b;
    }

    private void render() {
        if (gridContainer == null) return;
        scrollKeeper.beginRebuild(gridContainer, dayTasksContainer, deviceEventsContainer);
        renderDeviceEvents();
        int month = shownMonth.get(Calendar.MONTH);
        int year = shownMonth.get(Calendar.YEAR);
        monthTitle.setText(
                "ar".equals(lang)
                        ? MONTHS_AR[month] + " " + year
                        : new SimpleDateFormat("MMMM yyyy", I18n.localeFor(lang))
                                .format(shownMonth.getTime()));

        Calendar first = (Calendar) shownMonth.clone();
        int daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH);
        // إزاحة أول يوم: السبت=0 ... الجمعة=6
        int offset = first.get(Calendar.DAY_OF_WEEK) % 7;

        Calendar last = (Calendar) first.clone();
        last.set(Calendar.DAY_OF_MONTH, daysInMonth);
        Map<String, Integer> counts =
                db.openCountsByDay(
                        RecurrenceLogic.formatDate(first), RecurrenceLogic.formatDate(last));
        String today = todayString();

        gridContainer.removeAllViews();
        int cells = offset + daysInMonth;
        int rows = (cells + 6) / 7;
        for (int row = 0; row < rows; row++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setLayoutDirection(layoutDir());
            for (int col = 0; col < 7; col++) {
                int dayNum = row * 7 + col - offset + 1;
                View cell;
                if (dayNum < 1 || dayNum > daysInMonth) {
                    cell = new View(this);
                } else {
                    Calendar dayCal = (Calendar) first.clone();
                    dayCal.set(Calendar.DAY_OF_MONTH, dayNum);
                    String dayStr = RecurrenceLogic.formatDate(dayCal);
                    Integer count = counts.get(dayStr);
                    cell = buildDayCell(dayNum, dayStr, count == null ? 0 : count, today);
                }
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, dp(50), 1f);
                cellLp.setMargins(dp(2), dp(2), dp(2), dp(2));
                rowLayout.addView(cell, cellLp);
            }
            gridContainer.addView(rowLayout);
        }
        renderDayTasks();
        scrollKeeper.endRebuild(false);
    }

    private View buildDayCell(int dayNum, final String dayStr, int openCount, String today) {
        boolean isToday = dayStr.equals(today);
        boolean isSelected = dayStr.equals(selectedDay);
        boolean overdue = openCount > 0 && dayStr.compareTo(today) < 0;

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setLayoutDirection(layoutDir());
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(2), dp(2), dp(2), dp(2));
        if (isToday) {
            cell.setBackground(
                    roundedBorder(
                            teal,
                            BackgroundLogic.mix(teal, border, 35),
                            DisplayLogic.RADIUS_CONTROL));
        } else if (isSelected) {
            cell.setBackground(roundedBorder(surfaceAlt, teal, DisplayLogic.RADIUS_CONTROL, 2));
        } else {
            cell.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CONTROL));
        }
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setContentDescription(
                openCount > 0 ? tf("%s، %s مهام مفتوحة", dayStr, openCount) : dayStr);

        int numColor = isToday ? textOn(teal) : ink;
        TextView num = oneLine(text(String.valueOf(dayNum), 15, numColor, isToday || isSelected));
        num.setGravity(Gravity.CENTER);
        cell.addView(num);

        if (openCount > 0) {
            int dotColor = overdue ? red : (isToday ? numColor : teal);
            TextView dots = oneLine(text("● " + openCount, 11, dotColor, true));
            dots.setGravity(Gravity.CENTER);
            cell.addView(dots);
        }
        cell.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        selectedDay = dayStr;
                        render();
                    }
                });
        return cell;
    }

    private void renderDeviceEvents() {
        if (deviceEventsContainer == null) return;
        deviceEventsContainer.removeAllViews();
        DeviceCalendar.DayResult result = DeviceCalendar.eventsToday(this);
        if (result.permissionNeeded) {
            deviceEventsContainer.addView(text(result.messageAr, 13, muted, false));
            Button grant = secondaryButton("السماح بقراءة التقويم", teal);
            grant.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            DeviceCalendar.requestReadPermission(CalendarActivity.this, 5010);
                        }
                    });
            LinearLayout.LayoutParams lp = lpMatch();
            lp.topMargin = dp(8);
            deviceEventsContainer.addView(grant, lp);
            return;
        }
        if (result.events == null || result.events.isEmpty()) {
            deviceEventsContainer.addView(
                    text(
                            result.messageAr != null ? result.messageAr : "لا مواعيد اليوم",
                            13,
                            muted,
                            false));
            return;
        }
        for (DeviceCalendar.Event e : result.events) {
            LinearLayout c = card();
            c.addView(oneLine(text(e.title, 14, ink, true)));
            String sub = e.timeLabel(lang);
            if (e.calendarName != null && !e.calendarName.isEmpty()) {
                sub += " • " + e.calendarName;
            }
            if (e.location != null && !e.location.isEmpty()) sub += " • " + e.location;
            c.addView(oneLine(text(sub, 12, muted, false)), lpMatchTop(2));
            LinearLayout.LayoutParams lp = lpMatch();
            lp.topMargin = dp(6);
            deviceEventsContainer.addView(c, lp);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 5010) render();
    }

    private void renderDayTasks() {
        if (dayTasksContainer == null) return;
        String label;
        Calendar cal = RecurrenceLogic.parseDate(selectedDay);
        if (cal != null) {
            label =
                    new SimpleDateFormat(
                                    I18n.isRtlLanguage(lang)
                                            ? "EEEE، d MMMM yyyy"
                                            : "EEEE, d MMMM yyyy",
                                    I18n.localeFor(lang))
                            .format(cal.getTime());
        } else {
            label = selectedDay;
        }
        String today = todayString();
        if (selectedDay.equals(today)) label = tf("اليوم • %s", label);
        dayTitle.setText(label);

        dayTasksContainer.removeAllViews();
        List<Task> tasks = db.tasksForDay(selectedDay);
        if (tasks.isEmpty()) {
            TextView empty = text("لا مهام في هذا اليوم", 14, muted, false);
            empty.setPadding(dp(4), dp(6), dp(4), dp(6));
            dayTasksContainer.addView(empty);
            return;
        }
        for (final Task task : tasks) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(layoutDir());
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            row.setMinimumHeight(dp(48));
            row.setBackground(roundedBorder(surface, border, 14));
            row.setClickable(true);
            row.setFocusable(true);

            TextView dot = oneLine(text("●", 12, priorityColor(task.priority), true));
            row.addView(dot);

            TextView title = oneLine(text(task.title, 15, task.done ? muted : ink, true));
            if (task.done) {
                title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }
            LinearLayout.LayoutParams titleLp =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            titleLp.setMarginStart(dp(8));
            row.addView(title, titleLp);

            String meta = "";
            if (task.reminderAt > 0) meta += "🔔 ";
            if (task.isRecurring()) meta += "↻ ";
            if (task.category != null && !task.category.isEmpty()) meta += task.category;
            if (!meta.trim().isEmpty()) {
                row.addView(oneLine(text(meta.trim(), 12.5f, muted, false)));
            }
            row.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            Intent intent = new Intent(CalendarActivity.this, MainActivity.class);
                            intent.putExtra("open_task_uuid", task.uuid);
                            intent.addFlags(
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                            startActivity(intent);
                        }
                    });
            LinearLayout.LayoutParams rowLp = lpMatch();
            rowLp.bottomMargin = dp(6);
            dayTasksContainer.addView(row, rowLp);
        }
    }

    private int priorityColor(int priority) {
        if (priority == 2) return red;
        if (priority == 1) return amber;
        return blue;
    }
}
