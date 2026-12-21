import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.ChatMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * اختبارات JVM لإصلاح 4.2: افتراضيات نماذج حالية، ترحيل لمرة واحدة من الافتراضيات المنتهية دون مسّ
 * نموذج مخصص، نماذج مقترحة بوسوم تكلفة، إرشاد مجاني/مدفوع، ورسائل خطأ 401/403/404/429 أوضح بلا
 * تسريب مفتاح. لا مفاتيح حقيقية هنا أبداً.
 */
public class V42AiModelsTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    public static void main(String[] args) {
        defaultsTests();
        migrationTests();
        suggestionsTests();
        guidanceTests();
        errorTests();
        requestParamTests();
        System.out.println("\nنجحت كل اختبارات نماذج 4.2: " + passed);
    }

    private static void defaultsTests() {
        check(
                "gpt-6-luna".equals(AiLogic.defaultModel(AiLogic.PROVIDER_OPENAI)),
                "openai default is gpt-6-luna");
        check(
                "gemini-3.5-flash-lite".equals(AiLogic.defaultModel(AiLogic.PROVIDER_GEMINI)),
                "gemini default is gemini-3.5-flash-lite");
        check(
                "muse-ember-1.1".equals(AiLogic.defaultModel(AiLogic.PROVIDER_META)),
                "meta default is muse-ember-1.1");
        check(
                "".equals(AiLogic.defaultModel(AiLogic.PROVIDER_ASSISTANT_SYNC)),
                "muse has no api model");
        check("2026-12-18".equals(AiLogic.MODELS_VERIFIED_ON), "models verified date recorded");
    }

    private static void migrationTests() {
        // الافتراضيات القديمة بالضبط تُرحَّل للجديدة
        check(
                "gpt-6-luna".equals(AiLogic.migratedModel(AiLogic.PROVIDER_OPENAI, "gpt-5-mini")),
                "legacy openai default migrated");
        check(
                "gemini-3.5-flash-lite"
                        .equals(AiLogic.migratedModel(AiLogic.PROVIDER_GEMINI, "gemini-2.5-flash")),
                "legacy gemini default migrated");
        check(
                "muse-ember-1.1"
                        .equals(AiLogic.migratedModel(AiLogic.PROVIDER_META, "muse-spark-1.3")),
                "legacy meta default migrated");
        check(
                "gpt-6-luna"
                        .equals(AiLogic.migratedModel(AiLogic.PROVIDER_OPENAI, "  gpt-5-mini  ")),
                "legacy default with spaces migrated");

        // نموذج مخصص لا يُمسّ، حتى لو كان قديماً لمزوّد آخر
        check(
                "gpt-6.1-terra"
                        .equals(AiLogic.migratedModel(AiLogic.PROVIDER_OPENAI, "gpt-6.1-terra")),
                "custom openai model preserved");
        check(
                "my-custom-model"
                        .equals(AiLogic.migratedModel(AiLogic.PROVIDER_GEMINI, "my-custom-model")),
                "custom gemini model preserved");
        check(
                "gpt-5-mini".equals(AiLogic.migratedModel(AiLogic.PROVIDER_GEMINI, "gpt-5-mini")),
                "other provider legacy name preserved as custom");
        check(
                "gpt-5-mini-pro"
                        .equals(AiLogic.migratedModel(AiLogic.PROVIDER_OPENAI, "gpt-5-mini-pro")),
                "near-legacy custom model preserved");

        // فارغ/غياب يعني الافتراضي الحالي
        check(
                "gpt-6-luna".equals(AiLogic.migratedModel(AiLogic.PROVIDER_OPENAI, null)),
                "null model -> default");
        check(
                "gemini-3.5-flash-lite"
                        .equals(AiLogic.migratedModel(AiLogic.PROVIDER_GEMINI, "  ")),
                "blank model -> default");
    }

    private static void suggestionsTests() {
        List<AiLogic.ModelOption> gemini = AiLogic.suggestedModels(AiLogic.PROVIDER_GEMINI);
        check(gemini.size() == 3, "gemini has 3 suggestions");
        check(
                "gemini-3.5-flash-lite".equals(gemini.get(0).id)
                        && "مجاني".equals(gemini.get(0).badge),
                "gemini first suggestion free default");
        check(
                "gemini-3.1-flash-lite".equals(gemini.get(1).id)
                        && "مجاني".equals(gemini.get(1).badge),
                "gemini second suggestion free");
        check(
                "gemini-3.6-flash".equals(gemini.get(2).id) && gemini.get(2).price.contains("20"),
                "gemini flash notes lower daily limit");

        List<AiLogic.ModelOption> openai = AiLogic.suggestedModels(AiLogic.PROVIDER_OPENAI);
        check(
                openai.size() == 2
                        && "gpt-6-luna".equals(openai.get(0).id)
                        && "رخيص مدفوع".equals(openai.get(0).badge)
                        && openai.get(0).price.contains("0.10$")
                        && openai.get(0).price.contains("0.50$"),
                "openai luna cheap paid with price");
        check(
                "gpt-6.1-terra".equals(openai.get(1).id)
                        && "أقوى مدفوع".equals(openai.get(1).badge)
                        && openai.get(1).price.contains("1$")
                        && openai.get(1).price.contains("5$"),
                "openai terra stronger paid with price");

        List<AiLogic.ModelOption> meta = AiLogic.suggestedModels(AiLogic.PROVIDER_META);
        check(
                meta.size() == 2
                        && "muse-ember-1.1".equals(meta.get(0).id)
                        && "رخيص مدفوع".equals(meta.get(0).badge)
                        && meta.get(0).price.contains("0.07$")
                        && meta.get(0).price.contains("0.35$"),
                "meta ember cheap paid with price");
        check(
                "muse-spark-1.3".equals(meta.get(1).id)
                        && "أقوى مدفوع".equals(meta.get(1).badge)
                        && meta.get(1).price.contains("1.25$")
                        && meta.get(1).price.contains("4.25$"),
                "meta spark stronger paid with price");

        check(
                AiLogic.suggestedModels(AiLogic.PROVIDER_ASSISTANT_SYNC).isEmpty(),
                "muse has no api model suggestions");
        // الافتراضي دائماً أول مقترح
        for (String p :
                new String[] {
                    AiLogic.PROVIDER_META, AiLogic.PROVIDER_GEMINI, AiLogic.PROVIDER_OPENAI
                }) {
            check(
                    AiLogic.defaultModel(p).equals(AiLogic.suggestedModels(p).get(0).id),
                    p + " default is first suggestion");
        }
    }

    private static void guidanceTests() {
        String gemini = AiLogic.providerGuidance(AiLogic.PROVIDER_GEMINI);
        check(
                gemini.contains("AI Studio")
                        && gemini.contains("دون بطاقة")
                        && gemini.contains("المجانية"),
                "gemini guidance free via AI Studio no card");
        String openai = AiLogic.providerGuidance(AiLogic.PROVIDER_OPENAI);
        check(
                openai.contains("ليست مجانية")
                        && openai.contains("5$")
                        && openai.contains("اشتراك ChatGPT")
                        && openai.contains("منفصل"),
                "openai guidance paid separate from ChatGPT sub");
        String meta = AiLogic.providerGuidance(AiLogic.PROVIDER_META);
        check(
                meta.contains("مدفوع") && meta.contains("لا طبقة مجانية"),
                "meta guidance paid no free tier");
        String assistantSync = AiLogic.providerGuidance(AiLogic.PROVIDER_ASSISTANT_SYNC);
        check(
                assistantSync.contains("أُلغي")
                        && assistantSync.contains("واتساب")
                        && assistantSync.contains("مزامنة المهام"),
                "cancelled assistant guidance points to WhatsApp + task sync");

        check(
                "https://aistudio.google.com/apikey"
                        .equals(AiLogic.keyUrl(AiLogic.PROVIDER_GEMINI)),
                "gemini key url");
        check(
                "https://platform.openai.com/api-keys"
                        .equals(AiLogic.keyUrl(AiLogic.PROVIDER_OPENAI)),
                "openai key url");
        check(
                "https://dev.meta.ai/docs/authentication"
                        .equals(AiLogic.keyUrl(AiLogic.PROVIDER_META)),
                "meta key url");
        check(
                AiLogic.keyUrl(AiLogic.PROVIDER_ASSISTANT_SYNC) == null,
                "cancelled assistant has no key url");
    }

    private static void errorTests() {
        String fakeKey = "sk-proj-FAKEFAKEFAKEFAKE1234567890";

        String e401 =
                AiLogic.errorMessage(
                        AiLogic.PROVIDER_OPENAI,
                        401,
                        "{\"error\":{\"message\":\"Incorrect API key provided: "
                                + fakeKey
                                + "\"}}");
        check(
                e401.contains("غير صالح") && !e401.contains(fakeKey) && !e401.contains("FAKEFAKE"),
                "401 invalid key, key redacted even if echoed");

        String e403 = AiLogic.errorMessage(AiLogic.PROVIDER_GEMINI, 403, "{}");
        check(e403.contains("403") && e403.contains("Gemini"), "403 explained");

        String e404 =
                AiLogic.errorMessage(
                        AiLogic.PROVIDER_OPENAI,
                        404,
                        "{\"error\":{\"message\":\"The model gpt-5-mini does not exist\"}}");
        check(
                e404.contains("gpt-6-luna") && e404.contains("غير متاح"),
                "404 suggests current replacement by name");
        check(
                AiLogic.errorMessage(AiLogic.PROVIDER_GEMINI, 404, "{}")
                        .contains("gemini-3.5-flash-lite"),
                "gemini 404 suggests flash-lite");
        check(
                AiLogic.errorMessage(AiLogic.PROVIDER_META, 404, "{}").contains("muse-ember-1.1"),
                "meta 404 suggests ember");
        String e400model =
                AiLogic.errorMessage(
                        AiLogic.PROVIDER_OPENAI,
                        400,
                        "{\"error\":{\"message\":\"model not found\"}}");
        check(e400model.contains("gpt-6-luna"), "400 missing-model also suggests replacement");

        String gemini429 =
                AiLogic.errorMessage(
                        AiLogic.PROVIDER_GEMINI,
                        429,
                        "{\"error\":{\"message\":\"Quota exceeded\"}}");
        check(
                gemini429.contains("الطبقة المجانية") && gemini429.contains("AI Studio"),
                "gemini 429 is free-tier limit");
        String openaiQuota =
                AiLogic.errorMessage(
                        AiLogic.PROVIDER_OPENAI,
                        429,
                        "{\"error\":{\"code\":\"insufficient_quota\","
                                + "\"message\":\"You exceeded your current quota\"}}");
        check(
                openaiQuota.contains("رصيد")
                        && openaiQuota.contains("5$")
                        && openaiQuota.contains("اشتراك ChatGPT")
                        && openaiQuota.contains("Gemini المجاني"),
                "openai 429 quota is exhausted paid credit");
        String openaiRate = AiLogic.errorMessage(AiLogic.PROVIDER_OPENAI, 429, "{}");
        check(
                openaiRate.contains("حدّ الطلبات") && openaiRate.contains("Gemini"),
                "openai 429 rate limit suggests free alternative");
        String meta429 = AiLogic.errorMessage(AiLogic.PROVIDER_META, 429, "{}");
        check(
                meta429.contains("مدفوعة") && meta429.contains("Gemini"),
                "meta 429 paid usage suggests free alternative");

        String e500 = AiLogic.errorMessage(AiLogic.PROVIDER_OPENAI, 500, "raw " + fakeKey);
        check(e500.contains("غير متاحة") && !e500.contains(fakeKey), "500 hides raw body and key");
    }

    private static void requestParamTests() {
        // نماذج GPT-6 قد ترفض temperature/top_p/reasoning غير الافتراضية:
        // أجسام الطلب لا ترسلها أصلاً لأي مزوّد.
        List<ChatMessage> history = new ArrayList<>();
        history.add(new ChatMessage("u1", "openai", "user", "مرحباً", 1));
        for (String p :
                new String[] {
                    AiLogic.PROVIDER_META, AiLogic.PROVIDER_GEMINI, AiLogic.PROVIDER_OPENAI
                }) {
            String body =
                    AiLogic.buildChatRequestBody(p, AiLogic.defaultModel(p), "نظام", history, true);
            check(
                    !body.contains("temperature")
                            && !body.contains("top_p")
                            && !body.contains("reasoning")
                            && !body.contains("generationConfig"),
                    p + " body sends no temperature/top_p/reasoning");
            String single = AiLogic.buildRequestBody(p, AiLogic.defaultModel(p), "نظام", "جاهز؟");
            check(
                    !single.contains("temperature")
                            && !single.contains("top_p")
                            && !single.contains("reasoning"),
                    p + " single body sends no risky params");
        }
        check(
                AiLogic.buildChatRequestBody(
                                AiLogic.PROVIDER_OPENAI,
                                AiLogic.defaultModel(AiLogic.PROVIDER_OPENAI),
                                "",
                                history,
                                false)
                        .contains("\"model\":\"gpt-6-luna\""),
                "openai body uses new default model");
    }
}
