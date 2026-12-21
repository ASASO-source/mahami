package io.github.asaso.mahami;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * منطق مزامنة خالص (5.0) — بلا أي اعتماد على أندرويد، قابل لاختبار JVM مباشرة
 * (tests/V5SyncTest.java). كل قرارات «هل نكتب؟ متى نعيد؟ ما نوع الخطأ؟ كيف نعرض الحالة والسجل؟»
 * هنا، وSyncManager ينفّذ فقط.
 *
 * <p>لا يحتوي هذا الملف أي محتوى مهام أو أسرار: السجل أحداث تقنية قصيرة (وقت/نوع/نتيجة) مع تنقية
 * تحجب الروابط والمفاتيح الشبيهة.
 */
public final class SyncLogic {

    private SyncLogic() {}

    // ---------- ثوابت الجدولة ----------

    /** تجميع التغييرات المتتالية قبل المزامنة التلقائية. */
    public static final long DEBOUNCE_MS = 3000L;

    /** أقل فاصل بين مزامنات «العودة للمقدمة» إن لم توجد تغييرات معلقة. */
    public static final long FOREGROUND_MIN_INTERVAL_MS = 2L * 60L * 1000L;

    /** دورية JobScheduler التقريبية (النظام قد يؤجلها مع توفير الطاقة). */
    public static final long PERIODIC_INTERVAL_MS = 6L * 60L * 60L * 1000L;

    public static final long PERIODIC_FLEX_MS = 60L * 60L * 1000L;

    // ---------- التراجع الأسي ----------

    public static final long BACKOFF_BASE_MS = 15L * 1000L;
    public static final long BACKOFF_CAP_MS = 15L * 60L * 1000L;

    /** حدّ إعادة المحاولة التلقائية المتتالية؛ بعدها تتولى المقدمة/الدوري/اليدوي. */
    public static final int MAX_AUTO_RETRIES = 6;

    /**
     * تأخير إعادة المحاولة بعد {@code consecutiveFailures} فشلاً متتالياً: 15ث، 30ث، دقيقة،
     * دقيقتان، 4د، 8د ثم سقف 15د. صفر أو أقل = بلا تأخير.
     */
    public static long backoffDelayMs(int consecutiveFailures) {
        if (consecutiveFailures <= 0) return 0L;
        long delay = BACKOFF_BASE_MS;
        for (int i = 1; i < consecutiveFailures && delay < BACKOFF_CAP_MS; i++) {
            delay = Math.min(BACKOFF_CAP_MS, delay * 2L);
        }
        return Math.min(BACKOFF_CAP_MS, delay);
    }

    /** هل ما تزال إعادة محاولة تلقائية مسموحة بعد هذا العدد من الفشل؟ */
    public static boolean shouldAutoRetry(int consecutiveFailures, int errorKind) {
        return consecutiveFailures >= 1
                && consecutiveFailures <= MAX_AUTO_RETRIES
                && isRetryable(errorKind);
    }

    // ---------- تصنيف الأخطاء ----------

    public static final int ERROR_NONE = 0;
    public static final int ERROR_PERMISSION = 1; // إذن SAF ملغى
    public static final int ERROR_FILE_MISSING = 2; // الملف محذوف/غير موجود
    public static final int ERROR_CORRUPT = 3; // محتوى JSON تالف
    public static final int ERROR_DRIVE = 4; // شبكة/Drive/تحقق لم يظهر
    public static final int ERROR_UNKNOWN = 5;

    /** 6.2: الملف المقروء يبدو ملفاً آخر/قديماً؛ أُوقف الدمج قبل أي كتابة. */
    public static final int ERROR_DIVERGENCE = 6;

    // إجراء الإصلاح المقترح في الواجهة
    public static final int ACTION_RETRY = 0;
    public static final int ACTION_REBIND = 1;
    public static final int ACTION_OPEN_DRIVE = 2;
    public static final int ACTION_NONE = 3;

    /** 6.2: مراجعة هوية الملف وتأكيد الدمج يدوياً من شاشة الربط. */
    public static final int ACTION_CONFIRM_MERGE = 4;

    /** وصف خطأ مصنّف: رسالة عربية + سبب محتمل + خطوة إصلاح + زر مقترح. */
    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String f(String lang, String template, Object... args) {
        return AgentActionFormat.f(lang, template, args);
    }

    public static final class ErrorInfo {
        public final int kind;
        public final String titleAr;
        public final String causeAr;
        public final String fixAr;
        public final int action;
        public final String lang;

        ErrorInfo(int kind, String titleAr, String causeAr, String fixAr, int action) {
            this(kind, titleAr, causeAr, fixAr, action, "ar");
        }

        ErrorInfo(int kind, String titleAr, String causeAr, String fixAr, int action, String lang) {
            this.kind = kind;
            this.titleAr = titleAr;
            this.causeAr = causeAr;
            this.fixAr = fixAr;
            this.action = action;
            this.lang = lang;
        }

        /** رسالة كاملة للمستخدم (مهامه المحلية سليمة دائماً). */
        public String messageAr() {
            return f(lang, "%s — %s %s مهامك المحلية سليمة ولم تُمسّ.", titleAr, causeAr, fixAr);
        }
    }

    public static ErrorInfo errorInfo(int kind) {
        return errorInfo(kind, "ar");
    }

    public static ErrorInfo errorInfo(int kind, String lang) {
        switch (kind) {
            case ERROR_PERMISSION:
                return new ErrorInfo(
                        kind,
                        tr(lang, "أُلغي إذن الوصول إلى ملف المزامنة"),
                        tr(lang, "ربما ألغى النظام أو Drive إذن الملف، أو تغيّر حساب Drive."),
                        tr(lang, "أعد ربط الملف نفسه من «اختيار ملف موجود» هنا."),
                        ACTION_REBIND,
                        lang);
            case ERROR_FILE_MISSING:
                return new ErrorInfo(
                        kind,
                        tr(lang, "لم أجد ملف المزامنة"),
                        tr(lang, "ربما حُذف الملف من Drive أو نُقل أو تغيّر اسمه/مكانه."),
                        tr(lang, "افتح Drive وتأكد من وجود الملف، أو أعد الربط بملف موجود."),
                        ACTION_REBIND,
                        lang);
            case ERROR_CORRUPT:
                return new ErrorInfo(
                        kind,
                        tr(lang, "محتوى ملف المزامنة غير سليم"),
                        tr(
                                lang,
                                "الملف ليس JSON مزامنة صالحاً (ربما عُدّل يدوياً أو تلف أثناء"
                                    + " الرفع). لم أكتب فوقه ولم أغيّر شيئاً."),
                        tr(
                                lang,
                                "افتح الملف في Drive للفحص، أو أعد الربط بملف سليم؛ لا تحذف مهامك"
                                    + " المحلية."),
                        ACTION_OPEN_DRIVE,
                        lang);
            case ERROR_DRIVE:
                return new ErrorInfo(
                        kind,
                        tr(lang, "تعذّر الوصول إلى Drive الآن"),
                        tr(
                                lang,
                                "ربما لا اتصال، أو تطبيق Drive لم يرفع/ينزّل الملف بعد، أو لم تظهر"
                                    + " الكتابة عند التحقق منها."),
                        tr(lang, "تحقق من الاتصال وافتح تطبيق Drive لينهي الرفع، ثم أعد المحاولة."),
                        ACTION_OPEN_DRIVE,
                        lang);
            case ERROR_DIVERGENCE:
                return new ErrorInfo(
                        kind,
                        tr(lang, "يبدو أن هذا ملف آخر/قديم — أوقفت الدمج"),
                        tr(
                                lang,
                                "الملف المقروء لا يشبه آخر ملف كتبه التطبيق (مهام أقل بكثير أو طابع"
                                    + " أقدم بكثير)، فقد يكون ملفاً ثانياً بنفس الاسم في Drive أو"
                                    + " نسخة قديمة. لم أدمج المهام ولم أكتب شيئاً، لكن رسائل"
                                    + " المحادثة تُدمج دائماً لأنها اتحاد آمن."),
                        tr(
                                lang,
                                "راجع «هوية ملف المزامنة» في شاشة الربط: اختر الملف الصحيح من"
                                    + " «اختيار ملف موجود»، أو أكّد الدمج يدوياً إن كنت متأكداً."),
                        ACTION_CONFIRM_MERGE,
                        lang);
            case ERROR_NONE:
                return new ErrorInfo(kind, tr(lang, "لا خطأ"), "", "", ACTION_NONE, lang);
            default:
                return new ErrorInfo(
                        ERROR_UNKNOWN,
                        tr(lang, "تعذّرت المزامنة لسبب غير معروف"),
                        tr(lang, "حدث خطأ غير متوقع أثناء قراءة الملف أو كتابته."),
                        tr(lang, "أعد المحاولة؛ وإن تكرر افتح Drive أو أعد الربط."),
                        ACTION_RETRY,
                        lang);
        }
    }

    /**
     * تصنيف من إشارات الاستثناء (SyncManager يمرّر الأنواع، فتبقى الدالة خالصة). الترتيب مقصود:
     * الإذن والمفقود والتالف قبل الشبكة/Drive.
     */
    public static ErrorInfo classifyError(
            boolean securityException,
            boolean fileNotFound,
            boolean corruptContent,
            String detail) {
        return classifyError(securityException, fileNotFound, corruptContent, detail, "ar");
    }

    public static ErrorInfo classifyError(
            boolean securityException,
            boolean fileNotFound,
            boolean corruptContent,
            String detail,
            String lang) {
        if (securityException) return errorInfo(ERROR_PERMISSION, lang);
        if (fileNotFound) return errorInfo(ERROR_FILE_MISSING, lang);
        if (corruptContent) return errorInfo(ERROR_CORRUPT, lang);
        String d = detail == null ? "" : detail.toLowerCase(Locale.US);
        if (containsAny(d, "ملف آخر", "تباعد", "divergence")) {
            return errorInfo(ERROR_DIVERGENCE, lang);
        }
        if (containsAny(
                d, "permission", "securityexception", "إذن", "الغاء الإذن", "أُلغي إذن", "grant")) {
            return errorInfo(ERROR_PERMISSION, lang);
        }
        if (containsAny(d, "not found", "no such", "لم أجد", "غير موجود", "filenotfound")) {
            return errorInfo(ERROR_FILE_MISSING, lang);
        }
        if (containsAny(d, "json", "غير سليمة", "تالف", "parse", "أكبر من الحد")) {
            return errorInfo(ERROR_CORRUPT, lang);
        }
        if (containsAny(
                d,
                "network",
                "timeout",
                "timed out",
                "connection",
                "unavailable",
                "drive",
                "اتصال",
                "شبكة",
                "لم تظهر الكتابة",
                "verify",
                "تحقق",
                "ioexception",
                "i/o",
                "failed to open",
                "تعذّر فتح",
                "تعذر فتح")) {
            return errorInfo(ERROR_DRIVE, lang);
        }
        return errorInfo(ERROR_UNKNOWN, lang);
    }

    /** تصنيف رسالة محفوظة قديمة (قبل 5.0) لعرض زر إصلاح مناسب. */
    public static ErrorInfo classifyMessage(String message) {
        return classifyMessage(message, "ar");
    }

    public static ErrorInfo classifyMessage(String message, String lang) {
        if (message == null || message.trim().isEmpty()) {
            return errorInfo(ERROR_NONE, lang);
        }
        return classifyError(false, false, false, message, lang);
    }

    /** أخطاء تحتاج تدخل المستخدم لا تُعاد تلقائياً بلا جدوى. */
    public static boolean isRetryable(int errorKind) {
        return errorKind == ERROR_DRIVE || errorKind == ERROR_UNKNOWN;
    }

    public static String errorKindLabelAr(int kind) {
        return errorKindLabel(kind, "ar");
    }

    public static String errorKindLabel(int kind, String lang) {
        switch (kind) {
            case ERROR_PERMISSION:
                return tr(lang, "إذن ملغى");
            case ERROR_FILE_MISSING:
                return tr(lang, "ملف مفقود");
            case ERROR_CORRUPT:
                return tr(lang, "محتوى تالف");
            case ERROR_DRIVE:
                return tr(lang, "شبكة/Drive");
            case ERROR_DIVERGENCE:
                return tr(lang, "ملف آخر/قديم؟");
            case ERROR_NONE:
                return tr(lang, "لا خطأ");
            default:
                return tr(lang, "غير معروف");
        }
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (n != null && haystack.contains(n)) return true;
        }
        return false;
    }

    // ---------- قرار الكتابة ----------

    /**
     * هل يلزم كتابة الملف بعد القراءة والدمج؟ كتابة قسرية (يدوية) تكتب دائماً فتُحدّث exported_at
     * كإثبات حياة حتى لو تطابق المحتوى — هذا يعالج «الطابع القديم رغم سلامة كل شيء». وجود تغييرات
     * معلقة يكتب أيضاً، وملف فارغ/غير مطابق يكتب، وغير ذلك لا كتابة (توفيراً لرفع Drive بلا معنى).
     */
    public static boolean shouldWrite(
            boolean remoteUpToDate, boolean forceWrite, int pendingCount, boolean remoteEmpty) {
        if (forceWrite) return true;
        if (remoteEmpty) return true;
        if (pendingCount > 0) return true;
        return !remoteUpToDate;
    }

    /** هل نزامن عند العودة للمقدمة؟ معلقات فوراً، أو مرّت مدة كافية. */
    public static boolean shouldSyncOnForeground(long now, long lastAttemptAt, int pendingCount) {
        if (pendingCount > 0) return true;
        if (lastAttemptAt <= 0) return true;
        return now - lastAttemptAt >= FOREGROUND_MIN_INTERVAL_MS;
    }

    // ---------- عدّاد التغييرات المعلقة ----------

    /** زيادة العدّاد بسقف معقول حتى لا يتضخم بلا معنى. */
    public static int pendingAfterChange(int current) {
        return Math.min(9999, Math.max(0, current) + 1);
    }

    /**
     * المعلقات بعد رفع ناجح: نخصم ما كان معلقاً عند بدء المزامنة فقط، فالتغييرات التي حدثت أثناء
     * المزامنة تبقى معلقة لرفع تالٍ.
     */
    public static int pendingAfterUpload(int pendingAtStart, int currentPending) {
        return Math.max(0, Math.max(0, currentPending) - Math.max(0, pendingAtStart));
    }

    public static String formatPendingAr(int pendingCount) {
        return formatPending(pendingCount, "ar");
    }

    public static String formatPending(int pendingCount, String lang) {
        if (pendingCount <= 0) return tr(lang, "لا تغييرات بانتظار الرفع");
        if (pendingCount == 1) return tr(lang, "تغيير واحد بانتظار الرفع");
        if (pendingCount == 2) return tr(lang, "تغييران بانتظار الرفع");
        if (pendingCount <= 10) {
            return f(lang, "%s تغييرات بانتظار الرفع", pendingCount);
        }
        return f(lang, "%s تغييراً بانتظار الرفع", pendingCount);
    }

    /** إشعار فشل متكرر: مرة واحدة عند 3+ حتى ينجح رفع/تنزيل. */
    public static boolean shouldNotifyFailure(int consecutiveFailures, boolean alreadyNotified) {
        return consecutiveFailures >= 3 && !alreadyNotified;
    }

    // ---------- بصمة المحتوى والتحقق بعد الكتابة ----------

    /** بصمة SHA-256 سداسية عشرية للمحتوى (للمقارنة فقط، لا تُعرض كاملة). */
    public static String fingerprint(String content) {
        if (content == null) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(content.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            // SHA-256 مضمون في كل JVM؛ رجوع احتياطي بطول المحتوى وبصمته
            return "len" + content.length() + "-" + content.hashCode();
        }
    }

    /**
     * بصمة قصيرة للعرض والمقارنة البشرية (6.2): أول 12 حرفاً سداسياً من SHA-256 مجمّعة 4-4-4، مثل
     * a1b2-c3d4-e5f6. تكفي لتمييز ملفين متشابهَي الاسم أمام المستخدم والمساعد، ولا تكشف أي محتوى.
     * محتوى فارغ/معدوم = "—".
     */
    public static String shortFingerprint(String content) {
        if (content == null || content.isEmpty()) return "—";
        String full = fingerprint(content);
        if (full.length() < 12) return full;
        return full.substring(0, 4) + "-" + full.substring(4, 8) + "-" + full.substring(8, 12);
    }

    /** استخراج exported_at من نص JSON دون محلل كامل؛ -1 إن غاب. */
    public static long extractExportedAt(String json) {
        return extractLongField(json, "exported_at");
    }

    /** استخراج assistant_ping_at (6.2) من نص JSON؛ -1 إن غاب. */
    public static long extractAssistantPingAt(String json) {
        return extractLongField(json, "assistant_ping_at");
    }

    private static long extractLongField(String json, String field) {
        if (json == null) return -1L;
        int at = json.indexOf("\"" + field + "\"");
        if (at < 0) return -1L;
        int colon = json.indexOf(':', at);
        if (colon < 0) return -1L;
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        int start = i;
        if (i < json.length() && json.charAt(i) == '-') i++;
        while (i < json.length() && Character.isDigit(json.charAt(i))) i++;
        if (i == start) return -1L;
        try {
            return Long.parseLong(json.substring(start, i));
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /**
     * تحقق قراءة بعد كتابة: تنجح إن تطابقت البصمة، أو إن حملت القراءة exported_at نفسه (تسامحاً مع
     * تطبيع مسافات من مزوّد SAF). قراءة بطابع أقدم تعني أن الكتابة لم تظهر بعد (نسخة Drive قديمة
     * مخزنة).
     */
    public static boolean verifyWrite(String written, String readBack) {
        if (written == null || readBack == null || readBack.trim().isEmpty()) {
            return false;
        }
        if (fingerprint(written).equals(fingerprint(readBack))) return true;
        long writtenAt = extractExportedAt(written);
        long readAt = extractExportedAt(readBack);
        return writtenAt > 0 && readAt == writtenAt;
    }

    // ---------- 6.2: هوية الملف وكشف التباعد ----------

    /** مهام مفتوحة ظاهرة (غير محذوفة وغير مكتملة) — لعرض الهوية. */
    public static int countOpen(List<Task> tasks) {
        int n = 0;
        if (tasks != null) for (Task t : tasks) if (!t.deleted && !t.done) n++;
        return n;
    }

    /** مهام ظاهرة كلها (مفتوحة + مكتملة، بلا المحذوفة) — لعرض الهوية. */
    public static int countVisible(List<Task> tasks) {
        int n = 0;
        if (tasks != null) for (Task t : tasks) if (!t.deleted) n++;
        return n;
    }

    /**
     * كل السجلات شاملة المحذوفة (tombstones) — لقرار التباعد فقط: الحذف المشروع يبقي سجلاً محذوفاً
     * في الملف فلا ينقص هذا العدد، بينما ملف آخر/قديم ينقصه كثيراً. هكذا لا ننذر عند حذف جماعي
     * مشروع.
     */
    public static int countRecords(List<Task> tasks) {
        return tasks == null ? 0 : tasks.size();
    }

    /*
     * عتبات التباعد (6.2) — محافظة عمداً حتى لا تكسر مزامنة مشروعة:
     * - عدد: لا فحص أصلاً إن كان المحلي أقل من 10 سجلات (بداية صغيرة
     *   تتقلب طبيعياً). يُشتبه إن كان المقروء أقل من نصف المحلي ونقص
     *   5 سجلات على الأقل معاً (مثال الحادثة: محلي 27 ومقروء 2).
     * - قِدَم: يُشتبه إن كان exported_at المقروء أقدم من آخر كتابة
     *   معروفة للتطبيق بأكثر من 7 أيام (نسخة Drive مخزنة ليوم أو يومين
     *   أو كتابة مساعد لا تحدّث الطابع لا تُنذر). غياب أيٍّ من الطابعين
     *   (ملف قديم الصيغة/أول ربط) لا يُنذر بالقِدَم وحده.
     * القرار هنا خالص؛ SyncManager يوقف الدمج في الخلفية، وشاشة الربط
     * تعرض تأكيداً في المسار التفاعلي فقط.
     */
    public static final int DIVERGENCE_MIN_LOCAL_RECORDS = 10;
    public static final int DIVERGENCE_MIN_DROP = 5;
    public static final long DIVERGENCE_STALE_MS = 7L * 24L * 60L * 60L * 1000L;

    /** نتيجة قرار التباعد مع سبب عربي جاهز للعرض (أعداد وطوابع فقط). */
    public static final class Divergence {
        public final boolean divergent;
        public final boolean countSuspect;
        public final boolean staleSuspect;
        public final String reasonAr;

        Divergence(boolean countSuspect, boolean staleSuspect, String reasonAr) {
            this.countSuspect = countSuspect;
            this.staleSuspect = staleSuspect;
            this.divergent = countSuspect || staleSuspect;
            this.reasonAr = reasonAr;
        }
    }

    /**
     * هل يبدو الملف المقروء ملفاً آخر/قديماً قياساً بالمحلي وآخر كتابة؟ الأعداد سجلات شاملة
     * المحذوفة (انظر countRecords). ملف فارغ تماماً لا يمرّ هنا أصلاً (يُكتب فيه مباشرة في
     * SyncManager).
     */
    public static Divergence decideDivergence(
            int localRecords, int remoteRecords, long remoteExportedAt, long lastKnownWriteAt) {
        return decideDivergence(
                localRecords, remoteRecords, remoteExportedAt, lastKnownWriteAt, "ar");
    }

    public static Divergence decideDivergence(
            int localRecords,
            int remoteRecords,
            long remoteExportedAt,
            long lastKnownWriteAt,
            String lang) {
        boolean countSuspect =
                localRecords >= DIVERGENCE_MIN_LOCAL_RECORDS
                        && remoteRecords * 2 < localRecords
                        && localRecords - remoteRecords >= DIVERGENCE_MIN_DROP;
        boolean staleSuspect =
                remoteExportedAt > 0
                        && lastKnownWriteAt > 0
                        && lastKnownWriteAt - remoteExportedAt > DIVERGENCE_STALE_MS;
        if (!countSuspect && !staleSuspect) {
            return new Divergence(false, false, "");
        }
        StringBuilder detail = new StringBuilder();
        if (countSuspect) {
            detail.append(
                    f(
                            lang,
                            " فيه %s سجل مهمة (شاملاً المحذوفة) مقابل %s محلياً",
                            remoteRecords,
                            localRecords));
        }
        if (staleSuspect) {
            if (countSuspect) detail.append("، و");
            else detail.append(" ");
            detail.append(
                    f(
                            lang,
                            "طابعه (%s) أقدم من آخر كتابة معروفة (%s) بأكثر من 7 أيام",
                            formatAbsolute(remoteExportedAt, lang),
                            formatAbsolute(lastKnownWriteAt, lang)));
        }
        return new Divergence(
                countSuspect,
                staleSuspect,
                f(lang, "يبدو أن هذا ملف آخر/قديم:%s.", detail.toString()));
    }

    /**
     * اسم ملف آمن للتقرير: بلا مسارات وبلا روابط وبلا أنماط مفاتيح. الاسم وحده مقصود (مثل
     * mahami-tasks.json)؛ أي URI كامل يُحجب.
     */
    public static String sanitizeFileNameForReport(String name) {
        return sanitizeFileNameForReport(name, "ar");
    }

    public static String sanitizeFileNameForReport(String name, String lang) {
        if (name == null || name.trim().isEmpty()) return "—";
        String s = name.trim();
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0 && slash + 1 < s.length()) s = s.substring(slash + 1);
        s = s.replaceAll("(?i)content://\\S+", tr(lang, "[رابط ملف محجوب]"));
        s = s.replaceAll("(?i)https?://\\S+", tr(lang, "[رابط محجوب]"));
        s = s.replaceAll("(?i)sk-[A-Za-z0-9_-]{8,}", tr(lang, "[مفتاح محجوب]"));
        s = s.replaceAll("AIza[A-Za-z0-9_-]{8,}", tr(lang, "[مفتاح محجوب]"));
        s = s.replaceAll("[\\r\\n|]+", " ").trim();
        if (s.length() > 80) s = s.substring(0, 80) + "…";
        return s.isEmpty() ? "—" : s;
    }

    /**
     * «تقرير مزامنة» قصير آمن للمشاركة/النسخ (6.2): اسم ملف وبصمة قصيرة وأعداد وأوقات وحالة فقط —
     * أبداً URI كامل ولا مفاتيح ولا عناوين مهام. الأعداد -1 تعني «غير معروفة بعد» (لا كتابة ناجحة
     * مسجلة). lastWriteOpen/lastWriteTotal: أعداد آخر كتابة ناجحة متحقق منها. assistantPingAt: آخر
     * اختبار ملف مزامنة مكتوب (0 = لم يُجرَ).
     */
    public static String buildSyncReportAr(
            String fileName,
            boolean linked,
            int lastWriteOpen,
            int lastWriteTotal,
            long lastWriteAt,
            long lastReadAt,
            String shortFingerprint,
            int pendingCount,
            int consecutiveFailures,
            int lastErrorKind,
            long assistantPingAt) {
        return buildSyncReport(
                fileName,
                linked,
                lastWriteOpen,
                lastWriteTotal,
                lastWriteAt,
                lastReadAt,
                shortFingerprint,
                pendingCount,
                consecutiveFailures,
                lastErrorKind,
                assistantPingAt,
                "ar");
    }

    public static String buildSyncReport(
            String fileName,
            boolean linked,
            int lastWriteOpen,
            int lastWriteTotal,
            long lastWriteAt,
            long lastReadAt,
            String shortFingerprint,
            int pendingCount,
            int consecutiveFailures,
            int lastErrorKind,
            long assistantPingAt,
            String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append(tr(lang, "تقرير مزامنة «مهامي»\n"));
        sb.append(
                f(
                        lang,
                        "الملف المرتبط: %s\n",
                        linked
                                ? sanitizeFileNameForReport(fileName, lang)
                                : tr(lang, "غير مربوط")));
        sb.append(
                f(
                        lang,
                        "بصمة آخر محتوى مكتوب: %s\n",
                        shortFingerprint == null || shortFingerprint.isEmpty()
                                ? "—"
                                : shortFingerprint));
        if (lastWriteTotal >= 0) {
            sb.append(
                    f(
                            lang,
                            "مهام آخر كتابة ناجحة: %s مفتوحة من %s كلية\n",
                            Math.max(0, lastWriteOpen),
                            lastWriteTotal));
        } else {
            sb.append(tr(lang, "مهام آخر كتابة ناجحة: غير معروفة بعد\n"));
        }
        sb.append(
                f(
                        lang,
                        "آخر كتابة ناجحة: %s\n",
                        lastWriteAt > 0
                                ? formatAbsolute(lastWriteAt, lang)
                                : tr(lang, "لم تحدث بعد")));
        sb.append(
                f(
                        lang,
                        "آخر قراءة ناجحة: %s\n",
                        lastReadAt > 0
                                ? formatAbsolute(lastReadAt, lang)
                                : tr(lang, "لم تحدث بعد")));
        sb.append(formatPending(pendingCount, lang)).append("\n");
        if (assistantPingAt > 0) {
            sb.append(
                    f(
                            lang,
                            "اختبار ملف المزامنة (assistant_ping_at): %s (%s)\n",
                            assistantPingAt,
                            formatAbsolute(assistantPingAt, lang)));
        }
        String status;
        if (!linked) status = tr(lang, "غير مربوط");
        else if (consecutiveFailures > 0) {
            status =
                    f(
                            lang,
                            "فشل متتالٍ %s (%s)",
                            consecutiveFailures,
                            errorKindLabel(lastErrorKind, lang));
        } else status = tr(lang, "سليمة");
        sb.append(f(lang, "الحالة: %s", status));
        return sb.toString();
    }

    // ---------- سجل المزامنة القصير ----------

    public static final int LOG_MAX_ENTRIES = 30;
    public static final int LOG_DETAIL_MAX = 120;

    public static final String LOG_SYNC = "sync";
    public static final String LOG_UPLOAD = "upload";
    public static final String LOG_DOWNLOAD = "download";
    public static final String LOG_VERIFY = "verify";
    public static final String LOG_RETRY = "retry";
    public static final String LOG_ERROR = "error";
    public static final String LOG_BACKUP = "backup";
    public static final String LOG_LINK = "link";

    public static final class LogEntry {
        public final long at;
        public final String type;
        public final boolean success;
        public final String detail;

        public LogEntry(long at, String type, boolean success, String detail) {
            this.at = at;
            this.type = type == null ? LOG_SYNC : type;
            this.success = success;
            this.detail = sanitizeForLog(detail);
        }

        String encode() {
            return at + "|" + type + "|" + (success ? "1" : "0") + "|" + detail;
        }

        static LogEntry decode(String line) {
            if (line == null) return null;
            String[] parts = line.split("\\|", 4);
            if (parts.length < 3) return null;
            try {
                long at = Long.parseLong(parts[0].trim());
                boolean ok = "1".equals(parts[2].trim());
                String detail = parts.length > 3 ? parts[3] : "";
                return new LogEntry(at, parts[1].trim(), ok, detail);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /**
     * تنقية تفصيل السجل: بلا أسطر/فواصل، بلا روابط كاملة (content://…) وبلا أنماط مفاتيح، وبسقف
     * طول. السجل للمشاركة التشخيصية بأمان.
     */
    public static String sanitizeForLog(String detail) {
        if (detail == null) return "";
        String s = detail.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        s = s.replaceAll("(?i)content://\\S+", "[رابط ملف محجوب]");
        s = s.replaceAll("(?i)https?://\\S+", "[رابط محجوب]");
        s = s.replaceAll("(?i)sk-[A-Za-z0-9_-]{8,}", "[مفتاح محجوب]");
        s = s.replaceAll("AIza[A-Za-z0-9_-]{8,}", "[مفتاح محجوب]");
        s = s.replaceAll("(?i)(api[_-]?key|token|password|pin)\\s*[:=]\\s*\\S+", "$1=[محجوب]");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() > LOG_DETAIL_MAX) s = s.substring(0, LOG_DETAIL_MAX) + "…";
        return s;
    }

    /** إضافة حدث للسجل المشفّر نصياً مع قصّه لآخر {@link #LOG_MAX_ENTRIES}. */
    public static String appendLog(String encoded, LogEntry entry) {
        List<LogEntry> entries = parseLog(encoded);
        if (entry != null) entries.add(entry);
        return encodeLog(trimLog(entries));
    }

    public static List<LogEntry> trimLog(List<LogEntry> entries) {
        if (entries == null) return new ArrayList<>();
        if (entries.size() <= LOG_MAX_ENTRIES) return new ArrayList<>(entries);
        return new ArrayList<>(entries.subList(entries.size() - LOG_MAX_ENTRIES, entries.size()));
    }

    public static List<LogEntry> parseLog(String encoded) {
        List<LogEntry> out = new ArrayList<>();
        if (encoded == null || encoded.trim().isEmpty()) return out;
        for (String line : encoded.split("\n")) {
            LogEntry e = LogEntry.decode(line.trim());
            if (e != null) out.add(e);
        }
        return trimLog(out);
    }

    public static String encodeLog(List<LogEntry> entries) {
        StringBuilder sb = new StringBuilder();
        for (LogEntry e : trimLog(entries)) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.encode());
        }
        return sb.toString();
    }

    public static String logTypeLabelAr(String type) {
        return logTypeLabel(type, "ar");
    }

    public static String logTypeLabel(String type, String lang) {
        if (LOG_UPLOAD.equals(type)) return tr(lang, "رفع");
        if (LOG_DOWNLOAD.equals(type)) return tr(lang, "تنزيل");
        if (LOG_VERIFY.equals(type)) return tr(lang, "تحقق");
        if (LOG_RETRY.equals(type)) return tr(lang, "إعادة محاولة");
        if (LOG_ERROR.equals(type)) return tr(lang, "خطأ");
        if (LOG_BACKUP.equals(type)) return tr(lang, "نسخ احتياطي");
        if (LOG_LINK.equals(type)) return tr(lang, "ربط");
        return tr(lang, "مزامنة");
    }

    /** عرض السجل: الأحدث أولاً، وقت ونوع ونتيجة وتفصيل منقّى فقط. */
    public static String formatLogAr(List<LogEntry> entries) {
        return formatLog(entries, "ar");
    }

    public static String formatLog(List<LogEntry> entries, String lang) {
        if (entries == null || entries.isEmpty()) {
            return tr(lang, "لا أحداث مزامنة مسجلة بعد.");
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        StringBuilder sb = new StringBuilder();
        for (int i = entries.size() - 1; i >= 0; i--) {
            LogEntry e = entries.get(i);
            sb.append(fmt.format(new Date(e.at)))
                    .append(" • ")
                    .append(logTypeLabel(e.type, lang))
                    .append(e.success ? " ✓" : " ✗");
            if (!e.detail.isEmpty()) {
                sb.append(" — ")
                        .append(
                                e.detail
                                        .replace("[رابط ملف محجوب]", tr(lang, "[رابط ملف محجوب]"))
                                        .replace("[رابط محجوب]", tr(lang, "[رابط محجوب]"))
                                        .replace("[مفتاح محجوب]", tr(lang, "[مفتاح محجوب]"))
                                        .replace("=[محجوب]", tr(lang, "$1=[محجوب]").substring(2)));
            }
            if (i > 0) sb.append('\n');
        }
        return sb.toString();
    }

    // ---------- تنسيق الحالة ----------

    public static String formatRelativeAr(long now, long at) {
        return formatRelative(now, at, "ar");
    }

    public static String formatRelative(long now, long at, String lang) {
        if (at <= 0) return tr(lang, "لم يحدث بعد");
        long diff = now - at;
        if (diff < 60L * 1000L) return tr(lang, "قبل أقل من دقيقة");
        long minutes = diff / 60000L;
        if (minutes == 1) return tr(lang, "قبل دقيقة");
        if (minutes == 2) return tr(lang, "قبل دقيقتين");
        if (minutes < 60) return f(lang, "قبل %s دقيقة", minutes);
        long hours = minutes / 60;
        if (hours == 1) return tr(lang, "قبل ساعة");
        if (hours == 2) return tr(lang, "قبل ساعتين");
        if (hours < 24) return f(lang, "قبل %s ساعة", hours);
        long days = hours / 24;
        if ("ar".equals(I18n.normalizeLanguage(lang))) {
            return RelativeTime.daysAgoAr(days);
        }
        return RelativeTime.relative(at, now, lang);
    }

    public static String formatAbsoluteAr(long at) {
        return formatAbsolute(at, "ar");
    }

    public static String formatAbsolute(long at, String lang) {
        if (at <= 0) return "—";
        String code = I18n.normalizeLanguage(lang);
        String pattern =
                "ar".equals(code) || "ur".equals(code)
                        ? "EEEE، d MMMM، HH:mm"
                        : "EEEE, d MMMM, HH:mm";
        return new SimpleDateFormat(pattern, I18n.localeFor(code)).format(new Date(at));
    }

    /**
     * حالة تفصيلية صادقة: «آخر رفع» = كتابة التطبيق في الملف والتحقق منها، لا وصولها لخوادم Drive
     * (رفع Drive نفسه قد يتأخر).
     */
    public static String formatDetailedStatusAr(
            long now,
            boolean linked,
            long lastUploadAt,
            long lastDownloadAt,
            int pendingCount,
            int consecutiveFailures,
            int lastErrorKind) {
        return formatDetailedStatus(
                now,
                linked,
                lastUploadAt,
                lastDownloadAt,
                pendingCount,
                consecutiveFailures,
                lastErrorKind,
                "ar");
    }

    public static String formatDetailedStatus(
            long now,
            boolean linked,
            long lastUploadAt,
            long lastDownloadAt,
            int pendingCount,
            int consecutiveFailures,
            int lastErrorKind,
            String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append(tr(lang, linked ? "الحالة: مربوط ✓" : "الحالة: غير مربوط بعد"));
        sb.append(
                f(
                        lang,
                        "\nآخر رفع ناجح (كتابة في الملف + تحقق): %s",
                        lastUploadAt > 0
                                ? formatAbsolute(lastUploadAt, lang)
                                        + " ("
                                        + formatRelative(now, lastUploadAt, lang)
                                        + ")"
                                : tr(lang, "لم يحدث بعد")));
        sb.append(
                f(
                        lang,
                        "\nآخر تنزيل ناجح (قراءة ودمج): %s",
                        lastDownloadAt > 0
                                ? formatAbsolute(lastDownloadAt, lang)
                                        + " ("
                                        + formatRelative(now, lastDownloadAt, lang)
                                        + ")"
                                : tr(lang, "لم يحدث بعد")));
        sb.append("\n").append(formatPending(pendingCount, lang));
        if (consecutiveFailures > 0) {
            sb.append(
                    f(
                            lang,
                            "\nفشل متتالٍ: %s (%s)",
                            consecutiveFailures,
                            errorKindLabel(lastErrorKind, lang)));
        }
        return sb.toString();
    }

    // ---------- كشف ملف محلي قديم (حماية مزامنة المهام) ----------
    // إن لم ينزّل Drive أحدث نسخة بعد، الكتابة فوق النسخة المحلية
    // القديمة قد تطغى على تعديلات مهام لم تصل الجهاز؛ يُوقف ذلك.

    /** هامش سماح لاختلاف ساعات الأجهزة عند الحكم بقِدَم الملف المقروء. */
    public static final long CHAT_STALE_TOLERANCE_MS = 60_000L;

    /**
     * هل يبدو الملف المقروء أقدم مما نعرفه؟ exported_at المقروء أقدم من آخر كتابة ناجحة للتطبيق أو
     * من أعلى طابع قُرئ سابقاً بأكثر من هامش السماح = نسخة Drive المحلية لم تُنزَّل بعد غالباً.
     * غياب أي طابع (0) لا يحكم بالقِدَم وحده.
     */
    public static boolean isStaleChatRead(
            long readExportedAt, long lastKnownWriteExportedAt, long maxSeenExportedAt) {
        if (readExportedAt <= 0) return false;
        long known = Math.max(lastKnownWriteExportedAt, maxSeenExportedAt);
        return known > 0 && known - readExportedAt > CHAT_STALE_TOLERANCE_MS;
    }

    // ---------- النسخ الاحتياطي التلقائي ----------

    public static final int AUTO_BACKUP_OFF = 0;
    public static final int AUTO_BACKUP_DAILY = 1;
    public static final int AUTO_BACKUP_WEEKLY = 7;

    public static int sanitizeBackupIntervalDays(int days) {
        if (days == AUTO_BACKUP_DAILY) return AUTO_BACKUP_DAILY;
        if (days == AUTO_BACKUP_WEEKLY) return AUTO_BACKUP_WEEKLY;
        return AUTO_BACKUP_OFF;
    }

    public static String backupIntervalLabelAr(int days) {
        return backupIntervalLabel(days, "ar");
    }

    public static String backupIntervalLabel(int days, String lang) {
        if (days == AUTO_BACKUP_DAILY) return tr(lang, "يومياً");
        if (days == AUTO_BACKUP_WEEKLY) return tr(lang, "أسبوعياً");
        return tr(lang, "معطّل");
    }

    /** هل حان النسخ التلقائي؟ معطّل/بلا وجهة = لا، ولم يحدث بعد = نعم. */
    public static boolean isAutoBackupDue(
            long now, long lastBackupAt, int intervalDays, boolean hasDestination) {
        int interval = sanitizeBackupIntervalDays(intervalDays);
        if (interval == AUTO_BACKUP_OFF || !hasDestination) return false;
        if (lastBackupAt <= 0) return true;
        return now - lastBackupAt >= interval * 24L * 60L * 60L * 1000L;
    }
}
