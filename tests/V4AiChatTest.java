import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.ChatMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * اختبارات JVM لمحادثة 4.0: أجسام طلبات بسجل لكل مزوّد، تحليل مقاطع SSE (OpenAI/Gemini،
 * ناقصة/متعددة الأسطر/[DONE])، وعدم تسرب مفتاح. AiLogic خالص بلا أندرويد، فيُختبر مباشرة مع
 * Task/SyncJson/ChatMessage.
 */
public class V4AiChatTest {
    private static int passed = 0;
    private static final String FAKE_KEY = "sk-test-SECRET-KEY-1234567890";

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
        System.out.println("✓ " + name);
    }

    private static ChatMessage msg(String role, String text, long at) {
        return new ChatMessage("u-" + at, "meta", role, text, at);
    }

    private static List<ChatMessage> sampleHistory() {
        List<ChatMessage> history = new ArrayList<>();
        history.add(msg("user", "مرحباً، ما مهامي اليوم؟", 1000));
        history.add(msg("assistant", "عندك ثلاث مهام.", 2000));
        history.add(msg("user", "رتّبها بالأولوية", 3000));
        return history;
    }

    public static void main(String[] args) {
        providerMappingTests();
        requestBodyTests();
        historyTrimTests();
        sseOpenAiTests();
        sseGeminiTests();
        sseParserEdgeTests();
        noKeyLeakTests();
        waitingTests();
        System.out.println("\nنجحت كل اختبارات محادثة 4.0: " + passed);
    }

    private static void providerMappingTests() {
        // إعداد المزوّد "muse" يقابل provider="claude" في جدول المحادثة حصراً.
        check(
                "claude".equals(AiLogic.chatProviderFor(AiLogic.PROVIDER_ASSISTANT_SYNC)),
                "muse setting -> assistantSync chat provider");
        check("meta".equals(AiLogic.chatProviderFor(AiLogic.PROVIDER_META)), "meta chat provider");
        check(
                "gemini".equals(AiLogic.chatProviderFor(AiLogic.PROVIDER_GEMINI)),
                "gemini chat provider");
        check(
                "openai".equals(AiLogic.chatProviderFor(AiLogic.PROVIDER_OPENAI)),
                "openai chat provider");
        check(
                AiLogic.isAssistantSyncSetting("muse") && !AiLogic.isAssistantSyncSetting("claude"),
                "isAssistantSyncSetting only for muse setting value");
    }

    private static void requestBodyTests() {
        String system = "أنت مساعد.\n\nمهامي الحالية:\n- مهمة سرية العنوان | أولوية: عالية";
        List<ChatMessage> history = sampleHistory();

        // Meta/OpenAI: system ثم السجل بالترتيب، وstream عند الطلب
        for (String provider : new String[] {AiLogic.PROVIDER_META, AiLogic.PROVIDER_OPENAI}) {
            String body =
                    AiLogic.buildChatRequestBody(
                            provider, AiLogic.defaultModel(provider), system, history, true);
            check(
                    body.contains("\"model\":\"" + AiLogic.defaultModel(provider) + "\""),
                    provider + " body has model");
            check(body.contains("\"stream\":true"), provider + " body streams");
            int sys = body.indexOf("\"role\":\"system\"");
            int firstUser = body.indexOf("مرحباً، ما مهامي اليوم؟");
            int assistant = body.indexOf("عندك ثلاث مهام.");
            int lastUser = body.indexOf("رتّبها بالأولوية");
            check(
                    sys >= 0 && sys < firstUser && firstUser < assistant && assistant < lastUser,
                    provider + " body order system<user<assistant<user");
            check(
                    body.contains("مهمة سرية العنوان"),
                    provider + " body carries tasks context in system");
            String plain =
                    AiLogic.buildChatRequestBody(
                            provider, AiLogic.defaultModel(provider), system, history, false);
            check(!plain.contains("\"stream\""), provider + " plain body has no stream flag");
        }

        // Gemini: systemInstruction ودور المساعد model لا assistant
        String gemini =
                AiLogic.buildChatRequestBody(
                        AiLogic.PROVIDER_GEMINI, "gemini-2.5-flash", system, history, true);
        check(gemini.contains("\"systemInstruction\""), "gemini body has systemInstruction");
        check(gemini.contains("\"role\":\"model\""), "gemini assistant role is model");
        check(!gemini.contains("\"role\":\"assistant\""), "gemini body never uses assistant role");
        check(
                gemini.indexOf("مرحباً") < gemini.indexOf("عندك ثلاث مهام.")
                        && gemini.indexOf("عندك ثلاث مهام.") < gemini.indexOf("رتّبها بالأولوية"),
                "gemini contents keep history order");
        check(!gemini.contains("\"stream\""), "gemini stream is via endpoint, not body");

        // نقاط البثّ
        check(
                AiLogic.streamEndpoint(AiLogic.PROVIDER_GEMINI, "gemini-2.5-flash")
                        .equals(
                                "https://generativelanguage.googleapis.com/v1beta/models/"
                                        + "gemini-2.5-flash:streamGenerateContent?alt=sse"),
                "gemini stream endpoint");
        check(
                AiLogic.streamEndpoint(AiLogic.PROVIDER_OPENAI, "gpt-5-mini")
                        .equals(AiLogic.endpoint(AiLogic.PROVIDER_OPENAI, "gpt-5-mini")),
                "openai stream endpoint is chat completions");
        check(
                AiLogic.streamEndpoint(AiLogic.PROVIDER_META, "muse-spark-1.3")
                        .equals(AiLogic.endpoint(AiLogic.PROVIDER_META, "muse-spark-1.3")),
                "meta stream endpoint is chat completions");

        // جسم الرسالة الواحدة القديم ما زال يعمل (اختبار الاتصال)
        String single =
                AiLogic.buildRequestBody(
                        AiLogic.PROVIDER_OPENAI, "gpt-5-mini", "نظام", "رد بكلمة: جاهز");
        check(
                single.contains("\"role\":\"system\"")
                        && single.contains("رد بكلمة: جاهز")
                        && !single.contains("\"stream\""),
                "single-message body unchanged");

        // نصوص فيها اقتباس/أسطر جديدة تُهرَّب ولا تكسر JSON
        List<ChatMessage> tricky = new ArrayList<>();
        tricky.add(msg("user", "قال \"مرحباً\"\nثم غادر \\ بسرعة", 1));
        String trickyBody =
                AiLogic.buildChatRequestBody(
                        AiLogic.PROVIDER_OPENAI, "gpt-5-mini", "", tricky, true);
        check(
                trickyBody.contains("\\\"مرحباً\\\"")
                        && trickyBody.contains("\\n")
                        && trickyBody.contains("\\\\"),
                "quotes/newlines/backslash escaped in body");

        // بلا system: لا رسالة نظام فارغة
        String noSystem =
                AiLogic.buildChatRequestBody(AiLogic.PROVIDER_META, "", "", history, false);
        check(!noSystem.contains("\"role\":\"system\""), "empty system omitted");
        check(
                noSystem.contains("\"model\":\"muse-ember-1.1\""),
                "empty model falls back to default");
    }

    private static void historyTrimTests() {
        List<ChatMessage> many = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            many.add(msg(i % 2 == 1 ? "user" : "assistant", "رسالة " + i, i));
        }
        List<ChatMessage> trimmed = AiLogic.trimHistory(many, AiLogic.HISTORY_LIMIT);
        check(trimmed.size() == 20, "history trimmed to last 20");
        check(
                "رسالة 11".equals(trimmed.get(0).text) && "رسالة 30".equals(trimmed.get(19).text),
                "trim keeps newest in order");

        String body =
                AiLogic.buildChatRequestBody(AiLogic.PROVIDER_OPENAI, "gpt-5-mini", "", many, true);
        check(
                !body.contains("رسالة 10\"")
                        && body.contains("رسالة 11")
                        && body.contains("رسالة 30"),
                "request body sends only last 20");

        List<ChatMessage> dirty = new ArrayList<>();
        dirty.add(msg("user", "  ", 1));
        dirty.add(msg("system", "لا يجب أن يمر", 2));
        dirty.add(null);
        dirty.add(msg("assistant", "رد صالح", 3));
        List<ChatMessage> clean = AiLogic.trimHistory(dirty, 20);
        check(
                clean.size() == 1 && "رد صالح".equals(clean.get(0).text),
                "trim drops blank/system/null messages");
        check(AiLogic.trimHistory(null, 20).isEmpty(), "trim null history");
    }

    private static String feedAll(AiLogic.SseParser parser, String... lines) {
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            String delta = parser.feedLine(line);
            if (delta != null) out.append(delta);
        }
        String tail = parser.finish();
        if (tail != null) out.append(tail);
        return out.toString();
    }

    private static void sseOpenAiTests() {
        AiLogic.SseParser parser = new AiLogic.SseParser(AiLogic.PROVIDER_OPENAI);
        String text =
                feedAll(
                        parser,
                        "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}",
                        "",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"مرحباً \"}}]}",
                        "",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"بالعالم\"}}]}",
                        "",
                        "data: [DONE]",
                        "");
        check("مرحباً بالعالم".equals(text), "openai sse deltas concatenated");
        check(parser.isDone(), "openai sse [DONE] marks done");

        // دون أسطر فارغة بين الأحداث
        AiLogic.SseParser tight = new AiLogic.SseParser(AiLogic.PROVIDER_META);
        String tightText =
                feedAll(
                        tight,
                        "data: {\"choices\":[{\"delta\":{\"content\":\"أ\"}}]}",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"ب\"}}]}",
                        "data: [DONE]");
        check("أب".equals(tightText) && tight.isDone(), "meta sse without blank lines");

        // محتوى بصيغة قائمة أجزاء، ورسالة كاملة بدل delta
        check(
                "جزء1جزء2"
                        .equals(
                                AiLogic.parseSseData(
                                        AiLogic.PROVIDER_OPENAI,
                                        "{\"choices\":[{\"delta\":{\"content\":"
                                                + "[{\"text\":\"جزء1\"},{\"text\":\"جزء2\"}]}}]}")),
                "openai delta content parts");
        check(
                "كاملة"
                        .equals(
                                AiLogic.parseSseData(
                                        AiLogic.PROVIDER_OPENAI,
                                        "{\"choices\":[{\"message\":{\"content\":\"كاملة\"}}]}")),
                "openai message fallback in chunk");
        check(
                AiLogic.parseSseData(AiLogic.PROVIDER_OPENAI, "[DONE]") == null,
                "parseSseData [DONE] is null");
        check(
                AiLogic.parseSseData(
                                AiLogic.PROVIDER_OPENAI,
                                "{\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}")
                        == null,
                "empty delta chunk is null");
    }

    private static void sseGeminiTests() {
        AiLogic.SseParser parser = new AiLogic.SseParser(AiLogic.PROVIDER_GEMINI);
        String text =
                feedAll(
                        parser,
                        "data: {\"candidates\":[{\"content\":{\"role\":\"model\","
                                + "\"parts\":[{\"text\":\"أهلاً \"}]}}]}",
                        "",
                        "data: {\"candidates\":[{\"content\":{\"role\":\"model\","
                                + "\"parts\":[{\"text\":\"بك\"},{\"text\":\"!\"}]}}]}",
                        "",
                        "data: {\"candidates\":[{\"finishReason\":\"STOP\"}]}",
                        "");
        check("أهلاً بك!".equals(text), "gemini sse parts concatenated");
        check(!parser.isDone(), "gemini sse has no [DONE] requirement");
    }

    private static void sseParserEdgeTests() {
        // حدث JSON موزّع على أسطر data: متعددة
        AiLogic.SseParser multi = new AiLogic.SseParser(AiLogic.PROVIDER_OPENAI);
        String multiText =
                feedAll(
                        multi,
                        "data: {\"choices\":[{\"delta\":",
                        "data: {\"content\":\"متعدد الأسطر\"}}]}",
                        "",
                        "data: [DONE]");
        check("متعدد الأسطر".equals(multiText), "multi-line data event joined");

        // مقطع ناقص في النهاية يُتجاهل دون انهيار، وما قبله يبقى
        AiLogic.SseParser incomplete = new AiLogic.SseParser(AiLogic.PROVIDER_OPENAI);
        String kept =
                feedAll(
                        incomplete,
                        "data: {\"choices\":[{\"delta\":{\"content\":\"سليم\"}}]}",
                        "",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"ناقص");
        check("سليم".equals(kept), "incomplete tail chunk ignored");

        // تعليقات ونبضات وأسطر event/id وأسطر غريبة تُتجاهل
        AiLogic.SseParser noisy = new AiLogic.SseParser(AiLogic.PROVIDER_GEMINI);
        String noisyText =
                feedAll(
                        noisy,
                        ": heartbeat",
                        "event: message",
                        "id: 42",
                        "retry: 1000",
                        "سطر غريب تماماً",
                        "data:{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"نظيف\"}]}}]}",
                        "");
        check("نظيف".equals(noisyText), "comments/event lines ignored, data: without space ok");

        // JSON خام دون بادئة data: ونهايات CRLF
        AiLogic.SseParser raw = new AiLogic.SseParser(AiLogic.PROVIDER_OPENAI);
        String rawText =
                feedAll(
                        raw,
                        "{\"choices\":[{\"delta\":{\"content\":\"خام\"}}]}\r",
                        "data: [DONE]\r");
        check("خام".equals(rawText) && raw.isDone(), "raw json line and CRLF handled");

        // حدث خطأ صريح يرمي برسالة المزوّد دون مفتاح
        boolean threw = false;
        try {
            AiLogic.parseSseData(
                    AiLogic.PROVIDER_OPENAI, "{\"error\":{\"message\":\"model overloaded\"}}");
        } catch (IllegalArgumentException e) {
            threw =
                    e.getMessage() != null
                            && e.getMessage().contains("model overloaded")
                            && !e.getMessage().contains(FAKE_KEY);
        }
        check(threw, "sse error event throws provider detail");

        // JSON تالف في parseSseData مباشرة يرمي (المحلّل يبتلعه في finish فقط)
        boolean malformedThrew = false;
        try {
            AiLogic.parseSseData(AiLogic.PROVIDER_GEMINI, "{\"candidates\":[");
        } catch (IllegalArgumentException e) {
            malformedThrew = true;
        }
        check(malformedThrew, "malformed sse payload throws");
    }

    private static void noKeyLeakTests() {
        // الأجسام والروابط لا تأخذ المفتاح أصلاً؛ نتأكد أنه لا يظهر فيها
        // حتى لو وُضع سهواً في اسم النموذج/النظام لا يتسرب من عندنا.
        for (String provider :
                new String[] {
                    AiLogic.PROVIDER_META, AiLogic.PROVIDER_GEMINI, AiLogic.PROVIDER_OPENAI
                }) {
            String body =
                    AiLogic.buildChatRequestBody(
                            provider,
                            AiLogic.defaultModel(provider),
                            AiLogic.systemPrompt(),
                            sampleHistory(),
                            true);
            check(
                    !body.contains(FAKE_KEY)
                            && !body.contains("Bearer")
                            && !body.contains("api_key")
                            && !body.contains("x-goog-api-key"),
                    provider + " body contains no key material");
            check(
                    !AiLogic.streamEndpoint(provider, AiLogic.defaultModel(provider))
                                    .contains(FAKE_KEY)
                            && !AiLogic.streamEndpoint(provider, AiLogic.defaultModel(provider))
                                    .contains("key="),
                    provider + " stream endpoint contains no key");
        }
        String error =
                AiLogic.errorMessage(
                        AiLogic.PROVIDER_OPENAI,
                        401,
                        "{\"error\":{\"message\":\"Incorrect API key provided\"}}");
        check(!error.contains(FAKE_KEY), "error message contains no key");
    }

    private static void waitingTests() {
        check(!AiLogic.waitingForReply(null), "waiting: null history");
        check(!AiLogic.waitingForReply(new ArrayList<ChatMessage>()), "waiting: empty history");
        List<ChatMessage> history = sampleHistory();
        check(AiLogic.waitingForReply(history), "waiting: last is user");
        history.add(msg("assistant", "تم الترتيب.", 4000));
        check(!AiLogic.waitingForReply(history), "waiting: last is assistant");
    }
}
