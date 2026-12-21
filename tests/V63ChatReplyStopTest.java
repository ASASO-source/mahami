import io.github.asaso.mahami.AiLogic;
import io.github.asaso.mahami.ChatFormat;
import io.github.asaso.mahami.ChatMessage;
import io.github.asaso.mahami.SyncJson;
import io.github.asaso.mahami.SyncLogic;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * توافق صيغة الملف بعد إلغاء مزوّد مساعدي: chat وchat_cancelled تُقرأ وتُحفظ كما هي، وكشف ملف محلي
 * قديم يحمي مزامنة المهام. (لا واجهة محادثة مساعد ولا انتظار رد بعد الآن.)
 */
public class V63ChatReplyStopTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static ChatMessage msg(String uuid, String role, String text, long at) {
        return new ChatMessage(uuid, "claude", role, text, at);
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
        long now = 1797602340000L;

        // ---- chat_cancelled: تصدير/تحليل/توافق رجعي ----
        List<Task> tasks = Arrays.asList(task("t1", "مهمة", now));
        List<ChatMessage> chat =
                Arrays.asList(
                        msg("u1", "user", "خطّط يومي", now),
                        msg("a1", "assistant", "خطة اليوم", now + 60000));
        String json =
                SyncJson.exportJson(tasks, chat, now + 120000, now, Arrays.asList("u0", "u1"));
        check(json.contains("\"chat_cancelled\": [\"u0\", \"u1\"]"), "تصدير chat_cancelled");
        SyncJson.SyncData parsed = SyncJson.parseSync(json, now + 180000);
        check(parsed.chat.size() == 2, "تحليل رسائل مع الإلغاء");
        check(
                parsed.chatCancelled.equals(Arrays.asList("u0", "u1")),
                "تحليل chat_cancelled بترتيبه");
        check("assistant".equals(parsed.chat.get(1).role), "دور الرد يتحول داخلياً");

        String legacy = SyncJson.exportJson(tasks, chat, now, 0L);
        check(!legacy.contains("chat_cancelled"), "بلا إلغاء لا يُكتب الحقل (توافق رجعي)");
        check(
                SyncJson.parseSync(legacy, now).chatCancelled.isEmpty(),
                "ملف قديم بلا الحقل = قائمة فارغة");

        String messy =
                "{\"app\":\"mahami\",\"version\":3,\"exported_at\":"
                        + now
                        + ",\"tasks\":[],\"chat\":[],"
                        + "\"chat_cancelled\":[\" u1 \",\"\",123,\"u1\",\"u2\"]}";
        check(
                SyncJson.parseSync(messy, now).chatCancelled.equals(Arrays.asList("u1", "u2")),
                "تنقية إلغاءات تالفة/مكررة");

        // ---- دمج الإلغاءات: اتحاد وسقف ----
        check(
                SyncJson.mergeChatCancelled(Arrays.asList("b", "c"), Arrays.asList("a", "b"))
                        .equals(Arrays.asList("a", "b", "c")),
                "دمج إلغاء باتحاد بلا تكرار");
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 150; i++) many.add("id-" + i);
        List<String> capped = SyncJson.capChatCancelled(many);
        check(capped.size() == SyncJson.CHAT_CANCELLED_CAP, "سقف الإلغاءات");
        check("id-149".equals(capped.get(capped.size() - 1)), "السقف يبقي الأحدث");
        check(SyncJson.capChatCancelled(null).isEmpty(), "إلغاء null فارغ");

        // ---- دمج chat التوافقية باتحاد المعرّفات (توافق صيغة) ----
        SyncLogic.Divergence div = SyncLogic.decideDivergence(27, 2, now, now);
        check(div.divergent, "حادثة 27 مقابل 2 متباعدة للمهام");
        List<ChatMessage> local =
                new ArrayList<>(Arrays.asList(msg("u1", "user", "خطّط يومي", now)));
        List<ChatMessage> remote =
                Arrays.asList(
                        msg("u1", "user", "خطّط يومي", now),
                        msg("a1", "assistant", "رد وصل سحابياً", now + 360000));
        List<ChatMessage> merged = SyncJson.mergeChat(local, remote);
        check(merged.size() == 2, "رد جديد يندمج باتحاد المعرّفات");
        check("a1".equals(merged.get(1).uuid), "الرد آخر رسالة بعد الدمج");
        check(!AiLogic.waitingForReply(merged), "الانتظار ينتهي بوصول الرد");

        // أعلام الإلغاء/الإخفاء لا تتراجع عند الدمج
        ChatMessage cancelledLocal = msg("u9", "user", "سؤال", now);
        cancelledLocal.cancelled = true;
        ChatMessage plainRemote = msg("u9", "user", "سؤال", now);
        List<ChatMessage> flagMerged =
                SyncJson.mergeChat(Arrays.asList(cancelledLocal), Arrays.asList(plainRemote));
        check(flagMerged.get(0).cancelled, "علم الإلغاء لا يتراجع بالدمج");

        // ---- توقيع العرض: أي تغيير يظهر ----
        List<ChatMessage> arrived =
                Arrays.asList(
                        msg("u1", "user", "خطّط", now),
                        msg("a1", "assistant", "الخطة", now + 60000));
        List<ChatMessage> waiting = Arrays.asList(msg("u1", "user", "كيفك", now));
        String sig1 = ChatFormat.messagesSignature(arrived);
        List<ChatMessage> withMiddle =
                Arrays.asList(
                        msg("u1", "user", "خطّط", now),
                        msg("uX", "user", "وسطى", now + 30000),
                        msg("a1", "assistant", "الخطة", now + 60000));
        check(!sig1.equals(ChatFormat.messagesSignature(withMiddle)), "توقيع يتغير برسالة وسطى");
        ChatMessage hiddenReply = msg("a1", "assistant", "الخطة", now + 60000);
        hiddenReply.hidden = true;
        check(
                !sig1.equals(
                        ChatFormat.messagesSignature(
                                Arrays.asList(msg("u1", "user", "خطّط", now), hiddenReply))),
                "توقيع يتغير بالإخفاء");
        check(ChatFormat.latestAssistantAt(arrived) == now + 60000, "آخر وقت رد مساعد");
        check(ChatFormat.latestAssistantAt(waiting) == 0, "لا رد بعد = صفر");

        // ---- كشف الملف المحلي القديم ----
        check(!SyncLogic.isStaleChatRead(now, now, now), "طابع مساوٍ ليس قديماً");
        check(!SyncLogic.isStaleChatRead(now - 30000, now, now), "ضمن هامش السماح ليس قديماً");
        check(SyncLogic.isStaleChatRead(now - 360000, now, 0), "أقدم من آخر كتابة = قديم");
        check(SyncLogic.isStaleChatRead(now - 360000, 0, now), "أقدم من أعلى طابع مقروء = قديم");
        check(!SyncLogic.isStaleChatRead(0, now, now), "غياب الطابع لا يحكم بالقِدَم");
        System.out.println("V63ChatReplyStopTest: " + passed + " ناجحة");
    }
}
