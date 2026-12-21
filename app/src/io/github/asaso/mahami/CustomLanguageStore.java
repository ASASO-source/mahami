package io.github.asaso.mahami;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * تخزين حزم اللغات المضافة محلياً فقط: ملف JSON لكل حزمة في getNoBackupFilesDir (خارج النسخ
 * الاحتياطي التلقائي للنظام)، ولا تدخل مزامنة المهام ولا نسخة التطبيق الاحتياطية (BackupManager
 * بقائمة سماح لا تشملها، وقيمة اللغة المضافة تُسقَط من إعداداته). نقلها لجهاز آخر بتصدير/مشاركة
 * صريحة من المستخدم فقط.
 *
 * <p>التحميل كسول: عند أول طلب لغة مضافة تُقرأ حزمتها وحدها وتُسجَّل في I18n؛ قائمة الإعدادات تحمل
 * الكل. ملف تالف أو محذوف يعني غياب الحزمة فيرجع AppPrefs للعربية بأمان.
 */
public final class CustomLanguageStore {

    private CustomLanguageStore() {}

    private static boolean allLoaded;

    static File dir(Context context) {
        return new File(context.getApplicationContext().getNoBackupFilesDir(), "language_packs");
    }

    private static File fileFor(Context context, String id) {
        // المعرّف مولّد داخلياً؛ تنقية دفاعية ضد أي مسار وارد
        String safe = id == null ? "" : id.replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(dir(context), safe + ".json");
    }

    /**
     * التأكد أن حزمة الوضع الحالي محملة ومسجلة. يعيد true إن وُجدت صالحة؛ false تعني حذفاً/تلفاً
     * فيرجع المستدعي للعربية. لا يُستدعى إلا لوضع لغة مضافة.
     */
    public static synchronized boolean ensureLoadedForMode(Context context, String mode) {
        String id = LanguagePackLogic.modeId(mode);
        if (id == null) return false;
        if (I18n.customPack(id) != null) return true;
        LanguagePackLogic.Pack pack = loadOne(context, id);
        if (pack == null) return false;
        I18n.registerCustomPack(pack);
        return true;
    }

    /** كل الحزم المحفوظة مرتبة بالاسم (لقائمة الإعدادات). */
    public static synchronized List<LanguagePackLogic.Pack> list(Context context) {
        List<LanguagePackLogic.Pack> packs = new ArrayList<>();
        File[] files = dir(context).listFiles();
        if (files != null) {
            for (File file : files) {
                String name = file.getName();
                if (!name.endsWith(".json")) continue;
                String id = name.substring(0, name.length() - 5);
                LanguagePackLogic.Pack pack = I18n.customPack(id);
                if (pack == null) pack = loadOne(context, id);
                if (pack != null) {
                    I18n.registerCustomPack(pack);
                    packs.add(pack);
                }
            }
        }
        Collections.sort(
                packs,
                new Comparator<LanguagePackLogic.Pack>() {
                    @Override
                    public int compare(LanguagePackLogic.Pack a, LanguagePackLogic.Pack b) {
                        return String.valueOf(a.name).compareToIgnoreCase(String.valueOf(b.name));
                    }
                });
        allLoaded = true;
        return packs;
    }

    public static boolean allLoaded() {
        return allLoaded;
    }

    private static LanguagePackLogic.Pack loadOne(Context context, String id) {
        File file = fileFor(context, id);
        if (!file.isFile() || file.length() > LanguagePackLogic.MAX_FILE_BYTES) {
            return null;
        }
        try {
            String text = new String(readAll(file), StandardCharsets.UTF_8);
            LanguagePackLogic.Parsed parsed = LanguagePackLogic.parse(text, file.length());
            LanguagePackLogic.Pack pack =
                    parsed.build(
                            parsed.suggestedName, parsed.suggestedCode,
                            parsed.suggestedRtl, parsed.suggestedFallback);
            pack.id = id;
            return pack;
        } catch (Exception e) {
            // حزمة تالفة لا تُسقط التطبيق: تُعامل كمحذوفة
            return null;
        }
    }

    /** حفظ حزمة معتمدة (تستبدل أي حزمة بنفس الاسم) وتسجيلها. يعيد الحزمة بمعرّفها النهائي. */
    public static synchronized LanguagePackLogic.Pack save(
            Context context, LanguagePackLogic.Pack pack) throws IOException {
        for (LanguagePackLogic.Pack existing : list(context)) {
            if (existing.name != null && existing.name.equalsIgnoreCase(pack.name)) {
                delete(context, existing.id);
            }
        }
        pack.id = LanguagePackLogic.idForName(pack.name);
        File dir = dir(context);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("language_packs dir");
        }
        String json =
                LanguagePackLogic.exportJson(
                        pack.name, pack.code, pack.rtl, pack.fallback, pack.strings);
        File tmp = new File(dir, pack.id + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } finally {
            out.close();
        }
        File target = fileFor(context, pack.id);
        if (!tmp.renameTo(target)) {
            // بعض أنظمة الملفات لا تستبدل: احذف ثم انقل
            if (target.exists()) target.delete();
            if (!tmp.renameTo(target)) {
                tmp.delete();
                throw new IOException("language pack rename");
            }
        }
        I18n.registerCustomPack(pack);
        return pack;
    }

    /** حذف حزمة من الجهاز ومن سجل الذاكرة. */
    public static synchronized boolean delete(Context context, String id) {
        I18n.unregisterCustomPack(id);
        File file = fileFor(context, id);
        return !file.exists() || file.delete();
    }

    private static byte[] readAll(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
                if (buffer.size() > LanguagePackLogic.MAX_FILE_BYTES) {
                    throw new IOException("too large");
                }
            }
            return buffer.toByteArray();
        } finally {
            in.close();
        }
    }
}
