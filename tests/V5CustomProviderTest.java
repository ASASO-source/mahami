import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.ChatMessage;
import io.github.asaso.mahami.CustomProviders;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * اختبارات JVM لمزوّدي 5.0 المخصصين المتوافقين مع OpenAI: تحقق/تطبيع عناوين (https دائماً وhttp
 * محلي بموافقة فقط)، قاعدة بناء المسارات بلا تكرار /v1، قوالب جاهزة، تحليل قائمة نماذج وبحثها،
 * تسلسل القائمة دون مفاتيح، حجب مفاتيح في الأخطاء، وجسم طلب/رد/بثّ بصيغة OpenAI. لا مفاتيح حقيقية
 * هنا أبداً — كل السلاسل الشبيهة بالمفاتيح وهمية لغرض الحجب فقط.
 *
 * <p>التشغيل (CustomProviders يستورد أندرويد للتخزين، فيلزم android.jar على classpath كما في
 * V4BackupTest): JAR=toolchain/android-sdk/platforms/android-36/android.jar toolchain/jdk/bin/javac
 * -encoding UTF-8 -cp $JAR -d /tmp/mahami-test \ $(find app/src build/gen -name '*.java')
 * tests/V5CustomProviderTest.java toolchain/jdk/bin/java -Dfile.encoding=UTF-8 \ -cp
 * /tmp/mahami-test:$JAR V5CustomProviderTest
 */
public class V5CustomProviderTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static void expectInvalid(String url, boolean consent, String name) {
        try {
            CustomProviders.validateBaseUrl(url, consent);
            throw new AssertionError("فشل (قُبل عنوان مرفوض): " + name);
        } catch (IllegalArgumentException e) {
            check(e.getMessage() != null && !e.getMessage().isEmpty(), name);
        }
    }

    public static void main(String[] args) {
        normalizeTests();
        validateTests();
        localHostTests();
        pathTests();
        templateTests();
        modelsTests();
        serializationTests();
        redactTests();
        chatLogicTests();
        System.out.println("\nنجحت كل اختبارات المزوّد المخصص 5.0: " + passed);
    }

    private static void normalizeTests() {
        check(
                "https://openrouter.ai/api/v1"
                        .equals(
                                CustomProviders.normalizeBaseUrl(
                                        "  https://openrouter.ai/api/v1/  ")),
                "trim + trailing slash removed");
        check(
                "https://api.groq.com/openai/v1"
                        .equals(CustomProviders.normalizeBaseUrl("HTTPS://API.GROQ.COM/openai/v1")),
                "scheme/host lowercased, path case kept");
        check(
                "https://api.deepseek.com"
                        .equals(CustomProviders.normalizeBaseUrl("https://api.deepseek.com/")),
                "bare host trailing slash removed");
        check(
                "https://example.com/v1"
                        .equals(
                                CustomProviders.normalizeBaseUrl(
                                        "https://example.com/v1/chat/completions")),
                "pasted chat endpoint trimmed to base");
        check(
                "https://example.com/v1"
                        .equals(CustomProviders.normalizeBaseUrl("https://example.com/v1/models")),
                "pasted models endpoint trimmed to base");
        check(
                "http://192.168.1.10:11434/v1"
                        .equals(CustomProviders.normalizeBaseUrl("http://192.168.1.10:11434/v1")),
                "lan ip with port kept");
        check(
                "http://[::1]:11434/v1"
                        .equals(CustomProviders.normalizeBaseUrl("http://[::1]:11434/v1")),
                "ipv6 loopback kept");
    }

    private static void validateTests() {
        check(
                "https://api.mistral.ai/v1"
                        .equals(
                                CustomProviders.validateBaseUrl(
                                        "https://api.mistral.ai/v1", false)),
                "https public accepted without consent");
        check(
                "https://192.168.1.10:8443/v1"
                        .equals(
                                CustomProviders.validateBaseUrl(
                                        "https://192.168.1.10:8443/v1", false)),
                "https lan accepted without consent");
        check(
                "http://localhost:11434/v1"
                        .equals(CustomProviders.validateBaseUrl("http://localhost:11434/v1", true)),
                "http localhost accepted with consent");
        check(
                "http://10.0.0.5:1234/v1"
                        .equals(CustomProviders.validateBaseUrl("http://10.0.0.5:1234/v1", true)),
                "http 10/8 accepted with consent");
        check(
                "http://172.31.255.1/v1"
                        .equals(CustomProviders.validateBaseUrl("http://172.31.255.1/v1", true)),
                "http 172.31 accepted with consent");
        expectInvalid(
                "http://localhost:11434/v1", false, "http localhost rejected without consent");
        expectInvalid("http://192.168.1.10:1234/v1", false, "http lan rejected without consent");
        expectInvalid("http://api.example.com/v1", true, "http public rejected even with consent");
        expectInvalid("http://8.8.8.8/v1", true, "http public ip rejected even with consent");
        expectInvalid("http://172.32.0.1/v1", true, "172.32 is public, http rejected");
        expectInvalid("http://172.15.0.1/v1", true, "172.15 is public, http rejected");
        expectInvalid("", true, "empty url rejected");
        expectInvalid("openrouter.ai/api/v1", true, "missing scheme rejected");
        expectInvalid("ftp://example.com/v1", true, "ftp scheme rejected");
        expectInvalid("https://user:pass@example.com/v1", true, "userinfo in url rejected");
        expectInvalid("https://example.com/v1?key=abc", true, "query in base url rejected");
        expectInvalid("https://example.com/v1#frag", true, "fragment in base url rejected");
        expectInvalid("https://example.com:99999/v1", true, "port out of range rejected");
        expectInvalid("https://example.com:abc/v1", true, "non-numeric port rejected");
        expectInvalid("https://exa mple.com/v1", true, "space in url rejected");
        check(
                CustomProviders.needsInsecureConsent("http://localhost:11434/v1"),
                "localhost http needs consent flag");
        check(
                !CustomProviders.needsInsecureConsent("https://openrouter.ai/api/v1"),
                "https needs no consent flag");
        check(
                !CustomProviders.needsInsecureConsent("http://api.example.com/v1"),
                "public http is rejected, not consentable");
    }

    private static void localHostTests() {
        check(CustomProviders.isLocalHost("localhost"), "localhost local");
        check(CustomProviders.isLocalHost("my-pc.local"), "*.local local");
        check(CustomProviders.isLocalHost("127.0.0.1"), "127 local");
        check(CustomProviders.isLocalHost("10.1.2.3"), "10/8 local");
        check(CustomProviders.isLocalHost("172.16.0.1"), "172.16 local");
        check(CustomProviders.isLocalHost("172.31.0.1"), "172.31 local");
        check(CustomProviders.isLocalHost("192.168.0.1"), "192.168 local");
        check(CustomProviders.isLocalHost("::1"), "::1 local");
        check(CustomProviders.isLocalHost("fe80::1"), "fe80 local");
        check(CustomProviders.isLocalHost("fd00::1"), "fd00 local");
        check(!CustomProviders.isLocalHost("172.32.0.1"), "172.32 public");
        check(!CustomProviders.isLocalHost("192.169.0.1"), "192.169 public");
        check(!CustomProviders.isLocalHost("8.8.8.8"), "8.8.8.8 public");
        check(!CustomProviders.isLocalHost("api.example.com"), "public hostname not local");
        check(
                !CustomProviders.isLocalHost("localhost.example.com"),
                "localhost subdomain trick not local");
        check(!CustomProviders.isLocalHost("010.0.0.1"), "leading-zero ipv4 not trusted as local");
        check(!CustomProviders.isLocalHost("999.1.1.1"), "invalid ipv4 not local");
        check(!CustomProviders.isLocalHost(""), "empty host not local");
    }

    private static void pathTests() {
        // قاعدة موثقة: /v1 أخيراً → مورد مباشرة، وإلا يُضاف /v1.
        check(
                "https://openrouter.ai/api/v1/chat/completions"
                        .equals(CustomProviders.chatCompletionsUrl("https://openrouter.ai/api/v1")),
                "openrouter v1 not duplicated");
        check(
                "https://openrouter.ai/api/v1/models"
                        .equals(CustomProviders.modelsUrl("https://openrouter.ai/api/v1/")),
                "openrouter models path");
        check(
                "https://api.deepseek.com/v1/chat/completions"
                        .equals(CustomProviders.chatCompletionsUrl("https://api.deepseek.com")),
                "deepseek without v1 gets /v1 inserted");
        check(
                "https://api.deepseek.com/v1/models"
                        .equals(CustomProviders.modelsUrl("https://api.deepseek.com")),
                "deepseek models path");
        check(
                "https://api.groq.com/openai/v1/chat/completions"
                        .equals(
                                CustomProviders.chatCompletionsUrl(
                                        "https://api.groq.com/openai/v1")),
                "groq openai/v1 path");
        check(
                "http://localhost:11434/v1/chat/completions"
                        .equals(CustomProviders.chatCompletionsUrl("http://localhost:11434/v1")),
                "ollama local path");
        check(
                "https://example.com/v2/chat/completions"
                        .equals(CustomProviders.chatCompletionsUrl("https://example.com/v2")),
                "v2 suffix respected, no v1 inserted");
        check(
                "https://example.com/custom/v1/models"
                        .equals(CustomProviders.modelsUrl("https://example.com/custom")),
                "custom prefix path gets /v1/models");
    }

    private static void templateTests() {
        List<CustomProviders.Template> templates = CustomProviders.templates();
        check(templates.size() == 7, "seven templates");
        String[][] expected = {
            {"OpenRouter", "https://openrouter.ai/api/v1"},
            {"Groq", "https://api.groq.com/openai/v1"},
            {"DeepSeek", "https://api.deepseek.com"},
            {"Mistral", "https://api.mistral.ai/v1"},
            {"Together", "https://api.together.xyz/v1"},
            {"Ollama (محلي)", "http://localhost:11434/v1"},
            {"LM Studio (محلي)", "http://localhost:1234/v1"},
        };
        for (int i = 0; i < expected.length; i++) {
            check(
                    expected[i][0].equals(templates.get(i).name)
                            && expected[i][1].equals(templates.get(i).baseUrl),
                    "template " + expected[i][0]);
            // كل قالب يجتاز التحقق (المحلي بموافقة صريحة).
            String validated =
                    CustomProviders.validateBaseUrl(
                            templates.get(i).baseUrl, templates.get(i).local);
            check(
                    validated.equals(templates.get(i).baseUrl),
                    "template url valid: " + expected[i][0]);
            check(
                    templates.get(i).hint != null && !templates.get(i).hint.isEmpty(),
                    "template hint present: " + expected[i][0]);
        }
        check(CustomProviders.PRICING_NOTE.contains("تتغير"), "pricing note warns prices change");
        check(
                CustomProviders.LOCAL_NOTE.contains("localhost")
                        && CustomProviders.LOCAL_NOTE.contains("192.168"),
                "local note explains localhost vs lan ip");
    }

    private static void modelsTests() {
        List<String> models =
                CustomProviders.parseModelsList(
                        "{\"object\":\"list\",\"data\":["
                                + "{\"id\":\"model-a\",\"object\":\"model\"},"
                                + "{\"id\":\"model-b\"},"
                                + "{\"id\":\"model-a\"},"
                                + "{\"id\":\"  \"},"
                                + "{\"name\":\"model-c\"}]}");
        check(
                models.equals(Arrays.asList("model-a", "model-b", "model-c")),
                "openai models list parsed + deduped");
        check(
                CustomProviders.parseModelsList("{\"models\":[\"x\",\"y\"]}")
                        .equals(Arrays.asList("x", "y")),
                "models key with strings parsed");
        check(
                CustomProviders.parseModelsList("[{\"id\":\"only\"}]")
                        .equals(Arrays.asList("only")),
                "bare array parsed");
        expectModelsInvalid("{\"data\":[]}", "empty models rejected");
        expectModelsInvalid("not json", "invalid json rejected");
        expectModelsInvalid("{}", "missing list rejected");
        check(
                CustomProviders.filterModels(models, "MODEL-B").equals(Arrays.asList("model-b")),
                "filter case-insensitive");
        check(CustomProviders.filterModels(models, "").size() == 3, "empty filter keeps all");
        check(CustomProviders.filterModels(models, "zzz").isEmpty(), "filter no match empty");
    }

    private static void expectModelsInvalid(String json, String name) {
        try {
            CustomProviders.parseModelsList(json);
            throw new AssertionError("فشل (قُبلت قائمة مرفوضة): " + name);
        } catch (IllegalArgumentException e) {
            check(true, name);
        }
    }

    private static void serializationTests() {
        CustomProviders.Provider a =
                new CustomProviders.Provider(
                        "id-a", "OpenRouter", "https://openrouter.ai/api/v1", "some/model");
        a.enabled = true;
        CustomProviders.Provider b =
                new CustomProviders.Provider(
                        "id-b", "Ollama (محلي)", "http://localhost:11434/v1", "llama-test");
        b.enabled = false;
        b.allowInsecureHttp = true;
        String json = CustomProviders.toJson(Arrays.asList(a, b));
        check(!json.toLowerCase().contains("key"), "serialized list contains no key field");
        List<CustomProviders.Provider> back = CustomProviders.fromJson(json);
        check(back.size() == 2, "roundtrip keeps both providers");
        check(
                "id-a".equals(back.get(0).id)
                        && "OpenRouter".equals(back.get(0).name)
                        && back.get(0).enabled,
                "roundtrip first provider fields");
        check(
                "id-b".equals(back.get(1).id)
                        && !back.get(1).enabled
                        && back.get(1).allowInsecureHttp,
                "roundtrip local provider consent + disabled");
        check(CustomProviders.fromJson(null).isEmpty(), "null json gives empty list");
        check(CustomProviders.fromJson("garbage").isEmpty(), "garbage json gives empty list");
        // عنوان http عام مزروع في التخزين يُرفض عند القراءة.
        String tampered =
                "{\"providers\":[{\"id\":\"x\",\"name\":\"bad\","
                        + "\"base_url\":\"http://api.example.com/v1\","
                        + "\"model\":\"m\",\"allow_insecure_http\":true}]}";
        check(CustomProviders.fromJson(tampered).isEmpty(), "tampered public http dropped on load");
        String dup =
                "{\"providers\":["
                        + "{\"id\":\"x\",\"name\":\"one\","
                        + "\"base_url\":\"https://a.example.com/v1\",\"model\":\"m\"},"
                        + "{\"id\":\"x\",\"name\":\"two\","
                        + "\"base_url\":\"https://b.example.com/v1\",\"model\":\"m\"}]}";
        check(CustomProviders.fromJson(dup).size() == 1, "duplicate ids dropped on load");
        List<CustomProviders.Provider> list = new ArrayList<>(Arrays.asList(a, b));
        check(
                CustomProviders.move(list, "id-b", -1) && "id-b".equals(list.get(0).id),
                "move up reorders");
        check(!CustomProviders.move(list, "id-b", -1), "move past top is no-op");
        check(CustomProviders.enabledOnly(list).size() == 1, "enabledOnly filters disabled");
        check("custom:id-a".equals(a.settingValue()), "setting value is custom:<id>");
        check(
                "custom_id-a".equals(CustomProviders.keyStoreName("id-a")),
                "key store name per provider");
    }

    private static void redactTests() {
        // سلاسل وهمية تماماً لغرض التحقق من الحجب.
        String[] secrets = {
            "sk-or-v1-0123456789abcdef",
            "gsk_0123456789abcdef",
            "xai-0123456789abcdef",
            "pplx-0123456789abcdef",
            "hf_0123456789abcdef",
            "AIza0123456789abcdef",
            "LLM_0123456789abcdef",
        };
        for (String secret : secrets) {
            String redacted = AiLogic.redactSecrets("error: invalid key " + secret + " provided");
            check(
                    !redacted.contains(secret) && !redacted.contains("0123456789abcdef"),
                    "redacted pattern: " + secret.substring(0, 4) + "…");
        }
        String bearer = AiLogic.redactSecrets("Authorization: Bearer abcdef0123456789");
        check(!bearer.contains("abcdef0123456789"), "bearer token redacted");
        String apiKey = AiLogic.redactSecrets("api_key=some-secret-value-123");
        check(!apiKey.contains("some-secret-value-123"), "api_key value redacted");
        // رسالة خطأ مزوّد يعيد المفتاح في جسمه لا تسرّبه.
        String message =
                AiLogic.errorMessage(
                        "custom:id-a",
                        "OpenRouter",
                        400,
                        "{\"error\":{\"message\":\"bad key " + "sk-or-v1-0123456789abcdef\"}}");
        check(!message.contains("0123456789abcdef"), "provider error body key redacted");
        check(message.contains("OpenRouter"), "custom error uses provider name");
    }

    private static void chatLogicTests() {
        String setting = AiLogic.customSetting("id-a");
        check(AiLogic.isCustomSetting(setting), "custom setting detected");
        check("id-a".equals(AiLogic.customIdFromSetting(setting)), "custom id extracted");
        check(!AiLogic.isCustomSetting(AiLogic.PROVIDER_OPENAI), "builtin not custom");
        check(
                setting.equals(AiLogic.chatProviderFor(setting)),
                "chat history provider is custom:<id> (independent)");
        check(AiLogic.needsApiKey(setting), "custom is api provider");
        check("".equals(AiLogic.defaultModel(setting)), "custom has no default model");

        List<ChatMessage> history = new ArrayList<>();
        history.add(new ChatMessage(null, setting, "user", "مرحباً", 1));
        history.add(new ChatMessage(null, setting, "assistant", "أهلاً", 2));
        history.add(new ChatMessage(null, setting, "user", "خطّط يومي", 3));
        String body = AiLogic.buildChatRequestBody(setting, "some/model", "نظام", history, true);
        check(
                body.contains("\"model\":\"some/model\"")
                        && body.contains("\"stream\":true")
                        && body.contains("\"role\":\"system\"")
                        && body.contains("خطّط يومي"),
                "openai body for custom provider");
        check(
                !body.toLowerCase().contains("api_key") && !body.contains("Bearer"),
                "request body carries no key");

        String text =
                AiLogic.parseResponseText(
                        setting,
                        "OpenRouter",
                        "{\"choices\":[{\"message\":{\"content\":\"جاهز\"}}]}");
        check("جاهز".equals(text), "openai response parsed for custom");
        String delta =
                AiLogic.parseSseData(
                        setting, "Groq", "{\"choices\":[{\"delta\":{\"content\":\"جزء\"}}]}");
        check("جزء".equals(delta), "sse delta parsed for custom");
        check(AiLogic.parseSseData(setting, "Groq", "[DONE]") == null, "sse done yields null");

        String notFound =
                AiLogic.errorMessage(
                        setting, "DeepSeek", 404, "{\"error\":{\"message\":\"model not found\"}}");
        check(
                notFound.contains("DeepSeek") && notFound.contains("جلب النماذج"),
                "custom 404 suggests fetching models");
        String unauthorized = AiLogic.errorMessage(setting, "Groq", 401, "");
        check(
                unauthorized.contains("Groq") && unauthorized.contains("401"),
                "custom 401 mentions provider");
        String limited = AiLogic.errorMessage(setting, "Together", 429, "");
        check(
                limited.contains("Together") && limited.contains("429"),
                "custom 429 mentions provider");
    }
}
