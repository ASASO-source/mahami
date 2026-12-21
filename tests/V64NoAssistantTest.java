import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.Task;

import java.util.Arrays;
import java.util.List;

/**
 * إلغاء مزوّد «مساعدي» من المحادثة: المزوّدون المدمجون API فقط، الافتراضي عند حفظ قيمة مساعدي
 * الملغية، وبقاء حقول توافق المحادثة (chat/chat_cancelled/assistant_ping_at) في صيغة الملف عند
 * التصدير/الاستيراد دون كتابة رسائل جديدة.
 */
public class V64NoAssistantTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static Task task(String uuid, String title, long at) {
        Task t = new Task();
        t.uuid = uuid;
        t.title = title;
        t.priority = 1;
        t.createdAt = at;
        t.updatedAt = at;
        return t;
    }

    public static void main(String[] args) {
        // ---- قائمة المزوّدين المدمجين بلا مساعدي ----
        String[] providers = AiLogic.builtinApiProviders();
        check(providers.length == 3, "ثلاثة مزوّدين مدمجين فقط");
        check(
                AiLogic.PROVIDER_META.equals(providers[0])
                        && AiLogic.PROVIDER_GEMINI.equals(providers[1])
                        && AiLogic.PROVIDER_OPENAI.equals(providers[2]),
                "Meta/Gemini/ChatGPT بالترتيب");
        for (String p : providers) {
            check(
                    !AiLogic.PROVIDER_ASSISTANT_SYNC.equals(p) && !"claude".equals(p),
                    "لا مساعدي في القائمة: " + p);
            check(AiLogic.isBuiltinApiProvider(p), "مدمج API: " + p);
        }
        check(
                !AiLogic.isBuiltinApiProvider(AiLogic.PROVIDER_ASSISTANT_SYNC),
                "قيمة مساعدي الملغية ليست مدمجاً قابلاً للاختيار");
        check(
                !AiLogic.isBuiltinApiProvider("claude")
                        && !AiLogic.isBuiltinApiProvider(null)
                        && !AiLogic.isBuiltinApiProvider("custom:x"),
                "claude/فارغ/مخصص ليست مدمجين");

        // ---- الافتراضي عند حفظ مساعدي/غير صالح ----
        check(
                AiLogic.PROVIDER_GEMINI.equals(
                        AiLogic.resolveDefaultProvider(
                                AiLogic.PROVIDER_ASSISTANT_SYNC, null, false, true, false)),
                "محفوظ مساعدي + مفتاح Gemini = Gemini");
        check(
                AiLogic.PROVIDER_META.equals(
                        AiLogic.resolveDefaultProvider(
                                AiLogic.PROVIDER_ASSISTANT_SYNC, null, false, false, false)),
                "محفوظ مساعدي بلا مفاتيح = Meta (لا شاشة فارغة)");
        check(
                AiLogic.PROVIDER_OPENAI.equals(
                        AiLogic.resolveDefaultProvider(
                                AiLogic.PROVIDER_ASSISTANT_SYNC,
                                AiLogic.PROVIDER_OPENAI,
                                false,
                                true,
                                true)),
                "آخر مزوّد API مستخدم يسبق مفتاح Gemini");
        check(
                "custom:abc"
                        .equals(
                                AiLogic.resolveDefaultProvider(
                                        "claude", "custom:abc", false, true, false)),
                "آخر مخصص مستخدم يُحترم");
        check(
                AiLogic.PROVIDER_GEMINI.equals(
                        AiLogic.resolveDefaultProvider(
                                null, AiLogic.PROVIDER_ASSISTANT_SYNC, true, true, true)),
                "آخر مستخدم ملغي يُتجاهل لصالح Gemini بمفتاحه");
        check(
                AiLogic.PROVIDER_META.equals(
                        AiLogic.resolveDefaultProvider("unknown", null, true, false, true)),
                "محفوظ مجهول + مفتاح Meta = Meta");
        check(
                AiLogic.PROVIDER_OPENAI.equals(
                        AiLogic.resolveDefaultProvider("", null, false, false, true)),
                "بلا Gemini/Meta وبمفتاح ChatGPT = ChatGPT");
        check(
                AiLogic.PROVIDER_GEMINI.equals(
                        AiLogic.resolveDefaultProvider(
                                AiLogic.PROVIDER_GEMINI, AiLogic.PROVIDER_META, true, false, true)),
                "محفوظ API صالح يبقى كما هو");
        check(
                "custom:xyz"
                        .equals(
                                AiLogic.resolveDefaultProvider(
                                        "custom:xyz", null, false, false, false)),
                "محفوظ مخصص يبقى كما هو");

        // ---- بقاء حقول التوافق عند التصدير/الاستيراد ----
        long now = 1797602340000L;
        List<Task> tasks = Arrays.asList(task("t1", "مهمة", now));
        String fileJson =
                "{"
                        + "\"app\":\"mahami\",\"version\":3,"
                        + "\"exported_at\":"
                        + now
                        + ","
                        + "\"assistant_ping_at\":"
                        + (now - 5000)
                        + ","
                        + "\"tasks\":[{\"id\":\"t1\",\"title\":\"مهمة\",\"priority\":1,"
                        + "\"created_at\":"
                        + now
                        + ",\"updated_at\":"
                        + now
                        + "}],"
                        + "\"chat\":["
                        + "{\"id\":\"u1\",\"role\":\"user\",\"text\":\"سؤال قديم\","
                        + "\"created_at\":"
                        + (now - 4000)
                        + "},"
                        + "{\"id\":\"a1\",\"role\":\"muse\",\"text\":\"رد قديم\","
                        + "\"created_at\":"
                        + (now - 3000)
                        + "}],"
                        + "\"chat_cancelled\":[\"u0\"]"
                        + "}";
        SyncJson.SyncData read = SyncJson.parseSync(fileJson, now);
        check(read.chat.size() == 2, "قراءة chat التوافقية");
        check(read.chatCancelled.equals(Arrays.asList("u0")), "قراءة chat_cancelled التوافقية");
        check(read.assistantPingAt == now - 5000, "قراءة assistant_ping_at التوافقي");

        // إعادة كتابة الملف كما يفعل SyncManager: مهام محدّثة +
        // قيم توافق مقروءة كما هي، بلا أي رسالة جديدة.
        List<Task> updated = Arrays.asList(task("t1", "مهمة معدّلة", now + 1000));
        String rewritten =
                SyncJson.exportJson(
                        updated, read.chat, now + 1000, read.assistantPingAt, read.chatCancelled);
        SyncJson.SyncData reread = SyncJson.parseSync(rewritten, now + 2000);
        check(
                reread.tasks.size() == 1 && "مهمة معدّلة".equals(reread.tasks.get(0).title),
                "المهام المحدّثة تُكتب");
        check(reread.chat.size() == 2, "لا رسائل جديدة ولا محذوفة");
        check(
                "u1".equals(reread.chat.get(0).uuid)
                        && "user".equals(reread.chat.get(0).role)
                        && "سؤال قديم".equals(reread.chat.get(0).text)
                        && reread.chat.get(0).createdAt == now - 4000,
                "رسالة المستخدم القديمة كما هي");
        check(
                "a1".equals(reread.chat.get(1).uuid)
                        && "assistant".equals(reread.chat.get(1).role)
                        && "رد قديم".equals(reread.chat.get(1).text),
                "رد المساعد القديم كما هو");
        check(rewritten.contains("\"role\": \"muse\""), "دور muse التاريخي يبقى في الصيغة");
        check(reread.chatCancelled.equals(Arrays.asList("u0")), "chat_cancelled كما هو");
        check(reread.assistantPingAt == now - 5000, "assistant_ping_at كما هو بلا اختبار صريح");

        // تصدير يدوي/ملف جديد: بلا محادثة توافقية أصلاً.
        String fresh = SyncJson.exportJson(tasks, null, now);
        SyncJson.SyncData freshRead = SyncJson.parseSync(fresh, now);
        check(
                freshRead.chat.isEmpty()
                        && freshRead.chatCancelled.isEmpty()
                        && freshRead.assistantPingAt == 0,
                "تصدير جديد بلا حقول محادثة");
        check(!fresh.contains("\"chat\""), "لا حقل chat في تصدير جديد");

        System.out.println("V64NoAssistantTest: " + passed + " ناجحة");
    }
}
