package io.github.asaso.mahami;

/**
 * منطق نقي لسلوك السهم الأخضر بعد التسجيل الصوتي وشفافية التنفيذ (0.6.36): في شاشة المساعد يُرسل
 * النص المفرّغ إلى الذكاء الاصطناعي فوراً بدل إدراجه في حقل الإدخال فقط، وتظهر حالة «جارٍ
 * الإرسال/التنفيذ»، وبعد كل دفعة أوامر ملخص مختصر (ما نُفّذ، ما رُفض) مع تراجع سريع.
 *
 * <p>المقطع الصوتي نفسه لا يُرفق: متعرّف كلام النظام لا يسلّم ملفاً صوتياً، وعميل المزوّدين الحالي
 * نصّي؛ فيُرسل النص المفرّغ وحده بصدق دون ادعاء إرفاق.
 */
public final class VoiceSendLogic {

    private VoiceSendLogic() {}

    /** حالة ظاهرة أثناء إرسال/تنفيذ طلب الذكاء. */
    public static final String SENDING_STATUS_AR = "جارٍ الإرسال/التنفيذ…";

    /**
     * السهم الأخضر يرسل مباشرة فقط لهدف المساعد؛ بقية الحقول (عنوان مهمة/ملاحظات/بحث) يبقى النص
     * فيها للمراجعة كما كان.
     */
    public static boolean shouldSendDirectly(int target) {
        return target == SpeechInputLogic.TARGET_ASSISTANT;
    }

    /**
     * سطر ملخص دفعة الأوامر المختصر: نُفّذ/رُفض بأعداد صريحة حتى لو صفراً، فلا غموض في الشفافية.
     */
    public static String batchSummaryAr(int executed, int affected, int rejected) {
        return batchSummary("ar", executed, affected, rejected);
    }

    /** ملخص الدفعة بلغة الواجهة (0.6.85). */
    public static String batchSummary(String lang, int executed, int affected, int rejected) {
        return I18n.format(
                lang,
                "نُفّذ: %s إجراء على %s مهمة\nرُفض: %s إجراء",
                Math.max(0, executed),
                Math.max(0, affected),
                Math.max(0, rejected));
    }
}
