import io.github.asaso.mahami.AgentActions;
import io.github.asaso.mahami.ChatFormat;
import io.github.asaso.mahami.ChatMessage;
import io.github.asaso.mahami.MainTaskFormat;
import io.github.asaso.mahami.Task;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * اختبارات JVM لفصل الملفات الكبيرة 6.2-beta: نافذة عرض المحادثة الطويلة (ChatFormat)، تنسيق الشاشة
 * الرئيسية المنقول (MainTaskFormat)، وبقاء واجهة AgentActions العامة بعد نقل الوصف العربي/JSON إلى
 * AgentActionFormat/AgentJson.
 */
public class V62RefactorTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("فشل: " + name);
        passed++;
    }

    private static long at(int y, int mo, int d, int h, int mi) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(y, mo - 1, d, h, mi, 0);
        return cal.getTimeInMillis();
    }

    public static void main(String[] args) {
        // ---- نافذة عرض المحادثة الطويلة ----
        check(ChatFormat.PAGE_SIZE == 60, "حجم الدفعة 60");
        check(ChatFormat.windowStart(0, 60) == 0, "نافذة فارغة");
        check(ChatFormat.windowStart(30, 60) == 0, "أقل من دفعة: الكل معروض");
        check(ChatFormat.windowStart(60, 60) == 0, "دفعة كاملة بالضبط");
        check(ChatFormat.windowStart(200, 60) == 140, "200 رسالة: آخر 60");
        check(ChatFormat.olderCount(200, 60) == 140, "الأقدم غير المعروض 140");
        check(ChatFormat.nextShown(200, 60) == 120, "دفعة أقدم توسّع إلى 120");
        check(ChatFormat.nextShown(200, 180) == 200, "لا تجاوز للمجموع");
        check(ChatFormat.olderCount(200, 200) == 0, "الكل معروض أخيراً");
        check(ChatFormat.windowStart(200, 0) == 199, "shown فاسد يُقيَّد لواحدة");
        check(ChatFormat.nextShown(0, 60) == 0, "مجموع فارغ");

        // ---- توقيع الرسائل (كشف تغيّر السجل) ----
        check("0".equals(ChatFormat.messagesSignature(null)), "توقيع null");
        check("0".equals(ChatFormat.messagesSignature(new ArrayList<ChatMessage>())), "توقيع فارغ");
        List<ChatMessage> msgs = new ArrayList<>();
        msgs.add(new ChatMessage("u1", "meta", "user", "مرحباً", 1000L));
        msgs.add(new ChatMessage("u2", "meta", "assistant", "أهلاً", 2000L));
        String sig = ChatFormat.messagesSignature(msgs);
        check(sig.startsWith("2:"), "توقيع قائمة كاملة (6.3)");
        msgs.get(1).text = "أهلاً بك";
        check(!sig.equals(ChatFormat.messagesSignature(msgs)), "تغيّر النص يغيّر التوقيع");

        // ---- تصنيف نصوص المحادثة المنقول ----
        check(ChatFormat.looksLikeActionCommand("أضف مهمة شراء حليب غداً"), "أمر إضافة عربي");
        check(ChatFormat.looksLikeActionCommand("please delete that task"), "أمر حذف إنجليزي");
        check(!ChatFormat.looksLikeActionCommand("ما رأيك في ترتيب يومي؟"), "سؤال عام ليس أمراً");
        check(!ChatFormat.looksLikeActionCommand(null), "أمر null");
        check(
                ChatFormat.looksLikeProposedTasks("[{\"title\":\"مهمة\",\"priority\":1}]"),
                "مهام مقترحة JSON");
        check(!ChatFormat.looksLikeProposedTasks("مجرد رد نصي عادي"), "نص عادي ليس مهام");
        check(!ChatFormat.looksLikeProposedTasks(null), "مهام null");

        long now = at(2026, 12, 18, 15, 0);
        check("2026-12-18".equals(ChatFormat.todayString(now)), "تاريخ اليوم");
        String sameDay = ChatFormat.formatMessageTime(at(2026, 12, 18, 9, 30), now);
        check(
                sameDay.length() == 5 && sameDay.charAt(2) == ':',
                "وقت اليوم نفسه HH:mm (أرقام عربية)");
        String otherDay = ChatFormat.formatMessageTime(at(2026, 12, 10, 9, 30), now);
        check(otherDay.contains(":") && otherDay.length() > 5, "يوم آخر مع التاريخ");
        check("".equals(ChatFormat.formatMessageTime(0, now)), "وقت صفري فارغ");

        // ---- تنسيق الشاشة الرئيسية المنقول ----
        check(
                "قبل لحظات".equals(MainTaskFormat.relativeTime(now - 5000, now, false)),
                "وقت نسبي لحظات");
        check(
                "قبل دقيقة".equals(MainTaskFormat.relativeTime(now - 60000, now, false)),
                "وقت نسبي دقيقة");
        check(
                "قبل ساعتين".equals(MainTaskFormat.relativeTime(now - 2 * 3600000L, now, false)),
                "وقت نسبي ساعتان");
        check(
                "3 d ago".equals(MainTaskFormat.relativeTime(now - 3 * 86400000L, now, true)),
                "وقت نسبي إنجليزي");
        check("2026-12-18".equals(MainTaskFormat.todayString(now)), "اليوم رئيسية");
        check("2026-12-19".equals(MainTaskFormat.tomorrowString(now)), "غداً رئيسية");

        Task t = new Task();
        t.title = "اختبار";
        t.dueDate = "2026-12-18";
        check(
                MainTaskFormat.dueLabel(t, "2026-12-18", "2026-12-19", false)
                        .startsWith("اليوم • "),
                "استحقاق اليوم");
        check(
                "اليوم".equals(MainTaskFormat.cardDueLabel(t, "2026-12-18", "2026-12-19", false)),
                "بطاقة اليوم");
        t.dueDate = "2026-12-10";
        check(
                MainTaskFormat.cardDueLabel(t, "2026-12-18", "2026-12-19", false)
                        .startsWith("متأخرة • "),
                "بطاقة متأخرة");
        t.done = true;
        check(
                !MainTaskFormat.cardDueLabel(t, "2026-12-18", "2026-12-19", false)
                        .startsWith("متأخرة"),
                "المكتملة ليست متأخرة");
        t.dueDate = null;
        check(
                MainTaskFormat.dueLabel(t, "2026-12-18", "2026-12-19", false) == null,
                "بلا استحقاق null");
        t.reminderAt = at(2026, 12, 18, 9, 30);
        check(
                "🔔 اليوم 09:30"
                        .equals(MainTaskFormat.reminderLabel(t, "2026-12-18", "2026-12-19", false)),
                "تذكير اليوم");
        t.reminderAt = 0;
        check(
                MainTaskFormat.reminderLabel(t, "2026-12-18", "2026-12-19", false) == null,
                "بلا تذكير null");

        check(
                "متبقية 3 • مكتملة 2 • اليوم 1"
                        .equals(MainTaskFormat.countersText(new int[] {3, 2, 1}, false)),
                "عدّادات عربية");
        check(
                "3 left • 2 done • 1 today"
                        .equals(MainTaskFormat.countersText(new int[] {3, 2, 1}, true)),
                "عدّادات إنجليزية");
        check("أ  •  ب".equals(MainTaskFormat.statusLine("أ", "ب")), "سطر حالة مدمج");
        check("أ".equals(MainTaskFormat.statusLine("أ", "")), "حالة بلا مزامنة");
        check("ب".equals(MainTaskFormat.statusLine("", "ب")), "حالة بلا عدّادات");
        check(MainTaskFormat.badgeText(0) == null, "شارة مخفية");
        check("5".equals(MainTaskFormat.badgeText(5)), "شارة 5");
        check("9+".equals(MainTaskFormat.badgeText(42)), "شارة 9+");
        check(
                MainTaskFormat.emptyListText("بحث", "", false, false, false)
                        .contains("لا توجد نتائج"),
                "فارغ بحث");
        check(
                MainTaskFormat.emptyListText("", "شغل", false, false, false)
                        .contains("تصنيف «شغل»"),
                "فارغ تصنيف");
        check(
                MainTaskFormat.emptyListText("", "", true, false, false).contains("لا شيء لليوم"),
                "فارغ اليوم");
        check(
                MainTaskFormat.emptyListText("", "", false, false, false).contains("قائمتك فارغة"),
                "فارغ عام");

        // ---- واجهة AgentActions بعد النقل (وصف عربي + JSON) ----
        check("أولوية عالية".equals(AgentActions.priorityLabelAr(2)), "وصف أولوية عبر المغلّف");
        check(
                "كل 3 أيام".equals(AgentActions.recurrenceLabelAr("every_n", 3)),
                "وصف تكرار عبر المغلّف");
        AgentActions.ParseResult parsed =
                AgentActions.parse(
                        "```json\n{\"actions\":[{\"type\":\"create\","
                                + "\"title\":\"مهمة \\\"مقتبسة\\\"\"}],"
                                + "\"message\":\"تم\"}\n```",
                        now);
        check(parsed.ok() && parsed.actions.size() == 1, "تحليل JSON بعد النقل");
        String preview = parsed.previewText();
        check(preview.contains("إنشاء «مهمة \"مقتبسة\"»"), "معاينة عربية بعد النقل");
        check("لا وجود".equals(AgentActions.describeTaskState(null)), "حالة مهمة غائبة");
        Task state = new Task();
        state.title = "سقي النبات";
        state.priority = 2;
        check(
                AgentActions.describeTaskState(state)
                        .contains("«سقي النبات» — مفتوحة، أولوية عالية"),
                "حالة مهمة عربية");

        System.out.println("V62RefactorTest: نجح " + passed + " فحصاً");
    }
}
