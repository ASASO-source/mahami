package io.github.asaso.mahami;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * مزوّد مرفقات المهام (0.6.34): يخدم قراءة فقط ملفات filesDir/attachments التي نسخها التطبيق نفسه،
 * لفتحها في عارض نظام أو مشاركتها بإذن مؤقت للمستقبِل بدل file:// المكشوف. غير مُصدَّر، وأي اسم
 * خارج تلك المجلدة أو بمسار متسلل يُرفض. يحتاج تسجيلاً في AndroidManifest (انظر تقرير مسار
 * المرفقات).
 */
public class AttachmentProvider extends ContentProvider {

    public static final String AUTHORITY = "io.github.asaso.mahami.attachments";
    static final String DIR_NAME = "attachments";

    /** URI محتوى آمن لملف مرفق محلي، أو null إن لا اسم آمن. */
    static Uri uriFor(File file) {
        if (file == null || !AttachmentLogic.isSafeFileName(file.getName())) {
            return null;
        }
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(file.getName())
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    /** ملف كاميرا الذكاء القابل للكتابة من تطبيق الكاميرا. */
    static boolean isCameraName(String name) {
        return name != null
                && name.startsWith("ai-camera-")
                && name.endsWith(".jpg")
                && AttachmentLogic.isSafeFileName(name);
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        if (getContext() == null || uri == null || !AUTHORITY.equals(uri.getAuthority())) {
            throw new FileNotFoundException();
        }
        String name = uri.getLastPathSegment();
        if (!AttachmentLogic.isSafeFileName(name)) {
            throw new FileNotFoundException();
        }
        File dir = new File(getContext().getFilesDir(), DIR_NAME);
        File file = new File(dir, name);
        try {
            String dirPath = dir.getCanonicalPath();
            String filePath = file.getCanonicalPath();
            if (!filePath.startsWith(dirPath + File.separator)
                    || (!file.isFile() && !isCameraName(name))) {
                throw new FileNotFoundException();
            }
        } catch (java.io.IOException e) {
            throw new FileNotFoundException();
        }
        return file;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolve(uri);
        if (mode != null && mode.startsWith("w")) {
            // كتابة لملف كاميرا الذكاء وحده، بإذن مؤقت للكاميرا
            if (!isCameraName(file.getName())) {
                throw new FileNotFoundException();
            }
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            return ParcelFileDescriptor.open(
                    file,
                    ParcelFileDescriptor.MODE_WRITE_ONLY
                            | ParcelFileDescriptor.MODE_CREATE
                            | ParcelFileDescriptor.MODE_TRUNCATE);
        }
        if (mode != null && !mode.startsWith("r")) {
            throw new FileNotFoundException();
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(
            Uri uri,
            String[] projection,
            String selection,
            String[] selectionArgs,
            String sortOrder) {
        MatrixCursor cursor =
                new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File file = resolve(uri);
            cursor.addRow(new Object[] {file.getName(), file.length()});
        } catch (FileNotFoundException ignored) {
            // صف فارغ: المستقبِل يتعامل مع غياب الاسم/الحجم
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        try {
            File file = resolve(uri);
            return AttachmentLogic.mimeFor("", file.getName());
        } catch (FileNotFoundException e) {
            return "application/octet-stream";
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
