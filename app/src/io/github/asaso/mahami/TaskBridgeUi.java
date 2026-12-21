package io.github.asaso.mahami;

import static android.app.Activity.RESULT_OK;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * صفحة «جسر تطبيقات المهام» المستقلة (0.6.31): تصدير/استيراد JSON وCSV وMarkdown عبر SAF ومشاركة
 * Intent، معاينة قبل الدمج وتراجع من خطوة واحدة وشرح قيود صريح، دون أزرار أي تكامل آخر.
 */
final class TaskBridgeUi {

    static final int REQUEST_BRIDGE_EXPORT = 106;
    static final int REQUEST_BRIDGE_IMPORT = 107;

    private final SyncActivity activity;
    private int selectedFormat = TaskBridgeLogic.FORMAT_JSON;
    private final Button[] formatButtons = new Button[3];
    private Button undoButton;
    private TextView statusView;

    private TaskBridgeUi(SyncActivity activity) {
        this.activity = activity;
    }

    static TaskBridgeUi build(SyncActivity activity, LinearLayout column) {
        TaskBridgeUi ui = new TaskBridgeUi(activity);
        // عنوان الصفحة في هيكل SyncActivity؛ هنا الحالة والخيارات فقط
        LinearLayout card = activity.card();
        ui.statusView = activity.text("", 13.5f, activity.ink, true);
        ui.statusView.setLineSpacing(0, 1.3f);
        card.addView(ui.statusView, activity.lpMatch());
        card.addView(
                activity.infoNote(
                        "جسر تطبيقات المهام",
                        "انقل مهامك بملف تختاره بنفسك.",
                        "انقل مهامك من أي تطبيق مهام وإليه بملف تختاره بنفسك (SAF) أو بمشاركة نص."
                            + " الاستيراد يعرض معاينة قبل الدمج ولا يحذف صامتاً أبداً: غياب مهمة"
                            + " محلية من الملف يُبقيها، والحذف ينتقل فقط بسجل حذف صريح في JSON"
                            + " «مهامي». يمكنك التراجع عن آخر استيراد من خطوة واحدة.\n"
                            + "القيود بصراحة: JSON الأكمل (كل الحقول + الحذف). CSV بلا خطوات"
                            + " فرعية/تكرار/تذكير. Markdown مقروء لأي تطبيق (قائمة اختيار + 📅 +"
                            + " وسوم) مع تعليق بيانات يحفظ الدقة عند عودته هنا. حد الاستيراد 5"
                            + " ميغابايت و5000 مهمة، والملفات الثنائية/المضغوطة تُرفض. المشاركة"
                            + " النصية للحجوم الصغيرة؛ الكبير احفظه ملفاً."),
                activity.lpMatchTop(8));

        LinearLayout formatRow = new LinearLayout(activity);
        formatRow.setOrientation(LinearLayout.HORIZONTAL);
        formatRow.setLayoutDirection(activity.layoutDir());
        String[] labels = {"JSON", "CSV", "Markdown"};
        for (int format = 0; format < 3; format++) {
            final int chosen = format;
            Button button = activity.secondaryButton(labels[format], activity.indigo);
            button.setGravity(Gravity.CENTER);
            button.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            ui.selectedFormat = chosen;
                            ui.refresh();
                        }
                    });
            ui.formatButtons[format] = button;
            formatRow.addView(button, ui.lpWeight());
        }
        card.addView(formatRow, activity.lpMatchTop(10));

        Button exportButton = activity.secondaryButton("تصدير إلى ملف", activity.teal);
        exportButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TaskBridgeManager.launchExport(
                                activity, ui.selectedFormat, REQUEST_BRIDGE_EXPORT);
                    }
                });
        card.addView(exportButton, activity.lpMatchTop(8));

        Button shareButton = activity.secondaryButton("مشاركة التصدير نصاً", activity.indigo);
        shareButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TaskBridgeManager.shareExport(activity, ui.selectedFormat);
                    }
                });
        card.addView(shareButton, activity.lpMatchTop(8));

        Button importButton = activity.primaryButton("استيراد من ملف (معاينة أولاً)");
        importButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TaskBridgeManager.launchImport(activity, REQUEST_BRIDGE_IMPORT);
                    }
                });
        card.addView(importButton, activity.lpMatchTop(8));

        ui.undoButton = activity.secondaryButton("التراجع عن آخر استيراد جسر", activity.amber);
        ui.undoButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ui.confirmUndo();
                    }
                });
        card.addView(ui.undoButton, activity.lpMatchTop(8));

        column.addView(card, activity.lpMatchTop(10));
        ui.refresh();
        return ui;
    }

    private LinearLayout.LayoutParams lpWeight() {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(activity.dp(3));
        lp.setMarginEnd(activity.dp(3));
        return lp;
    }

    void refresh() {
        String[] labels = {"JSON", "CSV", "Markdown"};
        for (int format = 0; format < 3; format++) {
            if (formatButtons[format] != null) {
                formatButtons[format].setText(
                        (format == selectedFormat ? "✓ " : "") + labels[format]);
            }
        }
        if (statusView != null) {
            boolean hasUndo = TaskBridgeManager.hasUndo(activity);
            statusView.setText(
                    DisplayLogic.protectUnits(
                            activity.t("التراجع عن آخر استيراد جسر")
                                    + ": "
                                    + (hasUndo
                                            ? ExternalSyncManager.formatWhen(
                                                    TaskBridgeManager.undoAt(activity))
                                            : activity.t("لم يحدث بعد"))));
        }
        if (undoButton != null) {
            boolean hasUndo = TaskBridgeManager.hasUndo(activity);
            undoButton.setVisibility(hasUndo ? View.VISIBLE : View.GONE);
            if (hasUndo) {
                undoButton.setText(
                        activity.t("التراجع عن آخر استيراد جسر")
                                + " ("
                                + ExternalSyncManager.formatWhen(TaskBridgeManager.undoAt(activity))
                                + ")");
            }
        }
    }

    /** يعيد true إن كان الطلب للجسر وعولج هنا. */
    boolean handleActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_BRIDGE_EXPORT && requestCode != REQUEST_BRIDGE_IMPORT) {
            return false;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            Toast.makeText(
                            activity,
                            activity.t("أُلغي الاختيار — لم يتغيّر شيء"),
                            Toast.LENGTH_SHORT)
                    .show();
            return true;
        }
        Uri uri = data.getData();
        if (requestCode == REQUEST_BRIDGE_EXPORT) {
            TaskBridgeManager.exportToUriAsync(
                    activity,
                    uri,
                    selectedFormat,
                    new TaskBridgeManager.Callback() {
                        @Override
                        public void onResult(boolean success, String message) {
                            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                            refresh();
                        }
                    });
        } else {
            Toast.makeText(
                            activity,
                            activity.t("جارٍ قراءة الملف وبناء المعاينة…"),
                            Toast.LENGTH_SHORT)
                    .show();
            TaskBridgeManager.readAndPreviewAsync(
                    activity,
                    uri,
                    new TaskBridgeManager.PreviewCallback() {
                        @Override
                        public void onPreview(
                                final TaskBridgeLogic.ImportData importData,
                                TaskBridgeLogic.MergeOutcome outcome,
                                String fileName) {
                            showPreview(importData, outcome, fileName);
                        }

                        @Override
                        public void onError(String message) {
                            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                        }
                    });
        }
        return true;
    }

    private void showPreview(
            final TaskBridgeLogic.ImportData data,
            TaskBridgeLogic.MergeOutcome outcome,
            String fileName) {
        String title = activity.t("معاينة الاستيراد قبل الدمج");
        String message =
                (fileName == null || fileName.isEmpty() ? "" : fileName + "\n")
                        + TaskBridgeLogic.previewText(
                                data, outcome.preview, AppPrefs.language(activity));
        activity.showSafeDialog(
                new AlertDialog.Builder(activity, activity.dialogTheme())
                        .setTitle(title)
                        .setMessage(message)
                        .setPositiveButton(
                                activity.t("دمج كما في المعاينة"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        TaskBridgeManager.applyImportAsync(
                                                activity,
                                                data,
                                                new TaskBridgeManager.Callback() {
                                                    @Override
                                                    public void onResult(
                                                            boolean success, String message) {
                                                        Toast.makeText(
                                                                        activity,
                                                                        message,
                                                                        Toast.LENGTH_LONG)
                                                                .show();
                                                        refresh();
                                                    }
                                                });
                                    }
                                })
                        .setNegativeButton(activity.t("إلغاء — لا دمج"), null));
    }

    private void confirmUndo() {
        activity.showSafeDialog(
                new AlertDialog.Builder(activity, activity.dialogTheme())
                        .setTitle(activity.t("التراجع عن آخر استيراد؟"))
                        .setMessage(
                                activity.t(
                                        "المهام التي أضافها الاستيراد ستُحذف ناعماً والتي عدّلها"
                                            + " تعود لحالتها قبله. مهام أنشأتها أو عدّلتها بنفسك"
                                            + " بعد الاستيراد لا تُمسّ إلا إن كانت من تلك"
                                            + " المضافة/المعدّلة نفسها."))
                        .setPositiveButton(
                                activity.t("تراجع"),
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        TaskBridgeManager.undoLastImportAsync(
                                                activity,
                                                new TaskBridgeManager.Callback() {
                                                    @Override
                                                    public void onResult(
                                                            boolean success, String message) {
                                                        Toast.makeText(
                                                                        activity,
                                                                        message,
                                                                        Toast.LENGTH_LONG)
                                                                .show();
                                                        refresh();
                                                    }
                                                });
                                    }
                                })
                        .setNegativeButton(activity.t("إلغاء"), null));
    }
}
