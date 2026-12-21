package io.github.asaso.mahami;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * جسر المهام العام (6.12-beta) على أندرويد: تصدير/استيراد JSON وCSV وMarkdown عبر SAF (المستخدم
 * يختار الملف بنفسه، لا إذن تخزين عام) ومشاركة نص عبر Intent. المنطق والدمج والمعاينة في {@link
 * TaskBridgeLogic}؛ هنا الملفات والخيوط فقط.
 *
 * <p>الاستيراد لا يطبَّق إلا بعد معاينة يؤكدها المستخدم، وخطة التراجع (لقطات المعدّلة + معرّفات
 * المضافة) تُحفظ في ملف خاص بالتطبيق (filesDir) لا يدخل مزامنة ولا نسخاً احتياطياً. التصدير يشمل
 * المهام الظاهرة والمكتملة؛ tombstones تدخل JSON «مهامي» وحده (لانتشار الحذف بين أجهزة «مهامي») ولا
 * تدخل CSV/Markdown الموجهين لتطبيقات أخرى.
 */
public final class TaskBridgeManager {

    private TaskBridgeManager() {}

    private static String lang(Context context) {
        return AppPrefs.language(context);
    }

    private static String tr(Context context, String arabic) {
        return I18n.t(context, arabic);
    }

    private static String tf(Context context, String template, Object... args) {
        return I18n.tf(context, template, args);
    }

    private static final String UNDO_FILE = "taskbridge-undo.json";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onResult(boolean success, String message);
    }

    public interface PreviewCallback {
        void onPreview(
                TaskBridgeLogic.ImportData data,
                TaskBridgeLogic.MergeOutcome outcome,
                String fileName);

        void onError(String message);
    }

    // ================= التصدير =================

    /** نص التصدير بصيغة مطلوبة من قاعدة البيانات الحالية. */
    public static String exportText(Context context, int format) {
        TaskDb db = new TaskDb(context);
        try {
            long now = System.currentTimeMillis();
            db.repairMissingIdentity(now);
            List<Task> all = db.getAllForSync();
            if (format == TaskBridgeLogic.FORMAT_JSON) {
                return SyncJson.exportJson(all, now);
            }
            if (format == TaskBridgeLogic.FORMAT_CSV) {
                return TaskBridgeLogic.exportCsv(all);
            }
            return TaskBridgeLogic.exportMarkdown(all, now, lang(context));
        } finally {
            db.close();
        }
    }

    public static void launchExport(Activity activity, int format, int requestCode) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(TaskBridgeLogic.mimeFor(format));
        intent.putExtra(
                Intent.EXTRA_TITLE,
                TaskBridgeLogic.fileNameFor(format, System.currentTimeMillis()));
        try {
            activity.startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            Toast.makeText(
                            activity,
                            tr(activity, "لا يوجد تطبيق ملفات متاح لحفظ التصدير"),
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    public static void exportToUriAsync(
            final Context context, final Uri uri, final int format, final Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        boolean ok = false;
                        String message;
                        try {
                            String text = exportText(app, format);
                            ContentResolver resolver = app.getContentResolver();
                            OutputStream out = resolver.openOutputStream(uri, "wt");
                            if (out == null)
                                throw new IllegalStateException(
                                        tr(app, "تعذّر فتح ملف التصدير للكتابة"));
                            try {
                                out.write(text.getBytes(StandardCharsets.UTF_8));
                                out.flush();
                            } finally {
                                out.close();
                            }
                            ok = true;
                            message =
                                    tf(
                                            app,
                                            "صُدّرت مهامك بصيغة %s",
                                            TaskBridgeLogic.formatName(format));
                        } catch (Exception e) {
                            message =
                                    e.getMessage() == null
                                            ? tr(app, "فشل التصدير")
                                            : e.getMessage();
                        }
                        deliver(callback, ok, message);
                    }
                });
    }

    /** مشاركة نص التصدير عبر Intent (لأي تطبيق يقبل نصاً). */
    public static void shareExport(final Activity activity, final int format) {
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        final String text = exportText(activity, format);
                        MAIN.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (text.length() > TaskBridgeLogic.MAX_SHARE_CHARS) {
                                            Toast.makeText(
                                                            activity,
                                                            tf(
                                                                    activity,
                                                                    "التصدير كبير على المشاركة"
                                                                        + " النصية (%s حرف)؛ احفظه"
                                                                        + " ملفاً عبر «تصدير إلى"
                                                                        + " ملف» بدلاً من ذلك",
                                                                    text.length()),
                                                            Toast.LENGTH_LONG)
                                                    .show();
                                            return;
                                        }
                                        Intent send = new Intent(Intent.ACTION_SEND);
                                        send.setType("text/plain");
                                        send.putExtra(
                                                Intent.EXTRA_SUBJECT,
                                                TaskBridgeLogic.fileNameFor(
                                                        format, System.currentTimeMillis()));
                                        send.putExtra(Intent.EXTRA_TEXT, text);
                                        try {
                                            activity.startActivity(
                                                    Intent.createChooser(
                                                            send,
                                                            tf(
                                                                    activity,
                                                                    "مشاركة مهامي بصيغة %s",
                                                                    TaskBridgeLogic.formatName(
                                                                            format))));
                                        } catch (Exception e) {
                                            Toast.makeText(
                                                            activity,
                                                            tr(
                                                                    activity,
                                                                    "لا يوجد تطبيق مشاركة متاح"),
                                                            Toast.LENGTH_LONG)
                                                    .show();
                                        }
                                    }
                                });
                    }
                });
    }

    // ================= الاستيراد: قراءة ومعاينة =================

    public static void launchImport(Activity activity, int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(
                Intent.EXTRA_MIME_TYPES,
                new String[] {
                    "application/json",
                    "text/csv",
                    "text/markdown",
                    "text/plain",
                    "application/octet-stream"
                });
        try {
            activity.startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            Toast.makeText(
                            activity,
                            tr(activity, "لا يوجد تطبيق ملفات متاح لاختيار الاستيراد"),
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    /**
     * قراءة ملف الاستيراد وفحصه وتحليله وحساب معاينة الدمج، دون كتابة أي شيء. التطبيق الفعلي بعد
     * تأكيد المستخدم فقط.
     */
    public static void readAndPreviewAsync(
            final Context context, final Uri uri, final PreviewCallback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String fileName = fileNameForUri(app, uri);
                            byte[] bytes = readCapped(app, uri, TaskBridgeLogic.MAX_IMPORT_BYTES);
                            String contentError = TaskBridgeLogic.contentError(bytes, lang(app));
                            if (contentError != null) {
                                throw new IllegalArgumentException(contentError);
                            }
                            String content = TaskBridgeLogic.decodeUtf8(bytes);
                            int format = TaskBridgeLogic.detectFormat(fileName, content);
                            long now = System.currentTimeMillis();
                            TaskBridgeLogic.ImportData data =
                                    TaskBridgeLogic.parseImport(format, content, now, lang(app));
                            TaskDb db = new TaskDb(app);
                            TaskBridgeLogic.MergeOutcome outcome;
                            try {
                                db.repairMissingIdentity(now);
                                outcome =
                                        TaskBridgeLogic.mergeBridge(db.getAllForSync(), data, now);
                            } finally {
                                db.close();
                            }
                            final TaskBridgeLogic.ImportData finalData = data;
                            final TaskBridgeLogic.MergeOutcome finalOutcome = outcome;
                            final String finalName = fileName;
                            MAIN.post(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            callback.onPreview(finalData, finalOutcome, finalName);
                                        }
                                    });
                        } catch (final Exception e) {
                            MAIN.post(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            callback.onError(
                                                    e.getMessage() == null
                                                            ? tr(app, "تعذّرت قراءة ملف الاستيراد")
                                                            : e.getMessage());
                                        }
                                    });
                        }
                    }
                });
    }

    private static byte[] readCapped(Context context, Uri uri, int maxBytes) throws Exception {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) throw new IllegalStateException(tr(context, "تعذّر فتح الملف"));
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > maxBytes) {
                    throw new IllegalArgumentException(
                            tr(context, "الملف أكبر من الحد المسموح (5 ميغابايت)"));
                }
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private static String fileNameForUri(Context context, Uri uri) {
        Cursor cursor = null;
        try {
            cursor =
                    context.getContentResolver()
                            .query(
                                    uri,
                                    new String[] {OpenableColumns.DISPLAY_NAME},
                                    null,
                                    null,
                                    null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Exception ignored) {
            // الاسم للتشخيص وتخمين الصيغة فقط
        } finally {
            if (cursor != null) cursor.close();
        }
        String segment = uri.getLastPathSegment();
        return segment == null ? "" : segment;
    }

    // ================= تطبيق الاستيراد والتراجع =================

    /**
     * تطبيق دمج مؤكد من المعاينة: إعادة حساب الدمج على أحدث حالة محلية (قد تغيّرت بين المعاينة
     * والتأكيد)، كتابة النتيجة، حفظ خطة التراجع، تحديث التذكيرات/الودجت وتعليم مزامنة Drive.
     */
    public static void applyImportAsync(
            final Context context, final TaskBridgeLogic.ImportData data, final Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        boolean ok = false;
                        String message;
                        try {
                            long now = System.currentTimeMillis();
                            TaskDb db = new TaskDb(app);
                            TaskBridgeLogic.MergeOutcome outcome;
                            try {
                                db.repairMissingIdentity(now);
                                outcome =
                                        TaskBridgeLogic.mergeBridge(db.getAllForSync(), data, now);
                                for (Task t : outcome.merged) db.upsertFromSync(t);
                            } finally {
                                db.close();
                            }
                            saveUndoPlan(app, outcome, now);
                            TaskActions.refreshSystem(app);
                            SyncManager.markDirty(app);
                            ok = true;
                            message =
                                    tf(
                                            app,
                                            "تم الاستيراد: أُضيفت %s وحُدّثت %s مهمة. التراجع متاح"
                                                + " من قسم الجسر",
                                            outcome.preview.added,
                                            outcome.preview.updated);
                        } catch (Exception e) {
                            message =
                                    e.getMessage() == null
                                            ? tr(app, "فشل الاستيراد؛ لم يُكتب شيء جزئياً عمداً")
                                            : e.getMessage();
                        }
                        deliver(callback, ok, message);
                    }
                });
    }

    public static boolean hasUndo(Context context) {
        try {
            TaskBridgeLogic.UndoPlan plan = loadUndoPlan(context);
            return plan != null && !plan.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    public static long undoAt(Context context) {
        try {
            TaskBridgeLogic.UndoPlan plan = loadUndoPlan(context);
            return plan == null ? 0 : plan.at;
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * تراجع خطوة واحدة: المضافة تُحذف ناعماً والمعدّلة تعود لقطاتها. مهام أُنشئت/عُدّلت بعد
     * الاستيراد لا تُمسّ إلا إن كانت من المضافة/المعدّلة نفسها (تعود لحالة ما قبل الاستيراد).
     */
    public static void undoLastImportAsync(final Context context, final Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        boolean ok = false;
                        String message;
                        try {
                            TaskBridgeLogic.UndoPlan plan = loadUndoPlan(app);
                            if (plan == null || plan.isEmpty()) {
                                throw new IllegalStateException(
                                        tr(app, "لا استيراد جسر يمكن التراجع عنه"));
                            }
                            long now = System.currentTimeMillis();
                            TaskDb db = new TaskDb(app);
                            try {
                                for (String uuid : plan.addedUuids) {
                                    Task current = db.getByUuid(uuid);
                                    if (current != null && !current.deleted) {
                                        current.deleted = true;
                                        current.updatedAt = now;
                                        db.upsertFromSync(current);
                                    }
                                }
                                for (Task snapshot : plan.snapshots) {
                                    Task restored = snapshot.copy();
                                    restored.updatedAt = now;
                                    db.upsertFromSync(restored);
                                }
                            } finally {
                                db.close();
                            }
                            clearUndoPlan(app);
                            TaskActions.refreshSystem(app);
                            SyncManager.markDirty(app);
                            ok = true;
                            message = tr(app, "تُراجع عن آخر استيراد جسر");
                        } catch (Exception e) {
                            message =
                                    e.getMessage() == null
                                            ? tr(app, "فشل التراجع")
                                            : e.getMessage();
                        }
                        deliver(callback, ok, message);
                    }
                });
    }

    private static void saveUndoPlan(
            Context context, TaskBridgeLogic.MergeOutcome outcome, long now) {
        try {
            File file = new File(context.getFilesDir(), UNDO_FILE);
            if (outcome.undoAddedUuids.isEmpty() && outcome.undoSnapshots.isEmpty()) {
                // استيراد بلا تغيير: لا خطة تراجع وهمية
                if (file.exists()) file.delete();
                return;
            }
            FileOutputStream out = new FileOutputStream(file);
            try {
                out.write(
                        TaskBridgeLogic.encodeUndoPlan(outcome, now)
                                .getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
            // فشل حفظ التراجع لا يُسقط استيراداً نجح؛ الواجهة تتحقق
            // من hasUndo قبل عرض الزر
        }
    }

    private static long undoCacheStamp = -1;
    private static TaskBridgeLogic.UndoPlan undoCache;

    private static TaskBridgeLogic.UndoPlan loadUndoPlan(Context context) throws Exception {
        File file = new File(context.getFilesDir(), UNDO_FILE);
        if (!file.exists()) {
            undoCache = null;
            undoCacheStamp = -1;
            return null;
        }
        long stamp = file.lastModified() * 1000003L + file.length();
        if (stamp == undoCacheStamp && undoCache != null) return undoCache;
        if (file.length() > TaskBridgeLogic.MAX_IMPORT_BYTES * 2L) return null;
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            TaskBridgeLogic.UndoPlan plan =
                    TaskBridgeLogic.decodeUndoPlan(
                            new String(out.toByteArray(), StandardCharsets.UTF_8),
                            System.currentTimeMillis(),
                            lang(context));
            undoCache = plan;
            undoCacheStamp = stamp;
            return plan;
        } finally {
            in.close();
        }
    }

    private static void clearUndoPlan(Context context) {
        File file = new File(context.getFilesDir(), UNDO_FILE);
        if (file.exists()) file.delete();
    }

    private static void deliver(final Callback callback, final boolean ok, final String message) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onResult(ok, message);
                    }
                });
    }
}
