package io.github.asaso.mahami;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * التقاط المشاركة (5.0): يستقبل ACTION_SEND / ACTION_SEND_MULTIPLE (text/plain و image/*) من أي
 * تطبيق ويعرض شاشة مدمجة بخيارات: إنشاء مهمة (عنوان مستخرج قابل للتحرير والرابط/النص في الملاحظات)،
 * إرسال للمساعد لاستخراج مهام، أو حفظ الصورة كمرفق لاحقاً.
 *
 * <p>القفل: ترث BaseActivity فيعمل قفل PIN/البصمة تلقائياً عند فتحها من خارج التطبيق؛ وفوق ذلك، إن
 * كان القفل مفعّلاً لا يُعرض المحتوى المشارك إلا بعد ضغط «عرض المحتوى» (الشاشة تحت شاشة القفل حتى
 * الفتح)، فلا يتسرب نص/صورة مشاركة على شاشة مقفلة.
 *
 * <p>الصور تُنسخ إلى ملفات التطبيق الخاصة (files/attachments/) عبر إذن القراءة المؤقت المرافق
 * للمشاركة — دون أي صلاحية تخزين عامة. عند إنشاء مهمة تُسجَّل الصور في جدول attachments وترتبط
 * بمعرّفها، مع بقاء سطر وصفي في الملاحظات؛ الملفات نفسها محلية ولا تدخل المزامنة.
 *
 * <p>واجهة الدمج مع المساعد: يفتح AssistantActivity بـ extras: EXTRA_ASSISTANT_PREFILL
 * ("assistant_prefill_text"): نص مهيأ جاهز EXTRA_ASSISTANT_ACTION ("assistant_action") =
 * "extract_tasks" على AssistantActivity قراءتهما (onCreate وonNewIntent لأنه singleTop) وتعبئة حقل
 * الإدخال أو إرساله كطلب تحويل إلى مهام بمعاينة.
 */
public class ShareCaptureActivity extends BaseActivity {
    private String tf(String template, Object... args) {
        return I18n.tf(this, template, args);
    }

    public static final String EXTRA_ASSISTANT_PREFILL = "assistant_prefill_text";
    public static final String EXTRA_ASSISTANT_ACTION = "assistant_action";
    public static final String ASSISTANT_ACTION_EXTRACT_TASKS = "extract_tasks";

    /** سقف نسخ صورة واحدة حتى لا تمتلئ مساحة التطبيق بمشاركة ضخمة. */
    private static final long MAX_IMAGE_BYTES = 20L * 1024 * 1024;

    private static final String ATTACHMENTS_DIR = "attachments";

    private String sharedSubject = "";
    private String sharedText = "";
    private final List<Uri> sharedImages = new ArrayList<>();
    private final List<String> savedAttachmentNotes = new ArrayList<>();
    private final List<String[]> savedAttachments = new ArrayList<>();
    private boolean revealed;
    private boolean busy;

    private LinearLayout body;
    private EditText titleField;
    private TextView statusView;
    private Button saveImageButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // قفل على مهامي: مشاركة واردة أثناء مرحلة مقفلة لا
        // تُعالج ولا تفتح باباً للمساعد/الروابط؛ عودة للمؤقّت.
        if (LockOnApp.redirectEntryIfLocked(this)) return;
        parseShareIntent(getIntent());
        // بلا قفل: اعرض مباشرة. مع القفل: زر كشف بعد تجاوز شاشة القفل.
        revealed = !AppPrefs.lockEnabled(this);
        setContentView(buildUi());
        render();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (LockOnApp.redirectEntryIfLocked(this)) return;
        parseShareIntent(intent);
        savedAttachmentNotes.clear();
        savedAttachments.clear();
        revealed = !AppPrefs.lockEnabled(this);
        render();
    }

    private void parseShareIntent(Intent intent) {
        sharedSubject = "";
        sharedText = "";
        sharedImages.clear();
        if (intent == null) return;
        String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        if (subject != null) sharedSubject = subject.trim();
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text != null) sharedText = text.toString().trim();
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) sharedImages.add(stream);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> streams = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (streams != null) {
                for (Uri uri : streams) {
                    if (uri != null) sharedImages.add(uri);
                }
            }
        }
    }

    private View buildUi() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(layoutDir());
        column.setBackgroundColor(bg);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setLayoutDirection(layoutDir());
        header.setPadding(dp(16), dp(12), dp(16), dp(4));
        header.addView(text("إضافة من مشاركة", 21, ink, true));
        TextView sub = text("حوّل ما شاركته إلى مهمة أو أرسله للمساعد", 13, muted, false);
        LinearLayout.LayoutParams subLp = lpWrap();
        subLp.topMargin = dp(2);
        header.addView(sub, subLp);
        column.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(layoutDir());
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(layoutDir());
        body.setPadding(dp(16), dp(8), dp(16), dp(36));
        scroll.addView(body);
        column.addView(
                scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        applyInsets(column);
        return column;
    }

    private void render() {
        body.removeAllViews();
        statusView = null;
        titleField = null;
        saveImageButton = null;

        if (!revealed) {
            LinearLayout card = card();
            card.addView(text("المحتوى المشارك مخفي لأن قفل التطبيق مفعّل.", 15, ink, false));
            Button reveal = primaryButton("عرض المحتوى");
            LinearLayout.LayoutParams lp = lpMatchTop(12);
            reveal.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            revealed = true;
                            render();
                        }
                    });
            card.addView(reveal, lp);
            body.addView(card);
            addCancelButton();
            return;
        }

        if (sharedText.isEmpty() && sharedImages.isEmpty() && sharedSubject.isEmpty()) {
            LinearLayout card = card();
            card.addView(text("لم يصل محتوى قابل للإضافة من هذه المشاركة.", 15, ink, false));
            body.addView(card);
            addCancelButton();
            return;
        }

        // معاينة أول صورة مشاركة
        if (!sharedImages.isEmpty()) {
            Bitmap preview = decodePreview(sharedImages.get(0));
            if (preview != null) {
                ImageView image = new ImageView(this);
                image.setImageBitmap(preview);
                image.setAdjustViewBounds(true);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setMaxHeight(dp(220));
                image.setBackground(roundedBorder(surface, border, DisplayLogic.RADIUS_CARD));
                image.setContentDescription(t("الصورة المشاركة"));
                body.addView(image, lpMatch());
            }
            if (sharedImages.size() > 1) {
                TextView more =
                        text(
                                tf("و%s صورة إضافية ستُحفظ مع المهمة", sharedImages.size() - 1),
                                13,
                                muted,
                                false);
                body.addView(more, lpMatchTop(6));
            }
        }

        TextView titleLabel = text("عنوان المهمة", 14, ink, true);
        body.addView(titleLabel, lpMatchTop(sharedImages.isEmpty() ? 0 : 14));
        titleField = inputField("عنوان المهمة", false, false);
        titleField.setText(
                CaptureLogic.extractTitle(
                        sharedSubject, sharedText, !sharedImages.isEmpty(), lang));
        titleField.setSelection(titleField.getText().length());
        body.addView(titleField, lpMatchTop(6));

        String notesPreview =
                CaptureLogic.buildNotes(titleField.getText().toString(), sharedText, null);
        if (!notesPreview.isEmpty()) {
            TextView notesLabel = text("سيُحفظ في الملاحظات", 14, ink, true);
            body.addView(notesLabel, lpMatchTop(14));
            LinearLayout notesCard = card();
            TextView notes = text(notesPreview, 14, muted, false);
            notes.setTextIsSelectable(true);
            notesCard.addView(notes);
            body.addView(notesCard, lpMatchTop(6));
        }

        Button create = primaryButton("إنشاء مهمة");
        create.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        createTask();
                    }
                });
        body.addView(create, lpMatchTop(16));

        Button assistant = secondaryButton("إرسال للمساعد لاستخراج مهام", teal);
        assistant.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        haptic(v);
                        sendToAssistant();
                    }
                });
        body.addView(assistant, lpMatchTop(8));

        if (!sharedImages.isEmpty()) {
            saveImageButton = secondaryButton("حفظ الصورة كمرفق لاحقاً", ink);
            saveImageButton.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            haptic(v);
                            saveImagesOnly();
                        }
                    });
            body.addView(saveImageButton, lpMatchTop(8));
        }

        statusView = text("", 13, muted, false);
        statusView.setGravity(Gravity.CENTER);
        body.addView(statusView, lpMatchTop(10));

        addCancelButton();
    }

    private void addCancelButton() {
        Button cancel = smallButton("إلغاء", muted);
        cancel.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        finish();
                    }
                });
        LinearLayout.LayoutParams lp = lpMatchTop(4);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(cancel, lp);
    }

    private void setStatus(String message) {
        if (statusView != null) statusView.setText(t(message));
    }

    // ---------- الإجراءات ----------

    private void createTask() {
        if (busy) return;
        final String title = titleField == null ? "" : titleField.getText().toString().trim();
        if (title.isEmpty()) {
            if (titleField != null) {
                titleField.setError(t("اكتب عنواناً للمهمة أولاً"));
                titleField.requestFocus();
            }
            return;
        }
        busy = true;
        setStatus("جارٍ الحفظ…");
        // نسخ الصور قد يبطئ؛ على خيط خلفي ثم إنشاء المهمة على الرئيسي
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                final List<String> notes = copyImagesToAttachments();
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                busy = false;
                                                Task task = new Task();
                                                task.title = title;
                                                task.notes =
                                                        CaptureLogic.buildNotes(
                                                                title, sharedText, notes);
                                                task.priority = 1;
                                                task.recurrence = "none";
                                                TaskDb db = new TaskDb(ShareCaptureActivity.this);
                                                try {
                                                    db.insert(task);
                                                    for (String[] att : savedAttachments) {
                                                        db.addAttachment(
                                                                task.uuid, att[0], att[1], att[2],
                                                                att[3]);
                                                    }
                                                } finally {
                                                    db.close();
                                                }
                                                TaskActions.afterLocalChange(
                                                        ShareCaptureActivity.this);
                                                toast("أُضيفت المهمة ✓");
                                                finish();
                                            }
                                        });
                            }
                        })
                .start();
    }

    private void sendToAssistant() {
        if (busy) return;
        busy = true;
        // احفظ الصور أولاً حتى لا تضيع بانتهاء إذن المشاركة المؤقت
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                copyImagesToAttachments();
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                busy = false;
                                                Intent intent =
                                                        new Intent(
                                                                ShareCaptureActivity.this,
                                                                AssistantActivity.class);
                                                intent.putExtra(
                                                        EXTRA_ASSISTANT_PREFILL,
                                                        CaptureLogic.assistantPrompt(
                                                                sharedSubject,
                                                                sharedText,
                                                                !sharedImages.isEmpty(),
                                                                lang));
                                                intent.putExtra(
                                                        EXTRA_ASSISTANT_ACTION,
                                                        ASSISTANT_ACTION_EXTRACT_TASKS);
                                                intent.addFlags(
                                                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                                                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                                startActivity(intent);
                                                finish();
                                            }
                                        });
                            }
                        })
                .start();
    }

    private void saveImagesOnly() {
        if (busy) return;
        busy = true;
        if (saveImageButton != null) saveImageButton.setEnabled(false);
        setStatus("جارٍ حفظ الصورة…");
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                final List<String> notes = copyImagesToAttachments();
                                runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                busy = false;
                                                if (notes.isEmpty()) {
                                                    setStatus(
                                                            "تعذّر حفظ الصورة. جرّب المشاركة"
                                                                + " مجدداً.");
                                                    if (saveImageButton != null) {
                                                        saveImageButton.setEnabled(true);
                                                    }
                                                } else {
                                                    setStatus(
                                                            tf(
                                                                    "حُفظت الصورة في ملفات التطبيق"
                                                                        + " (%s) وستُرفق عند إنشاء"
                                                                        + " المهمة.",
                                                                    notes.size()));
                                                    toast("حُفظت الصورة كمرفق ✓");
                                                }
                                            }
                                        });
                            }
                        })
                .start();
    }

    /**
     * نسخ الصور المشاركة إلى files/attachments/ مرة واحدة فقط لكل شاشة؛ يعيد أسطر ملاحظات «مرفق
     * محفوظ: attachments/<name>». صورة تتجاوز السقف أو يتعذّر قراءتها تُتخطى دون إسقاط بقية
     * العملية.
     */
    private synchronized List<String> copyImagesToAttachments() {
        if (!savedAttachmentNotes.isEmpty() || sharedImages.isEmpty()) {
            return new ArrayList<>(savedAttachmentNotes);
        }
        File dir = new File(getFilesDir(), ATTACHMENTS_DIR);
        if (!dir.exists() && !dir.mkdirs()) return new ArrayList<>();
        long stamp = System.currentTimeMillis();
        for (int i = 0; i < sharedImages.size(); i++) {
            Uri uri = sharedImages.get(i);
            String mime = getContentResolver().getType(uri);
            String ext = CaptureLogic.extensionForMime(mime);
            File out = new File(dir, "share-" + stamp + "-" + (i + 1) + "." + ext);
            if (copyUri(uri, out)) {
                savedAttachments.add(
                        new String[] {
                            out.getName(),
                            mime == null ? "" : mime,
                            out.getAbsolutePath(),
                            uri.toString()
                        });
                savedAttachmentNotes.add(
                        tf("مرفق محفوظ: %s", ATTACHMENTS_DIR + "/" + out.getName()));
            } else if (out.exists()) {
                out.delete();
            }
        }
        return new ArrayList<>(savedAttachmentNotes);
    }

    private boolean copyUri(Uri uri, File out) {
        InputStream in = null;
        OutputStream os = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) return false;
            os = new FileOutputStream(out);
            byte[] buffer = new byte[16 * 1024];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > MAX_IMAGE_BYTES) return false;
                os.write(buffer, 0, read);
            }
            os.flush();
            return total > 0;
        } catch (Exception e) {
            return false;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
            try {
                if (os != null) os.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** فك ترميز معاينة مصغّرة (أقصى بعد ~1024px) دون تحميل الصورة كاملة. */
    private Bitmap decodePreview(Uri uri) {
        InputStream boundsIn = null;
        InputStream in = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            boundsIn = getContentResolver().openInputStream(uri);
            if (boundsIn == null) return null;
            BitmapFactory.decodeStream(boundsIn, null, bounds);
            int sample = 1;
            while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            return BitmapFactory.decodeStream(in, null, options);
        } catch (Exception e) {
            return null;
        } finally {
            try {
                if (boundsIn != null) boundsIn.close();
            } catch (Exception ignored) {
            }
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
    }
}
