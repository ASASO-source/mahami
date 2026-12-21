package io.github.asaso.mahami;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * مزوّدون مخصصون متوافقون مع OpenAI API (5.0): أي خدمة تقبل POST /v1/chat/completions بصيغة OpenAI
 * (OpenRouter/Groq/DeepSeek/ Mistral/Together أو خادم محلي Ollama/LM Studio…) يمكن إضافتها بالاسم
 * وعنوان الأساس واسم النموذج والمفتاح.
 *
 * <p>التخزين والخصوصية: - قائمة المزوّدين (الاسم/العنوان/النموذج/التفعيل/الترتيب) في
 * SharedPreferences خاصة بهذا الملف فقط، دون أي مفتاح إطلاقاً. - مفتاح كل مزوّد مشفر عبر
 * SecureKeyStore باسم تخزين مستقل ("custom_<id>")، فلا يدخل المزامنة ولا النسخ الاحتياطي ولا
 * السجلات ولا رسائل الخطأ (تُحجب الأنماط في AiLogic.redactSecrets). - قيمة إعداد المزوّد
 * (AppPrefs.aiProvider) هي "custom:<id>"، وهي نفسها قيمة provider في جدول chat_messages (نص حر)،
 * فيكون لكل مزوّد سجل محادثة مستقل دون أي ترحيل قاعدة بيانات.
 *
 * <p>قاعدة بناء المسارات (موثقة ومختبرة): عنوان الأساس يُطبَّع بحذف الشرطة الأخيرة، وإن انتهى مقطعه
 * الأخير برقم إصدار (/v1 أو /v2…) أُضيف المورد مباشرة (/chat/completions أو /models)، وإلا أُضيف
 * /v1 قبل المورد. هكذا يعمل قالب DeepSeek بلا /v1 (https://api.deepseek.com ← /v1/chat/completions)
 * ولا يتكرر /v1 عند من كتبه في العنوان. إن لصق المستخدم عنوان نقطة النهاية كاملاً
 * (…/chat/completions أو …/models) قُصّ المورد تلقائياً.
 *
 * <p>قاعدة العنوان الآمن: https دائماً، وhttp فقط لمضيف محلي (localhost أو 127.0.0.0/8 أو ::1 أو
 * شبكة خاصة 10/8 و 172.16–31 و192.168/16 أو *.local) وبموافقة صريحة محفوظة (allowInsecureHttp) بعد
 * تحذير. http العام مرفوض دائماً حتى مع الموافقة، حتى لا يسافر مفتاح أو نص بلا تشفير.
 */
public final class CustomProviders {

    private static final String PREFS = "mahami_custom_providers";
    private static final String KEY_LIST = "providers_json";
    public static final int MAX_PROVIDERS = 50;
    public static final int MAX_MODELS = 500;

    /** تنبيه يظهر مع القوالب: لا وعود مجانية من التطبيق. */
    public static final String PRICING_NOTE =
            "الأسعار وأي طبقة مجانية لدى المزوّد نفسه وتتغير مع الوقت؛ التطبيق لا يضيف وسيطاً ولا"
                + " هامشاً، والاستخدام على حسابك وخطتك لدى المزوّد. تحقق من صفحته قبل الاعتماد"
                + " عليه.";

    /** تنبيه الخوادم المحلية (Ollama/LM Studio). */
    public static final String LOCAL_NOTE =
            "المزوّد المحلي يحتاج تشغيل الخادم (Ollama أو LM Studio) وتفعيل خادمه المتوافق مع"
                + " OpenAI. عنوان localhost يعني الهاتف نفسه؛ إن كان الخادم على كمبيوتر فاستخدم"
                + " عنوان IP الشبكة المحلية للكمبيوتر (مثل 192.168.1.10) وكن على نفس شبكة Wi‑Fi،"
                + " واسمح للخادم بالاتصالات من الشبكة.";

    private CustomProviders() {}

    // ---------- نموذج البيانات ----------

    /** مزوّد مخصص واحد. لا يحمل المفتاح أبداً (في SecureKeyStore). */
    public static final class Provider {
        public String id; // ثابت منذ الإنشاء، لا يتغير بالتعديل
        public String name;
        public String baseUrl; // مطبّع (بلا شرطة أخيرة)
        public String model;
        public boolean enabled = true;

        /** موافقة صريحة على http لمضيف محلي فقط. */
        public boolean allowInsecureHttp = false;

        public Provider() {}

        public Provider(String id, String name, String baseUrl, String model) {
            this.id = id;
            this.name = name;
            this.baseUrl = baseUrl;
            this.model = model;
        }

        public Provider copy() {
            Provider p = new Provider(id, name, baseUrl, model);
            p.enabled = enabled;
            p.allowInsecureHttp = allowInsecureHttp;
            return p;
        }

        /** قيمة إعداد المزوّد وسجل المحادثة: "custom:<id>". */
        public String settingValue() {
            return AiLogic.customSetting(id);
        }

        public boolean isLocal() {
            return isLocalBaseUrl(baseUrl);
        }

        public String chatCompletionsUrl() {
            return CustomProviders.chatCompletionsUrl(baseUrl);
        }

        public String modelsUrl() {
            return CustomProviders.modelsUrl(baseUrl);
        }
    }

    /** قالب جاهز بضغطة: يملأ الاسم والعنوان، والمفتاح/النموذج على المستخدم. */
    public static final class Template {
        public final String name;
        public final String baseUrl;
        public final String hint;
        public final boolean local;
        public final String defaultModel;

        Template(String name, String baseUrl, String hint, boolean local) {
            this(name, baseUrl, hint, local, "");
        }

        Template(String name, String baseUrl, String hint, boolean local, String defaultModel) {
            this.name = name;
            this.baseUrl = baseUrl;
            this.hint = hint;
            this.local = local;
            this.defaultModel = defaultModel == null ? "" : defaultModel;
        }
    }

    public static List<Template> templates() {
        return templates("ar");
    }

    public static List<Template> templates(String lang) {
        List<Template> out = new ArrayList<>();
        out.add(
                new Template(
                        "OpenRouter",
                        "https://openrouter.ai/api/v1",
                        tr(
                                lang,
                                "بوابة نماذج كثيرة بمفتاح واحد؛ بعض النماذج مجانية بحدود لدى"
                                    + " OpenRouter وقد تتغير."),
                        false,
                        "openai/gpt-oss-120b:free"));
        out.add(
                new Template(
                        "Groq",
                        "https://api.groq.com/openai/v1",
                        tr(lang, "نماذج مفتوحة سريعة؛ طبقة مجانية بحدود لدى Groq قد تتغير."),
                        false,
                        "openai/gpt-oss-120b"));
        out.add(
                new Template(
                        "DeepSeek",
                        "https://api.deepseek.com",
                        tr(
                                lang,
                                "مدفوع بالاستخدام بأسعار منخفضة عادة؛ بلا /v1 في العنوان ويضيفه"
                                    + " التطبيق عند بناء الطلب."),
                        false));
        out.add(
                new Template(
                        "Mistral",
                        "https://api.mistral.ai/v1",
                        tr(lang, "نماذج Mistral؛ خطط مجانية/مدفوعة لدى المزوّد."),
                        false));
        out.add(
                new Template(
                        "Together",
                        "https://api.together.xyz/v1",
                        tr(lang, "نماذج مفتوحة كثيرة؛ مدفوع بالاستخدام غالباً."),
                        false));
        out.add(
                new Template(
                        tr(lang, "Ollama (محلي)"),
                        "http://localhost:11434/v1",
                        tr(lang, "خادم على جهازك دون مفتاح عادة؛ localhost يعني الهاتف نفسه."),
                        true));
        out.add(
                new Template(
                        tr(lang, "LM Studio (محلي)"),
                        "http://localhost:1234/v1",
                        tr(
                                lang,
                                "خادم على جهازك دون مفتاح عادة؛ فعّل الخادم المحلي في LM Studio"
                                    + " أولاً."),
                        true));
        return out;
    }

    // ---------- معرّفات وأسماء تخزين ----------

    private static String tr(String lang, String arabic) {
        return I18n.translate(lang, arabic);
    }

    private static String f(String lang, String template, Object... args) {
        return AgentActionFormat.f(lang, template, args);
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    /** اسم تخزين المفتاح المشفر لهذا المزوّد داخل SecureKeyStore. */
    public static String keyStoreName(String id) {
        return "custom_" + id;
    }

    // ---------- تحقق العنوان وتطبيعه (منطق خالص) ----------

    /**
     * يطبّع عنوان الأساس أو يرمي IllegalArgumentException برسالة عربية مفهومة. لا يتحقق من
     * https/http هنا (validateBaseUrl).
     */
    public static String normalizeBaseUrl(String raw) {
        return normalizeBaseUrl(raw, "ar");
    }

    public static String normalizeBaseUrl(String raw, String lang) {
        String url = raw == null ? "" : raw.trim();
        if (url.isEmpty()) {
            throw new IllegalArgumentException(
                    tr(
                            lang,
                            "عنوان الأساس فارغ — اكتب عنوان المزوّد مثل"
                                + " https://openrouter.ai/api/v1"));
        }
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c <= ' ' || c == '"' || c == '<' || c == '>') {
                throw new IllegalArgumentException(
                        tr(
                                lang,
                                "العنوان يحوي مسافة أو رمزاً غير صالح — انسخه كاملاً دون مسافات."));
            }
        }
        int schemeEnd = url.indexOf("://");
        if (schemeEnd <= 0) {
            throw new IllegalArgumentException(
                    tr(
                            lang,
                            "العنوان يجب أن يبدأ بـ https:// (أو http:// لمضيف محلي فقط) — مثال:"
                                + " https://api.groq.com/openai/v1"));
        }
        String scheme = url.substring(0, schemeEnd).toLowerCase(Locale.US);
        if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw new IllegalArgumentException(
                    f(
                            lang,
                            "بروتوكول غير مدعوم «%s» — المقبول https فقط، وhttp لمضيف محلي بموافقة"
                                + " صريحة.",
                            scheme));
        }
        String rest = url.substring(schemeEnd + 3);
        if (rest.indexOf('?') >= 0 || rest.indexOf('#') >= 0) {
            throw new IllegalArgumentException(
                    tr(
                            lang,
                            "عنوان الأساس لا يحمل استعلاماً (?) أو مرساة (#) — احذفهما واترك"
                                + " العنوان الأساسي فقط."));
        }
        int pathStart = rest.indexOf('/');
        String authority = pathStart < 0 ? rest : rest.substring(0, pathStart);
        String path = pathStart < 0 ? "" : rest.substring(pathStart);
        if (authority.indexOf('@') >= 0) {
            throw new IllegalArgumentException(
                    tr(
                            lang,
                            "لا تضع اسم مستخدم أو كلمة مرور داخل العنوان — المفتاح يُحفظ مشفراً في"
                                + " حقله الخاص."));
        }
        String host = hostOfAuthority(authority, lang);
        if (host.isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "العنوان بلا مضيف صالح."));
        }
        // قصّ مورد نقطة نهاية ملصوق كاملاً، وشرطات أخيرة.
        path = stripTrailingSlashes(path);
        String lowerPath = path.toLowerCase(Locale.US);
        if (lowerPath.endsWith("/chat/completions")) {
            path = path.substring(0, path.length() - "/chat/completions".length());
        } else if (lowerPath.endsWith("/models")) {
            path = path.substring(0, path.length() - "/models".length());
        }
        path = stripTrailingSlashes(path);
        // المضيف غير حساس لحالة الأحرف، والمسار حساس فيبقى كما هو.
        return scheme + "://" + authority.toLowerCase(Locale.US) + path;
    }

    private static String stripTrailingSlashes(String path) {
        String p = path;
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    /** يستخرج المضيف من authority مع التحقق من المنفذ إن وُجد. */
    private static String hostOfAuthority(String authority) {
        return hostOfAuthority(authority, "ar");
    }

    private static String hostOfAuthority(String authority, String lang) {
        String host;
        String port = null;
        if (authority.startsWith("[")) { // IPv6
            int close = authority.indexOf(']');
            if (close < 0) {
                throw new IllegalArgumentException(
                        tr(lang, "عنوان IPv6 غير مكتمل — أغلق القوس ] بعد المضيف."));
            }
            host = authority.substring(1, close);
            String tail = authority.substring(close + 1);
            if (!tail.isEmpty()) {
                if (!tail.startsWith(":")) {
                    throw new IllegalArgumentException(tr(lang, "عنوان مضيف غير صالح."));
                }
                port = tail.substring(1);
            }
        } else {
            int colon = authority.lastIndexOf(':');
            if (colon >= 0) {
                host = authority.substring(0, colon);
                port = authority.substring(colon + 1);
                if (host.indexOf(':') >= 0) {
                    throw new IllegalArgumentException(
                            tr(lang, "عنوان مضيف غير صالح — عنوان IPv6 يوضع بين [ ]."));
                }
            } else {
                host = authority;
            }
        }
        if (port != null) {
            int value;
            try {
                value = Integer.parseInt(port);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        f(lang, "منفذ غير صالح «%s» — يجب أن يكون رقماً.", port));
            }
            if (value < 1 || value > 65535) {
                throw new IllegalArgumentException(
                        f(lang, "المنفذ خارج النطاق (1–65535): %s", port));
            }
        }
        return host.toLowerCase(Locale.US);
    }

    /** مضيف العنوان (مطبّعاً) أو "" إن تعذّر. */
    public static String hostOf(String baseUrl) {
        try {
            String normalized = normalizeBaseUrl(baseUrl);
            String rest = normalized.substring(normalized.indexOf("://") + 3);
            int pathStart = rest.indexOf('/');
            String authority = pathStart < 0 ? rest : rest.substring(0, pathStart);
            return hostOfAuthority(authority);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    public static boolean isHttps(String baseUrl) {
        return baseUrl != null && baseUrl.trim().toLowerCase(Locale.US).startsWith("https://");
    }

    /** هل يحتاج هذا العنوان موافقة http المحلي الصريحة؟ */
    public static boolean needsInsecureConsent(String baseUrl) {
        String normalized;
        try {
            normalized = normalizeBaseUrl(baseUrl);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return normalized.startsWith("http://") && isLocalHost(hostOf(normalized));
    }

    /**
     * التحقق الكامل قبل الحفظ/الطلب: يعيد العنوان مطبّعاً أو يرمي برسالة عربية. https مقبول دائماً؛
     * http لمضيف محلي فقط وبموافقة صريحة؛ http العام مرفوض حتى مع الموافقة.
     */
    public static String validateBaseUrl(String raw, boolean allowInsecureHttp) {
        return validateBaseUrl(raw, allowInsecureHttp, "ar");
    }

    public static String validateBaseUrl(String raw, boolean allowInsecureHttp, String lang) {
        String normalized = normalizeBaseUrl(raw, lang);
        if (normalized.startsWith("https://")) return normalized;
        String host = hostOf(normalized);
        if (!isLocalHost(host)) {
            throw new IllegalArgumentException(
                    f(
                            lang,
                            "عنوان http غير المشفر مرفوض لمضيف عام («%s») حتى لا يسافر مفتاحك"
                                + " ونصوصك بلا تشفير. استخدم https، ولا يُقبل http إلا لمضيف محلي"
                                + " (localhost أو شبكة خاصة).",
                            host));
        }
        if (!allowInsecureHttp) {
            throw new IllegalArgumentException(
                    f(
                            lang,
                            "هذا عنوان http محلي غير مشفر («%s»). فعّل خانة «أوافق على http للمضيف"
                                + " المحلي» إن كنت تثق بشبكتك المحلية، أو استخدم https.",
                            host));
        }
        return normalized;
    }

    public static boolean isLocalBaseUrl(String baseUrl) {
        return isLocalHost(hostOf(baseUrl));
    }

    /**
     * مضيف محلي: localhost و*.local و127.0.0.0/8 و::1 وشبكات خاصة 10/8 و172.16–31 و192.168/16
     * وعناوين IPv6 المحلية (fe80::/10 وfc00::/7). ما عداها عام.
     */
    public static boolean isLocalHost(String host) {
        if (host == null) return false;
        String h = host.trim().toLowerCase(Locale.US);
        if (h.isEmpty()) return false;
        if ("localhost".equals(h) || h.endsWith(".localhost") || h.endsWith(".local")) {
            return true;
        }
        if (h.indexOf(':') >= 0) { // IPv6 بلا أقواس
            return "::1".equals(h)
                    || h.startsWith("fe8")
                    || h.startsWith("fe9")
                    || h.startsWith("fea")
                    || h.startsWith("feb")
                    || h.startsWith("fc")
                    || h.startsWith("fd");
        }
        int[] octets = parseIpv4(h);
        if (octets == null) return false;
        if (octets[0] == 127 || octets[0] == 10) return true;
        if (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31) return true;
        return octets[0] == 192 && octets[1] == 168;
    }

    /** IPv4 صارم: 4 مقاطع عشرية 0–255 بلا أصفار بادئة ملتبسة. */
    private static int[] parseIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return null;
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) return null;
            if (part.length() > 1 && part.charAt(0) == '0') return null;
            for (int j = 0; j < part.length(); j++) {
                if (!Character.isDigit(part.charAt(j))) return null;
            }
            int value = Integer.parseInt(part);
            if (value > 255) return null;
            out[i] = value;
        }
        return out;
    }

    // ---------- بناء المسارات (قاعدة موثقة أعلى الملف) ----------

    public static String chatCompletionsUrl(String baseUrl) {
        return resourceUrl(baseUrl, "/chat/completions");
    }

    public static String modelsUrl(String baseUrl) {
        return resourceUrl(baseUrl, "/models");
    }

    private static String resourceUrl(String baseUrl, String resource) {
        String base = normalizeBaseUrl(baseUrl);
        int lastSlash = base.lastIndexOf('/');
        String lastSegment = lastSlash < 0 ? "" : base.substring(lastSlash + 1);
        // آخر مقطع رقم إصدار (/v1، /v2…): المورد مباشرة بلا تكرار.
        if (lastSegment.matches("v[0-9]+")) return base + resource;
        return base + "/v1" + resource;
    }

    // ---------- قائمة النماذج من GET /models (منطق خالص) ----------

    /**
     * يحلّل رد /models بصيغة OpenAI ‏{"data":[{"id":…}]} ويقبل أيضاً {"models":[…]} أو قائمة
     * مباشرة، بعناصر نصية أو كائنات id/name. يحذف التكرار والفارغ، بسقف MAX_MODELS، ويرمي إن لم يجد
     * نموذجاً.
     */
    public static List<String> parseModelsList(String json) {
        return parseModelsList(json, "ar");
    }

    public static List<String> parseModelsList(String json, String lang) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException(tr(lang, "رد فارغ من المزوّد عند جلب النماذج."));
        }
        Object root;
        try {
            root = new SyncJson.Parser(json.trim()).parse();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    tr(
                            lang,
                            "تعذّر فهم قائمة النماذج من المزوّد (JSON غير سليم). اكتب اسم النموذج"
                                + " يدوياً."));
        }
        List<?> raw = null;
        if (root instanceof Map) {
            Object data = ((Map<?, ?>) root).get("data");
            if (data instanceof List) raw = (List<?>) data;
            if (raw == null) {
                Object models = ((Map<?, ?>) root).get("models");
                if (models instanceof List) raw = (List<?>) models;
            }
        } else if (root instanceof List) {
            raw = (List<?>) root;
        }
        if (raw == null) {
            throw new IllegalArgumentException(
                    tr(lang, "رد المزوّد لا يحوي قائمة نماذج مفهومة. اكتب اسم النموذج يدوياً."));
        }
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : raw) {
            String id = null;
            if (item instanceof String) {
                id = (String) item;
            } else if (item instanceof Map) {
                Object v = ((Map<?, ?>) item).get("id");
                if (!(v instanceof String)) v = ((Map<?, ?>) item).get("name");
                if (v instanceof String) id = (String) v;
            }
            if (id == null) continue;
            id = id.trim();
            if (!id.isEmpty()) seen.add(id);
            if (seen.size() >= MAX_MODELS) break;
        }
        if (seen.isEmpty()) {
            throw new IllegalArgumentException(
                    tr(lang, "قائمة نماذج المزوّد فارغة. اكتب اسم النموذج يدوياً."));
        }
        return new ArrayList<>(seen);
    }

    /** بحث فوري في قائمة النماذج (جزء من الاسم، بلا حساسية حالة). */
    public static List<String> filterModels(List<String> models, String query) {
        List<String> out = new ArrayList<>();
        if (models == null) return out;
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        for (String model : models) {
            if (model == null) continue;
            if (q.isEmpty() || model.toLowerCase(Locale.US).contains(q)) {
                out.add(model);
            }
        }
        return out;
    }

    // ---------- تسلسل القائمة (دون مفاتيح إطلاقاً) ----------

    public static String toJson(List<Provider> providers) {
        StringBuilder sb = new StringBuilder("{\"providers\":[");
        boolean first = true;
        if (providers != null) {
            for (Provider p : providers) {
                if (p == null || p.id == null || p.id.isEmpty()) continue;
                if (!first) sb.append(",");
                first = false;
                sb.append("{\"id\":")
                        .append(SyncJson.quote(p.id))
                        .append(",\"name\":")
                        .append(SyncJson.quote(p.name == null ? "" : p.name))
                        .append(",\"base_url\":")
                        .append(SyncJson.quote(p.baseUrl == null ? "" : p.baseUrl))
                        .append(",\"model\":")
                        .append(SyncJson.quote(p.model == null ? "" : p.model))
                        .append(",\"enabled\":")
                        .append(p.enabled)
                        .append(",\"allow_insecure_http\":")
                        .append(p.allowInsecureHttp)
                        .append("}");
            }
        }
        return sb.append("]}").toString();
    }

    /**
     * قراءة متسامحة: عنصر تالف أو بلا id أو مكرر يُتجاهل، وعنوان لا يجتاز التحقق (بموافقته
     * المحفوظة) يُتجاهل أيضاً حتى لا يعود عنوان http عام من تخزين معدّل يدوياً.
     */
    public static List<Provider> fromJson(String json) {
        List<Provider> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        Object root;
        try {
            root = new SyncJson.Parser(json.trim()).parse();
        } catch (IllegalArgumentException e) {
            return out;
        }
        List<?> raw = null;
        if (root instanceof Map) {
            Object providers = ((Map<?, ?>) root).get("providers");
            if (providers instanceof List) raw = (List<?>) providers;
        } else if (root instanceof List) {
            raw = (List<?>) root;
        }
        if (raw == null) return out;
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : raw) {
            if (out.size() >= MAX_PROVIDERS) break;
            if (!(item instanceof Map)) continue;
            Map<?, ?> map = (Map<?, ?>) item;
            String id = stringValue(map.get("id"));
            if (id == null || id.trim().isEmpty() || !seen.add(id.trim())) {
                continue;
            }
            Provider p = new Provider();
            p.id = id.trim();
            p.name = orEmpty(stringValue(map.get("name"))).trim();
            p.model = orEmpty(stringValue(map.get("model"))).trim();
            p.enabled = !Boolean.FALSE.equals(map.get("enabled"));
            p.allowInsecureHttp = Boolean.TRUE.equals(map.get("allow_insecure_http"));
            try {
                p.baseUrl =
                        validateBaseUrl(
                                orEmpty(stringValue(map.get("base_url"))), p.allowInsecureHttp);
            } catch (IllegalArgumentException invalid) {
                continue;
            }
            if (p.name.isEmpty()) p.name = hostOf(p.baseUrl);
            out.add(p);
        }
        return out;
    }

    private static String stringValue(Object value) {
        return value instanceof String ? (String) value : null;
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    // ---------- عمليات قائمة خالصة (ترتيب/بحث) ----------

    public static Provider findById(List<Provider> providers, String id) {
        if (providers == null || id == null) return null;
        for (Provider p : providers) {
            if (p != null && id.equals(p.id)) return p;
        }
        return null;
    }

    public static List<Provider> enabledOnly(List<Provider> providers) {
        List<Provider> out = new ArrayList<>();
        if (providers != null) {
            for (Provider p : providers) {
                if (p != null && p.enabled) out.add(p);
            }
        }
        return out;
    }

    /** ينقل مزوّداً خطوة لأعلى/لأسفل في الترتيب؛ يعيد هل تحرّك. */
    public static boolean move(List<Provider> providers, String id, int delta) {
        if (providers == null || delta == 0) return false;
        for (int i = 0; i < providers.size(); i++) {
            if (providers.get(i) != null && id != null && id.equals(providers.get(i).id)) {
                int target = i + (delta > 0 ? 1 : -1);
                if (target < 0 || target >= providers.size()) return false;
                Collections.swap(providers, i, target);
                return true;
            }
        }
        return false;
    }

    /** فرز أبجدي اختياري لقائمة نماذج معروضة (لا يغيّر ترتيب المزوّدين). */
    public static List<String> sortedModels(List<String> models) {
        List<String> out = models == null ? new ArrayList<String>() : new ArrayList<>(models);
        Collections.sort(
                out,
                new Comparator<String>() {
                    @Override
                    public int compare(String a, String b) {
                        return String.CASE_INSENSITIVE_ORDER.compare(
                                a == null ? "" : a, b == null ? "" : b);
                    }
                });
        return out;
    }

    // ---------- تخزين أندرويد (قائمة بلا مفاتيح + مفاتيح مشفرة) ----------

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<Provider> load(Context context) {
        return fromJson(prefs(context).getString(KEY_LIST, null));
    }

    public static void save(Context context, List<Provider> providers) {
        prefs(context).edit().putString(KEY_LIST, toJson(providers)).apply();
    }

    public static Provider find(Context context, String id) {
        return findById(load(context), id);
    }

    public static boolean hasKey(Context context, String id) {
        return SecureKeyStore.hasKey(context, keyStoreName(id));
    }

    public static String getKey(Context context, String id) {
        return SecureKeyStore.getKey(context, keyStoreName(id));
    }

    public static void saveKey(Context context, String id, String apiKey) throws Exception {
        SecureKeyStore.saveKey(context, keyStoreName(id), apiKey);
    }

    public static void deleteKey(Context context, String id) {
        SecureKeyStore.deleteKey(context, keyStoreName(id));
    }
}
