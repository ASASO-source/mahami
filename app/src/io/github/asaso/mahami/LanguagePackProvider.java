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
 * مزوّد مشاركة ملف حزمة لغة واحد: يخدم قراءة فقط ملفات cacheDir/language_pack_share التي يكتبها
 * التطبيق نفسه عند ضغط «مشاركة»، بإذن مؤقت لمن يستقبل المشاركة. غير مُصدَّر، وأي اسم خارج تلك
 * المجلدة أو بمسار متسلل يُرفض.
 */
public class LanguagePackProvider extends ContentProvider {

    public static final String AUTHORITY = "io.github.asaso.mahami.languagepack";
    static final String SHARE_DIR = "language_pack_share";

    @Override
    public boolean onCreate() {
        return true;
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        if (getContext() == null || uri == null || !AUTHORITY.equals(uri.getAuthority())) {
            throw new FileNotFoundException();
        }
        String name = uri.getLastPathSegment();
        if (name == null
                || name.contains("/")
                || name.contains("\\")
                || name.contains("..")
                || !name.endsWith(".json")) {
            throw new FileNotFoundException();
        }
        File dir = new File(getContext().getCacheDir(), SHARE_DIR);
        File file = new File(dir, name);
        try {
            String dirPath = dir.getCanonicalPath();
            String filePath = file.getCanonicalPath();
            if (!filePath.startsWith(dirPath + File.separator) || !file.isFile()) {
                throw new FileNotFoundException();
            }
        } catch (java.io.IOException e) {
            throw new FileNotFoundException();
        }
        return file;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !mode.startsWith("r")) {
            throw new FileNotFoundException();
        }
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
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
        return "application/json";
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
