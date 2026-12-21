package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * محرك صوت التركيز (6.7-beta، وُسّع في 6.8-beta): بثّ تسجيلات حقيقية CC0/ملك عام من assets/sounds
 * وassets/tones (موثقة في LICENSES/ASSETS.md) وأصوات محلية من جهاز المستخدم تُنسخ عبر SAF لملفات
 * التطبيق الخاصة بسقوف صارمة، عبر AudioTrack بنفس منطق المزج والتلاشي وAudioFocus، والضوضاء البنية
 * وحدها مولّدة، نغمات مراحل قصيرة بمسار مستقل، وتفضيلات صوت محلية فقط في ملف mahami_sound لا
 * تُزامَن ولا تُنسخ احتياطياً أبداً.
 *
 * <p>مصدر حالة المزيج الموحّد (إصلاح 6.8): نسخة موثوقة واحدة في الذاكرة هنا؛ الواجهة تقرأها وتكتبها
 * عبر loadMix/saveMix، والخدمة/المحرك يقرآنها عند كل بدء/استئناف، والحفظ الدائم مرآة لها بصيغة v3
 * (قنوات مضافة للخلاط، 0.6.34). لا نسخة ثالثة تتباعد عن الباقي.
 *
 * <p>صوت الخلفية USAGE_MEDIA/CONTENT_TYPE_MUSIC مع AudioFocus كامل: خفض عند طلب خفض، إيقاف مؤقت
 * قابل للاستئناف عند مقاطعة عابرة (مكالمة)، وإيقاف دون استئناف تلقائي عند أخذ تطبيق آخر التركيز.
 * النغمة USAGE_ALARM/CONTENT_TYPE_SONIFICATION بمستوى مستقل، وتخفض الخلفية مؤقتاً أثناءها، ولا
 * تُسمع أثناء مكالمة.
 */
public final class AmbientEngine {

    private static final String PREFS = "mahami_sound";
    private static final int CHUNK_FRAMES = 1024;

    // ---------- تفضيلات محلية (لا تُزامَن) ----------

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * ترحيل لمرة واحدة من علمَي «صوت/اهتزاز انتقال المراحل» القديمين إلى اختيارات نغمة لكل حدث، ثم
     * إطفاء العلمين القديمين نهائياً: مواضع النداء القديمة (مستقبِل المنبّه والشاشة الرئيسية) تتحقق
     * منهما قبل رنين النظام، وإطفاؤهما يمنع ازدواج الرنين مع النغمات الجديدة بعد أن صار التنبيه
     * مركزياً في FocusStore.advanceIfDue. يُستدعى قبل أي تنبيه وقبل بناء واجهة الصوت، فلا يسبقه
     * رنين قديم أبداً.
     */
    public static synchronized void ensureMigrated(Context context) {
        SharedPreferences p = prefs(context);
        if (p.getBoolean("migrated_v66", false)) return;
        boolean oldSound = AppPrefs.focusSound(context);
        boolean oldVibrate = AppPrefs.focusVibrate(context);
        int[] choices = SoundLogic.defaultToneChoices();
        if (!oldSound) {
            int replacement = oldVibrate ? SoundLogic.CHOICE_VIBRATE : SoundLogic.CHOICE_MUTE;
            for (int i = 0; i < choices.length; i++) choices[i] = replacement;
        }
        p.edit()
                .putBoolean("migrated_v66", true)
                .putString("tone_choices", SoundLogic.encodeToneChoices(choices))
                .putBoolean("vibrate_with_tone", oldVibrate)
                .commit();
        AppPrefs.setFocusSound(context, false);
        AppPrefs.setFocusVibrate(context, false);
    }

    // ---------- مصدر حالة المزيج الموحّد (6.8-beta) ----------
    private static SoundLogic.Mix authoritativeMix;

    /**
     * المزيج الموثوق الحالي (نسخة دفاعية): يُهيَّأ مرة من الحفظ الدائم مع ترحيل صيغتي v1/v2 إلى v3
     * وحفظها فوراً، ثم يبقى المرجع الوحيد للواجهة والخدمة والمحرك معاً. لا حفظ سابق يعني مزيجاً
     * نظيفاً بلا أي قناة مضافة (0.6.34: لا قنوات ثابتة افتراضية)، ومزيج قائم تظهر قنواته المهيأة
     * كما هي (ترحيل «مضافة» في SoundLogic.Mix.decode). قنوات محلية حُذفت ملفاتها/بياناتها تُنقّى من
     * المزيج عند التهيئة.
     */
    public static synchronized SoundLogic.Mix loadMix(Context context) {
        if (authoritativeMix == null) {
            String raw = prefs(context).getString("mix", null);
            SoundLogic.Mix decoded = SoundLogic.Mix.decode(raw);
            pruneMissingLocals(context, decoded);
            authoritativeMix = decoded;
            if (raw != null && (raw.trim().startsWith("v1:") || raw.trim().startsWith("v2:"))) {
                // ترحيل لمرة واحدة: تثبيت v3 حتى لا يُعاد فكّ
                // صيغة قديمة ولا تضيع حالة إضافة/تشغيل القنوات.
                // صيغة مجهولة (أحدث من هذه النسخة مثلاً) لا
                // تُكتب فوقها هنا؛ أول حفظ صريح وحده يستبدلها.
                prefs(context).edit().putString("mix", decoded.encodeV3()).apply();
            }
        }
        return authoritativeMix.copy();
    }

    /** حفظ مزيج جديد في المصدر الموحّد ومرآته الدائمة معاً. */
    public static synchronized void saveMix(Context context, SoundLogic.Mix mix) {
        if (mix == null) return;
        authoritativeMix = mix.copy();
        prefs(context).edit().putString("mix", authoritativeMix.encodeV3()).apply();
    }

    /** إزالة قنوات محلية لم تعد موجودة من مزيج (حذف/فساد). */
    private static void pruneMissingLocals(Context context, SoundLogic.Mix mix) {
        if (mix.locals.isEmpty()) return;
        List<SoundLogic.LocalSoundMeta> metas = localSounds(context);
        List<String> dead = new ArrayList<>();
        for (SoundLogic.LocalChannel local : mix.locals) {
            boolean found = false;
            for (SoundLogic.LocalSoundMeta meta : metas) {
                if (meta.id.equals(local.id) && localSoundFile(context, meta.id).isFile()) {
                    found = true;
                    break;
                }
            }
            if (!found) dead.add(local.id);
        }
        for (String id : dead) mix.removeLocal(id);
    }

    // ---------- وصفات مزج المستخدم (محلية فقط) ----------

    public static List<SoundLogic.Recipe> userRecipes(Context context) {
        return SoundLogic.decodeUserRecipes(prefs(context).getString("mix_recipes", null));
    }

    /** حفظ/استبدال وصفة من المزيج الحالي؛ false إن امتلأت القائمة. */
    public static boolean saveUserRecipe(Context context, String name) {
        List<SoundLogic.Recipe> updated =
                SoundLogic.upsertUserRecipe(userRecipes(context), name, loadMix(context));
        if (updated == null) return false;
        prefs(context)
                .edit()
                .putString("mix_recipes", SoundLogic.encodeUserRecipes(updated))
                .apply();
        return true;
    }

    public static void deleteUserRecipe(Context context, String name) {
        prefs(context)
                .edit()
                .putString(
                        "mix_recipes",
                        SoundLogic.encodeUserRecipes(
                                SoundLogic.removeUserRecipe(userRecipes(context), name)))
                .apply();
    }

    // ---------- أصوات محلية من الجهاز (6.8-beta) ----------
    // ملفات خاصة بالتطبيق filesDir/local_sounds/<id>.audio وبيانات
    // في mahami_sound. لا أذونات تخزين (SAF فقط)، لا مزامنة، لا
    // نسخ احتياطي. السقوف في SoundLogic وتُفرض أثناء النسخ نفسه.

    public static final int IMPORT_OK = 0;
    public static final int IMPORT_TOO_LARGE = 1;
    public static final int IMPORT_UNSUPPORTED = 2;
    public static final int IMPORT_FULL = 3;
    public static final int IMPORT_ERROR = 4;

    public static File localSoundsDir(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "local_sounds");
    }

    public static File localSoundFile(Context context, String id) {
        return new File(localSoundsDir(context), SoundLogic.sanitizeLocalId(id) + ".audio");
    }

    /** الأصوات المحلية المحفوظة التي ملفاتها موجودة فعلاً. */
    public static List<SoundLogic.LocalSoundMeta> localSounds(Context context) {
        List<SoundLogic.LocalSoundMeta> metas =
                SoundLogic.decodeLocalSounds(prefs(context).getString("local_sounds", null));
        List<SoundLogic.LocalSoundMeta> present = new ArrayList<>();
        for (SoundLogic.LocalSoundMeta meta : metas) {
            File file = localSoundFile(context, meta.id);
            if (file.isFile() && file.length() > 0) present.add(meta);
        }
        return present;
    }

    private static void saveLocalSounds(Context context, List<SoundLogic.LocalSoundMeta> metas) {
        prefs(context)
                .edit()
                .putString("local_sounds", SoundLogic.encodeLocalSounds(metas))
                .apply();
    }

    public static SoundLogic.LocalSoundMeta localSound(Context context, String id) {
        String clean = SoundLogic.sanitizeLocalId(id);
        for (SoundLogic.LocalSoundMeta meta : localSounds(context)) {
            if (meta.id.equals(clean)) return meta;
        }
        return null;
    }

    /**
     * نسخ صوت من SAF إلى ملفات التطبيق الخاصة بسقف حجم صارم أثناء النسخ (16MB للملف، 64MB للمجموع،
     * 12 صوتاً)، ثم تحقق فعلي أنه مسار صوتي قابل للفكّ على هذا الجهاز قبل قبوله؛ صيغة غير مدعومة
     * تُرفض برسالة صادقة وبلا بقايا. يُستدعى من خيط خلفي. يعيد IMPORT_* ويملأ outMeta عند النجاح.
     */
    public static int importLocalSound(
            Context context, Uri uri, SoundLogic.LocalSoundMeta[] outMeta) {
        if (uri == null) return IMPORT_ERROR;
        List<SoundLogic.LocalSoundMeta> existing = localSounds(context);
        if (existing.size() >= SoundLogic.MAX_LOCAL_SOUNDS) {
            return IMPORT_FULL;
        }
        long declared = queryDeclaredSize(context, uri);
        if (declared > SoundLogic.MAX_LOCAL_FILE_BYTES) {
            return IMPORT_TOO_LARGE;
        }
        if (declared > 0
                && !SoundLogic.canAddLocalSound(
                        existing.size(), SoundLogic.totalLocalBytes(existing), declared)) {
            return IMPORT_TOO_LARGE;
        }
        String id =
                "local_"
                        + Long.toString(System.currentTimeMillis(), 36)
                        + "_"
                        + Integer.toString((int) (Math.random() * 0xFFFFFF), 36);
        id = SoundLogic.sanitizeLocalId(id);
        File dir = localSoundsDir(context);
        if (!dir.exists() && !dir.mkdirs()) return IMPORT_ERROR;
        File temp = new File(dir, id + ".tmp");
        InputStream in = null;
        OutputStream out = null;
        long total = 0;
        try {
            in = context.getContentResolver().openInputStream(uri);
            if (in == null) return IMPORT_ERROR;
            out = new FileOutputStream(temp);
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > SoundLogic.MAX_LOCAL_FILE_BYTES
                        || SoundLogic.totalLocalBytes(existing) + total
                                > SoundLogic.MAX_LOCAL_TOTAL_BYTES) {
                    closeQuietly(in);
                    closeQuietly(out);
                    temp.delete();
                    return IMPORT_TOO_LARGE;
                }
                out.write(buffer, 0, read);
            }
            out.flush();
            closeQuietly(out);
            out = null;
            closeQuietly(in);
            in = null;
            if (total <= 0) {
                temp.delete();
                return IMPORT_UNSUPPORTED;
            }
            // تحقق صيغة/قابلية فكّ قبل القبول النهائي
            long[] probe = probeAudioFile(temp);
            if (probe == null) {
                temp.delete();
                return IMPORT_UNSUPPORTED;
            }
            File target = localSoundFile(context, id);
            if (!temp.renameTo(target)) {
                temp.delete();
                return IMPORT_ERROR;
            }
            String name = queryDisplayName(context, uri);
            SoundLogic.LocalSoundMeta meta =
                    new SoundLogic.LocalSoundMeta(id, name, total, probe[0]);
            existing.add(meta);
            saveLocalSounds(context, existing);
            // قناة جديدة مختارة الآن من المستخدم: مشغّلة
            // بمستوى افتراضي فتظهر في الخلاط (0.6.36: لا يظهر
            // إلا المختار/المستخدم)
            SoundLogic.Mix mix = loadMix(context);
            mix.ensureLocal(id);
            mix.setLocalEnabled(id, true);
            saveMix(context, mix);
            if (outMeta != null && outMeta.length > 0) outMeta[0] = meta;
            return IMPORT_OK;
        } catch (Exception e) {
            temp.delete();
            return IMPORT_ERROR;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
        }
    }

    /**
     * حذف صوت محلي نهائياً: الملف والبيانات وقناته في المزيج ووصفات المستخدم، وأي نغمة مرحلة تشير
     * إليه تعود للكتم (لا صوت شبحي). يعيد true إن حُذف شيء فعلاً.
     */
    public static synchronized boolean deleteLocalSound(Context context, String id) {
        String clean = SoundLogic.sanitizeLocalId(id);
        if (clean.isEmpty()) return false;
        List<SoundLogic.LocalSoundMeta> metas = localSounds(context);
        List<SoundLogic.LocalSoundMeta> kept = new ArrayList<>();
        boolean found = false;
        for (SoundLogic.LocalSoundMeta meta : metas) {
            if (meta.id.equals(clean)) found = true;
            else kept.add(meta);
        }
        File file = localSoundFile(context, clean);
        boolean fileGone = !file.exists() || file.delete();
        if (!found && !fileGone) return false;
        saveLocalSounds(context, kept);
        synchronized (LOCAL_PCM) {
            java.util.Iterator<String> keys = LOCAL_PCM.keySet().iterator();
            while (keys.hasNext()) {
                if (keys.next().startsWith(clean + "@")) {
                    keys.remove();
                }
            }
        }
        SoundLogic.Mix mix = loadMix(context);
        if (mix.removeLocal(clean)) saveMix(context, mix);
        // وصفات تشير للمحذوف: تُنقّى قناته منها وتبقى الوصفة
        List<SoundLogic.Recipe> recipes = userRecipes(context);
        boolean recipesChanged = false;
        List<SoundLogic.Recipe> cleaned = new ArrayList<>();
        for (SoundLogic.Recipe recipe : recipes) {
            SoundLogic.Mix recipeMix = recipe.mix.copy();
            if (recipeMix.removeLocal(clean)) recipesChanged = true;
            cleaned.add(new SoundLogic.Recipe(recipe.name, recipeMix, false));
        }
        if (recipesChanged) {
            prefs(context)
                    .edit()
                    .putString("mix_recipes", SoundLogic.encodeUserRecipes(cleaned))
                    .apply();
        }
        String[] tokens = toneTokens(context);
        boolean tokensChanged = false;
        for (int i = 0; i < tokens.length; i++) {
            if (clean.equals(SoundLogic.localIdFromToneToken(tokens[i]))) {
                tokens[i] = SoundLogic.TOKEN_MUTE;
                tokensChanged = true;
            }
        }
        if (tokensChanged) saveToneTokens(context, tokens);
        return true;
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
            // الحجم المعلن اختياري؛ السقف أثناء النسخ هو الحاسم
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
            // الاسم اختياري؛ المعرّف بديل مقبول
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

    /**
     * فحص ملف صوتي: مسار audio/* وفكّاك موجود على الجهاز ومدة معقولة. يعيد {durationMs} أو null إن
     * غير مدعوم/فاسد.
     */
    private static long[] probeAudioFile(File file) {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                int rate =
                        format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                                ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                : 0;
                int channels =
                        format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                                ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                : 0;
                if (rate < 8000 || rate > 192000 || channels < 1 || channels > 8) {
                    return null;
                }
                // وجود فكّاك فعلي للصيغة على هذا الجهاز
                codec = MediaCodec.createDecoderByType(mime);
                long durationUs =
                        format.containsKey(MediaFormat.KEY_DURATION)
                                ? format.getLong(MediaFormat.KEY_DURATION)
                                : 0;
                return new long[] {Math.max(0L, durationUs / 1000L)};
            }
            return null;
        } catch (Exception e) {
            return null;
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

    public static int autoStopMode(Context context) {
        return SoundLogic.clampAutoStop(
                prefs(context).getInt("auto_stop", SoundLogic.AUTO_STOP_AT_SESSION_END));
    }

    public static void setAutoStopMode(Context context, int mode) {
        prefs(context).edit().putInt("auto_stop", SoundLogic.clampAutoStop(mode)).apply();
    }

    /** رموز نغمات المراحل (6.8) مع ترحيل اختيارات 6.7 تلقائياً. */
    public static String[] toneTokens(Context context) {
        ensureMigrated(context);
        return SoundLogic.decodeToneTokens(prefs(context).getString("tone_choices", null));
    }

    public static String toneToken(Context context, int event) {
        String[] tokens = toneTokens(context);
        if (event < 0 || event >= tokens.length) {
            return SoundLogic.defaultToneTokenForEvent(event);
        }
        return tokens[event];
    }

    public static void saveToneTokens(Context context, String[] tokens) {
        prefs(context)
                .edit()
                .putString("tone_choices", SoundLogic.encodeToneTokens(tokens))
                .apply();
    }

    public static void setToneToken(Context context, int event, String token) {
        String[] tokens = toneTokens(context);
        if (event < 0 || event >= tokens.length) return;
        tokens[event] = SoundLogic.sanitizeToneToken(token);
        saveToneTokens(context, tokens);
    }

    /** توافق قديم: اختيارات مدمجة فقط (المحلي يعيد كتماً هنا). */
    public static int[] toneChoices(Context context) {
        String[] tokens = toneTokens(context);
        int[] choices = new int[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            int choice = SoundLogic.builtInChoiceFromToken(tokens[i]);
            choices[i] = choice < 0 ? SoundLogic.CHOICE_MUTE : choice;
        }
        return choices;
    }

    public static int toneChoice(Context context, int event) {
        int choice = SoundLogic.builtInChoiceFromToken(toneToken(context, event));
        return choice < 0 ? SoundLogic.CHOICE_MUTE : choice;
    }

    public static void setToneChoice(Context context, int event, int choice) {
        setToneToken(context, event, SoundLogic.toneTokenForChoice(choice));
    }

    /** مستوى نغمة التنبيه 0..100، مستقل عن مستوى صوت الخلفية. */
    public static int toneVolume(Context context) {
        return SoundLogic.clampLevel(prefs(context).getInt("tone_volume", 70));
    }

    public static void setToneVolume(Context context, int volume) {
        prefs(context).edit().putInt("tone_volume", SoundLogic.clampLevel(volume)).apply();
    }

    public static boolean vibrateWithTone(Context context) {
        ensureMigrated(context);
        return prefs(context).getBoolean("vibrate_with_tone", true);
    }

    public static void setVibrateWithTone(Context context, boolean on) {
        prefs(context).edit().putBoolean("vibrate_with_tone", on).apply();
    }

    // ---------- تنبيهات المراحل ----------

    /**
     * يُستدعى مركزياً من FocusStore.advanceIfDue عند كل انتقال (شاشة مفتوحة أو منبّه خلفي أو شاشة
     * رئيسية): نغمة/اهتزاز الحدث، وإيقاف/استئناف صوت الخلفية وفق الإيقاف التلقائي.
     */
    public static void onTransition(Context context, FocusStore.AdvanceResult result) {
        onTransition(context, result, null);
    }

    /**
     * كما onTransition مع ردّ اكتمال التنبيه (0.6.33) لمستقبِل المنبّه. مفتاح عدم التكرار من معرّف
     * المرحلة المنتهية: لو وصل الانتقال نفسه من مسارين (معالج الخدمة الأمامية والمنبّه الاحتياطي)
     * نغّم الأول فقط.
     */
    public static void onTransition(
            Context context, FocusStore.AdvanceResult result, Runnable alertDone) {
        ensureMigrated(context);
        boolean sessionFinished = result.mode == PomodoroLogic.MODE_FREE || result.cycleCompleted;
        int event =
                SoundLogic.eventForTransition(
                        result.mode,
                        result.lastFinishedPhase,
                        result.nextPhase,
                        result.cycleCompleted);
        boolean nextAutoStarted = !result.waitingForUser && FocusStore.isRunning(context);
        int action =
                SoundLogic.ambientActionOnTransition(
                        autoStopMode(context), sessionFinished, result.nextPhase, nextAutoStarted);
        // فعل الخلفية قبل النغمة عمداً (0.6.33): إيقاف الخلفية
        // التلقائي عند إتمام الجلسة يوقف أي نغمة قائمة، فلو
        // بدأت نغمة الإتمام قبله لقتلها؛ تبدأ بعده فتصمد.
        FocusSoundService.applyAmbientAction(context, action);
        playEventAlert(
                context, event, FocusAlarmLogic.alertKey(result.finishedPhaseId, event), alertDone);
    }

    /** بدء يدوي من شاشة التركيز: نغمة الحدث واستئناف ما أُوقف للاستراحة. */
    public static void onManualStart(
            Context context, int phase, boolean wasStarted, boolean finishedPending) {
        ensureMigrated(context);
        int event = SoundLogic.eventForManualStart(phase, wasStarted, finishedPending);
        if (event >= 0) {
            // مفتاح عدم التكرار بمعرّف المرحلة البادئة: بدء
            // طازج واحد ينغّم مرة، ونهاية المرحلة نفسها حدث
            // آخر بمفتاح آخر فلا يحجب أحدهما الآخر.
            playEventAlert(
                    context,
                    event,
                    FocusAlarmLogic.alertKey(FocusStore.phaseId(context), event),
                    null);
        }
        if (phase == PomodoroLogic.PHASE_WORK) {
            FocusSoundService.resumeIfAutoPaused(context);
        }
    }

    /** إنهاء جلسة يدوياً: إيقاف الخلفية إن فعّل المستخدم إيقافاً تلقائياً. */
    public static void onSessionEnded(Context context) {
        if (SoundLogic.stopAmbientOnManualSessionEnd(autoStopMode(context))) {
            FocusSoundService.stopAmbient(context);
        } else {
            FocusSoundService.clearAutoPaused(context);
        }
    }

    /** نغمة/اهتزاز حدث وفق اختيار المستخدم لهذا الحدث. */
    public static void playEventAlert(Context context, int event) {
        playEventAlert(context, event, null, null);
    }

    private static final Object ALERT_LOCK = new Object();
    private static final String KEY_RECENT_ALERTS = "recent_alert_keys";

    /**
     * تنبيه حدث بمفتاح عدم تكرار وردّ اكتمال (0.6.33): المفتاح يُفحص ويُسجَّل محفوظاً قبل أي صوت
     * (مرة واحدة على الأكثر ولو ماتت العملية في منتصف النغمة أو وصل المسار الثاني من عملية أخرى)،
     * والمكرر يُرفض صامتاً مع ردّ الاكتمال فوراً حتى لا يعلّق مستقبِل المنبّه. ردّ الاكتمال يُستدعى
     * مرة واحدة بالضبط: بعد انتهاء النغمة، أو فوراً إن لا نغمة (كتم/اهتزاز فقط/مكالمة جارية).
     */
    public static void playEventAlert(
            Context context, int event, String alertKey, Runnable alertDone) {
        ensureMigrated(context);
        final Runnable doneOnce = onceRunnable(alertDone);
        if (alertKey != null) {
            synchronized (ALERT_LOCK) {
                String recent = prefs(context).getString(KEY_RECENT_ALERTS, "");
                if (!FocusAlarmLogic.shouldAlert(recent, alertKey)) {
                    FocusStore.runAlertDone(doneOnce);
                    return;
                }
                prefs(context)
                        .edit()
                        .putString(KEY_RECENT_ALERTS, FocusAlarmLogic.recordAlert(recent, alertKey))
                        .commit();
            }
        }
        String token = toneToken(context, event);
        int action = SoundLogic.alertActionForToken(token, true, vibrateWithTone(context));
        boolean toneStarted = false;
        if (SoundLogic.alertPlaysTone(action) && !inCall(context)) {
            toneStarted = playToneToken(context, token, toneVolume(context), doneOnce);
        }
        if (SoundLogic.alertVibrates(action)) {
            vibrateForEvent(context, event);
        }
        if (!toneStarted) FocusStore.runAlertDone(doneOnce);
    }

    /** غلاف يضمن استدعاء الردّ مرة واحدة مهما تعددت المسارات. */
    private static Runnable onceRunnable(final Runnable inner) {
        if (inner == null) return null;
        final AtomicBoolean fired = new AtomicBoolean(false);
        return new Runnable() {
            @Override
            public void run() {
                if (fired.compareAndSet(false, true)) inner.run();
            }
        };
    }

    /** معاينة رمز من الواجهة: نغمة/محلي، أو اهتزاز إن كان اهتزازاً فقط. */
    public static void previewToken(Context context, String token) {
        String clean = SoundLogic.sanitizeToneToken(token);
        if (SoundLogic.TOKEN_VIBRATE.equals(clean)) {
            vibrateForEvent(context, SoundLogic.EVENT_FOCUS_START);
        } else if (!SoundLogic.TOKEN_MUTE.equals(clean)) {
            playToneToken(context, clean, toneVolume(context));
        }
    }

    /** توافق قديم لمعاينة اختيار مدمج. */
    public static void previewChoice(Context context, int choice) {
        previewToken(context, SoundLogic.toneTokenForChoice(choice));
    }

    /**
     * تشغيل نغمة رمز (مدمجة أو محلية) بمستوى نغمة التنبيه المستقل. المحلية تُفكّ حتى
     * MAX_LOCAL_TONE_SECONDS مع تلاشٍ أخير؛ فشل فكّها صامت آمن (الاهتزاز/الإشعار وصلا).
     */
    public static void playToneToken(Context context, String token, int volumeLevel) {
        playToneToken(context, token, volumeLevel, null);
    }

    /**
     * كما playToneToken مع ردّ اكتمال: true إن بدأ خيط نغمة سيستدعي الردّ عند انتهائها/فشلها،
     * وfalse إن لا نغمة أصلاً فيستدعيه المتصل فوراً.
     */
    static boolean playToneToken(Context context, String token, int volumeLevel, Runnable done) {
        String clean = SoundLogic.sanitizeToneToken(token);
        String localId = SoundLogic.localIdFromToneToken(clean);
        if (!localId.isEmpty()) {
            playLocalTone(context, localId, volumeLevel, done);
            return true;
        }
        int choice = SoundLogic.builtInChoiceFromToken(clean);
        if (choice > SoundLogic.CHOICE_VIBRATE) {
            playTone(context, choice, volumeLevel, done);
            return true;
        }
        return false;
    }

    private static void playLocalTone(
            final Context context,
            final String localId,
            final int volumeLevel,
            final Runnable done) {
        final int generation = nextToneGeneration();
        Thread thread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                // WakeLock مؤقت من الفكّ حتى نهاية النغمة فقط
                                // (0.6.33): بلا هذا قد ينام المعالج أثناء فكّ
                                // ملف محلي عند انطفاء الشاشة فتسقط النغمة.
                                PowerManager.WakeLock wakeLock =
                                        acquireToneWakeLock(
                                                context,
                                                FocusAlarmLogic.wakeLockTimeoutMs(
                                                        SoundLogic.MAX_LOCAL_TONE_SECONDS * 1000L));
                                try {
                                    float[] pcm =
                                            decodeLocalPcm(
                                                    context,
                                                    localId,
                                                    44100,
                                                    SoundLogic.MAX_LOCAL_TONE_SECONDS);
                                    if (pcm == null || pcm.length == 0) {
                                        FocusStore.runAlertDone(done);
                                        return;
                                    }
                                    playPcmOnce(
                                            context,
                                            pcm,
                                            44100,
                                            volumeLevel,
                                            generation,
                                            done,
                                            wakeLock);
                                    wakeLock = null; // حُرّر داخل التشغيل
                                } finally {
                                    releaseToneWakeLock(wakeLock);
                                }
                            }
                        },
                        "mahami-local-tone");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean inCall(Context context) {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        int mode = am.getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION;
    }

    public static void vibrateForEvent(Context context, int event) {
        try {
            Vibrator vibrator;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager manager =
                        (VibratorManager)
                                context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vibrator = manager == null ? null : manager.getDefaultVibrator();
            } else {
                vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vibrator == null || !vibrator.hasVibrator()) return;
            vibrator.vibrate(
                    VibrationEffect.createWaveform(SoundLogic.vibrationPattern(event), -1));
        } catch (Exception ignored) {
            // الاهتزاز اختياري؛ النغمة والإشعار وصلا
        }
    }

    // ---------- موارد صوتية حقيقية من assets (6.7-beta) ----------
    // تسجيلات CC0/ملك عام موثقة في LICENSES/ASSETS.md تُفكّ مرة
    // واحدة إلى PCM أحادي بمعدل المحرك وتُحلّق؛ أي فشل فكّ يعود
    // للتوليد الإجرائي السابق فلا يصمت الصوت أبداً.
    private static final String[] SOUND_ASSETS = {
        "sounds/sound_rain.ogg",
        "sounds/sound_wind.ogg",
        "sounds/sound_waves.ogg",
        "sounds/sound_fire_crackle.ogg",
        "sounds/sound_cafe.ogg",
        "sounds/sound_white_noise.ogg",
        "sounds/sound_pink_noise.ogg",
        null, // الضوضاء البنية: لا مورد حر موثق، تبقى مولّدة
        // 0.6.33: تسجيلات CC0/ملك عام موثقة فردياً في
        // LICENSES/ASSETS.md؛ فشل فكّ أيٍّ منها يصمت قناته
        // وحدها (generate يعيد 0 للجديدة) بلا صوت مولّد بديل.
        "sounds/sound_stream.ogg",
        "sounds/sound_library.ogg",
        "sounds/sound_frogs.ogg",
        "sounds/sound_crickets.ogg",
        "sounds/sound_classroom.ogg",
        "sounds/sound_forest.ogg",
        "sounds/sound_metronome.ogg",
        "sounds/sound_ticktock.ogg",
        // العد التنازلي يعيد استخدام إشارة الوقت CC0
        // الموثقة أصلاً كنغمة مرحلة، بلا ملف مكرر.
        "tones/tone_time_signal.ogg",
        "sounds/sound_birds_dawn.ogg",
        "sounds/sound_owl_night.ogg",
        "sounds/sound_bees.ogg",
        "sounds/sound_waterfall.ogg",
        "sounds/sound_thunder_rain.ogg",
        "sounds/sound_gulls.ogg",
        "sounds/sound_leaves_wind.ogg",
        "sounds/sound_wolf_distant.ogg",
        "sounds/sound_rain_tent.ogg",
        "sounds/sound_jungle_night.ogg"
    };
    private static final String[] TONE_ASSETS = {
        null,
        null,
        "tones/tone_ting_bell.ogg",
        "tones/tone_train_chime.ogg",
        "tones/tone_agogo_bell.ogg",
        "tones/tone_time_signal.ogg",
        "tones/tone_beep.ogg"
    };
    private static final Map<String, float[]> ASSET_PCM = new HashMap<String, float[]>();

    /** يفكّ أصل OGG إلى عيّنات float أحادية بمعدل الهدف، أو null. */
    private static float[] decodeAsset(Context context, String path, int targetRate) {
        String key = path + "@" + targetRate;
        synchronized (ASSET_PCM) {
            float[] cached = ASSET_PCM.get(key);
            if (cached != null) return cached;
        }
        MediaExtractor extractor = new MediaExtractor();
        float[] decoded = null;
        try {
            AssetFileDescriptor afd = context.getAssets().openFd(path);
            extractor.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            decoded = decodeExtractor(extractor, targetRate, 0);
        } catch (Exception e) {
            decoded = null;
        } finally {
            extractor.release();
        }
        if (decoded != null) {
            synchronized (ASSET_PCM) {
                // سقف ذاكرة (0.6.33): حلقات 17 قناة مفكوكة
                // كلها عشرات الميغابايت؛ الاحتفاظ بست كحد أقصى
                // وإعادة فكّ ما طُرد عند الحاجة. الحلقات قيد
                // التشغيل تحتفظ بمرجعها فلا تتأثر بالإخلاء.
                if (ASSET_PCM.size() >= 6) ASSET_PCM.clear();
                ASSET_PCM.put(key, decoded);
            }
        }
        return decoded;
    }

    // ذاكرة PCM محلية محدودة: أربع حلقات كحد أقصى في الذاكرة
    // (الأقدم يُطرد) حتى لا تتراكم حلقات 120 ثانية بلا حد.
    private static final int LOCAL_PCM_CACHE_MAX = 4;
    private static final Map<String, float[]> LOCAL_PCM = new LinkedHashMap<String, float[]>();

    /**
     * فكّ صوت محلي إلى PCM أحادي بمعدل الهدف حتى maxSeconds (سقف ذاكرة صارم)، مع تلاشٍ متقاطع عند
     * نقطة الحلقة إن طُلب. null عند أي فشل — القناة تصمت وحدها بلا انهيار.
     */
    static float[] decodeLocalPcm(Context context, String localId, int targetRate, int maxSeconds) {
        return decodeLocalPcm(context, localId, targetRate, maxSeconds, false);
    }

    static float[] decodeLocalPcm(
            Context context,
            String localId,
            int targetRate,
            int maxSeconds,
            boolean loopCrossfade) {
        String clean = SoundLogic.sanitizeLocalId(localId);
        if (clean.isEmpty()) return null;
        String key =
                clean + "@" + targetRate + ":" + maxSeconds + (loopCrossfade ? ":loop" : ":once");
        synchronized (LOCAL_PCM) {
            float[] cached = LOCAL_PCM.get(key);
            if (cached != null) return cached;
        }
        File file = localSoundFile(context, clean);
        if (!file.isFile() || file.length() <= 0) return null;
        MediaExtractor extractor = new MediaExtractor();
        float[] decoded = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            decoded = decodeExtractor(extractor, targetRate, maxSeconds);
        } catch (Exception e) {
            decoded = null;
        } finally {
            extractor.release();
        }
        if (decoded != null && loopCrossfade) {
            decoded =
                    SoundLogic.applyLoopCrossfade(
                            decoded, Math.min(targetRate / 2, decoded.length / 4));
        }
        if (decoded != null) {
            synchronized (LOCAL_PCM) {
                LOCAL_PCM.put(key, decoded);
                while (LOCAL_PCM.size() > LOCAL_PCM_CACHE_MAX) {
                    String eldest = LOCAL_PCM.keySet().iterator().next();
                    LOCAL_PCM.remove(eldest);
                }
            }
        }
        return decoded;
    }

    /**
     * فكّ أول مسار صوتي في مستخرج جاهز إلى PCM أحادي float بمعدل الهدف. maxSeconds>0 يوقف الفكّ عند
     * السقف (حلقات/ نغمات محلية) فلا تُقرأ بقية ملف طويل أصلاً.
     */
    private static float[] decodeExtractor(
            MediaExtractor extractor, int targetRate, int maxSeconds) {
        MediaCodec codec = null;
        try {
            int trackIndex = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    trackIndex = i;
                    format = f;
                    break;
                }
            }
            if (trackIndex < 0 || format == null) return null;
            extractor.selectTrack(trackIndex);
            int srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            if (srcRate <= 0 || channels < 1) return null;
            long capFrames = maxSeconds > 0 ? (long) srcRate * maxSeconds : Long.MAX_VALUE;
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            java.util.ArrayList<Float> mono = new java.util.ArrayList<Float>();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            int idleRounds = 0;
            while (!outputDone) {
                if (!inputDone) {
                    int inIndex = codec.dequeueInputBuffer(10000);
                    if (inIndex >= 0) {
                        ByteBuffer in = codec.getInputBuffer(inIndex);
                        int size = extractor.readSampleData(in, 0);
                        if (size < 0 || mono.size() >= capFrames) {
                            codec.queueInputBuffer(
                                    inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                int outIndex = codec.dequeueOutputBuffer(info, 10000);
                if (outIndex >= 0) {
                    idleRounds = 0;
                    ByteBuffer out = codec.getOutputBuffer(outIndex);
                    out.position(info.offset);
                    out.limit(info.offset + info.size);
                    java.nio.ShortBuffer shorts = out.asShortBuffer();
                    int frames = shorts.remaining() / Math.max(1, channels);
                    for (int i = 0; i < frames && mono.size() < capFrames; i++) {
                        double sum = 0;
                        for (int c = 0; c < channels; c++) {
                            sum += shorts.get(i * channels + c) / 32768.0;
                        }
                        mono.add((float) (sum / Math.max(1, channels)));
                    }
                    codec.releaseOutputBuffer(outIndex, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            || mono.size() >= capFrames) {
                        outputDone = true;
                    }
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    // بعض الفكّاكات تعلن القنوات/المعدل هنا فقط
                    MediaFormat outFormat = codec.getOutputFormat();
                    if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = Math.max(1, outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        srcRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                } else {
                    // لا مخرجات بعد: مهلة محدودة حتى لا يعلق الفكّ
                    // للأبد على ملف فاسد/صيغة غريبة.
                    if (++idleRounds > 300) return null;
                }
            }
            if (mono.isEmpty() || srcRate <= 0) return null;
            // إعادة عيّنة خطية لمعدل المحرك
            int outLength =
                    (int)
                            Math.min(
                                    (long) mono.size() * targetRate / srcRate,
                                    maxSeconds > 0
                                            ? (long) targetRate * maxSeconds
                                            : Integer.MAX_VALUE);
            float[] decoded = new float[Math.max(1, outLength)];
            for (int i = 0; i < decoded.length; i++) {
                double pos = i * (double) srcRate / targetRate;
                int i0 = (int) pos;
                int i1 = Math.min(mono.size() - 1, i0 + 1);
                double frac = pos - i0;
                decoded[i] = (float) (mono.get(i0) * (1 - frac) + mono.get(i1) * frac);
            }
            return decoded;
        } catch (Exception e) {
            return null;
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignored) {
                }
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }
        }
    }

    // ---------- نغمة قصيرة بمسار مستقل ----------

    private static final Object TONE_LOCK = new Object();
    private static AudioTrack toneTrack;
    private static Thread toneThread;
    // جيل النغمة (0.6.33): كل طلب نغمة جديد أو إيقاف يرفعه،
    // فخيط فكّ نغمة استُبدلت أثناء فكّها يمتنع عن التشغيل
    // بدل مزاحمة النغمة الأحدث أو إعادتها بعد إيقافها.
    private static final AtomicInteger TONE_GENERATION = new AtomicInteger(0);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable unduckRunnable;

    private static int nextToneGeneration() {
        return TONE_GENERATION.incrementAndGet();
    }

    private static boolean toneGenerationCurrent(int generation) {
        return generation == TONE_GENERATION.get();
    }

    /**
     * WakeLock جزئي مؤقت أثناء النغمة فقط (0.6.33): يُحتجز من فكّ النغمة حتى انتهاء تشغيلها ثم
     * يُحرَّر، بمهلة أمان من FocusAlarmLogic — لا منع نوم طوال الجلسة أبداً. فشل الاحتجاز (إذن
     * مفقود في بناء قديم) لا يمنع النغمة.
     */
    static PowerManager.WakeLock acquireToneWakeLock(Context context, long timeoutMs) {
        try {
            PowerManager pm =
                    (PowerManager)
                            context.getApplicationContext().getSystemService(Context.POWER_SERVICE);
            if (pm == null) return null;
            PowerManager.WakeLock wakeLock =
                    pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mahami:focus-tone");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(timeoutMs);
            return wakeLock;
        } catch (Exception ignored) {
            return null;
        }
    }

    static void releaseToneWakeLock(PowerManager.WakeLock wakeLock) {
        if (wakeLock == null) return;
        try {
            if (wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
    }

    /**
     * يشغّل نغمة مرة واحدة ثم يحرّر مسارها؛ نغمة جديدة توقف السابقة، ولا شيء يستمر بعد
     * انتهائها/إغلاق الجلسة. الفكّ والتشغيل في خيط النغمة نفسه تحت WakeLock مؤقت (0.6.33) حتى لا
     * يحجب مستقبِل المنبّه ولا تسقط النغمة بنوم المعالج عند انطفاء الشاشة.
     */
    public static void playTone(final Context context, final int choice, final int volumeLevel) {
        playTone(context, choice, volumeLevel, null);
    }

    static void playTone(
            final Context context, final int choice, final int volumeLevel, final Runnable done) {
        final int generation = nextToneGeneration();
        Thread thread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                final int rate = 44100;
                                PowerManager.WakeLock wakeLock =
                                        acquireToneWakeLock(
                                                context,
                                                FocusAlarmLogic.wakeLockTimeoutMs(
                                                        Math.max(
                                                                4000,
                                                                SoundLogic.toneDurationMs(
                                                                        choice))));
                                try {
                                    // نغمة حقيقية من assets/tones إن وجدت لاختيار
                                    // المستخدم، وإلا المولّدة السابقة؛ الكتم/
                                    // الاهتزاز لا يصلان هنا.
                                    float[] asset = null;
                                    int c = SoundLogic.clampChoice(choice);
                                    if (c < TONE_ASSETS.length && TONE_ASSETS[c] != null) {
                                        asset = decodeAsset(context, TONE_ASSETS[c], rate);
                                    }
                                    final float[] samples;
                                    final int durationMs;
                                    if (asset != null && asset.length > 0) {
                                        int cap = Math.min(asset.length, rate * 4);
                                        samples = new float[cap];
                                        double gain = SoundLogic.levelToGain(volumeLevel) * 0.9;
                                        int fade = Math.min(cap, rate / 5);
                                        for (int i = 0; i < cap; i++) {
                                            double g = gain;
                                            if (i >= cap - fade) {
                                                g *= (cap - i) / (double) fade;
                                            }
                                            double v = asset[i] * g;
                                            samples[i] = (float) Math.max(-1.0, Math.min(1.0, v));
                                        }
                                        durationMs = cap * 1000 / rate;
                                    } else {
                                        samples = SoundLogic.renderTone(choice, rate, volumeLevel);
                                        durationMs = SoundLogic.toneDurationMs(choice);
                                    }
                                    if (samples.length == 0) {
                                        FocusStore.runAlertDone(done);
                                        return;
                                    }
                                    playSamplesBlocking(
                                            samples, rate, durationMs, generation, done, wakeLock);
                                    wakeLock = null; // حُرّر داخل التشغيل
                                } finally {
                                    releaseToneWakeLock(wakeLock);
                                }
                            }
                        },
                        "mahami-tone");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * تشغيل PCM خام مرة واحدة بمستوى نغمة التنبيه وتلاشٍ أخير (نغمة محلية): نفس مسار USAGE_ALARM
     * وخفض الخلفية مؤقتاً، في خيط الفكّ نفسه وتحت WakeLock المحتجَز منه.
     */
    static void playPcmOnce(
            Context context,
            float[] raw,
            int rate,
            int volumeLevel,
            int generation,
            Runnable done,
            PowerManager.WakeLock wakeLock) {
        if (raw == null || raw.length == 0) {
            releaseToneWakeLock(wakeLock);
            FocusStore.runAlertDone(done);
            return;
        }
        float[] samples = new float[raw.length];
        double gain = SoundLogic.levelToGain(volumeLevel) * 0.9;
        int fade = Math.min(raw.length, rate / 5);
        for (int i = 0; i < raw.length; i++) {
            double g = gain;
            if (fade > 0 && i >= raw.length - fade) {
                g *= (raw.length - i) / (double) fade;
            }
            double v = raw[i] * g;
            samples[i] = (float) Math.max(-1.0, Math.min(1.0, v));
        }
        playSamplesBlocking(samples, rate, raw.length * 1000 / rate, generation, done, wakeLock);
    }

    /**
     * بثّ عيّنات جاهزة الكسب مرة واحدة في الخيط الحالي ثم تحرير المسار وWakeLock وردّ الاكتمال —
     * كلها في finally حتى لا يعلق أيٌّ منها لو فشل التشغيل أو قوطع. نغمة استُبدلت أثناء الفكّ (جيل
     * قديم) لا تُشغَّل أصلاً.
     */
    private static void playSamplesBlocking(
            float[] samples,
            int rate,
            int durationMs,
            int generation,
            Runnable done,
            PowerManager.WakeLock wakeLock) {
        AudioTrack track = null;
        try {
            if (samples == null || samples.length == 0 || !toneGenerationCurrent(generation)) {
                return;
            }
            short[] pcm = new short[samples.length];
            for (int i = 0; i < samples.length; i++) {
                pcm[i] = (short) Math.round(samples[i] * 32767f);
            }
            track =
                    new AudioTrack.Builder()
                            .setAudioAttributes(
                                    new AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_ALARM)
                                            .setContentType(
                                                    AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                            .build())
                            .setAudioFormat(
                                    new AudioFormat.Builder()
                                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                            .setSampleRate(rate)
                                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                            .build())
                            .setBufferSizeInBytes(pcm.length * 2)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build();
            synchronized (TONE_LOCK) {
                if (!toneGenerationCurrent(generation)) return;
                stopToneLocked();
                toneTrack = track;
                toneThread = Thread.currentThread();
            }
            track.write(pcm, 0, pcm.length);
            duckAmbientForTone(durationMs);
            track.play();
            Thread.sleep(durationMs + 150L);
        } catch (InterruptedException interrupted) {
            // نغمة أحدث أو إيقاف صريح: نحرّر فوراً في finally
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // النغمة اختيارية؛ الإشعار والاهتزاز وصلا
        } finally {
            synchronized (TONE_LOCK) {
                if (toneTrack == track) toneTrack = null;
                if (toneThread == Thread.currentThread()) {
                    toneThread = null;
                }
            }
            releaseQuietly(track);
            releaseToneWakeLock(wakeLock);
            FocusStore.runAlertDone(done);
        }
    }

    /** إيقاف أي نغمة جارية أو قيد الفكّ فوراً (إغلاق جلسة/نغمة أحدث). */
    public static void stopTone() {
        nextToneGeneration();
        synchronized (TONE_LOCK) {
            stopToneLocked();
        }
    }

    private static void stopToneLocked() {
        if (toneTrack != null) {
            releaseQuietly(toneTrack);
            toneTrack = null;
        }
        if (toneThread != null && toneThread != Thread.currentThread()) {
            // إيقاظ خيط النغمة السابقة من نوم التشغيل حتى يحرّر
            // WakeLock وردّ الاكتمال فوراً بدل انتظار مدتها
            toneThread.interrupt();
            toneThread = null;
        }
    }

    private static void releaseQuietly(AudioTrack track) {
        if (track == null) return;
        try {
            track.pause();
        } catch (Exception ignored) {
        }
        try {
            track.flush();
        } catch (Exception ignored) {
        }
        try {
            track.stop();
        } catch (Exception ignored) {
        }
        try {
            track.release();
        } catch (Exception ignored) {
        }
    }

    private static void duckAmbientForTone(int durationMs) {
        final AmbientEngine engine = runningEngine;
        if (engine == null) return;
        engine.setToneDucked(true);
        if (unduckRunnable != null) MAIN.removeCallbacks(unduckRunnable);
        unduckRunnable =
                new Runnable() {
                    @Override
                    public void run() {
                        AmbientEngine current = runningEngine;
                        if (current != null) current.setToneDucked(false);
                    }
                };
        MAIN.postDelayed(unduckRunnable, durationMs + 120L);
    }

    // ---------- بثّ صوت الخلفية ----------

    /** يُعلم الخدمة بتغيّرات تركيز الصوت لتحديث حالتها وإشعارها. */
    public interface FocusCallback {
        /** أُوقف مؤقتاً لتركيز الصوت؛ resumable=سيستأنف عند عودته. */
        void onFocusPaused(boolean resumable);

        /** عاد التركيز واستؤنف/رُفع الخفض. */
        void onFocusRestored();
    }

    private static volatile AmbientEngine runningEngine;

    private final Context appContext;
    private final int sampleRate;
    private final SoundLogic.Mixer mixer;
    private final Object lock = new Object();
    private AudioTrack track;
    private Thread thread;
    private AudioFocusRequest focusRequest;
    private FocusCallback focusCallback;
    private volatile boolean alive;
    private volatile boolean pausedByService;
    private volatile boolean pausedByFocus;
    private volatile boolean focusHeld;
    private volatile boolean duckedByFocus;
    private volatile boolean duckedByTone;
    // حلقات محلية مفكوكة بترتيب mix.locals (المطفأة null)،
    // تُستبدل ذرّياً من خيط فكّ خلفي عند تغيّر القنوات المشغّلة.
    private volatile float[][] localLoops;
    private volatile String localLoopsSignature = "";
    // حلقات المدمجة المسموعة فقط (0.6.33): فكّ السبع عشرة
    // كلها عند بدء البث كان عشرات الميغابايت وتأخيراً؛ تُفكّ
    // المشغّلة في خيط خلفي وتُستبدل ذرّياً كالمحلية تماماً.
    private volatile float[][] builtInLoops;
    private volatile String builtInLoopsSignature = "";

    public AmbientEngine(Context context, SoundLogic.Mix mix) {
        this.appContext = context.getApplicationContext();
        this.sampleRate = nativeSampleRate();
        this.mixer = new SoundLogic.Mixer(sampleRate, System.nanoTime() ^ 0x5DEECE66DL, mix);
    }

    private static int nativeSampleRate() {
        try {
            int rate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC);
            if (rate >= 22050 && rate <= 48000) return rate;
        } catch (Exception ignored) {
        }
        return 44100;
    }

    public void setFocusCallback(FocusCallback callback) {
        focusCallback = callback;
    }

    public void updateMix(SoundLogic.Mix mix) {
        if (mix == null) return;
        mixer.setMix(mix);
        scheduleBuiltInDecode(mix);
        scheduleLocalDecode(mix);
    }

    /** توقيع القنوات المدمجة المسموعة ذات التسجيل الحقيقي. */
    private static String builtInSignature(SoundLogic.Mix mix) {
        StringBuilder sb = new StringBuilder();
        for (int id = 0; id < SoundLogic.SOUND_COUNT; id++) {
            if (SOUND_ASSETS[id] != null && mix.isAudible(id)) {
                sb.append(id).append(';');
            }
        }
        return sb.toString();
    }

    /**
     * فكّ حلقات المدمجة المسموعة فقط في خيط خلفي ثم تبديلها ذرّياً؛ حتى تصل، الأصلية تولّد إجرائياً
     * كما قبل والجديدة صامتة لحظياً، ثم تدخل كلها بتلاشي Mixer المعتاد.
     */
    private void scheduleBuiltInDecode(final SoundLogic.Mix mix) {
        final String signature = builtInSignature(mix);
        if (signature.equals(builtInLoopsSignature)) return;
        builtInLoopsSignature = signature;
        if (signature.isEmpty()) {
            builtInLoops = null;
            return;
        }
        final SoundLogic.Mix snapshot = mix.copy();
        Thread thread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                float[][] decoded = new float[SoundLogic.SOUND_COUNT][];
                                for (int id = 0; id < SoundLogic.SOUND_COUNT; id++) {
                                    if (SOUND_ASSETS[id] != null && snapshot.isAudible(id)) {
                                        decoded[id] =
                                                decodeAsset(
                                                        appContext, SOUND_ASSETS[id], sampleRate);
                                    }
                                }
                                if (signature.equals(builtInLoopsSignature)) {
                                    builtInLoops = decoded;
                                }
                            }
                        },
                        "mahami-builtin-decode");
        thread.setDaemon(true);
        thread.start();
    }

    /** توقيع القنوات المحلية المشغّلة ومواضعها في المزيج. */
    private static String localSignature(SoundLogic.Mix mix) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < mix.locals.size(); i++) {
            SoundLogic.LocalChannel local = mix.locals.get(i);
            if (local.enabled && local.level > 0) {
                sb.append(i).append('=').append(local.id).append(';');
            }
        }
        return sb.toString();
    }

    /**
     * فكّ حلقات المحلية المشغّلة في خيط خلفي (قد يستغرق ثوانٍ لملف طويل) ثم تبديلها ذرّياً؛ البثّ
     * لا يتوقف ولا ينتظر، والقناة الجديدة تدخل بتلاشي Mixer المعتاد عند وصولها.
     */
    private void scheduleLocalDecode(final SoundLogic.Mix mix) {
        final String signature = localSignature(mix);
        if (signature.equals(localLoopsSignature)) return;
        localLoopsSignature = signature;
        if (signature.isEmpty()) {
            localLoops = null;
            return;
        }
        final SoundLogic.Mix snapshot = mix.copy();
        Thread thread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                float[][] decoded = new float[snapshot.locals.size()][];
                                for (int i = 0; i < snapshot.locals.size(); i++) {
                                    SoundLogic.LocalChannel local = snapshot.locals.get(i);
                                    if (local.enabled && local.level > 0) {
                                        decoded[i] =
                                                decodeLocalPcm(
                                                        appContext,
                                                        local.id,
                                                        sampleRate,
                                                        SoundLogic.MAX_LOCAL_LOOP_SECONDS,
                                                        true);
                                    }
                                }
                                // لا نطغى على توقيع أحدث وصل أثناء الفكّ
                                if (signature.equals(localLoopsSignature)) {
                                    localLoops = decoded;
                                }
                            }
                        },
                        "mahami-local-decode");
        thread.setDaemon(true);
        thread.start();
    }

    public boolean isAlive() {
        return alive;
    }

    /** يطلب تركيز الصوت ويبدأ البث؛ false إن رُفض التركيز/المسار. */
    public synchronized boolean start() {
        if (alive) return true;
        // المصدر الموحّد: ما يُشغَّل هو المحفوظ المعروض دائماً
        updateMix(loadMix(appContext));
        if (!requestFocus()) return false;
        int rate = sampleRate;
        int minBuffer =
                AudioTrack.getMinBufferSize(
                        rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufferBytes = Math.max(minBuffer, CHUNK_FRAMES * 2 * 4);
        try {
            track =
                    new AudioTrack.Builder()
                            .setAudioAttributes(ambientAttributes())
                            .setAudioFormat(
                                    new AudioFormat.Builder()
                                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                            .setSampleRate(rate)
                                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                            .build())
                            .setBufferSizeInBytes(bufferBytes)
                            .setTransferMode(AudioTrack.MODE_STREAM)
                            .build();
        } catch (Exception e) {
            abandonFocus();
            track = null;
            return false;
        }
        if (track.getState() != AudioTrack.STATE_INITIALIZED) {
            releaseQuietly(track);
            track = null;
            abandonFocus();
            return false;
        }
        alive = true;
        pausedByService = false;
        pausedByFocus = false;
        duckedByFocus = false;
        duckedByTone = false;
        applyTargetGain();
        runningEngine = this;
        track.play();
        thread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                streamLoop();
                            }
                        },
                        "mahami-ambient");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    /** إيقاف نظيف: تلاشٍ فوري للمسار، إيقاظ الخيط، تحرير كل شيء. */
    public void stop() {
        Thread toJoin;
        AudioTrack toRelease;
        synchronized (this) {
            if (!alive && track == null) return;
            alive = false;
            toJoin = thread;
            thread = null;
            toRelease = track;
            track = null;
            if (runningEngine == this) runningEngine = null;
        }
        synchronized (lock) {
            lock.notifyAll();
        }
        abandonFocus();
        if (toRelease != null) {
            try {
                toRelease.pause();
            } catch (Exception ignored) {
            }
            try {
                toRelease.flush();
            } catch (Exception ignored) {
            }
        }
        if (toJoin != null && toJoin != Thread.currentThread()) {
            try {
                toJoin.join(700);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        releaseQuietly(toRelease);
    }

    /** إيقاف/استئناف من الخدمة (استراحة/سماعات/يدوي) بتلاشٍ ناعم. */
    public void setPausedByService(boolean paused) {
        pausedByService = paused;
        applyTargetGain();
        wakeStream();
    }

    /**
     * استئناف يدوي بعد أخذ تطبيق آخر التركيز: يعيد طلب التركيز. false إن رُفض (يبقى متوقفاً
     * مؤقتاً).
     */
    public boolean resumeManually() {
        // استئناف بعد مقاطعة/استراحة يقرأ المصدر الموحّد أيضاً،
        // فلا يعود مزيج قديم مختلف عما تعرضه الواجهة الآن.
        updateMix(loadMix(appContext));
        if (!focusHeld && !requestFocus()) return false;
        pausedByFocus = false;
        pausedByService = false;
        duckedByFocus = false;
        applyTargetGain();
        wakeStream();
        return true;
    }

    private void setToneDucked(boolean ducked) {
        duckedByTone = ducked;
        applyTargetGain();
    }

    private void applyTargetGain() {
        double target;
        if (pausedByService || pausedByFocus) {
            target = 0.0;
        } else if (duckedByFocus || duckedByTone) {
            target = 0.18;
        } else {
            target = 1.0;
        }
        mixer.setTargetOverall(target);
    }

    private void wakeStream() {
        synchronized (lock) {
            lock.notifyAll();
        }
    }

    private void streamLoop() {
        short[] chunk = new short[CHUNK_FRAMES];
        AudioTrack current = track;
        // حلقات التسجيلات الحقيقية للمسموعة فقط تُفكّ في خيط
        // خلفي (scheduleBuiltInDecode) وتُستبدل ذرّياً؛ ما لم
        // يصل أو فشل فكّه يبقى NaN: الأصلية تولّد كما قبل
        // وقنوات 0.6.33 تصمت وحدها بلا بديل مولّد.
        final int[] loopPos = new int[SoundLogic.SOUND_COUNT];
        final double[] external = new double[SoundLogic.SOUND_COUNT];
        final double[] externalLocal = new double[SoundLogic.MAX_LOCAL_SOUNDS];
        float[][] activeLoops = null;
        float[][] activeLocalLoops = null;
        final int[] localLoopPos = new int[SoundLogic.MAX_LOCAL_SOUNDS];
        while (alive) {
            if (mixer.isFadedOut()) {
                // تلاشى تماماً: أوقف المسار وانتظر بدل كتابة صمت
                // مستهلك للبطارية حتى الاستئناف/الإيقاف.
                try {
                    current.pause();
                } catch (Exception ignored) {
                }
                try {
                    current.flush();
                } catch (Exception ignored) {
                }
                synchronized (lock) {
                    while (alive && mixer.isFadedOut()) {
                        try {
                            lock.wait(1000);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                }
                if (!alive) break;
                try {
                    current.play();
                } catch (Exception ignored) {
                }
            }
            float[][] snapshot = localLoops;
            if (snapshot != activeLocalLoops) {
                activeLocalLoops = snapshot;
                for (int i = 0; i < localLoopPos.length; i++) {
                    localLoopPos[i] = 0;
                }
            }
            float[][] builtInSnapshot = builtInLoops;
            if (builtInSnapshot != activeLoops) {
                activeLoops = builtInSnapshot;
                for (int i = 0; i < loopPos.length; i++) {
                    loopPos[i] = 0;
                }
            }
            for (int i = 0; i < chunk.length; i++) {
                for (int id = 0; id < external.length; id++) {
                    float[] loop =
                            activeLoops != null && id < activeLoops.length ? activeLoops[id] : null;
                    if (loop == null || loop.length == 0) {
                        external[id] = Double.NaN;
                    } else {
                        external[id] = loop[loopPos[id]];
                        loopPos[id] = (loopPos[id] + 1) % loop.length;
                    }
                }
                for (int li = 0; li < externalLocal.length; li++) {
                    float[] loop =
                            activeLocalLoops != null && li < activeLocalLoops.length
                                    ? activeLocalLoops[li]
                                    : null;
                    if (loop == null || loop.length == 0) {
                        externalLocal[li] = Double.NaN;
                    } else {
                        externalLocal[li] = loop[localLoopPos[li]];
                        localLoopPos[li] = (localLoopPos[li] + 1) % loop.length;
                    }
                }
                chunk[i] = (short) Math.round(mixer.nextSample(external, externalLocal) * 32767.0);
            }
            int written = current.write(chunk, 0, chunk.length);
            if (written < 0) {
                if (!alive) break;
                // خطأ مسار عابر/جهاز تغيّر: مهلة قصيرة ثم متابعة،
                // والإيقاف من الخدمة يبقى متاحاً دائماً.
                try {
                    Thread.sleep(120);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    // ---------- AudioFocus ----------

    private static AudioAttributes ambientAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
    }

    private final AudioManager.OnAudioFocusChangeListener focusListener =
            new AudioManager.OnAudioFocusChangeListener() {
                @Override
                public void onAudioFocusChange(int focusChange) {
                    boolean wasPlaying = alive && !pausedByService && !pausedByFocus;
                    int action = SoundLogic.focusAction(focusChange, wasPlaying);
                    switch (action) {
                        case SoundLogic.FOCUS_ACTION_PAUSE_RESUMABLE:
                            pausedByFocus = true;
                            applyTargetGain();
                            notifyFocusPaused(true);
                            break;
                        case SoundLogic.FOCUS_ACTION_PAUSE_MANUAL:
                            pausedByFocus = true;
                            focusHeld = false;
                            applyTargetGain();
                            abandonFocus();
                            notifyFocusPaused(false);
                            break;
                        case SoundLogic.FOCUS_ACTION_DUCK:
                            duckedByFocus = true;
                            applyTargetGain();
                            break;
                        case SoundLogic.FOCUS_ACTION_RESTORE:
                            boolean wasPausedByFocus = pausedByFocus;
                            pausedByFocus = false;
                            duckedByFocus = false;
                            applyTargetGain();
                            wakeStream();
                            if (wasPausedByFocus) notifyFocusRestored();
                            break;
                        default:
                            break;
                    }
                }
            };

    private void notifyFocusPaused(boolean resumable) {
        FocusCallback callback = focusCallback;
        if (callback != null) callback.onFocusPaused(resumable);
    }

    private void notifyFocusRestored() {
        FocusCallback callback = focusCallback;
        if (callback != null) callback.onFocusRestored();
    }

    private boolean requestFocus() {
        AudioManager am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        if (focusRequest == null) {
            focusRequest =
                    new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(ambientAttributes())
                            .setAcceptsDelayedFocusGain(false)
                            .setWillPauseWhenDucked(false)
                            .setOnAudioFocusChangeListener(focusListener, MAIN)
                            .build();
        }
        int result = am.requestAudioFocus(focusRequest);
        focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return focusHeld;
    }

    private void abandonFocus() {
        if (focusRequest == null) return;
        AudioManager am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                am.abandonAudioFocusRequest(focusRequest);
            } catch (Exception ignored) {
            }
        }
        focusHeld = false;
    }
}
