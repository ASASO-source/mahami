package io.github.asaso.mahami;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/**
 * حوارات وكيل الذكاء: معاينة الإجراءات، الصلاحيات، سجل النشاط، الروتينات، والمهام المقترحة (نُقلت
 * حرفياً من AssistantActivity في 6.2-beta؛ نفس النصوص والسلوك). ما يخص حالة النشاط (المزوّد الحالي،
 * التنفيذ، الإضافة، تشغيل روتين) يعود إليه عبر Host.
 */
final class AssistantDialogs {
    private AssistantDialogs() {}

    /** ما يحتاجه الحوار من AssistantActivity. */
    interface Host {
        String provider();

        String providerDisplayName();

        void executeActions(List<AgentActions.Action> chosen);

        void addProposedTasks(List<Task> proposed, List<CheckBox> boxes);

        void runRoutine(AgentRoutines.Routine routine, List<AgentRoutines.Routine> routines);
    }

    static void showActionsPreview(
            AssistantActivity a, Host host, final AgentActions.ParseResult result) {
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(a.layoutDir());
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(a.layoutDir());
        column.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(20));
        scroll.addView(column);
        final List<CheckBox> boxes = new ArrayList<>();
        List<Task> tasks = AgentExecutor.currentTasks(a);
        if (result.message != null && !result.message.isEmpty()) {
            column.addView(AssistantUi.note(a, result.message), a.lpMatch());
        }
        for (AgentActions.Action action : result.actions) {
            CheckBox box =
                    a.checkRow(
                            AgentActions.describeAction(action, tasks, AppPrefs.language(a)), true);
            boxes.add(box);
            column.addView(box, a.lpMatchTop(4));
        }
        if (!result.errors.isEmpty()) {
            column.addView(
                    a.text(
                            I18n.tf(
                                    a,
                                    "إجراءات مستبعدة لعدم صحتها:\n%s",
                                    android.text.TextUtils.join("\n", result.errors)),
                            12,
                            a.red,
                            false),
                    a.lpMatchTop(8));
        }
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.tf(a, "إجراءات مقترحة (%s)", result.actions.size()))
                        .setMessage(a.t("راجع واختر ما يُنفَّذ. الحذف ناعم قابل للاستعادة."))
                        .setView(scroll)
                        .setPositiveButton(
                                a.t("تنفيذ المحددة"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        List<AgentActions.Action> chosen = new ArrayList<>();
                                        for (int i = 0; i < result.actions.size(); i++) {
                                            if (boxes.get(i).isChecked()) {
                                                chosen.add(result.actions.get(i));
                                            }
                                        }
                                        if (chosen.isEmpty()) {
                                            a.toast("لم تختر أي إجراء.");
                                            return;
                                        }
                                        host.executeActions(chosen);
                                    }
                                })
                        .setNegativeButton(a.t("إلغاء"), null));
    }

    static void showAgentPermission(AssistantActivity a, Host host) {
        final AgentActions.PermissionLevel[] levels = {
            AgentActions.PermissionLevel.READ_ONLY,
            AgentActions.PermissionLevel.APPROVE,
            AgentActions.PermissionLevel.DIRECT
        };
        String[] labels = {
            "قراءة فقط — لا يعدّل أبداً",
            "تعديل بموافقة — معاينة قبل كل تنفيذ (افتراضي)",
            "تعديل مباشر — القابل للتراجع فوراً، والحذف والدمج بموافقة دائماً"
        };
        int current = 1;
        AgentActions.PermissionLevel saved = AgentStore.permission(a, host.provider());
        for (int i = 0; i < levels.length; i++) {
            if (levels[i] == saved) current = i;
        }
        String[] shownLabels = new String[labels.length];
        for (int i = 0; i < labels.length; i++) shownLabels[i] = a.t(labels[i]);
        new AlertDialog.Builder(a, a.dialogTheme())
                .setTitle(I18n.tf(a, "صلاحيات وكيل %s", host.providerDisplayName()))
                .setSingleChoiceItems(
                        shownLabels,
                        current,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                AgentStore.setPermission(a, host.provider(), levels[w]);
                                a.toast(
                                        I18n.tf(
                                                a,
                                                "حُفظت الصلاحية: %s",
                                                AgentActions.permissionLabel(
                                                        levels[w], AppPrefs.language(a))));
                                d.dismiss();
                            }
                        })
                .setNegativeButton(a.t("إغلاق"), null)
                .show();
    }

    static void showAgentLog(AssistantActivity a) {
        final List<AgentActivityLog.Entry> log = AgentStore.activityLog(a);
        if (log.isEmpty()) {
            new AlertDialog.Builder(a, a.dialogTheme())
                    .setTitle(a.t("سجل نشاط الوكيل"))
                    .setMessage(
                            a.t(
                                    "لا إجراءات ذكاء منفّذة بعد. عندما يعدّل الذكاء مهامك ستظهر هنا"
                                        + " قبل/بعد مع تراجع."))
                    .setPositiveButton(a.t("تم"), null)
                    .show();
            return;
        }
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(a.layoutDir());
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(a.layoutDir());
        column.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(20));
        scroll.addView(column);
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US);
        // الأحدث أولاً، مع زر تراجع لكل دفعة ما تزال لقطتها متاحة.
        java.util.Set<String> seenBatches = new java.util.HashSet<>();
        for (int i = log.size() - 1; i >= 0; i--) {
            AgentActivityLog.Entry e = log.get(i);
            String line =
                    fmt.format(new java.util.Date(e.at))
                            + " — "
                            + e.provider
                            + "\n"
                            + e.description(AppPrefs.language(a));
            column.addView(a.text(line, 13.5f, e.undone ? a.muted : a.ink, false), a.lpMatchTop(8));
            if (!e.undone
                    && e.batchId != null
                    && seenBatches.add(e.batchId)
                    && AgentExecutor.canUndoBatch(a, e.batchId)) {
                final String batchId = e.batchId;
                Button undo = a.smallButton("تراجع عن هذه الدفعة", a.teal);
                undo.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                a.haptic(v);
                                if (AgentExecutor.undoBatch(a, batchId)) {
                                    a.toast("تم التراجع عن الدفعة.");
                                } else {
                                    a.toast("تعذّر التراجع.");
                                }
                            }
                        });
                column.addView(undo, a.lpWrap());
            }
        }
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(a.t("سجل نشاط الوكيل"))
                        .setView(scroll)
                        .setPositiveButton(a.t("تم"), null)
                        .setNeutralButton(
                                a.t("مسح السجل"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        AgentStore.clearActivityLog(a);
                                        a.toast("مُسح السجل.");
                                    }
                                }));
    }

    static void showRoutines(AssistantActivity a, final Host host) {
        final List<AgentRoutines.Routine> routines = AgentStore.routines(a);
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(a.layoutDir());
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(a.layoutDir());
        column.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(20));
        scroll.addView(column);
        column.addView(
                a.infoNote(
                        "روتينات الوكيل",
                        "تعمل بوقتها ويصلك إشعار بالنتيجة.",
                        "روتين يعمل بوقته عبر مزوّده وصلاحياته، ويصلك إشعار بالنتيجة. قد يؤخره"
                            + " توفير الطاقة فيُنفَّذ عند أول فرصة ويُعلَّم متأخراً. روتين قديم"
                            + " بمزوّد مساعدي الملغي يعمل بمزوّد API الافتراضي عند تشغيله يدوياً من"
                            + " هنا."),
                a.lpMatch());
        if (routines.isEmpty()) {
            column.addView(a.text("لا روتينات بعد.", 14, a.ink, true), a.lpMatchTop(10));
        }
        for (final AgentRoutines.Routine routine : routines) {
            LinearLayout card = a.card();
            card.addView(a.text(routine.name, 15, a.ink, true), a.lpMatch());
            card.addView(
                    AssistantUi.note(
                            a,
                            routine.describe(AppPrefs.language(a))
                                    + " — "
                                    + (AiLogic.isAssistantSyncSetting(routine.provider)
                                            ? a.t("مساعدي (أُلغي) — سيعمل بمزوّد API الافتراضي")
                                            : AgentExecutor.providerLabel(a, routine.provider))
                                    + (routine.enabled ? "" : a.t(" — معطّل"))),
                    a.lpMatchTop(4));
            card.addView(AssistantUi.note(a, routine.instructions), a.lpMatchTop(4));
            LinearLayout actions = new LinearLayout(a);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setLayoutDirection(a.layoutDir());
            Button toggle = a.smallButton(routine.enabled ? "تعطيل" : "تفعيل", a.teal);
            toggle.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            routine.enabled = !routine.enabled;
                            routine.updatedAt = System.currentTimeMillis();
                            AgentStore.saveRoutines(a, routines);
                            AgentRoutineJobService.schedule(a);
                            showRoutines(a, host);
                        }
                    });
            actions.addView(toggle, a.lpWrap());
            Button runNow = a.smallButton("تشغيل الآن", a.teal);
            LinearLayout.LayoutParams runLp = a.lpWrap();
            runLp.setMarginStart(a.dp(8));
            runNow.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            host.runRoutine(routine, routines);
                        }
                    });
            actions.addView(runNow, runLp);
            Button delete = a.smallButton("حذف", a.red);
            LinearLayout.LayoutParams delLp = a.lpWrap();
            delLp.setMarginStart(a.dp(8));
            delete.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.haptic(v);
                            routines.remove(routine);
                            AgentStore.saveRoutines(a, routines);
                            showRoutines(a, host);
                        }
                    });
            actions.addView(delete, delLp);
            card.addView(actions, a.lpMatchTop(8));
            column.addView(card, a.lpMatchTop(10));
        }
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(a.t("روتينات الذكاء"))
                        .setView(scroll)
                        .setPositiveButton(
                                a.t("روتين جديد"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        showAddRoutine(a, host);
                                    }
                                })
                        .setNegativeButton(a.t("إغلاق"), null));
    }

    static void showAddRoutine(AssistantActivity a, final Host host) {
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(a.layoutDir());
        form.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(4));
        final EditText name = a.inputField("اسم الروتين (مثلاً: ترتيب الأسبوع)", false, false);
        final EditText instructions =
                a.inputField("التعليمات (مثلاً: رتّب أسبوعي وأجّل المتأخر)", true, false);
        final EditText time = a.inputField("الوقت HH:mm (مثلاً 08:00)", false, false);
        form.addView(name, a.lpMatch());
        form.addView(instructions, a.lpMatchTop(8));
        form.addView(time, a.lpMatchTop(8));
        final String[] recurrences = {
            "يومياً",
            "أسبوعياً — الجمعة",
            "أسبوعياً — السبت",
            "أسبوعياً — الأحد",
            "أسبوعياً — الاثنين"
        };
        final int[] weekdays = {0, 6, 7, 1, 2};
        final int[] chosen = {0};
        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(
                                I18n.tf(
                                        a,
                                        "روتين ذكاء جديد — بمزوّد %s",
                                        host.providerDisplayName()))
                        .setView(form)
                        .setSingleChoiceItems(
                                shownRecurrences(recurrences, a),
                                0,
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        chosen[0] = w;
                                    }
                                })
                        .setPositiveButton(
                                a.t("حفظ"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        String routineName = name.getText().toString().trim();
                                        String text = instructions.getText().toString().trim();
                                        String timeText = time.getText().toString().trim();
                                        int hour = 8, minute = 0;
                                        try {
                                            String[] parts = timeText.split(":");
                                            hour = Integer.parseInt(parts[0].trim());
                                            minute =
                                                    parts.length > 1
                                                            ? Integer.parseInt(parts[1].trim())
                                                            : 0;
                                        } catch (Exception ignored) {
                                            a.toast("وقت غير صالح، استخدم HH:mm.");
                                            return;
                                        }
                                        if (routineName.isEmpty() || text.isEmpty()) {
                                            a.toast("اكتب اسماً وتعليمات للروتين.");
                                            return;
                                        }
                                        long now = System.currentTimeMillis();
                                        AgentRoutines.Routine routine =
                                                AgentRoutines.newRoutine(
                                                        routineName,
                                                        text,
                                                        host.provider(),
                                                        hour,
                                                        minute,
                                                        chosen[0] == 0
                                                                ? AgentRoutines.Recurrence.DAILY
                                                                : AgentRoutines.Recurrence.WEEKLY,
                                                        weekdays[chosen[0]],
                                                        now);
                                        List<String> errors =
                                                AgentRoutines.validate(
                                                        routine, AppPrefs.language(a));
                                        if (!errors.isEmpty()) {
                                            a.toast(errors.get(0));
                                            return;
                                        }
                                        List<AgentRoutines.Routine> routines =
                                                AgentStore.routines(a);
                                        routines.add(routine);
                                        AgentStore.saveRoutines(a, routines);
                                        AgentRoutineJobService.schedule(a);
                                        a.toast(I18n.tf(a, "حُفظ الروتين «%s».", routineName));
                                        showRoutines(a, host);
                                    }
                                })
                        .setNegativeButton(a.t("إلغاء"), null));
    }

    private static String[] shownRecurrences(String[] recurrences, AssistantActivity a) {
        String[] shown = new String[recurrences.length];
        for (int i = 0; i < recurrences.length; i++) {
            shown[i] = a.t(recurrences[i]);
        }
        return shown;
    }

    static void showProposedTasks(AssistantActivity a, Host host, final List<Task> proposed) {
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutDirection(a.layoutDir());
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(a.layoutDir());
        column.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(20));
        scroll.addView(column);

        final List<CheckBox> boxes = new ArrayList<>();
        for (Task t : proposed) {
            StringBuilder label =
                    new StringBuilder(t.title == null ? a.t("مهمة بلا عنوان") : t.title.trim());
            label.append(
                    I18n.tf(
                            a,
                            "\nأولوية: %s",
                            AiLogic.priorityLabel(t.priority, AppPrefs.language(a))));
            if (t.dueDate != null) label.append(I18n.tf(a, "  •  يستحق: %s", t.dueDate));
            if (t.notes != null && !t.notes.trim().isEmpty()) {
                label.append("\n").append(t.notes.trim());
            }
            CheckBox box = a.checkRow(label.toString(), true);
            boxes.add(box);
            column.addView(box, a.lpMatch());
        }

        a.showSafeDialog(
                new AlertDialog.Builder(a, a.dialogTheme())
                        .setTitle(I18n.tf(a, "مهام مقترحة (%s)", proposed.size()))
                        .setMessage(a.t("اختر ما تريد إضافته إلى مهامك:"))
                        .setView(scroll)
                        .setPositiveButton(
                                a.t("إضافة المحددة"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        host.addProposedTasks(proposed, boxes);
                                    }
                                })
                        .setNegativeButton(a.t("إلغاء"), null));
    }
}
