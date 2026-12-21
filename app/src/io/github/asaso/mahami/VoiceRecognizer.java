package io.github.asaso.mahami;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * محرك تعرف كلام داخل التطبيق (0.6.15، بدائل لغة 0.6.16، دورة حياة صارمة 0.6.17، ميكروفون يدوي
 * 0.6.18): غلاف حول SpeechRecognizer النظامي بلا نافذة منبثقة، حتى يبقى شريط الاستماع جزءاً من
 * واجهة التطبيق. التطبيق لا يسجّل صوتاً ولا يحفظه ولا يرسله بنفسه؛ الصوت يذهب لخدمة تعرف الجهاز
 * التي قد تعالجه على الجهاز أو عبر شبكتها بحسب الخدمة وحزم اللغة.
 *
 * <p>إصلاح 0.6.17 («اشتغل مرة بعد التثبيت ثم تعذّر التعرف بسبب الشبكة رغم الإنترنت، ولم ينفع الخروج
 * والرجوع»): - لا تفضيل offline افتراضياً ولا تُرسل إضافته أصلاً إلا بطلب صريح: مع غياب حزمة لغة
 * منزلة كانت خدمة سامسونج ترد بخطأ شبكة/خادم لا خطأ لغة، فلا تنطلق بدائل اللغة ويتكرر الفشل نفسه كل
 * ضغطة مهما خرج المستخدم ورجع. بدائل لغة 0.6.16 كاملة كما هي فوق ذلك. - معرّف SpeechRecognizer جديد
 * لكل محاولة جوهرية بلا استثناء، بما فيها بعد استعلام اللغات المدعومة (كان معرّف الاستعلام يُعاد
 * استعماله للمحاولة الأولى)، ولا يُعاد استعمال معرّف مشغول/عالق/منتهٍ أبداً. التحرير بحسب الحالة
 * (VoiceLifecycleLogic.releaseAction): إلغاء ثم تدمير لمعرّف حي، وتدمير فقط بعد ردّ نهائي أو
 * استعلام، وبعد كل نهاية جلسة/محاولة/إلغاء/تدمير. - أخطاء شبكة/انشغال/خادم العابرة تُعاد صامتاً
 * بفاصل قصير وحدّ واضح (VoiceLifecycleLogic.decideTransient) قبل أي رسالة: أولاً بمعرّف نظيف على
 * المحرك نفسه، ثم بمحرك تعرف بديل مكتشف على الجهاز إن وُجد، دون إعادة بعد بدء كلام/انتهائه/نص جزئي
 * حتى لا يتكرر كلام أو يضيع؛ الجزئي الظاهر يُنقذ كنهائي بدل فقدانه. - مهلة جاهزية لكل محاولة: خدمة
 * عالقة لا تردّ تُعامل كمشغولة وتدخل إعادة المحاولة بمعرّف نظيف بدل تجهيز لا ينتهي، ومهلة نتيجة بعد
 * الإيقاف/انتهاء الكلام. - فحص اتصال فعلي بصلاحية ACCESS_NETWORK_STATE الموجودة أصلاً (لا إذن جديد)
 * لتمييز انقطاع حقيقي عن عطل خدمة رغم إنترنت محقق، في قرار الإعادة ولرسالة الواجهة
 * (connectivityState/hasValidatedInternet). - محركات التعرف المكتشفة (خدمات RecognitionService)
 * مرتبة: الافتراضية أولاً ثم البدائل بلا تكرار؛ جهاز بلا بديل يعمل بالافتراضية وحدها كما قبل
 * تماماً. - أجيال جلسة/محاولة (GenerationGuard) تهمل كل ردّ متأخر بعد إلغاء/تدمير/تبديل،
 * وإلغاء/تدمير يلتقطان المعرّف والمؤقتات الحالية بعينها فلا يدمّرا جلسة بدأت بعدهما من خيط آخر.
 *
 * <p>ميكروفون يدوي 0.6.18 فوق ذلك كله: - الجلسة تبدأ بضغط المستخدم ولا تنتهي بصمت قصير أو طويل:
 * مهلات صمت الخدمة تُطلب قصوى (عشر دقائق تلميحاً قد تقصّه/تتجاهله الخدمة)، وإن أنهت الخدمة مقطعاً
 * رغم ذلك (نتائج، مهلة صمت، لا مطابقة، بعد كلام أو صمت) أُعيد الاستماع تلقائياً في الخلفية بمعرّف
 * جديد وجُمعت المقاطع الجزئية والنهائية في نص واحد (SegmentCollector) بلا تكرار وبلا فقدان.
 * onEndOfSpeech ونتيجة مقطع ليستا نهاية جلسة أبداً. - النهاية وحدها: stop اليدوي (onFinal بالمجمّع
 * بعد انتظار نتيجة أخيرة قصير آمن)، أو cancel/destroy صامتاً بلا final، أو حدّ أمان صمت تام نحو
 * دقيقتين منذ آخر نشاط صوتي/جزئي متغيّر/لمس شريط (noteUserActivity) مع onSilenceCountdown مرئي في
 * آخر نحو 15 ثانية يلغيه كلام أو لمس. خطأ غير صمت مستنفد الإعادات (شبكة/لغة/إذن/خدمة) يبقى نهاية
 * onError أو إنقاذ مجمّع كما في 0.6.17، وبدائل لغة التأسيس وإعادات الشبكة العابرة قبل الكلام كما
 * هي؛ بعد تأسس الجلسة تُثبَّت الجزئيات قبل أي إعادة فلا يكررها/يضيّعها إعادة الاستماع. - تجميع ما
 * بعد الوقفة 0.6.20: خدمة تُبقي المحاولة نفسها مفتوحة عبر الصمت ثم تبدأ فرضية جديدة كانت تستبدل
 * كلام ما قبل الوقفة لأن حدّ المقطع لم يصل بنتيجة/خطأ. انتهاء الكلام وبدء كلام ثانٍ وجزئي بعد
 * انتهاء الكلام حدود مقطع صريحة في المجمّع، وإعادة الضبط الصامتة تُكشف بفجوة زمنية وجزئي منفصل، وأي
 * إعادة استماع تثبّت الحي قبلها؛ فيُلحق كل مقطع بالمجمّع السابق حتى الإيقاف اليدوي.
 *
 * <p>عقد الاستعمال: - المستدعي يطلب إذن RECORD_AUDIO قبل start؛ الغلاف يتحقق ويبلّغ PERMISSION بدل
 * بدء يفشل غامضاً. - كل الطرق آمنة من أي خيط؛ عمل المعرّف والـ callbacks على الخيط الرئيسي دائماً
 * كما يشترط SpeechRecognizer. إلغاء/تدمير من الرئيسي يحرران فوراً قبل أي بدء تالٍ. - جلسة واحدة في
 * كل مرة: start أثناء جلسة حية يرجع false دون callbacks (ضغط مزدوج لا خطأ). - onPreparing عند تجهيز
 * التأسيس وتبديل بديل لغة/ إعادة عابرة قبل تأسس الجلسة فقط؛ إعادة مقطع بعد تأسسها خلفية صامتة لا
 * تُظهر تجهيزاً ولا تصفّر مؤقت الواجهة، بل onWaitingForSpeech عند انتظار إكمال الكلام. onReady عند
 * جاهزية فعلية، وقد يتكرر كل مقطع أعيد استماعه؛ لا يلغي وحده حالة الانتظار، يلغيها كلام/جزئي متغيّر
 * تالٍ. مؤقت الجلسة يبدأ عند أول onReady ويستمر عبر المقاطع والوقفات. - onPartial يحمل دائماً النص
 * المجمّع الكامل حتى الآن لا مقطعاً وحده، ويستبدل سابقه. onFinal مرة واحدة عند إنهاء يدوي/حدّ أمان
 * فقط (أو إنقاذ مجمّع عند خطأ مستنفد كما قبل)، لا عند نتيجة مقطع أبداً. - نهاية الجلسة واحدة:
 * onFinal، أو onError، أو إلغاء صامت بـ cancel/destroy (لا callbacks بعدهما أبداً، ولا مسح عدّ
 * تنازلي عندهما: الواجهة تصفّر شريطها). - onEnd معالجة إيقاف يدوي فقط، يتبعها onFinal غالباً خلال
 * انتظار قصير. إيقاف قبل جاهزية/أثناء فجوة إعادة مقطع ينهي فوراً بـ onFinal للمجمّع الحالي أو
 * فارغاً. - onSilenceCountdown ثوانٍ موجبة في آخر نحو 15 ثانية صمت تام، وصفر مرة واحدة لمسح التحذير
 * عند نشاط/ لمس/إنهاء نهائي/خطأ إن كان ظاهراً. - destroy عند إغلاق الشاشة/تفكيك الشريط (onPause في
 * BaseActivity يفعلها) ولا يبلّغ شيئاً؛ start بعده يرجع false مع onError UNAVAILABLE. أنشئ غلافاً
 * جديداً بعدها.
 */
public final class VoiceRecognizer {

    /** callbacks الجلسة؛ كلها على الخيط الرئيسي. */
    public interface Listener {
        /**
         * جارٍ التجهيز قبل تأسس الجلسة: استعلام لغات، تبديل بديل لغة، أو إعادة عابرة صامتة قبل أي
         * جاهزية/كلام. اعرض «جارٍ التجهيز» ولا تبدأ مؤقت/موجة سماع حتى onReady. إعادة مقطع بعد تأسس
         * الجلسة خلفية ولا تصل هنا أبداً (انظر onWaitingForSpeech) حتى لا يصفّر مؤقت الجلسة أو يرفّ
         * الشريط عند كل وقفة. اختياري.
         */
        default void onPreparing() {}

        /**
         * لغة المحاولة التي صارت جاهزة فعلاً (وسم مطبَّع، أو null إن بدأت بلا تحديد). مباشرة قبل
         * onReady. اختياري.
         */
        default void onListeningLanguage(String languageTag) {}

        /**
         * الخدمة جاهزة وتسمع فعلاً. أول مرة تبدأ مؤقت الجلسة/الموجة، وقد تتكرر عند جاهزية كل مقطع
         * أعيد استماعه بعد وقفة دون تصفير المؤقت، ولا تلغي وحدها عرض الانتظار (onWaitingForSpeech):
         * يلغيه كلام/جزئي متغيّر تالٍ.
         */
        default void onReady() {}

        /**
         * نص مجمّع كامل حتى الآن (مقاطع مثبّتة + جزئي المقطع الجاري) يستبدل سابقه كله، لا مقطع وحده
         * يُلحق بما قبله. يصل أيضاً عند تثبيت مقطع أنهته الخدمة إن غيّر المجمّع، قبل انتظار
         * الإكمال.
         */
        default void onPartial(String text) {}

        /**
         * نص مجمّع نهائي واحد ينهي الجلسة: إيقاف يدوي أو حدّ أمان صمت تام (ولو فارغاً إن لم يُسمع
         * كلام)، أو إنقاذ مجمّع عند خطأ مستنفد لا يلغي كلاماً تشكّل. لا يصل عند نتيجة مقطع/وقفة
         * أبداً.
         */
        default void onFinal(String text) {}

        /**
         * صمت/انتظار إكمال كلام داخل جلسة يدوية حية: انتهى كلام مقطع أو أنهته الخدمة بنتيجة/مهلة
         * صمت/لا مطابقة أو فشل مؤسس يُعاد خلفياً، والميكروفون سيستمع/يستمع لإكمال الكلام دون إنهاء
         * الجلسة. مرة واحدة لكل نوبة انتظار؛ تنتهي النوبة بكلام/ جزئي متغيّر، لا بـ onReady وحده.
         * اعرض «بانتظار إكمال الكلام» مع إبقاء النص والمؤقت. اختياري.
         */
        default void onWaitingForSpeech() {}

        /**
         * عدّ تنازلي حدّ أمان الصمت التام: ثوانٍ موجبة (نحو 15..1) في آخر نافذة التحذير فقط، وصفر
         * مرة واحدة لمسح التحذير عند نشاط صوتي/جزئي متغيّر/لمس شريط (noteUserActivity)/إنهاء نهائي
         * أو خطأ إن كان تحذير ظاهراً. لا صفر عند cancel/destroy (لا callbacks بعدهما). اختياري.
         */
        default void onSilenceCountdown(int secondsRemaining) {}

        /** مستوى موجة منعم 0..1 لعرض الشريط. */
        default void onRms(float level) {}

        /**
         * خطأ ينهي الجلسة بعد استنفاد البدائل/الإعادات الصامتة: رمز الخدمة الخام ونوعه المصنف
         * لرسالة مترجمة. خطأ شبكة مع hasValidatedInternet يعني عطل خدمة لا انقطاع مستخدم (انظر
         * وثيقة الصنف).
         */
        default void onError(int errorCode, SpeechInputLogic.ErrorKind kind) {}

        /**
         * إيقاف يدوي قيد المعالجة: طُلبت نتيجة المقطع الجاري الأخيرة ويتبعها onFinal بالمجمّع خلال
         * انتظار قصير آمن. لا يصل عند انتهاء كلام مقطع أو وقفة؛ تلك onWaitingForSpeech. اختياري.
         */
        default void onEnd() {}
    }

    /**
     * مستوى موجة يعدّ نشاطاً صوتياً يصفّر عدّاد الصمت: كلام مسموع فعلاً لا ضجيج خلفية خافت تبلّغه
     * الخدمة باستمرار أثناء الصمت فلا يبلغ حدّ الأمان أبداً.
     */
    private static final float SILENCE_ACTIVITY_RMS_LEVEL = 0.35f;

    /**
     * مهلة استعلام اللغات المدعومة: قصيرة عمداً، فالاستعلام تحسين اختيار لا شرط بدء؛ عند انتهائها
     * نبدأ بالبدائل ونُهمل رداً متأخراً بجيل الاستعلام.
     */
    private static final long SUPPORT_QUERY_TIMEOUT_MS = 600L;

    /** فاصل تبديل بديل اللغة حتى تحرر خدمة الجهاز الجلسة السابقة فلا يصطدم البديل بخطأ «مشغول». */
    private static final long LANGUAGE_RETRY_DELAY_MS = 120L;

    private final Context appContext;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private final VoiceLifecycleLogic.GenerationGuard guard =
            new VoiceLifecycleLogic.GenerationGuard();

    // حالة تُلمس من أي خيط في الطرق العامة: تحت lock،
    // وvolatile لقراءات isListening/isActive السريعة.
    private volatile SpeechInputLogic.BarState state = SpeechInputLogic.BarState.IDLE;
    private volatile boolean destroyed;
    private volatile boolean attemptReady;
    private volatile boolean preparing;

    // ما يلي على الخيط الرئيسي أساساً، والتقاطه في
    // cancel/destroy تحت lock بعينه حتى لا يمسّ جلسة تالية.
    private SpeechRecognizer recognizer;
    private VoiceLifecycleLogic.AttemptPhase phase = VoiceLifecycleLogic.AttemptPhase.NONE;
    private boolean terminalReceived;
    private volatile SpeechInputLogic.FallbackSession fallback;
    private String requestedTag;
    private String deviceTag;
    private boolean preferOffline;
    // نص الجلسة اليدوية المجمّع عبر كل مقاطعها (0.6.18).
    private final SpeechInputLogic.SegmentCollector collector =
            new SpeechInputLogic.SegmentCollector();
    // عدّاد صمت تام لحدّ الأمان والعدّ التنازلي (0.6.18).
    private final VoiceLifecycleLogic.SilenceSafety silenceSafety =
            new VoiceLifecycleLogic.SilenceSafety();
    private boolean speechActivity;
    // بدأ كلام في المحاولة الجارية مرة على الأقل؛ بدء
    // ثانٍ داخلها حدّ مقطع جديد بعد وقفة (0.6.20).
    private boolean speechBegunInAttempt;
    private boolean endOfSpeechSeen;
    private boolean stopRequested;
    // تأسست الجلسة بجاهزية فعلية مرة على الأقل.
    private boolean everReady;
    // نوبة انتظار إكمال كلام مبلغة ولم يقطعها كلام بعد.
    private boolean waitingForSpeech;
    // آخر عدّ تنازلي موجب مبلغ؛ صفر يعني لا تحذير ظاهراً.
    private int lastCountdownSent;
    // إعادات متتالية بلا تقدّم بعد التأسس/قبل جاهزية مقطع.
    private int restartFailures;
    private float rmsLevel;
    private List<VoiceLifecycleLogic.EngineRef> engines;
    private int engineIndex;
    private VoiceLifecycleLogic.RetryBudget budget = new VoiceLifecycleLogic.RetryBudget();
    private Runnable resultTimeout;
    private Runnable supportTimeout;
    private Runnable retryDelay;
    private Runnable readyTimeout;
    private Runnable silenceTick;

    public VoiceRecognizer(Context context, Listener listener) {
        this.appContext = context == null ? null : context.getApplicationContext();
        this.listener = listener == null ? new Listener() {} : listener;
    }

    /** هل توجد خدمة تعرف افتراضية على الجهاز؟ */
    public static boolean isAvailable(Context context) {
        if (context == null) return false;
        try {
            return SpeechRecognizer.isRecognitionAvailable(context);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * هل يوجد أي محرك تعرف قابل للتجربة، افتراضياً كان أو بديلاً مكتشفاً؟ فحص الواجهة قبل فتح
     * الشريط يجب أن يستعمل هذا لا isAvailable وحده، فقد توجد خدمة بديلة بلا افتراضية معيّنة وتعمل
     * بمكوّن صريح.
     */
    public static boolean hasRecognitionEngine(Context context) {
        if (context == null) return false;
        return isAvailable(context) || !discoveredEngines(context).isEmpty();
    }

    /**
     * محركات التعرف بترتيب تجربتها (افتراضية ثم بدائل بلا تكرار) لتشخيص/اختيار إعدادات مستقبلي.
     * القائمة فيها الافتراضية دائماً ولو لم توجد خدمة فعلاً؛ وجود بديل يعني حجماً أكبر من واحد.
     */
    public static List<VoiceLifecycleLogic.EngineRef> availableEngines(Context context) {
        if (context == null) {
            return VoiceLifecycleLogic.orderEngines(null, null, null);
        }
        ComponentName def = defaultEngineComponent(context);
        return VoiceLifecycleLogic.orderEngines(
                def == null ? null : def.getPackageName(),
                def == null ? null : def.getClassName(),
                discoveredEngines(context));
    }

    /**
     * حالة اتصال الجهاز الفعلية بصلاحية ACCESS_NETWORK_ STATE الموجودة في المانيفست أصلاً؛ تعذر
     * الفحص UNKNOWN لا انقطاع مفترض.
     */
    public static VoiceLifecycleLogic.Connectivity connectivityState(Context context) {
        if (context == null) {
            return VoiceLifecycleLogic.Connectivity.UNKNOWN;
        }
        try {
            ConnectivityManager cm =
                    (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return VoiceLifecycleLogic.Connectivity.UNKNOWN;
            }
            Network network = cm.getActiveNetwork();
            if (network == null) {
                return VoiceLifecycleLogic.classifyConnectivity(false, false, false, false);
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null) {
                return VoiceLifecycleLogic.classifyConnectivity(true, false, false, false);
            }
            return VoiceLifecycleLogic.classifyConnectivity(
                    true,
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                    false);
        } catch (RuntimeException e) {
            return VoiceLifecycleLogic.Connectivity.UNKNOWN;
        }
    }

    /**
     * هل الإنترنت محقق فعلياً الآن؟ خطأ شبكة من الخدمة مع true عطل خدمة، فلا تقل الرسالة «تحقق من
     * اتصالك».
     */
    public static boolean hasValidatedInternet(Context context) {
        return connectivityState(context) == VoiceLifecycleLogic.Connectivity.ONLINE_VALIDATED;
    }

    /**
     * بدء جلسة بلغة واجهة، بلا تفضيل offline افتراضياً (0.6.17) وبدائل لغة صامتة عند خطأ 12/13
     * وإعادات عابرة عند شبكة/انشغال/خادم. true إن قُبل البدء.
     */
    public boolean start(String localeTag) {
        return start(localeTag, VoiceLifecycleLogic.DEFAULT_PREFER_OFFLINE);
    }

    /** بدء جلسة مع اختيار تفضيل offline صراحة فقط. */
    public boolean start(String localeTag, boolean preferOffline) {
        return startInternal(SpeechInputLogic.localeTag(localeTag), null, preferOffline);
    }

    /**
     * بدء ببدائل لغة كاملة (0.6.16) وبلا تفضيل offline افتراضياً (0.6.17): requestedTag لغة مطلوبة
     * يدوياً أو واجهة (null/فارغ تلقائي)، وdeviceTag وسم نظام الجهاز. ترتيب المحاولات في
     * SpeechInputLogic .attemptPlan، ودورة الحياة/الإعادات العابرة هنا.
     */
    public boolean startWithLanguageFallback(String requestedTag, String deviceTag) {
        return startWithLanguageFallback(
                requestedTag, deviceTag, VoiceLifecycleLogic.DEFAULT_PREFER_OFFLINE);
    }

    /**
     * بدء ببدائل لغة مع تفضيل offline صريح: للمحاولة الأولى فقط ثم نفس الوسم عبر الشبكة (خطة
     * 0.6.16). لا يُستعمل افتراضياً؛ لغياب حزمة منزلة قد يردّ بخطأ شبكة بدل لغة على بعض الخدمات.
     */
    public boolean startWithLanguageFallback(
            String requestedTag, String deviceTag, boolean preferOffline) {
        return startInternal(requestedTag, deviceTag, preferOffline);
    }

    private boolean startInternal(
            final String requested, final String device, final boolean offline) {
        final int gen;
        synchronized (lock) {
            if (destroyed) {
                gen = -1;
            } else if (SpeechInputLogic.isActive(state)) {
                return false;
            } else {
                // احجز الحالة فوراً حتى لا يسبق ضغط ثانٍ
                // التنفيذ المؤجل. LISTENING حجز جلسة لا
                // ادعاء سماع؛ السماع الفعلي onReady وحده.
                state = SpeechInputLogic.BarState.LISTENING;
                preparing = true;
                attemptReady = false;
                gen = guard.beginSession();
            }
        }
        if (gen < 0) {
            postError(SpeechInputLogic.ERROR_SERVICE_UNAVAILABLE);
            return false;
        }
        runOnMain(
                new Runnable() {
                    @Override
                    public void run() {
                        startOnMain(gen, requested, device, offline);
                    }
                });
        return true;
    }

    /**
     * إيقاف يدوي للجلسة (0.6.18): ينهي الاستماع ويرسل onFinal بالنص المجمّع الكامل الحالي. إن كان
     * مقطع جارٍ يسمع/يعالج انتظر نتيجة أخيرة انتظاراً قصيراً آمناً (STOP_RESULT_WAIT_MS) لالتقاط
     * تصحيح نهائيه، وعند انتهائه أو خطأ مقطع سلّم المجمّع بما فيه الجزئي الحي دون تعليق. إيقاف
     * أثناء تجهيز تأسيس أو فجوة إعادة مقطع يلغي الانتظار/الإعادة وينهي فوراً بـ onFinal للمجمّع أو
     * فارغاً. بلا جلسة استماع أو إيقاف مكرر أثناء المعالجة: لا شيء. قصد إيقاف صريح لا يعيد الاستماع
     * بعده أبداً مهما ردّت الخدمة.
     */
    public void stop() {
        final int gen;
        synchronized (lock) {
            if (state != SpeechInputLogic.BarState.LISTENING) {
                return;
            }
            state = SpeechInputLogic.BarState.PROCESSING;
            gen = guard.session();
        }
        runOnMain(
                new Runnable() {
                    @Override
                    public void run() {
                        if (!isCurrent(gen)) return;
                        stopRequested = true;
                        waitingForSpeech = false;
                        disarmSilenceTick();
                        silenceSafety.stop();
                        clearCountdown();
                        if (!isCurrent(gen)) return;
                        if (recognizer == null
                                || phase == VoiceLifecycleLogic.AttemptPhase.TERMINAL
                                || (!attemptReady && !endOfSpeechSeen)) {
                            finishWithFinal(gen, collector.commitLivePartial());
                            return;
                        }
                        phase = VoiceLifecycleLogic.AttemptPhase.PROCESSING;
                        disarmReadyTimeout();
                        disarmRetryDelay();
                        armResultTimeout(
                                gen,
                                guard.attempt(),
                                VoiceLifecycleLogic.STOP_RESULT_WAIT_MS,
                                true);
                        listener.onEnd();
                        if (!isCurrent(gen) || recognizer == null) return;
                        // مقطع يعالج أصلاً بعد انتهاء كلامه: لا
                        // إيقاف ثانٍ قد يخطئه بعض الخدمات، ننتظر
                        // نتيجته ضمن مهلة الإيقاف القصيرة وحدها.
                        if (endOfSpeechSeen) return;
                        try {
                            recognizer.stopListening();
                        } catch (RuntimeException e) {
                            finishWithFinal(gen, collector.commitLivePartial());
                        }
                    }
                });
    }

    /**
     * نشاط مستخدم على الشريط (لمس) أثناء جلسة حية: يصفّر عدّاد صمت حدّ الأمان ويمسح عدّاً تنازلياً
     * ظاهراً بـ onSilenceCountdown(0)، فلا تنتهي جلسة ينتبه لها المستخدم صمتاً. لا يغيّر حالة
     * انتظار إكمال الكلام ولا النص، وبلا جلسة استماع لا أثر له ولا callbacks. آمن من أي خيط؛ أثره
     * على الرئيسي.
     */
    public void noteUserActivity() {
        runOnMain(
                new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed || state != SpeechInputLogic.BarState.LISTENING) {
                            return;
                        }
                        noteSilenceActivity();
                    }
                });
    }

    /**
     * إلغاء الجلسة فوراً دون callbacks ودون نص جديد، مع تحرير المعرّف الحالي بعينه بحسب حالته
     * وإلغاء كل مؤقتات الجلسة. يعمل ولو خاملاً (بقايا معرّف تُحرَّر دائماً) ويبقى الغلاف صالحاً
     * لجلسة جديدة بعدها.
     */
    public void cancel() {
        terminate(false);
    }

    /**
     * تحرير كل الموارد نهائياً (إغلاق شاشة/onPause): إلغاء صامت وتحرير المعرّف الحالي بعينه.
     * idempotent.
     */
    public void destroy() {
        terminate(true);
    }

    /** مرادف destroy لمن يفضّل اسم التحرير. */
    public void release() {
        destroy();
    }

    private void terminate(boolean destroyWrapper) {
        final TakenRecognizer taken;
        final List<Runnable> timeouts;
        final SpeechInputLogic.FallbackSession capturedFallback;
        synchronized (lock) {
            if (destroyWrapper) {
                if (destroyed && recognizer == null) return;
                destroyed = true;
            }
            state = SpeechInputLogic.BarState.IDLE;
            preparing = false;
            attemptReady = false;
            guard.invalidateSession();
            taken = takeRecognizerLocked();
            timeouts = takeTimeoutsLocked();
            capturedFallback = fallback;
            fallback = null;
        }
        for (Runnable timeout : timeouts) {
            mainHandler.removeCallbacks(timeout);
        }
        runOnMain(
                new Runnable() {
                    @Override
                    public void run() {
                        // إلغاء/تدمير صامت: عدّاد صمت وانتظار وعدّ
                        // تنازلي تنطفئ بلا callbacks، والواجهة
                        // تصفّر شريطها بنفسها عند إغلاقه.
                        silenceSafety.stop();
                        waitingForSpeech = false;
                        lastCountdownSent = 0;
                        if (capturedFallback != null) {
                            capturedFallback.cancel();
                        }
                        releaseTaken(taken);
                    }
                });
    }

    /** هل الخدمة تسمع فعلاً الآن (بعد onReady فقط)؟ */
    public boolean isListening() {
        return state == SpeechInputLogic.BarState.LISTENING && attemptReady;
    }

    /** هل الجلسة في تجهيز/تبديل/إعادة قبل جاهزية فعلية؟ */
    public boolean isPreparing() {
        return preparing && SpeechInputLogic.isActive(state);
    }

    /** هل توجد جلسة حية (تجهيز أو استماع أو معالجة)؟ */
    public boolean isActive() {
        return SpeechInputLogic.isActive(state);
    }

    /** حالة الشريط المنطقية الحالية لهذا المحرك. */
    public SpeechInputLogic.BarState state() {
        return state;
    }

    /** وسم لغة المحاولة الجارية أو null بلا تحديد/جلسة. */
    public String currentLanguageTag() {
        SpeechInputLogic.FallbackSession session = fallback;
        return session == null || !isActive() ? null : session.currentAttempt().languageTag;
    }

    /** محرك التعرف الجاري في الجلسة أو null بلا جلسة. */
    public VoiceLifecycleLogic.EngineRef currentEngine() {
        synchronized (lock) {
            if (engines == null || engines.isEmpty() || !isActive()) {
                return null;
            }
            return engines.get(Math.min(engineIndex, engines.size() - 1));
        }
    }

    // -----------------------------------------------------------
    // التنفيذ على الخيط الرئيسي
    // -----------------------------------------------------------

    private void startOnMain(int gen, String requested, String device, boolean offline) {
        if (!isCurrent(gen)) return;
        // بقايا أي جلسة سابقة تُحرَّر قبل أي شيء، فلا يرث
        // بدء جديد معرّفاً مشغولاً/عالقاً من ضغطة سابقة.
        disarmAllTimeouts();
        releaseCurrentRecognizer();
        if (appContext == null || !hasRecognitionEngine(appContext)) {
            finishWithError(gen, SpeechInputLogic.ERROR_SERVICE_UNAVAILABLE);
            return;
        }
        if (appContext.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            finishWithError(gen, SpeechInputLogic.ERROR_INSUFFICIENT_PERMISSIONS);
            return;
        }
        requestedTag = requested;
        deviceTag = device;
        preferOffline = offline;
        fallback = null;
        collector.reset();
        speechActivity = false;
        speechBegunInAttempt = false;
        endOfSpeechSeen = false;
        stopRequested = false;
        everReady = false;
        waitingForSpeech = false;
        lastCountdownSent = 0;
        restartFailures = 0;
        rmsLevel = 0f;
        attemptReady = false;
        preparing = true;
        engines = availableEngines(appContext);
        engineIndex = 0;
        budget = new VoiceLifecycleLogic.RetryBudget();
        // عدّاد صمت الأمان من ضغطة البدء، ويتصفّر عند
        // أول جاهزية فعلية فلا يحسب زمن تجهيز التأسيس
        // صمتاً على المستخدم، ثم يتراكم عبر كل المقاطع.
        silenceSafety.start(nowMs());
        listener.onPreparing();
        if (!isCurrent(gen)) return;
        armSilenceTick(gen);
        querySupportedLanguages(gen);
    }

    /**
     * استعلام لغات مدعومة بمهلة قصيرة ثم محاولات بأقرب مطابقة أو بسلسلة البدائل. لا يعلّق البدء
     * أبداً، ومعرّف الاستعلام يُحرَّر دائماً ولا يُعاد استعماله للاستماع (0.6.17).
     */
    private void querySupportedLanguages(int gen) {
        if (Build.VERSION.SDK_INT >= 31) {
            querySupportedApi31(gen);
        } else {
            querySupportedLegacy(gen);
        }
    }

    /**
     * API 31+: checkRecognitionSupport على معرّف مخصص للاستعلام وحده يُدمَّر بعده، والمحاولة الأولى
     * بمعرّف جديد نظيف. القائمة لغات منصبة على الجهاز + شبكة؛ القابلة للتنزيل غير المنصبة لا
     * تُقدَّم. كل مراجع API 31 داخل هذه الطريقة المستدعاة بشرط SDK_INT.
     */
    private void querySupportedApi31(final int gen) {
        releaseCurrentRecognizer();
        SpeechRecognizer created = createRecognizer(engines.get(engineIndex));
        if (created == null) {
            // إنشاء الافتراضية فشل: المحاولات نفسها تجرب
            // البدائل بمكوّن صريح في startAttempt.
            proceedToAttempts(gen, null);
            return;
        }
        budget.recordStart();
        synchronized (lock) {
            recognizer = created;
            phase = VoiceLifecycleLogic.AttemptPhase.QUERYING_SUPPORT;
            terminalReceived = false;
        }
        final int queryGen = guard.beginAttempt();
        armSupportTimeout(gen, queryGen);
        try {
            created.checkRecognitionSupport(
                    buildIntent(firstChainTag(), preferOffline, false),
                    new Executor() {
                        @Override
                        public void execute(Runnable r) {
                            mainHandler.post(r);
                        }
                    },
                    new RecognitionSupportCallback() {
                        @Override
                        public void onSupportResult(RecognitionSupport support) {
                            if (!isCurrentAttempt(gen, queryGen) || fallback != null) {
                                return;
                            }
                            disarmSupportTimeout();
                            List<String> languages = new ArrayList<>();
                            if (support != null) {
                                addAllSafe(languages, support.getInstalledOnDeviceLanguages());
                                addAllSafe(languages, support.getOnlineLanguages());
                            }
                            releaseCurrentRecognizer();
                            proceedToAttempts(gen, languages);
                        }

                        @Override
                        public void onError(int error) {
                            if (!isCurrentAttempt(gen, queryGen) || fallback != null) {
                                return;
                            }
                            disarmSupportTimeout();
                            releaseCurrentRecognizer();
                            proceedToAttempts(gen, null);
                        }
                    });
        } catch (RuntimeException e) {
            if (!isCurrent(gen)) return;
            disarmSupportTimeout();
            releaseCurrentRecognizer();
            proceedToAttempts(gen, null);
        }
    }

    /**
     * قبل API 31: بث ACTION_GET_LANGUAGE_DETAILS القديم. لا ردّ/لا مستقبل/مهلة = سلسلة بدائل وحدها؛
     * الردّ المتأخر بعد المهلة يموت بجيل الاستعلام.
     */
    private void querySupportedLegacy(final int gen) {
        Intent intent = new Intent(RecognizerIntent.ACTION_GET_LANGUAGE_DETAILS);
        String first = firstChainTag();
        if (first != null) {
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, first);
        }
        final int queryGen = guard.beginAttempt();
        armSupportTimeout(gen, queryGen);
        BroadcastReceiver receiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent result) {
                        if (!isCurrentAttempt(gen, queryGen) || fallback != null) {
                            return;
                        }
                        disarmSupportTimeout();
                        List<String> languages = null;
                        try {
                            Bundle extras = getResultExtras(true);
                            if (extras != null) {
                                languages =
                                        extras.getStringArrayList(
                                                RecognizerIntent.EXTRA_SUPPORTED_LANGUAGES);
                            }
                        } catch (RuntimeException ignored) {
                            languages = null;
                        }
                        proceedToAttempts(gen, languages);
                    }
                };
        try {
            appContext.sendOrderedBroadcast(
                    intent, null, receiver, mainHandler, Activity.RESULT_OK, null, null);
        } catch (RuntimeException e) {
            if (!isCurrent(gen)) return;
            disarmSupportTimeout();
            proceedToAttempts(gen, null);
        }
    }

    private static void addAllSafe(List<String> out, List<String> in) {
        if (in != null) out.addAll(in);
    }

    /** أول وسم في سلسلة البدائل لاستعلام الدعم (قد يكون null). */
    private String firstChainTag() {
        List<String> chain = SpeechInputLogic.languageFallbackChain(requestedTag, deviceTag);
        return chain.isEmpty() ? null : chain.get(0);
    }

    /** بناء خطة المحاولات وبدء أولها مرة واحدة فقط. */
    private void proceedToAttempts(int gen, List<String> supportedLanguages) {
        if (!isCurrent(gen) || fallback != null) return;
        fallback =
                new SpeechInputLogic.FallbackSession(
                        SpeechInputLogic.attemptPlan(
                                requestedTag, deviceTag, preferOffline, supportedLanguages));
        startAttempt(gen);
    }

    /**
     * بدء محاولة واحدة بمعرّف جديد نظيف دائماً على المحرك الحالي؛ فشل إنشاء/بدء محرك ينتقل فوراً
     * للبديل التالي إن وُجد، واستنفاد المحركات وحده UNAVAILABLE. وسم null يحذف إضافتي اللغة فتختار
     * الخدمة لغتها.
     */
    private void startAttempt(int gen) {
        while (isCurrent(gen) && fallback != null) {
            if (!budget.canStartMore()) {
                finishWithError(gen, SpeechInputLogic.ERROR_RECOGNIZER_BUSY);
                return;
            }
            releaseCurrentRecognizer();
            SpeechInputLogic.Attempt attempt = fallback.currentAttempt();
            attemptReady = false;
            preparing = true;
            speechActivity = false;
            speechBegunInAttempt = false;
            endOfSpeechSeen = false;
            stopRequested = false;
            rmsLevel = 0f;
            SpeechRecognizer created = createRecognizer(engines.get(engineIndex));
            if (created == null) {
                if (advanceEngine()) continue;
                finishWithError(gen, SpeechInputLogic.ERROR_SERVICE_UNAVAILABLE);
                return;
            }
            budget.recordStart();
            final int attemptGen = guard.beginAttempt();
            synchronized (lock) {
                recognizer = created;
                phase = VoiceLifecycleLogic.AttemptPhase.PREPARING;
                terminalReceived = false;
            }
            created.setRecognitionListener(new SessionListener(gen, attemptGen));
            try {
                created.startListening(
                        buildIntent(attempt.languageTag, attempt.preferOffline, true));
            } catch (RuntimeException e) {
                // لم يبدأ استماع فعلياً: تدمير فقط بلا إلغاء.
                synchronized (lock) {
                    terminalReceived = true;
                    phase = VoiceLifecycleLogic.AttemptPhase.TERMINAL;
                }
                releaseCurrentRecognizer();
                if (advanceEngine()) continue;
                finishWithError(gen, SpeechInputLogic.ERROR_SERVICE_UNAVAILABLE);
                return;
            }
            armReadyTimeout(gen, attemptGen);
            return;
        }
    }

    /** الانتقال لمحرك بديل تالٍ؛ false عند آخر محرك. */
    private boolean advanceEngine() {
        int next =
                VoiceLifecycleLogic.nextEngineIndex(
                        engineIndex, engines == null ? 0 : engines.size());
        if (next < 0) return false;
        engineIndex = next;
        return true;
    }

    /**
     * إنشاء معرّف لمحرك: الافتراضية بمكوّنها الصريح إن عُرف وإلا بالطريقة الافتراضية، والبديل
     * بمكوّنه الصريح دائماً. فشل مكوّن افتراضي صريح قديم يجرّب الإنشاء الافتراضي قبل عدّ المحرك
     * ميتاً.
     */
    private SpeechRecognizer createRecognizer(VoiceLifecycleLogic.EngineRef engine) {
        if (appContext == null || engine == null) return null;
        try {
            if (engine.packageName != null && engine.className != null) {
                return SpeechRecognizer.createSpeechRecognizer(
                        appContext, new ComponentName(engine.packageName, engine.className));
            }
            return SpeechRecognizer.createSpeechRecognizer(appContext);
        } catch (RuntimeException e) {
            if (!engine.systemDefault) return null;
            try {
                return SpeechRecognizer.createSpeechRecognizer(appContext);
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }

    /** مكوّن خدمة التعرف الافتراضية من إعداد النظام أو null. */
    private static ComponentName defaultEngineComponent(Context context) {
        try {
            // مفتاح الإعداد حرفياً: ثابت Settings.Secure
            // المقابل مخفي من android.jar العام، وقراءة
            // الإعداد نفسه مسموحة بلا إذن.
            String setting =
                    Settings.Secure.getString(
                            context.getContentResolver(), "voice_recognition_service");
            return setting == null ? null : ComponentName.unflattenFromString(setting);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * خدمات RecognitionService المكتشفة المفعّلة المصدّرة على الجهاز؛ رؤية الحزم في المانيفست تعلن
     * Intent الخدمة أصلاً. غيابها/فشل الاستعلام قائمة فارغة.
     */
    private static List<VoiceLifecycleLogic.EngineRef> discoveredEngines(Context context) {
        List<VoiceLifecycleLogic.EngineRef> out = new ArrayList<>();
        try {
            Intent intent = new Intent(RecognitionService.SERVICE_INTERFACE);
            List<ResolveInfo> services = context.getPackageManager().queryIntentServices(intent, 0);
            if (services == null) return out;
            for (ResolveInfo info : services) {
                ServiceInfo service = info == null ? null : info.serviceInfo;
                if (service == null
                        || !service.enabled
                        || !service.exported
                        || service.packageName == null
                        || service.name == null) {
                    continue;
                }
                String className =
                        service.name.startsWith(".")
                                ? service.packageName + service.name
                                : service.name;
                out.add(new VoiceLifecycleLogic.EngineRef(service.packageName, className, false));
            }
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
        return out;
    }

    private Intent buildIntent(String languageTag, boolean offline, boolean manualSilence) {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        if (languageTag != null) {
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag);
        }
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, SpeechInputLogic.MAX_RESULTS);
        if (manualSilence) {
            // ميكروفون يدوي (0.6.18): مهلات صمت قصوى
            // تلميحاً حتى لا تنهي الخدمة المقطع عند وقفة
            // تفكير إن احترمتها. قد تقصّها/تتجاهلها خدمة
            // الجهاز، فالضمان إعادة الاستماع الخلفية
            // وتجميع المقاطع لا هذه الإضافات وحدها (انظر
            // SpeechInputLogic). استعلام دعم اللغات بلا
            // هذه الإضافات كما كان تماماً قبل 0.6.18.
            intent.putExtra(
                    SpeechInputLogic.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    SpeechInputLogic.MANUAL_COMPLETE_SILENCE_MS);
            intent.putExtra(
                    SpeechInputLogic.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    SpeechInputLogic.MANUAL_POSSIBLY_COMPLETE_SILENCE_MS);
            intent.putExtra(
                    SpeechInputLogic.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                    SpeechInputLogic.MANUAL_MINIMUM_LENGTH_MS);
        }
        // لا تُرسل إضافة offline إلا بطلب صريح (0.6.17):
        // حذفها كلياً عند false يمنع خدمة معيبة من تفعيل
        // مسار بلا حزمة لمجرد وجود الإضافة.
        if (VoiceLifecycleLogic.shouldSendPreferOffline(offline)) {
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        }
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.getPackageName());
        return intent;
    }

    private boolean isCurrent(int gen) {
        return !destroyed && guard.isSessionCurrent(gen) && SpeechInputLogic.isActive(state);
    }

    private boolean isCurrentAttempt(int gen, int attemptGen) {
        return isCurrent(gen) && guard.isCurrent(gen, attemptGen);
    }

    /**
     * خطأ محاولة/مقطع (0.6.18): - بعد إيقاف يدوي: onFinal بالمجمّع إن وُجد نص أو كان الخطأ نهاية
     * صمت، وإلا خطأ صادق بلا نص. - مهلة صمت/لا مطابقة: نهاية مقطع لا جلسة، فيُثبَّت جزئيه ويُعاد
     * الاستماع خلفياً (مقطع جاهز/متكلم دائماً، وقبل جاهزية بحدّ متتالٍ) حتى إيقاف المستخدم أو حدّ
     * أمان الصمت التام. - قبل تأسس الجلسة: بدائل لغة 0.6.16 وإعادات شبكة 0.6.17 العابرة كما هي
     * حرفياً. - بعد تأسسها: عابر/لغة يُثبَّت جزئيه في المجمّع أولاً ثم يُعاد خلفياً بحدّ متتالٍ بلا
     * تقدّم وربما محرك بديل، فلا تكرار ولا فقدان؛ وغير ذلك ينهي مع إنقاذ مجمّع ظاهر حيث يصح.
     * terminalCallback false لمهلة جاهزية عالقة، فيُحرَّر معرّفها إلغاءً ثم تدميراً لا تدميراً فقط.
     */
    private void handleAttemptError(
            int gen, int attemptGen, int errorCode, boolean terminalCallback) {
        if (!isCurrentAttempt(gen, attemptGen)) return;
        boolean wasReady = attemptReady;
        boolean hadSpeech = speechActivity || endOfSpeechSeen || collector.hasLive();
        disarmReadyTimeout();
        disarmResultTimeout();
        synchronized (lock) {
            terminalReceived = terminalCallback;
            if (terminalCallback) {
                phase = VoiceLifecycleLogic.AttemptPhase.TERMINAL;
            }
        }
        if (stopRequested) {
            String gathered = collector.commitLivePartial();
            if (!gathered.isEmpty() || SpeechInputLogic.isSegmentEndError(errorCode)) {
                finishWithFinal(gen, gathered);
            } else {
                finishWithError(gen, errorCode);
            }
            return;
        }
        if (SpeechInputLogic.isSegmentEndError(errorCode)) {
            String before = collector.fullText();
            String gathered = collector.commitLivePartial();
            VoiceLifecycleLogic.ManualRestartDecision decision =
                    VoiceLifecycleLogic.decideAfterSegmentEnd(
                            errorCode, wasReady || hadSpeech, restartFailures);
            if (!decision.isRestart()) {
                if (!gathered.isEmpty()) {
                    finishWithFinal(gen, gathered);
                } else {
                    finishWithError(gen, errorCode);
                }
                return;
            }
            boolean background = everReady || hadSpeech || !gathered.isEmpty();
            if (wasReady || hadSpeech) {
                // دورة مقطع مكتملة: ميزانية وعدّاد فشل
                // جديدان، والصمت يبدأ من آخر كلام لا من
                // إعادة الاستماع فلا يتأجل حدّ الأمان.
                restartFailures = 0;
                budget.resetForNextSegment();
                if (hadSpeech) noteSilenceActivity();
            } else {
                restartFailures++;
            }
            if (!gathered.equals(before)) {
                listener.onPartial(gathered);
                if (!isCurrent(gen)) return;
            }
            if (background) {
                notifyWaiting();
                if (!isCurrent(gen)) return;
            }
            scheduleRetry(gen, decision.delayMs, !background);
            return;
        }
        boolean established = everReady || hadSpeech || !collector.isEmpty();
        if (!established) {
            VoiceLifecycleLogic.TransientDecision transientDecision =
                    VoiceLifecycleLogic.decideTransient(
                            errorCode,
                            speechActivity || endOfSpeechSeen || stopRequested,
                            !collector.isEmpty(),
                            budget.transientRetries(),
                            budget.starts(),
                            VoiceLifecycleLogic.hasNextEngine(
                                    engineIndex, engines == null ? 0 : engines.size()),
                            connectivityState(appContext));
            if (transientDecision.isRetry()) {
                budget.recordTransientRetry();
                if (transientDecision.action == VoiceLifecycleLogic.RetryAction.RETRY_NEXT_ENGINE) {
                    advanceEngine();
                }
                scheduleRetry(gen, transientDecision.delayMs, true);
                return;
            }
            SpeechInputLogic.RetryDecision decision =
                    fallback == null
                            ? SpeechInputLogic.RetryDecision.REPORT_ERROR
                            : fallback.onError(errorCode);
            if (decision == SpeechInputLogic.RetryDecision.RETRY_NEXT) {
                scheduleRetry(gen, LANGUAGE_RETRY_DELAY_MS, true);
            } else if (decision == SpeechInputLogic.RetryDecision.REPORT_ERROR) {
                finishWithError(gen, errorCode);
            } else {
                // IGNORE: نهاية/إلغاء سابق؛ حرّر معرّف
                // المحاولة بعينه ولا callbacks.
                releaseCurrentRecognizer();
            }
            return;
        }
        // جلسة مؤسسة: ثبّت جزئي المقطع قبل أي إعادة حتى
        // لا تكرره/تضيّعه إعادة الاستماع، ثم قرار يدوي.
        String beforeEstablished = collector.fullText();
        String gathered = collector.commitLivePartial();
        VoiceLifecycleLogic.ManualRestartDecision decision =
                VoiceLifecycleLogic.decideEstablishedFailure(
                        errorCode,
                        restartFailures,
                        VoiceLifecycleLogic.hasNextEngine(
                                engineIndex, engines == null ? 0 : engines.size()),
                        connectivityState(appContext));
        if (!decision.isRestart()) {
            finishWithError(gen, errorCode);
            return;
        }
        restartFailures++;
        if (decision.switchEngine) advanceEngine();
        if (!gathered.equals(beforeEstablished)) {
            listener.onPartial(gathered);
            if (!isCurrent(gen)) return;
        }
        notifyWaiting();
        if (!isCurrent(gen)) return;
        scheduleRetry(gen, decision.delayMs, false);
    }

    /**
     * جدولة محاولة/مقطع تالٍ صامتاً: إبطال مستمع الفاشلة فوراً، تحرير معرّفها بحسب حالتها، ثم بدء
     * بمعرّف جديد بعد فاصل قصير. notifyPreparing لتأسيس/بدائل لغة فقط؛ إعادة مقطع مؤسس خلفية بلا
     * إعلان تجهيز حتى لا يرفّ الشريط أو يصفّر مؤقته عند كل وقفة. إلغاء/ إيقاف/تدمير/حدّ أمان أثناء
     * الفاصل يلغي الجدولة بمؤقتها وجيل جلستها معاً، وعدّاد الصمت يستمر عبرها.
     */
    private void scheduleRetry(final int gen, long delayMs, boolean notifyPreparing) {
        // محاولة تالية مقطع جديد دائماً (0.6.20): أي حي
        // باقٍ يثبّت في المجمّع قبلها فلا يستبدله أول
        // جزئي بعد إعادة الاستماع مهما كان سبب الإعادة.
        collector.commitLivePartial();
        guard.invalidateAttempt();
        attemptReady = false;
        preparing = true;
        synchronized (lock) {
            state = SpeechInputLogic.BarState.LISTENING;
        }
        disarmReadyTimeout();
        disarmResultTimeout();
        releaseCurrentRecognizer();
        if (notifyPreparing) {
            listener.onPreparing();
            if (!isCurrent(gen)) return;
        }
        Runnable oldRetry;
        synchronized (lock) {
            oldRetry = retryDelay;
            retryDelay = null;
        }
        if (oldRetry != null) {
            mainHandler.removeCallbacks(oldRetry);
        }
        Runnable retry =
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (lock) {
                            if (retryDelay == this) retryDelay = null;
                        }
                        if (isCurrent(gen)
                                && state == SpeechInputLogic.BarState.LISTENING
                                && !stopRequested) {
                            startAttempt(gen);
                        }
                    }
                };
        synchronized (lock) {
            retryDelay = retry;
        }
        mainHandler.postDelayed(retry, delayMs);
    }

    /**
     * إنهاء بنص نهائي مجمّع: خمول وتحرير ومسح عدّ تنازلي ظاهر ثم onFinal واحد. لا يُستدعى عند نتيجة
     * مقطع.
     */
    private void finishWithFinal(int gen, String text) {
        if (!isCurrent(gen)) return;
        synchronized (lock) {
            state = SpeechInputLogic.BarState.IDLE;
            preparing = false;
            attemptReady = false;
        }
        guard.invalidateAttempt();
        if (fallback != null) fallback.markFinished();
        disarmAllTimeouts();
        silenceSafety.stop();
        waitingForSpeech = false;
        releaseCurrentRecognizer();
        clearCountdown();
        listener.onFinal(text == null ? "" : text);
    }

    /**
     * إنهاء بخطأ، مع إنقاذ المجمّع الظاهر كنهائي إن كان الخطأ من أنواع لا تلغي كلاماً تشكّل أصلاً
     * فلا يضيع.
     */
    private void finishWithError(int gen, int errorCode) {
        if (!isCurrent(gen)) return;
        String gathered = collector.fullText();
        if (!gathered.isEmpty() && salvagesPartial(errorCode)) {
            finishWithFinal(gen, gathered);
            return;
        }
        synchronized (lock) {
            state = SpeechInputLogic.BarState.ERROR;
            preparing = false;
            attemptReady = false;
        }
        guard.invalidateAttempt();
        if (fallback != null) fallback.markFinished();
        disarmAllTimeouts();
        silenceSafety.stop();
        waitingForSpeech = false;
        releaseCurrentRecognizer();
        clearCountdown();
        listener.onError(errorCode, SpeechInputLogic.classifyError(errorCode));
        // بعد الإبلاغ يعود المحرك قابلاً لبدء جديد، ما لم
        // يبدأ المستمع جلسة جديدة داخل callback نفسه.
        synchronized (lock) {
            if (!destroyed
                    && guard.isSessionCurrent(gen)
                    && state == SpeechInputLogic.BarState.ERROR) {
                state = SpeechInputLogic.BarState.IDLE;
            }
        }
    }

    private static boolean salvagesPartial(int errorCode) {
        switch (errorCode) {
            case SpeechInputLogic.ERROR_NO_MATCH:
            case SpeechInputLogic.ERROR_SPEECH_TIMEOUT:
            case SpeechInputLogic.ERROR_NETWORK_TIMEOUT:
            case SpeechInputLogic.ERROR_NETWORK:
            case SpeechInputLogic.ERROR_SERVER:
            case SpeechInputLogic.ERROR_SERVER_DISCONNECTED:
            case SpeechInputLogic.ERROR_RECOGNIZER_BUSY:
            case SpeechInputLogic.ERROR_TOO_MANY_REQUESTS:
            case SpeechInputLogic.ERROR_CLIENT:
                return true;
            default:
                return false;
        }
    }

    // -----------------------------------------------------------
    // مؤقتات: كلها قابلة للإلغاء بعينها من أي خيط
    // -----------------------------------------------------------

    /**
     * مهلة نتيجة مقطع/إيقاف: عند انتهائها خدمة عالقة. إيقاف يدوي يسلّم المجمّع نهائياً دون تعليق،
     * ومقطع صمت يثبّت جزئيه ويعيد الاستماع خلفياً بدل انتظار لا ينتهي. جيل المحاولة يميّز مهلة مقطع
     * مبدّل.
     */
    private void armResultTimeout(
            final int gen, final int attemptGen, long delayMs, final boolean stopWait) {
        Runnable timeout =
                new Runnable() {
                    @Override
                    public void run() {
                        if (!isCurrent(gen)) return;
                        if (!stopWait && !isCurrentAttempt(gen, attemptGen)) {
                            return;
                        }
                        if (stopWait || stopRequested) {
                            finishWithFinal(gen, collector.commitLivePartial());
                            return;
                        }
                        String before = collector.fullText();
                        String gathered = collector.commitLivePartial();
                        restartFailures = 0;
                        budget.resetForNextSegment();
                        if (!gathered.equals(before)) {
                            listener.onPartial(gathered);
                            if (!isCurrent(gen)) return;
                        }
                        notifyWaiting();
                        if (!isCurrent(gen)) return;
                        scheduleRetry(gen, VoiceLifecycleLogic.SEGMENT_RESTART_DELAY_MS, false);
                    }
                };
        replaceTimeout(0, timeout, delayMs);
    }

    /** ساعة رتيبة لعدّاد الصمت لا تتأثر بتغيّر ساعة الجهاز. */
    private static long nowMs() {
        return SystemClock.elapsedRealtime();
    }

    /**
     * نشاط يصفّر عدّاد صمت الأمان ويمسح تحذيراً ظاهراً مرة واحدة. خيط رئيسي فقط؛ لا يغيّر حالة
     * الانتظار.
     */
    private void noteSilenceActivity() {
        silenceSafety.noteActivity(nowMs());
        clearCountdown();
    }

    /** مسح عدّ تنازلي ظاهر بـ صفر واحد؛ بلا ظاهر لا callback. */
    private void clearCountdown() {
        if (lastCountdownSent > 0) {
            lastCountdownSent = 0;
            listener.onSilenceCountdown(0);
        }
    }

    /**
     * إعلان نوبة انتظار إكمال كلام مرة واحدة حتى يقطعها كلام/جزئي متغيّر؛ تكرار نهاية مقاطع أثناء
     * النوبة نفسها لا يكرر callback على الواجهة.
     */
    private void notifyWaiting() {
        if (!waitingForSpeech) {
            waitingForSpeech = true;
            listener.onWaitingForSpeech();
        }
    }

    /**
     * نبض عدّاد صمت الأمان كل نصف ثانية أثناء جلسة استماع حية عبر كل مقاطعها وفجوات إعادتها: يبلّغ
     * عدّاً تنازلياً موجباً متغيّراً في نافذة التحذير وحدها، وعند بلوغ الصمت التام حدّه ينهي بـ
     * onFinal للمجمّع الحالي (ولو فارغاً) بعد مسح التحذير. إيقاف يدوي/إنهاء/إلغاء/تدمير يفكّ النبض
     * بعينه.
     */
    private void armSilenceTick(final int gen) {
        Runnable tick =
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (lock) {
                            if (silenceTick == this) silenceTick = null;
                        }
                        if (!isCurrent(gen)
                                || state != SpeechInputLogic.BarState.LISTENING
                                || stopRequested) {
                            return;
                        }
                        long now = nowMs();
                        if (silenceSafety.isExpired(now)) {
                            finishWithFinal(gen, collector.commitLivePartial());
                            return;
                        }
                        int countdown = silenceSafety.countdownSeconds(now);
                        if (countdown > 0 && countdown != lastCountdownSent) {
                            lastCountdownSent = countdown;
                            listener.onSilenceCountdown(countdown);
                            if (!isCurrent(gen)
                                    || state != SpeechInputLogic.BarState.LISTENING
                                    || stopRequested) {
                                return;
                            }
                        }
                        armSilenceTick(gen);
                    }
                };
        Runnable old;
        synchronized (lock) {
            old = silenceTick;
            silenceTick = tick;
        }
        if (old != null) mainHandler.removeCallbacks(old);
        mainHandler.postDelayed(tick, 500L);
    }

    private void disarmSilenceTick() {
        Runnable old;
        synchronized (lock) {
            old = silenceTick;
            silenceTick = null;
        }
        if (old != null) mainHandler.removeCallbacks(old);
    }

    private void disarmRetryDelay() {
        Runnable old;
        synchronized (lock) {
            old = retryDelay;
            retryDelay = null;
        }
        if (old != null) mainHandler.removeCallbacks(old);
    }

    private void armSupportTimeout(final int gen, final int queryGen) {
        Runnable timeout =
                new Runnable() {
                    @Override
                    public void run() {
                        if (!isCurrentAttempt(gen, queryGen) || fallback != null) {
                            return;
                        }
                        // لا ردّ استعلام: أبطل جيله وحرّر معرّفه
                        // وابدأ بسلسلة البدائل؛ ردّ متأخر ميت.
                        guard.invalidateAttempt();
                        releaseCurrentRecognizer();
                        proceedToAttempts(gen, null);
                    }
                };
        replaceTimeout(1, timeout, SUPPORT_QUERY_TIMEOUT_MS);
    }

    private void armReadyTimeout(final int gen, final int attemptGen) {
        Runnable timeout =
                new Runnable() {
                    @Override
                    public void run() {
                        if (!isCurrentAttempt(gen, attemptGen) || attemptReady) {
                            return;
                        }
                        // خدمة عالقة لم تجهز ولم تخطئ: مشغولة
                        // عملياً، فمسار الإعادة العابرة بمعرّف
                        // نظيف/محرك بديل بدل تجهيز لا ينتهي.
                        handleAttemptError(
                                gen, attemptGen, SpeechInputLogic.ERROR_RECOGNIZER_BUSY, false);
                    }
                };
        replaceTimeout(2, timeout, VoiceLifecycleLogic.READY_TIMEOUT_MS);
    }

    /** استبدال مؤقت خانة (0 نتيجة، 1 دعم، 2 جاهزية). */
    private void replaceTimeout(int slot, Runnable timeout, long delayMs) {
        Runnable old;
        synchronized (lock) {
            if (slot == 0) {
                old = resultTimeout;
                resultTimeout = timeout;
            } else if (slot == 1) {
                old = supportTimeout;
                supportTimeout = timeout;
            } else {
                old = readyTimeout;
                readyTimeout = timeout;
            }
        }
        if (old != null) mainHandler.removeCallbacks(old);
        mainHandler.postDelayed(timeout, delayMs);
    }

    private void disarmResultTimeout() {
        disarmTimeout(0);
    }

    private void disarmSupportTimeout() {
        disarmTimeout(1);
    }

    private void disarmReadyTimeout() {
        disarmTimeout(2);
    }

    private void disarmTimeout(int slot) {
        Runnable old;
        synchronized (lock) {
            if (slot == 0) {
                old = resultTimeout;
                resultTimeout = null;
            } else if (slot == 1) {
                old = supportTimeout;
                supportTimeout = null;
            } else {
                old = readyTimeout;
                readyTimeout = null;
            }
        }
        if (old != null) mainHandler.removeCallbacks(old);
    }

    private void disarmAllTimeouts() {
        List<Runnable> timeouts;
        synchronized (lock) {
            timeouts = takeTimeoutsLocked();
        }
        for (Runnable timeout : timeouts) {
            mainHandler.removeCallbacks(timeout);
        }
    }

    /** التقاط كل المؤقتات الحالية وتصفير خاناتها (تحت lock). */
    private List<Runnable> takeTimeoutsLocked() {
        List<Runnable> timeouts = new ArrayList<>();
        if (resultTimeout != null) timeouts.add(resultTimeout);
        if (supportTimeout != null) timeouts.add(supportTimeout);
        if (readyTimeout != null) timeouts.add(readyTimeout);
        if (retryDelay != null) timeouts.add(retryDelay);
        if (silenceTick != null) timeouts.add(silenceTick);
        resultTimeout = null;
        supportTimeout = null;
        readyTimeout = null;
        retryDelay = null;
        silenceTick = null;
        return timeouts;
    }

    // -----------------------------------------------------------
    // تحرير المعرّف: التقاط بعينه ثم فعل بحسب الحالة
    // -----------------------------------------------------------

    /** معرّف ملتقط للتحرير مع مرحلته لحظة الالتقاط. */
    private static final class TakenRecognizer {
        final SpeechRecognizer recognizer;
        final VoiceLifecycleLogic.AttemptPhase phase;
        final boolean terminal;

        TakenRecognizer(
                SpeechRecognizer recognizer,
                VoiceLifecycleLogic.AttemptPhase phase,
                boolean terminal) {
            this.recognizer = recognizer;
            this.phase = phase;
            this.terminal = terminal;
        }
    }

    /** التقاط المعرّف الحالي وتصفيره (تحت lock). */
    private TakenRecognizer takeRecognizerLocked() {
        TakenRecognizer taken = new TakenRecognizer(recognizer, phase, terminalReceived);
        recognizer = null;
        phase = VoiceLifecycleLogic.AttemptPhase.NONE;
        terminalReceived = false;
        return taken;
    }

    /**
     * تحرير معرّف ملتقط على الخيط الرئيسي بحسب حالته: حي يُلغى ثم يُدمَّر، ومنتهٍ/استعلام يُدمَّر
     * فقط. المرجع صُفّر قبل النداء فلا إعادة استعمال ولا تحرير مزدوج ولو ردّت الخدمة متزامناً أثناء
     * الإلغاء.
     */
    private void releaseTaken(TakenRecognizer taken) {
        if (taken == null || taken.recognizer == null) return;
        VoiceLifecycleLogic.ReleaseAction action =
                VoiceLifecycleLogic.releaseAction(taken.phase, taken.terminal);
        if (action == VoiceLifecycleLogic.ReleaseAction.CANCEL_THEN_DESTROY) {
            try {
                taken.recognizer.cancel();
            } catch (RuntimeException ignored) {
                // التدمير بعده يكفي؛ لا شيء يفيد المستخدم هنا.
            }
        }
        if (action != VoiceLifecycleLogic.ReleaseAction.NONE) {
            try {
                taken.recognizer.destroy();
            } catch (RuntimeException ignored) {
                // تحرير بأفضل جهد كما أعلاه.
            }
        }
    }

    /** تحرير المعرّف الحالي إن وُجد (خيط رئيسي فقط). */
    private void releaseCurrentRecognizer() {
        TakenRecognizer taken;
        synchronized (lock) {
            taken = takeRecognizerLocked();
        }
        releaseTaken(taken);
    }

    private void postError(final int errorCode) {
        runOnMain(
                new Runnable() {
                    @Override
                    public void run() {
                        if (!destroyed) return;
                        listener.onError(errorCode, SpeechInputLogic.classifyError(errorCode));
                    }
                });
    }

    private void runOnMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            mainHandler.post(runnable);
        }
    }

    /** مستمع محاولة واحدة؛ جيلا الجلسة والمحاولة يميزانه عن ردود سابقة متأخرة فتُهمل كلها. */
    private final class SessionListener implements RecognitionListener {
        private final int gen;
        private final int attemptGen;

        SessionListener(int gen, int attemptGen) {
            this.gen = gen;
            this.attemptGen = attemptGen;
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
            if (!isCurrentAttempt(gen, attemptGen) || attemptReady) {
                return;
            }
            attemptReady = true;
            preparing = false;
            phase = VoiceLifecycleLogic.AttemptPhase.LISTENING;
            disarmReadyTimeout();
            if (!everReady) {
                everReady = true;
                // صمت الأمان يبدأ من أول سماع فعلي، لا من
                // زمن تجهيز تأسيس لم يستطع المستخدم الكلام
                // فيه. جاهزية مقاطع تالية لا تصفّر الصمت.
                silenceSafety.noteActivity(nowMs());
                budget.resetForNextSegment();
            }
            if (fallback != null) fallback.markReady();
            listener.onListeningLanguage(
                    fallback == null ? null : fallback.currentAttempt().languageTag);
            if (isCurrentAttempt(gen, attemptGen)) {
                // قد يتكرر كل مقطع؛ لا يلغي انتظار إكمال
                // الكلام وحده ولا يصفّر مؤقت الواجهة.
                listener.onReady();
            }
        }

        @Override
        public void onBeginningOfSpeech() {
            if (!isCurrentAttempt(gen, attemptGen)) return;
            // كلام فعلي بدأ: لا بدائل لغة بعده، ويقطع
            // نوبة الانتظار ويصفّر عدّاد صمت الأمان.
            // بدء ثانٍ داخل المحاولة نفسها (خدمة أبقت
            // الاستماع مفتوحاً عبر وقفة، 0.6.20) حدّ
            // مقطع: السابق مغلق يلحق به كلام ما بعد
            // الوقفة ولا يستبدله، ومهلة نتيجة المقطع
            // السابق تُلغى فلا تعيد الاستماع وسط الكلام.
            if (!stopRequested && (speechBegunInAttempt || endOfSpeechSeen)) {
                collector.markSegmentBoundary();
                endOfSpeechSeen = false;
                attemptReady = true;
                phase = VoiceLifecycleLogic.AttemptPhase.LISTENING;
                disarmResultTimeout();
            }
            speechBegunInAttempt = true;
            speechActivity = true;
            waitingForSpeech = false;
            noteSilenceActivity();
            if (fallback != null) fallback.markSpeechActivity();
        }

        @Override
        public void onRmsChanged(float rmsdB) {
            // موجة قبل جاهزية فعلية حالة استماع كاذبة: تُهمل.
            if (!isCurrentAttempt(gen, attemptGen) || !attemptReady) {
                return;
            }
            rmsLevel = SpeechInputLogic.smoothWaveLevel(rmsLevel, rmsdB);
            // صوت مسموع فعلاً نشاط يصفّر الصمت؛ ضجيج خافت
            // مستمر لا يمنع حدّ الأمان من بلوغه أبداً.
            if (!stopRequested && !endOfSpeechSeen && rmsLevel >= SILENCE_ACTIVITY_RMS_LEVEL) {
                waitingForSpeech = false;
                noteSilenceActivity();
            }
            if (isCurrentAttempt(gen, attemptGen)) {
                listener.onRms(rmsLevel);
            }
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
            // لا نستلم/نحفظ صوتاً؛ المخزن يُهمل عمداً.
        }

        @Override
        public void onEndOfSpeech() {
            if (!isCurrentAttempt(gen, attemptGen) || !attemptReady || endOfSpeechSeen) {
                return;
            }
            // انتهاء كلام مقطع لا جلسة يدوية (0.6.18):
            // الحالة تبقى استماعاً، ولا onEnd للواجهة،
            // بل انتظار إكمال ومهلة نتيجة مقطع تعيد
            // الاستماع خلفياً إن علقت الخدمة بلا ردّ.
            // إغلاق مقطع الحي (0.6.20): إن أكملت الخدمة
            // داخل المحاولة نفسها بعد الوقفة أُلحق كلامها
            // بالمجمّع، وإن أرسلت نهائي هذا المقطع صحّحه.
            collector.markSegmentBoundary();
            endOfSpeechSeen = true;
            speechActivity = true;
            attemptReady = false;
            phase = VoiceLifecycleLogic.AttemptPhase.PROCESSING;
            disarmReadyTimeout();
            noteSilenceActivity();
            if (fallback != null) fallback.markSpeechActivity();
            if (stopRequested) {
                armResultTimeout(gen, attemptGen, VoiceLifecycleLogic.STOP_RESULT_WAIT_MS, true);
                listener.onEnd();
            } else {
                armResultTimeout(
                        gen, attemptGen, VoiceLifecycleLogic.SEGMENT_RESULT_TIMEOUT_MS, false);
                notifyWaiting();
            }
        }

        @Override
        public void onError(int error) {
            handleAttemptError(gen, attemptGen, error, true);
        }

        @Override
        public void onResults(Bundle results) {
            if (!isCurrentAttempt(gen, attemptGen)) return;
            synchronized (lock) {
                terminalReceived = true;
                phase = VoiceLifecycleLogic.AttemptPhase.TERMINAL;
            }
            disarmReadyTimeout();
            disarmResultTimeout();
            // نتيجة مقطع أنهته الخدمة لا جلسة يدوية:
            // تُثبَّت في المجمّع بلا تكرار/فقدان ثم يُعاد
            // الاستماع خلفياً، إلا إيقافاً يدوياً جارياً
            // فيسلَّم المجمّع كله نهائياً مرة واحدة.
            String before = collector.fullText();
            String segment = pick(results);
            String gathered = collector.commitSegment(segment);
            restartFailures = 0;
            budget.resetForNextSegment();
            if (stopRequested) {
                finishWithFinal(gen, gathered);
                return;
            }
            if (speechActivity || endOfSpeechSeen || (segment != null && !segment.isEmpty())) {
                noteSilenceActivity();
            }
            if (!gathered.equals(before)) {
                listener.onPartial(gathered);
                if (!isCurrent(gen)) return;
            }
            notifyWaiting();
            if (!isCurrent(gen)) return;
            scheduleRetry(gen, VoiceLifecycleLogic.SEGMENT_RESTART_DELAY_MS, false);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            if (!isCurrentAttempt(gen, attemptGen)) return;
            String text = pick(partialResults);
            if (text == null) return;
            // جزئي بعد انتهاء كلام مقطع وبلا إيقاف يدوي
            // كلامُ مقطع تالٍ داخل المحاولة نفسها لا
            // مراجعة للسابق (0.6.20): أغلق السابق وأعد
            // فتح الاستماع/الموجة وألغِ مهلة نتيجته.
            if (!stopRequested && endOfSpeechSeen) {
                collector.markSegmentBoundary();
                endOfSpeechSeen = false;
                speechBegunInAttempt = true;
                attemptReady = true;
                disarmResultTimeout();
            }
            String before = collector.fullText();
            // توقيت رتيب لكشف إعادة ضبط فرضية صامتة بعد
            // وقفة بلا أي callback حدودي من الخدمة.
            String gathered = collector.updatePartial(text, nowMs());
            speechActivity = true;
            if (!endOfSpeechSeen) {
                phase = VoiceLifecycleLogic.AttemptPhase.LISTENING;
            }
            disarmReadyTimeout();
            if (fallback != null) fallback.markPartial();
            // جزئي لم يغيّر المجمّع (تكرار مقطع/ذيله) لا
            // callback ولا تصفير صمت: لا تقدّم كلام فيه.
            if (gathered.equals(before)) return;
            if (!stopRequested && !endOfSpeechSeen) {
                waitingForSpeech = false;
                noteSilenceActivity();
            }
            restartFailures = 0;
            budget.resetForNextSegment();
            listener.onPartial(gathered);
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
            // أحداث خدمة خاصة؛ لا معنى لها في الشريط.
        }

        private String pick(Bundle bundle) {
            if (bundle == null) return null;
            ArrayList<String> results =
                    bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return SpeechInputLogic.pickTranscript(results);
        }
    }
}
