package io.github.asaso.mahami;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.net.UnknownServiceException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLException;

/**
 * عميل طلبات الذكاء الاصطناعي (HttpURLConnection، خيط خلفي، مهلات معقولة). المفتاح يُرسل في ترويسة
 * فقط إلى مزوّده، ولا يُسجَّل ولا يظهر في الأخطاء.
 *
 * <p>المحادثة (4.0): بثّ تدريجي SSE أولاً (OpenAI-compatible لـ Meta/OpenAI،
 * وstreamGenerateContent?alt=sse لـ Gemini). إن فشل البثّ قبل وصول أي مقطع نصي نرجع تلقائياً مرة
 * واحدة لطلب عادي كامل — عدا أخطاء لن يغيّرها الطلب العادي (مفتاح مرفوض 401/403 أو حدّ استخدام
 * 429).
 *
 * <p>المزوّدون المخصصون (5.0): أي عنوان متوافق مع OpenAI من CustomProviders، بنفس البثّ والرجوع.
 * https دائماً إلا مضيفاً محلياً بموافقة صريحة (يتحقق CustomProviders قبل الحفظ ونعيد التحقق هنا
 * دفاعياً). المفتاح اختياري للخادم المحلي فقط؛ إن غاب لا تُرسل ترويسة Authorization أصلاً. ملاحظة
 * دمج: http المحلي يحتاج سماح cleartext في manifest/networkSecurityConfig، وإلا يرفضه أندرويد قبل
 * الشبكة ونشرح ذلك برسالة عربية.
 */
public final class AiClient {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final int MAX_TEXT_CHARS = 200 * 1024;
    private static final long DELTA_UI_INTERVAL_MS = 80;

    private AiClient() {}

    public interface Callback {
        void onSuccess(String text);

        void onError(String arabicMessage);
    }

    /** نتيجة جلب قائمة نماذج مزوّد مخصص من GET /models. */
    public interface ModelsCallback {
        void onModels(List<String> modelIds);

        void onError(String arabicMessage);
    }

    /** رد محادثة متدفق: مقاطع تدريجية ثم اكتمال/خطأ/إيقاف من المستخدم. */
    public interface StreamCallback {
        /** النص الكامل حتى الآن (لا المقطع وحده) لتسهيل تحديث الفقاعة. */
        void onDelta(String fullTextSoFar);

        void onComplete(String fullText);

        /** partialText ما وصل قبل الخطأ (قد يكون فارغاً) ليُحفظ إن وُجد. */
        void onError(String arabicMessage, String partialText);

        /** أوقفه المستخدم؛ partialText ما وصل حتى الإيقاف. */
        void onCancelled(String partialText);
    }

    /** مقبض طلب جارٍ لإيقاف البثّ من زر «إيقاف». */
    public static final class RequestHandle {
        private volatile boolean cancelled = false;
        private volatile HttpURLConnection connection = null;

        public void cancel() {
            cancelled = true;
            HttpURLConnection conn = connection;
            if (conn != null) conn.disconnect();
        }

        public boolean isCancelled() {
            return cancelled;
        }
    }

    /** وجهة طلب واحدة: مزوّد مدمج أو مخصص، بلا أي حالة مشتركة. */
    private static final class Target {
        String provider; // قيمة الإعداد: meta/gemini/openai/custom:<id>
        String label; // اسم العرض لرسائل الخطأ
        String model;
        String apiKey; // قد يكون فارغاً لخادم محلي بلا مصادقة
        String chatUrl;
        String streamUrl;
        String modelsUrl; // للمخصص فقط
        boolean gemini;
        boolean local;
        boolean keyRequired;
        String lang = "ar";
    }

    private static String tr(Target target, String arabic) {
        return I18n.translate(target.lang, arabic);
    }

    private static String f(Target target, String template, Object... args) {
        return AgentActionFormat.f(target.lang, template, args);
    }

    private static Target builtInTarget(String provider, String model, String apiKey, String lang) {
        Target t = new Target();
        t.provider = provider;
        t.lang = lang;
        t.label = AiLogic.providerLabel(provider, lang);
        t.model = model;
        t.apiKey = apiKey == null ? "" : apiKey.trim();
        t.chatUrl = AiLogic.endpoint(provider, model);
        t.streamUrl = AiLogic.streamEndpoint(provider, model);
        t.gemini = AiLogic.PROVIDER_GEMINI.equals(provider);
        t.local = false;
        t.keyRequired = true;
        return t;
    }

    private static Target customTarget(
            CustomProviders.Provider provider, String apiKey, String lang) throws AiException {
        Target t = new Target();
        t.provider = provider.settingValue();
        t.lang = lang;
        t.label =
                provider.name == null || provider.name.trim().isEmpty()
                        ? I18n.translate(lang, "المزوّد المخصص")
                        : provider.name.trim();
        t.model = provider.model == null ? "" : provider.model.trim();
        t.apiKey = apiKey == null ? "" : apiKey.trim();
        String base;
        try {
            // إعادة تحقق دفاعية: لا طلب http عام أبداً مهما كان التخزين.
            base =
                    CustomProviders.validateBaseUrl(
                            provider.baseUrl, provider.allowInsecureHttp, lang);
        } catch (IllegalArgumentException e) {
            throw new AiException(e.getMessage(), false);
        }
        t.chatUrl = CustomProviders.chatCompletionsUrl(base);
        t.streamUrl = t.chatUrl; // بثّ OpenAI: نفس النقطة مع stream:true
        t.modelsUrl = CustomProviders.modelsUrl(base);
        t.gemini = false;
        t.local = CustomProviders.isLocalBaseUrl(base);
        // الخادم المحلي وحده قد يعمل بلا مفتاح (Ollama/LM Studio).
        t.keyRequired = !t.local;
        return t;
    }

    /** طلب رسالة واحدة بلا بثّ (اختبار الاتصال للمدمجين). */
    public static void sendAsync(
            final Context context,
            final String provider,
            final String model,
            final String apiKey,
            final String systemPrompt,
            final String userPrompt,
            final Callback callback) {
        List<ChatMessage> single = new ArrayList<>();
        single.add(
                new ChatMessage(
                        null,
                        AiLogic.chatProviderFor(provider),
                        "user",
                        userPrompt == null ? "" : userPrompt,
                        0));
        final Context app = context.getApplicationContext();
        final List<ChatMessage> history = single;
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String text =
                                    sendPlain(
                                            app,
                                            builtInTarget(
                                                    provider,
                                                    model,
                                                    apiKey,
                                                    AppPrefs.language(app)),
                                            systemPrompt,
                                            history,
                                            null);
                            deliverSuccess(callback, text);
                        } catch (AiException e) {
                            deliverError(callback, e.getMessage());
                        } catch (Exception e) {
                            deliverError(
                                    callback,
                                    I18n.t(app, "حدث خطأ غير متوقع أثناء الطلب. جرّب مرة أخرى."));
                        }
                    }
                });
    }

    /** طلب رسالة واحدة بلا بثّ لمزوّد مخصص (روتينات الوكيل 6.0). */
    public static void sendCustomAsync(
            final Context context,
            final CustomProviders.Provider provider,
            final String apiKey,
            final String systemPrompt,
            final String userPrompt,
            final Callback callback) {
        List<ChatMessage> single = new ArrayList<>();
        single.add(
                new ChatMessage(
                        null,
                        AiLogic.chatProviderFor(provider.settingValue()),
                        "user",
                        userPrompt == null ? "" : userPrompt,
                        0));
        final Context app = context.getApplicationContext();
        final List<ChatMessage> history = single;
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String text =
                                    sendPlain(
                                            app,
                                            customTarget(provider, apiKey, AppPrefs.language(app)),
                                            systemPrompt,
                                            history,
                                            null);
                            deliverSuccess(callback, text);
                        } catch (AiException e) {
                            deliverError(callback, e.getMessage());
                        } catch (Exception e) {
                            deliverError(
                                    callback,
                                    I18n.t(app, "حدث خطأ غير متوقع أثناء الطلب. جرّب مرة أخرى."));
                        }
                    }
                });
    }

    /**
     * محادثة بسجل مع بثّ تدريجي ورجوع تلقائي لطلب عادي عند فشل مبكر. يعيد مقبضاً للإيقاف؛ كل
     * الاستدعاءات على الخيط الرئيسي.
     */
    public static RequestHandle sendChatAsync(
            final Context context,
            final String provider,
            final String model,
            final String apiKey,
            final String systemPrompt,
            final List<ChatMessage> history,
            final StreamCallback callback) {
        return startChat(
                context,
                new TargetFactory() {
                    @Override
                    public Target create() {
                        return builtInTarget(provider, model, apiKey, AppPrefs.language(context));
                    }
                },
                systemPrompt,
                history,
                callback);
    }

    /** محادثة مزوّد مخصص: نفس البثّ والرجوع وسياق المهام كالمدمجين. */
    public static RequestHandle sendChatCustomAsync(
            final Context context,
            final CustomProviders.Provider provider,
            final String apiKey,
            final String systemPrompt,
            final List<ChatMessage> history,
            final StreamCallback callback) {
        return startChat(
                context,
                new TargetFactory() {
                    @Override
                    public Target create() throws AiException {
                        return customTarget(provider, apiKey, AppPrefs.language(context));
                    }
                },
                systemPrompt,
                history,
                callback);
    }

    private interface TargetFactory {
        Target create() throws AiException;
    }

    private static RequestHandle startChat(
            final Context context,
            final TargetFactory factory,
            final String systemPrompt,
            final List<ChatMessage> history,
            final StreamCallback callback) {
        final Context app = context.getApplicationContext();
        final RequestHandle handle = new RequestHandle();
        // نسخة ثابتة من السجل حتى لا يتغيّر أثناء الطلب.
        final List<ChatMessage> snapshot =
                history == null ? new ArrayList<ChatMessage>() : new ArrayList<>(history);
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        Target target;
                        try {
                            target = factory.create();
                        } catch (AiException e) {
                            deliverStreamError(callback, e.getMessage(), "");
                            return;
                        }
                        runChat(app, target, systemPrompt, snapshot, handle, callback);
                    }
                });
        return handle;
    }

    /**
     * اختبار اتصال مزوّد مخصص: GET /models أولاً (خفيف ويتحقق من العنوان والمفتاح معاً)، وإن لم
     * يدعمه المزوّد (404/405/501) طلب محادثة صغير بالنموذج المختار. النجاح نص عربي جاهز للعرض يذكر
     * عدد النماذج وهل النموذج المختار بينها.
     */
    public static void testCustomAsync(
            final Context context,
            final CustomProviders.Provider provider,
            final String apiKey,
            final Callback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Target target = customTarget(provider, apiKey, AppPrefs.language(app));
                            String result = testCustom(app, target);
                            deliverSuccess(callback, result);
                        } catch (AiException e) {
                            deliverError(callback, e.getMessage());
                        } catch (Exception e) {
                            deliverError(
                                    callback,
                                    I18n.t(
                                            app,
                                            "حدث خطأ غير متوقع أثناء الاختبار. جرّب مرة أخرى."));
                        }
                    }
                });
    }

    private static String testCustom(Context app, Target target) throws AiException {
        checkNetwork(app, target);
        try {
            List<String> models = fetchModels(app, target);
            StringBuilder sb =
                    new StringBuilder(
                            f(
                                    target,
                                    models.size() == 1
                                            ? "✓ وصلت إلى %s — %s نموذج متاح."
                                            : "✓ وصلت إلى %s — %s نموذجاً متاحاً.",
                                    target.label,
                                    models.size()));
            if (!target.model.isEmpty()) {
                sb.append(
                        models.contains(target.model)
                                ? f(target, " النموذج المختار «%s» موجود في القائمة.", target.model)
                                : f(
                                        target,
                                        " تنبيه: النموذج المختار «%s» ليس في القائمة — اختر من «جلب"
                                            + " النماذج».",
                                        target.model));
            } else {
                sb.append(tr(target, " اختر نموذجاً من «جلب النماذج» قبل المحادثة."));
            }
            return sb.toString();
        } catch (AiException modelsError) {
            if (!modelsError.modelsUnsupported) throw modelsError;
            // لا /models عند هذا المزوّد: طلب صغير بالنموذج نفسه.
            if (target.model.isEmpty()) {
                throw new AiException(
                        f(
                                target,
                                "وصلت إلى %s لكنه لا يعرض قائمة نماذج، ولم تختر نموذجاً بعد. اكتب"
                                    + " اسم النموذج يدوياً ثم أعد الاختبار.",
                                target.label),
                        false);
            }
            List<ChatMessage> single = new ArrayList<>();
            single.add(
                    new ChatMessage(
                            null,
                            AiLogic.chatProviderFor(target.provider),
                            "user",
                            "رد بكلمة: جاهز",
                            0));
            String text = sendPlain(app, target, "أجب بإيجاز شديد.", single, null);
            return f(
                    target,
                    "✓ نجح الاتصال بـ%s (لا قائمة نماذج لديه، فاختُبر بطلب صغير). الرد: %s",
                    target.label,
                    text);
        }
    }

    /** جلب قائمة نماذج مزوّد مخصص لاختيارها في الواجهة مع بحث. */
    public static void fetchModelsAsync(
            final Context context,
            final CustomProviders.Provider provider,
            final String apiKey,
            final ModelsCallback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Target target = customTarget(provider, apiKey, AppPrefs.language(app));
                            checkNetwork(app, target);
                            final List<String> models = fetchModels(app, target);
                            if (callback != null) {
                                MAIN.post(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                callback.onModels(models);
                                            }
                                        });
                            }
                        } catch (final AiException e) {
                            if (callback != null) {
                                MAIN.post(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                callback.onError(e.getMessage());
                                            }
                                        });
                            }
                        } catch (Exception e) {
                            if (callback != null) {
                                MAIN.post(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                callback.onError(
                                                        I18n.t(
                                                                app,
                                                                "حدث خطأ غير متوقع أثناء جلب"
                                                                    + " النماذج. اكتب اسم النموذج"
                                                                    + " يدوياً."));
                                            }
                                        });
                            }
                        }
                    }
                });
    }

    private static List<String> fetchModels(Context app, Target target) throws AiException {
        HttpURLConnection conn = null;
        try {
            conn = openConnection(target.modelsUrl, "GET", target, false, null);
            int status = conn.getResponseCode();
            String response =
                    readBody(
                            status >= 200 && status < 300
                                    ? conn.getInputStream()
                                    : conn.getErrorStream());
            if (status < 200 || status >= 300) {
                boolean unsupported = status == 404 || status == 405 || status == 501;
                throw new AiException(
                        AiLogic.errorMessage(
                                target.provider, target.label, status, response, target.lang),
                        false,
                        unsupported);
            }
            try {
                return CustomProviders.parseModelsList(response, target.lang);
            } catch (IllegalArgumentException e) {
                throw new AiException(e.getMessage(), false);
            }
        } catch (AiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw timeoutError(target);
        } catch (UnknownHostException e) {
            throw hostError(target);
        } catch (ConnectException e) {
            throw connectError(target);
        } catch (UnknownServiceException e) {
            throw cleartextError(target);
        } catch (SSLException e) {
            throw sslError(target);
        } catch (Exception e) {
            throw genericError(target);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void runChat(
            Context app,
            Target target,
            String systemPrompt,
            List<ChatMessage> history,
            RequestHandle handle,
            StreamCallback callback) {
        StringBuilder partial = new StringBuilder();
        try {
            checkKeyAndNetwork(app, target);
            String text =
                    sendStreaming(app, target, systemPrompt, history, handle, callback, partial);
            if (handle.isCancelled()) {
                deliverCancelled(callback, partial.toString());
            } else {
                deliverComplete(callback, text);
            }
        } catch (AiException e) {
            if (handle.isCancelled()) {
                deliverCancelled(callback, partial.toString());
                return;
            }
            if (partial.length() == 0 && e.fallbackWorthTrying) {
                // فشل البثّ مبكراً قبل أي مقطع: طلب عادي كامل مرة واحدة.
                try {
                    String text = sendPlain(app, target, systemPrompt, history, handle);
                    if (handle.isCancelled()) {
                        deliverCancelled(callback, "");
                    } else {
                        deliverComplete(callback, text);
                    }
                } catch (AiException plainError) {
                    if (handle.isCancelled()) {
                        deliverCancelled(callback, "");
                    } else {
                        deliverStreamError(callback, plainError.getMessage(), "");
                    }
                }
                return;
            }
            deliverStreamError(callback, e.getMessage(), partial.toString());
        } catch (Exception e) {
            if (handle.isCancelled()) {
                deliverCancelled(callback, partial.toString());
            } else {
                deliverStreamError(
                        callback,
                        tr(target, "حدث خطأ غير متوقع أثناء الطلب. جرّب مرة أخرى."),
                        partial.toString());
            }
        }
    }

    private static class AiException extends Exception {
        /** هل يستحق الرجوع لطلب عادي إن فشل البثّ قبل أي مقطع؟ */
        final boolean fallbackWorthTrying;

        /** هل رفض المزوّد /models تحديداً (لاختبار الاتصال البديل)؟ */
        final boolean modelsUnsupported;

        AiException(String message) {
            this(message, true, false);
        }

        AiException(String message, boolean fallbackWorthTrying) {
            this(message, fallbackWorthTrying, false);
        }

        AiException(String message, boolean fallbackWorthTrying, boolean modelsUnsupported) {
            super(message);
            this.fallbackWorthTrying = fallbackWorthTrying;
            this.modelsUnsupported = modelsUnsupported;
        }
    }

    private static void checkKeyAndNetwork(Context context, Target target) throws AiException {
        if (target.keyRequired && target.apiKey.isEmpty()) {
            throw new AiException(
                    f(
                            target,
                            "لا يوجد مفتاح API محفوظ لـ%s. أضف مفتاحك من زر «الإعدادات» بالأعلى%s",
                            target.label,
                            tr(
                                    target,
                                    AiLogic.isCustomSetting(target.provider)
                                            ? "، أو استخدم خادماً محلياً قد يعمل بلا مفتاح."
                                            : "، أو استخدم المشاركة الخارجية دون مفتاح.")),
                    false);
        }
        if (AiLogic.isCustomSetting(target.provider) && target.model.isEmpty()) {
            throw new AiException(
                    f(
                            target,
                            "لم تختر نموذجاً لدى %s بعد. افتح «الإعدادات» واضغط «جلب النماذج» واختر"
                                + " نموذجاً أو اكتبه يدوياً ثم احفظ.",
                            target.label),
                    false);
        }
        checkNetwork(context, target);
    }

    private static void checkNetwork(Context context, Target target) throws AiException {
        // الخادم المحلي قد يعمل على Wi‑Fi بلا إنترنت، فلا نشترط شبكة
        // «متصلة بالإنترنت» له؛ الطلب نفسه يقرر.
        if (target.local) return;
        if (!isOnline(context)) {
            throw new AiException(
                    tr(target, "لا يوجد اتصال بالإنترنت الآن. تحقق من الشبكة ثم أعد المحاولة."),
                    false);
        }
    }

    private static HttpURLConnection openConnection(
            String url, String method, Target target, boolean stream, RequestHandle handle)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        if (handle != null) handle.connection = conn;
        conn.setRequestMethod(method);
        // لا تتبع إعادة توجيه: طلب يحمل مفتاح API لا ينتقل
        // لمضيف آخر بصمت؛ 3xx يظهر خطأً واضحاً للمستخدم
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(15000);
        // مهلة قراءة لكل مقطع بثّ/للرد الكامل، لا للطلب كله.
        conn.setReadTimeout(60000);
        conn.setDoOutput("POST".equals(method));
        if ("POST".equals(method)) {
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        }
        conn.setRequestProperty("Accept", stream ? "text/event-stream" : "application/json");
        if (target.gemini) {
            conn.setRequestProperty("x-goog-api-key", target.apiKey);
        } else if (!target.apiKey.isEmpty()) {
            // المفتاح في الترويسة فقط، أبداً في الرابط أو الجسم.
            conn.setRequestProperty("Authorization", "Bearer " + target.apiKey);
        }
        return conn;
    }

    private static void writeBody(HttpURLConnection conn, String body) throws Exception {
        OutputStream out = conn.getOutputStream();
        out.write(body.getBytes(StandardCharsets.UTF_8));
        out.flush();
        out.close();
    }

    /** طلب عادي كامل بسجل المحادثة (والرجوع عند فشل البثّ المبكر). */
    private static String sendPlain(
            Context context,
            Target target,
            String systemPrompt,
            List<ChatMessage> history,
            RequestHandle handle)
            throws AiException {
        checkKeyAndNetwork(context, target);
        HttpURLConnection conn = null;
        try {
            conn = openConnection(target.chatUrl, "POST", target, false, handle);
            writeBody(
                    conn,
                    AiLogic.buildChatRequestBody(
                            target.provider, target.model, systemPrompt, history, false));
            int status = conn.getResponseCode();
            String response =
                    readBody(
                            status >= 200 && status < 300
                                    ? conn.getInputStream()
                                    : conn.getErrorStream());
            if (status < 200 || status >= 300) {
                throw new AiException(
                        AiLogic.errorMessage(
                                target.provider, target.label, status, response, target.lang),
                        status != 401 && status != 403 && status != 429);
            }
            try {
                return AiLogic.parseResponseText(
                        target.provider, target.label, response, target.lang);
            } catch (IllegalArgumentException e) {
                throw new AiException(e.getMessage());
            }
        } catch (AiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw timeoutError(target);
        } catch (UnknownHostException e) {
            throw hostError(target);
        } catch (ConnectException e) {
            throw connectError(target);
        } catch (UnknownServiceException e) {
            throw cleartextError(target);
        } catch (SSLException e) {
            throw sslError(target);
        } catch (Exception e) {
            if (handle != null && handle.isCancelled()) {
                throw new AiException(tr(target, "أُوقف الطلب."), false);
            }
            throw genericError(target);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * بثّ SSE سطراً سطراً. partial يُملأ بما وصل حتى عند الخطأ/الإيقاف حتى يحفظه المستدعي. تحديث
     * الواجهة بمعدل مقيد لا مع كل مقطع صغير.
     */
    private static String sendStreaming(
            Context context,
            Target target,
            String systemPrompt,
            List<ChatMessage> history,
            RequestHandle handle,
            final StreamCallback callback,
            StringBuilder partial)
            throws AiException {
        HttpURLConnection conn = null;
        try {
            conn = openConnection(target.streamUrl, "POST", target, true, handle);
            writeBody(
                    conn,
                    AiLogic.buildChatRequestBody(
                            target.provider, target.model, systemPrompt, history, true));
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                String response = readBody(conn.getErrorStream());
                throw new AiException(
                        AiLogic.errorMessage(
                                target.provider, target.label, status, response, target.lang),
                        status != 401 && status != 403 && status != 429);
            }
            AiLogic.SseParser parser =
                    new AiLogic.SseParser(target.provider, target.label, target.lang);
            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            long totalChars = 0;
            long lastUiAt = 0;
            String line;
            while ((line = reader.readLine()) != null) {
                if (handle.isCancelled()) break;
                totalChars += line.length() + 1;
                if (totalChars > MAX_RESPONSE_BYTES) {
                    throw new AiException(
                            f(target, "وصل رد أطول من الحد المسموح من %s.", target.label), false);
                }
                String delta;
                try {
                    delta = parser.feedLine(line);
                } catch (IllegalArgumentException streamError) {
                    // حدث خطأ صريح من المزوّد أثناء البثّ.
                    throw new AiException(streamError.getMessage(), partial.length() == 0);
                }
                if (delta != null && !delta.isEmpty()) {
                    partial.append(delta);
                    if (partial.length() > MAX_TEXT_CHARS) break;
                    long now = System.currentTimeMillis();
                    if (now - lastUiAt >= DELTA_UI_INTERVAL_MS) {
                        lastUiAt = now;
                        deliverDelta(callback, partial.toString());
                    }
                }
                if (parser.isDone()) break;
            }
            if (!handle.isCancelled()) {
                try {
                    String tail = parser.finish();
                    if (tail != null && !tail.isEmpty()) partial.append(tail);
                } catch (IllegalArgumentException streamError) {
                    if (partial.length() == 0) {
                        throw new AiException(streamError.getMessage());
                    }
                    // وصل نص فعلي ثم خطأ أخير: نكتفي بما وصل.
                }
            }
            String text = partial.toString().trim();
            if (text.isEmpty() && !handle.isCancelled()) {
                // بثّ فارغ/غير مفهوم: فشل مبكر يستحق الرجوع لطلب عادي.
                throw new AiException(f(target, "وصل رد فارغ من %s.", target.label));
            }
            return text;
        } catch (AiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw timeoutError(target);
        } catch (UnknownHostException e) {
            throw hostError(target);
        } catch (ConnectException e) {
            throw connectError(target);
        } catch (UnknownServiceException e) {
            throw cleartextError(target);
        } catch (SSLException e) {
            throw sslError(target);
        } catch (Exception e) {
            if (handle.isCancelled()) {
                throw new AiException(tr(target, "أُوقف الطلب."), false);
            }
            throw genericError(target);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static AiException timeoutError(Target target) {
        return new AiException(
                f(
                        target,
                        "انتهت مهلة الاتصال بـ%s. الشبكة بطيئة أو الخدمة مشغولة — أعد المحاولة.%s",
                        target.label,
                        target.local
                                ? tr(
                                        target,
                                        " وللخادم المحلي تأكد أنه يعمل وأن الهاتف على نفس شبكة"
                                            + " Wi‑Fi.")
                                : ""));
    }

    private static AiException hostError(Target target) {
        return new AiException(
                f(
                        target,
                        "تعذّر الوصول إلى %s — تحقق من اتصال الإنترنت%s ثم أعد المحاولة.",
                        target.label,
                        tr(
                                target,
                                target.local
                                        ? " ومن عنوان الخادم المحلي (localhost يعني الهاتف نفسه؛"
                                              + " للكمبيوتر استخدم IP الشبكة المحلية)"
                                        : " ومن عنوان المزوّد")),
                false);
    }

    private static AiException connectError(Target target) {
        if (target.local) {
            return new AiException(
                    f(
                            target,
                            "رفض الخادم المحلي الاتصال أو لا يعمل الآن (%s). شغّل Ollama/LM Studio"
                                + " وفعّل خادمه المتوافق مع OpenAI، وتأكد من المنفذ والعنوان:"
                                + " localhost يعني الهاتف نفسه، وللكمبيوتر استخدم IP الشبكة المحلية"
                                + " وكن على نفس Wi‑Fi واسمح للخادم باتصالات الشبكة.",
                            target.label),
                    false);
        }
        return new AiException(
                f(
                        target,
                        "تعذّر الاتصال بـ%s — تحقق من الشبكة وعنوان المزوّد ثم أعد المحاولة.",
                        target.label),
                false);
    }

    private static AiException cleartextError(Target target) {
        return new AiException(
                f(
                        target,
                        "رفض أندرويد الاتصال غير المشفر http إلى %s قبل إرساله. إن كان خادماً"
                            + " محلياً فحدّث التطبيق لإصدار يسمح بـ http للمضيفات المحلية فقط، أو"
                            + " فعّل https في الخادم.",
                        target.label),
                false);
    }

    private static AiException sslError(Target target) {
        return new AiException(
                f(
                        target,
                        "فشل التحقق من شهادة https لدى %s — قد تكون الشهادة منتهية أو ذاتية التوقيع"
                            + " أو ساعة الجهاز غير مضبوطة. لا نتجاوز التحقق من الشهادات؛ صحّح"
                            + " الشهادة أو العنوان ثم أعد المحاولة.",
                        target.label),
                false);
    }

    private static AiException genericError(Target target) {
        return new AiException(
                f(
                        target,
                        "تعذّر إتمام الطلب إلى %s. تحقق من الاتصال والمفتاح واسم النموذج%s ثم أعد"
                            + " المحاولة.",
                        target.label,
                        AiLogic.isCustomSetting(target.provider)
                                ? tr(target, " وعنوان الأساس")
                                : ""));
    }

    private static String readBody(InputStream in) {
        if (in == null) return "";
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
                if (buffer.size() > MAX_RESPONSE_BYTES) break;
            }
            in.close();
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isOnline(Context context) {
        try {
            ConnectivityManager cm =
                    (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            return true; // دع الطلب نفسه يقرر
        }
    }

    // ---------- تسليم النتائج على الخيط الرئيسي ----------

    private static void deliverSuccess(final Callback callback, final String text) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onSuccess(text);
                    }
                });
    }

    private static void deliverError(final Callback callback, final String message) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onError(message);
                    }
                });
    }

    private static void deliverDelta(final StreamCallback callback, final String fullText) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onDelta(fullText);
                    }
                });
    }

    private static void deliverComplete(final StreamCallback callback, final String text) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onComplete(text);
                    }
                });
    }

    private static void deliverStreamError(
            final StreamCallback callback, final String message, final String partial) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onError(message, partial);
                    }
                });
    }

    private static void deliverCancelled(final StreamCallback callback, final String partial) {
        if (callback == null) return;
        MAIN.post(
                new Runnable() {
                    @Override
                    public void run() {
                        callback.onCancelled(partial);
                    }
                });
    }
}
