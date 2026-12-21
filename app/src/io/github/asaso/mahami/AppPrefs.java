package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** إعدادات التطبيق المحلية: المظهر وحالة ربط المزامنة. */
public final class AppPrefs {
    private static final String NAME = "mahami_prefs";

    private AppPrefs() {}

    public static SharedPreferences get(Context context) {
        return context.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    /** الوضع الليلي هو الافتراضي. */
    public static boolean isDark(Context context) {
        return get(context).getBoolean("dark_mode", true);
    }

    public static void setDark(Context context, boolean dark) {
        get(context).edit().putBoolean("dark_mode", dark).apply();
    }

    public static String syncUri(Context context) {
        return get(context).getString("sync_uri", null);
    }

    public static void setSyncUri(Context context, String uri) {
        get(context).edit().putString("sync_uri", uri).apply();
    }

    public static void clearSync(Context context) {
        // فك الربط يمسح حالة الربط فقط؛ يبقى سجل المزامنة التشخيصي
        // وإعداد النسخ التلقائي وخيار الكتابة القسرية (مستقلة عن الربط).
        get(context)
                .edit()
                .remove("sync_uri")
                .remove("last_sync_at")
                .remove("sync_last_upload_at")
                .remove("sync_last_download_at")
                .remove("sync_last_attempt_at")
                .putInt("sync_pending_count", 0)
                .putBoolean("sync_pending", false)
                .putInt("sync_consecutive_failures", 0)
                .putInt("sync_last_error_kind", SyncLogic.ERROR_NONE)
                .putLong("sync_last_error_at", 0)
                .putString("last_sync_error", "")
                .putBoolean("sync_failure_notified", false)
                .putString("last_sync_status", "غير مربوط")
                // 6.2: هوية الملف القديم لا تصف ملفاً جديداً؛ تُمسح مع الربط
                .remove("sync_identity_open")
                .remove("sync_identity_total")
                .remove("sync_identity_fingerprint")
                .remove("sync_identity_exported_at")
                .remove("sync_read_open")
                .remove("sync_read_total")
                .remove("sync_read_fingerprint")
                .remove("sync_read_exported_at")
                .remove("sync_read_at")
                .remove("sync_assistant_ping_at")
                .remove("sync_divergence_fingerprint")
                // 6.3: تشخيص قراءة المحادثة يخص الملف القديم؛ الإلغاءات
                // المحلية تبقى (تخص رسائل المستخدم لا رابط الملف)
                .remove("sync_chat_read_at")
                .remove("sync_chat_read_count")
                .remove("sync_chat_last_assistant_at")
                .remove("sync_chat_read_exported_at")
                .remove("sync_chat_max_exported_at")
                .remove("sync_chat_read_stale")
                .apply();
    }

    public static long lastSyncAt(Context context) {
        return get(context).getLong("last_sync_at", 0);
    }

    public static String lastSyncStatus(Context context) {
        return get(context).getString("last_sync_status", "");
    }

    /**
     * توافق قديم: آخر مزامنة ناجحة/حالة/خطأ. عدّاد المعلقات (5.0) لا يُصفَّر هنا — SyncManager يخصم
     * ما رُفع فعلاً فقط حتى لا تضيع تغييرات حدثت أثناء المزامنة؛ وعلم sync_pending يعكس العدّاد.
     */
    public static void setSyncResult(Context context, boolean success, String status) {
        SharedPreferences prefs = get(context);
        SharedPreferences.Editor e = prefs.edit().putString("last_sync_status", status);
        if (success) {
            e.putLong("last_sync_at", System.currentTimeMillis());
            e.putBoolean("sync_pending", prefs.getInt("sync_pending_count", 0) > 0);
            e.putString("last_sync_error", "");
        } else {
            e.putString("last_sync_error", status);
        }
        e.apply();
    }

    // ---------- المساعد الذكي ----------

    public static String aiProvider(Context context) {
        return get(context).getString("ai_provider", AiLogic.PROVIDER_GEMINI);
    }

    public static void setAiProvider(Context context, String provider) {
        get(context).edit().putString("ai_provider", provider).apply();
    }

    /**
     * ترحيل 4.2 لمرة واحدة بعلم محفوظ: نموذج محفوظ يساوي بالضبط الافتراضي القديم (gpt-5-mini /
     * gemini-2.5-flash / muse-spark-1.3) يُبدَّل بالافتراضي الحالي، والمخصص لا يُمسّ. بعد الترحيل
     * يستطيع المستخدم اختيار أي نموذج يدوياً بحرية.
     */
    public static void migrateLegacyAiModels(Context context) {
        SharedPreferences prefs = get(context);
        if (prefs.getBoolean("ai_models_migrated_v42", false)) return;
        SharedPreferences.Editor editor = prefs.edit();
        for (String provider :
                new String[] {
                    AiLogic.PROVIDER_META, AiLogic.PROVIDER_GEMINI, AiLogic.PROVIDER_OPENAI
                }) {
            String saved = prefs.getString("ai_model_" + provider, null);
            if (saved != null && saved.trim().equals(AiLogic.legacyDefaultModel(provider))) {
                editor.putString("ai_model_" + provider, AiLogic.defaultModel(provider));
            }
        }
        editor.putBoolean("ai_models_migrated_v42", true).apply();
    }

    public static String aiModel(Context context, String provider) {
        migrateLegacyAiModels(context);
        String model = get(context).getString("ai_model_" + provider, null);
        return model == null || model.trim().isEmpty()
                ? AiLogic.defaultModel(provider)
                : model.trim();
    }

    public static void setAiModel(Context context, String provider, String model) {
        get(context)
                .edit()
                .putString("ai_model_" + provider, model == null ? "" : model.trim())
                .apply();
    }

    /** إرفاق مهام المستخدم كسياق لطلبات الذكاء (واضح وقابل للإيقاف). */
    public static boolean aiAttachTasks(Context context) {
        return get(context).getBoolean("ai_attach_tasks", true);
    }

    public static void setAiAttachTasks(Context context, boolean attach) {
        get(context).edit().putBoolean("ai_attach_tasks", attach).apply();
    }

    // ---------- بومودورو والتركيز ----------

    public static PomodoroLogic.Settings pomodoroSettings(Context context) {
        SharedPreferences p = get(context);
        PomodoroLogic.Settings s = new PomodoroLogic.Settings();
        s.workMinutes = p.getInt("pomo_work", 25);
        s.shortBreakMinutes = p.getInt("pomo_short", 5);
        s.longBreakMinutes = p.getInt("pomo_long", 15);
        s.roundsBeforeLong = p.getInt("pomo_rounds", 4);
        s.autoStartBreak = p.getBoolean("pomo_auto_break", true);
        s.autoStartWork = p.getBoolean("pomo_auto_work", false);
        return s.sanitized();
    }

    /**
     * حفظ إعدادات بومودورو؛ يعيد false ويرفض التغيير أثناء قفل التعديل الصارم (6.13-beta) إلا إن
     * كانت القيم نفسها.
     */
    public static boolean setPomodoroSettings(Context context, PomodoroLogic.Settings s) {
        PomodoroLogic.Settings clean = s.sanitized();
        PomodoroLogic.Settings current = pomodoroSettings(context);
        if (clean.workMinutes == current.workMinutes
                && clean.shortBreakMinutes == current.shortBreakMinutes
                && clean.longBreakMinutes == current.longBreakMinutes
                && clean.roundsBeforeLong == current.roundsBeforeLong
                && clean.autoStartBreak == current.autoStartBreak
                && clean.autoStartWork == current.autoStartWork) {
            return true;
        }
        if (FocusStore.editLocked(context)) return false;
        get(context)
                .edit()
                .putInt("pomo_work", clean.workMinutes)
                .putInt("pomo_short", clean.shortBreakMinutes)
                .putInt("pomo_long", clean.longBreakMinutes)
                .putInt("pomo_rounds", clean.roundsBeforeLong)
                .putBoolean("pomo_auto_break", clean.autoStartBreak)
                .putBoolean("pomo_auto_work", clean.autoStartWork)
                .apply();
        return true;
    }

    public static boolean focusSound(Context context) {
        return get(context).getBoolean("focus_sound", true);
    }

    public static void setFocusSound(Context context, boolean on) {
        get(context).edit().putBoolean("focus_sound", on).apply();
    }

    public static boolean focusVibrate(Context context) {
        return get(context).getBoolean("focus_vibrate", true);
    }

    public static void setFocusVibrate(Context context, boolean on) {
        get(context).edit().putBoolean("focus_vibrate", on).apply();
    }

    /**
     * الوضع الصارم: لا إيقاف مؤقت ولا إنهاء مبكر أثناء مرحلة العمل، ولا تعديل للحظر/المؤقّت/مدد
     * المراحل (قفل التعديل 6.13-beta — FocusStore.editLocked).
     */
    public static boolean strictMode(Context context) {
        return get(context).getBoolean("focus_strict", false);
    }

    /**
     * إطفاء الصارم أثناء مرحلة عمل صارمة جارية مرفوض (يعيد false) وإلا صار إطفاؤه نفسه تجاوزاً
     * للقفل؛ التفعيل مسموح دائماً ويقفل فوراً إن كانت مرحلة عمل بدأت.
     */
    public static boolean setStrictMode(Context context, boolean on) {
        if (!on && FocusStore.editLocked(context)) return false;
        SharedPreferences.Editor editor = get(context).edit().putBoolean("focus_strict", on);
        // «قفل على مهامي» مستوى داخل الصارم: إطفاء الصارم
        // (المسموح خارج مرحلة مقفلة) يطفئ القفل معه فلا يبقى
        // مفتاح كامن يفاجئ المستخدم عند إعادة تفعيل الصارم.
        if (!on) editor.putBoolean("focus_lock_on_app", false);
        editor.apply();
        return true;
    }

    /**
     * «قفل على مهامي»: مستوى داخل الوضع الصارم مستقل عن حظر التطبيقات المختارة (يعمل ولو الحظر
     * متوقف/بلا تطبيقات). أثناء مرحلة عمل صارمة مقفلة يُثبَّت التطبيق على الشاشة ويعيد المستخدم
     * إليه فوراً إن فتح غيره (LockOnAppLogic).
     */
    public static boolean lockOnApp(Context context) {
        return get(context).getBoolean("focus_lock_on_app", false);
    }

    /**
     * تفعيل القفل يفعّل الصارم معه ذرّياً (هو داخله)، ويسمح به أثناء مرحلة عمل بدأت بعد تأكيد
     * الواجهة لأنه تشديد لا تخفيف. إطفاؤه أثناء قفل فعّال مرفوض (يعيد false) وإلا صار إطفاؤه نفسه
     * تجاوزاً؛ ولا يدخل النسخ الاحتياطي أصلاً (قائمة سماح BackupManager لا تشمله ولا الصارم).
     */
    public static boolean setLockOnApp(Context context, boolean on) {
        if (!on && lockOnApp(context) && FocusStore.lockOnAppActive(context)) {
            return false;
        }
        SharedPreferences.Editor editor = get(context).edit().putBoolean("focus_lock_on_app", on);
        if (on) editor.putBoolean("focus_strict", true);
        editor.apply();
        return true;
    }

    /**
     * هل بدأنا تثبيت الشاشة (startLockTask) لقفل جارٍ؟ يصمد أمام إعادة تشغيل العملية حتى يُفك عند
     * انتهاء الوقت.
     */
    public static boolean lockPinStarted(Context context) {
        return get(context).getBoolean("focus_lock_pin_started", false);
    }

    public static void setLockPinStarted(Context context, boolean started) {
        get(context).edit().putBoolean("focus_lock_pin_started", started).apply();
    }

    public static boolean dndDuringFocus(Context context) {
        return get(context).getBoolean("focus_dnd", false);
    }

    public static boolean setDndDuringFocus(Context context, boolean on) {
        if (on != dndDuringFocus(context) && FocusStore.editLocked(context)) return false;
        get(context).edit().putBoolean("focus_dnd", on).apply();
        return true;
    }

    public static int dailyGoalMinutes(Context context) {
        return Math.max(5, Math.min(1440, get(context).getInt("daily_goal", 120)));
    }

    public static void setDailyGoalMinutes(Context context, int minutes) {
        get(context).edit().putInt("daily_goal", Math.max(5, Math.min(1440, minutes))).apply();
    }

    // ---------- حظر التطبيقات ----------

    /** الحظر أثناء مراحل التركيز الجارية (مفعّل افتراضياً إن اختيرت تطبيقات). */
    public static boolean blockEnabled(Context context) {
        return get(context).getBoolean("block_enabled", true);
    }

    public static boolean setBlockEnabled(Context context, boolean on) {
        if (on != blockEnabled(context) && FocusStore.editLocked(context)) return false;
        get(context).edit().putBoolean("block_enabled", on).apply();
        return true;
    }

    public static Set<String> blockedPackages(Context context) {
        Set<String> set = get(context).getStringSet("blocked_packages", null);
        return set == null ? new HashSet<String>() : new HashSet<>(set);
    }

    public static boolean setBlockedPackages(Context context, Set<String> packages) {
        Set<String> clean = packages == null ? new HashSet<String>() : new HashSet<>(packages);
        if (!clean.equals(blockedPackages(context)) && FocusStore.editLocked(context)) return false;
        get(context).edit().putStringSet("blocked_packages", clean).apply();
        return true;
    }

    // ---------- 4.0: لغة/فرز/إعداد/قفل/مزامنة ----------

    /**
     * وضع لغة الواجهة المحفوظ: "system" (حسب لغة الهاتف، وهو الافتراضي عند أول تشغيل قبل أي اختيار)
     * أو رمز لغة صريح ar/en/fr/es/tr/ur أو وضع لغة مضافة custom:rtl:id اختاره المستخدم يدوياً فيبقى
     * محفوظاً ولا يُفرض عليه تغيير. إعداد قائم من إصدار سابق يُحترم كما هو.
     */
    public static String languageMode(Context context) {
        String raw = get(context).getString("language", null);
        if (raw == null || I18n.isSystemMode(raw)) return I18n.SYSTEM;
        if (LanguagePackLogic.isCustomMode(raw)) {
            // لغة مضافة: تُحمَّل حزمتها المحلية وتُسجَّل، وإن
            // حُذفت أو تلفت رجوع آمن للعربية لا شاشة مكسورة.
            return CustomLanguageStore.ensureLoadedForMode(context, raw.trim()) ? raw.trim() : "ar";
        }
        return I18n.normalizeLanguage(raw);
    }

    /**
     * لغة الواجهة الفعلية: في الوضع التلقائي تُقرأ لغة نظام الهاتف (موارد النظام لا Locale
     * الافتراضي الذي يبدّله التطبيق) وتُحلّ لمدعومة أو العربية، وفي اليدوي تُعاد المحفوظة.
     */
    public static String language(Context context) {
        String mode = languageMode(context);
        if (!I18n.SYSTEM.equals(mode)) return mode;
        try {
            android.content.res.Configuration sys =
                    android.content.res.Resources.getSystem().getConfiguration();
            java.util.Locale locale =
                    sys.getLocales().isEmpty()
                            ? java.util.Locale.getDefault()
                            : sys.getLocales().get(0);
            return I18n.resolveSystemLanguage(locale == null ? null : locale.toLanguageTag());
        } catch (RuntimeException e) {
            return "ar";
        }
    }

    /**
     * حفظ وضع اللغة المختار (system/رمز من الست/custom:rtl:id) حفظاً متزامناً commit() لا apply()
     * (0.6.24): اختيار اللغة قرار صريح نادر، فيجب أن يصمد على القرص ولو أُغلق التطبيق أو قُتلت
     * عمليته فور الاختيار قبل كتابة apply() المؤجلة. يعيد نجاح الكتابة على القرص؛ القيمة في الذاكرة
     * محدثة في الحالين فالتطبيق الفوري لا يتوقف على القرص.
     */
    public static boolean setLanguage(Context context, String lang) {
        String value = LanguageRefreshLogic.savedValueForChoice(lang);
        return get(context).edit().putString("language", value).commit();
    }

    /** توافق قديم: true للإنجليزية فقط، لا لأي لغة غير عربية. */
    public static boolean isEnglish(Context context) {
        return "en".equals(language(context));
    }

    public static int sortMode(Context context) {
        return get(context).getInt("sort_mode", TaskDb.SORT_SMART);
    }

    public static void setSortMode(Context context, int mode) {
        get(context).edit().putInt("sort_mode", mode).apply();
    }

    public static boolean haptics(Context context) {
        return get(context).getBoolean("haptics", true);
    }

    public static void setHaptics(Context context, boolean on) {
        get(context).edit().putBoolean("haptics", on).apply();
    }

    public static boolean onboardingDone(Context context) {
        return get(context).getBoolean("onboarding_done_v4", false);
    }

    public static void setOnboardingDone(Context context, boolean done) {
        get(context).edit().putBoolean("onboarding_done_v4", done).apply();
    }

    public static boolean syncPending(Context context) {
        return get(context).getBoolean("sync_pending", false);
    }

    public static void setSyncPending(Context context, boolean pending) {
        get(context).edit().putBoolean("sync_pending", pending).apply();
    }

    public static String lastSyncError(Context context) {
        return get(context).getString("last_sync_error", "");
    }

    // ---------- 5.0: حالة مزامنة تفصيلية وسجل ونسخ تلقائي ----------
    // كل المفاتيح القديمة أعلاه محفوظة كما هي؛ هذه إضافات فقط.
    // لا مفاتيح API ولا PIN هنا ولا في السجل (أحداث تقنية منقّاة).

    /** آخر كتابة ناجحة في ملف المزامنة تم التحقق منها بقراءة راجعة. */
    public static long syncLastUploadAt(Context context) {
        return get(context).getLong("sync_last_upload_at", 0);
    }

    /** آخر قراءة ناجحة لملف المزامنة ودمجها. */
    public static long syncLastDownloadAt(Context context) {
        return get(context).getLong("sync_last_download_at", 0);
    }

    public static long syncLastAttemptAt(Context context) {
        return get(context).getLong("sync_last_attempt_at", 0);
    }

    public static void setSyncLastAttemptAt(Context context, long at) {
        get(context).edit().putLong("sync_last_attempt_at", at).apply();
    }

    /** عدد تقريبي للتغييرات المحلية منذ آخر رفع ناجح متحقق منه. */
    public static int syncPendingCount(Context context) {
        return Math.max(0, get(context).getInt("sync_pending_count", 0));
    }

    /** زيادة العدّاد ذرّياً (قراءة-تعديل-كتابة تحت قفل واحد). */
    public static int incrementSyncPending(Context context) {
        synchronized (AppPrefs.class) {
            int next = SyncLogic.pendingAfterChange(syncPendingCount(context));
            get(context)
                    .edit()
                    .putInt("sync_pending_count", next)
                    .putBoolean("sync_pending", next > 0)
                    .commit();
            return next;
        }
    }

    /** خصم ما رُفع فعلاً؛ تغييرات أثناء المزامنة تبقى معلقة. */
    public static int settleSyncPending(Context context, int pendingAtStart) {
        synchronized (AppPrefs.class) {
            int next = SyncLogic.pendingAfterUpload(pendingAtStart, syncPendingCount(context));
            get(context)
                    .edit()
                    .putInt("sync_pending_count", next)
                    .putBoolean("sync_pending", next > 0)
                    .commit();
            return next;
        }
    }

    public static int syncConsecutiveFailures(Context context) {
        return Math.max(0, get(context).getInt("sync_consecutive_failures", 0));
    }

    public static int syncLastErrorKind(Context context) {
        return get(context).getInt("sync_last_error_kind", SyncLogic.ERROR_NONE);
    }

    public static long syncLastErrorAt(Context context) {
        return get(context).getLong("sync_last_error_at", 0);
    }

    public static boolean syncFailureNotified(Context context) {
        return get(context).getBoolean("sync_failure_notified", false);
    }

    /** تسجيل نجاح: رفع و/أو تنزيل منفصلان + تصفير الفشل المتتالي. */
    public static void recordSyncSuccess(
            Context context, boolean uploaded, boolean downloaded, String status) {
        long now = System.currentTimeMillis();
        SharedPreferences.Editor e =
                get(context)
                        .edit()
                        .putLong("last_sync_at", now)
                        .putLong("sync_last_attempt_at", now)
                        .putString("last_sync_status", status)
                        .putString("last_sync_error", "")
                        .putInt("sync_consecutive_failures", 0)
                        .putInt("sync_last_error_kind", SyncLogic.ERROR_NONE)
                        .putBoolean("sync_failure_notified", false)
                        .putBoolean("sync_pending", syncPendingCount(context) > 0);
        if (uploaded) e.putLong("sync_last_upload_at", now);
        if (downloaded) e.putLong("sync_last_download_at", now);
        e.apply();
    }

    /** تسجيل فشل مصنّف؛ يعيد عدد الفشل المتتالي الجديد. */
    public static int recordSyncFailure(Context context, int errorKind, String message) {
        synchronized (AppPrefs.class) {
            long now = System.currentTimeMillis();
            int failures = syncConsecutiveFailures(context) + 1;
            get(context)
                    .edit()
                    .putLong("sync_last_attempt_at", now)
                    .putString("last_sync_status", message)
                    .putString("last_sync_error", message)
                    .putInt("sync_consecutive_failures", failures)
                    .putInt("sync_last_error_kind", errorKind)
                    .putLong("sync_last_error_at", now)
                    .commit();
            return failures;
        }
    }

    public static void setSyncFailureNotified(Context context, boolean notified) {
        get(context).edit().putBoolean("sync_failure_notified", notified).apply();
    }

    // ---------- 6.2: هوية ملف المزامنة واختبار وصول المساعد ----------
    // أعداد وبصمة قصيرة وطوابع فقط — لا URI إضافي ولا محتوى مهام ولا أسرار.

    /** تسجيل هوية آخر كتابة ناجحة متحقق منها (أعداد ظاهرة + بصمة قصيرة). */
    public static void recordSyncWriteIdentity(
            Context context,
            int openCount,
            int totalCount,
            String shortFingerprint,
            long exportedAt) {
        get(context)
                .edit()
                .putInt("sync_identity_open", Math.max(0, openCount))
                .putInt("sync_identity_total", Math.max(0, totalCount))
                .putString(
                        "sync_identity_fingerprint",
                        shortFingerprint == null ? "" : shortFingerprint)
                .putLong("sync_identity_exported_at", Math.max(0L, exportedAt))
                .apply();
    }

    /** مهام مفتوحة في آخر كتابة ناجحة؛ -1 إن لم تُسجَّل كتابة بعد. */
    public static int syncIdentityOpen(Context context) {
        return get(context).getInt("sync_identity_open", -1);
    }

    /** مهام كلية ظاهرة في آخر كتابة ناجحة؛ -1 إن لم تُسجَّل كتابة بعد. */
    public static int syncIdentityTotal(Context context) {
        return get(context).getInt("sync_identity_total", -1);
    }

    public static String syncIdentityFingerprint(Context context) {
        return get(context).getString("sync_identity_fingerprint", "");
    }

    /** exported_at لآخر كتابة ناجحة (مرجع كشف قِدَم الملف المقروء). */
    public static long syncIdentityExportedAt(Context context) {
        return get(context).getLong("sync_identity_exported_at", 0);
    }

    /** تسجيل هوية آخر ملف قُرئ فعلاً (حتى لو أُوقف دمجه لتباعد). */
    public static void recordSyncReadIdentity(
            Context context,
            int openCount,
            int totalCount,
            String shortFingerprint,
            long exportedAt) {
        get(context)
                .edit()
                .putInt("sync_read_open", Math.max(0, openCount))
                .putInt("sync_read_total", Math.max(0, totalCount))
                .putString(
                        "sync_read_fingerprint", shortFingerprint == null ? "" : shortFingerprint)
                .putLong("sync_read_exported_at", Math.max(0L, exportedAt))
                .putLong("sync_read_at", System.currentTimeMillis())
                .apply();
    }

    public static int syncReadOpen(Context context) {
        return get(context).getInt("sync_read_open", -1);
    }

    public static int syncReadTotal(Context context) {
        return get(context).getInt("sync_read_total", -1);
    }

    public static String syncReadFingerprint(Context context) {
        return get(context).getString("sync_read_fingerprint", "");
    }

    public static long syncReadAt(Context context) {
        return get(context).getLong("sync_read_at", 0);
    }

    /** آخر assistant_ping_at معروف (مكتوب منا أو مقروء أحدث)؛ 0 = لا اختبار. */
    public static long syncAssistantPingAt(Context context) {
        return get(context).getLong("sync_assistant_ping_at", 0);
    }

    public static void setSyncAssistantPingAt(Context context, long pingAt) {
        get(context).edit().putLong("sync_assistant_ping_at", Math.max(0L, pingAt)).apply();
    }

    /**
     * بصمة الملف المشتبه بتباعده آخر مرة: تمنع تكرار عدّ الفشل والإشعار عند كل استطلاع خلفي لنفس
     * الملف، وتبقى الحالة ظاهرة في الشاشة.
     */
    public static String syncDivergenceFingerprint(Context context) {
        return get(context).getString("sync_divergence_fingerprint", "");
    }

    public static void setSyncDivergenceFingerprint(Context context, String shortFingerprint) {
        get(context)
                .edit()
                .putString(
                        "sync_divergence_fingerprint",
                        shortFingerprint == null ? "" : shortFingerprint)
                .apply();
    }

    // ---------- 6.3: تشخيص قراءة المحادثة وإلغاءاتها ----------
    // أعداد وطوابع فقط — لا نصوص رسائل ولا أسرار.

    /**
     * تسجيل آخر قراءة ملف من زاوية المحادثة: وقت القراءة، عدد رسائل chat في الملف المقروء، وقت آخر
     * رسالة مساعد فيه، وexported_at المقروء. يُحدَّث في كل مسار قراءة (مزامنة/استطلاع/فحص تباعد/
     * تحديث محادثة) حتى يعرف المستخدم هل المشكلة تنزيل Drive أم عرض. يعيد true إن بدا الملف المقروء
     * قديماً (exported_at أقدم من أعلى طابع معروف أو من آخر كتابة ناجحة بأكثر من دقيقة).
     */
    public static boolean recordSyncChatRead(
            Context context, int chatCount, long lastAssistantAt, long readExportedAt) {
        long maxExported =
                Math.max(
                        get(context).getLong("sync_chat_max_exported_at", 0),
                        Math.max(readExportedAt, syncIdentityExportedAt(context)));
        boolean stale =
                SyncLogic.isStaleChatRead(
                        readExportedAt,
                        syncIdentityExportedAt(context),
                        get(context).getLong("sync_chat_max_exported_at", 0));
        get(context)
                .edit()
                .putLong("sync_chat_read_at", System.currentTimeMillis())
                .putInt("sync_chat_read_count", Math.max(0, chatCount))
                .putLong("sync_chat_last_assistant_at", Math.max(0L, lastAssistantAt))
                .putLong("sync_chat_read_exported_at", Math.max(0L, readExportedAt))
                .putLong("sync_chat_max_exported_at", maxExported)
                .putBoolean("sync_chat_read_stale", stale)
                .apply();
        return stale;
    }

    public static long syncChatReadAt(Context context) {
        return get(context).getLong("sync_chat_read_at", 0);
    }

    /** رسائل chat في آخر ملف قُرئ؛ -1 إن لم تُقرأ محادثة بعد. */
    public static int syncChatReadCount(Context context) {
        return get(context).getInt("sync_chat_read_count", -1);
    }

    public static long syncChatLastAssistantAt(Context context) {
        return get(context).getLong("sync_chat_last_assistant_at", 0);
    }

    public static long syncChatReadExportedAt(Context context) {
        return get(context).getLong("sync_chat_read_exported_at", 0);
    }

    /** هل بدا آخر ملف مقروء قديماً (لم ينزّل Drive النسخة الأحدث بعد)؟ */
    public static boolean syncChatReadStale(Context context) {
        return get(context).getBoolean("sync_chat_read_stale", false);
    }

    /** معرّفات رسائل مستخدم ملغاة الطلب، بترتيب الإلغاء وبسقف 100. */
    public static List<String> chatCancelledIds(Context context) {
        String raw = get(context).getString("chat_cancelled_ids", "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String id : raw.split("\n")) {
                if (!id.trim().isEmpty()) out.add(id.trim());
            }
        }
        return SyncJson.capChatCancelled(out);
    }

    public static java.util.Set<String> chatCancelledIdSet(Context context) {
        return new LinkedHashSet<>(chatCancelledIds(context));
    }

    /** حفظ قائمة الإلغاء كاملة (بعد دمجها)؛ تعيد القائمة المنقّاة. */
    public static List<String> setChatCancelledIds(Context context, List<String> ids) {
        List<String> clean = SyncJson.capChatCancelled(ids);
        StringBuilder sb = new StringBuilder();
        for (String id : clean) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(id);
        }
        get(context).edit().putString("chat_cancelled_ids", sb.toString()).commit();
        return clean;
    }

    /** إضافة إلغاء واحد محلياً فوراً (قبل أي مزامنة)؛ تعيد القائمة. */
    public static List<String> addChatCancelledId(Context context, String id) {
        List<String> ids = chatCancelledIds(context);
        if (id != null && !id.trim().isEmpty()) ids.add(id.trim());
        return setChatCancelledIds(context, ids);
    }

    /** سجل مزامنة قصير مشفّر نصياً (آخر ~30 حدثاً، بلا محتوى مهام). */
    public static String syncLog(Context context) {
        return get(context).getString("sync_log", "");
    }

    public static void appendSyncLog(Context context, String type, boolean success, String detail) {
        synchronized (AppPrefs.class) {
            String next =
                    SyncLogic.appendLog(
                            syncLog(context),
                            new SyncLogic.LogEntry(
                                    System.currentTimeMillis(), type, success, detail));
            get(context).edit().putString("sync_log", next).commit();
        }
    }

    /**
     * تشخيص آخر دمج مزامنة (محلي فقط، أعداد وطابع — لا يدخل ملف المزامنة ولا يضخّمه): تعارضات
     * حُسمت، تعادل updated_at، حقول فارغة أُكملت، صفوف مكررة المعرّف انهارت، وصفوف أُصلحت هويتها.
     */
    public static void recordSyncMergeDiagnostic(
            Context context,
            int conflicts,
            int tieConflicts,
            int filledFields,
            int duplicateRows,
            int repairedRows) {
        get(context)
                .edit()
                .putLong("sync_merge_diag_at", System.currentTimeMillis())
                .putInt("sync_merge_conflicts", Math.max(0, conflicts))
                .putInt("sync_merge_ties", Math.max(0, tieConflicts))
                .putInt("sync_merge_filled", Math.max(0, filledFields))
                .putInt("sync_merge_dup_rows", Math.max(0, duplicateRows))
                .putInt("sync_merge_repaired", Math.max(0, repairedRows))
                .apply();
    }

    /** سطر تشخيص آخر دمج للعرض، أو فارغ إن لم يحدث دمج مسجل بعد. */
    public static String syncMergeDiagnosticText(Context context) {
        long at = get(context).getLong("sync_merge_diag_at", 0);
        if (at <= 0) return "";
        return I18n.tf(
                context,
                "آخر دمج: تعارضات %s (تعادل طابع %s)، حقول أُكملت %s، صفوف مكررة المعرّف %s، هويات"
                    + " أُصلحت %s",
                get(context).getInt("sync_merge_conflicts", 0),
                get(context).getInt("sync_merge_ties", 0),
                get(context).getInt("sync_merge_filled", 0),
                get(context).getInt("sync_merge_dup_rows", 0),
                get(context).getInt("sync_merge_repaired", 0));
    }

    // ---------- نبض خدمة إمكانية الوصول (حظر التطبيقات) ----------
    // طابع ووقت فقط: يكشف توقف الخدمة بعد قتل النظام/توفير الطاقة
    // بمقارنته بقائمة الخدمات العاملة فعلياً في شاشة الحظر/التركيز.

    public static void recordBlockServiceSeen(Context context) {
        get(context)
                .edit()
                .putLong("block_service_last_seen_at", System.currentTimeMillis())
                .apply();
    }

    public static long blockServiceLastSeenAt(Context context) {
        return get(context).getLong("block_service_last_seen_at", 0);
    }

    /** كتابة قسرية عند «مزامنة الآن» اليدوية (مفعّلة افتراضياً). */
    public static boolean syncForceWriteManual(Context context) {
        return get(context).getBoolean("sync_force_write_manual", true);
    }

    public static void setSyncForceWriteManual(Context context, boolean force) {
        get(context).edit().putBoolean("sync_force_write_manual", force).apply();
    }

    // نسخ احتياطي تلقائي: وجهة SAF واحدة يُكتب فوقها + فاصل.
    public static String autoBackupUri(Context context) {
        return get(context).getString("auto_backup_uri", null);
    }

    public static String autoBackupName(Context context) {
        return get(context).getString("auto_backup_name", "");
    }

    public static int autoBackupIntervalDays(Context context) {
        return SyncLogic.sanitizeBackupIntervalDays(
                get(context).getInt("auto_backup_interval_days", SyncLogic.AUTO_BACKUP_OFF));
    }

    public static void setAutoBackup(Context context, String uri, String name, int intervalDays) {
        SharedPreferences.Editor e =
                get(context)
                        .edit()
                        .putInt(
                                "auto_backup_interval_days",
                                SyncLogic.sanitizeBackupIntervalDays(intervalDays));
        if (uri != null) e.putString("auto_backup_uri", uri);
        if (name != null) e.putString("auto_backup_name", name);
        e.apply();
    }

    public static void clearAutoBackupDestination(Context context) {
        get(context)
                .edit()
                .remove("auto_backup_uri")
                .putString("auto_backup_name", "")
                .putInt("auto_backup_interval_days", SyncLogic.AUTO_BACKUP_OFF)
                .apply();
    }

    public static long autoBackupLastAt(Context context) {
        return get(context).getLong("auto_backup_last_at", 0);
    }

    public static String autoBackupLastStatus(Context context) {
        return get(context).getString("auto_backup_last_status", "");
    }

    public static void recordAutoBackupResult(Context context, boolean success, String status) {
        SharedPreferences.Editor e =
                get(context).edit().putString("auto_backup_last_status", status);
        if (success) e.putLong("auto_backup_last_at", System.currentTimeMillis());
        e.apply();
    }

    // قفل التطبيق: تُخزَّن تجزئة مملّحة فقط، أبداً الرقم نفسه.
    public static boolean lockEnabled(Context context) {
        return get(context).getBoolean("lock_enabled", false)
                && get(context).getString("lock_pin_hash", null) != null;
    }

    public static void setLock(Context context, String saltB64, String hashB64) {
        get(context)
                .edit()
                .putBoolean("lock_enabled", true)
                .putString("lock_pin_salt", saltB64)
                .putString("lock_pin_hash", hashB64)
                .apply();
    }

    public static void clearLock(Context context) {
        get(context)
                .edit()
                .putBoolean("lock_enabled", false)
                .remove("lock_pin_salt")
                .remove("lock_pin_hash")
                .apply();
    }

    public static String lockSalt(Context context) {
        return get(context).getString("lock_pin_salt", null);
    }

    public static String lockHash(Context context) {
        return get(context).getString("lock_pin_hash", null);
    }

    public static boolean lockBiometric(Context context) {
        return get(context).getBoolean("lock_biometric", true);
    }

    public static void setLockBiometric(Context context, boolean on) {
        get(context).edit().putBoolean("lock_biometric", on).apply();
    }

    /** مهلة القفل بالثواني: 0 فوراً. */
    public static int lockTimeoutSeconds(Context context) {
        return get(context).getInt("lock_timeout_sec", 60);
    }

    public static void setLockTimeoutSeconds(Context context, int seconds) {
        get(context).edit().putInt("lock_timeout_sec", Math.max(0, seconds)).apply();
    }

    public static boolean hideTitlesWhenLocked(Context context) {
        return get(context).getBoolean("lock_hide_titles", true);
    }

    public static void setHideTitlesWhenLocked(Context context, boolean hide) {
        get(context).edit().putBoolean("lock_hide_titles", hide).apply();
    }

    // ---------- 6.8-beta: خلفية التركيز وأقسامه (محلي فقط) ----------
    // نوع الخلفية والتعتيم الأساسي وإظهارها على الشاشات تبقى في
    // مواضعها الحالية في UiPrefs (إعدادات 6.7 لا تُفقد ولا تُنقل)؛
    // هذه الواجهة الموحّدة لشاشة التركيز تفوّض إليها، بينما
    // التعتيم الناعم وحالة طيّ الأقسام مفاتيح جديدة هنا.

    public static int focusBackgroundKind(Context context) {
        return UiPrefs.backgroundKind(context);
    }

    public static void setFocusBackgroundKind(Context context, int kind) {
        UiPrefs.setBackgroundKind(context, kind);
    }

    public static int focusScrimPct(Context context) {
        return UiPrefs.scrimPct(context);
    }

    public static void setFocusScrimPct(Context context, int pct) {
        UiPrefs.setScrimPct(context, pct);
    }

    public static boolean focusBackgroundOnScreen(Context context, int screen) {
        return UiPrefs.backgroundOnScreen(context, screen);
    }

    public static void setFocusBackgroundOnScreen(Context context, int screen, boolean on) {
        UiPrefs.setBackgroundOnScreen(context, screen, on);
    }

    public static boolean hasFocusCustomBackground(Context context) {
        return UiPrefs.hasCustomBackground(context);
    }

    public static boolean deleteFocusCustomBackground(Context context) {
        return UiPrefs.deleteCustomBackground(context);
    }

    /** تعتيم ناعم إضافي فوق خلفية التركيز 0..60٪ (افتراضياً صفر). */
    public static int focusSoftDimPct(Context context) {
        return BackgroundLogic.clampSoftDimPct(
                get(context).getInt("focus_soft_dim_pct", BackgroundLogic.SOFT_DIM_DEFAULT_PCT));
    }

    public static void setFocusSoftDimPct(Context context, int pct) {
        get(context)
                .edit()
                .putInt("focus_soft_dim_pct", BackgroundLogic.clampSoftDimPct(pct))
                .apply();
    }

    /**
     * حالة طيّ أقسام شاشة التركيز القابلة للطي (خلفية/أصوات/ نغمات/ساعة): تبقى كما تركها المستخدم
     * بين الزيارات وإعادة بناء الشاشة، فلا يقفز التخطيط عند كل عودة.
     */
    public static boolean focusSectionExpanded(Context context, String key, boolean fallback) {
        if (key == null || key.isEmpty()) return fallback;
        return get(context).getBoolean("focus_section_" + key, fallback);
    }

    public static void setFocusSectionExpanded(Context context, String key, boolean expanded) {
        if (key == null || key.isEmpty()) return;
        get(context).edit().putBoolean("focus_section_" + key, expanded).apply();
    }
}
