package io.github.asaso.mahami;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * قراءة مرفق ذكاء من منتقي النظام أو ملف كاميرا (0.6.38): صورة تُصغَّر وتُضغط JPEG base64، PDF
 * يُرسم أول صفحاته صوراً، وملف نصي يُقرأ مقصوصاً. كله في الذاكرة؛ لا نسخ دائم ولا مزامنة. يُستدعى
 * من خيط خلفي.
 */
public final class AiAttachmentStore {

    private AiAttachmentStore() {}

    public static final class Result {
        public AiAttachmentLogic.Item item;
        public String errorAr;
    }

    public static Result importUri(Context context, Uri uri) {
        Result result = new Result();
        try {
            String name = displayName(context, uri);
            String mime = context.getContentResolver().getType(uri);
            int kind = AiAttachmentLogic.kindFor(mime, name);
            if (kind < 0) {
                result.errorAr =
                        "نوع الملف غير مدعوم للذكاء: " + name + " (صور وPDF وملفات نصية فقط)";
                return result;
            }
            AiAttachmentLogic.Item item = new AiAttachmentLogic.Item();
            item.name = name;
            item.mime = mime == null ? "" : mime;
            item.kind = kind;
            if (kind == AiAttachmentLogic.KIND_IMAGE) {
                Bitmap bitmap = decodeScaled(context, uri);
                if (bitmap == null) {
                    result.errorAr = "تعذّرت قراءة الصورة: " + name;
                    return result;
                }
                item.imageBase64.add(encodeJpeg(bitmap));
                bitmap.recycle();
            } else if (kind == AiAttachmentLogic.KIND_PDF) {
                renderPdf(context, uri, item);
                if (item.imageBase64.isEmpty()) {
                    result.errorAr = "تعذّرت قراءة PDF: " + name;
                    return result;
                }
            } else {
                String text = readText(context, uri);
                item.truncated = text.length() > AiAttachmentLogic.MAX_TEXT_CHARS;
                item.textContent = AiAttachmentLogic.clipText(text);
            }
            result.item = item;
            return result;
        } catch (Exception e) {
            result.errorAr = "تعذّرت قراءة المرفق: " + e.getMessage();
            return result;
        }
    }

    /** صورة كاميرا من ملف محلي كتبه تطبيق الكاميرا. */
    public static Result importCameraFile(File file) {
        Result result = new Result();
        try {
            Bitmap bitmap = decodeScaledFile(file);
            if (bitmap == null) {
                result.errorAr = "تعذّرت قراءة صورة الكاميرا";
                return result;
            }
            AiAttachmentLogic.Item item = new AiAttachmentLogic.Item();
            item.name = "صورة كاميرا.jpg";
            item.mime = "image/jpeg";
            item.kind = AiAttachmentLogic.KIND_IMAGE;
            item.imageBase64.add(encodeJpeg(bitmap));
            bitmap.recycle();
            result.item = item;
            return result;
        } catch (Exception e) {
            result.errorAr = "تعذّرت قراءة صورة الكاميرا";
            return result;
        }
    }

    private static String displayName(Context context, Uri uri) {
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
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    String name = cursor.getString(idx);
                    if (name != null && !name.trim().isEmpty()) {
                        return name.trim();
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        String segment = uri.getLastPathSegment();
        return segment == null || segment.isEmpty() ? "مرفق" : segment;
    }

    private static Bitmap decodeScaled(Context context, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = context.getContentResolver().openInputStream(uri);
        try {
            BitmapFactory.decodeStream(in, null, bounds);
        } finally {
            if (in != null) in.close();
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
        in = context.getContentResolver().openInputStream(uri);
        Bitmap bitmap;
        try {
            bitmap = BitmapFactory.decodeStream(in, null, opts);
        } finally {
            if (in != null) in.close();
        }
        return scaleToLimit(bitmap);
    }

    private static Bitmap decodeScaledFile(File file) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        bitmap = applyExif(file, bitmap);
        return scaleToLimit(bitmap);
    }

    private static int sampleSize(int width, int height) {
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= AiAttachmentLogic.MAX_IMAGE_DIM) {
            sample *= 2;
        }
        return sample;
    }

    private static Bitmap scaleToLimit(Bitmap bitmap) {
        if (bitmap == null) return null;
        int max = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (max <= AiAttachmentLogic.MAX_IMAGE_DIM) return bitmap;
        float ratio = AiAttachmentLogic.MAX_IMAGE_DIM / (float) max;
        Bitmap scaled =
                Bitmap.createScaledBitmap(
                        bitmap,
                        Math.round(bitmap.getWidth() * ratio),
                        Math.round(bitmap.getHeight() * ratio),
                        true);
        if (scaled != bitmap) bitmap.recycle();
        return scaled;
    }

    private static Bitmap applyExif(File file, Bitmap bitmap) {
        if (bitmap == null) return null;
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            int orientation =
                    exif.getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int degrees =
                    orientation == ExifInterface.ORIENTATION_ROTATE_90
                            ? 90
                            : orientation == ExifInterface.ORIENTATION_ROTATE_180
                                    ? 180
                                    : orientation == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            if (degrees == 0) return bitmap;
            Matrix matrix = new Matrix();
            matrix.postRotate(degrees);
            Bitmap rotated =
                    Bitmap.createBitmap(
                            bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) bitmap.recycle();
            return rotated;
        } catch (Exception e) {
            return bitmap;
        }
    }

    private static String encodeJpeg(Bitmap bitmap) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    private static void renderPdf(Context context, Uri uri, AiAttachmentLogic.Item item)
            throws Exception {
        ParcelFileDescriptor fd = context.getContentResolver().openFileDescriptor(uri, "r");
        if (fd == null) return;
        PdfRenderer renderer = new PdfRenderer(fd);
        try {
            int pages = Math.min(renderer.getPageCount(), AiAttachmentLogic.MAX_PDF_PAGES);
            for (int i = 0; i < pages; i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                try {
                    float ratio =
                            Math.min(
                                    1f,
                                    AiAttachmentLogic.MAX_IMAGE_DIM
                                            / (float) Math.max(page.getWidth(), page.getHeight()));
                    int w = Math.max(1, Math.round(page.getWidth() * ratio));
                    int h = Math.max(1, Math.round(page.getHeight() * ratio));
                    Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(0xFFFFFFFF);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    item.imageBase64.add(encodeJpeg(bitmap));
                    bitmap.recycle();
                } finally {
                    page.close();
                }
            }
            item.truncated = renderer.getPageCount() > pages;
        } finally {
            renderer.close();
            fd.close();
        }
    }

    private static String readText(Context context, Uri uri) throws Exception {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) return "";
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[32 * 1024];
            int read;
            long total = 0;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > AiAttachmentLogic.MAX_SOURCE_BYTES) {
                    break;
                }
                out.write(buffer, 0, read);
                if (out.size() > AiAttachmentLogic.MAX_TEXT_CHARS * 4) {
                    break;
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }
}
