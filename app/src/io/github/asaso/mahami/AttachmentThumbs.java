package io.github.asaso.mahami;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * تحميل كسول خفيف لمصغرات صور المرفقات (0.6.34): فكّ بعيّنة قوة-2 في خيط خلفي واحد، قصّ مربع مركزي،
 * ذاكرة LRU محدودة بالبايتات، ووسم العرض بمفتاح الملف حتى لا تصل مصغرة متأخرة إلى بلاطة أعيد
 * استخدامها. لا يُفكّ أي ملف غير صورة، ولا تُحجز الواجهة أبداً.
 */
final class AttachmentThumbs {

    /** حد ذاكرة المصغرات: ~4MB مهما كثرت البطاقات. */
    private static final int CACHE_BYTES = 4 * 1024 * 1024;

    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(CACHE_BYTES) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };

    // خيطان: مصغرات كثيرة لا تحجب فكّ صورة العارض أو نسخ مرفق
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** بصمات محتوى مخزنة: مسار|حجم|تعديل -> SHA-256. */
    private static final Map<String, String> FINGERPRINTS = new ConcurrentHashMap<>();

    private AttachmentThumbs() {}

    static String keyFor(File file, int targetPx) {
        return file.getAbsolutePath()
                + "|"
                + file.length()
                + "|"
                + file.lastModified()
                + "|"
                + targetPx;
    }

    /**
     * يطلب مصغرة مربعة في العرض المعطى؛ يبقى العنصر النائب ظاهراً حتى تصل، وفشل الفك يتركه كما هو.
     */
    static void loadInto(final ImageView view, final File file, final int targetPx) {
        if (view == null || file == null) return;
        final String key = keyFor(file, targetPx);
        view.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        final Bitmap bitmap = decodeSquare(file, targetPx);
                        if (bitmap == null) return;
                        CACHE.put(key, bitmap);
                        MAIN.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (key.equals(view.getTag())) {
                                            view.setImageBitmap(bitmap);
                                        }
                                    }
                                });
                    }
                });
    }

    /** إبطال مصغرات ملف حُذف/استُبدل حتى لا تظهر قديمة. */
    static void evict(File file) {
        if (file == null) return;
        String prefix = file.getAbsolutePath() + "|";
        for (String key : CACHE.snapshot().keySet()) {
            if (key.startsWith(prefix)) CACHE.remove(key);
        }
        for (String key : FINGERPRINTS.keySet()) {
            if (key.startsWith(prefix)) FINGERPRINTS.remove(key);
        }
    }

    /**
     * فكّ صورة كاملة بحد أقصى للبعد (عارض ملء الشاشة) مع تدوير EXIF؛ يعيد null عند أي فشل. يُستدعى
     * خلفياً.
     */
    static Bitmap decodeBounded(File file, int maxPx) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize =
                    AttachmentLogic.sampleSize(bounds.outWidth, bounds.outHeight, maxPx);
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (bitmap == null) return null;
            return applyExifRotation(file, bitmap);
        } catch (OutOfMemoryError | Exception e) {
            return null;
        }
    }

    private static Bitmap decodeSquare(File file, int targetPx) {
        Bitmap bitmap = decodeBounded(file, Math.max(targetPx, AttachmentLogic.THUMB_MAX_PX));
        if (bitmap == null) return null;
        int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
        if (side <= 0) return null;
        int x = (bitmap.getWidth() - side) / 2;
        int y = (bitmap.getHeight() - side) / 2;
        Bitmap square = Bitmap.createBitmap(bitmap, x, y, side, side);
        if (square != bitmap) bitmap.recycle();
        if (square.getWidth() > targetPx) {
            Bitmap scaled = Bitmap.createScaledBitmap(square, targetPx, targetPx, true);
            if (scaled != square) square.recycle();
            return scaled;
        }
        return square;
    }

    private static Bitmap applyExifRotation(File file, Bitmap bitmap) {
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            int orientation =
                    exif.getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int degrees;
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    degrees = 90;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    degrees = 180;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    degrees = 270;
                    break;
                default:
                    return bitmap;
            }
            Matrix matrix = new Matrix();
            matrix.postRotate(degrees);
            Bitmap rotated =
                    Bitmap.createBitmap(
                            bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) bitmap.recycle();
            return rotated;
        } catch (IOException | OutOfMemoryError e) {
            return bitmap;
        }
    }

    /**
     * بصمة محتوى ملف محلي مع تخزين مؤقت بمفتاح المسار+الحجم+وقت التعديل؛ فارغة إن تعذّرت القراءة.
     * يُستدعى من خيط خلفي فقط (قراءة ملف كامل).
     */
    static String fingerprint(File file) {
        if (file == null || !file.isFile()) return "";
        String key = file.getAbsolutePath() + "|" + file.length() + "|" + file.lastModified();
        String cached = FINGERPRINTS.get(key);
        if (cached != null) return cached;
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            String hash = AttachmentLogic.sha256Hex(in);
            if (FINGERPRINTS.size() > 256) FINGERPRINTS.clear();
            FINGERPRINTS.put(key, hash);
            return hash;
        } catch (IOException e) {
            return "";
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** تشغيل عمل خلفي خفيف ثم رد على الخيط الرئيسي. */
    static void runBackground(Runnable work) {
        EXECUTOR.execute(work);
    }

    static void postMain(Runnable work) {
        MAIN.post(work);
    }
}
