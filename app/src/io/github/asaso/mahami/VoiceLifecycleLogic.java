package io.github.asaso.mahami;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * منطق دورة حياة التعرف الصوتي الخالص (0.6.17) بلا أي اعتماد على Android، قابل للاختبار على JVM،
 * ويقود VoiceRecognizer في قرارات كانت سبب «اشتغل مرة بعد التثبيت ثم تعذّر التعرف بسبب الشبكة رغم
 * الإنترنت»:
 *
 * <p>- لا تفضيل offline افتراضياً أبداً: EXTRA_PREFER_OFFLINE لا يُرسل أصلاً إلا بطلب صريح، لأن
 * خدمة سامسونج مع غياب حزمة لغة منزلة قد ترد بخطأ شبكة/خادم لا خطأ لغة، فلا تنطلق بدائل اللغة
 * (0.6.16) ولا يفيد خروج/ رجوع ما دام التفضيل نفسه يُرسل كل مرة. - إعادة محاولة تلقائية محدودة
 * لأخطاء الشبكة/الانشغال/ الخادم العابرة قبل إظهار أي رسالة، بمعرّف جديد نظيف دائماً، ثم بمحرك تعرف
 * بديل إن توفر على الجهاز، ودون إعادة بعد بدء كلام أو نص جزئي حتى لا يتكرر كلام أو يضيع (الجزئي
 * يُنقذ كنهائي في VoiceRecognizer). - تحرير بحسب الحالة: إلغاء ثم تدمير أثناء تجهيز/استماع/ معالجة
 * لم تردّ بعد، وتدمير فقط بعد ردّ نهائي (نتيجة/ خطأ) أو استعلام دعم، فلا يُلغى معرّف انتهى أصلاً
 * (إلغاء ما بعد الردّ يعلّق بعض خدمات OEM)، ولا يُعاد استعمال أي معرّف في محاولة لاحقة أبداً. -
 * تمييز انقطاع حقيقي عن خطأ خدمة بفحص اتصال فعلي (ACCESS_NETWORK_STATE موجودة أصلاً، لا إذن جديد):
 * شبكة محققة الإنترنت + خطأ شبكة من الخدمة = عطل خدمة لا انقطاع عند المستخدم. - ترتيب محركات التعرف
 * المتاحة: خدمة النظام الافتراضية أولاً (اختيار المستخدم/النظام يُحترم)، ثم البدائل بلا تكرار
 * للافتراضية، مع تقديم محرك Google بين البدائل لدعمه العربي عبر الشبكة عادة. - حارس أجيال
 * جلسة/محاولة يهمل الردود المتأخرة بعد إلغاء/تدمير/تبديل محاولة، آمن من أي خيط.
 *
 * <p>بدائل اللغة وخطة المحاولات نفسها تبقى في SpeechInputLogic كما هي (0.6.16)؛ هذا الملف يضيف طبقة
 * دورة الحياة/إعادة المحاولة العابرة فوقها فقط. رموز الأخطاء هنا تطابق SpeechInputLogic الحرفية.
 *
 * <p>- 0.6.18: ميكروفون يدوي فوق الطبقة نفسها: نهاية مقطع من الخدمة (نتيجة/مهلة صمت/لا مطابقة) ليست
 * نهاية جلسة، فيُعاد الاستماع في الخلفية ويُجمَّع النص (SpeechInputLogic.SegmentCollector)، ولا
 * تنتهي الجلسة إلا بإيقاف/إلغاء/تدمير المستخدم أو حدّ أمان صمت تام نحو دقيقتين مع عدّ تنازلي مرئي
 * في آخر نحو 15 ثانية يلغيه كلام أو لمس الشريط.
 */
public final class VoiceLifecycleLogic {

    private VoiceLifecycleLogic() {}

    /**
     * تفضيل offline الافتراضي: متوقف. لا يُفعَّل إلا بطلب صريح من إعداد مستقبلي يعرف أن حزمة اللغة
     * منزلة.
     */
    public static final boolean DEFAULT_PREFER_OFFLINE = false;

    /**
     * هل تُرسل إضافة EXTRA_PREFER_OFFLINE في Intent؟ فقط عند طلب صريح true؛ عند false تُحذف الإضافة
     * كلياً فلا تفسّرها خدمة معيبة بمجرد وجودها.
     */
    public static boolean shouldSendPreferOffline(boolean preferOffline) {
        return preferOffline;
    }

    /** أقصى إعادة محاولة عابرة صامتة في الجلسة الواحدة. */
    public static final int MAX_TRANSIENT_RETRIES = 3;

    /**
     * أقصى بدايات معرّف في الجلسة (بدائل لغة + عابرة مجتمعة) حتى لا تتحول الجلسة لحلقة صامتة طويلة.
     */
    public static final int MAX_TOTAL_STARTS = 10;

    /** أقصى محركات تعرف تُجرَّب في جلسة واحدة. */
    public static final int MAX_ENGINES = 4;

    /**
     * مهلة جاهزية المحاولة: خدمة لا ترد بـ onReady ولا خطأ خلالها تُعدّ عالقة/مشغولة وتدخل مسار
     * إعادة المحاولة العابرة بمعرّف نظيف بدل تجهيز لا ينتهي.
     */
    public static final long READY_TIMEOUT_MS = 10_000L;

    // ---------------------------------------------------------------
    // 0.6.18: ميكروفون يدوي وحدّ أمان الصمت التام
    // ---------------------------------------------------------------

    /**
     * حدّ أمان الصمت التام: نحو دقيقتين منذ آخر نشاط صوتي/جزئي متغيّر/لمس شريط تنتهي عندهما الجلسة
     * اليدوية بـ onFinal للنص المجمّع (ولو فارغاً)، حتى لا يبقى ميكروفون منسيّ مفتوحاً بلا نهاية.
     * وقفات أقصر من ذلك مهما طالت لا تنهي الجلسة أبداً؛ مقاطع الخدمة المنتهية صمتاً تُعاد في
     * الخلفية.
     */
    public static final long SILENCE_SAFETY_TIMEOUT_MS = 120_000L;

    /**
     * نافذة العدّ التنازلي المرئي قبل حدّ الأمان: آخر نحو 15 ثانية فقط، فيرى المستخدم التحذير
     * ويكفيه كلام أو لمس الشريط لإلغائه وتصفير عدّاد الصمت.
     */
    public static final long SILENCE_COUNTDOWN_WINDOW_MS = 15_000L;

    /**
     * فاصل إعادة الاستماع بعد مقطع أنهته الخدمة: قصير حتى لا تضيع كلمات استئناف الكلام، وغير صفري
     * حتى تحرر الخدمة الميكروفون فلا يصطدم البدء بانشغال، ويمنع حلقة ساخنة إن أنهت خدمة معطوبة كل
     * مقطع فوراً (حدّ الأمان يختم تلك الحلقة عند دقيقتين صمتاً).
     */
    public static final long SEGMENT_RESTART_DELAY_MS = 300L;

    /**
     * مهلة نتيجة مقطع بعد انتهاء كلامه: خدمة لم تردّ بنتيجة/خطأ خلالها عالقة، فيُثبَّت جزئي المقطع
     * الظاهر ويُعاد الاستماع بدل انتظار لا ينتهي.
     */
    public static final long SEGMENT_RESULT_TIMEOUT_MS = 6_000L;

    /**
     * انتظار نتيجة أخيرة بعد إيقاف المستخدم اليدوي: قصير آمن يلتقط تصحيح نهائي المقطع الجاري غالباً
     * دون تعليق الشريط؛ عند انتهائه يُسلَّم المجمّع الحالي بما فيه الجزئي الحي فلا يضيع كلام.
     */
    public static final long STOP_RESULT_WAIT_MS = 3_000L;

    /**
     * أقصى إعادات متتالية بلا تقدّم (مقطع مثبّت/جزئي متغيّر) بعد تأسس الجلسة أو قبل جاهزية مقطع
     * صمت: يمنع حلقة إعادة لا نهائية لخدمة معطوبة، دون أن يمسّ جلسة سليمة مهما كثرت مقاطعها
     * ووقفاتها لأن كل مقطع مكتمل/تقدّم يصفّر العدّاد.
     */
    public static final int MAX_SEGMENT_RESTART_FAILURES = 3;

    /**
     * عدّاد صمت جلسة يدوية بساعة رتيبة يمرّرها المستدعي (elapsedRealtime في الغلاف، قيم ثابتة في
     * الاختبار): يبدأ عند بدء الجلسة/أول جاهزية، ويتصفّر عند نشاط صوتي أو جزئي متغيّر أو لمس شريط
     * (noteUserActivity في الغلاف)، ولا يتصفّر بإعادة مقطع صامت فالصمت يتراكم عبر المقاطع حتى حدّ
     * الأمان. العدّ التنازلي ثوانٍ موجبة في نافذة التحذير وحدها، وصفر خارجها وعند الانتهاء (الغلاف
     * يرسل صفر مسحٍ مرة واحدة إن كان تحذير ظاهراً، ثم onFinal).
     */
    public static final class SilenceSafety {
        private boolean running;
        private long lastActivityMs;

        /** بدء العدّ من لحظة الآن (بدء/أول جاهزية). */
        public void start(long nowMs) {
            running = true;
            lastActivityMs = nowMs;
        }

        /** إيقاف العدّ (إنهاء/إلغاء/تدمير/إيقاف يدوي). */
        public void stop() {
            running = false;
        }

        public boolean isRunning() {
            return running;
        }

        public long lastActivityMs() {
            return lastActivityMs;
        }

        /**
         * نشاط يصفّر الصمت: بدء كلام، جزئي متغيّر، صوت مسموع فعلاً، انتهاء كلام مقطع، أو لمس
         * الشريط. بلا عدّ جارٍ لا أثر له.
         */
        public void noteActivity(long nowMs) {
            if (running) lastActivityMs = nowMs;
        }

        /** المتبقي حتى حدّ الأمان، مضبوطاً بين صفر والحدّ. */
        public long remainingMs(long nowMs) {
            if (!running) return SILENCE_SAFETY_TIMEOUT_MS;
            long elapsed = nowMs - lastActivityMs;
            if (elapsed <= 0) return SILENCE_SAFETY_TIMEOUT_MS;
            long remaining = SILENCE_SAFETY_TIMEOUT_MS - elapsed;
            return remaining <= 0 ? 0L : remaining;
        }

        /** هل بلغ الصمت التام حدّ الأمان الآن؟ */
        public boolean isExpired(long nowMs) {
            return running && remainingMs(nowMs) <= 0L;
        }

        /**
         * ثواني العدّ التنازلي للعرض: موجبة (15..1) في نافذة التحذير وحدها، وصفر قبلها وعند
         * الانتهاء وبلا عدّ جارٍ. التقريب لأعلى حتى يظهر 15 عند دخول النافذة و1 في آخر ثانية قبل
         * الإنهاء.
         */
        public int countdownSeconds(long nowMs) {
            if (!running || isExpired(nowMs)) return 0;
            long remaining = remainingMs(nowMs);
            if (remaining > SILENCE_COUNTDOWN_WINDOW_MS) return 0;
            int seconds = (int) ((remaining + 999L) / 1000L);
            int max = (int) (SILENCE_COUNTDOWN_WINDOW_MS / 1000L);
            return Math.min(seconds, max);
        }
    }

    /** قرار ما بعد نهاية مقطع/فشل جلسة يدوية مؤسسة. */
    public enum ManualRestartAction {
        /** أعد الاستماع في الخلفية؛ الجلسة مستمرة. */
        RESTART_SEGMENT,
        /** أبلغ الواجهة؛ لا إعادة أخرى. */
        REPORT_ERROR
    }

    /** قرار إعادة مقطع مع فاصلها وتبديل المحرك. */
    public static final class ManualRestartDecision {
        public final ManualRestartAction action;
        public final long delayMs;

        /** الانتقال لمحرك تعرف بديل قبل إعادة الاستماع. */
        public final boolean switchEngine;

        ManualRestartDecision(ManualRestartAction action, long delayMs, boolean switchEngine) {
            this.action = action;
            this.delayMs = delayMs;
            this.switchEngine = switchEngine;
        }

        public boolean isRestart() {
            return action == ManualRestartAction.RESTART_SEGMENT;
        }
    }

    private static final ManualRestartDecision MANUAL_REPORT =
            new ManualRestartDecision(ManualRestartAction.REPORT_ERROR, 0L, false);

    /**
     * قرار عند مهلة صمت/لا مطابقة أنهت مقطعاً: مقطع كان جاهزاً أو فيه كلام دورة مكتملة تُعاد دائماً
     * مهما تكررت الوقفات (الصمت وحده يختمها بحدّ الأمان، لا عدّاد محاولات). مقطع لم يجهز ولم يتكلم
     * فشل خدمة محتمل، فيُعاد بحدّ متتالٍ صغير ثم يُبلَّغ حتى لا تدور خدمة معطوبة حتى حدّ الأمان بلا
     * معنى.
     */
    public static ManualRestartDecision decideAfterSegmentEnd(
            int errorCode, boolean attemptWasReadyOrSpeech, int consecutiveFailures) {
        if (!SpeechInputLogic.isSegmentEndError(errorCode)) {
            return MANUAL_REPORT;
        }
        if (attemptWasReadyOrSpeech) {
            return new ManualRestartDecision(
                    ManualRestartAction.RESTART_SEGMENT, SEGMENT_RESTART_DELAY_MS, false);
        }
        if (consecutiveFailures >= MAX_SEGMENT_RESTART_FAILURES) {
            return MANUAL_REPORT;
        }
        return new ManualRestartDecision(
                ManualRestartAction.RESTART_SEGMENT, SEGMENT_RESTART_DELAY_MS, false);
    }

    /**
     * قرار عند فشل جلسة يدوية مؤسسة أصلاً (جاهزية سابقة أو كلام/نص مجمّع): عابر شبكة/انشغال/خادم أو
     * خطأ لغة على إعادة مقطع يُعاد صامتاً بعد تثبيت الجزئي الحي في المجمّع فلا تكرار ولا فقدان،
     * بحدّ متتالٍ بلا تقدّم وبفواصل الإعادة العابرة نفسها (0.6.17)، والثانية تنتقل لمحرك بديل إن
     * وُجد. انقطاع حقيقي مؤكد مع خطأ شبكة إعادة واحدة ثم إبلاغ صادق كما قبل. أخطاء
     * إذن/صوت/عميل/غياب خدمة تُبلَّغ فوراً (المجمّع الظاهر يبقى عند الواجهة/يُنقذ نهائياً بحسب نوعه
     * في الغلاف). قبل التأسس لا يُستعمل هذا: بدائل اللغة والإعادة العابرة الأصلية تحكمان.
     */
    public static ManualRestartDecision decideEstablishedFailure(
            int errorCode,
            int consecutiveFailures,
            boolean hasNextEngine,
            Connectivity connectivity) {
        boolean language = SpeechInputLogic.isLanguageError(errorCode);
        if (!isTransientError(errorCode) && !language) {
            return MANUAL_REPORT;
        }
        if (consecutiveFailures >= MAX_SEGMENT_RESTART_FAILURES) {
            return MANUAL_REPORT;
        }
        boolean trulyOffline = connectivity == Connectivity.OFFLINE;
        if (trulyOffline && isNetworkishError(errorCode) && consecutiveFailures >= 1) {
            return MANUAL_REPORT;
        }
        boolean switchEngine =
                hasNextEngine
                        && (consecutiveFailures >= 1
                                || (trulyOffline && isNetworkishError(errorCode)));
        long delay =
                language ? SEGMENT_RESTART_DELAY_MS : retryDelayMs(errorCode, consecutiveFailures);
        return new ManualRestartDecision(ManualRestartAction.RESTART_SEGMENT, delay, switchEngine);
    }

    // ---------------------------------------------------------------
    // أخطاء عابرة وإعادة محاولة صامتة
    // ---------------------------------------------------------------

    /**
     * هل الخطأ عابر يبرر إعادة محاولة صامتة بمعرّف نظيف؟ شبكة/مهلتها، خادم/انقطاعه، انشغال، وكثرة
     * طلبات. أخطاء لغة لها مسار بدائلها، وصمت/لا مطابقة/صوت/ إذن/عميل تُبلَّغ فوراً كما قبل.
     */
    public static boolean isTransientError(int errorCode) {
        switch (errorCode) {
            case SpeechInputLogic.ERROR_NETWORK_TIMEOUT:
            case SpeechInputLogic.ERROR_NETWORK:
            case SpeechInputLogic.ERROR_SERVER:
            case SpeechInputLogic.ERROR_RECOGNIZER_BUSY:
            case SpeechInputLogic.ERROR_TOO_MANY_REQUESTS:
            case SpeechInputLogic.ERROR_SERVER_DISCONNECTED:
                return true;
            default:
                return false;
        }
    }

    /** هل الخطأ من عائلة الشبكة/الخادم لتشخيص الاتصال؟ */
    public static boolean isNetworkishError(int errorCode) {
        switch (errorCode) {
            case SpeechInputLogic.ERROR_NETWORK_TIMEOUT:
            case SpeechInputLogic.ERROR_NETWORK:
            case SpeechInputLogic.ERROR_SERVER:
            case SpeechInputLogic.ERROR_TOO_MANY_REQUESTS:
            case SpeechInputLogic.ERROR_SERVER_DISCONNECTED:
                return true;
            default:
                return false;
        }
    }

    /** قرار إعادة المحاولة العابرة عند خطأ محاولة. */
    public enum RetryAction {
        /** أبلغ الواجهة؛ لا إعادة صامتة. */
        REPORT,
        /** أعد نفس المحاولة/اللغة بمعرّف جديد على المحرك نفسه. */
        RETRY_SAME_ENGINE,
        /** أعد نفس المحاولة/اللغة على محرك التعرف التالي. */
        RETRY_NEXT_ENGINE
    }

    /** قرار عابر مع فاصل الانتظار قبل البدء الجديد. */
    public static final class TransientDecision {
        public final RetryAction action;
        public final long delayMs;

        TransientDecision(RetryAction action, long delayMs) {
            this.action = action;
            this.delayMs = delayMs;
        }

        public boolean isRetry() {
            return action != RetryAction.REPORT;
        }
    }

    private static final TransientDecision REPORT_DECISION =
            new TransientDecision(RetryAction.REPORT, 0L);

    /**
     * فاصل قصير قبل إعادة المحاولة رقم retryIndex (0-based) حتى تحرر خدمة الجهاز الجلسة/الميكروفون
     * السابقين فلا يصطدم البدء الجديد بخطأ «مشغول» من بقايا سابقه. كثرة الطلبات تنتظر أطول احتراماً
     * لحدّ الخدمة.
     */
    public static long retryDelayMs(int errorCode, int retryIndex) {
        if (errorCode == SpeechInputLogic.ERROR_TOO_MANY_REQUESTS) {
            return retryIndex <= 0 ? 2_000L : 2_500L;
        }
        if (errorCode == SpeechInputLogic.ERROR_RECOGNIZER_BUSY) {
            return retryIndex <= 0 ? 600L : retryIndex == 1 ? 1_200L : 1_800L;
        }
        return retryIndex <= 0 ? 500L : retryIndex == 1 ? 1_100L : 1_800L;
    }

    /**
     * قرار عند خطأ محاولة: إعادة صامتة فقط إن كان الخطأ عابراً ولم يبدأ كلام ولم يظهر نص جزئي
     * (إعادة بعد كلام تكرّره أو تضيّعه؛ الجزئي الظاهر يُنقذ كنهائي بدل إعادة)، وضمن حدّي الإعادات
     * العابرة وبدايات الجلسة. أول إعادة على المحرك نفسه بمعرّف نظيف (الانشغال/العلق يزول غالباً)،
     * والتالية تنتقل لمحرك بديل إن وُجد (خدمة افتراضية معطوبة لا تحبس الجلسة)، وما بعدها يبقى على
     * آخر محرك بمعرّف نظيف. انقطاع حقيقي مؤكد مع خطأ شبكة: إعادة واحدة فقط (قد يعود الاتصال أو يعمل
     * محرك بديل على الجهاز، فيُقدَّم البديل فوراً إن وُجد) ثم إبلاغ صادق.
     */
    public static TransientDecision decideTransient(
            int errorCode,
            boolean speechActivity,
            boolean hasPartial,
            int transientRetriesUsed,
            int totalStarts,
            boolean hasNextEngine,
            Connectivity connectivity) {
        if (!isTransientError(errorCode)
                || speechActivity
                || hasPartial
                || transientRetriesUsed >= MAX_TRANSIENT_RETRIES
                || totalStarts >= MAX_TOTAL_STARTS) {
            return REPORT_DECISION;
        }
        boolean trulyOffline = connectivity == Connectivity.OFFLINE;
        if (trulyOffline && isNetworkishError(errorCode) && transientRetriesUsed >= 1) {
            return REPORT_DECISION;
        }
        RetryAction action;
        if (hasNextEngine
                && (transientRetriesUsed >= 1 || (trulyOffline && isNetworkishError(errorCode)))) {
            action = RetryAction.RETRY_NEXT_ENGINE;
        } else {
            action = RetryAction.RETRY_SAME_ENGINE;
        }
        return new TransientDecision(action, retryDelayMs(errorCode, transientRetriesUsed));
    }

    /**
     * ميزانية بدايات/إعادات جلسة واحدة: كل بدء معرّف فعلي يُسجَّل، وكل إعادة عابرة تُسجَّل،
     * والحدّان يوقفان أي حلقة صامتة مهما تداخلت بدائل اللغة مع الإعادات العابرة. يُستعمل على الخيط
     * الرئيسي فقط.
     */
    public static final class RetryBudget {
        private int starts;
        private int transientRetries;

        /** تسجيل بدء معرّف فعلي؛ يرجع رقمه الترتيبي. */
        public int recordStart() {
            return ++starts;
        }

        /** تسجيل إعادة عابرة صامتة واحدة. */
        public void recordTransientRetry() {
            transientRetries++;
        }

        /**
         * تصفير الميزانية بعد مقطع مكتمل/تقدّم جزئي (0.6.18): حدود البدايات والإعادات تحرس حلقات
         * الفشل بلا تقدّم في التأسيس، لا طول جلسة يدوية سليمة كثرت مقاطعها ووقفاتها، فكل مقطع مثبّت
         * يبدأ ميزانية مقطع جديد نظيفة.
         */
        public void resetForNextSegment() {
            starts = 0;
            transientRetries = 0;
        }

        public int starts() {
            return starts;
        }

        public int transientRetries() {
            return transientRetries;
        }

        /** هل يسمح الحدّ الكلي ببدء آخر أصلاً؟ */
        public boolean canStartMore() {
            return starts < MAX_TOTAL_STARTS;
        }
    }

    // ---------------------------------------------------------------
    // تحرير المعرّف بحسب الحالة
    // ---------------------------------------------------------------

    /** مرحلة محاولة المعرّف الجارية عند طلب تحريرها. */
    public enum AttemptPhase {
        /** لا معرّف موجوداً. */
        NONE,
        /** استعلام لغات مدعومة فقط، لم يبدأ استماع. */
        QUERYING_SUPPORT,
        /** بدأ الاستماع ولم تردّ الجاهزية بعد. */
        PREPARING,
        /** جاهز ويسمع فعلاً. */
        LISTENING,
        /** انتهى الكلام/طُلب الإيقاف والنتيجة منتظرة. */
        PROCESSING,
        /** وصل ردّ نهائي (نتيجة أو خطأ) من هذه المحاولة. */
        TERMINAL
    }

    /** فعل تحرير معرّف واحد عند التخلص منه نهائياً. */
    public enum ReleaseAction {
        NONE,
        /** destroy فقط: لا إلغاء لمعرّف انتهى/لم يستمع. */
        DESTROY_ONLY,
        /** cancel ثم destroy: إيقاف جلسة حية ثم تحريرها. */
        CANCEL_THEN_DESTROY
    }

    /**
     * فعل التحرير الصحيح: معرّف حي لم يردّ نهائياً يُلغى ثم يُدمَّر حتى تحرر الخدمة الميكروفون
     * فوراً؛ معرّف ردّ بنتيجة/خطأ أو كان استعلام دعم فقط يُدمَّر دون إلغاء، فإلغاء ما بعد الردّ
     * يعلّق بعض خدمات OEM ويترك جلستها مشغولة للضغطة التالية. في كل الحالات المعرّف المحرَّر لا
     * يُعاد استعماله أبداً؛ المحاولة التالية تنشئ معرّفاً جديداً دائماً.
     */
    public static ReleaseAction releaseAction(
            AttemptPhase phase, boolean terminalCallbackReceived) {
        if (phase == null || phase == AttemptPhase.NONE) {
            return ReleaseAction.NONE;
        }
        if (terminalCallbackReceived
                || phase == AttemptPhase.TERMINAL
                || phase == AttemptPhase.QUERYING_SUPPORT) {
            return ReleaseAction.DESTROY_ONLY;
        }
        return ReleaseAction.CANCEL_THEN_DESTROY;
    }

    // ---------------------------------------------------------------
    // اتصال فعلي وتشخيص خطأ الشبكة
    // ---------------------------------------------------------------

    /** حالة اتصال الجهاز كما يراها فحص الشبكة الفعلي. */
    public enum Connectivity {
        /** شبكة بقدرة إنترنت محققة فعلياً (VALIDATED). */
        ONLINE_VALIDATED,
        /** شبكة بقدرة إنترنت غير محققة (بوابة أسيرة مثلاً). */
        ONLINE_UNVALIDATED,
        /** لا شبكة نشطة أو لا قدرة إنترنت أصلاً. */
        OFFLINE,
        /** تعذر الفحص؛ لا يُبنى عليه حكم انقطاع. */
        UNKNOWN
    }

    /**
     * تصنيف اتصال من قراءات ConnectivityManager الخام: فشل الاستعلام نفسه UNKNOWN لا انقطاع، وغياب
     * شبكة نشطة أو قدرة إنترنت انقطاع حقيقي، والتحقق الفعلي وحده يثبت أن الإنترنت يعمل.
     */
    public static Connectivity classifyConnectivity(
            boolean hasActiveNetwork,
            boolean hasInternetCapability,
            boolean validated,
            boolean queryFailed) {
        if (queryFailed) return Connectivity.UNKNOWN;
        if (!hasActiveNetwork || !hasInternetCapability) {
            return Connectivity.OFFLINE;
        }
        return validated ? Connectivity.ONLINE_VALIDATED : Connectivity.ONLINE_UNVALIDATED;
    }

    /** تشخيص خطأ شبكة/خادم مقابل اتصال الجهاز الفعلي. */
    public enum NetworkDiagnosis {
        /** الخطأ ليس من عائلة الشبكة أصلاً. */
        NOT_NETWORK,
        /** انقطاع حقيقي عند المستخدم. */
        DEVICE_OFFLINE,
        /** الإنترنت محقق والخدمة لا تستجيب: عطل خدمة. */
        SERVICE_SIDE,
        /** اتصال غير محقق/غير معروف: لا حكم قاطع. */
        INDETERMINATE
    }

    /**
     * تشخيص خطأ: خطأ شبكة مع إنترنت محقق يعني خدمة التعرف نفسها لا تستجيب، فلا يصح أن تقول الرسالة
     * للمستخدم «تحقق من اتصالك»؛ ومع انقطاع مؤكد الرسالة صادقة.
     */
    public static NetworkDiagnosis diagnoseNetworkError(int errorCode, Connectivity connectivity) {
        if (!isNetworkishError(errorCode)) {
            return NetworkDiagnosis.NOT_NETWORK;
        }
        if (connectivity == Connectivity.OFFLINE) {
            return NetworkDiagnosis.DEVICE_OFFLINE;
        }
        if (connectivity == Connectivity.ONLINE_VALIDATED) {
            return NetworkDiagnosis.SERVICE_SIDE;
        }
        return NetworkDiagnosis.INDETERMINATE;
    }

    // ---------------------------------------------------------------
    // محركات التعرف المتاحة وترتيب تجربتها
    // ---------------------------------------------------------------

    /**
     * مرجع محرك تعرف واحد (خدمة RecognitionService على الجهاز). systemDefault يعني خدمة النظام
     * الافتراضية؛ حزمتها/صنفها قد يكونان معروفين من إعداد النظام أو null إن تعذرت قراءته فتُنشأ
     * بالطريقة الافتراضية.
     */
    public static final class EngineRef {
        public final String packageName;
        public final String className;
        public final boolean systemDefault;

        public EngineRef(String packageName, String className, boolean systemDefault) {
            this.packageName = emptyToNull(packageName);
            this.className = emptyToNull(className);
            this.systemDefault = systemDefault;
        }

        /** مفتاح هوية للمقارنة/إزالة التكرار. */
        public String key() {
            if (packageName == null || className == null) {
                return systemDefault ? "<system-default>" : "<unknown>";
            }
            return packageName + "/" + className;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof EngineRef && key().equals(((EngineRef) other).key());
        }

        @Override
        public int hashCode() {
            return key().hashCode();
        }

        @Override
        public String toString() {
            return key() + (systemDefault ? " (default)" : "");
        }

        private static String emptyToNull(String value) {
            return value == null || value.trim().isEmpty() ? null : value.trim();
        }
    }

    /**
     * ترتيب تجربة المحركات: الافتراضية أولاً دائماً، ثم المكتشفة على الجهاز بلا تكرار وبلا إعادة
     * الافتراضية نفسها بديلاً، مع تقديم بدائل Google (دعم عربي عبر الشبكة عادة) وبقاء ترتيب البقية
     * كما اكتُشفت. قائمة فارغة/غائبة تترك الافتراضية وحدها فلا ينكسر جهاز بلا بديل. الحدّ
     * MAX_ENGINES.
     */
    public static List<EngineRef> orderEngines(
            String defaultPackage, String defaultClass, List<EngineRef> discovered) {
        EngineRef fallbackDefault = new EngineRef(defaultPackage, defaultClass, true);
        List<EngineRef> alternates = new ArrayList<>();
        if (discovered != null) {
            for (EngineRef engine : discovered) {
                if (engine == null
                        || engine.packageName == null
                        || engine.className == null
                        || engine.equals(fallbackDefault)
                        || alternates.contains(engine)) {
                    continue;
                }
                alternates.add(new EngineRef(engine.packageName, engine.className, false));
            }
        }
        // ترتيب مستقر: Google أولاً بين البدائل فقط.
        Collections.sort(
                alternates,
                new java.util.Comparator<EngineRef>() {
                    @Override
                    public int compare(EngineRef a, EngineRef b) {
                        return alternatePriority(a) - alternatePriority(b);
                    }
                });
        List<EngineRef> ordered = new ArrayList<>();
        ordered.add(fallbackDefault);
        for (EngineRef engine : alternates) {
            if (ordered.size() >= MAX_ENGINES) break;
            ordered.add(engine);
        }
        return Collections.unmodifiableList(ordered);
    }

    private static int alternatePriority(EngineRef engine) {
        String pkg = engine.packageName;
        return pkg != null && pkg.startsWith("com.google.") ? 0 : 1;
    }

    /** هل يوجد محرك تالٍ بعد المؤشر الحالي؟ */
    public static boolean hasNextEngine(int index, int count) {
        return index >= 0 && index + 1 < count;
    }

    /** مؤشر المحرك التالي أو -1 عند آخر محرك (لا التفاف). */
    public static int nextEngineIndex(int index, int count) {
        return hasNextEngine(index, count) ? index + 1 : -1;
    }

    // ---------------------------------------------------------------
    // حارس أجيال الجلسة/المحاولة
    // ---------------------------------------------------------------

    /**
     * أجيال جلسة ومحاولة: بدء جلسة/محاولة يرفع جيله، وإبطال أيهما يجعل كل ردّ متأخر يحمل الجيل
     * القديم ميتاً. كل الطرق متزامنة فتصح من أي خيط (إلغاء/ تدمير من خارج الرئيسي وردود خدمة على
     * الرئيسي).
     */
    public static final class GenerationGuard {
        private int session;
        private int attempt;

        /** بدء جلسة جديدة؛ يرجع جيلها ويبطل محاولات قبلها. */
        public synchronized int beginSession() {
            attempt++;
            return ++session;
        }

        /** بدء محاولة/استعلام جديد داخل الجلسة؛ يرجع جيله. */
        public synchronized int beginAttempt() {
            return ++attempt;
        }

        /** إبطال ردود المحاولة الجارية (تبديل/نهاية/تحرير). */
        public synchronized void invalidateAttempt() {
            attempt++;
        }

        /** إبطال الجلسة ومحاولاتها (إلغاء/تدمير/إغلاق شاشة). */
        public synchronized void invalidateSession() {
            session++;
            attempt++;
        }

        public synchronized int session() {
            return session;
        }

        public synchronized int attempt() {
            return attempt;
        }

        /** هل الجيلان هما الجاريان فعلاً؟ */
        public synchronized boolean isCurrent(int sessionGen, int attemptGen) {
            return sessionGen == session && attemptGen == attempt;
        }

        /** هل جيل الجلسة هو الجاري (بغض النظر عن المحاولة)؟ */
        public synchronized boolean isSessionCurrent(int sessionGen) {
            return sessionGen == session;
        }
    }
}
