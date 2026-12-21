package io.github.asaso.mahami;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * منطق مزوّدي الذكاء الاصطناعي الخالص (بلا أندرويد) حتى يُختبر على JVM: بناء طلبات
 * Meta/Gemini/OpenAI، تحليل ردودها، رسائل أخطاء عربية، وسياق المهام واستخراج مهام مقترحة من رد
 * النموذج.
 *
 * <p>مفاتيح API لا تمرّ هنا إلا كوسيط لبناء الترويسات في AiClient، ولا تُكتب في أي نص يُصدَّر أو
 * يُسجَّل.
 */
public final class AiLogic {

    /**
     * قيمة إعداد مزوّد «مساعدي» الملغي (كانت محادثة عبر ملف مزامنة Drive؛ أُلغيت لعدم موثوقية تأخر
     * رفع/تنزيل Drive، والمحادثة مع المساعد الشخصي تستمر عبر واتساب). الثابت باقٍ للتوافق فقط: قيمة
     * محفوظة قديمة في AppPrefs.aiProvider وروتينات قديمة، ولا مسار واجهة يختاره بعد الآن — انظر
     * resolveDefaultProvider.
     */
    public static final String PROVIDER_ASSISTANT_SYNC = "muse";

    public static final String PROVIDER_META = "meta";
    public static final String PROVIDER_GEMINI = "gemini";
    public static final String PROVIDER_OPENAI = "openai";

    /**
     * بادئة قيمة إعداد مزوّد مخصص متوافق مع OpenAI (5.0): "custom:<id>" حيث id ثابت في
     * CustomProviders. القيمة نفسها تُستخدم provider في جدول chat_messages (نص حر) فسجل كل مزوّد
     * مخصص مستقل دون ترحيل قاعدة بيانات.
     */
    public static final String CUSTOM_PREFIX = "custom:";

    public static boolean isCustomSetting(String providerSetting) {
        return providerSetting != null
                && providerSetting.startsWith(CUSTOM_PREFIX)
                && providerSetting.length() > CUSTOM_PREFIX.length();
    }

    public static String customSetting(String customId) {
        return CUSTOM_PREFIX + (customId == null ? "" : customId);
    }

    /** معرّف المزوّد المخصص من قيمة الإعداد، أو null إن لم تكن مخصصة. */
    public static String customIdFromSetting(String providerSetting) {
        return isCustomSetting(providerSetting)
                ? providerSetting.substring(CUSTOM_PREFIX.length())
                : null;
    }

    /**
     * قيمة provider في جدول chat_messages لمحادثة مساعدي الشخصي. مختلفة عمداً عن
     * PROVIDER_ASSISTANT_SYNC ("muse") الخاصة بإعدادات المزوّد: ملف المزامنة وTaskDb يستخدمان
     * "claude" حصراً.
     */
    public static final String CHAT_PROVIDER_ASSISTANT_SYNC = "claude";

    /** أقصى عدد رسائل سجل تُرسل لمزوّد API في الطلب الواحد. */
    public static final int HISTORY_LIMIT = 20;

    /** يحوّل قيمة إعداد المزوّد إلى قيمة provider في جدول المحادثة. */
    public static String chatProviderFor(String providerSetting) {
        if (PROVIDER_ASSISTANT_SYNC.equals(providerSetting)) return CHAT_PROVIDER_ASSISTANT_SYNC;
        // meta / gemini / openai وcustom:<id> كما هي (نص حر في الجدول)
        return providerSetting;
    }

    public static boolean isAssistantSyncSetting(String providerSetting) {
        return PROVIDER_ASSISTANT_SYNC.equals(providerSetting);
    }

    /** المزوّدون المدمجون القابلون للاختيار في الواجهة: API فقط. */
    public static String[] builtinApiProviders() {
        return new String[] {PROVIDER_META, PROVIDER_GEMINI, PROVIDER_OPENAI};
    }

    public static boolean isBuiltinApiProvider(String providerSetting) {
        for (String known : builtinApiProviders()) {
            if (known.equals(providerSetting)) return true;
        }
        return false;
    }

    /**
     * اختيار مزوّد صالح للواجهة عند فتح المساعد: المحفوظ إن كان مزوّد API مدمجاً أو مخصصاً، وإلا
     * (محفوظ «مساعدي» الملغي/غير معروف/ فارغ) آخر مزوّد API مستخدم إن عُرف، وإلا Gemini إن وُجد
     * مفتاحه، وإلا أي مدمج له مفتاح (Meta ثم ChatGPT)، وإلا أول مدمج (Meta) حتى تظهر الرقائق
     * وإعدادات إدخال المفتاح بلا شاشة فارغة. قابلية المخصص (موجود/مفعّل) يتحقق منها المستدعي قبل
     * تمريره محفوظاً/أخيراً؛ هنا يُقبل شكلياً فقط.
     */
    public static String resolveDefaultProvider(
            String saved,
            String lastApiProvider,
            boolean metaHasKey,
            boolean geminiHasKey,
            boolean openAiHasKey) {
        if (isBuiltinApiProvider(saved) || isCustomSetting(saved)) {
            return saved;
        }
        if (isBuiltinApiProvider(lastApiProvider) || isCustomSetting(lastApiProvider)) {
            return lastApiProvider;
        }
        if (geminiHasKey) return PROVIDER_GEMINI;
        if (metaHasKey) return PROVIDER_META;
        if (openAiHasKey) return PROVIDER_OPENAI;
        return PROVIDER_META;
    }

    private AiLogic() {}

    /**
     * اسم عرض المزوّد. للمخصص يعيد وصفاً عاماً؛ الاسم الفعلي الذي كتبه المستخدم في CustomProviders
     * وتستخدمه الواجهة/العميل عبر النسخ ذات وسيط label أدناه.
     */
    public static String providerLabel(String provider) {
        return providerLabel(provider, "ar");
    }

    public static String providerLabel(String provider, String lang) {
        if (PROVIDER_META.equals(provider)) return "Meta AI";
        if (PROVIDER_GEMINI.equals(provider)) return "Gemini";
        if (PROVIDER_OPENAI.equals(provider)) return "ChatGPT";
        if (isCustomSetting(provider)) {
            return I18n.translate(lang, "المزوّد المخصص");
        }
        if (isAssistantSyncSetting(provider) || CHAT_PROVIDER_ASSISTANT_SYNC.equals(provider)) {
            return I18n.translate(lang, "مساعدي (أُلغي)");
        }
        return I18n.translate(lang, "مزوّد غير معروف");
    }

    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String f(String lang, String template, Object... args) {
        return AgentActionFormat.f(lang, template, args);
    }

    /** تاريخ التحقق من النماذج والأسعار المقترحة أدناه (تتغير مع الوقت). */
    public static final String MODELS_VERIFIED_ON = "2026-12-18";

    /**
     * الافتراضيات الحالية (4.2): الأرخص المناسب لكل مزوّد. gpt-5-mini أُوقف في OpenAI API بتاريخ
     * 2026-12-11، وgemini-2.5-flash مهمل ويُوجَّه إلى gemini-3.5-flash-lite، وMeta بلا طبقة مجانية
     * فالافتراضي أرخص نموذج مدفوع.
     */
    public static String defaultModel(String provider) {
        if (PROVIDER_META.equals(provider)) return "muse-ember-1.1";
        if (PROVIDER_GEMINI.equals(provider)) return "gemini-3.5-flash-lite";
        if (PROVIDER_OPENAI.equals(provider)) return "gpt-6-luna";
        return "";
    }

    /** الافتراضي القديم قبل 4.2، لغرض الترحيل لمرة واحدة فقط. */
    public static String legacyDefaultModel(String provider) {
        if (PROVIDER_META.equals(provider)) return "muse-spark-1.3";
        if (PROVIDER_GEMINI.equals(provider)) return "gemini-2.5-flash";
        if (PROVIDER_OPENAI.equals(provider)) return "gpt-5-mini";
        return "";
    }

    /**
     * ترحيل نموذج محفوظ: إن ساوى بالضبط الافتراضي القديم بُدِّل بالافتراضي الحالي، وأي نموذج مخصص
     * كتبه المستخدم يبقى كما هو. فارغ/غياب يعني الافتراضي الحالي. يُستدعى لمرة واحدة من AppPrefs
     * بعلم محفوظ، فاختيار نموذج قديم يدوياً بعد الترحيل (مثل muse-spark-1.3 الأقوى) لا يُمسّ.
     */
    public static String migratedModel(String provider, String saved) {
        String model = saved == null ? "" : saved.trim();
        if (model.isEmpty()) return defaultModel(provider);
        if (model.equals(legacyDefaultModel(provider))) {
            return defaultModel(provider);
        }
        return model;
    }

    /** نموذج مقترح في الإعدادات: وسم تكلفة وسعر تقريبي لكل مليون توكن. */
    public static final class ModelOption {
        public final String id;
        public final String badge; // مجاني / رخيص مدفوع / أقوى مدفوع
        public final String price; // تقريبي، إدخال/إخراج لكل مليون توكن

        public ModelOption(String id, String badge, String price) {
            this.id = id;
            this.badge = badge;
            this.price = price;
        }
    }

    /** نماذج مقترحة قابلة للاختيار بضغطة، والحقل يبقى قابلاً للتحرير. */
    public static List<ModelOption> suggestedModels(String provider) {
        return suggestedModels(provider, "ar");
    }

    public static List<ModelOption> suggestedModels(String provider, String lang) {
        List<ModelOption> out = new ArrayList<>();
        if (PROVIDER_GEMINI.equals(provider)) {
            out.add(
                    new ModelOption(
                            "gemini-3.5-flash-lite",
                            tr(lang, "مجاني"),
                            tr(lang, "0$ ضمن حدود الطبقة المجانية (تُرى في AI Studio)")));
            out.add(
                    new ModelOption(
                            "gemini-3.1-flash-lite",
                            tr(lang, "مجاني"),
                            tr(lang, "0$ ضمن حدود الطبقة المجانية")));
            out.add(
                    new ModelOption(
                            "gemini-3.6-flash",
                            tr(lang, "مجاني"),
                            tr(lang, "0$ ضمن حدود الطبقة المجانية، بحدّ يومي أقل (~20 طلباً)")));
        } else if (PROVIDER_OPENAI.equals(provider)) {
            out.add(
                    new ModelOption(
                            "gpt-6-luna",
                            tr(lang, "رخيص مدفوع"),
                            tr(lang, "نحو 0.10$ إدخال / 0.50$ إخراج لكل مليون توكن")));
            out.add(
                    new ModelOption(
                            "gpt-6.1-terra",
                            tr(lang, "أقوى مدفوع"),
                            tr(lang, "نحو 1$ إدخال / 5$ إخراج لكل مليون توكن")));
        } else if (PROVIDER_META.equals(provider)) {
            out.add(
                    new ModelOption(
                            "muse-ember-1.1",
                            tr(lang, "رخيص مدفوع"),
                            tr(lang, "نحو 0.07$ إدخال / 0.35$ إخراج لكل مليون توكن")));
            out.add(
                    new ModelOption(
                            "muse-spark-1.3",
                            tr(lang, "أقوى مدفوع"),
                            tr(lang, "نحو 1.25$ إدخال / 4.25$ إخراج لكل مليون توكن")));
        }
        return out;
    }

    /** شرح قصير صادق لتكلفة كل مزوّد ومصدر مفتاحه، داخل الإعدادات. */
    public static String providerGuidance(String provider) {
        return providerGuidance(provider, "ar");
    }

    public static String providerGuidance(String provider, String lang) {
        if (PROVIDER_GEMINI.equals(provider)) {
            return tr(
                    lang,
                    "المجاني الحقيقي: أنشئ مفتاحاً من Google AI Studio دون بطاقة أو فوترة، وستعمل"
                        + " نماذج Flash-Lite ضمن حدود الطبقة المجانية لمشروعك (تُرى في AI Studio"
                        + " وقد تتغير). إن بلغت الحدّ انتظر أو بدّل النموذج.");
        }
        if (PROVIDER_OPENAI.equals(provider)) {
            return tr(
                    lang,
                    "OpenAI API ليست مجانية عموماً: تحتاج رصيد API مدفوعاً مسبقاً (حدّ أدنى 5$) في"
                        + " platform.openai.com، واشتراك ChatGPT منفصل ولا يمنح رصيد API."
                        + " gpt-6-luna هو الأرخص حالياً للمهام اليومية.");
        }
        if (PROVIDER_META.equals(provider)) {
            return tr(
                    lang,
                    "Meta Model API مدفوع بالاستخدام ولا طبقة مجانية حالياً. أنشئ المفتاح من لوحة"
                        + " Meta للمطورين، وmuse-ember-1.1 هو الأرخص حالياً.");
        }
        if (isCustomSetting(provider)) {
            return tr(
                    lang,
                    "مزوّد مخصص متوافق مع OpenAI API بعنوان ومفتاح من حسابك لدى تلك الخدمة. الأسعار"
                        + " وأي طبقة مجانية لدى المزوّد وتتغير؛ الخادم المحلي (Ollama/LM Studio)"
                        + " يحتاج تشغيله على نفس الجهاز/الشبكة.");
        }
        return tr(
                lang,
                "أُلغي مزوّد مساعدي داخل التطبيق لعدم موثوقية تأخر رفع/تنزيل Drive؛ المحادثة مع"
                    + " مساعدك الشخصي تستمر عبر واتساب، ومزامنة المهام عبر Drive تعمل كالمعتاد."
                    + " اختر مزوّد API بمفتاحك للمحادثة هنا.");
    }

    /** رابط صفحة الحصول على مفتاح المزوّد، أو null لغير المدمجين. */
    public static String keyUrl(String provider) {
        if (PROVIDER_GEMINI.equals(provider)) {
            return "https://aistudio.google.com/apikey";
        }
        if (PROVIDER_OPENAI.equals(provider)) {
            return "https://platform.openai.com/api-keys";
        }
        if (PROVIDER_META.equals(provider)) {
            return "https://dev.meta.ai/docs/authentication";
        }
        return null;
    }

    /**
     * هل هو مزوّد API مباشر؟ المخصص كذلك، وقيمة مساعدي الملغية وحدها تعيد false للتوافق مع مسارات
     * قديمة خارج الواجهة؛ وإن كان مفتاحه اختيارياً عملياً عند خادم محلي بلا مصادقة — يقرر
     * العميل/الواجهة ذلك من العنوان المحلي، لا من هذه الدالة.
     */
    public static boolean needsApiKey(String provider) {
        return !PROVIDER_ASSISTANT_SYNC.equals(provider);
    }

    /** حزمة تطبيق المزوّد للمشاركة الموجهة دون مفتاح، أو null. */
    public static String providerAppPackage(String provider) {
        if (PROVIDER_OPENAI.equals(provider)) return "com.openai.chatgpt";
        if (PROVIDER_GEMINI.equals(provider)) return "com.google.android.apps.bard";
        return null; // Meta AI وغير المدمجين: منتقي المشاركة العام
    }

    public static String endpoint(String provider, String model) {
        if (PROVIDER_META.equals(provider)) {
            return "https://api.meta.ai/v1/chat/completions";
        }
        if (PROVIDER_OPENAI.equals(provider)) {
            return "https://api.openai.com/v1/chat/completions";
        }
        if (PROVIDER_GEMINI.equals(provider)) {
            String m =
                    model == null || model.trim().isEmpty() ? defaultModel(provider) : model.trim();
            try {
                m = URLEncoder.encode(m, "UTF-8").replace("+", "%20");
            } catch (UnsupportedEncodingException ignored) {
                // UTF-8 مضمون في Java
            }
            // المفتاح في ترويسة x-goog-api-key، لا في الرابط أبداً.
            return "https://generativelanguage.googleapis.com/v1beta/models/"
                    + m
                    + ":generateContent";
        }
        if (isCustomSetting(provider)) {
            // عنوان المخصص في CustomProviders لا هنا.
            throw new IllegalArgumentException("عنوان المزوّد المخصص يُبنى في CustomProviders");
        }
        throw new IllegalArgumentException("مزوّد غير معروف: " + provider);
    }

    /**
     * نقطة نهاية البثّ التدريجي (SSE): Gemini له مسار خاص، وMeta/OpenAI يستخدمان النقطة نفسها مع
     * stream:true في الجسم. المفتاح لا يدخل الرابط أبداً (ترويسة فقط في AiClient).
     */
    public static String streamEndpoint(String provider, String model) {
        if (PROVIDER_GEMINI.equals(provider)) {
            String base = endpoint(provider, model); // .../models/<model>:generateContent
            return base.replace(":generateContent", ":streamGenerateContent") + "?alt=sse";
        }
        return endpoint(provider, model);
    }

    /** جسم طلب JSON لرسالة واحدة (اختبار الاتصال والتوافق مع 3.0). */
    public static String buildRequestBody(
            String provider, String model, String systemPrompt, String userPrompt) {
        List<ChatMessage> single = new ArrayList<>();
        single.add(
                new ChatMessage(
                        null,
                        chatProviderFor(provider),
                        "user",
                        userPrompt == null ? "" : userPrompt,
                        0));
        return buildChatRequestBody(provider, model, systemPrompt, single, false);
    }

    /**
     * آخر رسائل سجل صالحة للإرسال: أدوار user/assistant فقط ونص غير فارغ، بحد أقصى limit رسالة
     * (الأحدث)، بالترتيب الزمني كما وردت.
     */
    public static List<ChatMessage> trimHistory(List<ChatMessage> history, int limit) {
        List<ChatMessage> valid = new ArrayList<>();
        if (history != null) {
            for (ChatMessage m : history) {
                if (m == null || m.text == null || m.text.trim().isEmpty()) continue;
                if (!"user".equals(m.role) && !"assistant".equals(m.role)) continue;
                valid.add(m);
            }
        }
        int cap = Math.max(1, limit);
        if (valid.size() > cap) {
            return new ArrayList<>(valid.subList(valid.size() - cap, valid.size()));
        }
        return valid;
    }

    /**
     * جسم طلب محادثة بسجل لكل مزوّد. systemPrompt (ومعه سياق المهام الاختياري) يذهب كرسالة نظام /
     * systemInstruction، ثم آخر HISTORY_LIMIT رسالة. لا يحتوي الجسم أي مفتاح API أبداً.
     */
    public static String buildChatRequestBody(
            String provider,
            String model,
            String systemPrompt,
            List<ChatMessage> history,
            boolean stream) {
        String m = model == null || model.trim().isEmpty() ? defaultModel(provider) : model.trim();
        String system = systemPrompt == null ? "" : systemPrompt;
        List<ChatMessage> messages = trimHistory(history, HISTORY_LIMIT);
        if (PROVIDER_GEMINI.equals(provider)) {
            StringBuilder sb = new StringBuilder("{");
            if (!system.isEmpty()) {
                sb.append("\"systemInstruction\":{\"parts\":[{\"text\":")
                        .append(SyncJson.quote(system))
                        .append("}]},");
            }
            sb.append("\"contents\":[");
            for (int i = 0; i < messages.size(); i++) {
                ChatMessage msg = messages.get(i);
                if (i > 0) sb.append(",");
                // دور المساعد عند Gemini اسمه model لا assistant.
                sb.append("{\"role\":")
                        .append(SyncJson.quote("assistant".equals(msg.role) ? "model" : "user"))
                        .append(",\"parts\":[{\"text\":")
                        .append(SyncJson.quote(msg.text))
                        .append("}");
                if (msg.aiImages != null) {
                    for (String image : msg.aiImages) {
                        sb.append(
                                        ",{\"inline_data\":{"
                                                + "\"mime_type\":\"image/jpeg\","
                                                + "\"data\":")
                                .append(SyncJson.quote(image))
                                .append("}}");
                    }
                }
                sb.append("]}");
            }
            sb.append("]}");
            return sb.toString();
        }
        if (!PROVIDER_META.equals(provider)
                && !PROVIDER_OPENAI.equals(provider)
                && !isCustomSetting(provider)) {
            throw new IllegalArgumentException("مزوّد غير معروف: " + provider);
        }
        return buildOpenAiChatBody(m, system, messages, stream);
    }

    /**
     * جسم طلب متوافق مع OpenAI (Meta/OpenAI وكل مزوّد مخصص): model + messages بنظام اختياري أولاً +
     * stream عند الطلب. لا temperature/top_p حتى لا نتعارض مع نماذج ترفضها، ولا مفتاح API في الجسم
     * أبداً.
     */
    public static String buildOpenAiChatBody(
            String model, String systemPrompt, List<ChatMessage> history, boolean stream) {
        String m = model == null ? "" : model.trim();
        String system = systemPrompt == null ? "" : systemPrompt;
        List<ChatMessage> messages = trimHistory(history, HISTORY_LIMIT);
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"model\":").append(SyncJson.quote(m)).append(",\"messages\":[");
        boolean first = true;
        if (!system.isEmpty()) {
            sb.append("{\"role\":\"system\",\"content\":")
                    .append(SyncJson.quote(system))
                    .append("}");
            first = false;
        }
        for (ChatMessage msg : messages) {
            if (!first) sb.append(",");
            first = false;
            sb.append("{\"role\":").append(SyncJson.quote(msg.role)).append(",\"content\":");
            if (msg.aiImages == null || msg.aiImages.isEmpty()) {
                sb.append(SyncJson.quote(msg.text));
            } else {
                sb.append("[{\"type\":\"text\",\"text\":")
                        .append(SyncJson.quote(msg.text))
                        .append("}");
                for (String image : msg.aiImages) {
                    sb.append(",{\"type\":\"image_url\"," + "\"image_url\":{\"url\":")
                            .append(SyncJson.quote("data:image/jpeg;base64," + image))
                            .append("}}");
                }
                sb.append("]");
            }
            sb.append("}");
        }
        sb.append("]");
        if (stream) sb.append(",\"stream\":true");
        sb.append("}");
        return sb.toString();
    }

    /** توافق قديم: هل آخر رسالة من المستخدم بلا رد بعدها؟ */
    public static boolean waitingForReply(List<ChatMessage> history) {
        return waitingForReply(history, null);
    }

    /**
     * 6.3: كالسابق لكن رسالة مستخدم أُلغي طلب ردها (علم cancelled محلياً أو معرّفها في
     * chat_cancelled) لا تُبقي حالة الانتظار ولا زر الإيقاف. رسالة أحدث غير ملغاة بعدها تعيد
     * الانتظار كالمعتاد.
     */
    public static boolean waitingForReply(
            List<ChatMessage> history, java.util.Set<String> cancelledIds) {
        return latestPendingUserMessage(history, cancelledIds) != null;
    }

    /** أحدث رسالة مستخدم بلا رد وبلا إلغاء، أو null (هدف زر «إيقاف»). */
    public static ChatMessage latestPendingUserMessage(
            List<ChatMessage> history, java.util.Set<String> cancelledIds) {
        if (history == null || history.isEmpty()) return null;
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage m = history.get(i);
            if (m == null || m.text == null || m.text.trim().isEmpty()) continue;
            if (!"user".equals(m.role)) return null;
            return isCancelled(m, cancelledIds) ? null : m;
        }
        return null;
    }

    public static boolean isCancelled(ChatMessage m, java.util.Set<String> cancelledIds) {
        return m != null
                && (m.cancelled
                        || (cancelledIds != null
                                && m.uuid != null
                                && cancelledIds.contains(m.uuid)));
    }

    /**
     * هل هذا الرد جاء بعد رسالة مستخدم ملغاة مباشرة (وصل قبل أن يصل الإلغاء للمساعد)؟ يُعرض مع
     * تنبيه وخيار إخفاء محلي.
     */
    public static boolean replyAfterCancelled(
            List<ChatMessage> history, int index, java.util.Set<String> cancelledIds) {
        if (history == null || index <= 0 || index >= history.size()) return false;
        ChatMessage reply = history.get(index);
        if (reply == null || "user".equals(reply.role)) return false;
        for (int i = index - 1; i >= 0; i--) {
            ChatMessage m = history.get(i);
            if (m == null || m.text == null || m.text.trim().isEmpty()) continue;
            return "user".equals(m.role) && isCancelled(m, cancelledIds);
        }
        return false;
    }

    /** يستخرج نص الرد من جسم استجابة المزوّد. */
    public static String parseResponseText(String provider, String json) {
        return parseResponseText(provider, providerLabel(provider), json);
    }

    /** كالسابق لكن باسم عرض صريح (اسم المزوّد المخصص الذي كتبه المستخدم). */
    public static String parseResponseText(String provider, String label, String json) {
        return parseResponseText(provider, label, json, "ar");
    }

    public static String parseResponseText(
            String provider, String label, String json, String lang) {
        String display =
                label == null || label.trim().isEmpty()
                        ? providerLabel(provider, lang)
                        : label.trim();
        Object root = parseJson(json, lang);
        if (!(root instanceof Map)) {
            throw new IllegalArgumentException(f(lang, "رد غير متوقع من %s", display));
        }
        Map<?, ?> map = (Map<?, ?>) root;
        StringBuilder out = new StringBuilder();
        if (PROVIDER_GEMINI.equals(provider)) {
            Object candidates = map.get("candidates");
            if (candidates instanceof List && !((List<?>) candidates).isEmpty()) {
                Object first = ((List<?>) candidates).get(0);
                if (first instanceof Map) {
                    Object content = ((Map<?, ?>) first).get("content");
                    if (content instanceof Map) {
                        Object parts = ((Map<?, ?>) content).get("parts");
                        if (parts instanceof List) {
                            for (Object part : (List<?>) parts) {
                                if (part instanceof Map) {
                                    Object text = ((Map<?, ?>) part).get("text");
                                    if (text instanceof String) out.append((String) text);
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Object choices = map.get("choices");
            if (choices instanceof List && !((List<?>) choices).isEmpty()) {
                Object first = ((List<?>) choices).get(0);
                if (first instanceof Map) {
                    Object message = ((Map<?, ?>) first).get("message");
                    if (message instanceof Map) {
                        Object content = ((Map<?, ?>) message).get("content");
                        if (content instanceof String) {
                            out.append((String) content);
                        } else if (content instanceof List) {
                            for (Object part : (List<?>) content) {
                                if (part instanceof Map) {
                                    Object text = ((Map<?, ?>) part).get("text");
                                    if (text instanceof String) out.append((String) text);
                                }
                            }
                        }
                    }
                }
            }
        }
        String text = out.toString().trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(
                    f(lang, "وصل رد فارغ من %s — جرّب مرة أخرى أو بدّل النموذج.", display));
        }
        return text;
    }

    // ---------- بثّ SSE التدريجي (منطق خالص قابل لاختبار JVM) ----------

    /**
     * يستخرج مقطع النص الجديد من حمولة حدث SSE واحد (ما بعد "data:"). يعيد null عند [DONE] أو حدث
     * بلا نص (نبضات/أدوار فقط)، ويرمي IllegalArgumentException عند حدث خطأ صريح من المزوّد أو JSON
     * ناقص/تالف — والمستدعي يقرر التجاهل أو الرجوع لطلب عادي.
     */
    public static String parseSseData(String provider, String data) {
        return parseSseData(provider, providerLabel(provider), data);
    }

    /** كالسابق لكن باسم عرض صريح للمزوّد المخصص. */
    public static String parseSseData(String provider, String label, String data) {
        return parseSseData(provider, label, data, "ar");
    }

    public static String parseSseData(String provider, String label, String data, String lang) {
        String display =
                label == null || label.trim().isEmpty()
                        ? providerLabel(provider, lang)
                        : label.trim();
        if (data == null) return null;
        String payload = data.trim();
        if (payload.isEmpty() || "[DONE]".equals(payload)) return null;
        Object root = parseJson(payload, lang);
        if (!(root instanceof Map)) return null;
        Map<?, ?> map = (Map<?, ?>) root;
        if (map.get("error") != null) {
            String detail = extractErrorDetail(payload);
            throw new IllegalArgumentException(
                    detail.isEmpty() ? f(lang, "أبلغ %s عن خطأ أثناء البثّ.", display) : detail);
        }
        StringBuilder out = new StringBuilder();
        if (PROVIDER_GEMINI.equals(provider)) {
            Object candidates = map.get("candidates");
            if (candidates instanceof List && !((List<?>) candidates).isEmpty()) {
                Object first = ((List<?>) candidates).get(0);
                if (first instanceof Map) {
                    Object content = ((Map<?, ?>) first).get("content");
                    if (content instanceof Map) {
                        appendPartsText(out, ((Map<?, ?>) content).get("parts"));
                    }
                }
            }
        } else {
            Object choices = map.get("choices");
            if (choices instanceof List && !((List<?>) choices).isEmpty()) {
                Object first = ((List<?>) choices).get(0);
                if (first instanceof Map) {
                    Map<?, ?> choice = (Map<?, ?>) first;
                    Object delta = choice.get("delta");
                    if (delta instanceof Map) {
                        appendContentText(out, ((Map<?, ?>) delta).get("content"));
                    }
                    if (out.length() == 0) {
                        // بعض المزوّدين يرسلون message كاملة بدل delta.
                        Object message = choice.get("message");
                        if (message instanceof Map) {
                            appendContentText(out, ((Map<?, ?>) message).get("content"));
                        }
                    }
                }
            }
        }
        return out.length() == 0 ? null : out.toString();
    }

    private static void appendPartsText(StringBuilder out, Object parts) {
        if (!(parts instanceof List)) return;
        for (Object part : (List<?>) parts) {
            if (part instanceof Map) {
                Object text = ((Map<?, ?>) part).get("text");
                if (text instanceof String) out.append((String) text);
            }
        }
    }

    private static void appendContentText(StringBuilder out, Object content) {
        if (content instanceof String) {
            out.append((String) content);
        } else if (content instanceof List) {
            appendPartsText(out, content);
        }
    }

    /**
     * محلّل SSE سطراً سطراً: يجمع أسطر data: المتعددة لحدث واحد (تُفصل عادة بسطر فارغ)، ويتحمّل
     * غياب السطر الفارغ إن اكتمل JSON الحدث، ويتجاهل التعليقات (:) وأسطر event:/id:/retry:. المقطع
     * الناقص في النهاية يُتجاهل بهدوء في finish().
     */
    public static final class SseParser {
        private final String provider;
        private final String label;
        private final String lang;
        private final StringBuilder pending = new StringBuilder();
        private boolean done = false;

        public SseParser(String provider) {
            this(provider, providerLabel(provider));
        }

        /** باسم عرض صريح للمزوّد المخصص (لرسائل خطأ البثّ). */
        public SseParser(String provider, String label) {
            this(provider, label, "ar");
        }

        public SseParser(String provider, String label, String lang) {
            this.provider = provider;
            this.label = label;
            this.lang = lang;
        }

        public boolean isDone() {
            return done;
        }

        /** يغذّي سطراً واحداً؛ يعيد مقطع النص الجديد أو null. */
        public String feedLine(String line) {
            if (line == null) return null;
            String trimmedEnd = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
            if (trimmedEnd.trim().isEmpty()) {
                return dispatch();
            }
            if (trimmedEnd.startsWith(":")) return null; // تعليق/نبضة
            String payload = null;
            if (trimmedEnd.startsWith("data:")) {
                payload = trimmedEnd.substring(5);
                if (payload.startsWith(" ")) payload = payload.substring(1);
            } else if (trimmedEnd.startsWith("event:")
                    || trimmedEnd.startsWith("id:")
                    || trimmedEnd.startsWith("retry:")) {
                return null;
            } else if (trimmedEnd.trim().startsWith("{") || "[DONE]".equals(trimmedEnd.trim())) {
                payload = trimmedEnd.trim(); // JSON خام دون بادئة data:
            } else {
                return null; // سطر غير معروف: تجاهل
            }
            if (pending.length() > 0) pending.append("\n");
            pending.append(payload);
            // إن اكتمل الحدث ([DONE] أو JSON سليم) نصرفه فوراً دون
            // انتظار سطر فارغ قد لا يرسله المزوّد بين الأحداث.
            String buffered = pending.toString().trim();
            if ("[DONE]".equals(buffered)) {
                return dispatch();
            }
            try {
                parseJson(buffered, lang);
                return dispatch();
            } catch (IllegalArgumentException incomplete) {
                return null; // مقطع ناقص: ننتظر بقية أسطر data:
            }
        }

        /** صرف ما تبقّى عند إغلاق التيار؛ الناقص يُتجاهل دون خطأ. */
        public String finish() {
            try {
                return dispatch();
            } catch (IllegalArgumentException incomplete) {
                pending.setLength(0);
                return null;
            }
        }

        private String dispatch() {
            if (pending.length() == 0) return null;
            String payload = pending.toString();
            pending.setLength(0);
            if ("[DONE]".equals(payload.trim())) {
                done = true;
                return null;
            }
            return parseSseData(provider, label, payload, lang);
        }
    }

    /**
     * رسالة خطأ عربية مفهومة من رمز HTTP وجسم الخطأ. لا تتضمن المفتاح أبداً، ولا نعرض جسم الخطأ
     * الخام كاملاً.
     */
    public static String errorMessage(String provider, int status, String body) {
        return errorMessage(provider, providerLabel(provider), status, body);
    }

    /** كالسابق لكن باسم عرض صريح (اسم المزوّد المخصص). */
    public static String errorMessage(
            String provider, String displayLabel, int status, String body) {
        return errorMessage(provider, displayLabel, status, body, "ar");
    }

    public static String errorMessage(
            String provider, String displayLabel, int status, String body, String lang) {
        String label =
                displayLabel == null || displayLabel.trim().isEmpty()
                        ? providerLabel(provider, lang)
                        : displayLabel.trim();
        String detail = extractErrorDetail(body);
        String lower = (body == null ? "" : body).toLowerCase();
        if (status == 401) {
            if (isCustomSetting(provider)) {
                return f(
                        lang,
                        "رفض %s المفتاح (401). تأكد أنه مفتاح API من حسابك لدى هذه الخدمة منسوخ"
                            + " كاملاً دون مسافات، وأن العنوان لخدمتها لا لغيرها. الخادم المحلي قد"
                            + " لا يحتاج مفتاحاً أصلاً أو يحتاج تفعيل المصادقة فيه. لم يُعرض مفتاحك"
                            + " في هذه الرسالة.",
                        label);
            }
            return f(
                    lang,
                    "المفتاح غير صالح لدى %s (401). تأكد أنه منسوخ كاملاً دون مسافات وأنه مفتاح API"
                        + " من حسابك لدى المزوّد لا كلمة مرور، ثم احفظه وجرّب «اختبار الاتصال». لم"
                        + " يُعرض مفتاحك في هذه الرسالة.",
                    label);
        }
        if (status == 403) {
            return f(
                    lang,
                    "رفض %s الوصول (403): قد يكون المفتاح بلا صلاحية لهذا النموذج أو الحساب غير"
                        + " مفعّل أو الخدمة غير متاحة لمنطقتك. راجع حسابك لدى المزوّد أو جرّب"
                        + " Gemini المجاني أو مزوّداً آخر.",
                    label);
        }
        if (status == 429) {
            return rateLimitMessage(provider, label, lower, lang);
        }
        if (status == 404 || (status == 400 && looksLikeMissingModel(lower))) {
            if (isCustomSetting(provider)) {
                return f(
                        lang,
                        "النموذج أو المسار غير متاح لدى %s (%s) — ربما اسم النموذج غير موجود في"
                            + " حسابك أو عنوان الأساس ناقص/زائد مقطعاً. اضغط «جلب النماذج» في"
                            + " الإعدادات واختر من القائمة، وتأكد من العنوان، ثم «اختبار"
                            + " الاتصال».%s",
                        label,
                        status,
                        detail.isEmpty() ? "" : f(lang, " تفاصيل المزوّد: %s", detail));
            }
            return f(
                    lang,
                    "النموذج المطلوب غير متاح لدى %s (%s) — ربما أُوقف أو تغيّر اسمه. اختر من"
                        + " النماذج المقترحة في الإعدادات، والبديل الحالي المقترح: %s، ثم احفظ"
                        + " وجرّب «اختبار الاتصال».",
                    label,
                    status,
                    defaultModel(provider));
        }
        if (status == 400) {
            return f(
                    lang,
                    "رفض %s الطلب (400)%s راجع اسم النموذج ونص الطلب.",
                    label,
                    detail.isEmpty() ? "." : ": " + detail);
        }
        if (status >= 500) {
            return f(lang, "خدمة %s غير متاحة مؤقتاً (%s). جرّب بعد قليل.", label, status);
        }
        return f(
                lang,
                "تعذّر الطلب إلى %s (رمز %s)%s",
                label,
                status,
                detail.isEmpty() ? "." : ": " + detail);
    }

    /** 429 يختلف معناه: حدّ طبقة مجانية عند Gemini، ورصيد عند OpenAI. */
    private static String rateLimitMessage(
            String provider, String label, String lowerBody, String lang) {
        boolean quota =
                lowerBody.contains("insufficient_quota")
                        || lowerBody.contains("billing")
                        || lowerBody.contains("credit")
                        || lowerBody.contains("quota")
                        || lowerBody.contains("exceeded your current");
        if (PROVIDER_GEMINI.equals(provider)) {
            return tr(
                    lang,
                    "بلغت حدّ الطبقة المجانية لدى Gemini (429) — حدّ طلبات بالدقيقة أو باليوم"
                        + " لمشروعك. انتظر قليلاً أو بدّل لنموذج Flash-Lite آخر من الإعدادات أو"
                        + " راجع حدود مشروعك في AI Studio، أو بدّل لمزوّد API آخر بمفتاحك.");
        }
        if (PROVIDER_OPENAI.equals(provider) && quota) {
            return tr(
                    lang,
                    "نفد رصيد OpenAI API أو لا يوجد رصيد (429). رصيد API منفصل عن اشتراك ChatGPT"
                        + " ولا يمنحه الاشتراك؛ أضف رصيداً مدفوعاً مسبقاً (حدّ أدنى 5$) من"
                        + " platform.openai.com، أو استخدم Gemini المجاني بمفتاح AI Studio، أو"
                        + " مزوّداً مخصصاً.");
        }
        if (PROVIDER_OPENAI.equals(provider)) {
            return tr(
                    lang,
                    "بلغت حدّ الطلبات لدى ChatGPT (429). انتظر قليلاً ثم أعد المحاولة؛ وإن تكرر"
                        + " فغالباً رصيد API منتهٍ (وهو منفصل عن اشتراك ChatGPT). البديل المجاني:"
                        + " Gemini بمفتاح AI Studio أو مزوّد مخصص.");
        }
        if (PROVIDER_META.equals(provider)) {
            return tr(
                    lang,
                    "بلغت حدّ الاستخدام لدى Meta AI (429) — الخدمة مدفوعة بالاستخدام، فراجع"
                        + " رصيد/حدود حسابك في لوحة Meta أو انتظر قليلاً. البديل المجاني: Gemini"
                        + " بمفتاح AI Studio أو مزوّد مخصص.");
        }
        // مزوّد مخصص: الحدّ والرصيد والطبقة المجانية لدى خدمته.
        return f(
                lang,
                "بلغت حدّ الاستخدام لدى %s (429) — حدّ طلبات أو رصيد أو طبقة مجانية لدى تلك الخدمة."
                    + " انتظر قليلاً أو راجع حسابك وخطتك لديها، أو بدّل النموذج/المزوّد.",
                label);
    }

    private static boolean looksLikeMissingModel(String lowerBody) {
        return lowerBody.contains("model")
                && (lowerBody.contains("not found")
                        || lowerBody.contains("not_found")
                        || lowerBody.contains("does not exist")
                        || lowerBody.contains("deprecated")
                        || lowerBody.contains("retired")
                        || lowerBody.contains("unsupported"));
    }

    private static String extractErrorDetail(String body) {
        if (body == null || body.trim().isEmpty()) return "";
        try {
            Object root = parseJson(body);
            if (root instanceof Map) {
                Object error = ((Map<?, ?>) root).get("error");
                if (error instanceof Map) {
                    Object message = ((Map<?, ?>) error).get("message");
                    if (message instanceof String) return trimDetail((String) message);
                } else if (error instanceof String) {
                    return trimDetail((String) error);
                }
                Object message = ((Map<?, ?>) root).get("message");
                if (message instanceof String) return trimDetail((String) message);
            }
        } catch (RuntimeException ignored) {
            // جسم غير JSON: لا نعرضه خاماً
        }
        return "";
    }

    private static String trimDetail(String s) {
        String t = redactSecrets(s.trim());
        return t.length() > 200 ? t.substring(0, 200) + "…" : t;
    }

    /**
     * لا يظهر أي مفتاح في رسالة خطأ حتى لو أعاده المزوّد في جسمه: أنماط مفاتيح معروفة
     * (OpenAI/OpenRouter/Anthropic بصيغة sk-، Gemini، Meta، Groq، xAI، Perplexity، Hugging Face)
     * وأي قيمة تلي api_key/authorization صراحة.
     */
    public static String redactSecrets(String s) {
        if (s == null) return "";
        return s.replaceAll("sk-[A-Za-z0-9_\\-]{8,}", "sk-…")
                .replaceAll("AIza[A-Za-z0-9_\\-]{8,}", "AIza…")
                .replaceAll("LLM_[A-Za-z0-9_\\-]{8,}", "LLM_…")
                .replaceAll("gsk_[A-Za-z0-9_\\-]{8,}", "gsk_…")
                .replaceAll("xai-[A-Za-z0-9_\\-]{8,}", "xai-…")
                .replaceAll("pplx-[A-Za-z0-9_\\-]{8,}", "pplx-…")
                .replaceAll("hf_[A-Za-z0-9_\\-]{8,}", "hf_…")
                // Bearer أولاً: وإلا حجب نمط authorization كلمة
                // Bearer وترك الرمز نفسه ظاهراً بعدها.
                .replaceAll("(?i)bearer\\s+[A-Za-z0-9_\\-\\.]{8,}", "Bearer …")
                // رموز OAuth/JWT ومفاتيح منصات أخرى (6.13-beta):
                // تسري عادة في رسائل خطأ/سجل أعطال قابل للمشاركة
                .replaceAll("ya29\\.[A-Za-z0-9_\\-]{8,}", "ya29.…")
                .replaceAll(
                        "eyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{4,}" + "\\.[A-Za-z0-9_\\-]{4,}",
                        "eyJ…")
                .replaceAll("(ghp_|gho_|github_pat_)[A-Za-z0-9_]{8,}", "$1…")
                .replaceAll("xox[baprs]-[A-Za-z0-9\\-]{8,}", "xox…")
                .replaceAll(
                        "(?i)(api[-_ ]?key|authorization|access_token"
                                + "|refresh_token|id_token|client_secret|password"
                                + "|secret|token|pin)"
                                + "(\\s*[:=]\\s*)[^\\s,;\"']+",
                        "$1$2…")
                // روابط محتوى SAF قد تكشف مسار/حساب الملف
                .replaceAll("content://[^\\s\"']+", "content://…");
    }

    private static Object parseJson(String json) {
        return parseJson(json, "ar");
    }

    private static Object parseJson(String json, String lang) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "رد فارغ من المزوّد"));
        }
        try {
            return new SyncJson.Parser(json.trim()).parse();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(tr(lang, "تعذّر فهم رد المزوّد (JSON غير سليم)"));
        }
    }

    // ---------- سياق المهام والطلبات الجاهزة ----------

    /**
     * سياق مهام مختصر يُرفق بالطلب عند تفعيل الخيار: العنوان والأولوية والتاريخ والحالة فقط — دون
     * ملاحظات، تقليلاً لما يغادر الجهاز.
     */
    public static String buildTasksContext(List<Task> tasks) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (Task t : tasks) {
            if (t.deleted) continue;
            count++;
            sb.append("- ").append(t.title == null ? "" : t.title.trim());
            sb.append(" | أولوية: ").append(priorityLabel(t.priority));
            if (t.dueDate != null) sb.append(" | يستحق: ").append(t.dueDate);
            sb.append(t.done ? " | مكتملة" : " | غير مكتملة");
            if (t.focusMinutes > 0) {
                sb.append(" | تركيز منجز: ").append(t.focusMinutes).append(" دقيقة");
            }
            sb.append("\n");
            if (count >= 100) {
                sb.append("… (وُقّف عند 100 مهمة)\n");
                break;
            }
        }
        if (count == 0) return "(لا توجد مهام حالياً)";
        return sb.toString().trim();
    }

    public static String priorityLabel(int priority) {
        return priorityLabel(priority, "ar");
    }

    public static String priorityLabel(int priority, String lang) {
        if (priority == 2) return tr(lang, "عالية");
        if (priority == 0) return tr(lang, "منخفضة");
        return tr(lang, "متوسطة");
    }

    public static String systemPrompt() {
        return "أنت مساعد إنتاجية داخل تطبيق مهام عربي اسمه «مهامي». "
                + "أجب بالعربية بوضوح وإيجاز عملي، ورتّب إجابتك بنقاط عند الحاجة. "
                + "لا تخترع مهام غير موجودة في السياق المرفق.";
    }

    /** تعليمات إنشاء مهام: JSON فقط بصيغة التطبيق. */
    public static String tasksJsonInstruction(String today) {
        return "أعد الإجابة بصيغة JSON فقط دون أي شرح أو أسوار كود، بهذا الشكل بالضبط:\n"
                + "{\"tasks\":[{\"title\":\"عنوان المهمة\",\"notes\":\"تفاصيل قصيرة أو فارغ\","
                + "\"priority\":1,\"due_date\":null}]}\n"
                + "priority: 0 منخفضة، 1 متوسطة، 2 عالية. "
                + "due_date بصيغة yyyy-MM-dd أو null إن لم يُذكر تاريخ. "
                + "تاريخ اليوم: "
                + today
                + ". اجعل كل مهمة قابلة للتنفيذ وعنوانها واضحاً.";
    }

    public static String shareText(String prompt, String tasksContextOrNull) {
        StringBuilder sb = new StringBuilder();
        if (prompt != null && !prompt.trim().isEmpty()) sb.append(prompt.trim());
        if (tasksContextOrNull != null && !tasksContextOrNull.trim().isEmpty()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("مهامي الحالية:\n").append(tasksContextOrNull.trim());
        }
        return sb.toString();
    }

    // ---------- استخراج مهام مقترحة من رد النموذج ----------

    /**
     * يحلّل مهام مقترحة من رد نموذج قد يحوي شرحاً/أسوار كود، بصيغة {"tasks":[...]} أو قائمة [...]
     * مباشرة. يرمي IllegalArgumentException إن لم يجد مهام صالحة.
     */
    public static List<Task> parseProposedTasks(String text, long now) {
        return parseProposedTasks(text, now, "ar");
    }

    public static List<Task> parseProposedTasks(String text, long now, String lang) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "الرد فارغ"));
        }
        Object root = null;
        String objectJson = SyncJson.extractJson(text);
        if (objectJson != null) {
            try {
                root = new SyncJson.Parser(objectJson).parse();
            } catch (IllegalArgumentException ignored) {
                root = null;
            }
        }
        if (root == null) {
            int start = text.indexOf('[');
            int end = text.lastIndexOf(']');
            if (start >= 0 && end > start) {
                try {
                    root = new SyncJson.Parser(text.substring(start, end + 1)).parse();
                } catch (IllegalArgumentException ignored) {
                    root = null;
                }
            }
        }
        List<?> raw = null;
        if (root instanceof Map) {
            Object tasks = ((Map<?, ?>) root).get("tasks");
            if (tasks instanceof List) raw = (List<?>) tasks;
        } else if (root instanceof List) {
            raw = (List<?>) root;
        }
        if (raw == null) {
            // ربما قائمة مباشرة [...] التقط استخراج الكائن عنصراً منها
            int start = text.indexOf('[');
            int end = text.lastIndexOf(']');
            if (start >= 0 && end > start) {
                try {
                    Object arrayRoot = new SyncJson.Parser(text.substring(start, end + 1)).parse();
                    if (arrayRoot instanceof List) raw = (List<?>) arrayRoot;
                } catch (IllegalArgumentException ignored) {
                    // يبقى raw فارغاً ويُرفض أدناه
                }
            }
        }
        if (raw == null || raw.isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "لم أجد قائمة مهام في الرد"));
        }
        List<Task> out = new ArrayList<>();
        for (Object item : raw) {
            if (out.size() >= 50) break;
            Task t = proposedTask(item, now);
            if (t != null) out.add(t);
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "لم أجد مهام صالحة في الرد"));
        }
        return out;
    }

    private static Task proposedTask(Object item, long now) {
        Task t = new Task();
        t.createdAt = now;
        t.updatedAt = now;
        t.priority = 1;
        t.notes = "";
        if (item instanceof String) {
            t.title = ((String) item).trim();
            return t.title.isEmpty() ? null : t;
        }
        if (!(item instanceof Map)) return null;
        Map<?, ?> m = (Map<?, ?>) item;
        Object title = m.get("title");
        if (!(title instanceof String) || ((String) title).trim().isEmpty()) return null;
        t.title = ((String) title).trim();
        Object notes = m.get("notes");
        if (notes instanceof String) t.notes = ((String) notes).trim();
        t.priority = parsePriority(m.get("priority"));
        Object due = m.get("due_date");
        if (due instanceof String) {
            String d = ((String) due).trim();
            if (d.matches("\\d{4}-\\d{2}-\\d{2}")) t.dueDate = d;
        }
        return t;
    }

    private static int parsePriority(Object v) {
        if (v instanceof Number) {
            int n = ((Number) v).intValue();
            return Math.max(0, Math.min(2, n));
        }
        if (v instanceof String) {
            String s = ((String) v).trim().toLowerCase();
            if (s.contains("عال") || s.equals("high") || s.equals("2")) return 2;
            if (s.contains("منخف") || s.equals("low") || s.equals("0")) return 0;
            return 1;
        }
        return 1;
    }
}
