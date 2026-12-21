package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * حفظ صوت حركة الثواني وصوت الإشعار المخصصين (0.6.33): ملف واحد لكل خانة في filesDir/custom_sounds
 * وبياناته وتفضيلات الثواني في mahami_custom_sounds — محلياً فقط: لا مزامنة ولا نسخة احتياطية
 * لملفات الصوت ولا أذونات تخزين (نسخ عبر SAF بضغطة المستخدم فقط)، كأصوات التركيز المحلية. السقوف
 * والقرارات النقية في CustomSoundLogic وتُفرض أثناء النسخ نفسه لا بعده.
 *
 * <p>الاستبدال آمن: يُنسخ الجديد لملف مؤقت ويُفحص صيغةً ومدةً وحجماً قبل أن يحل محل القديم، ففشل أي
 * خطوة يبقي الصوت السابق عاملاً كما هو.
 */
public final class CustomSoundStore {
    private CustomSoundStore() {}

    private static final String PREFS = "mahami_custom_sounds";

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(int slot, String suffix) {
        return (slot == CustomSoundLogic.SLOT_NOTIFICATION ? "notification_" : "tick_") + suffix;
    }

    // ---------- ملفات الخانتين ----------

    public static File customDir(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "custom_sounds");
    }

    public static File customFile(Context context, int slot) {
        return new File(customDir(context), CustomSoundLogic.slotFileName(slot));
    }

    /** هل للخانة ملف مخصص موجود فعلاً وغير فارغ؟ */
    public static boolean hasCustom(Context context, int slot) {
        if (!CustomSoundLogic.isValidSlot(slot)) return false;
        File file = customFile(context, slot);
        return file.isFile() && file.length() > 0;
    }

    /** اسم ملف المستخدم كما اختاره (بياناته، لا يُترجم). */
    public static String customName(Context context, int slot) {
        String name = prefs(context).getString(key(slot, "name"), "");
        return name == null ? "" : name;
    }

    public static long customDurationMs(Context context, int slot) {
        return prefs(context).getLong(key(slot, "duration_ms"), 0);
    }

    public static long customBytes(Context context, int slot) {
        return prefs(context).getLong(key(slot, "bytes"), 0);
    }

    /**
     * نسخ صوت قصير من SAF لخانته بسقف حجم أثناء النسخ، ثم فحص أنه مسار صوتي قابل للفكّ على هذا
     * الجهاز ومدته ضمن حد الخانة، قبل قبوله واستبدال القديم. يُستدعى من خيط خلفي. يعيد
     * CustomSoundLogic.IMPORT_*. نجاح الاستيراد يختار المخصص فوراً لخانته (ثوانٍ: علم الاختيار؛
     * إشعار: نغمة التذكير المخصصة).
     */
    public static int importCustom(Context context, int slot, Uri uri) {
        if (!CustomSoundLogic.isValidSlot(slot) || uri == null) {
            return CustomSoundLogic.IMPORT_ERROR;
        }
        long declared = queryDeclaredSize(context, uri);
        if (declared > CustomSoundLogic.MAX_CUSTOM_BYTES) {
            return CustomSoundLogic.IMPORT_TOO_LARGE;
        }
        File dir = customDir(context);
        if (!dir.exists() && !dir.mkdirs()) {
            return CustomSoundLogic.IMPORT_ERROR;
        }
        File temp = new File(dir, CustomSoundLogic.slotFileName(slot) + ".tmp");
        InputStream in = null;
        OutputStream out = null;
        long total = 0;
        try {
            in = context.getContentResolver().openInputStream(uri);
            if (in == null) return CustomSoundLogic.IMPORT_ERROR;
            out = new FileOutputStream(temp);
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > CustomSoundLogic.MAX_CUSTOM_BYTES) {
                    closeQuietly(in);
                    closeQuietly(out);
                    temp.delete();
                    return CustomSoundLogic.IMPORT_TOO_LARGE;
                }
                out.write(buffer, 0, read);
            }
            out.flush();
            closeQuietly(out);
            out = null;
            closeQuietly(in);
            in = null;
            long durationMs = probeDurationMs(temp);
            int verdict = CustomSoundLogic.validateImport(slot, total, durationMs);
            if (verdict != CustomSoundLogic.IMPORT_OK) {
                temp.delete();
                return verdict;
            }
            File target = customFile(context, slot);
            File backup = new File(dir, CustomSoundLogic.slotFileName(slot) + ".bak");
            backup.delete();
            boolean hadOld = target.isFile() && target.renameTo(backup);
            if (!temp.renameTo(target)) {
                if (hadOld) backup.renameTo(target);
                temp.delete();
                return CustomSoundLogic.IMPORT_ERROR;
            }
            backup.delete();
            prefs(context)
                    .edit()
                    .putString(key(slot, "name"), queryDisplayName(context, uri))
                    .putLong(key(slot, "duration_ms"), durationMs)
                    .putLong(key(slot, "bytes"), total)
                    .apply();
            selectCustom(context, slot);
            return CustomSoundLogic.IMPORT_OK;
        } catch (Exception e) {
            temp.delete();
            return CustomSoundLogic.IMPORT_ERROR;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
        }
    }

    /**
     * وضع صوت مولّد داخل التطبيق (WAV مقيد) في الخانة نفسها بفحص المدة والحجم والاستبدال الآمن
     * نفسهما (0.6.37).
     */
    public static int importCustomBytes(Context context, int slot, byte[] bytes, String name) {
        if (!CustomSoundLogic.isValidSlot(slot) || bytes == null || bytes.length == 0) {
            return CustomSoundLogic.IMPORT_ERROR;
        }
        if (bytes.length > CustomSoundLogic.MAX_CUSTOM_BYTES) {
            return CustomSoundLogic.IMPORT_TOO_LARGE;
        }
        File dir = customDir(context);
        if (!dir.exists() && !dir.mkdirs()) {
            return CustomSoundLogic.IMPORT_ERROR;
        }
        File temp = new File(dir, CustomSoundLogic.slotFileName(slot) + ".tmp");
        try {
            OutputStream out = new FileOutputStream(temp);
            try {
                out.write(bytes);
                out.flush();
            } finally {
                out.close();
            }
            long durationMs = probeDurationMs(temp);
            int verdict = CustomSoundLogic.validateImport(slot, bytes.length, durationMs);
            if (verdict != CustomSoundLogic.IMPORT_OK) {
                temp.delete();
                return verdict;
            }
            File target = customFile(context, slot);
            File backup = new File(dir, CustomSoundLogic.slotFileName(slot) + ".bak");
            backup.delete();
            boolean hadOld = target.isFile() && target.renameTo(backup);
            if (!temp.renameTo(target)) {
                if (hadOld) backup.renameTo(target);
                temp.delete();
                return CustomSoundLogic.IMPORT_ERROR;
            }
            backup.delete();
            prefs(context)
                    .edit()
                    .putString(key(slot, "name"), name == null ? "مولّد" : name)
                    .putLong(key(slot, "duration_ms"), durationMs)
                    .putLong(key(slot, "bytes"), bytes.length)
                    .apply();
            selectCustom(context, slot);
            return CustomSoundLogic.IMPORT_OK;
        } catch (Exception e) {
            temp.delete();
            return CustomSoundLogic.IMPORT_ERROR;
        }
    }

    /** اختيار المخصص لخانته بعد استيراده أو من الواجهة. */
    public static void selectCustom(Context context, int slot) {
        if (slot == CustomSoundLogic.SLOT_NOTIFICATION) {
            ReminderAlert.setTone(context, ReminderSoundLogic.TONE_CUSTOM);
        } else if (slot == CustomSoundLogic.SLOT_TICK) {
            setTickCustomSelected(context, true);
            TickSoundService.sync(context);
        }
    }

    /**
     * الرجوع للافتراضي دون حذف الملف: الثواني للتنبيه القصير الحقيقي، والإشعار لصوت إشعارات النظام.
     * الملف يبقى قابلاً لإعادة الاختيار أو الحذف صراحة.
     */
    public static void useDefault(Context context, int slot) {
        if (slot == CustomSoundLogic.SLOT_NOTIFICATION) {
            ReminderAlert.setTone(context, ReminderSoundLogic.TONE_SYSTEM);
        } else if (slot == CustomSoundLogic.SLOT_TICK) {
            setTickCustomSelected(context, false);
            TickSoundService.sync(context);
        }
    }

    /**
     * حذف المخصص نهائياً (ملفاً وبيانات) والرجوع للافتراضي في الخانة نفسها. يعيد true إن حُذف شيء.
     */
    public static boolean deleteCustom(Context context, int slot) {
        if (!CustomSoundLogic.isValidSlot(slot)) return false;
        File file = customFile(context, slot);
        boolean existed = file.isFile();
        boolean gone = !file.exists() || file.delete();
        prefs(context)
                .edit()
                .remove(key(slot, "name"))
                .remove(key(slot, "duration_ms"))
                .remove(key(slot, "bytes"))
                .apply();
        useDefault(context, slot);
        return existed && gone;
    }

    // ---------- تفضيلات حركة الثواني ----------

    public static boolean tickEnabled(Context context) {
        return prefs(context).getBoolean("tick_enabled", CustomSoundLogic.DEFAULT_TICK_ENABLED);
    }

    public static void setTickEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("tick_enabled", enabled).apply();
        TickSoundService.sync(context);
    }

    /** مستوى حركة الثواني المستقل 0..100. */
    public static int tickVolume(Context context) {
        return CustomSoundLogic.sanitizeVolume(
                prefs(context).getInt("tick_volume", CustomSoundLogic.DEFAULT_TICK_VOLUME));
    }

    public static void setTickVolume(Context context, int volume) {
        prefs(context)
                .edit()
                .putInt("tick_volume", CustomSoundLogic.sanitizeVolume(volume))
                .apply();
        TickSoundService.sync(context);
    }

    /** اختيار صريح: السماح رغم الصامت و«عدم الإزعاج». */
    public static boolean tickOverrideSilent(Context context) {
        return prefs(context)
                .getBoolean("tick_override_silent", CustomSoundLogic.DEFAULT_TICK_OVERRIDE);
    }

    public static void setTickOverrideSilent(Context context, boolean override) {
        prefs(context).edit().putBoolean("tick_override_silent", override).apply();
        TickSoundService.sync(context);
    }

    public static boolean tickCustomSelected(Context context) {
        return prefs(context).getBoolean("tick_custom_selected", false);
    }

    public static void setTickCustomSelected(Context context, boolean selected) {
        prefs(context).edit().putBoolean("tick_custom_selected", selected).apply();
    }

    /** هل مصدر النبضة الفعلي الآن هو المخصص؟ */
    public static boolean tickUsesCustom(Context context) {
        return CustomSoundLogic.useCustomTick(
                tickCustomSelected(context), hasCustom(context, CustomSoundLogic.SLOT_TICK));
    }

    // ---------- فحص الملف وبيانات SAF ----------

    /**
     * مدة أول مسار صوتي قابل للفكّ على الجهاز بالمللي ثانية، أو -1 لغير الصوتي/غير
     * المدعوم/الفاسد/مدة مجهولة — تُرفض كلها بدل قبول بلا حد مدة فعلي.
     */
    private static long probeDurationMs(File file) {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) {
                    continue;
                }
                int rate =
                        format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                                ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                : 0;
                int channels =
                        format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                                ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                : 0;
                if (rate < 8000 || rate > 192000 || channels < 1 || channels > 8) {
                    return -1;
                }
                codec = MediaCodec.createDecoderByType(mime);
                long durationUs =
                        format.containsKey(MediaFormat.KEY_DURATION)
                                ? format.getLong(MediaFormat.KEY_DURATION)
                                : 0;
                return durationUs > 0 ? durationUs / 1000L : -1;
            }
            return -1;
        } catch (Exception e) {
            return -1;
        } finally {
            if (codec != null) {
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }
            extractor.release();
        }
    }

    private static long queryDeclaredSize(Context context, Uri uri) {
        Cursor cursor = null;
        try {
            cursor =
                    context.getContentResolver()
                            .query(uri, new String[] {OpenableColumns.SIZE}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx);
                }
            }
        } catch (Exception ignored) {
            // الحجم المعلن اختياري؛ السقف أثناء النسخ حاسم
        } finally {
            if (cursor != null) cursor.close();
        }
        return -1L;
    }

    private static String queryDisplayName(Context context, Uri uri) {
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
                    if (name != null) {
                        int dot = name.lastIndexOf('.');
                        if (dot > 0) name = name.substring(0, dot);
                        String clean = SoundLogic.sanitizeLocalName(name);
                        if (!clean.isEmpty()) return clean;
                    }
                }
            }
        } catch (Exception ignored) {
            // الاسم اختياري
        } finally {
            if (cursor != null) cursor.close();
        }
        return "";
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
            }
        }
    }
}
